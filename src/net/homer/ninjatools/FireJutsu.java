package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * FIRE RELEASE, Five Elements update (ElementPack). Drawn by ElementPackClient.
 * - Phoenix Flower (Hosenka): six fireballs blown out in a fan, each curving onto whoever you face; small bursts.
 * - Running Fire (Hibashiri): a line of fire races along the ground to them and erupts under them in a pillar; the
 *   line it leaves keeps burning for a few seconds.
 * - Fire Dragon Flame Bullet (Karyu Endan): a fire dragon flies out, weaving, bends toward them and explodes.
 * - Searing Migraine (Ultimate, Elements tab, Fire Release + full meter): a huge fireball gathered at the mouth,
 *   thrown, bursting into a firestorm dome that keeps burning everyone inside.
 * Blocks are never touched (no fire placed).
 *
 * SRG names: m_20182_ position, m_146892_ getEyePosition, m_20154_ getLookAngle, m_20191_ getBoundingBox, m_82400_
 * inflate, m_82381_ intersects, m_82371_ AABB.clip, m_20206_ getBbHeight, m_20185_/m_20186_/m_20189_ getX/Y/Z,
 * m_20254_ setSecondsOnFire, m_20184_ getDeltaMovement, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_7292_
 * addEffect, m_6084_ isAlive, m_213877_ isRemoved, m_7755_ getName, m_6907_ players, f_8906_ connection, m_9829_ send.
 */
final class FireJutsu {
    private FireJutsu() {
    }

    static void init() {
    }

    /** Just in front of the mouth, never past a block in the way (spawned on this side of it). */
    private static Vec3 mouth(ServerPlayer p) {
        Vec3 eye = p.m_146892_();
        Vec3 want = eye.m_82520_(0.0D, -0.2D, 0.0D).m_82549_(p.m_20154_().m_82490_(0.7D));
        return clipped(p, eye, want);
    }

    /** want, or (if a block is between from and want) a point just before that block, at least from itself. */
    static Vec3 clipped(ServerPlayer p, Vec3 from, Vec3 want) {
        Vec3 block = ElementPack.blockHit((net.minecraft.server.level.ServerLevel) p.m_9236_(), from, want, p);
        if (block == null) {
            return want;
        }
        Vec3 d = want.m_82546_(from);
        double len = d.m_82553_();
        return len < 1.0E-6D ? from : from.m_82549_(d.m_82490_(Math.max(0.0D, block.m_82554_(from) - 0.15D) / len));
    }

    private static Vec3 centre(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    /** The point of the segment a..b nearest p: where a hit lands (never past the block the segment was cut at). */
    private static Vec3 onSegment(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 ab = b.m_82546_(a);
        double len2 = ab.m_82556_();
        if (len2 < 1.0E-8D) {
            return a;
        }
        double k = Math.max(0.0D, Math.min(1.0D, p.m_82546_(a).m_82526_(ab) / len2));
        return a.m_82549_(ab.m_82490_(k));
    }

    /** The first one it can touch along a short segment (fat by r), or null. */
    private static LivingEntity touching(ElementPack.Cast c, Vec3 from, Vec3 to, double r) {
        AABB box = new AABB(from, to).m_82400_(r + 1.0D);
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : ElementPack.targets(c, box)) {
            AABB bb = e.m_20191_().m_82400_(r);
            if (bb.m_82390_(from) || bb.m_82371_(from, to).isPresent()) {
                double d = e.m_20182_().m_82554_(from);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        return best;
    }

    // ================================================================ Phoenix Flower

    static final int PHOENIX_BALLS = 6;
    private static final double PHOENIX_SPEED = 1.05D;
    private static final int PHOENIX_LIFE = 50;
    /** Linger after the burst on the client (ticks). */
    static final int PHOENIX_BURST = 10;

    static boolean phoenixFlower(ServerPlayer p, ItemStack release) {
        LivingEntity target = NinjaCombat.findTarget(p, 32.0D);
        NinjaCombat.scSound((net.minecraft.server.level.ServerLevel) p.m_9236_(), p.m_20182_(), "flamethrow", SoundEvents.f_11705_, 1.2F, 1.4F);
        for (int i = 0; i < PHOENIX_BALLS; i++) {
            ElementPack.start(new PhoenixBall(p, target, i));
        }
        ElementPack.LOG.info("{}: Phoenix Flower at {}", p.m_7755_().getString(), target == null ? "nothing" : target.m_7755_().getString());
        return true;
    }

    static final class PhoenixBall extends ElementPack.Cast {
        final LivingEntity target;
        final int index;
        Vec3 pos, vel;
        boolean launched;

        PhoenixBall(ServerPlayer p, LivingEntity target, int index) {
            super(p);
            this.target = target;
            this.index = index;
        }

        @Override
        boolean tick() {
            int delay = index * 2;
            if (!launched) {
                if (age < delay) {
                    return false;
                }
                if (ElementPack.gone(this)) {
                    return true;
                }
                // Fan: spread sideways and a little up, the middle ones straighter.
                float spread = (index - (PHOENIX_BALLS - 1) / 2.0F) / ((PHOENIX_BALLS - 1) / 2.0F);
                Vec3 look = p.m_20154_();
                Vec3 side = new Vec3(-look.f_82481_, 0.0D, look.f_82479_);
                side = side.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : side.m_82541_();
                vel = look.m_82549_(side.m_82490_(spread * 0.55D)).m_82520_(0.0D, 0.12D + 0.1D * Math.abs(spread), 0.0D).m_82541_().m_82490_(PHOENIX_SPEED);
                pos = mouth(p);
                launched = true;
                NinjaCombat.scSound(level, pos, "flamethrow", SoundEvents.f_11705_, 0.5F, 1.6F + index * 0.05F);
            }
            int flying = age - delay;
            if (target != null && target.m_6084_() && !target.m_213877_() && flying > 3) {
                Vec3 want = centre(target).m_82546_(pos);
                if (want.m_82556_() > 1.0E-4D) {
                    double turn = Math.min(0.32D, 0.08D + flying * 0.012D);
                    vel = vel.m_82490_(1.0D - turn).m_82549_(want.m_82541_().m_82490_(PHOENIX_SPEED * turn)).m_82541_().m_82490_(PHOENIX_SPEED);
                }
            }
            Vec3 next = pos.m_82549_(vel);
            Vec3 block = ElementPack.blockHit(level, pos, next, p);
            LivingEntity hit = touching(this, pos, block != null ? block : next, 0.35D);
            if (hit != null || block != null || flying >= PHOENIX_LIFE) {
                Vec3 end = block != null ? block : next;
                Vec3 at = hit != null ? onSegment(pos, end, centre(hit)) : end;
                burst(at, hit);
                ElementPack.fx(this, ElementPack.PHOENIX_FLOWER, at, vel, 1.0F);
                return true;
            }
            pos = next;
            ElementPack.fx(this, ElementPack.PHOENIX_FLOWER, pos, vel, 0.0F);
            return false;
        }

        private void burst(Vec3 at, LivingEntity hit) {
            NinjaCombat.scSound(level, at, "explosion", SoundEvents.f_11705_, 0.45F, 1.7F);
            for (LivingEntity e : ElementPack.targets(this, new AABB(at, at).m_82400_(1.6D))) {
                if ((e == hit || e.m_20191_().m_82400_(1.2D).m_82390_(at)) && ElementPack.hurt(p, e, e == hit ? 6.0F : 3.0F)) {
                    e.m_20254_(3);
                }
            }
        }
    }

    // ================================================================ Running Fire

    private static final double RUN_SPEED = 1.15D;
    private static final int RUN_MAX = 34;
    static final int TRAIL_BURN = 70;
    static final int PILLAR_TICKS = 22;

    static boolean runningFire(ServerPlayer p, ItemStack release) {
        LivingEntity target = NinjaCombat.findTarget(p, 28.0D);
        // Out from the feet (knee high), never past a block in the way, then down to the ground.
        Vec3 knee = p.m_20182_().m_82520_(0.0D, 0.5D, 0.0D);
        Vec3 out = clipped(p, knee, knee.m_82549_(flatLook(p).m_82490_(1.2D)));
        Vec3 start = ElementPack.groundUnder((net.minecraft.server.level.ServerLevel) p.m_9236_(), out, 4.0D, p);
        if (start == null) {
            ElementPack.say(p, "Running Fire: stand on the ground");
            return false;
        }
        NinjaCombat.animate(p, "ninjatools:stomp", 1.4F);
        ElementPack.start(new RunningFire(p, target, start));
        ElementPack.LOG.info("{}: Running Fire at {}", p.m_7755_().getString(), target == null ? "nothing" : target.m_7755_().getString());
        return true;
    }

    private static Vec3 flatLook(ServerPlayer p) {
        Vec3 l = p.m_20154_();
        Vec3 f = new Vec3(l.f_82479_, 0.0D, l.f_82481_);
        return f.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : f.m_82541_();
    }

    static final class RunningFire extends ElementPack.Cast {
        final LivingEntity target;
        final Vec3 aimFallback;
        Vec3 head;
        final List<Vec3> trail = new ArrayList<>();
        final List<Integer> laid = new ArrayList<>();
        int eruptAt = -1;
        Vec3 pillar;
        final Map<LivingEntity, Integer> burnt = new HashMap<>();

        RunningFire(ServerPlayer p, LivingEntity target, Vec3 start) {
            super(p);
            this.target = target;
            this.head = start;
            this.aimFallback = start.m_82549_(flatLook(p).m_82490_(RUN_SPEED * RUN_MAX));
        }

        @Override
        boolean tick() {
            if (eruptAt < 0) {
                Vec3 goal = target != null && target.m_6084_() && !target.m_213877_() ? target.m_20182_() : aimFallback;
                Vec3 flat = new Vec3(goal.f_82479_ - head.f_82479_, 0.0D, goal.f_82481_ - head.f_82481_);
                double d = flat.m_82553_();
                boolean arrived = d < 1.0D && (target == null || Math.abs(target.m_20186_() - head.f_82480_) < 3.0D);
                if (d < 1.0E-3D) {
                    erupt(head);
                } else if (arrived || age >= RUN_MAX) {
                    erupt(arrived || target == null ? new Vec3(goal.f_82479_, head.f_82480_, goal.f_82481_) : head);
                } else {
                    Vec3 step = flat.m_82490_(Math.min(RUN_SPEED, d) / d);
                    Vec3 next = head.m_82549_(step);
                    Vec3 ground = ElementPack.groundUnder(level, next.m_82520_(0.0D, 2.0D, 0.0D), 5.0D, p);
                    if (ground == null || ElementPack.blockHit(level, head.m_82520_(0.0D, 0.6D, 0.0D), ground.m_82520_(0.0D, 0.6D, 0.0D), p) != null) {
                        // A wall or a drop: it erupts where it is.
                        erupt(head);
                    } else {
                        head = ground;
                        trail.add(head);
                        laid.add(age);
                        if (age % 4 == 0) {
                            NinjaCombat.scSound(level, head, "flamethrow", SoundEvents.f_11705_, 0.35F, 1.8F);
                        }
                    }
                }
            }
            burnTrail();
            if (eruptAt >= 0 && age - eruptAt == 3) {
                for (LivingEntity e : ElementPack.targets(this, new AABB(pillar, pillar).m_82377_(2.0D, 0.0D, 2.0D).m_82363_(0.0D, 6.0D, 0.0D))) {
                    if (!ElementPack.hurt(p, e, 14.0F)) {
                        continue;
                    }
                    e.m_20254_(5);
                    Vec3 v = e.m_20184_();
                    e.m_20256_(new Vec3(v.f_82479_ * 0.3D, 0.95D, v.f_82481_ * 0.3D));
                    e.f_19864_ = true;
                }
                NinjaCombat.scSound(level, pillar, "explosion", SoundEvents.f_11705_, 1.6F, 0.9F);
                NinjaCombat.scSound(level, pillar, "flamethrow", SoundEvents.f_11705_, 1.6F, 0.7F);
            }
            ElementPack.fx(this, ElementPack.RUNNING_FIRE, head, pillar != null ? pillar : head, eruptAt < 0 ? 0.0F : age - eruptAt);
            int last = laid.isEmpty() ? eruptAt : laid.get(laid.size() - 1);
            return eruptAt >= 0 && age - eruptAt > PILLAR_TICKS && age - last > TRAIL_BURN;
        }

        private void erupt(Vec3 at) {
            eruptAt = age;
            pillar = at;
            NinjaCombat.scSound(level, at, "flamethrow", SoundEvents.f_11705_, 1.2F, 0.6F);
        }

        /** The line left behind burns whoever stands in it (every 10 ticks each). */
        private void burnTrail() {
            if (trail.isEmpty() || age % 2 != 0) {
                return;
            }
            AABB box = null;
            for (int i = 0; i < trail.size(); i++) {
                if (age - laid.get(i) > TRAIL_BURN) {
                    continue;
                }
                AABB b = new AABB(trail.get(i), trail.get(i)).m_82377_(0.7D, 0.0D, 0.7D).m_82363_(0.0D, 1.6D, 0.0D);
                box = box == null ? b : box.m_82367_(b);
            }
            if (box == null) {
                return;
            }
            for (LivingEntity e : ElementPack.targets(this, box)) {
                Integer last = burnt.get(e);
                if (last != null && age - last < 10) {
                    continue;
                }
                for (int i = 0; i < trail.size(); i++) {
                    Vec3 t = trail.get(i);
                    double dx = e.m_20185_() - t.f_82479_, dz = e.m_20189_() - t.f_82481_;
                    if (age - laid.get(i) <= TRAIL_BURN && dx * dx + dz * dz < 0.9D && Math.abs(e.m_20186_() - t.f_82480_) < 1.6D) {
                        burnt.put(e, age);
                        if (ElementPack.hurt(p, e, 2.0F)) {
                            e.m_20254_(2);
                        }
                        break;
                    }
                }
            }
        }
    }

    // ================================================================ Fire Dragon Flame Bullet

    private static final double DRAGON_SPEED = 0.95D;
    private static final int DRAGON_LIFE = 60;
    static final double DRAGON_BLAST = 4.5D;
    static final int DRAGON_BOOM = 18;

    static boolean fireDragon(ServerPlayer p, ItemStack release) {
        LivingEntity target = NinjaCombat.findTarget(p, 36.0D);
        NinjaCombat.animate(p, "ninjatools:palm_strike_right", 1.0F);
        NinjaCombat.scSound((net.minecraft.server.level.ServerLevel) p.m_9236_(), p.m_20182_(), "dragon_roar", SoundEvents.f_11705_, 1.4F, 1.1F);
        NinjaCombat.scSound((net.minecraft.server.level.ServerLevel) p.m_9236_(), p.m_20182_(), "flamethrow", SoundEvents.f_11705_, 1.4F, 0.8F);
        ElementPack.start(new FireDragon(p, target));
        ElementPack.LOG.info("{}: Fire Dragon at {}", p.m_7755_().getString(), target == null ? "nothing" : target.m_7755_().getString());
        return true;
    }

    static final class FireDragon extends ElementPack.Cast {
        final LivingEntity target;
        Vec3 pos, vel;
        int boomAt = -1;

        FireDragon(ServerPlayer p, LivingEntity target) {
            super(p);
            this.target = target;
            this.pos = mouth(p);
            this.vel = p.m_20154_().m_82490_(DRAGON_SPEED);
        }

        @Override
        boolean tick() {
            if (boomAt >= 0) {
                ElementPack.fx(this, ElementPack.FIRE_DRAGON, pos, vel, 1.0F + (age - boomAt));
                return age - boomAt >= DRAGON_BOOM;
            }
            if (target != null && target.m_6084_() && !target.m_213877_() && age > 4) {
                Vec3 want = centre(target).m_82546_(pos);
                if (want.m_82556_() > 1.0E-4D) {
                    vel = vel.m_82490_(0.88D).m_82549_(want.m_82541_().m_82490_(DRAGON_SPEED * 0.12D)).m_82541_().m_82490_(DRAGON_SPEED);
                }
            }
            Vec3 next = pos.m_82549_(vel);
            Vec3 block = ElementPack.blockHit(level, pos, next, p);
            LivingEntity hit = touching(this, pos, block != null ? block : next, 1.1D);
            if (hit != null || block != null || age >= DRAGON_LIFE) {
                Vec3 end = block != null ? block : next;
                pos = hit != null ? onSegment(pos, end, centre(hit)) : end;
                explode();
                ElementPack.fx(this, ElementPack.FIRE_DRAGON, pos, vel, 1.0F);
                return false;
            }
            pos = next;
            if (age % 10 == 0) {
                NinjaCombat.scSound(level, pos, "flamethrow", SoundEvents.f_11705_, 0.8F, 0.9F);
            }
            ElementPack.fx(this, ElementPack.FIRE_DRAGON, pos, vel, 0.0F);
            return false;
        }

        private void explode() {
            boomAt = age;
            NinjaCombat.scSound(level, pos, "explosion", SoundEvents.f_11705_, 2.0F, 0.8F);
            NinjaCombat.scSound(level, pos, "dragon_roar", SoundEvents.f_11705_, 1.0F, 1.3F);
            int n = 0;
            for (LivingEntity e : ElementPack.targets(this, new AABB(pos, pos).m_82400_(DRAGON_BLAST))) {
                Vec3 c = centre(e);
                double d = c.m_82554_(pos);
                if (d > DRAGON_BLAST) {
                    continue;
                }
                float k = (float) (1.0D - d / DRAGON_BLAST);
                if (!ElementPack.hurt(p, e, 8.0F + 10.0F * k)) {
                    continue;
                }
                e.m_20254_(5);
                Vec3 out = c.m_82546_(pos);
                out = out.m_82556_() < 1.0E-4D ? vel.m_82541_() : out.m_82541_();
                e.m_20256_(e.m_20184_().m_82549_(new Vec3(out.f_82479_ * (0.5D + k), 0.45D + 0.3D * k, out.f_82481_ * (0.5D + k))));
                e.f_19864_ = true;
                n++;
            }
            ElementPack.LOG.info("{}: Fire Dragon burst at {}, hit {}", p.m_7755_().getString(), pos, n);
        }
    }

    // ================================================================ Searing Migraine (Ultimate)

    static final int MIGRAINE_GATHER = 22;
    static final int MIGRAINE_FLIGHT_MAX = 40;
    static final int MIGRAINE_STORM = 64;
    static final double MIGRAINE_SPEED = 1.5D;
    static final double STORM_R = 9.0D;
    static final float MIGRAINE_BALL = 2.6F;

    static void startMigraine(ServerPlayer p, LivingEntity aim) {
        Migraine m = new Migraine(p, aim);
        ElementPack.start(m);
        NinjaCombat.freeze(p, MIGRAINE_GATHER + 2, null);
        NinjaCombat.holdPose(p, "ninjatools:ball_overhead");
        Component title = Component.m_237113_("FIRE RELEASE: SEARING MIGRAINE").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer o : m.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(m.level, p.m_20182_(), "charging_chakra", SoundEvents.f_11736_, 2.0F, 0.8F);
        NinjaCombat.scSound(m.level, p.m_20182_(), "flamethrow", SoundEvents.f_11705_, 2.0F, 0.5F);
        ElementPack.LOG.info("{}: Searing Migraine at {}", p.m_7755_().getString(), aim == null ? "where they looked" : aim.m_7755_().getString());
    }

    static boolean migraineBusy(ServerPlayer p) {
        return ElementPack.busy(p, Migraine.class);
    }

    /** Phases by f in the packet: 0 gathering (a = ball), 1 flying (a = ball), 2+ storm (a = centre, f = 2 + ticks in it). */
    static final class Migraine extends ElementPack.Cast {
        final LivingEntity aim;
        Vec3 ball, vel, centre;
        int launchAt = -1, stormAt = -1;
        final Set<LivingEntity> blasted = new HashSet<>();

        Migraine(ServerPlayer p, LivingEntity aim) {
            super(p);
            this.aim = aim;
        }

        /** In front of the face, pulled back to this side of any block in the way. */
        private Vec3 gatherPoint() {
            Vec3 eye = p.m_146892_();
            return clipped(p, eye, eye.m_82549_(p.m_20154_().m_82490_(1.0D + MIGRAINE_BALL)).m_82520_(0.0D, 0.6D, 0.0D));
        }

        @Override
        boolean tick() {
            if (stormAt < 0 && ElementPack.gone(this)) {
                ElementPack.fx(this, ElementPack.FIRE_PHOENIX_ULT, p.m_20182_(), p.m_20182_(), -1.0F);
                return true;
            }
            if (launchAt < 0) {
                ball = gatherPoint();
                if (age >= MIGRAINE_GATHER) {
                    launchAt = age;
                    NinjaCombat.stopPoseOf(p, "ninjatools:ball_overhead");
                    NinjaCombat.animate(p, "ninjatools:palm_strike_right", 0.9F);
                    Vec3 goal = aim != null && aim.m_6084_() ? centre(aim) : ElementPack.lookPoint(p, ElementUlts.RANGE);
                    Vec3 d = goal.m_82546_(ball);
                    vel = d.m_82556_() < 1.0E-4D ? p.m_20154_().m_82490_(MIGRAINE_SPEED) : d.m_82541_().m_82490_(MIGRAINE_SPEED);
                    NinjaCombat.scSound(level, ball, "flamethrow", SoundEvents.f_11705_, 3.0F, 0.5F);
                    NinjaCombat.scSound(level, ball, "spitbig", SoundEvents.f_11705_, 2.0F, 0.6F);
                }
                ElementPack.fx(this, ElementPack.FIRE_PHOENIX_ULT, ball, p.m_20182_(), 0.0F);
                return false;
            }
            if (stormAt < 0) {
                if (aim != null && aim.m_6084_() && !aim.m_213877_()) {
                    Vec3 want = centre(aim).m_82546_(ball);
                    if (want.m_82556_() > 1.0E-4D) {
                        vel = vel.m_82490_(0.85D).m_82549_(want.m_82541_().m_82490_(MIGRAINE_SPEED * 0.15D)).m_82541_().m_82490_(MIGRAINE_SPEED);
                    }
                }
                Vec3 next = ball.m_82549_(vel);
                Vec3 block = ElementPack.blockHit(level, ball, next, p);
                LivingEntity hit = touching(this, ball, block != null ? block : next, MIGRAINE_BALL * 0.8D);
                if (hit != null || block != null || age - launchAt >= MIGRAINE_FLIGHT_MAX) {
                    Vec3 end = block != null ? ElementPack.backOff(block, ball, 0.4D) : next;
                    centre = hit != null ? onSegment(ball, end, centre(hit)) : end;
                    Vec3 g = ElementPack.groundUnder(level, centre, 12.0D, p);
                    if (g != null) {
                        centre = g;
                    }
                    stormAt = age;
                    detonate();
                } else {
                    ball = next;
                    ElementPack.fx(this, ElementPack.FIRE_PHOENIX_ULT, ball, p.m_20182_(), 1.0F);
                    return false;
                }
            }
            int t = age - stormAt;
            if (t > 0 && t % 8 == 0 && t < MIGRAINE_STORM - 6) {
                burn();
            }
            if (t % 16 == 4) {
                NinjaCombat.scSound(level, centre, "flamethrow", SoundEvents.f_11705_, 2.5F, 0.5F + 0.1F * (t / 16));
            }
            ElementPack.fx(this, ElementPack.FIRE_PHOENIX_ULT, centre, p.m_20182_(), 2.0F + t);
            return t >= MIGRAINE_STORM;
        }

        @Override
        void end() {
            NinjaCombat.stopPoseOf(p, "ninjatools:ball_overhead");
        }

        private List<LivingEntity> inside(double r) {
            List<LivingEntity> out = new ArrayList<>();
            for (LivingEntity e : ElementPack.targets(this, new AABB(centre, centre).m_82377_(r, 0.0D, r).m_82363_(0.0D, r, 0.0D).m_82363_(0.0D, -3.0D, 0.0D))) {
                double dx = e.m_20185_() - centre.f_82479_, dz = e.m_20189_() - centre.f_82481_;
                // Not through walls: something solid between the storm's middle and them shelters them.
                if (dx * dx + dz * dz <= r * r && ElementPack.sees(level, centre.m_82520_(0.0D, 1.2D, 0.0D), centre(e), p)) {
                    out.add(e);
                }
            }
            return out;
        }

        private void detonate() {
            NinjaCombat.scSound(level, centre, "explosion", SoundEvents.f_11705_, 5.0F, 0.6F);
            NinjaCombat.scSound(level, centre, "flamethrow", SoundEvents.f_11705_, 4.0F, 0.4F);
            for (ServerPlayer o : level.m_6907_()) {
                double d = o.m_20182_().m_82554_(centre);
                if (d < 64.0D) {
                    NinjaNet.shake(o, (float) (1.8D * (1.0D - d / 64.0D * 0.6D)));
                }
            }
            for (LivingEntity e : inside(STORM_R)) {
                blasted.add(e);
                ElementPack.ultHit(p, e, 0.22F, 8.0F);
                e.m_20254_(8);
                Vec3 out = new Vec3(e.m_20185_() - centre.f_82479_, 0.0D, e.m_20189_() - centre.f_82481_);
                out = out.m_82556_() < 1.0E-4D ? Vec3.f_82478_ : out.m_82541_();
                NinjaCombat.freeze(e, 1, new Vec3(out.f_82479_ * 0.35D, 0.6D, out.f_82481_ * 0.35D));
            }
            ElementPack.LOG.info("{}: Searing Migraine burst at {}, hit {}", p.m_7755_().getString(), centre, blasted.size());
        }

        /** The firestorm: pulls inward a little, slows, and burns (a small share every 8 ticks). */
        private void burn() {
            for (LivingEntity e : inside(STORM_R + 1.0D)) {
                ElementPack.ultHit(p, e, 0.025F, 1.0F);
                e.m_20254_(4);
                e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 12, 1, false, false));
                Vec3 to = new Vec3(centre.f_82479_ - e.m_20185_(), 0.0D, centre.f_82481_ - e.m_20189_());
                double d = to.m_82553_();
                if (d > 1.5D) {
                    Vec3 v = e.m_20184_();
                    e.m_20256_(new Vec3(v.f_82479_ + to.f_82479_ / d * 0.12D, Math.max(v.f_82480_, 0.05D), v.f_82481_ + to.f_82481_ / d * 0.12D));
                    e.f_19864_ = true;
                }
            }
        }
    }
}
