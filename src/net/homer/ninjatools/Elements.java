package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.fml.LogicalSide;
import net.narutomod.entity.EntityChakraFlow;
import net.narutomod.entity.EntityScalableProjectile;
import net.narutomod.item.ItemJutsu;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Element clashes and combos for ShinobiCraft's jutsu entities. Their element comes from a table (ShinobiCraft's own
 * getJutsuType is off for some, like the Water Dragon, and many big ones aren't projectiles), falling back to
 * getJutsuType for other projectiles; the caster from the projectile, owner, or the entity's own user/shooter field.
 * Every tick, two jutsu touching (projectiles: at least one launched):
 * - Fire and Wind, from anyone: the wind feeds the fire, which grows and turns into a firestorm where it ends.
 * - from different casters, one beating the other (Fire > Wind > Lightning > Earth > Water > Fire): the loser bursts
 *   apart and the winner flies on a bit smaller. Earth beating Water leaves mud that slows everyone but the caster.
 * - from different casters, same element: both blow up against each other, pushing everyone near away.
 * Plus: a Wind jutsu flying through fire also makes a firestorm; a Water jutsu hit soaks you for a few seconds (so does
 * standing in water or rain), and a Lightning jutsu hit on someone soaked does more and chains to others soaked nearby.
 *
 * SRG names: m_142646_ getEntities, m_142273_ getAll, m_6084_ isAlive, m_20191_ getBoundingBox, m_82400_ inflate,
 * m_82381_ intersects, m_19749_ getOwner, m_146870_ discard, m_20182_ position, m_20183_ blockPosition, m_8055_ getBlockState,
 * m_204336_ is(tag), f_13076_ BlockTags.FIRE, m_8767_ sendParticles, m_6263_ playSound, m_45976_ getEntitiesOfClass,
 * m_269111_ Level.damageSources, m_269104_ indirectMagic, m_6469_ hurt, f_19802_ invulnerableTime, m_21233_ getMaxHealth,
 * m_20254_ setSecondsOnFire, m_20070_ isInWaterOrRain, m_7639_ getEntity, m_7640_ getDirectEntity, m_46467_ getGameTime,
 * m_7292_ addEffect, m_5661_ displayClientMessage, m_237113_ literal, m_130944_ withStyle, f_123794_ BLOCK,
 * m_269323_ OwnableEntity.getOwner,
 * f_220864_ MUD, f_50493_ DIRT, m_49966_ defaultBlockState, m_20270_ distanceTo.
 */
final class Elements {
    private static final ItemJutsu.JutsuEnum.Type FIRE = ItemJutsu.JutsuEnum.Type.KATON;
    private static final ItemJutsu.JutsuEnum.Type WATER = ItemJutsu.JutsuEnum.Type.SUITON;
    private static final ItemJutsu.JutsuEnum.Type WIND = ItemJutsu.JutsuEnum.Type.FUTON;
    private static final ItemJutsu.JutsuEnum.Type LIGHTNING = ItemJutsu.JutsuEnum.Type.RAITON;
    private static final ItemJutsu.JutsuEnum.Type EARTH = ItemJutsu.JutsuEnum.Type.DOTON;

    /** Wind growing a fire jutsu: how much bigger, and the biggest it gets. */
    private static final float FEED_GROWTH = 1.5F;
    private static final float FEED_MAX_SCALE = 8.0F;
    /** The winner of a clash keeps this much of its size. */
    private static final float WINNER_SHRINK = 0.8F;
    /** Firestorm: radius, damage as a share of max health, seconds on fire. */
    private static final double FIRESTORM_RADIUS = 4.5D;
    private static final float FIRESTORM_DAMAGE = 0.15F;
    private static final int FIRESTORM_BURN = 6;
    /** Same-element clash: how far the blast pushes. */
    private static final double BLAST_RADIUS = 3.5D;
    /** Soaked after a Water jutsu hit; Lightning on soaked: damage, chain range and share. */
    private static final long SOAK_TICKS = 100L;
    private static final float SOAKED_LIGHTNING_DAMAGE = 1.5F;
    private static final double CHAIN_RANGE = 6.0D;
    private static final float CHAIN_DAMAGE = 0.5F;
    /** Mud from Earth beating Water: radius, how long it stays, and its slowness. */
    private static final double MUD_RADIUS = 3.5D;
    private static final long MUD_TICKS = 160L;
    private static final int MUD_SLOWNESS = 2;

    /** A fire jutsu wind has fed: it turns into a firestorm where it ends. */
    private static final class Fed {
        final Entity owner;
        Vec3 last;

        Fed(Entity owner, Vec3 last) {
            this.owner = owner;
            this.last = last;
        }
    }

    private record Mud(ServerLevel level, Vec3 pos, Entity owner, long until) {
    }

    /** Elements by jutsu entity class (name after the package). */
    private static final Map<String, ItemJutsu.JutsuEnum.Type> TABLE = new HashMap<>();

    static {
        for (String c : new String[] {"EntityBigFireball", "EntityFirestream$EC", "EntityFlameSlice$EC"}) {
            TABLE.put(c, FIRE);
        }
        for (String c : new String[] {"EntityWaterDragon$EC", "EntitySuitonShark$EC", "EntityWaterCanonball$EC", "EntityWaterGun$EC",
                "EntityWaterShockwave$EC", "EntityWaterStream$EC"}) {
            TABLE.put(c, WATER);
        }
        for (String c : new String[] {"EntityWindBlade$EC", "EntityVacuumWave$EC", "EntityFutonGreatBreakthrough$EC", "EntityFutonVacuum$EC"}) {
            TABLE.put(c, WIND);
        }
        for (String c : new String[] {"EntityKirin$EC", "EntityLightningBeast$EC", "EntityLightningPanther$EC", "EntityLightningRatTremor$EC",
                "EntityFalseDarkness$EC"}) {
            TABLE.put(c, LIGHTNING);
        }
        for (String c : new String[] {"EntityEarthDragon$EC", "EntityEarthSpears$EC", "EntityEarthWall$EC", "EntityEarthSandwich$EC"}) {
            TABLE.put(c, EARTH);
        }
    }

    /** Each jutsu class's caster field, found once (null when it has none). */
    private static final Map<Class<?>, Field> CASTER_FIELDS = new HashMap<>();

    private static final Map<Entity, Fed> FED = new WeakHashMap<>();
    private static final Map<LivingEntity, Long> SOAKED = new WeakHashMap<>();
    private static final List<Mud> MUD = new ArrayList<>();
    /** Set while chain lightning hurts someone, so that hurt doesn't chain again. */
    private static boolean chaining;

    private Elements() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Elements::onLevelTick);
        MinecraftForge.EVENT_BUS.addListener(Elements::onLivingHurt);
    }

    static boolean isFire(Entity e) {
        return element(e) == FIRE;
    }

    /** The element of a basic-element jutsu entity, or null. */
    private static ItemJutsu.JutsuEnum.Type element(Entity e) {
        if (e == null || !e.getClass().getName().startsWith("net.narutomod.")) {
            return null;
        }
        String name = e.getClass().getName();
        ItemJutsu.JutsuEnum.Type listed = TABLE.get(name.substring(name.lastIndexOf('.') + 1));
        if (listed != null) {
            return listed;
        }
        if (!(e instanceof EntityScalableProjectile.Base) || !(e instanceof ItemJutsu.IJutsu jutsu)) {
            return null;
        }
        ItemJutsu.JutsuEnum.Type t;
        try {
            t = jutsu.getJutsuType();
        } catch (RuntimeException ex) {
            return null;
        }
        return t == FIRE || t == WATER || t == WIND || t == LIGHTNING || t == EARTH ? t : null;
    }

    private static ItemJutsu.JutsuEnum.Type beats(ItemJutsu.JutsuEnum.Type t) {
        return t == FIRE ? WIND : t == WIND ? LIGHTNING : t == LIGHTNING ? EARTH : t == EARTH ? WATER : t == WATER ? FIRE : null;
    }

    private static String name(ItemJutsu.JutsuEnum.Type t) {
        return t == FIRE ? "FIRE" : t == WATER ? "WATER" : t == WIND ? "WIND" : t == LIGHTNING ? "LIGHTNING" : "EARTH";
    }

    private static ChatFormatting color(ItemJutsu.JutsuEnum.Type t) {
        return t == FIRE ? ChatFormatting.RED : t == WATER ? ChatFormatting.BLUE : t == WIND ? ChatFormatting.GREEN
                : t == LIGHTNING ? ChatFormatting.YELLOW : ChatFormatting.GOLD;
    }

    /** Who cast it, or null if it can't tell. */
    private static Entity owner(Entity e) {
        if (e instanceof EntityScalableProjectile.Base p && p.shootingEntity != null) {
            return p.shootingEntity;
        }
        if (e instanceof Projectile p && p.m_19749_() != null) {
            return p.m_19749_();
        }
        if (e instanceof OwnableEntity o && o.m_269323_() != null) {
            return o.m_269323_();
        }
        if (e instanceof EntityChakraFlow.Base c) {
            return c.getUser();
        }
        Field f = CASTER_FIELDS.computeIfAbsent(e.getClass(), Elements::casterField);
        try {
            return f == null ? null : (Entity) f.get(e);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }

    /** The jutsu's own LivingEntity field for its caster: one named like a caster, else the first one not named target. */
    private static Field casterField(Class<?> c) {
        Field fallback = null;
        for (Class<?> k = c; k != null && k.getName().startsWith("net.narutomod."); k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !LivingEntity.class.isAssignableFrom(f.getType())) {
                    continue;
                }
                String n = f.getName().toLowerCase(java.util.Locale.ROOT);
                try {
                    f.setAccessible(true);
                } catch (RuntimeException ex) {
                    continue;
                }
                if (n.contains("user") || n.contains("shooter") || n.contains("owner") || n.contains("summoner") || n.contains("caster")) {
                    return f;
                }
                if (fallback == null && !n.contains("target")) {
                    fallback = f;
                }
            }
        }
        return fallback;
    }

    private static boolean launched(Entity e) {
        return !(e instanceof EntityScalableProjectile.Base p) || p.isLaunched();
    }

    /** Clash winners shrink and fed fire grows; only projectiles have a size to change. */
    private static void rescale(Entity e, float factor, float max) {
        if (e instanceof EntityScalableProjectile.Base p) {
            p.setEntityScale(Math.min(max, p.getEntityScale() * factor));
        }
    }

    private static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.level instanceof ServerLevel level)
                || !NinjaCombat.enabled.get()) {
            return;
        }
        List<Entity> jutsu = new ArrayList<>();
        for (Entity e : level.m_142646_().m_142273_()) {
            if (e.m_6084_() && element(e) != null) {
                jutsu.add(e);
            }
        }
        for (Entity p : jutsu) {
            // Wind through a burning spot whips it into a firestorm.
            if (element(p) == WIND && launched(p) && level.m_8055_(p.m_20183_()).m_204336_(BlockTags.f_13076_)) {
                p.m_146870_();
                firestorm(level, p.m_20182_(), owner(p));
            }
        }
        for (int i = 0; i < jutsu.size(); i++) {
            for (int j = i + 1; j < jutsu.size(); j++) {
                Entity a = jutsu.get(i);
                Entity b = jutsu.get(j);
                if (a.m_6084_() && b.m_6084_() && (launched(a) || launched(b))
                        && a.m_20191_().m_82400_(0.3D).m_82381_(b.m_20191_())) {
                    meet(level, a, b);
                }
            }
        }
        tickFed(level);
        tickMud(level);
        tickSoaked(level);
    }

    private static void meet(ServerLevel level, Entity a, Entity b) {
        ItemJutsu.JutsuEnum.Type ea = element(a);
        ItemJutsu.JutsuEnum.Type eb = element(b);
        if (ea == FIRE && eb == WIND) {
            feed(level, a, b);
            return;
        }
        if (ea == WIND && eb == FIRE) {
            feed(level, b, a);
            return;
        }
        Entity oa = owner(a);
        Entity ob = owner(b);
        // Your own jutsu don't clash with each other (nor do two whose casters are unknown).
        if (oa == ob) {
            return;
        }
        if (ea == eb) {
            Vec3 mid = a.m_20182_().m_82549_(b.m_20182_()).m_82490_(0.5D);
            burst(level, a, ea);
            burst(level, b, eb);
            // Blown out by a clash, not landed: no firestorm.
            FED.remove(a);
            FED.remove(b);
            a.m_146870_();
            b.m_146870_();
            level.m_8767_(ParticleTypes.f_123812_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            play(level, mid, SoundEvents.f_11913_, 1.0F, 1.2F);
            for (LivingEntity e : level.m_45976_(LivingEntity.class, a.m_20191_().m_82400_(BLAST_RADIUS))) {
                Vec3 away = e.m_20182_().m_82546_(mid);
                Vec3 flat = new Vec3(away.f_82479_, 0.0D, away.f_82481_);
                flat = flat.m_165925_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
                NinjaCombat.freeze(e, 1, new Vec3(flat.f_82479_ * 0.8D, 0.35D, flat.f_82481_ * 0.8D));
            }
            tell(oa, ob, Component.m_237113_(name(ea) + " CLASH!").m_130944_(color(ea), ChatFormatting.BOLD));
        } else if (beats(ea) == eb) {
            win(level, a, ea, oa, b, eb, ob);
        } else if (beats(eb) == ea) {
            win(level, b, eb, ob, a, ea, oa);
        }
    }

    private static void win(ServerLevel level, Entity winner, ItemJutsu.JutsuEnum.Type ew, Entity ow,
            Entity loser, ItemJutsu.JutsuEnum.Type el, Entity ol) {
        Vec3 at = loser.m_20182_();
        burst(level, loser, el);
        FED.remove(loser);
        loser.m_146870_();
        rescale(winner, WINNER_SHRINK, Float.MAX_VALUE);
        if (ew == WATER && el == FIRE) {
            // Water on fire: a big cloud of steam.
            level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_ + 0.5D, at.f_82481_, 40, 1.0D, 0.8D, 1.0D, 0.05D);
        }
        if (ew == EARTH && el == WATER) {
            MUD.add(new Mud(level, at, ow, level.m_46467_() + MUD_TICKS));
            play(level, at, SoundEvents.f_215708_, 1.0F, 0.8F);
        }
        tell(ow, ol, Component.m_237113_(name(ew) + " BEATS " + name(el) + "!").m_130944_(color(ew), ChatFormatting.BOLD));
    }

    /**
     * Wind into fire: the wind is swallowed and a fireball grows, to end in a firestorm; fire that isn't a projectile
     * (a stream) bursts into the firestorm right there.
     */
    private static void feed(ServerLevel level, Entity fire, Entity wind) {
        wind.m_146870_();
        Entity owner = owner(fire);
        if (!(fire instanceof EntityScalableProjectile.Base)) {
            firestorm(level, wind.m_20182_(), owner);
            return;
        }
        rescale(fire, FEED_GROWTH, FEED_MAX_SCALE);
        FED.put(fire, new Fed(owner, fire.m_20182_()));
        Vec3 at = fire.m_20182_();
        level.m_8767_(ParticleTypes.f_123744_, at.f_82479_, at.f_82480_ + 0.5D, at.f_82481_, 40, 0.8D, 0.8D, 0.8D, 0.15D);
        play(level, at, SoundEvents.f_11705_, 1.0F, 0.7F);
        tell(owner, owner(wind), Component.m_237113_("WIND FEEDS THE FIRE!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD));
    }

    /** Fed fire jutsu: follow them, and burst into a firestorm where they end. */
    private static void tickFed(ServerLevel level) {
        Iterator<Map.Entry<Entity, Fed>> it = FED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Entity, Fed> e = it.next();
            Entity fire = e.getKey();
            if (fire.m_9236_() != level) {
                continue;
            }
            if (fire.m_6084_()) {
                e.getValue().last = fire.m_20182_();
                continue;
            }
            it.remove();
            firestorm(level, e.getValue().last, e.getValue().owner);
        }
    }

    private static void firestorm(ServerLevel level, Vec3 at, Entity owner) {
        level.m_8767_(ParticleTypes.f_123744_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 120, 2.0D, 1.5D, 2.0D, 0.12D);
        level.m_8767_(ParticleTypes.f_123756_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 30, 2.0D, 1.0D, 2.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123812_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        play(level, at, SoundEvents.f_11705_, 1.5F, 0.5F);
        play(level, at, SoundEvents.f_11913_, 1.0F, 0.8F);
        DamageSource source = level.m_269111_().m_269104_(null, owner);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).m_82400_(FIRESTORM_RADIUS))) {
            if (e == owner || !e.m_6084_() || e.m_20182_().m_82554_(at) > FIRESTORM_RADIUS) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(source, PvpMelee.share(e, FIRESTORM_DAMAGE));
            e.m_20254_(FIRESTORM_BURN);
        }
        if (owner instanceof ServerPlayer p) {
            p.m_5661_(Component.m_237113_("FIRESTORM!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
    }

    private static void tickMud(ServerLevel level) {
        long now = level.m_46467_();
        BlockParticleOption mud = new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_220864_.m_49966_());
        Iterator<Mud> it = MUD.iterator();
        while (it.hasNext()) {
            Mud m = it.next();
            if (m.level() != level) {
                continue;
            }
            if (now > m.until()) {
                it.remove();
                continue;
            }
            if (now % 5 != 0) {
                continue;
            }
            level.m_8767_(mud, m.pos().f_82479_, m.pos().f_82480_ + 0.1D, m.pos().f_82481_, 12, MUD_RADIUS * 0.5D, 0.05D, MUD_RADIUS * 0.5D, 0.0D);
            for (LivingEntity e : level.m_45976_(LivingEntity.class, new net.minecraft.world.phys.AABB(m.pos(), m.pos()).m_82400_(MUD_RADIUS))) {
                if (e != m.owner() && Math.abs(e.m_20186_() - m.pos().f_82480_) < 2.5D) {
                    e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, MUD_SLOWNESS, false, false));
                }
            }
        }
    }

    /** Dripping water on the soaked. */
    private static void tickSoaked(ServerLevel level) {
        long now = level.m_46467_();
        if (now % 4 != 0) {
            return;
        }
        Iterator<Map.Entry<LivingEntity, Long>> it = SOAKED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, Long> e = it.next();
            LivingEntity soaked = e.getKey();
            if (now > e.getValue() || !soaked.m_6084_()) {
                it.remove();
            } else if (soaked.m_9236_() == level) {
                level.m_8767_(ParticleTypes.f_123803_, soaked.m_20185_(), soaked.m_20186_() + soaked.m_20206_() * 0.6D, soaked.m_20189_(),
                        3, 0.25D, 0.4D, 0.25D, 0.0D);
            }
        }
    }

    private static boolean soaked(LivingEntity e) {
        Long until = SOAKED.get(e);
        return until != null && e.m_9236_().m_46467_() <= until || e.m_20070_();
    }

    /** Water jutsu hits soak; lightning jutsu hits on the soaked hit harder and chain to the soaked nearby. */
    private static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target.m_9236_().m_5776_() || chaining || !NinjaCombat.enabled.get()) {
            return;
        }
        DamageSource source = event.getSource();
        ItemJutsu.JutsuEnum.Type t = element(source.m_7640_());
        if (t == WATER) {
            SOAKED.put(target, target.m_9236_().m_46467_() + SOAK_TICKS);
            return;
        }
        if (t != LIGHTNING || !soaked(target)) {
            return;
        }
        event.setAmount(event.getAmount() * SOAKED_LIGHTNING_DAMAGE);
        ServerLevel level = (ServerLevel) target.m_9236_();
        level.m_8767_(ParticleTypes.f_175830_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 30, 0.4D, 0.8D, 0.4D, 0.3D);
        play(level, target.m_20182_(), SoundEvents.f_12089_, 0.8F, 1.4F);
        Entity attacker = source.m_7639_();
        tell(attacker, target, Component.m_237113_("ELECTROCUTED!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD));
        float chained = event.getAmount() * CHAIN_DAMAGE;
        chaining = true;
        try {
            for (LivingEntity e : level.m_45976_(LivingEntity.class, target.m_20191_().m_82400_(CHAIN_RANGE))) {
                if (e == target || e == attacker || !e.m_6084_() || e.m_20270_(target) > CHAIN_RANGE || !soaked(e)) {
                    continue;
                }
                // Sparks along the water from them to the next one.
                Vec3 from = target.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
                Vec3 to = e.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
                for (int i = 0; i <= 8; i++) {
                    Vec3 p = from.m_82549_(to.m_82546_(from).m_82490_(i / 8.0D));
                    level.m_8767_(ParticleTypes.f_175830_, p.f_82479_, p.f_82480_, p.f_82481_, 2, 0.05D, 0.05D, 0.05D, 0.0D);
                }
                e.f_19802_ = 0;
                e.m_6469_(source, chained);
            }
        } finally {
            chaining = false;
        }
    }

    /** The loser of a clash breaking apart, in its element's look. */
    private static void burst(ServerLevel level, Entity e, ItemJutsu.JutsuEnum.Type t) {
        Vec3 at = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
        ParticleOptions particle;
        SoundEvent sound;
        if (t == FIRE) {
            particle = ParticleTypes.f_123755_;
            sound = SoundEvents.f_11937_;
        } else if (t == WATER) {
            particle = ParticleTypes.f_123769_;
            sound = SoundEvents.f_11917_;
        } else if (t == WIND) {
            particle = ParticleTypes.f_123796_;
            sound = SoundEvents.f_12317_;
        } else if (t == LIGHTNING) {
            particle = ParticleTypes.f_175830_;
            sound = SoundEvents.f_12089_;
        } else {
            particle = new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_50493_.m_49966_());
            sound = SoundEvents.f_11993_;
        }
        level.m_8767_(particle, at.f_82479_, at.f_82480_, at.f_82481_, 40, 0.6D, 0.6D, 0.6D, 0.15D);
        play(level, at, sound, 1.0F, 1.0F);
    }

    private static void play(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static void tell(Entity a, Entity b, Component msg) {
        for (Entity e : new Entity[] {a, b}) {
            if (e instanceof ServerPlayer p) {
                p.m_5661_(msg, true);
            }
        }
    }
}
