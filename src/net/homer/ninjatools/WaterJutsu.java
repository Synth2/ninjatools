package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.item.ItemJutsu;

import java.util.HashSet;
import java.util.Set;

/**
 * WATER RELEASE, Five Elements update (ElementPack). Drawn by WaterJutsuClient.
 * - Water Wall (Suijinheki): water bursts up and spins round you for a few seconds: shoves everyone out, washes away
 *   arrows and thrown things flying in, and blocks hits from anything shot at you (not punches).
 * - Great Waterfall (Daibakufu): a torrent pours down from high over whoever you face, pinning them down, then
 *   spreads out as a wave that throws everyone back.
 * - Water Fang Bullet (Suiga Dan): four water drills burst out of the ground round them, spiral up and stab in.
 * - Water Severing Wave (Suidanha): a razor-thin pressurized jet spat from the mouth that sweeps where you aim,
 *   slicing through guards/shields and popping targets up with brief hitstun for melee follow-ups.
 * Blocks are never touched.
 *
 * SRG names: m_20182_ position, m_20185_/m_20186_/m_20189_ getX/Y/Z, m_20206_ getBbHeight, m_45976_
 * getEntitiesOfClass, m_19749_ getOwner, m_146870_ discard, m_7640_ getDirectEntity, m_7639_ getEntity, m_20184_
 * getDeltaMovement, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_7292_ addEffect, m_6084_ isAlive, m_213877_
 * isRemoved, m_7755_ getName, m_20148_ getUUID, m_146892_ getEyePosition, m_20154_ getLookAngle, m_20191_
 * getBoundingBox, m_82400_ inflate, m_82390_ contains, m_82371_ clip, m_21254_ isBlocking, m_36384_ disableShield.
 */
final class WaterJutsu {
    private WaterJutsu() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, WaterJutsu::onAttacked);
    }

    private static Vec3 centre(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    static float easeOut(float k) {
        k = Math.max(0.0F, Math.min(1.0F, k));
        return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
    }

    private static void push(LivingEntity e, Vec3 v) {
        e.m_20256_(e.m_20184_().m_82549_(v));
        e.f_19864_ = true;
    }

    // ================================================================ Water Wall

    static final int WALL_TICKS = 70;
    static final int WALL_RISE = 6;
    static final double WALL_R = 2.6D;
    static final double WALL_H = 4.5D;

    static boolean waterWall(ServerPlayer p, ItemStack release) {
        if (ElementPack.busy(p, Wall.class)) {
            ElementPack.say(p, "Water Wall: already up");
            return false;
        }
        NinjaCombat.animate(p, "ninjatools:water_raise", 1.6F);
        NinjaCombat.scSound(p, "waterblast", SoundEvents.f_11705_, 1.5F, 1.0F);
        NinjaCombat.scSound(p, "waterstream", SoundEvents.f_11705_, 1.2F, 0.8F);
        ElementPack.start(new Wall(p));
        ElementPack.LOG.info("{}: Water Wall", p.m_7755_().getString());
        return true;
    }

    /** True while p's wall is up (blocks shots at them). */
    static boolean walled(LivingEntity e) {
        return e instanceof ServerPlayer p && ElementPack.busy(p, Wall.class);
    }

    /** Shots (anything hitting you through another entity: arrows, thrown weapons, jutsu bodies) stop at the wall. */
    private static void onAttacked(LivingAttackEvent event) {
        if (event.getEntity().m_9236_().m_5776_() || !walled(event.getEntity())) {
            return;
        }
        DamageSource src = event.getSource();
        Entity direct = src.m_7640_();
        if (direct != null && direct != src.m_7639_() && direct != event.getEntity()) {
            event.setCanceled(true);
        }
    }

    static final class Wall extends ElementPack.Cast {
        final Set<LivingEntity> burst = new HashSet<>();

        Wall(ServerPlayer p) {
            super(p);
        }

        @Override
        boolean tick() {
            if (ElementPack.gone(this)) {
                return true;
            }
            Vec3 c = p.m_20182_();
            AABB box = new AABB(c, c).m_82377_(WALL_R + 1.2D, 0.0D, WALL_R + 1.2D).m_82363_(0.0D, WALL_H, 0.0D).m_82363_(0.0D, -1.0D, 0.0D);
            for (LivingEntity e : ElementPack.targets(this, box)) {
                Vec3 out = new Vec3(e.m_20185_() - c.f_82479_, 0.0D, e.m_20189_() - c.f_82481_);
                double d = out.m_82553_();
                if (d > WALL_R + 1.2D) {
                    continue;
                }
                out = d < 1.0E-3D ? new Vec3(1.0D, 0.0D, 0.0D) : out.m_82490_(1.0D / d);
                if (age <= WALL_RISE && burst.add(e)) {
                    // The burst coming up: knocked out and up.
                    ElementPack.hurt(p, e, 4.0F);
                    push(e, new Vec3(out.f_82479_ * 1.1D, 0.45D, out.f_82481_ * 1.1D));
                } else {
                    push(e, new Vec3(out.f_82479_ * 0.22D, 0.0D, out.f_82481_ * 0.22D));
                }
            }
            // Arrows and thrown things flying in are washed away.
            for (Projectile pr : level.m_45976_(Projectile.class, box)) {
                Entity owner = pr.m_19749_();
                Vec3 to = new Vec3(c.f_82479_ - pr.m_20185_(), 0.0D, c.f_82481_ - pr.m_20189_());
                // How far it really moved this tick (a stuck arrow keeps its old deltaMovement but doesn't move).
                Vec3 v = new Vec3(pr.m_20185_() - pr.f_19854_, pr.m_20186_() - pr.f_19855_, pr.m_20189_() - pr.f_19856_);
                // Only ones flying in at the wall (not lying on the ground, not flying away, not far round it).
                boolean incoming = v.m_82556_() > 0.01D && to.m_82553_() <= WALL_R + 1.2D && (to.m_82556_() < 1.0E-4D || v.m_82526_(to) > 0.0D);
                if (incoming && (owner == null || !owner.m_20148_().equals(p.m_20148_()))) {
                    pr.m_146870_();
                    NinjaCombat.scSound(level, pr.m_20182_(), "waterblast", SoundEvents.f_11705_, 0.5F, 1.6F);
                }
            }
            if (age % 20 == 10) {
                NinjaCombat.scSound(level, c, "waterstream", SoundEvents.f_11705_, 0.8F, 0.9F);
            }
            ElementPack.fx(this, ElementPack.WATER_WALL, c, c, age);
            return age >= WALL_TICKS;
        }
    }

    // ================================================================ Great Waterfall

    static final int FALL_GATHER = 10;
    static final int FALL_END = 46;
    static final int WAVE_TICKS = 14;
    static final double FALL_R = 4.0D;
    static final double FALL_HIGH = 16.0D;
    static final double WAVE_R = 9.0D;

    static boolean waterfall(ServerPlayer p, ItemStack release) {
        LivingEntity target = NinjaCombat.findTarget(p, 28.0D);
        Vec3 aim = target != null ? target.m_20182_() : ElementPack.lookPoint(p, 24.0D);
        Vec3 ground = ElementPack.groundUnder((net.minecraft.server.level.ServerLevel) p.m_9236_(), aim, 16.0D, p);
        if (ground == null) {
            ElementPack.say(p, "Great Waterfall: no ground there");
            return false;
        }
        NinjaCombat.animate(p, "ninjatools:water_raise", 1.0F);
        NinjaCombat.scSound(p, "waterstream", SoundEvents.f_11705_, 1.5F, 0.6F);
        ElementPack.start(new Waterfall(p, ground));
        ElementPack.LOG.info("{}: Great Waterfall at {}", p.m_7755_().getString(), target == null ? ground : target.m_7755_().getString());
        return true;
    }

    static final class Waterfall extends ElementPack.Cast {
        final Vec3 ground;
        final Set<LivingEntity> waved = new HashSet<>();

        Waterfall(ServerPlayer p, Vec3 ground) {
            super(p);
            this.ground = ground;
        }

        @Override
        boolean tick() {
            if (age == FALL_GATHER) {
                NinjaCombat.scSound(level, ground, "waterfall", SoundEvents.f_11705_, 3.0F, 0.8F);
            }
            if (age > FALL_GATHER && age < FALL_END && (age - FALL_GATHER) % 5 == 1) {
                for (LivingEntity e : flat(FALL_R + 0.5D)) {
                    if (!ElementPack.hurt(p, e, 3.0F)) {
                        continue;
                    }
                    e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 12, 2, false, false));
                    Vec3 v = e.m_20184_();
                    e.m_20256_(new Vec3(v.f_82479_ * 0.5D, Math.min(v.f_82480_, -0.6D), v.f_82481_ * 0.5D));
                    e.f_19864_ = true;
                }
            }
            if (age == FALL_END) {
                NinjaCombat.scSound(level, ground, "waterblast", SoundEvents.f_11705_, 3.0F, 0.6F);
            }
            if (age >= FALL_END && age < FALL_END + WAVE_TICKS) {
                double r = WAVE_R * easeOut((age - FALL_END + 1) / (float) WAVE_TICKS);
                for (LivingEntity e : flat(r + 0.6D)) {
                    if (!waved.add(e)) {
                        continue;
                    }
                    Vec3 out = new Vec3(e.m_20185_() - ground.f_82479_, 0.0D, e.m_20189_() - ground.f_82481_);
                    out = out.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : out.m_82541_();
                    if (ElementPack.hurt(p, e, 5.0F)) {
                        push(e, new Vec3(out.f_82479_ * 1.2D, 0.5D, out.f_82481_ * 1.2D));
                    }
                }
            }
            ElementPack.fx(this, ElementPack.WATERFALL, ground, ground, age);
            return age >= FALL_END + WAVE_TICKS + 6;
        }

        private java.util.List<LivingEntity> flat(double r) {
            java.util.List<LivingEntity> out = new java.util.ArrayList<>();
            AABB box = new AABB(ground, ground).m_82377_(r, 0.0D, r).m_82363_(0.0D, 6.0D, 0.0D).m_82363_(0.0D, -2.0D, 0.0D);
            for (LivingEntity e : ElementPack.targets(this, box)) {
                double dx = e.m_20185_() - ground.f_82479_, dz = e.m_20189_() - ground.f_82481_;
                if (dx * dx + dz * dz <= r * r) {
                    out.add(e);
                }
            }
            return out;
        }
    }

    // ================================================================ Water Fang Bullet

    static final int FANGS = 4;
    static final int FANG_RISE = 8;
    static final int FANG_HIT = 14;
    static final int FANG_END = 30;
    static final double FANG_R = 3.0D;

    static boolean waterFang(ServerPlayer p, ItemStack release) {
        LivingEntity target = NinjaCombat.findTarget(p, 24.0D);
        if (target == null) {
            ElementPack.say(p, "Water Fang Bullet: face someone (24 blocks)");
            return false;
        }
        Vec3 ground = ElementPack.groundUnder((net.minecraft.server.level.ServerLevel) p.m_9236_(), target.m_20182_(), 12.0D, p);
        if (ground == null) {
            ground = target.m_20182_();
        }
        NinjaCombat.animate(p, "ninjatools:seal_palm_right", 1.2F);
        NinjaCombat.scSound(target, "waterstream", SoundEvents.f_11705_, 1.4F, 1.3F);
        ElementPack.start(new Fang(p, target, ground));
        ElementPack.LOG.info("{}: Water Fang Bullet on {}", p.m_7755_().getString(), target.m_7755_().getString());
        return true;
    }

    static final class Fang extends ElementPack.Cast {
        final LivingEntity target;
        final Vec3 ground;
        Vec3 aim;

        Fang(ServerPlayer p, LivingEntity target, Vec3 ground) {
            super(p);
            this.target = target;
            this.ground = ground;
            this.aim = centre(target);
        }

        @Override
        boolean tick() {
            boolean there = target.m_6084_() && !target.m_213877_() && target.m_9236_() == level && ElementPack.canHit(p, target);
            if (there && age <= FANG_HIT + 2 * FANGS) {
                aim = centre(target);
            }
            int i = age - FANG_HIT;
            if (i >= 0 && i % 2 == 0 && i / 2 < FANGS) {
                // One drill stabs in every other tick.
                if (there && target.m_20182_().m_82554_(ground) < FANG_R + 4.0D && ElementPack.hurt(p, target, 5.0F)) {
                    Vec3 v = target.m_20184_();
                    target.m_20256_(new Vec3(v.f_82479_ * 0.4D, 0.28D, v.f_82481_ * 0.4D));
                    target.f_19864_ = true;
                }
                NinjaCombat.scSound(level, aim, "waterblast", SoundEvents.f_11705_, 0.9F, 1.2F + 0.1F * (i / 2));
            }
            ElementPack.fx(this, ElementPack.WATER_FANG, aim, ground, age);
            return age >= FANG_END;
        }
    }

    // ================================================================ Water Severing Wave (Suidanha)

    static final double SEVER_REACH = 14.0D;
    static final int SEVER_OUT = 2;
    static final int SEVER_ACTIVE = 10;
    static final int SEVER_END = 13;

    private static Vec3 mouth(ServerPlayer p) {
        Vec3 eye = p.m_146892_();
        Vec3 want = eye.m_82520_(0.0D, -0.18D, 0.0D).m_82549_(p.m_20154_().m_82490_(0.55D));
        return FireJutsu.clipped(p, eye, want);
    }

    /** Reach fraction (0..1 of SEVER_REACH) at age a: shoots out fast, holds full length, tapers off. */
    static float severLength(float a) {
        if (a < SEVER_OUT) {
            return Math.max(0.25F, a / SEVER_OUT);
        }
        return 1.0F;
    }

    static boolean severingWave(ServerPlayer p, ItemStack release) {
        if (ElementPack.busy(p, Sever.class)) {
            ElementPack.say(p, "Water Severing Wave: already active");
            return false;
        }
        NinjaCombat.animate(p, "ninjatools:seal_palm_right", 1.5F);
        NinjaCombat.scSound(p, "waterblast", SoundEvents.f_11705_, 1.2F, 1.7F);
        NinjaCombat.scSound(p, "waterstream", SoundEvents.f_11705_, 1.3F, 1.85F);
        ElementPack.start(new Sever(p));
        ElementPack.LOG.info("{}: Water Severing Wave", p.m_7755_().getString());
        return true;
    }

    /** Packet: a = tip (clipped by blocks), b = mouth, f = age. */
    static final class Sever extends ElementPack.Cast {
        final Set<LivingEntity> cut = new HashSet<>();
        Vec3 prevDir;

        Sever(ServerPlayer p) {
            super(p);
            this.prevDir = p.m_20154_();
        }

        @Override
        boolean tick() {
            if (ElementPack.gone(this)) {
                return true;
            }
            Vec3 from = mouth(p);
            Vec3 dir = p.m_20154_();
            double len = SEVER_REACH * severLength(age);
            Vec3 delta = dir.m_82546_(prevDir);
            Vec3 sweep = new Vec3(delta.f_82479_, 0.0D, delta.f_82481_);
            sweep = sweep.m_82556_() > 1.0E-4D ? sweep.m_82541_() : new Vec3(dir.f_82479_, 0.0D, dir.f_82481_).m_82541_();

            if (age <= SEVER_ACTIVE) {
                int steps = age == 1 ? 1 : 3;
                for (int s = 1; s <= steps; s++) {
                    double k = s / (double) steps;
                    Vec3 subDir = prevDir.m_82549_(delta.m_82490_(k));
                    subDir = subDir.m_82556_() > 1.0E-6D ? subDir.m_82541_() : dir;
                    Vec3 subWant = from.m_82549_(subDir.m_82490_(len));
                    Vec3 subBlock = ElementPack.blockHit(level, from, subWant, p);
                    Vec3 subTip = subBlock != null ? subBlock : subWant;
                    for (LivingEntity e : ElementPack.targets(this, new AABB(from, subTip).m_82400_(1.0D))) {
                        AABB bb = e.m_20191_().m_82400_(0.32D);
                        if (!(bb.m_82390_(from) || bb.m_82371_(from, subTip).isPresent())) {
                            continue;
                        }
                        if (!cut.add(e) || !ElementPack.sees(level, from, centre(e), p)) {
                            continue;
                        }
                        if (!WaterJutsu.walled(e)) {
                            if (e instanceof ServerPlayer sp && NinjaCombat.blocks(sp, ItemJutsu.causeJutsuDamage(p, p))) {
                                NinjaCombat.guardBreak(p, sp);
                            }
                            if (e instanceof Player pl && pl.m_21254_()) {
                                pl.m_36384_(true);
                            }
                        }
                        if (ElementPack.hurt(p, e, 10.0F)) {
                            Hitstun.stun(e, 8);
                            Vec3 v = e.m_20184_();
                            e.m_20256_(new Vec3(v.f_82479_ * 0.35D + sweep.f_82479_ * 0.34D,
                                    Math.max(v.f_82480_ * 0.3D, 0.0D) + 0.38D,
                                    v.f_82481_ * 0.35D + sweep.f_82481_ * 0.34D));
                            e.f_19864_ = true;
                            NinjaCombat.scSound(level, centre(e), "waterblast", SoundEvents.f_11705_, 0.9F, 1.9F);
                            ElementPack.LOG.info("{}: Water Severing Wave cut {}", p.m_7755_().getString(), e.m_7755_().getString());
                        }
                    }
                }
            }

            Vec3 want = from.m_82549_(dir.m_82490_(len));
            Vec3 block = ElementPack.blockHit(level, from, want, p);
            Vec3 tip = block != null ? block : want;
            if (block != null && age <= SEVER_ACTIVE && age % 3 == 1) {
                NinjaCombat.scSound(level, tip, "waterstream", SoundEvents.f_11705_, 0.45F, 1.95F);
            }
            prevDir = dir;
            ElementPack.fx(this, ElementPack.WATER_SEVER, tip, from, age);
            return age >= SEVER_END;
        }
    }
}
