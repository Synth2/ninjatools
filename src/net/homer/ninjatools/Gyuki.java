package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Gyuki's Ultimate (Ultimates.TENTACLE_BOMB, the Eight-Tails): TENTACLE BOMB.
 * 1. Ink bursts round them and Gyuki's own tentacles (drawn on the client, GyukiClient: ShinobiCraft's ModelEightTails
 *    tail chains in eighttails.png) burst out of the ground in a ring of RING blocks round them, one after another.
 * 2. GRAB: all 8 whip over and down onto them (a cage of arches), squeeze.
 * 3. LIFT: the tentacles straighten up, carrying them up between the tips; SLAM: they whip down and drive them into the
 *    ground (a crater). The tentacles sink back into the ground.
 * 4. BOMB: you raise a Tailed Beast Bomb over your head (ShinobiCraft's own, TailedBeastArrow.HeldBomb), growing, and
 *    throw it: it flies into them and goes off (a crater, OrbClient.BIJUDAMA, everyone near thrown).
 * The tentacles' bend (theta) and how far underground they are (sink) follow one timeline, here, used by both sides; the
 * server holds the target where the tips meet (uniform curve: reach rho*(1-cos theta), height rho*sin theta, rho = L/theta).
 * Needs Gyuki (eight tails) and its cloak. You're safe from the blasts and the fall. Logged as "[ninjatools/gyuki]".
 *
 * SRG names: m_6021_ teleportTo, m_20334_ setDeltaMovement, f_19864_ hurtMarked, m_6924_ getHeight, m_8767_ sendParticles,
 * m_146884_ setPos(Vec3), m_7967_ addFreshEntity, m_146870_ discard, m_255391_ explode.
 */
final class Gyuki {
    private static final Logger LOG = LogManager.getLogger("ninjatools/gyuki");
    static final int TENTACLES = 8;
    /** Tentacle scale (ShinobiCraft's model units) and its length in blocks (8 segments of 7 pixels). */
    static final float SCALE = 4.0F;
    static final double LENGTH = 8 * 7 / 16.0D * SCALE;
    /** Bases this far out round them: at theta = pi a tip lands right on them (reach 2L/pi). */
    static final double RING = 2.0D * LENGTH / Math.PI;
    // Timeline (ticks).
    static final int EMERGE_FROM = 2;
    static final int EMERGE = 6;
    static final int GRAB_FROM = 14;
    static final int GRAB_TO = 22;
    static final int LIFT_FROM = 30;
    static final int LIFT_TO = 44;
    static final int SLAM_TO = 47;
    static final int RETRACT_FROM = 56;
    static final int RETRACT_TO = 68;
    static final int LIFE = 70;
    private static final int BOMB_FROM = SLAM_TO;
    private static final int BOMB_THROW = 76;
    private static final float BOMB_SIZE = 5.0F;
    private static final double BOMB_SPEED = 3.0D;
    private static final int MAX_AGE = 160;
    private static final float GRAB_RAW = 20.0F;
    private static final float SQUEEZE_RAW = 10.0F;
    private static final float SLAM_RAW = 80.0F;
    private static final float BOMB_RAW = 160.0F;
    private static final float SPLASH_RAW = 50.0F;
    private static final double SPLASH_R = 22.0D;
    private static final int SLAM_CRATER = 6;
    private static final int BOMB_CRATER = 16;
    private static final float ORB_RADIUS = 34.0F;
    private static final long SAFE = 60L;
    private static final double SEEN = 192.0D;

    /** How bent a tentacle is at this point in the timeline (0 = straight up, pi = arched right over onto them). */
    static double theta(float age) {
        if (age < GRAB_FROM) {
            return 0.35D;
        }
        if (age < GRAB_TO) {
            double t = (age - GRAB_FROM) / (double) (GRAB_TO - GRAB_FROM);
            return 0.35D + (Math.PI - 0.35D) * t * t;
        }
        if (age < LIFT_FROM) {
            return Math.PI;
        }
        if (age < LIFT_TO) {
            double t = (age - LIFT_FROM) / (double) (LIFT_TO - LIFT_FROM);
            return Math.PI - Math.PI / 2.0D * (1.0D - (1.0D - t) * (1.0D - t));
        }
        if (age < SLAM_TO) {
            double t = (age - LIFT_TO) / (double) (SLAM_TO - LIFT_TO);
            return Math.PI / 2.0D + Math.PI / 2.0D * t * t;
        }
        if (age < RETRACT_FROM) {
            return Math.PI;
        }
        double t = Math.min(1.0D, (age - RETRACT_FROM) / (double) (RETRACT_TO - RETRACT_FROM));
        return Math.PI - (Math.PI - 0.6D) * t;
    }

    /** How far underground tentacle k is (1 = all the way under, 0 = fully out). */
    static double sink(float age, int k) {
        float from = EMERGE_FROM + k;
        if (age < from) {
            return 1.0D;
        }
        if (age < from + EMERGE) {
            double t = (age - from) / EMERGE;
            return (1.0D - t) * (1.0D - t);
        }
        if (age < RETRACT_FROM) {
            return 0.0D;
        }
        return Math.min(1.0D, (age - RETRACT_FROM) / (double) (RETRACT_TO - RETRACT_FROM));
    }

    /** Height of the tips above the ground at this bend. */
    static double tipHeight(double theta) {
        double rho = LENGTH / Math.max(0.05D, theta);
        return rho * Math.sin(theta);
    }

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final Vec3 centre;
        final int ground;
        int age;
        TailedBeastArrow.HeldBomb bomb;
        Vec3 bombAt;
        boolean slammed;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
            this.ground = level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(t.m_20185_()), (int) Math.floor(t.m_20189_()));
            this.centre = new Vec3(t.m_20185_(), ground, t.m_20189_());
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private Gyuki() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Gyuki::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, Gyuki::onAttacked);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 8 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        ULTS.add(u);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(u.centre) < SEEN) {
                NinjaNet.gyuki(o, u.centre.f_82479_, u.ground, u.centre.f_82481_, LIFE);
            }
        }
        NinjaCombat.holdPose(p, "ninjatools:sand_reach");
        p.m_5661_(Component.m_237113_("TENTACLE BOMB").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), true);
        NinjaCombat.scSound(u.level, p.m_20182_(), "gyuki_roar", SoundEvents.f_12441_, 5.0F, 1.0F);
        u.level.m_8767_(ParticleTypes.f_123765_, t.m_20185_(), t.m_20186_() + 0.5D, t.m_20189_(), 120, 2.5D, 0.5D, 2.5D, 0.15D);
        u.level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_12441_, SoundSource.PLAYERS, 4.0F, 0.5F);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("Something moves under the ground...").m_130940_(ChatFormatting.DARK_PURPLE), true);
        }
        LOG.info("{} on {} at {} blocks, ring {}", p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.1f", p.m_20270_(t)),
                String.format("%.1f", RING));
    }

    private static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        Long until = SAFE_UNTIL.get(p);
        if (until == null || p.m_9236_().m_46467_() > until) {
            return;
        }
        DamageSource src = event.getSource();
        if (src.m_276093_(DamageTypes.f_268612_) || src.m_276093_(DamageTypes.f_268659_) || src.m_276093_(DamageTypes.f_268565_)
                || src.m_276093_(DamageTypes.f_268448_) || src.m_276093_(DamageTypes.f_268671_) || src.m_7639_() == p) {
            event.setCanceled(true);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            SAFE_UNTIL.put(u.p, u.level.m_46467_() + SAFE);
            try {
                tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Tentacle Bomb failed", ex);
                u.done = true;
            }
            if (u.done) {
                end(u);
                it.remove();
            }
        }
    }

    private static void tick(Ult u) {
        u.age++;
        if (!u.p.m_6084_() || u.p.m_9236_() != u.level || u.age > MAX_AGE) {
            u.done = true;
            return;
        }
        LivingEntity t = u.t;
        float age = u.age;
        // Tentacles bursting out of the ground: dirt and ink at each base.
        for (int k = 0; k < TENTACLES; k++) {
            if (u.age == EMERGE_FROM + k || u.age == RETRACT_FROM + k) {
                Vec3 b = base(u, k);
                BlockPos below = BlockPos.m_274561_(b.f_82479_, b.f_82480_ - 1.0D, b.f_82481_);
                u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, u.level.m_8055_(below)), b.f_82479_, b.f_82480_ + 0.5D, b.f_82481_,
                        40, 1.0D, 0.5D, 1.0D, 0.2D);
                u.level.m_8767_(ParticleTypes.f_123765_, b.f_82479_, b.f_82480_ + 1.0D, b.f_82481_, 15, 0.6D, 1.0D, 0.6D, 0.1D);
                u.level.m_6263_(null, b.f_82479_, b.f_82480_, b.f_82481_, SoundEvents.f_144206_, SoundSource.PLAYERS, 3.0F, 0.5F);
                if (k == 0) {
                    quake(u, u.centre, 1.0F);
                }
            }
        }
        if (t.m_6084_()) {
            if (u.age >= GRAB_TO - 2 && u.age < SLAM_TO) {
                // Held where the tips meet.
                double h = Math.max(0.3D, tipHeight(theta(age)) - 1.2D);
                hold(t, new Vec3(u.centre.f_82479_, u.ground + h, u.centre.f_82481_));
            } else if (u.age >= SLAM_TO && u.bombAt == null) {
                // Down in the crater, still held by the tentacles (then stunned) till the bomb comes.
                t.m_20334_(0.0D, Math.min(0.0D, t.m_20184_().f_82480_), 0.0D);
                t.f_19864_ = true;
                t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
            }
        }
        if (u.age == GRAB_TO) {
            hurt(u, t, GRAB_RAW);
            u.level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_12384_, SoundSource.PLAYERS, 4.0F, 0.5F);
            u.level.m_8767_(ParticleTypes.f_123765_, t.m_20185_(), t.m_20186_() + 1.0D, t.m_20189_(), 60, 1.0D, 1.0D, 1.0D, 0.1D);
            NinjaNet.shake(t, 1.5F);
            if (t instanceof ServerPlayer tp) {
                tp.m_5661_(Component.m_237113_("Caught in Gyuki's tentacles!").m_130940_(ChatFormatting.DARK_PURPLE), true);
            }
        }
        if (u.age > GRAB_TO && u.age < LIFT_FROM && (u.age - GRAB_TO) % 4 == 0) {
            hurt(u, t, SQUEEZE_RAW);
            u.level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_12470_, SoundSource.PLAYERS, 3.0F, 0.5F);
        }
        if (u.age == LIFT_FROM) {
            NinjaCombat.scSound(u.level, u.p.m_20182_(), "gyuki_snort", SoundEvents.f_12441_, 4.0F, 1.0F);
        }
        if (u.age == SLAM_TO) {
            slam(u);
        }
        if (u.age == BOMB_FROM) {
            formBomb(u);
        }
        if (u.bomb != null) {
            bomb(u);
        }
    }

    private static Vec3 base(Ult u, int k) {
        double a = k * Math.PI * 2.0D / TENTACLES;
        double x = u.centre.f_82479_ + Math.cos(a) * RING;
        double z = u.centre.f_82481_ + Math.sin(a) * RING;
        return new Vec3(x, u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z);
    }

    private static void hold(LivingEntity t, Vec3 at) {
        t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        t.m_20334_(0.0D, 0.0D, 0.0D);
        t.f_19864_ = true;
        t.f_19789_ = 0.0F;
        t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
    }

    /** Driven down into the ground. */
    private static void slam(Ult u) {
        LivingEntity t = u.t;
        Vec3 c = new Vec3(u.centre.f_82479_, u.ground, u.centre.f_82481_);
        if (t.m_6084_()) {
            hurt(u, t, SLAM_RAW);
            t.m_20334_(0.0D, -2.0D, 0.0D);
            t.f_19864_ = true;
            NinjaNet.shake(t, 2.5F);
        }
        new EventSphericalExplosion(Craters.on(u.level), u.p, (int) Math.floor(c.f_82479_), (int) Math.floor(c.f_82480_), (int) Math.floor(c.f_82481_),
                SLAM_CRATER, 0L, 0.0F);
        BlockPos below = BlockPos.m_274561_(c.f_82479_, c.f_82480_ - 1.0D, c.f_82481_);
        u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, u.level.m_8055_(below)), c.f_82479_, c.f_82480_ + 1.0D, c.f_82481_,
                200, 4.0D, 1.0D, 4.0D, 0.4D);
        u.level.m_8767_(ParticleTypes.f_123765_, c.f_82479_, c.f_82480_ + 1.0D, c.f_82481_, 120, 3.0D, 1.0D, 3.0D, 0.2D);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 5.0F, 0.6F);
        quake(u, c, 2.0F);
        u.slammed = true;
        LOG.info("slammed {}", t.m_7755_().getString());
    }

    /** You raise a Tailed Beast Bomb over your head. */
    private static void formBomb(Ult u) {
        TailedBeastArrow.HeldBomb b = new TailedBeastArrow.HeldBomb(u.p);
        b.pin = overhead(u);
        b.size = 0.5F;
        b.m_146884_(b.pin);
        u.level.m_7967_(b);
        u.bomb = b;
        NinjaCombat.holdPose(u.p, "ninjatools:ball_overhead");
        NinjaCombat.scSound(u.level, u.p.m_20182_(), "gyuki_roar", SoundEvents.f_12441_, 5.0F, 0.8F);
    }

    private static Vec3 overhead(Ult u) {
        return u.p.m_20182_().m_82520_(0.0D, u.p.m_20206_() + 1.0D + BOMB_SIZE * 0.5D, 0.0D);
    }

    private static void bomb(Ult u) {
        TailedBeastArrow.HeldBomb b = u.bomb;
        if (u.age < BOMB_THROW) {
            float k = (u.age - BOMB_FROM) / (float) (BOMB_THROW - BOMB_FROM);
            b.size = 0.5F + (BOMB_SIZE - 0.5F) * k;
            b.pin = overhead(u);
            if (u.age % 5 == 0) {
                NinjaCombat.scSound(u.level, b.pin, "bijudama", SoundEvents.f_11736_, 3.0F, 0.6F + k * 0.6F);
            }
            u.level.m_8767_(ParticleTypes.f_123765_, b.pin.f_82479_, b.pin.f_82480_, b.pin.f_82481_, 4, 2.0D, 2.0D, 2.0D, -0.15D);
            return;
        }
        if (u.age == BOMB_THROW) {
            NinjaCombat.animate(u.p, "ninjatools:grab_throw", 1.0F);
            u.bombAt = b.pin;
        }
        Vec3 aim = u.t.m_6084_() ? u.t.m_20182_().m_82520_(0.0D, u.t.m_20206_() * 0.5D, 0.0D) : u.centre;
        Vec3 d = aim.m_82546_(u.bombAt);
        double dist = d.m_82553_();
        if (dist <= BOMB_SPEED + 1.0D) {
            blast(u, aim);
            u.done = true;
            return;
        }
        u.bombAt = u.bombAt.m_82549_(d.m_82490_(BOMB_SPEED / dist));
        b.pin = u.bombAt;
    }

    /** The bomb goes off on them. */
    private static void blast(Ult u, Vec3 c) {
        LivingEntity t = u.t;
        u.bomb.m_146870_();
        u.bomb = null;
        if (t.m_6084_()) {
            hurt(u, t, BOMB_RAW);
            NinjaCombat.freeze(t, 1, new Vec3(0.0D, 1.5D, 0.0D));
            NinjaCombat.trackLaunch(u.p, t);
            NinjaNet.shake(t, 3.0F);
        }
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < 400.0D) {
                NinjaNet.orb(o, c, ORB_RADIUS, 36, OrbClient.BIJUDAMA);
            }
        }
        u.level.m_255391_(u.p, c.f_82479_, c.f_82480_, c.f_82481_, 6.0F, false, Level.ExplosionInteraction.NONE);
        new EventSphericalExplosion(Craters.on(u.level), u.p, (int) Math.floor(c.f_82479_), (int) Math.floor(c.f_82480_), (int) Math.floor(c.f_82481_),
                BOMB_CRATER, 0L, 0.0F);
        NinjaCombat.scSound(u.level, c, "explosion", SoundEvents.f_11913_, 8.0F, 0.5F);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 8.0F, 0.4F);
        quake(u, c, 3.0F);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82400_(SPLASH_R))) {
            if (e == u.p || e == t || !e.m_6084_() || e.m_7307_(u.p) || e.m_20182_().m_82554_(c) > SPLASH_R) {
                continue;
            }
            Vec3 d = e.m_20182_().m_82546_(c);
            Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
            flat = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
            double k = 1.0D - e.m_20182_().m_82554_(c) / SPLASH_R;
            hurt(u, e, SPLASH_RAW * (float) k);
            NinjaCombat.freeze(e, 1, new Vec3(flat.f_82479_ * (0.8D + 1.4D * k), 0.4D + 0.6D * k, flat.f_82481_ * (0.8D + 1.4D * k)));
        }
        LOG.info("bomb went off on {} after {} ticks", t.m_7755_().getString(), u.age);
    }

    private static void end(Ult u) {
        if (u.bomb != null) {
            u.bomb.m_146870_();
        }
        try {
            for (String pose : new String[]{"ninjatools:sand_reach", "ninjatools:ball_overhead"}) {
                if (CustomAnimations.isPlaying(u.p, pose)) {
                    CustomAnimations.stopAnimation(u.p);
                }
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
    }

    private static void hurt(Ult u, LivingEntity e, float raw) {
        if (!e.m_6084_()) {
            return;
        }
        e.f_19802_ = 0;
        e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, raw));
    }

    private static void quake(Ult u, Vec3 at, float amount) {
        for (ServerPlayer o : u.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(at);
            if (d < 96.0D) {
                NinjaNet.shake(o, (float) (amount * (1.0D - d / 96.0D * 0.7D)));
            }
        }
    }
}
