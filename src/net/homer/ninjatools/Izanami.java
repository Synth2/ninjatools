package net.homer.ninjatools;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Izanami (Itachi against Kabuto): sneak + the Eye key while wearing any Sharingan arms it for ARM_TICKS. Your next hit
 * that lands RECORDS the moment (who, where they stand, where they look, their health); a second hit on the same one at
 * least GAP ticks later CLOSES the loop and your eye is gone (Izanagi.loseEye, the user's choice 2026-11-12). The one
 * in the loop is put back in the recorded moment (place, view, health) every LOOP ticks for DURATION ticks (the user's
 * choice: 30s). A player gets out early the anime way: FATE ticks without attacking anyone. Killing them ends it.
 * Logged as "[ninjatools/izanami]".
 *
 * SRG names: m_7678_ moveTo(x,y,z,yaw,pitch), m_9774_ connection.teleport, m_21153_ setHealth, m_21223_ getHealth,
 * m_21233_ getMaxHealth, m_20095_ clearFire, f_19789_ fallDistance, m_146908_ getYRot, m_146909_ getXRot, m_7639_
 * DamageSource.getEntity, m_129921_ getTickCount.
 */
final class Izanami {
    static final int DURATION = 600;
    static final int LOOP = 60;
    private static final int ARM_TICKS = 600;
    private static final int GAP = 40;
    private static final int FATE = 100;
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(0.85F, 0.05F, 0.05F), 1.0F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/izanami");

    private record Moment(ServerLevel level, Vec3 pos, float yaw, float pitch, float health) {
    }

    private static final class Arm {
        final long until;
        LivingEntity target;
        Moment moment;
        long at;

        Arm(long until) {
            this.until = until;
        }
    }

    private static final class Loop {
        final UUID caster;
        final LivingEntity target;
        final Moment moment;
        final long from;
        long lastAttack;
        int turns;

        Loop(UUID caster, LivingEntity target, Moment moment, long from) {
            this.caster = caster;
            this.target = target;
            this.moment = moment;
            this.from = from;
            this.lastAttack = from;
        }
    }

    private static final Map<UUID, Arm> ARMED = new HashMap<>();
    private static final List<Loop> LOOPS = new ArrayList<>();

    private Izanami() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, Izanami::onDamage);
        MinecraftForge.EVENT_BUS.addListener(Izanami::onAttack);
        MinecraftForge.EVENT_BUS.addListener(Izanami::onServerTick);
    }

    static boolean looped(Entity e) {
        for (Loop l : LOOPS) {
            if (l.target == e) {
                return true;
            }
        }
        return false;
    }

    static void arm(ServerPlayer p) {
        if (!Izanagi.wearingSharingan(p)) {
            Izanagi.bar(p, "Izanami needs a Sharingan on");
            return;
        }
        long now = p.m_20194_().m_129921_();
        if (ARMED.remove(p.m_20148_()) != null) {
            Izanagi.bar(p, "Izanami: put away");
            return;
        }
        ARMED.put(p.m_20148_(), new Arm(now + ARM_TICKS));
        Izanagi.title(p, "IZANAMI", "hit them once to record the moment, again 2s later to close the loop");
        NinjaCombat.scSound(p, "sharingansfx", SoundEvents.f_12317_, 1.0F, 0.8F);
        LOG.info("{} arms Izanami", p.m_7755_().getString());
    }

    /** A hit of yours that landed: the first records, the second closes. */
    private static void onDamage(LivingDamageEvent event) {
        if (ARMED.isEmpty() || !(event.getSource().m_7639_() instanceof ServerPlayer p) || event.getAmount() <= 0.0F) {
            return;
        }
        Arm arm = ARMED.get(p.m_20148_());
        LivingEntity victim = event.getEntity();
        if (arm == null || victim == p || victim instanceof ArmorStand || !(victim.m_9236_() instanceof ServerLevel level)) {
            return;
        }
        long now = level.m_7654_().m_129921_();
        String name = victim.m_7755_().getString();
        if (arm.target == null || arm.target != victim && now - arm.at >= GAP) {
            arm.target = victim;
            arm.at = now;
            arm.moment = new Moment(level, victim.m_20182_(), victim.m_146908_(), victim.m_146909_(), victim.m_21223_());
            Izanagi.bar(p, "Izanami: " + name + "'s moment is recorded - hit them again in 2s");
            mark(victim, 6);
            LOG.info("{} records {} (health {})", p.m_7755_().getString(), name, arm.moment.health());
            return;
        }
        if (arm.target != victim || now - arm.at < GAP) {
            return;
        }
        if (!Izanagi.wearingSharingan(p)) {
            ARMED.remove(p.m_20148_());
            Izanagi.bar(p, "Izanami needs a Sharingan on");
            return;
        }
        ARMED.remove(p.m_20148_());
        LOOPS.removeIf(l -> l.target == victim);
        LOOPS.add(new Loop(p.m_20148_(), victim, arm.moment, now));
        Izanagi.title(p, "IZANAMI", name + " is in the loop for " + DURATION / 20 + "s");
        if (victim instanceof ServerPlayer vp) {
            Izanagi.title(vp, "IZANAMI", "you are in the loop - only accepting your fate ends it");
        }
        NinjaCombat.scSound(victim, "genjutsu", SoundEvents.f_12317_, 1.0F, 1.0F);
        mark(victim, 14);
        LOG.info("{} closes the loop on {} ({} ticks, every {})", p.m_7755_().getString(), name, DURATION, LOOP);
        Izanagi.loseEye(p, "Izanami");
    }

    /** Someone in a loop still fighting: no fate accepted yet. */
    private static void onAttack(LivingAttackEvent event) {
        if (LOOPS.isEmpty()) {
            return;
        }
        Entity by = event.getSource().m_7639_();
        for (Loop l : LOOPS) {
            if (l.target == by && by.m_9236_() instanceof ServerLevel level) {
                l.lastAttack = level.m_7654_().m_129921_();
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.m_129921_();
        if (!ARMED.isEmpty()) {
            for (Map.Entry<UUID, Arm> e : new ArrayList<>(ARMED.entrySet())) {
                if (now >= e.getValue().until) {
                    ARMED.remove(e.getKey());
                    ServerPlayer p = server.m_6846_().m_11259_(e.getKey());
                    if (p != null) {
                        Izanagi.bar(p, "Izanami: the moment has passed");
                    }
                }
            }
        }
        for (Loop l : new ArrayList<>(LOOPS)) {
            LivingEntity t = l.target;
            ServerPlayer caster = server.m_6846_().m_11259_(l.caster);
            String name = t.m_7755_().getString();
            String end = null;
            if (t.m_213877_() || !t.m_6084_()) {
                end = "is gone";
            } else if (t.m_9236_() != l.moment.level()) {
                end = "left this world";
            } else if (now - l.from >= DURATION) {
                end = "is free";
            } else if (t instanceof ServerPlayer && now - l.lastAttack >= FATE) {
                end = "accepted their fate";
            }
            if (end != null) {
                LOOPS.remove(l);
                LOG.info("loop on {} over: {} ({} turns)", name, end, l.turns);
                if (caster != null) {
                    Izanagi.bar(caster, "Izanami: " + name + " " + end);
                }
                if (t instanceof ServerPlayer tp && t.m_6084_()) {
                    Izanagi.bar(tp, "Izanami: the loop is over");
                }
                continue;
            }
            long age = now - l.from;
            if (age > 0L && age % LOOP == 0L) {
                turn(l, t);
            }
        }
    }

    /** Back to the recorded moment. */
    private static void turn(Loop l, LivingEntity t) {
        Moment m = l.moment;
        l.turns++;
        mark(t, 6);
        if (t instanceof ServerPlayer tp) {
            tp.f_8906_.m_9774_(m.pos().f_82479_, m.pos().f_82480_, m.pos().f_82481_, m.yaw(), m.pitch());
            Izanagi.bar(tp, "Izanami: loop " + l.turns + "/" + DURATION / LOOP + " - stop fighting to accept your fate");
            NinjaNet.shake(tp, 0.5F);
        } else {
            t.m_7678_(m.pos().f_82479_, m.pos().f_82480_, m.pos().f_82481_, m.yaw(), m.pitch());
        }
        t.m_21153_(Math.min(m.health(), t.m_21233_()));
        t.m_20095_();
        t.f_19789_ = 0.0F;
        t.m_20256_(Vec3.f_82478_);
        t.f_19864_ = true;
        mark(t, 6);
        NinjaCombat.scSound(t, "sharingansfx", SoundEvents.f_12317_, 0.5F, 1.4F);
    }

    private static void mark(LivingEntity e, int count) {
        Vec3 eyes = e.m_146892_();
        ((ServerLevel) e.m_9236_()).m_8767_(RED, eyes.f_82479_, eyes.f_82480_, eyes.f_82481_, count, 0.2D, 0.2D, 0.2D, 0.0D);
    }
}
