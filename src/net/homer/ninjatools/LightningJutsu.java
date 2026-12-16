package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * LIGHTNING RELEASE, Five Elements update (ElementPack). Drawn by LightningJutsuClient.
 * - Chidori Senbon: eight needles of lightning flicked out in a fan; each one that lands numbs them for a moment.
 * - Chidori Sharp Spear (Eiso): a blade of lightning shoots out of your hand up to 13 blocks where you look, piercing
 *   everyone along it (stopped by blocks), holds a moment and pulls back.
 * - Four Pillar Bind (Shichushibari): four stone pillars burst up round whoever you face (on the ground, in sight) and
 *   lightning arcs between them: held in place for three seconds, shocked every half second; lifted off the ground,
 *   walked out or the caster gone = the bind breaks (its stun is short top-ups, so it runs out at once).
 * Blocks are never touched (the pillars are drawn, not placed).
 *
 * SRG names: m_20182_ position, m_146892_ getEyePosition, m_20154_ getLookAngle, m_20206_ getBbHeight, m_20191_
 * getBoundingBox, m_82400_ inflate, m_82390_ contains, m_82371_ clip, m_6084_ isAlive, m_213877_ isRemoved, m_9236_
 * level, m_7292_ addEffect, m_7755_ getName, m_146908_ getYRot.
 */
final class LightningJutsu {
    private LightningJutsu() {
    }

    static void init() {
    }

    private static Vec3 centre(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    /** About where the right hand is (in front of the right shoulder). */
    static Vec3 hand(ServerPlayer p) {
        Vec3 look = p.m_20154_();
        Vec3 right = new Vec3(-look.f_82481_, 0.0D, look.f_82479_);
        right = right.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : right.m_82541_();
        Vec3 eye = p.m_146892_();
        return FireJutsu.clipped(p, eye, eye.m_82520_(0.0D, -0.45D, 0.0D).m_82549_(look.m_82490_(0.6D)).m_82549_(right.m_82490_(-0.35D)));
    }

    // ================================================================ Chidori Senbon

    static final int NEEDLES = 8;
    static final double NEEDLE_SPEED = 2.6D;
    static final int NEEDLE_LIFE = 14;
    static final int NEEDLE_SPARK = 6;

    static boolean senbon(ServerPlayer p, ItemStack release) {
        NinjaCombat.animate(p, "ninjatools:kunai_fan_throw", 1.4F);
        NinjaCombat.scSound(p, "chidori", SoundEvents.f_11705_, 0.8F, 1.6F);
        NinjaCombat.scSound(p, "senbon", SoundEvents.f_11705_, 1.2F, 1.0F);
        Vec3 look = p.m_20154_();
        Vec3 side = new Vec3(-look.f_82481_, 0.0D, look.f_82479_);
        side = side.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : side.m_82541_();
        Vec3 from = hand(p);
        for (int i = 0; i < NEEDLES; i++) {
            double k = (i - (NEEDLES - 1) / 2.0D) / ((NEEDLES - 1) / 2.0D);
            Vec3 dir = look.m_82549_(side.m_82490_(k * 0.22D)).m_82520_(0.0D, (i % 2 == 0 ? 0.03D : -0.03D), 0.0D).m_82541_();
            ElementPack.start(new Needle(p, from, dir));
        }
        ElementPack.LOG.info("{}: Chidori Senbon", p.m_7755_().getString());
        return true;
    }

    /** Packet: a = the needle's tip, b = its velocity, f = 0 flying / 1 + ticks since it landed. */
    static final class Needle extends ElementPack.Cast {
        Vec3 pos;
        final Vec3 vel;
        int landedAt = -1;

        Needle(ServerPlayer p, Vec3 from, Vec3 dir) {
            super(p);
            this.pos = from;
            this.vel = dir.m_82490_(NEEDLE_SPEED);
        }

        @Override
        boolean tick() {
            if (landedAt >= 0) {
                ElementPack.fx(this, ElementPack.CHIDORI_SENBON, pos, vel, 1.0F + age - landedAt);
                return age - landedAt >= NEEDLE_SPARK;
            }
            Vec3 next = pos.m_82549_(vel);
            Vec3 block = ElementPack.blockHit(level, pos, next, p);
            Vec3 end = block != null ? block : next;
            LivingEntity hit = null;
            double best = Double.MAX_VALUE;
            for (LivingEntity e : ElementPack.targets(this, new AABB(pos, end).m_82400_(1.0D))) {
                AABB bb = e.m_20191_().m_82400_(0.2D);
                if (bb.m_82390_(pos) || bb.m_82371_(pos, end).isPresent()) {
                    double d = e.m_20182_().m_82554_(pos);
                    if (d < best && ElementPack.sees(level, pos, centre(e), p)) {
                        best = d;
                        hit = e;
                    }
                }
            }
            if (hit != null) {
                if (ElementPack.hurt(p, hit, 3.0F)) {
                    Hitstun.stun(hit, 6);
                    hit.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, 1, false, false));
                }
                pos = centre(hit);
                land();
                return false;
            }
            if (block != null || age >= NEEDLE_LIFE) {
                pos = end;
                land();
                return false;
            }
            pos = next;
            ElementPack.fx(this, ElementPack.CHIDORI_SENBON, pos, vel, 0.0F);
            return false;
        }

        private void land() {
            landedAt = age;
            NinjaCombat.scSound(level, pos, "senbon_impact", SoundEvents.f_11705_, 0.5F, 1.4F);
            ElementPack.fx(this, ElementPack.CHIDORI_SENBON, pos, vel, 1.0F);
        }
    }

    // ================================================================ Chidori Sharp Spear

    static final double SPEAR_REACH = 13.0D;
    static final int SPEAR_OUT = 3;
    static final int SPEAR_HOLD = 9;
    static final int SPEAR_END = 13;

    static boolean spear(ServerPlayer p, ItemStack release) {
        NinjaCombat.animate(p, "ninjatools:chidori_impale", 1.4F);
        NinjaCombat.scSound(p, "chidori", SoundEvents.f_11705_, 1.4F, 1.3F);
        NinjaCombat.scSound(p, "lightning_shoot", SoundEvents.f_11705_, 1.4F, 1.0F);
        ElementPack.start(new Spear(p));
        ElementPack.LOG.info("{}: Chidori Sharp Spear", p.m_7755_().getString());
        return true;
    }

    /** How far the spear reaches at age a (0..1 of SPEAR_REACH): out fast, held, back. */
    static float spearLength(float a) {
        if (a < SPEAR_OUT) {
            return a / SPEAR_OUT;
        }
        if (a < SPEAR_HOLD) {
            return 1.0F;
        }
        return Math.max(0.0F, 1.0F - (a - SPEAR_HOLD) / (SPEAR_END - SPEAR_HOLD));
    }

    /** Packet: a = the hand, b = the tip (already cut short by blocks), f = age. */
    static final class Spear extends ElementPack.Cast {
        final Set<LivingEntity> pierced = new HashSet<>();

        Spear(ServerPlayer p) {
            super(p);
        }

        @Override
        boolean tick() {
            if (ElementPack.gone(this)) {
                return true;
            }
            Vec3 from = hand(p);
            Vec3 want = from.m_82549_(p.m_20154_().m_82490_(SPEAR_REACH * spearLength(age)));
            Vec3 block = ElementPack.blockHit(level, from, want, p);
            Vec3 tip = block != null ? block : want;
            if (age <= SPEAR_HOLD) {
                for (LivingEntity e : ElementPack.targets(this, new AABB(from, tip).m_82400_(1.0D))) {
                    AABB bb = e.m_20191_().m_82400_(0.4D);
                    if ((bb.m_82390_(from) || bb.m_82371_(from, tip).isPresent()) && pierced.add(e) && ElementPack.sees(level, from, centre(e), p)
                            && ElementPack.hurt(p, e, 14.0F)) {
                        Hitstun.stun(e, 12);
                        e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 2, false, false));
                        NinjaCombat.scSound(level, centre(e), "electricity", SoundEvents.f_11705_, 1.0F, 1.2F);
                    }
                }
            }
            ElementPack.fx(this, ElementPack.CHIDORI_SPEAR, from, tip, age);
            return age >= SPEAR_END;
        }
    }

    // ================================================================ Four Pillar Bind

    static final int PILLAR_RISE = 6;
    static final int BIND_TICKS = 60;
    static final int BIND_END = PILLAR_RISE + BIND_TICKS + 8;
    static final double PILLAR_R = 2.2D;
    static final float PILLAR_H = 3.4F;

    static boolean fourPillar(ServerPlayer p, ItemStack release) {
        LivingEntity target = NinjaCombat.findTarget(p, 20.0D);
        if (target == null) {
            ElementPack.say(p, "Four Pillar Bind: face someone (20 blocks)");
            return false;
        }
        if (!ElementPack.sees((net.minecraft.server.level.ServerLevel) p.m_9236_(), p.m_146892_(), centre(target), p)) {
            ElementPack.say(p, "Four Pillar Bind: they're behind something solid");
            return false;
        }
        Vec3 ground = ElementPack.groundUnder((net.minecraft.server.level.ServerLevel) p.m_9236_(), target.m_20182_(), 6.0D, p);
        if (ground == null || !target.m_20096_()) {
            ElementPack.say(p, "Four Pillar Bind: they must be on the ground");
            return false;
        }
        NinjaCombat.animate(p, "ninjatools:seal_palm_right", 1.2F);
        NinjaCombat.scSound(target, "rocks", SoundEvents.f_11705_, 1.4F, 1.0F);
        ElementPack.start(new Bind(p, target, ground));
        ElementPack.LOG.info("{}: Four Pillar Bind on {}", p.m_7755_().getString(), target.m_7755_().getString());
        return true;
    }

    /** Packet: a = their middle (or where they were), b = the ground under them at the cast, f = age. */
    static final class Bind extends ElementPack.Cast {
        final LivingEntity target;
        final Vec3 ground;
        Vec3 held;
        boolean broken;

        Bind(ServerPlayer p, LivingEntity target, Vec3 ground) {
            super(p);
            this.target = target;
            this.ground = ground;
            this.held = centre(target);
        }

        @Override
        boolean tick() {
            if (ElementPack.gone(this) && age < BIND_END - 8) {
                broken = true;
            }
            int t = age - PILLAR_RISE;
            if (!broken && t >= 0 && t < BIND_TICKS) {
                boolean there = !ElementPack.gone(this) && target.m_6084_() && !target.m_213877_() && target.m_9236_() == level && ElementPack.canHit(p, target)
                        && target.m_20096_() && target.m_20182_().m_82554_(ground) < PILLAR_R + 1.5D;
                if (!there) {
                    broken = true;
                } else {
                    if (t == 0) {
                        NinjaCombat.scSound(level, held, "electricity", SoundEvents.f_11705_, 1.6F, 0.9F);
                    }
                    // Kept topped up rather than set for the whole hold, so a longer stun from another move is never ours.
                    if (t % 2 == 0) {
                        Hitstun.stun(target, 5);
                    }
                    NinjaCombat.freeze(target, 3, null);
                    held = centre(target);
                    if (t % 10 == 5) {
                        if (ElementPack.hurt(p, target, 2.0F)) {
                            NinjaCombat.scSound(level, held, "electricity", SoundEvents.f_11705_, 0.8F, 1.4F);
                        }
                    }
                }
            }
            if (broken && age < BIND_END - 8) {
                // Let go (they left, died or became an ally): the pillars sink at once.
                // Only what our own top-ups and shock pulses leave (5 ticks, a hit = Hitstun.HIT) is ended: a longer stun
                // is another move's, it stays.
                if (age > PILLAR_RISE && Hitstun.left(target) <= Math.max(5L, Hitstun.HIT)) {
                    Hitstun.clear(target);
                }
                age = Math.max(age, BIND_END - 8);
            }
            ElementPack.fx(this, ElementPack.FOUR_PILLAR, held, ground, age);
            return age >= BIND_END;
        }
    }
}
