package net.homer.ninjatools;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.narutomod.CustomAnimations;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Pursuit (4.259): the SKY RUN. Attack the air after launching someone and you run up through the air to them in
 * 1-3 quick strides (by distance), each a hop toward where they will be, with a small dust puff and a thud under
 * your foot and the stride pose (legs alternate). The client moves you (NinjaToolsClient.tickChase); the server
 * times the steps and, on arrival, does the old blink's strike: a real punch and a short hold in the air.
 * Logged as "[ninjatools/pursuit]".
 */
final class PursuitChase {
    static final int STOP = -1, OPEN = -2;
    /** Ticks per stride. */
    static final int STEP = 2;
    /** Strike as soon as you're this close; at the end, within LATE_REACH they're drawn in to arm's length. */
    private static final double ARRIVE = 2.6D, LATE_REACH = 5.0D, ARM = 1.8D;
    private static final Logger LOG = LogManager.getLogger("ninjatools/pursuit");
    private static final Map<ServerPlayer, Chase> CHASES = new HashMap<>();

    private static final class Chase {
        final LivingEntity target;
        final ServerLevel level;
        final int steps;
        final long start;
        Chase(ServerPlayer p, LivingEntity target, int steps) {
            this.target = target; this.steps = steps;
            level = (ServerLevel) p.m_9236_(); start = level.m_46467_();
        }
    }

    private PursuitChase() {}
    static void init() {
        MinecraftForge.EVENT_BUS.addListener(PursuitChase::tick);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> CHASES.clear());
    }
    static boolean busy(ServerPlayer p) { return CHASES.containsKey(p); }

    static void start(ServerPlayer p, LivingEntity t) {
        double dist = p.m_20270_(t);
        int steps = dist < 7 ? 1 : dist < 14 ? 2 : 3;
        CHASES.put(p, new Chase(p, t, steps));
        NinjaNet.chase(p, t.m_19879_(), steps, steps * STEP);
        LOG.info("start caster={} target={} dist={} steps={}", p.m_19879_(), t.m_19879_(), String.format("%.1f", dist), steps);
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (Iterator<Map.Entry<ServerPlayer, Chase>> it = CHASES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<ServerPlayer, Chase> en = it.next();
            ServerPlayer p = en.getKey(); Chase c = en.getValue(); LivingEntity t = c.target;
            long age = c.level.m_46467_() - c.start;
            if (!p.m_6084_() || p.m_213877_() || p.m_9236_() != c.level || !t.m_6084_() || t.m_213877_()
                    || t.m_9236_() != c.level || Hitstun.stunned(p) || KO.downed(p)) {
                it.remove(); end(p);
                LOG.info("end caster={} reason=interrupted age={}", p.m_19879_(), age);
                continue;
            }
            int total = c.steps * STEP;
            // Each stride: dust puff + thud under the foot, and the stride pose (legs alternate).
            if (age < total && age % STEP == 0) {
                int step = (int) (age / STEP);
                c.level.m_8767_(ParticleTypes.f_123759_, p.m_20185_(), p.m_20186_(), p.m_20189_(), 5, .18D, .02D, .18D, .02D);
                NinjaCombat.sound(p, SoundEvents.f_11893_, .45F, 1.5F + step * .1F);
                NinjaCombat.holdPose(p, step % 2 == 0 ? "ninjatools:sky_step_right" : "ninjatools:sky_step_left");
            }
            double dist = p.m_20270_(t);
            // Arrive after the first stride at the earliest; a little slack past the last stride for lag.
            boolean arrived = age >= STEP && dist <= ARRIVE;
            if (!arrived && age < total + 2) continue;
            it.remove(); end(p);
            if (!arrived && dist > LATE_REACH) {
                LOG.info("end caster={} reason=short dist={} age={}", p.m_19879_(), String.format("%.1f", dist), age);
                continue;
            }
            if (dist > ARRIVE) drawIn(p, t, dist);
            strike(p, t);
            LOG.info("arrive caster={} target={} dist={} age={}", p.m_19879_(), t.m_19879_(), String.format("%.1f", dist), age);
        }
    }

    /** Ended a bit short: the punch connects anyway, pulling them the last stretch (only into free space). */
    private static void drawIn(ServerPlayer p, LivingEntity t, double dist) {
        net.minecraft.world.phys.Vec3 d = t.m_20182_().m_82546_(p.m_20182_());
        net.minecraft.world.phys.Vec3 to = p.m_20182_().m_82549_(d.m_82490_(ARM / dist));
        net.minecraft.world.phys.Vec3 move = to.m_82546_(t.m_20182_());
        if (c(p, t, move)) t.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
    }

    private static boolean c(ServerPlayer p, LivingEntity t, net.minecraft.world.phys.Vec3 move) {
        return p.m_9236_().m_45756_(t, t.m_20191_().m_82386_(move.f_82479_, move.f_82480_, move.f_82481_));
    }

    /**
     * The arrival hit: a plain hit that HOLDS them right there in front of you (never a combo finisher, no
     * knockback, no Gates launch) so you keep comboing. Not a real attack(), so it doesn't count as a combo step.
     */
    private static void strike(ServerPlayer p, LivingEntity t) {
        p.m_6674_(net.minecraft.world.InteractionHand.MAIN_HAND);
        NinjaCombat.clearMomentum(p, t);
        t.f_19802_ = 0;
        boolean prior = PvpMelee.rapid;
        try { PvpMelee.rapid = true; t.m_6469_(p.m_269291_().m_269075_(p), Math.max(2.0F, NinjaCombat.moveAttack(p) * 0.8F)); }
        finally { PvpMelee.rapid = prior; }
        HitSounds.combo(t, 2);
        NinjaCombat.hitFx((ServerLevel) p.m_9236_(), ClashClient.HIT_LIGHT, t.m_20182_().m_82520_(0, t.m_20206_() * 0.55D, 0), NinjaCombat.flatDir(p, t));
        // Held still in front of you (knockback from the hit cancelled), both of you hanging there a moment.
        NinjaCombat.clearMomentum(p, t);
        NinjaCombat.unfreeze(t);
        t.m_20256_(net.minecraft.world.phys.Vec3.f_82478_);
        t.f_19864_ = true;
        NinjaCombat.freeze(t, 10, null);
        NinjaCombat.freeze(p, 6, null);
        t.m_7292_(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.f_19591_, 30, 0));
        p.m_7292_(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.f_19591_, 30, 0));
    }

    private static void end(ServerPlayer p) {
        try {
            if (CustomAnimations.isPlaying(p, "ninjatools:sky_step_right") || CustomAnimations.isPlaying(p, "ninjatools:sky_step_left"))
                CustomAnimations.stopAnimation(p);
        } catch (RuntimeException ignored) { }
        NinjaNet.chase(p, -1, STOP, 0);
    }
}
