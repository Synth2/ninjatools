package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import net.narutomod.CustomAnimations;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Shadow Clone assist (its own key): a shadow clone of you pops out next to the enemy and does one thing, to keep
 * a combo going (an Uzumaki Barrage feel):
 * - them on the ground: it appears behind them and kicks them up into the air for you (LAUNCH);
 * - them in the air: it appears above them and axe-kicks them into the ground, which ground bounces (DIVE);
 * - with sneak: it grabs them from behind and holds them still for HOLD_TICKS so you can hit freely (HOLD;
 *   a combo breaker or anything that moves them away ends it).
 * Costs COST of your chakra, then COOLDOWN. The clone is AnimatedClone (ShinobiCraft's look, our animations).
 *
 * SRG names: m_6034_ setPos, m_146922_ setYRot, m_5616_ setYHeadRot, m_21557_ setNoAi, m_20242_ setNoGravity,
 * m_7967_ addFreshEntity, m_146870_ discard, m_6021_ teleportTo, m_20256_ setDeltaMovement, f_19864_ hurtMarked.
 */
final class CloneAssist {
    private static final double COST = 0.15D;
    private static final long COOLDOWN = 160L;
    private static final double RANGE = 16.0D;
    private static final int HOLD_TICKS = 40;

    private enum Kind { LAUNCH, DIVE, HOLD }

    private static final class Job {
        final ServerPlayer p;
        final LivingEntity t;
        final AnimatedClone clone;
        final Kind kind;
        final Vec3 holdAt;
        int age;

        Job(ServerPlayer p, LivingEntity t, AnimatedClone clone, Kind kind, Vec3 holdAt) {
            this.p = p;
            this.t = t;
            this.clone = clone;
            this.kind = kind;
            this.holdAt = holdAt;
        }
    }

    private static final List<Job> JOBS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private CloneAssist() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(CloneAssist::onServerTick);
    }

    static void use(ServerPlayer p, LivingEntity target, boolean hold) {
        long now = p.m_9236_().m_46467_();
        if (target == null || target == p || !target.m_6084_() || p.m_20270_(target) > RANGE) {
            p.m_5661_(Component.m_237113_("No one for your clone to hit").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready) {
            p.m_5661_(Component.m_237113_("Clone assist ready in " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        for (Job j : JOBS) {
            if (j.p == p) {
                return;
            }
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (!p.m_7500_() && !chakra.consume(chakra.getMax() * COST)) {
            p.m_5661_(Component.m_237113_("Not enough chakra for a shadow clone").m_130940_(ChatFormatting.RED), true);
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.startFixed(p, "Clone Assist", COOLDOWN);

        Vec3 d = target.m_20182_().m_82546_(p.m_20182_());
        Vec3 dir = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
        dir = dir.m_82556_() < 1.0E-4D ? p.m_20154_().m_82542_(1.0D, 0.0D, 1.0D).m_82541_() : dir.m_82541_();
        Kind kind = hold ? Kind.HOLD : target.m_20096_() ? Kind.LAUNCH : Kind.DIVE;
        Vec3 at;
        if (kind == Kind.DIVE) {
            at = target.m_20182_().m_82549_(dir.m_82490_(0.5D)).m_82520_(0.0D, target.m_20206_() + 0.6D, 0.0D);
        } else {
            at = target.m_20182_().m_82549_(dir.m_82490_(kind == Kind.HOLD ? 0.7D : 1.1D));
        }
        AnimatedClone clone = new AnimatedClone(p);
        clone.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
        // Facing them (back toward you).
        float yaw = (float) Math.toDegrees(Math.atan2(dir.f_82479_, -dir.f_82481_));
        clone.m_146922_(yaw);
        clone.m_5616_(yaw);
        clone.f_20883_ = yaw;
        clone.m_21557_(true);
        clone.m_20331_(true);
        clone.m_20242_(kind == Kind.DIVE);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_7967_(clone);
        poof(level, at);
        NinjaCombat.sound(clone, SoundEvents.f_12317_, 0.8F, 1.4F);
        Vec3 holdAt = target.m_20182_();
        if (kind == Kind.HOLD) {
            NinjaCombat.holdPose(clone, "ninjatools:grab_hold");
            NinjaCombat.holdPose(target, "ninjatools:gut_punched");
        }
        JOBS.add(new Job(p, target, clone, kind, holdAt));
        p.m_5661_(Component.m_237113_(kind == Kind.HOLD ? "SHADOW CLONE - HOLD!" : "SHADOW CLONE!").m_130940_(ChatFormatting.GOLD), true);
    }

    private static void poof(ServerLevel level, Vec3 at) {
        level.m_8767_(ParticleTypes.f_123759_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 25, 0.35D, 0.6D, 0.35D, 0.04D);
        level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 8, 0.3D, 0.5D, 0.3D, 0.02D);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || JOBS.isEmpty()) {
            return;
        }
        for (Iterator<Job> it = JOBS.iterator(); it.hasNext();) {
            Job j = it.next();
            if (tick(j)) {
                end(j);
                it.remove();
            }
        }
    }

    /** true when done. */
    private static boolean tick(Job j) {
        j.age++;
        if (!j.p.m_6084_() || j.p.m_213877_() || !j.clone.m_6084_() || j.clone.m_213877_()) {
            return true;
        }
        LivingEntity t = j.t;
        float atk = NinjaCombat.moveAttack(j.p);
        switch (j.kind) {
            case LAUNCH -> {
                if (j.age == 3 && t.m_6084_() && j.clone.m_20270_(t) < 3.5F) {
                    NinjaCombat.animate(j.clone, "ninjatools:rising_kick", 1.4F);
                    hit(j, Math.max(3.0F, atk * 0.9F));
                    t.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 35, 0));
                    NinjaCombat.freeze(t, 3, new Vec3(0.0D, 1.15D, 0.0D));
                    NinjaCombat.ring(t, ParticleTypes.f_123796_, 0.3D);
                    NinjaCombat.sound(t, SoundEvents.f_12314_, 0.9F, 1.1F);
                    NinjaCombat.assistLaunched(j.p, t);
                }
                return j.age >= 16;
            }
            case DIVE -> {
                if (j.age == 3 && t.m_6084_() && j.clone.m_20270_(t) < 4.0F) {
                    NinjaCombat.animate(j.clone, "ninjatools:axe_kick", 2.0F);
                    hit(j, Math.max(3.0F, atk * 0.9F));
                    NinjaCombat.freeze(t, 2, new Vec3(0.0D, -2.2D, 0.0D));
                    NinjaCombat.assistSpike(j.p, t, Math.max(3.0F, atk * 0.8F));
                    NinjaCombat.sound(t, SoundEvents.f_12314_, 1.0F, 0.7F);
                }
                return j.age >= 14;
            }
            default -> {
                // Holding: they stay put in its arms; anything that takes them away (breaker, a launch) ends it.
                if (!t.m_6084_() || t.m_20182_().m_82554_(j.holdAt) > 2.5D) {
                    return true;
                }
                if (t.m_20182_().m_82554_(j.holdAt) > 0.05D) {
                    if (t instanceof ServerPlayer tp) {
                        tp.f_8906_.m_9774_(j.holdAt.f_82479_, j.holdAt.f_82480_, j.holdAt.f_82481_, tp.m_146908_(), tp.m_146909_());
                    } else {
                        t.m_6021_(j.holdAt.f_82479_, j.holdAt.f_82480_, j.holdAt.f_82481_);
                    }
                }
                t.m_20256_(Vec3.f_82478_);
                t.f_19864_ = true;
                t.m_183634_();
                if (t instanceof ServerPlayer tp) {
                    Hitstun.stun(tp, 3);
                }
                return j.age >= HOLD_TICKS;
            }
        }
    }

    private static void hit(Job j, float damage) {
        j.t.f_19802_ = 0;
        j.t.m_6469_(j.p.m_269291_().m_269075_(j.p), damage);
        HitSounds.heavy(j.t, 0.5F);
        NinjaCombat.shakeBoth(j.p, j.t, 0.8F);
    }

    private static void end(Job j) {
        if (j.clone.m_6084_()) {
            poof((ServerLevel) j.clone.m_9236_(), j.clone.m_20182_());
        }
        j.clone.m_146870_();
        if (j.kind == Kind.HOLD && j.t.m_6084_()) {
            try {
                CustomAnimations.stopAnimation(j.t);
            } catch (Throwable ignored) {
            }
        }
    }
}
