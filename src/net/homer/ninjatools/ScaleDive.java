package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.effect.MobEffects;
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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * Chomei's Ultimate (Ultimates.SCALE_DIVE, the Seven-Tails): SCALE DIVE. Chomei itself, drawn round you (ScaleDiveClient:
 * ShinobiCraft's ModelSevenTails in seventails.png, its wings beating through its own animation).
 * 1. RISE: you take off and climb to APEX above them; meanwhile a cloud of glowing scale powder spreads over them
 *    (CLOUD_R): everyone in it is blinded, they're marked (Glowing) and held.
 * 2. HOVER: a moment at the top (slow motion), Chomei turns head down.
 * 3. DIVE: straight down onto them.
 * 4. IGNITION: the impact (a crater, OrbClient.SCALES) sets the powder off: a chain of explosions all through the cloud
 *    for IGNITE ticks (real ones, they break blocks), everyone in it thrown about.
 * You're safe from the blasts and the fall. Needs Chomei (seven tails) and its cloak. Logged as "[ninjatools/scaledive]".
 *
 * SRG names: m_20334_ setDeltaMovement, f_19864_ hurtMarked, m_6021_ teleportTo, m_255391_ explode, m_8767_ sendParticles,
 * m_6924_ getHeight, m_45976_ getEntitiesOfClass, m_7307_ isAlliedTo.
 */
final class ScaleDive {
    private static final Logger LOG = LogManager.getLogger("ninjatools/scaledive");
    static final int FORM = 0;
    static final int FLY = 1;
    static final int DIVE = 2;
    static final int END = 3;
    static final int FORM_TICKS = 10;
    static final int END_TICKS = 16;
    private static final int RISE = 24;
    private static final int HOVER = 10;
    private static final int DIVE_TICKS = 6;
    private static final double APEX = 34.0D;
    private static final double CLOUD_R = 16.0D;
    private static final int CLOUD_FROM = 6;
    private static final int CLOUD_GROW = 20;
    private static final int IGNITE = 18;
    private static final int BLASTS_PER_TICK = 2;
    private static final float BLAST_POWER = 3.0F;
    private static final float DIVE_RAW = 120.0F;
    private static final float BLAST_RAW = 15.0F;
    private static final int CRATER = 9;
    private static final float ORB_RADIUS = 18.0F;
    private static final long SAFE = 60L;
    private static final double SEEN = 192.0D;
    private static final DustParticleOptions SCALES = new DustParticleOptions(new Vector3f(0.85F, 1.0F, 0.45F), 1.6F);

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final Random rnd = new Random();
        final Vec3 from;
        Vec3 pinned;
        Vec3 cloud;
        int age;
        int impactAt = -1;
        int blasts;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
            this.from = p.m_20182_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private ScaleDive() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ScaleDive::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, ScaleDive::onAttacked);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 7 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        u.pinned = t.m_20182_();
        int ground = u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(t.m_20185_()), (int) Math.floor(t.m_20189_()));
        u.cloud = new Vec3(t.m_20185_(), Math.min(t.m_20186_(), ground) + 3.0D, t.m_20189_());
        ULTS.add(u);
        phase(u, FORM, yawTo(p.m_20182_(), t.m_20182_()));
        NinjaCombat.holdPose(p, "ninjatools:water_raise");
        p.m_5661_(Component.m_237113_("SCALE DIVE").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
        NinjaCombat.scSound(u.level, p.m_20182_(), "chomei_flying", SoundEvents.f_11886_, 5.0F, 1.0F);
        u.level.m_8767_(SCALES, p.m_20185_(), p.m_20186_() + 2.0D, p.m_20189_(), 80, 3.0D, 2.0D, 3.0D, 0.0D);
        LOG.info("{} on {} at {} blocks", p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.1f", p.m_20270_(t)));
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
                LOG.error("Scale Dive failed", ex);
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
        ServerPlayer p = u.p;
        if (!p.m_6084_() || p.m_9236_() != u.level || u.age > 200) {
            u.done = true;
            return;
        }
        p.f_19789_ = 0.0F;
        if (u.age >= CLOUD_FROM && (u.impactAt < 0 || u.age < u.impactAt + IGNITE)) {
            cloud(u);
        }
        if (u.impactAt >= 0) {
            ignite(u);
            if (u.age >= u.impactAt + IGNITE + 2) {
                u.done = true;
            }
            return;
        }
        if (u.age == FORM_TICKS) {
            phase(u, FLY, yawTo(p.m_20182_(), u.pinned));
        }
        if (u.t.m_6084_() && u.age > CLOUD_FROM + 4) {
            hold(u);
        }
        Vec3 apex = u.pinned.m_82520_(0.0D, APEX, 0.0D);
        Vec3 want;
        if (u.age <= RISE) {
            double s = u.age / (double) RISE;
            double flat = s * s * (3.0D - 2.0D * s);
            double up = 1.0D - (1.0D - s) * (1.0D - s);
            want = new Vec3(u.from.f_82479_ + (apex.f_82479_ - u.from.f_82479_) * flat, u.from.f_82480_ + (apex.f_82480_ - u.from.f_82480_) * up,
                    u.from.f_82481_ + (apex.f_82481_ - u.from.f_82481_) * flat);
            if (u.age % 6 == 0) {
                NinjaCombat.scSound(u.level, p.m_20182_(), "chomei_flying", SoundEvents.f_11886_, 4.0F, 1.0F);
            }
        } else if (u.age <= RISE + HOVER) {
            if (u.age == RISE + 1) {
                NinjaNet.slowMo(p, HOVER);
                if (u.t instanceof ServerPlayer tp) {
                    NinjaNet.slowMo(tp, HOVER);
                }
                NinjaCombat.holdPose(p, "ninjatools:rasengan_dive");
            }
            if (u.age == RISE + HOVER - 3) {
                phase(u, DIVE, yawTo(u.from, u.pinned));
            }
            want = apex;
        } else {
            double s = (u.age - RISE - HOVER) / (double) DIVE_TICKS;
            want = apex.m_82520_(0.0D, (u.pinned.f_82480_ + 0.3D - apex.f_82480_) * s * s, 0.0D);
            u.level.m_8767_(SCALES, p.m_20185_(), p.m_20186_() + 2.0D, p.m_20189_(), 20, 1.5D, 2.0D, 1.5D, 0.0D);
            if (s >= 1.0D || p.m_20182_().m_82554_(u.pinned) < 1.5D) {
                impact(u);
                return;
            }
        }
        Vec3 v = want.m_82546_(p.m_20182_());
        p.m_20334_(v.f_82479_, v.f_82480_, v.f_82481_);
        p.f_19864_ = true;
    }

    /** The scale powder spreads over them: blinds everyone in it, marks them. */
    private static void cloud(Ult u) {
        double r = CLOUD_R * Math.min(1.0D, (u.age - CLOUD_FROM) / (double) CLOUD_GROW);
        if (r < 0.5D) {
            return;
        }
        Vec3 c = u.cloud;
        int n = (int) (r * 6);
        u.level.m_8767_(SCALES, c.f_82479_, c.f_82480_, c.f_82481_, n, r * 0.6D, 2.5D, r * 0.6D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_175827_, c.f_82479_, c.f_82480_, c.f_82481_, n / 3, r * 0.6D, 2.5D, r * 0.6D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_175828_, c.f_82479_, c.f_82480_, c.f_82481_, n / 4, r * 0.6D, 2.5D, r * 0.6D, 0.02D);
        if (u.age % 5 != 0) {
            return;
        }
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82377_(r, 6.0D, r))) {
            if (e == u.p || !e.m_6084_() || e.m_7307_(u.p)) {
                continue;
            }
            e.m_7292_(new MobEffectInstance(MobEffects.f_19610_, 60, 0, false, false));
            if (e == u.t) {
                e.m_7292_(new MobEffectInstance(MobEffects.f_19619_, 120, 0, false, false));
            }
        }
    }

    private static void hold(Ult u) {
        LivingEntity t = u.t;
        t.m_6021_(u.pinned.f_82479_, u.pinned.f_82480_, u.pinned.f_82481_);
        t.m_20334_(0.0D, 0.0D, 0.0D);
        t.f_19864_ = true;
        t.f_19789_ = 0.0F;
        t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
    }

    private static void impact(Ult u) {
        ServerPlayer p = u.p;
        u.impactAt = u.age;
        Vec3 c = u.pinned;
        p.m_20334_(0.0D, 0.0D, 0.0D);
        p.f_19864_ = true;
        phase(u, END, yawTo(u.from, c));
        LivingEntity t = u.t;
        if (t.m_6084_()) {
            hurt(u, t, DIVE_RAW);
            NinjaCombat.freeze(t, 1, new Vec3(0.0D, 1.2D, 0.0D));
            NinjaCombat.trackLaunch(p, t);
            NinjaNet.shake(t, 3.0F);
        }
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < 400.0D) {
                NinjaNet.orb(o, c.m_82520_(0.0D, 1.0D, 0.0D), ORB_RADIUS, 26, OrbClient.SCALES);
            }
        }
        u.level.m_255391_(p, c.f_82479_, c.f_82480_, c.f_82481_, 5.0F, false, Level.ExplosionInteraction.NONE);
        new EventSphericalExplosion(Craters.on(u.level), p, (int) Math.floor(c.f_82479_), (int) Math.floor(c.f_82480_), (int) Math.floor(c.f_82481_),
                CRATER, 0L, 0.0F);
        u.level.m_8767_(SCALES, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 400, 6.0D, 3.0D, 6.0D, 0.0D);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 6.0F, 0.6F);
        NinjaCombat.scSound(u.level, c, "explosion", SoundEvents.f_11913_, 6.0F, 0.9F);
        quake(u, c, 3.0F);
        LOG.info("dive landed on {}", t.m_7755_().getString());
    }

    /** The powder goes up: explosions all through the cloud. */
    private static void ignite(Ult u) {
        int k = u.age - u.impactAt;
        if (k < 1 || k > IGNITE) {
            return;
        }
        for (int i = 0; i < BLASTS_PER_TICK; i++) {
            double a = u.rnd.nextDouble() * Math.PI * 2.0D;
            // Spreading out from where you hit to the cloud's edge.
            double r = CLOUD_R * Math.min(1.0D, k / (double) IGNITE) * (0.4D + 0.6D * u.rnd.nextDouble());
            double x = u.cloud.f_82479_ + Math.cos(a) * r;
            double z = u.cloud.f_82481_ + Math.sin(a) * r;
            double y = u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)) + 0.5D
                    + u.rnd.nextDouble() * 3.0D;
            u.level.m_255391_(u.p, x, y, z, BLAST_POWER, false, Level.ExplosionInteraction.TNT);
            u.level.m_8767_(ParticleTypes.f_175827_, x, y, z, 30, 1.5D, 1.5D, 1.5D, 0.2D);
            u.level.m_8767_(ParticleTypes.f_123815_, x, y, z, 10, 0.5D, 0.5D, 0.5D, 0.2D);
            u.blasts++;
            for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(x, y, z, x, y, z).m_82400_(4.0D))) {
                if (e == u.p || !e.m_6084_() || e.m_7307_(u.p)) {
                    continue;
                }
                hurt(u, e, BLAST_RAW);
            }
        }
        if (k % 2 == 0) {
            u.level.m_6263_(null, u.cloud.f_82479_, u.cloud.f_82480_, u.cloud.f_82481_, SoundEvents.f_11930_, SoundSource.PLAYERS, 5.0F, 0.6F);
        }
        if (k == IGNITE) {
            LOG.info("ignition: {} blasts", u.blasts);
        }
    }

    private static void phase(Ult u, int phase, float yaw) {
        int left = switch (phase) {
            case FORM, FLY -> RISE + HOVER + DIVE_TICKS + END_TICKS + 6 - u.age;
            case DIVE -> DIVE_TICKS + END_TICKS + 8;
            default -> END_TICKS;
        };
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(u.p.m_20182_()) < SEEN) {
                NinjaNet.chomei(o, u.p.m_19879_(), phase, yaw, Math.max(1, left));
            }
        }
    }

    private static float yawTo(Vec3 a, Vec3 b) {
        return (float) Math.toDegrees(Math.atan2(-(b.f_82479_ - a.f_82479_), b.f_82481_ - a.f_82481_));
    }

    private static void end(Ult u) {
        try {
            for (String pose : new String[]{"ninjatools:water_raise", "ninjatools:rasengan_dive"}) {
                if (CustomAnimations.isPlaying(u.p, pose)) {
                    CustomAnimations.stopAnimation(u.p);
                }
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
        if (u.impactAt < 0) {
            phase(u, END, u.p.m_146908_());
        }
        u.p.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0, false, false));
    }

    private static void hurt(Ult u, LivingEntity e, float raw) {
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
