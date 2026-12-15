package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import net.narutomod.entity.EntitySusanooBase;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Madara's Susanoo moves: riding ShinobiCraft's Susanoo with Madara's EMS on (MadaraEMS keys), sized by how big the
 * Susanoo is (the winged Perfect Susanoo is about 25 tall, the clothed one 9).
 * - Mountain Cleaver (Jutsu 1): a 1.5 s windup (chakra pours into the raised sword, the ground rumbles), then the chop
 *   lands with a crater and a shockwave and a vertical slash flies about 270 blocks straight ahead, splitting the land
 *   (17 wide, from under the Susanoo's feet to 1.3 times its height) and hitting everyone it passes.
 * - M1: the Susanoo's sword swings (slice, then chop), with sword sounds.
 * Madara's Susanoo always shows its sword (keepSword: ShinobiCraft only shows one while you hold a sword, and stops its
 * own sword_slice/sword_chop on any other Susanoo, so ours are copies: ninjatools:susanoo_slice/susanoo_chop).
 * - Twin Blade Spin (Jutsu 3; sneaking would leave the Susanoo): both of SC's sword swings back to back and a ring of blades around the Susanoo:
 *   everyone within reach is hit and thrown outwards.
 * - Susanoo Grab (the grab key, NinjaNet.GRAB): the Susanoo's hand closes on whoever you aim at, holds them up in front of it and crushes
 *   them (GRAB_SHARE in pulses), then hurls them where you look.
 * Each costs a share of max chakra and has its own cooldown. Jutsu damage: /playerdamage scales it, armor doesn't.
 * Logged as "[ninjatools/madara]".
 *
 * SRG names: m_262824_ SoundEvent.createVariableRangeEvent, f_20911_ swinging, f_20913_ swingTime, m_217043_ getRandom,
 * m_188501_ nextFloat, m_20202_ getVehicle, m_20206_ getBbHeight, m_146908_ getYRot, m_20154_ getLookAngle, m_6674_ swing,
 * m_6469_ hurt, f_19802_ invulnerableTime, m_21233_ getMaxHealth, m_20256_ setDeltaMovement, f_19864_ hurtMarked,
 * m_6021_ teleportTo, m_8055_ getBlockState, m_60800_ getDestroySpeed, m_60795_ isAir, m_7731_ setBlock, m_46796_
 * levelEvent, m_49956_ Block.getId, m_8767_ sendParticles, m_6263_ playSound, m_45976_ getEntitiesOfClass.
 */
final class MadaraSusanoo {
    static final Logger LOG = LogManager.getLogger("ninjatools/madara");
    /** Sword sounds (res/assets/ninjatools/sounds/slash: BleachCraft's, which the user has installed elsewhere). */
    private static final SoundEvent SLICE = sound("susanoo_slice");
    private static final SoundEvent CHOP = sound("susanoo_chop");
    private static final SoundEvent CLEAVE = sound("susanoo_cleave");
    private static final SoundEvent CLEAVE_FRONT = sound("susanoo_cleave_front");
    private static final SoundEvent SPIN = sound("susanoo_spin");
    private static final SoundEvent HIT = sound("slash_hit");
    private static final String SLICE_ANIM = "ninjatools:susanoo_slice";
    private static final String CHOP_ANIM = "ninjatools:susanoo_chop";
    /** M1 swings: at most one every SWING_GAP ticks (the clip is 8 ticks). */
    private static final int SWING_GAP = 7;
    private static final int CLEAVE_WINDUP = 30;
    /** The chop clip is 8 ticks: started this long before the release, the sword lands as the slash goes out. */
    private static final int CHOP_LEAD = 8;
    private static final int CLEAVE_TICKS = 60;
    private static final double CLEAVE_SPEED = 4.5D;
    /** Half the slash's thickness (blocks either side of its line). */
    private static final int CLEAVE_HALF_WIDTH = 8;
    private static final int CLEAVE_DEPTH = 8;
    private static final float CLEAVE_SHARE = 0.35F;
    private static final double CLEAVE_CHAKRA = 0.2D;
    private static final long CLEAVE_COOLDOWN = 400L;
    private static final float SPIN_SHARE = 0.18F;
    private static final double SPIN_CHAKRA = 0.1D;
    private static final long SPIN_COOLDOWN = 200L;
    private static final int GRAB_HOLD = 36;
    private static final int GRAB_PULSE = 6;
    private static final float GRAB_SHARE = 0.24F;
    private static final double GRAB_CHAKRA = 0.1D;
    private static final long GRAB_COOLDOWN = 240L;
    private static final double THROW = 3.6D;

    private record Ready(UUID who, String move) {
    }

    private static final Map<Ready, Long> READY_AT = new HashMap<>();

    private static final class Cleave {
        final ServerPlayer p;
        final EntitySusanooBase sus;
        final Vec3 dir;
        final double height;
        final int colour;
        final Set<LivingEntity> hit = new HashSet<>();
        Vec3 at;
        double r;
        int t;
        int broken;

        Cleave(ServerPlayer p, EntitySusanooBase sus, Vec3 dir, double height, int colour) {
            this.p = p;
            this.sus = sus;
            this.dir = dir;
            this.height = height;
            this.colour = colour;
        }
    }

    private static final class Grab {
        final ServerPlayer p;
        final EntitySusanooBase sus;
        final LivingEntity target;
        int t;
        float dealt;

        Grab(ServerPlayer p, EntitySusanooBase sus, LivingEntity target) {
            this.p = p;
            this.sus = sus;
            this.target = target;
        }
    }

    private static final List<Cleave> CLEAVES = new ArrayList<>();
    private static final List<Grab> GRABS = new ArrayList<>();

    private static final Map<UUID, Long> LAST_SWING = new HashMap<>();
    private static final Map<UUID, Boolean> CHOP_NEXT = new HashMap<>();

    private MadaraSusanoo() {
    }

    private static SoundEvent sound(String name) {
        return SoundEvent.m_262824_(new ResourceLocation("ninjatools", name));
    }

    private static void play(Entity at, SoundEvent sound, float volume, float pitch) {
        at.m_9236_().m_6263_(null, at.m_20185_(), at.m_20186_() + at.m_20206_() * 0.5D, at.m_20189_(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(MadaraSusanoo::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(MadaraSusanoo::keepSword);
    }

    /**
     * ShinobiCraft shows a Susanoo's sword only while its summoner holds a sword (EntitySusanooBase.showHeldWeapons, every
     * tick); Madara's always has one. The rider ticks right after its Susanoo, before the change is sent out. Itachi's
     * Susanoo (ItachiSusanoo) swings its Totsuka Sword the same way on M1, with the same animations and sounds.
     */
    private static void keepSword(TickEvent.PlayerTickEvent event) {
        boolean madara = MadaraEMS.wearing(event.player);
        if (event.phase != TickEvent.Phase.END || event.player.m_9236_().f_46443_ || !madara && !ShisuiMangekyo.wearing(event.player) && !ItachiSusanoo.wearing(event.player)) {
            return;
        }
        EntitySusanooBase sus = susanoo(event.player);
        if (sus == null) {
            return;
        }
        // Itachi's holds the Totsuka Sword instead of ShinobiCraft's sword.
        if (madara && !sus.shouldShowSword()) {
            sus.setShowSword(true);
        }
        // M1: the sword swings, slice then chop (ShinobiCraft's own swing only plays for a sword held in your hand).
        Player p = event.player;
        long now = p.m_9236_().m_46467_();
        if (p.f_20911_ && p.f_20913_ <= 1 && now - LAST_SWING.getOrDefault(p.m_20148_(), 0L) >= SWING_GAP) {
            LAST_SWING.put(p.m_20148_(), now);
            boolean chop = CHOP_NEXT.getOrDefault(p.m_20148_(), false);
            CHOP_NEXT.put(p.m_20148_(), !chop);
            NinjaCombat.animate(sus, chop ? CHOP_ANIM : SLICE_ANIM, 1.0F);
            play(sus, chop ? CHOP : SLICE, 2.5F, 0.75F + p.m_217043_().m_188501_() * 0.15F);
        }
    }

    static EntitySusanooBase susanoo(Player p) {
        return p.m_20202_() instanceof EntitySusanooBase s ? s : null;
    }

    static int colour(EntitySusanooBase s) {
        int c = s.getFlameColor() & 0xFFFFFF;
        return c != 0 ? c : 0x7A3FD0;
    }

    static ParticleOptions dust(int rgb, float size) {
        return new DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255.0F, (rgb >> 8 & 255) / 255.0F, (rgb & 255) / 255.0F), size);
    }

    /** Cooldown and chakra; false (with a message) if not now. */
    static boolean pay(ServerPlayer p, String move, long cooldown, double share) {
        long now = p.m_9236_().m_46467_();
        Ready key = new Ready(p.m_20148_(), move);
        Long ready = READY_AT.get(key);
        if (ready != null && now < ready) {
            p.m_5661_(Component.m_237113_(move + ": " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * share;
        if (chakra.getAmount() < cost) {
            p.m_5661_(Component.m_237113_(move + ": not enough chakra").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        chakra.set(chakra.getAmount() - cost);
        READY_AT.put(key, now + cooldown);
        Cooldowns.startFixed(p, move, cooldown);
        p.m_5661_(Component.m_237113_(move.toUpperCase()).m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        return true;
    }

    static void hurt(ServerPlayer p, LivingEntity target, float share) {
        target.f_19802_ = 0;
        target.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(p, p), Math.max(4.0F, PvpMelee.share(target, share)));
    }

    static boolean foe(ServerPlayer p, EntitySusanooBase sus, LivingEntity e) {
        return e != p && e != sus && e.m_6084_() && !e.m_7307_(p) && !(e instanceof EntitySusanooBase other && other.getOwnerPlayer() == p)
                && !(e instanceof ServerPlayer sp && (sp.m_5833_() || sp.m_7500_()));
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.f_82479_, 0.0D, v.f_82481_);
        return f.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : f.m_82541_();
    }

    // ---- Mountain Cleaver -----------------------------------------------------------------------------

    static void cleaver(ServerPlayer p) {
        EntitySusanooBase sus = susanoo(p);
        if (sus == null || !pay(p, "Mountain Cleaver", CLEAVE_COOLDOWN, CLEAVE_CHAKRA)) {
            return;
        }
        // Rebuilt 4.239: the crescent that cleaves mountains (MountainCleaver). The old trench code below is unused.
        if (sus != null) {
            MountainCleaver.start(p, sus);
            return;
        }
        Vec3 dir = flat(p.m_20154_());
        Cleave c = new Cleave(p, sus, dir, Math.max(12.0D, sus.m_20206_() * 1.3D), colour(sus));
        c.at = sus.m_20182_().m_82549_(dir.m_82490_(sus.m_20205_() * 0.5D + 2.0D));
        CLEAVES.add(c);
        NinjaSounds.at(sus, NinjaSounds.SUSANOO_ATTACK, 4.0F, 0.8F);
        LOG.info("Mountain Cleaver windup: {} (Susanoo {} tall, slash {} tall)", p.m_7755_().getString(),
                String.format("%.1f", sus.m_20206_()), String.format("%.1f", c.height));
    }

    /**
     * The windup: chakra pours in from all around into the raised sword (a shrinking, thickening swirl), the ground
     * rumbles harder and harder, and CHOP_LEAD ticks before the end the sword comes down.
     */
    private static void windup(ServerLevel level, Cleave c) {
        float f = c.t / (float) CLEAVE_WINDUP;
        Vec3 tip = c.sus.m_20182_().m_82520_(0.0D, c.sus.m_20206_() * 1.1D, 0.0D);
        double r = 3.0D + 14.0D * (1.0D - f);
        for (int i = 0; i < 6 + (int) (f * 18.0F); i++) {
            double a = (c.t * 0.35D) + i * 2.399D, y = (i % 7 - 3) * r * 0.25D;
            Vec3 pt = tip.m_82520_(Math.cos(a) * r, y, Math.sin(a) * r);
            Vec3 in = tip.m_82546_(pt).m_82490_(0.12D);
            // count 0: the spread values are the particle's motion, so it flies in toward the sword.
            level.m_8767_(dust(c.colour, 2.5F + 2.5F * f), pt.f_82479_, pt.f_82480_, pt.f_82481_, 0, in.f_82479_, in.f_82480_, in.f_82481_, 1.0D);
        }
        level.m_8767_(dust(c.colour, 4.0F), tip.f_82479_, tip.f_82480_, tip.f_82481_, 2 + (int) (f * 12.0F), 0.8D + f, 0.8D + f, 0.8D + f, 0.0D);
        // Dust kicked up around the Susanoo's feet.
        Vec3 feet = c.sus.m_20182_();
        double fr = c.sus.m_20205_() * 0.6D + 2.0D;
        level.m_8767_(ParticleTypes.f_123796_, feet.f_82479_, feet.f_82480_ + 0.3D, feet.f_82481_, 4 + (int) (f * 8.0F), fr, 0.2D, fr, 0.05D);
        if (c.t % 6 == 1) {
            level.m_6263_(null, feet.f_82479_, feet.f_82480_, feet.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 1.0F + 2.0F * f, 0.35F + 0.15F * f);
            shakeNear(level, feet, 30.0D, 0.5F + 1.5F * f);
        }
        if (c.t == 1) {
            play(c.sus, CLEAVE, 4.0F, 0.5F);
        }
        if (c.t == CLEAVE_WINDUP - CHOP_LEAD) {
            NinjaCombat.animate(c.sus, CHOP_ANIM, 1.0F);
            c.sus.m_6674_(InteractionHand.MAIN_HAND);
            play(c.sus, CLEAVE, 6.0F, 0.7F);
        }
    }

    /** The sword hits the ground: a crater, a flash, a ring of dust and a shockwave everyone nearby feels. */
    private static void impact(ServerLevel level, Cleave c) {
        int crater = (int) Math.max(6.0D, Math.min(16.0D, c.sus.m_20206_() * 0.5D));
        // Where the sword tip lands, far enough out that the Susanoo isn't standing in its own crater.
        Vec3 at = c.at.m_82549_(c.dir.m_82490_(crater * 0.7D));
        new EventSphericalExplosion(Craters.on(level), c.p, (int) at.f_82479_, (int) at.f_82480_, (int) at.f_82481_, crater, 0L, 0.0F);
        level.m_8767_(ParticleTypes.f_123747_, at.f_82479_, at.f_82480_ + 2.0D, at.f_82481_, 3, 1.0D, 1.0D, 1.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123812_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 4, crater * 0.4D, 1.0D, crater * 0.4D, 0.0D);
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2.0D * i / 48.0D;
            level.m_8767_(ParticleTypes.f_123796_, at.f_82479_ + Math.cos(a) * 2.0D, at.f_82480_ + 0.5D, at.f_82481_ + Math.sin(a) * 2.0D,
                    0, Math.cos(a) * 1.6D, 0.05D, Math.sin(a) * 1.6D, 1.0D);
        }
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 10.0F, 0.45F);
        NinjaSounds.at(c.sus, at, NinjaSounds.SUSANOO_IMPACT, 8.0F, 0.8F);
        shakeNear(level, at, 100.0D, 6.0F);
        LOG.info("Mountain Cleaver lands: crater {}", crater);
    }

    /** Screen shake for every player within `radius`, weaker with distance. */
    static void shakeNear(ServerLevel level, Vec3 at, double radius, float amount) {
        for (ServerPlayer o : level.m_6907_()) {
            double d = o.m_20182_().m_82554_(at);
            if (d < radius) {
                NinjaNet.shake(o, amount * (float) (1.0D - d / radius * 0.7D));
            }
        }
    }

    /**
     * After the windup, a vertical slash flying straight ahead for CLEAVE_TICKS ticks (about 270 blocks): it splits the land, a cut
     * CLEAVE_HALF_WIDTH * 2 + 1 wide from CLEAVE_DEPTH under the Susanoo's feet up to the slash's height (but bedrock-hard
     * blocks and fluids), and hits everyone it passes once, throwing them aside.
     */
    private static boolean tickCleave(Cleave c) {
        ServerLevel level = (ServerLevel) c.p.m_9236_();
        c.t++;
        if (c.t <= CLEAVE_WINDUP) {
            windup(level, c);
            return false;
        }
        if (c.t == CLEAVE_WINDUP + 1) {
            impact(level, c);
        }
        if (c.t > CLEAVE_WINDUP + CLEAVE_TICKS || !c.p.m_6084_()) {
            LOG.info("Mountain Cleaver done: {} blocks split, {} hit", c.broken, c.hit.size());
            return true;
        }
        Vec3 side = new Vec3(-c.dir.f_82481_, 0.0D, c.dir.f_82479_);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.f_50016_.m_49966_();
        int y0 = (int) Math.floor(c.at.f_82480_) - CLEAVE_DEPTH, y1 = (int) Math.floor(c.at.f_82480_ + c.height);
        Set<Long> done = new HashSet<>();
        for (double s = 0.0D; s < CLEAVE_SPEED; s += 0.5D) {
            Vec3 at = c.at.m_82549_(c.dir.m_82490_(s));
            for (double w = -CLEAVE_HALF_WIDTH; w <= CLEAVE_HALF_WIDTH; w += 0.5D) {
                int x = (int) Math.floor(at.f_82479_ + side.f_82479_ * w), z = (int) Math.floor(at.f_82481_ + side.f_82481_ * w);
                if (!done.add(((long) x << 32) ^ (z & 0xFFFFFFFFL))) {
                    continue;
                }
                for (int y = y0; y <= y1; y++) {
                    pos.m_122178_(x, y, z);
                    BlockState st = level.m_8055_(pos);
                    if (st.m_60795_() || !st.m_60819_().m_76178_()) {
                        continue;
                    }
                    float hard = st.m_60800_(level, pos);
                    if (hard < 0.0F || hard > 50.0F) {
                        continue;
                    }
                    if ((c.broken & 15) == 0) {
                        level.m_46796_(2001, pos, Block.m_49956_(st));
                    }
                    level.m_7731_(pos, air, 2 | 16);
                    c.broken++;
                }
            }
        }
        // The blade: crescents of light standing on edge across its whole width, leaning forward at the top.
        for (int w = -CLEAVE_HALF_WIDTH; w <= CLEAVE_HALF_WIDTH; w += 4) {
            Vec3 base = c.at.m_82549_(side.m_82490_(w));
            for (int i = 0; i <= 16; i++) {
                double a = Math.PI * i / 16.0D;
                double up = (1.0D - Math.cos(a)) * 0.5D * (c.height + 4.0D) - 4.0D;
                double fwd = Math.sin(a) * c.height * 0.2D;
                Vec3 pt = base.m_82549_(c.dir.m_82490_(fwd)).m_82520_(0.0D, up, 0.0D);
                level.m_8767_(dust(c.colour, 4.0F), pt.f_82479_, pt.f_82480_, pt.f_82481_, 2, 0.6D, 0.6D, 0.6D, 0.0D);
                if (i % 4 == 0 && w == 0) {
                    level.m_8767_(ParticleTypes.f_123766_, pt.f_82479_, pt.f_82480_, pt.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
            }
        }
        // Rubble thrown up along both edges of the cut, and the ground shaking under anyone near it.
        if (c.t % 2 == 0) {
            for (int edge = -1; edge <= 1; edge += 2) {
                Vec3 e = c.at.m_82549_(side.m_82490_(edge * (CLEAVE_HALF_WIDTH + 1.0D)));
                level.m_8767_(ParticleTypes.f_123813_, e.f_82479_, e.f_82480_, e.f_82481_, 2, 1.5D, 1.0D, 1.5D, 0.0D);
            }
        }
        if (c.t % 4 == 0) {
            shakeNear(level, c.at, 40.0D, 2.0F);
        }
        level.m_8767_(ParticleTypes.f_123796_, c.at.f_82479_, c.at.f_82480_, c.at.f_82481_, 10, 2.0D, 0.5D, 2.0D, 0.15D);
        if (c.t % 5 == 0) {
            level.m_8767_(ParticleTypes.f_123812_, c.at.f_82479_, c.at.f_82480_ + 1.0D, c.at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.m_6263_(null, c.at.f_82479_, c.at.f_82480_, c.at.f_82481_, CLEAVE_FRONT, SoundSource.PLAYERS, 4.0F, 0.6F);
        }
        // Everyone in its path, once: thrown off to the side it passes.
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(c.at.f_82479_ - CLEAVE_HALF_WIDTH - 2.0D, y0 - 2.0D,
                c.at.f_82481_ - CLEAVE_HALF_WIDTH - 2.0D, c.at.f_82479_ + CLEAVE_HALF_WIDTH + 2.0D, y1 + 3.0D,
                c.at.f_82481_ + CLEAVE_HALF_WIDTH + 2.0D).m_82369_(c.dir.m_82490_(CLEAVE_SPEED));
        for (LivingEntity e : level.m_45976_(LivingEntity.class, box)) {
            if (foe(c.p, c.sus, e) && c.hit.add(e)) {
                hurt(c.p, e, CLEAVE_SHARE);
                double away = e.m_20182_().m_82546_(c.at).m_82526_(side) >= 0.0D ? 1.0D : -1.0D;
                e.m_20256_(side.m_82490_(away * 3.5D).m_82520_(0.0D, 1.2D, 0.0D));
                e.f_19864_ = true;
                NinjaCombat.trackLaunch(c.p, e);
                play(e, HIT, 2.0F, 0.8F);
                HitSounds.heavy(e, 1.0F);
                NinjaNet.shake(e, 5.0F);
                level.m_8767_(ParticleTypes.f_123813_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.5D, e.m_20189_(), 3, 0.5D, 0.5D, 0.5D, 0.0D);
                LOG.info("Mountain Cleaver hits {}", e.m_7755_().getString());
            }
        }
        c.at = c.at.m_82549_(c.dir.m_82490_(CLEAVE_SPEED));
        return false;
    }

    // ---- Twin Blade Spin ------------------------------------------------------------------------------

    static void spin(ServerPlayer p) {
        EntitySusanooBase sus = susanoo(p);
        if (sus == null || !pay(p, "Twin Blade Spin", SPIN_COOLDOWN, SPIN_CHAKRA)) {
            return;
        }
        // Rebuilt 4.240: a real spin (TwinBladeSpin). The old instant ring below is unused.
        if (sus != null) {
            TwinBladeSpin.start(p, sus);
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        NinjaCombat.animate(sus, SLICE_ANIM, 1.4F);
        sus.m_6674_(InteractionHand.MAIN_HAND);
        play(sus, SPIN, 5.0F, 0.8F);
        NinjaSounds.at(sus, NinjaSounds.SUSANOO_ATTACK2, 4.0F, 1.0F);
        double reach = sus.m_20205_() * 0.5D + sus.m_20206_() * 0.55D + 3.0D;
        Vec3 c = sus.m_20182_();
        int rgb = colour(sus);
        for (int ring = 0; ring < 3; ring++) {
            double r = reach * (0.5D + ring * 0.25D);
            for (int i = 0; i < 48; i++) {
                double a = Math.PI * 2.0D * i / 48.0D;
                double x = c.f_82479_ + Math.cos(a) * r, z = c.f_82481_ + Math.sin(a) * r, y = c.f_82480_ + sus.m_20206_() * 0.4D;
                level.m_8767_(dust(rgb, 3.0F), x, y, z, 1, 0.1D, 0.3D, 0.1D, 0.0D);
                if (i % 4 == 0) {
                    level.m_8767_(ParticleTypes.f_123766_, x, y, z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
            }
        }
        NinjaCombat.scSound(sus, "windblast", SoundEvents.f_12317_, 4.0F, 0.7F);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 4.0F, 0.5F);
        int n = 0;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, sus.m_20191_().m_82400_(reach))) {
            if (!foe(p, sus, e) || e.m_20182_().m_82554_(c) > reach + 1.0D) {
                continue;
            }
            hurt(p, e, SPIN_SHARE);
            Vec3 out = flat(e.m_20182_().m_82546_(c));
            e.m_20256_(out.m_82490_(2.4D).m_82520_(0.0D, 0.7D, 0.0D));
            e.f_19864_ = true;
            NinjaCombat.trackLaunch(p, e);
            play(e, HIT, 2.0F, 0.9F);
            n++;
        }
        NinjaNet.shake(p, 1.5F);
        LOG.info("Twin Blade Spin: {} hits {} within {}", p.m_7755_().getString(), n, String.format("%.1f", reach));
    }

    // ---- Susanoo Grab ---------------------------------------------------------------------------------

    static void grab(ServerPlayer p) {
        EntitySusanooBase sus = susanoo(p);
        if (sus == null) {
            return;
        }
        double reach = sus.m_20206_() * 1.2D + 8.0D;
        LivingEntity target = inFront(p, sus, reach);
        if (target == null) {
            p.m_5661_(Component.m_237113_("Susanoo Grab: no one in front of you").m_130940_(ChatFormatting.GRAY), true);
            LOG.info("Susanoo Grab: {} found no one within {} in front", p.m_7755_().getString(), String.format("%.1f", reach));
            return;
        }
        if (!pay(p, "Susanoo Grab", GRAB_COOLDOWN, GRAB_CHAKRA)) {
            return;
        }
        sus.m_6674_(InteractionHand.MAIN_HAND);
        GRABS.removeIf(g -> g.p == p || g.target == target);
        GRABS.add(new Grab(p, sus, target));
        NinjaCombat.scSound(target, "bonecrack", SoundEvents.f_11668_, 2.0F, 0.6F);
        NinjaSounds.at(sus, NinjaSounds.SUSANOO_RIB, 3.0F, 0.9F);
        LOG.info("Susanoo Grab: {} grabs {} ({} away)", p.m_7755_().getString(), target.m_7755_().getString(),
                String.format("%.1f", p.m_20270_(target)));
    }

    /**
     * Whoever is most in front of you, within reach of the Susanoo's hand. Only the way you face counts, not how far up or
     * down you look: from up in a Susanoo, a player on the ground is a tiny target.
     */
    static LivingEntity inFront(ServerPlayer p, EntitySusanooBase sus, double reach) {
        Vec3 dir = flat(p.m_20154_());
        Vec3 c = sus.m_20182_();
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, sus.m_20191_().m_82400_(reach))) {
            if (!foe(p, sus, e)) {
                continue;
            }
            Vec3 off = e.m_20182_().m_82546_(c);
            Vec3 flatOff = new Vec3(off.f_82479_, 0.0D, off.f_82481_);
            double d = Math.sqrt(flatOff.m_82556_());
            if (d > reach || Math.abs(off.f_82480_) > reach) {
                continue;
            }
            double facing = d < 1.0E-3D ? 1.0D : flatOff.m_82490_(1.0D / d).m_82526_(dir);
            if (facing < 0.5D) {
                continue;
            }
            // Nearer and more in line wins.
            double score = d * (2.0D - facing);
            if (score < bestScore) {
                best = e;
                bestScore = score;
            }
        }
        return best;
    }

    /** In front of the Susanoo at chest height, where its hand is. */
    private static Vec3 hand(EntitySusanooBase sus, Vec3 dir) {
        return sus.m_20182_().m_82549_(dir.m_82490_(sus.m_20205_() * 0.5D + sus.m_20206_() * 0.2D + 1.0D))
                .m_82520_(0.0D, sus.m_20206_() * 0.45D, 0.0D);
    }

    private static boolean tickGrab(Grab g) {
        ServerLevel level = (ServerLevel) g.p.m_9236_();
        LivingEntity t = g.target;
        if (!t.m_6084_() || !g.p.m_6084_() || g.sus.m_213877_() || t.m_9236_() != level) {
            LOG.info("Susanoo Grab ended early (dealt {})", String.format("%.2f", g.dealt));
            return true;
        }
        g.t++;
        Vec3 dir = flat(g.p.m_20154_());
        if (g.t <= GRAB_HOLD) {
            Vec3 at = hand(g.sus, dir).m_82520_(0.0D, -t.m_20206_() * 0.5D, 0.0D);
            t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
            t.m_20256_(Vec3.f_82478_);
            t.f_19864_ = true;
            t.m_183634_();
            level.m_8767_(dust(colour(g.sus), 2.5F), at.f_82479_, at.f_82480_ + t.m_20206_() * 0.5D, at.f_82481_, 4, 0.8D, 0.8D, 0.8D, 0.0D);
            if (g.t % GRAB_PULSE == 0) {
                float share = GRAB_SHARE / (GRAB_HOLD / GRAB_PULSE);
                g.dealt += share;
                hurt(g.p, t, share);
                NinjaCombat.scSound(t, "bonecrack", SoundEvents.f_11668_, 1.5F, 0.6F + g.t / 80.0F);
                NinjaNet.shake(g.p, 0.8F);
                if (t instanceof ServerPlayer tp) {
                    NinjaNet.shake(tp, 1.5F);
                }
            }
            return false;
        }
        // Hurl them where you look.
        Vec3 look = g.p.m_20154_();
        t.m_20256_(new Vec3(look.f_82479_ * THROW, Math.max(0.4D, look.f_82480_ * THROW + 0.6D), look.f_82481_ * THROW));
        t.f_19864_ = true;
        g.sus.m_6674_(InteractionHand.MAIN_HAND);
        NinjaCombat.trackLaunch(g.p, t);
        level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 3.0F, 0.5F);
        NinjaSounds.at(t, NinjaSounds.SUSANOO_IMPACT, 3.0F, 1.0F);
        LOG.info("Susanoo Grab: hurled {} (crushed for {} of max health)", t.m_7755_().getString(), String.format("%.2f", g.dealt));
        return true;
    }

    static boolean grabbing(LivingEntity e) {
        for (Grab g : GRABS) {
            if (g.target == e) {
                return true;
            }
        }
        return false;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        CLEAVES.removeIf(MadaraSusanoo::tickCleave);
        GRABS.removeIf(MadaraSusanoo::tickGrab);
    }
}
