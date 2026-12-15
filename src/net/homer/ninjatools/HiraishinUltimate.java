package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Minato's Ultimate, Flying Thunder God: Rasengan, rebuilt 2026-11-05 (user: "not Minato enough", "looks bad", bugs;
 * the old one, an uppercut 45 blocks up and a giant Rasengan from the sky, is old/HiraishinUltimate.java.4196). Now all
 * speed, a normal-size Rasengan, three teleports chasing them through the air:
 * 1. THROW: a Flying Thunder God kunai shoots at them (Hiraishin.streak), they're held for it.
 * 2. HIT 1: the moment it reaches them you're there (Hiraishin.flash out and in), Rasengan already in hand (UltRasengan,
 *    in your hand), a beat of slow motion, then it sends them flying; your seal is on them (NinjaCombat.markTarget).
 * 3. HIT 2: a flash and you're ahead of them in the air: the second Rasengan knocks them up.
 * 4. HIT 3: a flash and you're above them: the third drives them into the ground: crater, blue blast (OrbClient.BLUE).
 * 5. EXIT: a flash and you're back where the kunai landed.
 * Your own Rasengan, the crash, the fall and walls don't hurt you during it or SAFE_AFTER after. Logged as
 * "[ninjatools/hiraishinult]".
 *
 * SRG names: m_9774_ teleport, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_20242_ setNoGravity, m_183634_
 * resetFallDistance, m_7967_ addFreshEntity, m_146870_ discard, m_45547_ clip, m_6469_ hurt, f_19802_ invulnerableTime.
 */
final class HiraishinUltimate {
    private static final Logger LOG = LogManager.getLogger("ninjatools/hiraishinult");
    private static final double KUNAI_SPEED = 3.0D;
    private static final int THROW_MIN = 3;
    private static final int THROW_MAX = 10;
    /** The beat of slow motion on the first hit, then the gaps between the hits. */
    private static final int FIRST_BEAT = 6;
    private static final int GAP = 8;
    private static final int SLAM_MAX = 30;
    private static final float HIT_RAW = 45.0F;
    private static final float SLAM_RAW = 90.0F;
    private static final float CRASH_RAW = 60.0F;
    private static final int CRATER = 7;
    private static final float BALL_SCALE = 1.2F;
    private static final long SAFE_AFTER = 40L;
    private static final double SEEN = 160.0D;

    private static final int THROW = 0;
    private static final int HIT1 = 1;
    private static final int HIT2 = 2;
    private static final int HIT3 = 3;
    private static final int SLAM = 4;

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        Vec3 kunaiEnd;
        UltRasengan ball;
        int phase = THROW;
        int at;
        int age;
        int throwTicks;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private HiraishinUltimate() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(HiraishinUltimate::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, HiraishinUltimate::onAttacked);
    }

    static boolean active(ServerPlayer p) {
        for (Ult u : ULTS) {
            if (u.p == p) {
                return true;
            }
        }
        return false;
    }

    private static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        DamageSource source = event.getSource();
        Entity by = source.m_7639_();
        boolean mine = by == p || source.m_7640_() instanceof EntityRasengan.EC || source.m_276093_(DamageTypes.f_268671_)
                || source.m_276093_(DamageTypes.f_268612_) || source.m_276093_(DamageTypes.f_268565_) || source.m_276093_(DamageTypes.f_268448_);
        if (!mine) {
            return;
        }
        Long until = SAFE_UNTIL.get(p);
        if (active(p) || until != null && p.m_9236_().m_46467_() <= until) {
            event.setCanceled(true);
        }
    }

    /** The throw: the kunai shoots at them. */
    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        Vec3 hand = p.m_146892_().m_82520_(0.0D, -0.3D, 0.0D);
        Vec3 chest = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.6D, 0.0D);
        double dist = hand.m_82554_(chest);
        u.throwTicks = (int) Math.max(THROW_MIN, Math.min(THROW_MAX, Math.ceil(dist / KUNAI_SPEED)));
        // Where it ends up: on past them a little and down to the ground.
        Vec3 dir = chest.m_82546_(hand).m_82541_();
        Vec3 past = chest.m_82549_(dir.m_82490_(5.0D));
        BlockHitResult hit = u.level.m_45547_(new ClipContext(past, past.m_82520_(0.0D, -30.0D, 0.0D), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        u.kunaiEnd = hit.m_6662_() == HitResult.Type.MISS ? past : hit.m_82450_();
        Hiraishin.streak(u.level, hand, chest, u.throwTicks);
        NinjaCombat.animate(p, "ninjatools:kunai_fan_throw", 1.5F);
        NinjaCombat.scSound(p, "swoosh", SoundEvents.f_12317_, 1.0F, 1.6F);
        ULTS.add(u);
        for (ServerPlayer sp : new ServerPlayer[]{p, t instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("FLYING THUNDER GOD: RASENGAN")
                        .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
            }
        }
        LOG.info("{} throws the kunai at {} ({} blocks, {} ticks)", p.m_7755_().getString(), t, String.format("%.1f", dist), u.throwTicks);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            SAFE_UNTIL.put(u.p, u.level.m_46467_() + SAFE_AFTER);
            try {
                tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Flying Thunder God: Rasengan failed", ex);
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
        LivingEntity t = u.t;
        if (!p.m_6084_() || !t.m_6084_() || p.m_9236_() != t.m_9236_() || u.age > 200) {
            u.done = true;
            return;
        }
        p.m_183634_();
        int k = u.age - u.at;
        switch (u.phase) {
            case THROW -> {
                // Held for the kunai (ShinobiCraft's paralysis), then you're there.
                t.m_7292_(new net.minecraft.world.effect.MobEffectInstance((net.minecraft.world.effect.MobEffect)
                        net.narutomod.registry.ModEffects.PARALYSIS.get(), 4, 0, false, false));
                if (k >= u.throwTicks) {
                    arrive(u);
                }
            }
            case HIT1 -> {
                hover(p);
                hold(t);
                if (k >= FIRST_BEAT) {
                    hit(u, NinjaCombat.flatDir(p, t).m_82490_(2.4D).m_82520_(0.0D, 0.5D, 0.0D), HIT_RAW);
                    next(u, HIT2);
                }
            }
            case HIT2 -> {
                hover(p);
                if (k >= GAP) {
                    // Ahead of them, where they're flying to.
                    Vec3 v = t.m_20184_();
                    Vec3 flat = new Vec3(v.f_82479_, 0.0D, v.f_82481_);
                    flat = flat.m_82556_() < 1.0E-4D ? NinjaCombat.flatDir(p, t) : flat.m_82541_();
                    Vec3 ahead = t.m_20182_().m_82549_(flat.m_82490_(1.6D));
                    blink(u, ahead, t.m_20182_());
                    hit(u, new Vec3(-flat.f_82479_ * 0.3D, 2.2D, -flat.f_82481_ * 0.3D), HIT_RAW);
                    next(u, HIT3);
                }
            }
            case HIT3 -> {
                hover(p);
                if (k >= GAP) {
                    // Above them: down they go.
                    Vec3 above = t.m_20182_().m_82520_(0.0D, t.m_20206_() + 1.2D, 0.0D);
                    blink(u, above, t.m_20182_());
                    hit(u, new Vec3(0.0D, -3.0D, 0.0D), SLAM_RAW);
                    next(u, SLAM);
                }
            }
            default -> {
                // Riding them down until they hit the ground.
                Vec3 v = t.m_20184_();
                t.m_20256_(new Vec3(v.f_82479_ * 0.5D, Math.min(v.f_82480_, -2.5D), v.f_82481_ * 0.5D));
                t.f_19864_ = true;
                Vec3 above = t.m_20182_().m_82520_(0.0D, t.m_20206_() + 1.2D, 0.0D);
                p.m_20256_(above.m_82546_(p.m_20182_()));
                p.f_19864_ = true;
                u.level.m_8767_(ParticleTypes.f_123796_, t.m_20185_(), t.m_20186_() + 1.0D, t.m_20189_(), 6, 0.4D, 0.4D, 0.4D, 0.05D);
                if (t.m_20096_() || k >= SLAM_MAX || groundBelow(u) < 1.0D) {
                    crash(u);
                    u.done = true;
                }
            }
        }
    }

    /** Hit 1: the flash out, the flash in beside them, the Rasengan in hand, the beat. */
    private static void arrive(Ult u) {
        ServerPlayer p = u.p;
        LivingEntity t = u.t;
        Vec3 dir = NinjaCombat.flatDir(p, t);
        Vec3 spot = t.m_20182_().m_82546_(dir.m_82490_(1.3D));
        blink(u, spot, t.m_20182_());
        u.ball = new UltRasengan(p, BALL_SCALE).grown();
        u.level.m_7967_(u.ball);
        NinjaCombat.scSound(p, "rasengan_start", SoundEvents.f_11913_, 1.2F, 1.2F);
        NinjaNet.slowMo(p, FIRST_BEAT + 2);
        if (t instanceof ServerPlayer tp) {
            NinjaNet.slowMo(tp, FIRST_BEAT + 2);
        }
        NinjaCombat.markTarget(t, p);
        next(u, HIT1);
    }

    /** Gone in a flash, here in a flash, facing them; held in the air while it goes on. */
    private static void blink(Ult u, Vec3 to, Vec3 face) {
        ServerPlayer p = u.p;
        Hiraishin.flash(u.level, p.m_20182_());
        NinjaNet.afterimage(p, 0);
        float yaw = (float) Math.toDegrees(Math.atan2(-(face.f_82479_ - to.f_82479_), face.f_82481_ - to.f_82481_));
        double dy = face.f_82480_ - to.f_82480_;
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, Math.max(0.5D, Math.hypot(face.f_82479_ - to.f_82479_, face.f_82481_ - to.f_82481_))));
        p.f_8906_.m_9774_(to.f_82479_, to.f_82480_, to.f_82481_, yaw, Math.max(-30.0F, Math.min(80.0F, pitch)));
        p.m_20242_(true);
        p.m_20256_(Vec3.f_82478_);
        Hiraishin.flash(u.level, to);
        u.level.m_6263_(null, to.f_82479_, to.f_82480_, to.f_82481_, NinjaSounds.FLYING_THUNDER_GOD, net.minecraft.sounds.SoundSource.PLAYERS,
                1.4F, 1.0F);
    }

    /** A Rasengan hit: the thrust, a beat of hit-stop, them launched along `launch`, the blast and the wind trail. */
    private static void hit(Ult u, Vec3 launch, float raw) {
        ServerPlayer p = u.p;
        LivingEntity t = u.t;
        NinjaCombat.animate(p, "ninjatools:rasengan_thrust", 1.4F);
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(t, raw));
        NinjaCombat.freeze(t, 3, launch);
        NinjaCombat.freeze(p, 3, Vec3.f_82478_);
        Vec3 at = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.55D, 0.0D);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < SEEN) {
                NinjaNet.orb(o, at, 3.2F, 12, OrbClient.BLUE);
                NinjaNet.rasenganTrail(o, t.m_19879_(), 14);
            }
        }
        u.level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_, at.f_82481_, 30, 0.5D, 0.5D, 0.5D, 0.3D);
        NinjaCombat.scSound(t, "rasengan_during", SoundEvents.f_11913_, 2.0F, 1.2F);
        NinjaCombat.scSound(t, "windblast", SoundEvents.f_11913_, 2.0F, 1.0F);
        NinjaNet.shake(p, 1.2F);
        NinjaNet.shake(t, 2.0F);
    }

    private static void next(Ult u, int phase) {
        u.phase = phase;
        u.at = u.age;
    }

    private static void hover(ServerPlayer p) {
        p.m_20256_(Vec3.f_82478_);
        p.f_19864_ = true;
    }

    private static void hold(LivingEntity t) {
        t.m_20256_(Vec3.f_82478_);
        t.f_19864_ = true;
        t.m_183634_();
    }

    private static double groundBelow(Ult u) {
        Vec3 from = u.t.m_20182_();
        BlockHitResult hit = u.level.m_45547_(new ClipContext(from, from.m_82520_(0.0D, -6.0D, 0.0D), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, u.t));
        return hit.m_6662_() == HitResult.Type.MISS ? 6.0D : from.f_82480_ - hit.m_82450_().f_82480_;
    }

    /** Into the ground: a crater, a blue blast, and you flash back to the kunai. */
    private static void crash(Ult u) {
        ServerPlayer p = u.p;
        LivingEntity t = u.t;
        Vec3 at = t.m_20182_();
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(t, CRASH_RAW));
        new EventSphericalExplosion(Craters.on(u.level), p, (int) Math.floor(at.f_82479_), (int) Math.floor(at.f_82480_), (int) Math.floor(at.f_82481_),
                CRATER, 0L, 0.0F);
        u.level.m_255391_(p, at.f_82479_, at.f_82480_, at.f_82481_, 3.0F, false, Level.ExplosionInteraction.NONE);
        for (ServerPlayer o : u.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(at);
            if (d < 400.0D) {
                NinjaNet.orb(o, at.m_82520_(0.0D, 1.0D, 0.0D), 10.0F, 22, OrbClient.BLUE);
            }
            if (d < 64.0D) {
                NinjaNet.shake(o, (float) (2.5D * (1.0D - d / 64.0D)) + 0.3F);
            }
        }
        NinjaCombat.scSound(t, "explosion", SoundEvents.f_11913_, 3.0F, 1.0F);
        // Back to the kunai.
        blink(u, u.kunaiEnd, at);
        p.m_5661_(Component.m_237113_("FLYING THUNDER GOD: RASENGAN!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        LOG.info("crash: {} into the ground, {} ticks", t, u.age);
    }

    private static void end(Ult u) {
        u.p.m_20242_(false);
        u.p.m_183634_();
        if (u.ball != null) {
            u.ball.m_146870_();
        }
    }
}
