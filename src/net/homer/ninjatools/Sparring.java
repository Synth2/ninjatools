package net.homer.ninjatools;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.item.ItemJutsu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sparring dummies (/sparring easy|normal|hard, /sparring remove): a tough ShinobiCraft Konoha ninja (not a husk, so
 * ShinobiCraft's animations play on it: gut punched, grabbed and the rest show) that fights back and, depending on the
 * difficulty, blocks hits (sometimes countering), dodges with an afterimage, and techs out of launches and slams,
 * so combos can be practised against something that defends. Damage numbers show what landed.
 * /sparring immortal: a punching bag that never dies, never moves or attacks on its own, but can still be launched,
 * juggled and slammed; it heals back to full a few seconds after the last hit.
 * Dummies also take on your Rasengan or Chidori in a jutsu clash (JutsuClash), mashing faster the harder they are.
 * /jutsudummy <fire|water|wind|lightning|earth|off>: the nearest dummy turns to the nearest player and casts a real
 * ShinobiCraft jutsu of that element (its IJutsuCallback.createJutsu, at half power) every few seconds, so element
 * clashes and combos (Elements) can be tried alone.
 *
 * SRG names: f_20458_ HUSK, m_20642_ create(tag, level), m_129359_ parseTag, m_6034_ setPos, m_19880_ getTags,
 * m_21223_ getHealth, m_21233_ getMaxHealth, m_21153_ setHealth, m_128356_/m_128454_ putLong/getLong, m_8583_ getAllEntities,
 * f_123748_ HAPPY_VILLAGER, m_217043_ getRandom, m_188501_ nextFloat, m_269333_ mobAttack, m_6074_ kill, m_6263_ playSound, m_6021_ teleportTo,
 * m_45930_ getNearestPlayer, m_146922_/m_146926_ setYRot/XRot, f_19859_ yRotO, f_20885_ yHeadRot, f_20883_ yBodyRot,
 * m_128359_ putString, m_128461_ getString, m_128473_ remove, m_146892_ getEyePosition.
 */
final class Sparring {
    static final String TAG = "ninjatools_dummy";
    private static final String IMMORTAL_TAG = TAG + "_immortal";
    private static final String LAST_HIT_KEY = "ninjatools_dummy_last_hit";
    private static final long HEAL_AFTER = 60L;

    /** Chances (0-1) per difficulty: block, counter after a block, dodge, tech. */
    private enum Level {
        EASY(0.10F, 0.0F, 0.05F, 0.0F, 60, 3),
        NORMAL(0.25F, 0.25F, 0.10F, 0.35F, 80, 4),
        HARD(0.40F, 0.50F, 0.20F, 0.65F, 100, 6);

        final float block;
        final float counter;
        final float dodge;
        final float tech;
        final int health;
        final int damage;

        Level(float block, float counter, float dodge, float tech, int health, int damage) {
            this.block = block;
            this.counter = counter;
            this.dodge = dodge;
            this.tech = tech;
            this.health = health;
            this.damage = damage;
        }

        String tag() {
            return TAG + "_" + name().toLowerCase(Locale.ROOT);
        }
    }

    private Sparring() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Sparring::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(Sparring::onDamage);
        MinecraftForge.EVENT_BUS.addListener(Sparring::onTick);
        MinecraftForge.EVENT_BUS.addListener(Sparring::onJoin);
    }

    /** Jutsu dummy: what it casts (element, ShinobiCraft release item, jutsu to try in order), and how often. */
    private static final String JUTSU_KEY = "ninjatools_dummy_jutsu";
    private static final long JUTSU_EVERY = 80L;
    private static final double JUTSU_RANGE = 32.0D;
    private static final String E = "net.narutomod.entity.";
    private static final String[][] JUTSU = {
            {"fire", "katon", E + "EntityBigFireball$Jutsu"},
            {"water", "suiton", E + "EntityWaterCanonball$EC$Jutsu", E + "EntitySuitonShark$EC$Jutsu", E + "EntityWaterDragon$EC$Jutsu"},
            {"wind", "futon", E + "EntityWindBlade$EC$Jutsu", E + "EntityVacuumWave$EC$Jutsu"},
            {"lightning", "raiton", E + "EntityLightningBeast$EC$Jutsu", E + "EntityKirin$EC$Jutsu"},
            {"earth", "doton", E + "EntityEarthDragon$EC$Jutsu", E + "EntityEarthSpears$EC$Jutsu"}};

    static String[] jutsuElements() {
        return new String[] {"fire", "water", "wind", "lightning", "earth", "off"};
    }

    /** The nearest dummy casts this element at the nearest player from now on ("off" stops it). */
    static String setJutsu(ServerPlayer player, String element) {
        LivingEntity dummy = null;
        for (LivingEntity e : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(JUTSU_RANGE))) {
            if (isDummy(e) && (dummy == null || e.m_20280_(player) < dummy.m_20280_(player))) {
                dummy = e;
            }
        }
        if (dummy == null) {
            throw new NinjaTools.Fail("No sparring dummy within 32 blocks. Make one with /sparring immortal.");
        }
        if (element.equals("off")) {
            dummy.getPersistentData().m_128473_(JUTSU_KEY);
            return "The dummy stopped casting jutsu.";
        }
        dummy.getPersistentData().m_128359_(JUTSU_KEY, element);
        return "The dummy now casts " + element + " jutsu at the nearest player every " + JUTSU_EVERY / 20 + "s.";
    }

    /** Turn to the nearest player and cast the first of this element's jutsu that works. */
    private static void castJutsu(ServerLevel world, LivingEntity dummy, String element) {
        Player target = world.m_45930_(dummy, JUTSU_RANGE);
        if (target == null) {
            return;
        }
        Vec3 look = target.m_146892_().m_82546_(dummy.m_146892_());
        float yaw = (float) Math.toDegrees(Math.atan2(-look.f_82479_, look.f_82481_));
        float pitch = (float) -Math.toDegrees(Math.atan2(look.f_82480_, Math.sqrt(look.f_82479_ * look.f_82479_ + look.f_82481_ * look.f_82481_)));
        dummy.m_146922_(yaw);
        dummy.m_146926_(pitch);
        dummy.f_19859_ = yaw;
        dummy.f_19860_ = pitch;
        dummy.f_20885_ = yaw;
        dummy.f_20883_ = yaw;
        for (String[] row : JUTSU) {
            if (!row[0].equals(element)) {
                continue;
            }
            Item release = ForgeRegistries.ITEMS.getValue(new ResourceLocation("narutomod", row[1]));
            ItemStack stack = release == null ? ItemStack.f_41583_ : new ItemStack(release);
            for (int i = 2; i < row.length; i++) {
                try {
                    ItemJutsu.IJutsuCallback jutsu = (ItemJutsu.IJutsuCallback) Class.forName(row[i]).getDeclaredConstructor().newInstance();
                    float power = jutsu.getBasePower() + (jutsu.getMaxPower() - jutsu.getBasePower()) * 0.5F;
                    if (jutsu.createJutsu(stack, dummy, power)) {
                        return;
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                    // That one can't be cast by a mob (or isn't there): try the next.
                }
            }
            target.m_5661_(Component.m_237113_("The dummy couldn't cast a " + element + " jutsu.").m_130940_(ChatFormatting.GRAY), true);
        }
    }

    static String[] levels() {
        return new String[] {"easy", "normal", "hard", "immortal"};
    }

    static String spawn(ServerPlayer player, String name) {
        boolean immortal = name.equals("immortal");
        Level level = immortal ? Level.EASY : Level.valueOf(name.toUpperCase(Locale.ROOT));
        // Your stats: your max health (forms included), and PvP damage on it is scaled from your level health, the way
        // it is on a player (PvpMelee), so the numbers you see are what a fight with you would take.
        int health = Math.max(20, Math.round(player.m_21233_()));
        // The immortal one can't move or hurt anyone on its own (speed and damage 0), but still flies when launched.
        String nbt = "{id:\"" + dummyId() + "\",CustomName:'{\"text\":\"" + (immortal ? "Training Dummy (immortal)" : "Sparring Dummy (" + name + ")")
                + "\",\"color\":\"gold\"}',"
                + "CustomNameVisible:1b,PersistenceRequired:1b,CanPickUpLoot:0b,Silent:" + (immortal ? "1b" : "0b") + ",Health:" + health + "f,"
                + "Tags:[\"" + TAG + "\",\"" + (immortal ? IMMORTAL_TAG : level.tag()) + "\"],"
                + "Attributes:[{Name:\"generic.max_health\",Base:" + health + "d},"
                + "{Name:\"generic.armor\",Base:2d},{Name:\"generic.attack_damage\",Base:" + (immortal ? 0 : level.damage) + "d},"
                + "{Name:\"generic.movement_speed\",Base:" + (immortal ? "0" : "0.3") + "d},{Name:\"generic.follow_range\",Base:32d}]}";
        CompoundTag tag;
        try {
            tag = TagParser.m_129359_(nbt);
        } catch (CommandSyntaxException ex) {
            return "Couldn't make a dummy: " + ex.getMessage();
        }
        ServerLevel world = (ServerLevel) player.m_9236_();
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        Vec3 at = player.m_20182_().m_82549_(flat.m_82490_(4.0D));
        return EntityType.m_20642_(tag, world).map(e -> {
            e.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
            world.m_7967_(e);
            if (e instanceof Mob mob) {
                mob.m_6710_(player);
            }
            e.getPersistentData().m_128350_(LEVEL_HEALTH_KEY, MaxHealth.levelHealth(player));
            return "Sparring dummy (" + name + ") spawned with your stats (" + health + " health). /sparring remove to clear them.";
        }).orElse("Couldn't make a dummy.");
    }

    /** A ShinobiCraft ninja mob (its animations play on it); a husk if ShinobiCraft's ninja isn't there. */
    private static String dummyId() {
        return ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation("narutomod", "ninja_konoha"))
                ? "narutomod:ninja_konoha" : "minecraft:husk";
    }

    /**
     * Its AI, every time it's loaded: the immortal one does nothing at all (no walking, swinging or jumping at you);
     * the others go for any player, not just the ones the Konoha ninja dislikes.
     */
    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().m_5776_() || !(event.getEntity() instanceof Mob mob) || !isDummy(mob)) {
            return;
        }
        try {
            GoalSelector goals = ObfuscationReflectionHelper.getPrivateValue(Mob.class, mob, "f_21345_");
            GoalSelector targets = ObfuscationReflectionHelper.getPrivateValue(Mob.class, mob, "f_21346_");
            if (mob.m_19880_().contains(IMMORTAL_TAG)) {
                goals.m_262460_(g -> true);
                targets.m_262460_(g -> true);
            } else {
                targets.m_25352_(2, new NearestAttackableTargetGoal<>(mob, Player.class, true));
            }
        } catch (RuntimeException ex) {
            // Mob's fields renamed: it keeps its own AI.
        }
    }

    /**
     * ShinobiCraft's ninja dodges the first hit with a Substitution when it has no target; a dummy always has one
     * (the nearest player), so every hit lands.
     */
    private static void keepTarget(ServerLevel world, Mob mob) {
        LivingEntity t = mob.m_5448_();
        if (t == null || !t.m_6084_()) {
            Player p = world.m_45930_(mob, 64.0D);
            if (p != null) {
                mob.m_6710_(p);
            }
        }
    }

    static String remove(ServerPlayer player) {
        int n = 0;
        for (LivingEntity e : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(128.0D))) {
            if (e.m_19880_().contains(TAG)) {
                e.m_146870_();
                n++;
            }
        }
        return "Removed " + n + " sparring dumm" + (n == 1 ? "y." : "ies.");
    }

    /** A dummy in a jutsu clash mashes once every this many ticks (harder = faster); 0 if e isn't a dummy. */
    static int mashEvery(Entity e) {
        if (!e.m_19880_().contains(TAG)) {
            return 0;
        }
        Level level = levelOf(e);
        return level == null ? 4 : level == Level.EASY ? 6 : level == Level.NORMAL ? 4 : 3;
    }

    /** Normal and hard dummies meet your Rasengan or Chidori in a clash; easy and immortal ones just take the hit. */
    static boolean clashesJutsu(Entity e) {
        Level level = levelOf(e);
        return level == Level.NORMAL || level == Level.HARD;
    }

    private static final String LEVEL_HEALTH_KEY = "ninjatools_dummy_level_health";

    /** The level health PvP damage on this dummy is scaled from: its spawner's (MaxHealth.levelHealth). */
    static float levelHealth(LivingEntity e) {
        float stored = e.getPersistentData().m_128457_(LEVEL_HEALTH_KEY);
        return stored > 0.0F ? stored : MaxHealth.levelHealth(e);
    }

    static boolean isDummy(Entity e) {
        return e.m_19880_().contains(TAG);
    }

    private static Level levelOf(Entity e) {
        if (!e.m_19880_().contains(TAG) || e.m_19880_().contains(IMMORTAL_TAG)) {
            return null;
        }
        for (Level l : Level.values()) {
            if (e.m_19880_().contains(l.tag())) {
                return l;
            }
        }
        return Level.NORMAL;
    }

    /** The immortal dummy never goes below half a heart, and remembers when it was last hit. */
    private static void onDamage(LivingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (e.m_9236_().m_5776_() || !e.m_19880_().contains(IMMORTAL_TAG)) {
            return;
        }
        event.setAmount(Math.min(event.getAmount(), Math.max(0.0F, e.m_21223_() - 1.0F)));
        e.getPersistentData().m_128356_(LAST_HIT_KEY, e.m_9236_().m_46467_());
    }

    /** Heal immortal dummies back to full a few seconds after the last hit (checked once a second). */
    private static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel world)) {
            return;
        }
        if (world.m_46467_() % JUTSU_EVERY == 0) {
            List<LivingEntity> casters = new ArrayList<>();
            for (Entity e : world.m_8583_()) {
                if (e instanceof LivingEntity living && e.m_6084_() && isDummy(e) && e.getPersistentData().m_128441_(JUTSU_KEY)) {
                    casters.add(living);
                }
            }
            // Cast after the loop: a jutsu spawning entities while iterating them would break it.
            for (LivingEntity c : casters) {
                castJutsu(world, c, c.getPersistentData().m_128461_(JUTSU_KEY));
            }
        }
        if (world.m_46467_() % 20 != 0) {
            return;
        }
        for (Entity e : world.m_8583_()) {
            if (e instanceof Mob mob && isDummy(e)) {
                keepTarget(world, mob);
            }
            if (e instanceof LivingEntity living && e.m_19880_().contains(IMMORTAL_TAG) && living.m_21223_() < living.m_21233_()
                    && world.m_46467_() - e.getPersistentData().m_128454_(LAST_HIT_KEY) > HEAL_AFTER) {
                living.m_21153_(living.m_21233_());
                world.m_8767_(ParticleTypes.f_123748_, e.m_20185_(), e.m_20186_() + 1.0D, e.m_20189_(), 5, 0.3D, 0.5D, 0.3D, 0.0D);
            }
        }
    }

    /** A player's hit on a dummy: it may block (and counter) or dodge. */
    private static void onAttacked(LivingAttackEvent event) {
        LivingEntity dummy = event.getEntity();
        Level level = levelOf(dummy);
        if (level == null || dummy.m_9236_().m_5776_() || !(event.getSource().m_7639_() instanceof ServerPlayer player)) {
            return;
        }
        float roll = dummy.m_217043_().m_188501_();
        if (roll < level.dodge) {
            event.setCanceled(true);
            dodge(dummy, player);
        } else if (roll < level.dodge + level.block) {
            event.setCanceled(true);
            block(dummy, player, level);
        }
    }

    private static void block(LivingEntity dummy, ServerPlayer player, Level level) {
        ServerLevel world = (ServerLevel) dummy.m_9236_();
        world.m_8767_(ParticleTypes.f_175830_, dummy.m_20185_(), dummy.m_20186_() + 1.2D, dummy.m_20189_(), 12, 0.3D, 0.3D, 0.3D, 0.3D);
        world.m_6263_(null, dummy.m_20185_(), dummy.m_20186_(), dummy.m_20189_(), SoundEvents.f_12346_, SoundSource.HOSTILE, 0.8F, 1.3F);
        if (dummy.m_217043_().m_188501_() < level.counter) {
            player.f_19802_ = 0;
            player.m_6469_(world.m_269111_().m_269333_(dummy), level.damage);
            Vec3 dir = NinjaCombat.flatDir(dummy, player);
            NinjaCombat.freeze(player, 2, new Vec3(dir.f_82479_ * 0.9D, 0.35D, dir.f_82481_ * 0.9D));
            player.m_5661_(Component.m_237113_("Dummy: BLOCKED + COUNTER!").m_130940_(ChatFormatting.RED), true);
        } else {
            player.m_5661_(Component.m_237113_("Dummy: BLOCKED").m_130940_(ChatFormatting.GRAY), true);
        }
    }

    private static void dodge(LivingEntity dummy, ServerPlayer player) {
        ServerLevel world = (ServerLevel) dummy.m_9236_();
        Vec3 from = dummy.m_20182_();
        Vec3 away = NinjaCombat.flatDir(player, dummy);
        Vec3 side = new Vec3(-away.f_82481_, 0.0D, away.f_82479_).m_82490_(dummy.m_217043_().m_188501_() < 0.5F ? 2.5D : -2.5D);
        Vec3 to = from.m_82549_(side);
        world.m_8767_(ParticleTypes.f_123759_, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_, 10, 0.3D, 0.6D, 0.3D, 0.02D);
        if (world.m_45756_(dummy, dummy.m_20191_().m_82383_(side))) {
            dummy.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
        }
        world.m_6263_(null, from.f_82479_, from.f_82480_, from.f_82481_, SoundEvents.f_12317_, SoundSource.HOSTILE, 0.8F, 1.9F);
        player.m_5661_(Component.m_237113_("Dummy: DODGED (afterimage)").m_130940_(ChatFormatting.AQUA), true);
    }

    /** Called when a launched or spiked entity hits a wall or the ground: a dummy may tech out of it. */
    static boolean tryTech(LivingEntity e) {
        Level level = levelOf(e);
        if (level == null || e.m_217043_().m_188501_() >= level.tech) {
            return false;
        }
        ServerLevel world = (ServerLevel) e.m_9236_();
        e.m_20334_(0.0D, 0.3D, 0.0D);
        e.f_19864_ = true;
        world.m_8767_(ParticleTypes.f_123759_, e.m_20185_(), e.m_20186_(), e.m_20189_(), 10, 0.4D, 0.05D, 0.4D, 0.03D);
        world.m_6263_(null, e.m_20185_(), e.m_20186_(), e.m_20189_(), SoundEvents.f_12317_, SoundSource.HOSTILE, 0.8F, 1.5F);
        for (ServerPlayer p : world.m_6907_()) {
            if (p.m_20270_(e) < 32.0F) {
                p.m_5661_(Component.m_237113_("Dummy: TECH!").m_130940_(ChatFormatting.AQUA), true);
            }
        }
        return true;
    }
}
