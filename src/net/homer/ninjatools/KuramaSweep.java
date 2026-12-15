package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Chakra Tail Sweep (v2 4.304, matched beat by beat to the user's Storm 4 clip ~/Videos/obs clips/Replay_2026-11-20_07-10-26.mp4
 * 31.6-33.4 s, frames tools/ref/storm4_armsweep_*.png, preview tools/preview/arm_sweep_v2.py; user: the sweep is his
 * TAILS, the hits are CLAWS). Complete Kurama mode only (Kits.kcm2), sneak + M1 at someone within REACH (client sends
 * ARM_SWEEP). Windup: 9 chakra tails fan out from your lower back; a bundle of tails sweeps wide and low round in front
 * of you and whips up through them (CONTACT: launched ~3.5 up, floating); a chakra arm shoots out with an open claw and
 * rakes them (CLAW1), again on the other diagonal (CLAW2), claw marks left across them; then the pursuit window.
 * Everything you see is KuramaSweepClient (one KuramaSweepFx packet, timed from it). COOLDOWN; during it sneak + M1
 * punches as usual. Logged as "[ninjatools/armsweep]".
 *
 * SRG: m_6469_ hurt, m_269291_ damageSources, m_269075_ playerAttack, f_19802_ invulnerableTime, m_7292_ addEffect,
 * m_20270_ distanceTo, m_20182_ position, m_20206_ getBbHeight, m_19879_ getId, m_6084_ isAlive, m_213877_ isRemoved.
 */
final class KuramaSweep {
    static final double REACH = 6.0D;
    static final long COOLDOWN = 120L;
    /** Timeline (ticks from the click), shared with KuramaSweepClient. */
    static final int WINDUP = 5;
    static final int SWEEP_END = 10;
    static final int CONTACT = 9;
    static final int CLAW1 = 22;
    static final int CLAW2 = 31;
    /** Arm out over CLAW_REACH ticks, the rake lands then. */
    static final int CLAW_REACH = 2;
    static final int END = CLAW2 + CLAW_REACH;
    /** How long the client draws (claw marks fade out after the last rake). */
    static final int FX_LIFE = END + 8;
    private static final double LAUNCH = 0.78D;
    private static final double BUMP = 0.22D;
    /** How far they can be and still get clawed. */
    private static final double ARM_MAX = 14.0D;
    /** How far the tails reach when they land. */
    private static final double TAIL_REACH = 7.5D;
    private static final Logger LOG = LogManager.getLogger("ninjatools/armsweep");

    private static final class Sweep {
        final ServerPlayer p;
        final LivingEntity target;
        int age;
        /** The tails missed (they were out of reach when the tails landed): the sweep plays out, no claws. */
        boolean whiffed;

        Sweep(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
        }
    }

    private static final List<Sweep> SWEEPS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private KuramaSweep() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(KuramaSweep::onServerTick);
    }

    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static boolean busy(ServerPlayer p) {
        for (Sweep s : SWEEPS) {
            if (s.p == p) {
                return true;
            }
        }
        return false;
    }

    /** From the client's sneak + M1. */
    static void start(ServerPlayer p, LivingEntity target) {
        if (!Kits.kcm2(p) || busy(p) || !target.m_6084_() || p.m_20270_(target) > REACH + 1.5D || p.m_7307_(target)) {
            LOG.info("Tail sweep refused for {}: kcm2 {}, busy {}, distance {}, ally {}", p.m_7755_().getString(), Kits.kcm2(p), busy(p),
                    String.format("%.1f", p.m_20270_(target)), p.m_7307_(target));
            return;
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Tail Sweep", COOLDOWN);
        SWEEPS.add(new Sweep(p, target));
        NinjaNet.kuramaSweep(p, target.m_19879_(), true);
        NinjaCombat.scSound(p, "rasengan_during", SoundEvents.f_11705_, 0.9F, 0.7F);
        LOG.info("Tail sweep: {} at {} ({} blocks)", p.m_7755_().getString(), target.m_7755_().getString(),
                String.format("%.1f", p.m_20270_(target)));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SWEEPS.isEmpty()) {
            return;
        }
        Iterator<Sweep> it = SWEEPS.iterator();
        while (it.hasNext()) {
            Sweep s = it.next();
            s.age++;
            // Reach only matters once the tails land (a target still flying at the click used to cancel it in the windup).
            if (!s.p.m_6084_() || s.p.m_213877_() || !s.target.m_6084_() || s.target.m_213877_() || s.p.m_9236_() != s.target.m_9236_()
                    || (s.age > CONTACT && !s.whiffed && s.p.m_20270_(s.target) > ARM_MAX)) {
                NinjaNet.kuramaSweep(s.p, s.target.m_19879_(), false);
                LOG.info("Tail sweep stopped at tick {} (target gone or out of reach)", s.age);
                it.remove();
                continue;
            }
            if (s.age == WINDUP) {
                NinjaCombat.animate(s.p, "ninjatools:ult_uppercut", 1.0F);
                NinjaCombat.scSound(s.p, "swoosh", SoundEvents.f_12317_, 1.0F, 0.6F);
            } else if (s.age == CONTACT) {
                if (s.p.m_20270_(s.target) > TAIL_REACH) {
                    s.whiffed = true;
                    LOG.info("Tail sweep missed: {} was {} blocks away when the tails landed", s.target.m_7755_().getString(),
                            String.format("%.1f", s.p.m_20270_(s.target)));
                } else {
                    sweep(s);
                }
            } else if (s.whiffed) {
                if (s.age >= SWEEP_END + 3) {
                    NinjaNet.kuramaSweep(s.p, s.target.m_19879_(), false);
                    it.remove();
                }
            } else if (s.age == CLAW1 || s.age == CLAW2) {
                NinjaCombat.animate(s.p, s.age == CLAW1 ? "right_jab" : "right_hook", 1.0F);
                NinjaCombat.scSound(s.p, "swoosh", SoundEvents.f_12317_, 0.8F, 1.2F);
            } else if (s.age == CLAW1 + CLAW_REACH || s.age == END) {
                claw(s, s.age == END);
                if (s.age == END) {
                    it.remove();
                }
            }
        }
    }

    /** The tails whip up through them: launched, floating. */
    private static void sweep(Sweep s) {
        LivingEntity t = s.target;
        Vec3 dir = NinjaCombat.flatDir(s.p, t);
        t.f_19802_ = 0;
        t.m_6469_(s.p.m_269291_().m_269075_(s.p), Math.max(4.0F, NinjaCombat.moveAttack(s.p) * 1.5F));
        t.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 60, 0));
        NinjaCombat.freeze(t, 1, new Vec3(dir.f_82479_ * 0.08D, LAUNCH, dir.f_82481_ * 0.08D));
        HitSounds.heavy(t, 0.7F);
        NinjaCombat.shakeBoth(s.p, t, 0.9F);
        s.p.m_5661_(Component.m_237113_("CHAKRA TAIL SWEEP").m_130940_(ChatFormatting.GOLD), true);
        LOG.info("Tail sweep: launched {} from y {}", t.m_7755_().getString(), String.format("%.1f", t.m_20186_()));
    }

    /** A claw rake while they float: a small bump keeps them up; the last opens the pursuit. */
    private static void claw(Sweep s, boolean last) {
        LivingEntity t = s.target;
        Vec3 dir = NinjaCombat.flatDir(s.p, t);
        t.f_19802_ = 0;
        t.m_6469_(s.p.m_269291_().m_269075_(s.p), Math.max(2.0F, NinjaCombat.moveAttack(s.p) * (last ? 1.0F : 0.8F)));
        t.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 50, 0));
        NinjaCombat.freeze(t, 1, new Vec3(dir.f_82479_ * 0.12D, BUMP, dir.f_82481_ * 0.12D));
        HitSounds.heavy(t, last ? 0.6F : 0.45F);
        NinjaCombat.shakeBoth(s.p, t, last ? 0.7F : 0.5F);
        if (last) {
            NinjaCombat.airOpen(s.p, t);
        }
        LOG.info("Tail sweep: claw {} on {} at {} up", last ? 2 : 1, t.m_7755_().getString(),
                String.format("%.1f", t.m_20186_() - s.p.m_20186_()));
    }
}
