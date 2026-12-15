package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.CustomAnimations;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * True Dragon Rise (Ultimates.TRUE_DRAGON; the user's idea, done after Street Fighter Alpha 3's Shin Shoryuken clip
 * they sent): fists, full meter.
 * 1. Power-up: both frozen, your screen dims, blue sparks flicker round you.
 * 2. The rush: you dash in (no teleport) leaving deep blue afterimages.
 * 3. A gut punch: they're stunned, doubled over, for a beat; then a punch to the chin snaps their head back; a short
 *    pause, then BOOM:
 * 4. The rise: the backdrop turns to green speed lines on both screens; a straight-up uppercut, hit, hit, and the last
 *    sends them flying high, a column of blue afterimages under you.
 * If they got out of reach of the gut strike: the failsafe, a multi-hit rise that still catches anyone close or above.
 *
 * Damage as other Ultimates do (raw, PvpMelee.jutsuShare for players).
 */
final class TrueDragon {
    private static final Logger LOG = LogManager.getLogger("ninjatools/truedragon");
    private static final int POWER_UP = 10;
    private static final int RUSH = 4;
    private static final int STRIKE_AT = POWER_UP + RUSH;
    /** The gut punch, then they hang there stunned a beat before the chin punch, then a short pause before the rise. */
    private static final int BODY_AT = STRIKE_AT + 14;
    private static final int RISE_AT = BODY_AT + 4;
    private static final int[] RISE_HITS = {RISE_AT, RISE_AT + 4, RISE_AT + 8};
    private static final int END = RISE_AT + 22;
    private static final float GUT_DAMAGE = 40.0F;
    private static final float BODY_DAMAGE = 30.0F;
    private static final float RISE_DAMAGE = 40.0F;
    private static final float FINAL_DAMAGE = 160.0F;
    private static final float FAILSAFE_DAMAGE = 30.0F;
    private static final double STRIKE_REACH = 2.8D;
    private static final net.minecraft.core.particles.DustParticleOptions BLUE =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.25F, 0.45F, 1.0F), 1.6F);
    private static final net.minecraft.core.particles.DustParticleOptions VIOLET =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.75F, 0.55F, 1.0F), 1.4F);

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        int age;
        boolean landed;
        boolean failsafe;
        int failsafeHits;
        Vec3 rushFrom;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();

    private TrueDragon() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(TrueDragon::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return NinjaCombat.barehanded(p);
    }

    static void start(ServerPlayer p, LivingEntity t) {
        ULTS.add(new Ult(p, t));
        // The power-up freeze: both held, your screen dims.
        NinjaCombat.freeze(p, POWER_UP, null);
        NinjaCombat.freeze(t, POWER_UP, null);
        NinjaNet.superFx(p, 0, POWER_UP);
        NinjaCombat.sound(p, SoundEvents.f_11893_, 1.0F, 0.6F);
        NinjaCombat.scSound(p, "rasengan_start", SoundEvents.f_12090_, 0.6F, 1.6F);
        p.m_5661_(Component.m_237113_("TRUE DRAGON RISE").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("TRUE DRAGON RISE").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        }
        LOG.info("{} started True Dragon Rise on {}", p.m_7755_().getString(), t.m_7755_().getString());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext();) {
            Ult u = it.next();
            if (tick(u)) {
                it.remove();
                if (u.t.m_6084_()) {
                    try {
                        CustomAnimations.stopAnimation(u.t);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private static Vec3 dirTo(ServerPlayer p, LivingEntity t) {
        Vec3 d = t.m_20182_().m_82546_(p.m_20182_());
        Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
        return flat.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
    }

    /** true when it's over. */
    private static boolean tick(Ult u) {
        u.age++;
        ServerPlayer p = u.p;
        LivingEntity t = u.t;
        if (!p.m_6084_() || p.m_213877_()) {
            return true;
        }
        if (u.failsafe) {
            return failsafe(u);
        }
        ServerLevel level = u.level;
        if (u.age < POWER_UP) {
            // Blue sparks flickering round you.
            level.m_8767_(ParticleTypes.f_175830_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 3, 0.5D, 0.7D, 0.5D, 0.05D);
            level.m_8767_(BLUE, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 2, 0.5D, 0.8D, 0.5D, 0.0D);
            return false;
        }
        if (u.age >= POWER_UP && u.age < STRIKE_AT) {
            // The rush: a few quick steps' worth each tick, straight at them, a blue copy left behind each time.
            if (u.rushFrom == null) {
                u.rushFrom = p.m_20182_();
                NinjaCombat.animate(p, "ninjatools:rasengan_thrust", 1.6F);
                NinjaCombat.scSound(p, "throwpunch", SoundEvents.f_12317_, 1.0F, 0.7F);
            }
            NinjaNet.blueAfterimage(p);
            if (t.m_6084_()) {
                Vec3 dir = dirTo(p, t);
                Vec3 stop = t.m_20182_().m_82546_(dir.m_82490_(1.3D));
                double f = (u.age - POWER_UP + 1) / (double) RUSH;
                Vec3 at = u.rushFrom.m_82549_(stop.m_82546_(u.rushFrom).m_82490_(f));
                if (level.m_45756_(p, p.m_20191_().m_82383_(at.m_82546_(p.m_20182_())))) {
                    float yaw = (float) Math.toDegrees(Math.atan2(-dir.f_82479_, dir.f_82481_));
                    p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, p.m_146909_());
                }
            }
            return false;
        }
        if (u.age == STRIKE_AT) {
            if (!t.m_6084_() || p.m_20270_(t) > STRIKE_REACH) {
                // They got out of reach of the gut strike: the failsafe rise.
                u.failsafe = true;
                u.age = 0;
                NinjaCombat.animate(p, "ninjatools:ult_uppercut", 1.0F);
                NinjaCombat.freeze(p, 1, new Vec3(0.0D, 1.15D, 0.0D));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
                NinjaCombat.sound(p, SoundEvents.f_12314_, 1.0F, 1.0F);
                p.m_5661_(Component.m_237113_("DRAGON RISE!").m_130940_(ChatFormatting.GOLD), true);
                LOG.info("gut strike missed ({}): failsafe", t.m_6084_() ? String.format("%.1f blocks", p.m_20270_(t)) : "gone");
                return false;
            }
            u.landed = true;
            // The fist stays buried in their gut while they're stunned.
            NinjaCombat.holdPose(p, "ninjatools:gut_hold");
            hit(u, GUT_DAMAGE);
            NinjaCombat.holdPose(t, "ninjatools:gut_punched");
            // Stunned, doubled over: they stay put until the chin punch.
            NinjaCombat.freeze(t, BODY_AT - STRIKE_AT + 1, null);
            NinjaCombat.freeze(p, BODY_AT - STRIKE_AT, null);
            impact(u, VIOLET);
            HitSounds.heavy(t, 1.0F);
            NinjaCombat.shakeBoth(p, t, 1.4F);
            LOG.info("gut strike landed");
            return false;
        }
        if (!u.landed) {
            return true;
        }
        if (u.age > STRIKE_AT && u.age < BODY_AT && u.age % 3 == 0) {
            // Dazed: a few stars of pain while they hang there.
            level.m_8767_(ParticleTypes.f_123797_, t.m_20185_(), t.m_20186_() + t.m_20206_() + 0.2D, t.m_20189_(), 2, 0.25D, 0.1D, 0.25D, 0.0D);
        }
        if (u.age == BODY_AT) {
            // The punch to the chin: their head snaps back.
            // The same arm rips straight up from the gut into the chin.
            NinjaCombat.animate(p, "ninjatools:chin_punch", 1.0F);
            try {
                CustomAnimations.stopAnimation(t);
            } catch (Throwable ignored) {
            }
            NinjaCombat.animate(t, "ninjatools:parried", 1.4F);
            hit(u, BODY_DAMAGE);
            NinjaCombat.freeze(t, RISE_AT - BODY_AT + 1, null);
            NinjaCombat.freeze(p, RISE_AT - BODY_AT, null);
            Vec3 chin = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.85D, 0.0D).m_82549_(dirTo(p, t).m_82490_(-0.3D));
            level.m_8767_(ParticleTypes.f_123766_, chin.f_82479_, chin.f_82480_, chin.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.m_8767_(BLUE, chin.f_82479_, chin.f_82480_, chin.f_82481_, 14, 0.2D, 0.2D, 0.2D, 0.0D);
            level.m_8767_(ParticleTypes.f_123797_, chin.f_82479_, chin.f_82480_, chin.f_82481_, 10, 0.2D, 0.2D, 0.2D, 0.4D);
            HitSounds.heavy(t, 0.8F);
            NinjaCombat.shakeBoth(p, t, 1.2F);
            return false;
        }
        if (u.age == RISE_AT) {
            // BOOM: chakra blasting out at your feet as you go.
            for (int i = 0; i < 20; i++) {
                double a = Math.PI * 2.0D * i / 20.0D;
                level.m_8767_(BLUE, p.m_20185_() + Math.cos(a) * 0.4D, p.m_20186_() + 0.1D, p.m_20189_() + Math.sin(a) * 0.4D,
                        0, Math.cos(a), 0.3D, Math.sin(a), 0.5D);
            }
            NinjaCombat.sound(p, SoundEvents.f_11913_, 1.2F, 0.7F);
            NinjaCombat.shakeBoth(p, t, 1.8F);
        }
        if (u.age == RISE_AT) {
            // The rise, on a green backdrop of speed lines.
            int fx = END - RISE_AT;
            NinjaNet.superFx(p, 1, fx);
            if (t instanceof ServerPlayer tp) {
                NinjaNet.superFx(tp, 1, fx);
            }
            NinjaCombat.animate(p, "ninjatools:ult_uppercut", 0.8F);
            p.m_21011_(InteractionHand.MAIN_HAND, true);
            try {
                CustomAnimations.stopAnimation(t);
            } catch (Throwable ignored) {
            }
            NinjaCombat.freeze(p, 1, new Vec3(0.0D, 1.3D, 0.0D));
            p.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 50, 0));
            t.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 60, 0));
            Vec3 dir = dirTo(p, t);
            NinjaCombat.freeze(t, 1, new Vec3(dir.f_82479_ * 0.1D, 1.3D, dir.f_82481_ * 0.1D));
            NinjaCombat.sound(p, SoundEvents.f_12314_, 1.2F, 0.7F);
            NinjaCombat.scSound(p, "throwpunch", SoundEvents.f_12317_, 1.2F, 0.5F);
        }
        if (u.age >= RISE_AT && u.age < RISE_AT + 10) {
            // The column of blue copies under you as you go up.
            NinjaNet.blueAfterimage(p);
        }
        for (int i = 0; i < RISE_HITS.length; i++) {
            if (u.age == RISE_HITS[i] && t.m_6084_()) {
                boolean last = i == RISE_HITS.length - 1;
                hit(u, last ? FINAL_DAMAGE : RISE_DAMAGE);
                impact(u, last ? VIOLET : BLUE);
                HitSounds.heavy(t, last ? 1.0F : 0.6F);
                if (last) {
                    Vec3 dir = dirTo(p, t);
                    NinjaCombat.freeze(t, 2, new Vec3(dir.f_82479_ * 0.9D, 1.6D, dir.f_82481_ * 0.9D));
                    NinjaCombat.sound(t, SoundEvents.f_11913_, 1.5F, 0.5F);
                    NinjaCombat.shakeBoth(p, t, 2.0F);
                    NinjaCombat.assistLaunched(p, t);
                    LOG.info("True Dragon Rise finished on {}", t.m_7755_().getString());
                } else {
                    NinjaCombat.freeze(t, 1, new Vec3(0.0D, 1.1D, 0.0D));
                    NinjaCombat.shakeBoth(p, t, 1.0F);
                }
            }
        }
        return u.age >= END;
    }

    /** The hit spark: a white-violet burst where it lands (the sprite games' flash), small and quick. */
    private static void impact(Ult u, net.minecraft.core.particles.ParticleOptions colour) {
        LivingEntity t = u.t;
        Vec3 at = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.5D, 0.0D).m_82549_(dirTo(u.p, t).m_82490_(-0.3D));
        u.level.m_8767_(ParticleTypes.f_123766_, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        u.level.m_8767_(colour, at.f_82479_, at.f_82480_, at.f_82481_, 14, 0.25D, 0.25D, 0.25D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_123797_, at.f_82479_, at.f_82480_, at.f_82481_, 10, 0.2D, 0.2D, 0.2D, 0.4D);
    }

    /** Failsafe: a multi-hit rising uppercut, catching whoever is close or above as you go up. */
    private static boolean failsafe(Ult u) {
        ServerPlayer p = u.p;
        if (u.age <= 10) {
            NinjaNet.blueAfterimage(p);
            if (u.age % 3 == 0 && u.failsafeHits < 3) {
                u.failsafeHits++;
                for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82377_(2.5D, 3.0D, 2.5D))) {
                    if (e == p || !e.m_6084_() || e.m_7307_(p) || e instanceof AnimatedClone) {
                        continue;
                    }
                    e.f_19802_ = 0;
                    e.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(e, FAILSAFE_DAMAGE));
                    HitSounds.heavy(e, 0.5F);
                    NinjaCombat.freeze(e, 1, new Vec3(0.0D, u.failsafeHits == 3 ? 1.3D : 0.9D, 0.0D));
                    if (u.failsafeHits == 3) {
                        NinjaCombat.assistLaunched(p, e);
                    }
                }
            }
        }
        return u.age >= 14;
    }

    private static void hit(Ult u, float raw) {
        LivingEntity t = u.t;
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(t, raw));
    }
}
