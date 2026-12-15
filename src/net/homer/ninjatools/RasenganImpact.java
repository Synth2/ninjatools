package net.homer.ninjatools;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntityRasengan;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Rasengan remade (with RasenganLook), the hit: when a hand-held Rasengan's own hit lands (its damage source, the way
 * ShinobiCraft's push(Entity) hurts them), it's kept (damage, ShinobiCraft's long push) and on top:
 * - hit-stop: you and them held HIT_STOP ticks (the ball grinding in);
 * - then they're drilled away LAUNCH hard (a bit further than ShinobiCraft's push; the user liked that it sent you far)
 *   with the wall bounce (NinjaCombat.trackLaunch);
 * - a small blue blast where it hits (OrbClient.BLUE), wind burst, shake;
 * - a spinning wind vortex trails them as they fly (NinjaNet.RasenganTrail, RasenganTrailClient).
 * Not for the ultimates' giant balls (UltRasengan) or while another move is running the Rasengan (clash, Rasengan x
 * Chidori, Baryon, the chakra arm). Logged as "[ninjatools/rasengan]".
 *
 * SRG names: m_7639_ getEntity, m_8767_ sendParticles, m_20182_ position, m_20206_ getBbHeight, m_46467_ getGameTime.
 */
final class RasenganImpact {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/rasengan");
    private static final int HIT_STOP = 5;
    private static final double LAUNCH = 2.7D;
    private static final double LIFT = 0.55D;
    private static final float ORB_RADIUS = 3.2F;
    private static final int TRAIL = 18;
    /** One impact per target this often (ShinobiCraft's ball may report a hit more than once). */
    private static final long GAP = 10L;
    private static final Map<LivingEntity, Long> LAST = new WeakHashMap<>();

    private RasenganImpact() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, LivingAttackEvent.class, RasenganImpact::onAttack);
        MinecraftForge.EVENT_BUS.addListener(RasenganImpact::onServerTick);
    }

    /**
     * The Thunder God Rasengan's own impact (Hiraishin.rasenganStrike; user 2026-11-14 "the impact is bland"): a longer
     * grind into their back (FTG_GRIND ticks) with a small blue blast and the grinding sound every FTG_PULSE ticks and
     * the shake building, your seal flaring yellow on them at contact (Hiraishin.flash), then a bigger blue blast with
     * the yellow flash, and they're drilled away harder (FTG_LAUNCH) with the wind vortex trail and the wall bounce.
     */
    private static final int FTG_GRIND = 10;
    private static final int FTG_PULSE = 3;
    private static final double FTG_LAUNCH = 3.4D;
    private static final double FTG_LIFT = 0.6D;
    private static final float FTG_ORB = 5.0F;

    private static final class Grind {
        final ServerPlayer p;
        final LivingEntity t;
        final long start;
        /** ShinobiCraft deletes the real ball the moment its hit lands: this one (it can't hit anything) stays in your
         * hand, pressed into their back, through the grind (user clip 2026-11-14: "there's no grinding at all"). */
        final UltRasengan ball;
        final float scale;

        Grind(ServerPlayer p, LivingEntity t, long start, UltRasengan ball, float scale) {
            this.p = p;
            this.t = t;
            this.start = start;
            this.ball = ball;
            this.scale = scale;
        }
    }

    private static final java.util.List<Grind> GRINDS = new java.util.ArrayList<>();

    private static void ftgImpact(ServerPlayer p, LivingEntity t, EntityRasengan.EC hit) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 dir = NinjaCombat.flatDir(p, t);
        NinjaCombat.freeze(p, FTG_GRIND, null);
        NinjaCombat.freeze(t, FTG_GRIND, new Vec3(dir.f_82479_ * FTG_LAUNCH, FTG_LIFT, dir.f_82481_ * FTG_LAUNCH));
        NinjaCombat.trackLaunch(p, t);
        Hiraishin.flash(level, t.m_20182_());
        // Arm held out into their back, a Rasengan in it, the wind already spinning round them.
        NinjaCombat.holdPose(p, "ninjatools:rasengan_thrust");
        float scale = 1.0F;
        try {
            scale = Math.max(0.6F, hit.getEntityScale());
        } catch (RuntimeException ignored) {
            // keep 1
        }
        UltRasengan ball = new UltRasengan(p, scale).grown();
        level.m_7967_(ball);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(t.m_20182_()) < 160.0D) {
                NinjaNet.rasenganTrail(o, t.m_19879_(), FTG_GRIND + TRAIL + 6);
            }
        }
        GRINDS.add(new Grind(p, t, level.m_46467_(), ball, scale));
        LOG.info("Thunder God Rasengan impact: {} -> {} (grind {}t)", p.m_7755_().getString(), t.m_7755_().getString(), FTG_GRIND);
    }

    private static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || GRINDS.isEmpty()) {
            return;
        }
        java.util.Iterator<Grind> it = GRINDS.iterator();
        while (it.hasNext()) {
            Grind g = it.next();
            if (!g.t.m_6084_() || !g.p.m_6084_() || g.t.m_9236_() != g.p.m_9236_()) {
                g.ball.m_146870_();
                it.remove();
                continue;
            }
            ServerLevel level = (ServerLevel) g.t.m_9236_();
            long age = level.m_46467_() - g.start;
            Vec3 at = g.t.m_20182_().m_82520_(0.0D, g.t.m_20206_() * 0.55D, 0.0D);
            if (age < FTG_GRIND && age % FTG_PULSE == 0) {
                int k = (int) (age / FTG_PULSE);
                // The ball swells as it drills in.
                try {
                    g.ball.setEntityScale(g.scale * (1.0F + 0.12F * k));
                } catch (RuntimeException ignored) {
                    // keep its size
                }
                level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_, at.f_82481_, 12, 0.3D, 0.3D, 0.3D, 0.25D);
                NinjaCombat.scSound(level, at, "rasengan_during", SoundEvents.f_11913_, 1.2F, 1.0F + 0.1F * k);
                NinjaNet.shake(g.p, 0.6F + 0.2F * k);
                NinjaNet.shake(g.t, 1.2F + 0.3F * k);
            } else if (age >= FTG_GRIND) {
                for (ServerPlayer o : level.m_6907_()) {
                    if (o.m_20182_().m_82554_(at) < 160.0D) {
                        NinjaNet.orb(o, at, FTG_ORB, 16, OrbClient.BLUE);
                    }
                }
                Hiraishin.flash(level, g.t.m_20182_());
                level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_, at.f_82481_, 60, 0.8D, 0.8D, 0.8D, 0.5D);
                level.m_8767_(ParticleTypes.f_123813_, at.f_82479_, at.f_82480_, at.f_82481_, 3, 0.3D, 0.3D, 0.3D, 0.0D);
                g.ball.m_146870_();
                NinjaCombat.animate(g.p, "ninjatools:rasengan_thrust", 1.4F);
                NinjaCombat.scSound(level, at, "windblast", SoundEvents.f_11913_, 3.0F, 0.8F);
                NinjaCombat.scSound(level, at, "rasengan_during", SoundEvents.f_11913_, 2.0F, 0.8F);
                NinjaNet.shake(g.p, 1.8F);
                NinjaNet.shake(g.t, 2.6F);
                LOG.info("Thunder God Rasengan release: {} drilled away", g.t.m_7755_().getString());
                it.remove();
            }
        }
    }

    private static void onAttack(LivingAttackEvent event) {
        if (!(event.getSource().m_7639_() instanceof ServerPlayer p) || event.getEntity() == p) {
            return;
        }
        EntityRasengan.EC ball = RasenganAssist.held(p);
        if (ball == null || ball instanceof UltRasengan || ball.getDamageSource() != event.getSource()) {
            return;
        }
        if (RasenganChidori.busy(p) || ParentChild.busy(p) || BaryonUltimate.active(p) || ArmRasengan.active(p) || JutsuClash.busy(p)) {
            return;
        }
        LivingEntity t = event.getEntity();
        long now = p.m_9236_().m_46467_();
        Long last = LAST.get(t);
        if (last != null && now - last < GAP && now >= last) {
            return;
        }
        LAST.put(t, now);
        if (Hiraishin.takeFtgStrike(t, now)) {
            // The Flying Thunder God Rasengan's hit: FtgRasengan stages its whole impact.
            return;
        }
        impact(p, t, ball);
    }

    private static void impact(ServerPlayer p, LivingEntity t, EntityRasengan.EC ball) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 dir = NinjaCombat.flatDir(p, t);
        Vec3 at = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.55D, 0.0D);
        NinjaCombat.freeze(p, HIT_STOP, null);
        NinjaCombat.freeze(t, HIT_STOP, new Vec3(dir.f_82479_ * LAUNCH, LIFT, dir.f_82481_ * LAUNCH));
        NinjaCombat.trackLaunch(p, t);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < 160.0D) {
                NinjaNet.orb(o, at, ORB_RADIUS, 12, OrbClient.BLUE);
                NinjaNet.rasenganTrail(o, t.m_19879_(), HIT_STOP + TRAIL);
            }
        }
        level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_, at.f_82481_, 40, 0.6D, 0.6D, 0.6D, 0.35D);
        level.m_8767_(ParticleTypes.f_123813_, at.f_82479_, at.f_82480_, at.f_82481_, 2, 0.2D, 0.2D, 0.2D, 0.0D);
        NinjaCombat.scSound(level, at, "rasengan_during", SoundEvents.f_11913_, 2.0F, 1.2F);
        NinjaCombat.scSound(level, at, "windblast", SoundEvents.f_11913_, 2.5F, 0.9F);
        NinjaNet.shake(p, 1.0F);
        NinjaNet.shake(t, 2.0F);
        LOG.info("Rasengan hit: {} -> {}", p.m_7755_().getString(), t.m_7755_().getString());
    }
}
