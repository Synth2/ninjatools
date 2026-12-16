package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * WIND RELEASE, Five Elements update (ElementPack). Drawn by WindJutsuClient.
 * - Cutting Whirlwind (Kamaitachi): three blades of wind sweep across in front of you, left-right-left, cutting and
 *   shoving everyone they cross sideways.
 * - Gale Palm (Reppusho): a palm thrust fires a compressed air cannon straight ahead; the first one it meets is blown
 *   far back.
 * - Pressure Damage (Ultimate, Elements tab, Wind Release + full meter): a ball of crushed air gathered over your
 *   hands, thrown; it bursts into a huge sphere of wind that flings everyone, then a shredding vortex spins them round
 *   and up, and a last blast throws them out.
 * Blocks are never touched.
 *
 * SRG names: m_20182_ position, m_146892_ getEyePosition, m_20154_ getLookAngle, m_20185_/m_20186_/m_20189_ getX/Y/Z,
 * m_20206_ getBbHeight, m_20184_ getDeltaMovement, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_6084_ isAlive,
 * m_213877_ isRemoved, m_7755_ getName, m_6907_ players, f_8906_ connection, m_9829_ send, m_20191_ getBoundingBox,
 * m_82400_ inflate, m_82390_ contains, m_82371_ clip.
 */
final class WindJutsu {
    private WindJutsu() {
    }

    static void init() {
    }

    private static Vec3 centre(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    private static Vec3 flatLook(ServerPlayer p) {
        Vec3 l = p.m_20154_();
        Vec3 f = new Vec3(l.f_82479_, 0.0D, l.f_82481_);
        return f.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : f.m_82541_();
    }

    private static void push(LivingEntity e, Vec3 v) {
        e.m_20256_(e.m_20184_().m_82549_(v));
        e.f_19864_ = true;
    }

    // ================================================================ Cutting Whirlwind

    static final int BLADES = 3;
    static final int BLADE_GAP = 6;
    static final int BLADE_SWEEP = 5;
    static final double WHIRL_REACH = 11.0D;
    /** Half the swept angle (radians). */
    static final double WHIRL_HALF = Math.toRadians(55.0D);

    static boolean cuttingWhirlwind(ServerPlayer p, ItemStack release) {
        NinjaCombat.animate(p, "ninjatools:lightning_chop_right", 1.2F);
        NinjaCombat.scSound(p, "wind", SoundEvents.f_11705_, 1.4F, 1.2F);
        ElementPack.start(new Whirlwind(p));
        ElementPack.LOG.info("{}: Cutting Whirlwind", p.m_7755_().getString());
        return true;
    }

    /** Packet: a = the caster's chest at the cast, b = the flat facing, f = age. */
    static final class Whirlwind extends ElementPack.Cast {
        final Vec3 origin, facing;
        final List<Set<LivingEntity>> cut = new ArrayList<>();

        Whirlwind(ServerPlayer p) {
            super(p);
            this.origin = p.m_20182_().m_82520_(0.0D, 1.1D, 0.0D);
            this.facing = flatLook(p);
            for (int i = 0; i < BLADES; i++) {
                cut.add(new HashSet<>());
            }
        }

        @Override
        boolean tick() {
            for (int i = 0; i < BLADES; i++) {
                int t = age - 2 - i * BLADE_GAP;
                if (t == 0) {
                    NinjaCombat.scSound(level, origin, "windblast", SoundEvents.f_11705_, 1.2F, 1.4F + 0.1F * i);
                }
                if (t >= 0 && t <= BLADE_SWEEP) {
                    sweep(i, t);
                }
            }
            ElementPack.fx(this, ElementPack.CUTTING_WHIRLWIND, origin, facing, age);
            return age >= 2 + (BLADES - 1) * BLADE_GAP + BLADE_SWEEP + 8;
        }

        /** Blade i (even: left to right, odd: right to left) at sweep tick t: hits who it has just crossed. */
        private void sweep(int i, int t) {
            double from = sweepAngle(i, t - 1), to = sweepAngle(i, t);
            double lo = Math.min(from, to) - 0.08D, hi = Math.max(from, to) + 0.08D;
            double sign = i % 2 == 0 ? 1.0D : -1.0D;
            AABB box = new AABB(origin, origin).m_82377_(WHIRL_REACH + 1.0D, 3.0D, WHIRL_REACH + 1.0D);
            for (LivingEntity e : ElementPack.targets(this, box)) {
                Vec3 d = new Vec3(e.m_20185_() - origin.f_82479_, 0.0D, e.m_20189_() - origin.f_82481_);
                double dist = d.m_82553_();
                if (dist > WHIRL_REACH || dist < 0.3D || Math.abs(e.m_20186_() + e.m_20206_() * 0.5D - origin.f_82480_) > 3.0D) {
                    continue;
                }
                double ang = signedAngle(facing, d);
                if (ang < lo || ang > hi || !cut.get(i).add(e)) {
                    continue;
                }
                if (ElementPack.blockHit(level, origin, centre(e), p) != null || !ElementPack.hurt(p, e, 4.0F)) {
                    continue;
                }
                // Shoved along the blade's way round (to your right for a left-to-right blade).
                Vec3 along = new Vec3(-d.f_82481_, 0.0D, d.f_82479_).m_82541_().m_82490_(sign * 0.55D);
                push(e, new Vec3(along.f_82479_, 0.18D, along.f_82481_));
            }
        }
    }

    /** Angle (radians, from the facing, positive to the left) blade i has reached at sweep tick t. */
    static double sweepAngle(int i, double t) {
        double k = Math.max(0.0D, Math.min(1.0D, t / BLADE_SWEEP));
        double from = i % 2 == 0 ? WHIRL_HALF : -WHIRL_HALF;
        return from - 2.0D * from * k;
    }

    /** Signed flat angle from a to b (positive = b is to the left of a). */
    static double signedAngle(Vec3 a, Vec3 b) {
        double cross = a.f_82481_ * b.f_82479_ - a.f_82479_ * b.f_82481_;
        double dot = a.f_82479_ * b.f_82479_ + a.f_82481_ * b.f_82481_;
        return Math.atan2(cross, dot);
    }

    // ================================================================ Gale Palm

    static final double GALE_SPEED = 2.2D;
    static final int GALE_LIFE = 15;
    static final int GALE_BURST = 10;

    static boolean galePalm(ServerPlayer p, ItemStack release) {
        NinjaCombat.animate(p, "ninjatools:palm_strike_right", 1.3F);
        NinjaCombat.scSound(p, "windblast", SoundEvents.f_11705_, 1.5F, 0.9F);
        ElementPack.start(new Gale(p));
        ElementPack.LOG.info("{}: Gale Palm", p.m_7755_().getString());
        return true;
    }

    /** Packet: a = the cannon's front, b = its direction, f = 0 flying, 1 + ticks since it burst. */
    static final class Gale extends ElementPack.Cast {
        Vec3 pos;
        final Vec3 dir;
        int burstAt = -1;

        Gale(ServerPlayer p) {
            super(p);
            Vec3 eye = p.m_146892_();
            this.dir = p.m_20154_();
            this.pos = FireJutsu.clipped(p, eye, eye.m_82520_(0.0D, -0.3D, 0.0D).m_82549_(dir.m_82490_(0.8D)));
        }

        @Override
        boolean tick() {
            if (burstAt >= 0) {
                ElementPack.fx(this, ElementPack.GALE_PALM, pos, dir, 1.0F + age - burstAt);
                return age - burstAt >= GALE_BURST;
            }
            Vec3 next = pos.m_82549_(dir.m_82490_(GALE_SPEED));
            Vec3 block = ElementPack.blockHit(level, pos, next, p);
            Vec3 end = block != null ? block : next;
            LivingEntity hit = null;
            double best = Double.MAX_VALUE;
            for (LivingEntity e : ElementPack.targets(this, new AABB(pos, end).m_82400_(2.5D))) {
                AABB bb = e.m_20191_().m_82400_(1.0D);
                if (bb.m_82390_(pos) || bb.m_82371_(pos, end).isPresent()) {
                    double d = e.m_20182_().m_82554_(pos);
                    if (d < best) {
                        best = d;
                        hit = e;
                    }
                }
            }
            if (hit != null && !ElementPack.sees(level, pos, centre(hit), p)) {
                // Behind something solid (a door, a pane): the cannon stops at that instead.
                Vec3 wall = ElementPack.blockHit(level, pos, centre(hit), p);
                hit = null;
                if (wall != null) {
                    block = wall;
                    end = wall;
                }
            }
            if (hit != null) {
                Vec3 at = centre(hit);
                if (ElementPack.hurt(p, hit, 8.0F)) {
                    Vec3 v = hit.m_20184_();
                    hit.m_20256_(new Vec3(v.f_82479_ * 0.2D + dir.f_82479_ * 2.3D, 0.4D + Math.max(0.0D, dir.f_82480_) * 0.6D, v.f_82481_ * 0.2D + dir.f_82481_ * 2.3D));
                    hit.f_19864_ = true;
                    NinjaNet.shake(hit, 0.8F);
                }
                pos = at;
                burst();
                return false;
            }
            if (block != null || age >= GALE_LIFE) {
                pos = end;
                burst();
                return false;
            }
            pos = next;
            ElementPack.fx(this, ElementPack.GALE_PALM, pos, dir, 0.0F);
            return false;
        }

        private void burst() {
            burstAt = age;
            NinjaCombat.scSound(level, pos, "windblast", SoundEvents.f_11705_, 1.4F, 0.7F);
            ElementPack.fx(this, ElementPack.GALE_PALM, pos, dir, 1.0F);
        }
    }

    // ================================================================ Pressure Damage (Ultimate)

    static final int PD_GATHER = 24;
    static final int PD_FLIGHT_MAX = 40;
    static final int PD_SPHERE = 8;
    static final int PD_VORTEX = 40;
    static final int PD_END = PD_SPHERE + PD_VORTEX + 10;
    static final double PD_SPEED = 1.3D;
    static final double PD_R = 10.0D;
    static final float PD_BALL = 2.2F;

    static void startPressure(ServerPlayer p, LivingEntity aim) {
        Pressure c = new Pressure(p, aim);
        ElementPack.start(c);
        NinjaCombat.freeze(p, PD_GATHER + 2, null);
        NinjaCombat.holdPose(p, "ninjatools:ball_overhead");
        Component title = Component.m_237113_("WIND RELEASE: PRESSURE DAMAGE").m_130944_(ChatFormatting.WHITE, ChatFormatting.BOLD);
        for (ServerPlayer o : c.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(c.level, p.m_20182_(), "charging_chakra", SoundEvents.f_11736_, 2.0F, 0.9F);
        NinjaCombat.scSound(c.level, p.m_20182_(), "wind", SoundEvents.f_11705_, 2.0F, 0.6F);
        ElementPack.LOG.info("{}: Pressure Damage at {}", p.m_7755_().getString(), aim == null ? "where they looked" : aim.m_7755_().getString());
    }

    static boolean pressureBusy(ServerPlayer p) {
        return ElementPack.busy(p, Pressure.class);
    }

    /** Packet: f = 0 gathering / 1 flying (a = the ball), 2 + ticks since it burst (a = the centre); -1 = cancelled. */
    static final class Pressure extends ElementPack.Cast {
        final LivingEntity aim;
        Vec3 ball, vel, centre;
        int launchAt = -1, burstAt = -1;

        Pressure(ServerPlayer p, LivingEntity aim) {
            super(p);
            this.aim = aim;
        }

        private Vec3 gatherPoint() {
            Vec3 eye = p.m_146892_();
            return FireJutsu.clipped(p, eye, eye.m_82520_(0.0D, 1.6D + PD_BALL, 0.0D).m_82549_(flatLook(p).m_82490_(0.6D)));
        }

        @Override
        boolean tick() {
            if (burstAt < 0 && ElementPack.gone(this)) {
                ElementPack.fx(this, ElementPack.PRESSURE_DAMAGE, p.m_20182_(), p.m_20182_(), -1.0F);
                return true;
            }
            if (launchAt < 0) {
                ball = gatherPoint();
                if (age >= PD_GATHER) {
                    launchAt = age;
                    NinjaCombat.stopPoseOf(p, "ninjatools:ball_overhead");
                    NinjaCombat.animate(p, "ninjatools:lava_slam", 1.2F);
                    Vec3 goal = aim != null && aim.m_6084_() ? centre(aim) : ElementPack.lookPoint(p, ElementUlts.RANGE);
                    Vec3 d = goal.m_82546_(ball);
                    vel = d.m_82556_() < 1.0E-4D ? p.m_20154_().m_82490_(PD_SPEED) : d.m_82541_().m_82490_(PD_SPEED);
                    NinjaCombat.scSound(level, ball, "windblast", SoundEvents.f_11705_, 3.0F, 0.5F);
                }
                ElementPack.fx(this, ElementPack.PRESSURE_DAMAGE, ball, p.m_20182_(), 0.0F);
                return false;
            }
            if (burstAt < 0) {
                if (aim != null && aim.m_6084_() && !aim.m_213877_()) {
                    Vec3 want = centre(aim).m_82546_(ball);
                    if (want.m_82556_() > 1.0E-4D) {
                        vel = vel.m_82490_(0.85D).m_82549_(want.m_82541_().m_82490_(PD_SPEED * 0.15D)).m_82541_().m_82490_(PD_SPEED);
                    }
                }
                Vec3 next = ball.m_82549_(vel);
                Vec3 block = ElementPack.blockHit(level, ball, next, p);
                Vec3 end = block != null ? block : next;
                boolean touched = false;
                for (LivingEntity e : ElementPack.targets(this, new AABB(ball, end).m_82400_(PD_BALL + 1.0D))) {
                    AABB bb = e.m_20191_().m_82400_(PD_BALL * 0.8D);
                    if (bb.m_82390_(ball) || bb.m_82371_(ball, end).isPresent()) {
                        touched = true;
                        break;
                    }
                }
                if (touched || block != null || age - launchAt >= PD_FLIGHT_MAX) {
                    centre = touched ? ball.m_82549_(end.m_82546_(ball).m_82490_(0.5D)) : block != null ? ElementPack.backOff(block, ball, 0.6D) : end;
                    burstAt = age;
                    burst();
                } else {
                    ball = next;
                    ElementPack.fx(this, ElementPack.PRESSURE_DAMAGE, ball, p.m_20182_(), 1.0F);
                    return false;
                }
            }
            int t = age - burstAt;
            if (t > PD_SPHERE && t < PD_SPHERE + PD_VORTEX && t % 6 == 0) {
                vortex();
            }
            if (t == PD_SPHERE + PD_VORTEX) {
                finale();
            }
            if (t % 10 == 3 && t < PD_SPHERE + PD_VORTEX) {
                NinjaCombat.scSound(level, centre, "wind", SoundEvents.f_11705_, 2.5F, 0.6F + 0.02F * t);
            }
            ElementPack.fx(this, ElementPack.PRESSURE_DAMAGE, centre, p.m_20182_(), 2.0F + t);
            return t >= PD_END;
        }

        @Override
        void end() {
            NinjaCombat.stopPoseOf(p, "ninjatools:ball_overhead");
        }

        private List<LivingEntity> inside(double r) {
            List<LivingEntity> out = new ArrayList<>();
            for (LivingEntity e : ElementPack.targets(this, new AABB(centre, centre).m_82400_(r))) {
                if (centre(e).m_82554_(centre) <= r && ElementPack.sees(level, centre, centre(e), p)) {
                    out.add(e);
                }
            }
            return out;
        }

        private void shake(float amount) {
            for (ServerPlayer o : level.m_6907_()) {
                double d = o.m_20182_().m_82554_(centre);
                if (d < 64.0D) {
                    NinjaNet.shake(o, (float) (amount * (1.0D - d / 64.0D * 0.6D)));
                }
            }
        }

        /** The sphere bursting out: a share and a fling outward. */
        private void burst() {
            NinjaCombat.scSound(level, centre, "windblast", SoundEvents.f_11705_, 5.0F, 0.4F);
            NinjaCombat.scSound(level, centre, "explosion", SoundEvents.f_11705_, 4.0F, 0.9F);
            shake(1.6F);
            int n = 0;
            for (LivingEntity e : inside(PD_R)) {
                Vec3 out = centre(e).m_82546_(centre);
                out = out.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 1.0D, 0.0D) : out.m_82541_();
                ElementPack.ultHit(p, e, 0.18F, 6.0F);
                NinjaCombat.freeze(e, 1, new Vec3(out.f_82479_ * 0.9D, 0.5D + Math.max(0.0D, out.f_82480_) * 0.5D, out.f_82481_ * 0.9D));
                n++;
            }
            ElementPack.LOG.info("{}: Pressure Damage burst at {}, hit {}", p.m_7755_().getString(), centre, n);
        }

        /** The vortex: everyone within the sphere spun round the middle and lifted, shredded a little each pulse. */
        private void vortex() {
            for (LivingEntity e : inside(PD_R + 2.0D)) {
                ElementPack.ultHit(p, e, 0.02F, 1.0F);
                Vec3 to = new Vec3(centre.f_82479_ - e.m_20185_(), 0.0D, centre.f_82481_ - e.m_20189_());
                double d = to.m_82553_();
                Vec3 in = d < 1.0E-3D ? Vec3.f_82478_ : to.m_82490_(1.0D / d);
                Vec3 round = new Vec3(-in.f_82481_, 0.0D, in.f_82479_);
                double lift = e.m_20186_() < centre.f_82480_ + 6.0D ? 0.32D : 0.06D;
                e.m_20256_(new Vec3(round.f_82479_ * 0.75D + in.f_82479_ * 0.25D, lift, round.f_82481_ * 0.75D + in.f_82481_ * 0.25D));
                e.f_19864_ = true;
                e.m_183634_();
            }
        }

        /** The last blast: thrown out of the vortex. */
        private void finale() {
            NinjaCombat.scSound(level, centre, "windblast", SoundEvents.f_11705_, 5.0F, 0.6F);
            shake(1.2F);
            for (LivingEntity e : inside(PD_R + 4.0D)) {
                Vec3 out = new Vec3(e.m_20185_() - centre.f_82479_, 0.0D, e.m_20189_() - centre.f_82481_);
                out = out.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : out.m_82541_();
                ElementPack.ultHit(p, e, 0.1F, 4.0F);
                NinjaCombat.freeze(e, 1, new Vec3(out.f_82479_ * 1.4D, 0.6D, out.f_82481_ * 1.4D));
            }
        }
    }
}
