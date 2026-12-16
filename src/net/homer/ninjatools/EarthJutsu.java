package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * EARTH RELEASE, Five Elements update (ElementPack). Drawn by EarthJutsuClient. Blocks are never touched: mud, mounds,
 * spikes and the boulder are drawn.
 * - Headhunter (Shinju Zanshu): you sink into the ground (hidden, can't be hit), a dirt wake races under the ground
 *   to whoever you face; hands drag them down to the neck, then you burst out beside them with an uppercut that tears
 *   them out and launches them.
 * - Earth Flow River (Doryu Taiga): the ground ahead turns into a river of mud 18 blocks long: everyone on it is carried
 *   off downstream, slowed, battered, and dumped at the end.
 * - Added Weight Rock (Kajugan): a small rock seal flies at them and sticks: for six seconds they weigh a ton (triple
 *   gravity: hardly any jump, slow), slammed down if in the air, a crash when they land.
 * - Mountain Crusher (Ultimate, Elements tab, Earth Release + full meter): the ground cracks round them, rock spikes
 *   erupt and launch everyone, a huge boulder forms high above and falls on them.
 *
 * SRG names: m_20182_ position, m_146892_ getEyePosition, m_20154_ getLookAngle, m_20206_ getBbHeight, m_20096_
 * onGround, m_20184_ / m_20256_ get/setDeltaMovement, f_19864_ hurtMarked, m_21051_ getAttribute, m_22118_
 * addTransientModifier, m_22111_ getModifier, m_22120_ removeModifier, m_45756_ noCollision, m_82386_ AABB.move,
 * m_20191_ getBoundingBox, m_6842_ setInvisible, m_20145_ isInvisible, m_21023_ hasEffect, m_6084_ isAlive,
 * m_213877_ isRemoved, m_9236_ level, m_7755_ getName, m_9774_ connection.teleport, m_6021_ teleportTo.
 */
final class EarthJutsu {
    private EarthJutsu() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, EarthJutsu::onAttacked);
    }

    private static Vec3 centre(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.f_82479_, 0.0D, v.f_82481_);
        return f.m_82556_() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : f.m_82541_();
    }

    private static boolean held(ElementPack.Cast c, LivingEntity t) {
        return t.m_6084_() && !t.m_213877_() && t.m_9236_() == c.level && ElementPack.canHit(c.p, t);
    }

    // ================================================================ Headhunter

    /** Casters under the ground right now: nothing touches them. */
    private static final Set<ServerPlayer> UNDERGROUND = new HashSet<>();

    private static void onAttacked(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && UNDERGROUND.contains(sp)) {
            event.setCanceled(true);
        }
    }

    static final double HH_RANGE = 16.0D;
    static final int HH_DIG = 5;
    static final double HH_WAKE = 1.5D;
    static final int HH_POP = 12;
    static final int HH_HIT = 16;
    static final int HH_END = HH_HIT + 10;

    static boolean headhunter(ServerPlayer p, ItemStack release) {
        if (ElementPack.busy(p, Headhunter.class)) {
            // One at a time (a second Earth Release stack has its own cooldown).
            return false;
        }
        LivingEntity target = NinjaCombat.findTarget(p, HH_RANGE);
        if (target == null) {
            ElementPack.say(p, "Headhunter: face someone (16 blocks)");
            return false;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        if (!p.m_20096_()) {
            ElementPack.say(p, "Headhunter: you must be on the ground");
            return false;
        }
        if (!target.m_20096_()) {
            ElementPack.say(p, "Headhunter: they must be on the ground");
            return false;
        }
        if (!ElementPack.sees(level, p.m_146892_(), centre(target), p)) {
            ElementPack.say(p, "Headhunter: they're behind something solid");
            return false;
        }
        Vec3 from = ElementPack.groundUnder(level, p.m_20182_(), 2.0D, p);
        Vec3 to = ElementPack.groundUnder(level, target.m_20182_(), 2.0D, p);
        if (from == null || to == null) {
            ElementPack.say(p, "Headhunter: you both need solid ground");
            return false;
        }
        NinjaCombat.animate(p, "ninjatools:seal_palm_right", 1.4F);
        NinjaCombat.scSound(p, "rocks", SoundEvents.f_11705_, 1.2F, 0.8F);
        ElementPack.start(new Headhunter(p, target, from, to));
        ElementPack.LOG.info("{}: Headhunter on {}", p.m_7755_().getString(), target.m_7755_().getString());
        return true;
    }

    /** Packet: f = 0 under the ground (a = the wake's head, b = where you sank); 1 + ticks since the grab (a = their
     *  ground, b = where you came out, or where you sank until then). */
    static final class Headhunter extends ElementPack.Cast {
        final LivingEntity target;
        final Vec3 from, to;
        final int arriveAt;
        int grabAt = -1;
        Vec3 out;
        boolean hidden, wasInvisible, stunning;

        Headhunter(ServerPlayer p, LivingEntity target, Vec3 from, Vec3 to) {
            super(p);
            this.target = target;
            this.from = from;
            this.to = to;
            this.out = from;
            double d = Math.sqrt(Math.pow(to.f_82479_ - from.f_82479_, 2) + Math.pow(to.f_82481_ - from.f_82481_, 2));
            this.arriveAt = HH_DIG + Math.max(3, (int) Math.ceil(d / HH_WAKE));
        }

        private void hide() {
            hidden = true;
            // Invisible by something other than the potion (the potion is checked again on the way out).
            wasInvisible = p.m_20145_() && !p.m_21023_(MobEffects.f_19609_);
            p.m_6842_(true);
            UNDERGROUND.add(p);
            NinjaNet.airSliceHide(p, arriveAt - HH_DIG + HH_POP + 4);
        }

        private void show() {
            if (!hidden) {
                return;
            }
            hidden = false;
            UNDERGROUND.remove(p);
            p.m_6842_(wasInvisible || p.m_21023_(MobEffects.f_19609_));
            NinjaNet.airSliceHide(p, 0);
        }

        /** Out of the ground beside them (their side toward where you sank), else where you sank. */
        private Vec3 exit() {
            Vec3 side = flat(from.m_82546_(to));
            Vec3 right = new Vec3(-side.f_82481_, 0.0D, side.f_82479_);
            Vec3[] tries = {side.m_82490_(1.4D), side.m_82490_(1.0D), right.m_82490_(1.3D), right.m_82490_(-1.3D), side.m_82490_(-1.4D)};
            for (Vec3 off : tries) {
                Vec3 at = to.m_82549_(off);
                Vec3 g = ElementPack.groundUnder(level, at.m_82520_(0.0D, 1.0D, 0.0D), 3.0D, p);
                if (g != null && ElementPack.sees(level, to.m_82520_(0.0D, 1.0D, 0.0D), g.m_82520_(0.0D, 1.0D, 0.0D), p)
                        && ElementPack.sees(level, from.m_82520_(0.0D, 1.0D, 0.0D), g.m_82520_(0.0D, 1.0D, 0.0D), p)
                        && level.m_45756_(p, p.m_20191_().m_82386_(g.f_82479_ - p.m_20185_(), g.f_82480_ + 0.01D - p.m_20186_(), g.f_82481_ - p.m_20189_()))) {
                    return g.m_82520_(0.0D, 0.01D, 0.0D);
                }
            }
            return null;
        }

        private void moveTo(Vec3 at) {
            if (at == null) {
                // Nowhere free beside them: you come up where you sank (you never moved, only hid).
                out = p.m_20182_();
                return;
            }
            Vec3 look = centre(target).m_82546_(at);
            float yaw = (float) Math.toDegrees(Math.atan2(-look.f_82479_, look.f_82481_));
            p.m_20334_(0.0D, 0.0D, 0.0D);
            p.m_183634_();
            p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, 0.0F);
        }

        @Override
        boolean tick() {
            if (ElementPack.gone(this)) {
                return true;
            }
            if (grabAt < 0) {
                NinjaCombat.freeze(p, 3, null);
                if (age == HH_DIG) {
                    hide();
                    NinjaCombat.scSound(level, from, "rocks", SoundEvents.f_11705_, 1.0F, 1.2F);
                }
                if (age < arriveAt) {
                    float k = age <= HH_DIG ? 0.0F : (age - HH_DIG) / (float) (arriveAt - HH_DIG);
                    ElementPack.fx(this, ElementPack.HEADHUNTER, from.m_82549_(to.m_82546_(from).m_82490_(k)), from, 0.0F);
                    return false;
                }
                // Arrived: they're dragged down if still standing there.
                grabAt = age;
                if (held(this, target) && target.m_20096_() && target.m_20182_().m_82554_(to) < 2.5D
                        && ElementPack.sees(level, to.m_82520_(0.0D, 0.8D, 0.0D), centre(target), p)) {
                    stunning = true;
                    if (ElementPack.hurt(p, target, 8.0F)) {
                        NinjaCombat.scSound(level, to, "rocks", SoundEvents.f_11705_, 1.6F, 0.7F);
                    }
                } else {
                    // They got away: you come out where the wake reached.
                    out = to.m_82520_(0.0D, 0.01D, 0.0D);
                    if (!level.m_45756_(p, p.m_20191_().m_82386_(out.f_82479_ - p.m_20185_(), out.f_82480_ - p.m_20186_(), out.f_82481_ - p.m_20189_()))
                            || !ElementPack.sees(level, from.m_82520_(0.0D, 1.0D, 0.0D), out.m_82520_(0.0D, 1.0D, 0.0D), p)) {
                        out = null;
                    }
                    moveTo(out);
                    show();
                    ElementPack.fx(this, ElementPack.HEADHUNTER, to, out, 1.0F + HH_HIT);
                    return true;
                }
            }
            int t = age - grabAt;
            if (stunning) {
                if (!held(this, target)) {
                    stunning = false;
                    release();
                } else if (t < HH_HIT) {
                    NinjaCombat.freeze(target, 3, null);
                    if (t % 2 == 0) {
                        Hitstun.stun(target, 5);
                    }
                }
            }
            if (t < HH_POP) {
                NinjaCombat.freeze(p, 3, null);
            }
            if (t == HH_POP) {
                out = exit();
                moveTo(out);
                show();
                NinjaCombat.animate(p, "ninjatools:ult_uppercut", 1.3F);
                NinjaCombat.scSound(level, out, "rocks", SoundEvents.f_11705_, 1.4F, 1.0F);
            }
            if (t == HH_HIT && stunning) {
                stunning = false;
                NinjaCombat.unfreeze(target);
                if (p.m_20182_().m_82554_(target.m_20182_()) < 4.0D && ElementPack.sees(level, p.m_146892_(), centre(target), p)
                        && ElementPack.hurt(p, target, 10.0F)) {
                    Vec3 away = flat(target.m_20182_().m_82546_(p.m_20182_()));
                    target.m_20256_(new Vec3(away.f_82479_ * 0.3D, 1.15D, away.f_82481_ * 0.3D));
                    target.f_19864_ = true;
                    NinjaNet.shake(target, 0.8F);
                    NinjaCombat.scSound(level, to, "groundshock", SoundEvents.f_11705_, 1.4F, 1.0F);
                } else {
                    release();
                }
            }
            ElementPack.fx(this, ElementPack.HEADHUNTER, to, out, 1.0F + t);
            return t >= HH_END;
        }

        /** Only what our own top-ups and hits leave is ended: a longer stun is another move's. */
        private void release() {
            if (Hitstun.left(target) <= Math.max(5L, Hitstun.HIT)) {
                Hitstun.clear(target);
            }
        }

        @Override
        void end() {
            show();
            if (stunning) {
                stunning = false;
                release();
            }
        }
    }

    // ================================================================ Earth Flow River

    static final double RIVER_LEN = 18.0D;
    static final double RIVER_HALF = 2.6D;
    static final int RIVER_GROW = 10;
    static final int RIVER_TICKS = 70;
    static final int RIVER_END = RIVER_TICKS + 10;

    static boolean river(ServerPlayer p, ItemStack release) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 dir = flat(p.m_20154_());
        Vec3 start = ElementPack.groundUnder(level, p.m_20182_().m_82549_(dir.m_82490_(1.5D)), 3.0D, p);
        if (start == null) {
            ElementPack.say(p, "Earth Flow River: needs ground in front of you");
            return false;
        }
        // Up to the first wall (at knee height); no room (or the start past a wall) = nothing.
        Vec3 knee = start.m_82520_(0.0D, 0.6D, 0.0D);
        Vec3 wall = ElementPack.blockHit(level, knee, knee.m_82549_(dir.m_82490_(RIVER_LEN)), p);
        double len = wall == null ? RIVER_LEN : wall.m_82554_(knee) - 0.3D;
        if (len < 3.0D || !ElementPack.sees(level, p.m_20182_().m_82520_(0.0D, 0.6D, 0.0D), knee, p)) {
            ElementPack.say(p, "Earth Flow River: no room in front of you");
            return false;
        }
        NinjaCombat.animate(p, "ninjatools:stomp", 1.2F);
        NinjaCombat.scSound(p, "rocks", SoundEvents.f_11705_, 1.4F, 0.6F);
        NinjaCombat.scSound(p, "waterstream", SoundEvents.f_11705_, 1.2F, 0.6F);
        ElementPack.start(new River(p, start, dir, len));
        ElementPack.LOG.info("{}: Earth Flow River, {} blocks", p.m_7755_().getString(), (int) len);
        return true;
    }

    /** Packet: a = the river's start on the ground, b = its direction x its current length, f = age. */
    static final class River extends ElementPack.Cast {
        final Vec3 start, dir;
        final double len;
        final Set<LivingEntity> riding = new HashSet<>();

        River(ServerPlayer p, Vec3 start, Vec3 dir, double len) {
            super(p);
            this.start = start;
            this.dir = dir;
            this.len = len;
        }

        double length(int a) {
            return len * Math.min(1.0D, a / (double) RIVER_GROW);
        }

        @Override
        boolean tick() {
            double now = length(age);
            Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
            if (age <= RIVER_TICKS) {
                Vec3 end = start.m_82549_(dir.m_82490_(now));
                AABB box = new AABB(start, end).m_82377_(RIVER_HALF + 1.0D, 3.0D, RIVER_HALF + 1.0D);
                Set<LivingEntity> still = new HashSet<>();
                for (LivingEntity e : ElementPack.targets(this, box)) {
                    Vec3 rel = e.m_20182_().m_82546_(start);
                    double along = rel.m_82526_(dir), across = Math.abs(rel.m_82526_(side));
                    if (along < -0.5D || along > now + 0.5D || across > RIVER_HALF + 0.3D) {
                        continue;
                    }
                    // On the mud: on or just over the ground here, and the river can reach them (no wall between).
                    Vec3 g = ElementPack.groundUnder(level, e.m_20182_(), 2.0D, p);
                    Vec3 on = start.m_82549_(dir.m_82490_(Math.max(0.0D, along))).m_82520_(0.0D, 0.8D, 0.0D);
                    if (g == null || !ElementPack.sees(level, on, centre(e), p)) {
                        continue;
                    }
                    still.add(e);
                    Vec3 v = e.m_20184_();
                    double push = 0.42D;
                    double vx = v.f_82479_ * 0.5D + dir.f_82479_ * push, vz = v.f_82481_ * 0.5D + dir.f_82481_ * push;
                    // Drawn to the middle a little, so they're not spat out the side.
                    double mid = rel.m_82526_(side);
                    vx -= side.f_82479_ * mid * 0.05D;
                    vz -= side.f_82481_ * mid * 0.05D;
                    e.m_20256_(new Vec3(vx, Math.min(v.f_82480_, 0.1D), vz));
                    e.f_19864_ = true;
                    e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 10, 2, false, false));
                    if ((age + e.m_19879_()) % 10 == 0) {
                        ElementPack.hurt(p, e, 2.0F);
                    }
                    if (riding.add(e)) {
                        NinjaCombat.scSound(level, e.m_20182_(), "waterstream", SoundEvents.f_11705_, 0.6F, 0.7F);
                    }
                    if (along > now - 1.2D && now >= len - 0.01D) {
                        // Dumped off the end.
                        e.m_20256_(new Vec3(dir.f_82479_ * 0.9D, 0.45D, dir.f_82481_ * 0.9D));
                        still.remove(e);
                    }
                }
                riding.retainAll(still);
            }
            ElementPack.fx(this, ElementPack.EARTH_RIVER, start, dir.m_82490_(now), age);
            return age >= RIVER_END;
        }
    }

    // ================================================================ Added Weight Rock

    static final double WEIGHT_RANGE = 20.0D;
    static final double WEIGHT_SPEED = 1.6D;
    static final int WEIGHT_LIFE = 20;
    static final int WEIGHT_TICKS = 120;
    private static final UUID GRAVITY_ID = UUID.fromString("5c1f0d3e-8a4e-4b7d-9a51-0e2a7d3b6c41");
    private static final UUID SPEED_ID = UUID.fromString("7a2b9c4d-1e3f-4a5b-8c6d-2f1e0a9b3c52");
    /** Who's weighted, by which cast (a second rock refreshes, never stacks). */
    private static final Map<LivingEntity, Weight> WEIGHTED = new HashMap<>();

    static boolean weightRock(ServerPlayer p, ItemStack release) {
        LivingEntity target = NinjaCombat.findTarget(p, WEIGHT_RANGE);
        NinjaCombat.animate(p, "ninjatools:palm_strike_right", 1.4F);
        NinjaCombat.scSound(p, "rocks", SoundEvents.f_11705_, 0.8F, 1.6F);
        Vec3 from = LightningJutsu.hand(p);
        Vec3 goal = target != null ? centre(target) : ElementPack.lookPoint(p, WEIGHT_RANGE);
        Vec3 d = goal.m_82546_(from);
        Vec3 dir = d.m_82556_() < 1.0E-4D ? p.m_20154_() : d.m_82541_();
        ElementPack.start(new Weight(p, target, from, dir));
        ElementPack.LOG.info("{}: Added Weight Rock{}", p.m_7755_().getString(), target == null ? "" : " at " + target.m_7755_().getString());
        return true;
    }

    /** Packet: flying f = 0 (a = the rock, b = its velocity); stuck f = 1 + ticks since (a = their middle,
     *  b.y = ticks since they crashed down, or -1). */
    static final class Weight extends ElementPack.Cast {
        final LivingEntity aim;
        Vec3 pos, vel;
        LivingEntity on;
        int stuckAt = -1, landedAt = -1;
        boolean slammed;

        Weight(ServerPlayer p, LivingEntity aim, Vec3 from, Vec3 dir) {
            super(p);
            this.aim = aim;
            this.pos = from;
            this.vel = dir.m_82490_(WEIGHT_SPEED);
        }

        @Override
        boolean tick() {
            if (on == null) {
                if (age > WEIGHT_LIFE) {
                    ElementPack.fx(this, ElementPack.WEIGHT_ROCK, pos, vel, -1.0F);
                    return true;
                }
                if (aim != null && aim.m_6084_() && !aim.m_213877_()) {
                    Vec3 want = centre(aim).m_82546_(pos);
                    if (want.m_82556_() > 1.0E-4D) {
                        vel = vel.m_82490_(0.7D).m_82549_(want.m_82541_().m_82490_(WEIGHT_SPEED * 0.3D)).m_82541_().m_82490_(WEIGHT_SPEED);
                    }
                }
                Vec3 next = pos.m_82549_(vel);
                Vec3 block = ElementPack.blockHit(level, pos, next, p);
                Vec3 end = block != null ? block : next;
                LivingEntity hit = null;
                double best = Double.MAX_VALUE;
                for (LivingEntity e : ElementPack.targets(this, new AABB(pos, end).m_82400_(1.0D))) {
                    AABB bb = e.m_20191_().m_82400_(0.3D);
                    if ((bb.m_82390_(pos) || bb.m_82371_(pos, end).isPresent()) && ElementPack.sees(level, pos, centre(e), p)) {
                        double dd = e.m_20182_().m_82554_(pos);
                        if (dd < best) {
                            best = dd;
                            hit = e;
                        }
                    }
                }
                if (hit != null) {
                    stick(hit);
                } else if (block != null) {
                    ElementPack.fx(this, ElementPack.WEIGHT_ROCK, end, vel, -1.0F);
                    NinjaCombat.scSound(level, end, "rocks", SoundEvents.f_11705_, 0.6F, 1.4F);
                    return true;
                } else {
                    pos = next;
                    ElementPack.fx(this, ElementPack.WEIGHT_ROCK, pos, vel, 0.0F);
                    return false;
                }
            }
            int t = age - stuckAt;
            if (t >= WEIGHT_TICKS || !held(this, on) || WEIGHTED.get(on) != this) {
                return true;
            }
            if (on.m_20096_()) {
                if (slammed && landedAt < 0) {
                    landedAt = age;
                    ElementPack.hurt(p, on, 5.0F);
                    NinjaNet.shake(on, 0.9F);
                    NinjaCombat.scSound(level, on.m_20182_(), "groundshock", SoundEvents.f_11705_, 1.4F, 0.8F);
                }
            } else if (!slammed && on.m_20184_().f_82480_ < 0.2D) {
                // In the air: down like a stone.
                slammed = true;
                on.m_20256_(new Vec3(on.m_20184_().f_82479_ * 0.3D, -2.2D, on.m_20184_().f_82481_ * 0.3D));
                on.f_19864_ = true;
            }
            ElementPack.fx(this, ElementPack.WEIGHT_ROCK, centre(on), new Vec3(0.0D, landedAt < 0 ? -1.0D : age - landedAt, 0.0D), 1.0F + t);
            return false;
        }

        private void stick(LivingEntity e) {
            on = e;
            stuckAt = age;
            // A fresh rock takes over (an older one on them sees it's no longer theirs and stops, leaving the weight on).
            WEIGHTED.put(e, this);
            ElementPack.hurt(p, e, 5.0F);
            weigh(e, true);
            slammed = e.m_20096_();
            if (slammed) {
                landedAt = age;
            }
            NinjaCombat.scSound(level, centre(e), "rocks", SoundEvents.f_11705_, 1.2F, 0.6F);
        }

        @Override
        void end() {
            if (on != null && WEIGHTED.get(on) == this) {
                WEIGHTED.remove(on);
                weigh(on, false);
            }
        }
    }

    /** Triple gravity and half speed on (transient modifiers: never saved, gone on relog). */
    private static void weigh(LivingEntity e, boolean heavy) {
        AttributeInstance g = e.m_21051_(ForgeMod.ENTITY_GRAVITY.get());
        AttributeInstance s = e.m_21051_(Attributes.f_22279_);
        if (g != null) {
            g.m_22120_(GRAVITY_ID);
            if (heavy) {
                g.m_22118_(new AttributeModifier(GRAVITY_ID, "ninjatools added weight", 2.0D, AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
        if (s != null) {
            s.m_22120_(SPEED_ID);
            if (heavy) {
                s.m_22118_(new AttributeModifier(SPEED_ID, "ninjatools added weight", -0.5D, AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
    }

    // ================================================================ Mountain Crusher (Ultimate)

    static final int MC_CRACK = 12;
    static final int MC_SPIKES = MC_CRACK;
    static final int MC_FORM = MC_CRACK + 4;
    static final int MC_DROP = MC_CRACK + 20;
    static final int MC_IMPACT = MC_DROP + 12;
    static final int MC_END = MC_IMPACT + 26;
    static final double MC_R = 8.0D;
    static final double MC_HIGH = 26.0D;
    static final float MC_BOULDER = 5.5F;

    static void startCrusher(ServerPlayer p, LivingEntity aim) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        if (aim != null && !ElementPack.sees(level, p.m_146892_(), centre(aim), p)) {
            aim = null;
        }
        Vec3 at = aim != null ? aim.m_20182_() : ElementPack.lookPoint(p, ElementUlts.RANGE);
        Vec3 g = ElementPack.groundUnder(level, at.m_82520_(0.0D, 1.0D, 0.0D), 12.0D, p);
        Crusher c = new Crusher(p, g != null ? g : at);
        ElementPack.start(c);
        NinjaCombat.freeze(p, MC_CRACK + 2, null);
        NinjaCombat.animate(p, "ninjatools:stomp", 1.0F);
        Component title = Component.m_237113_("EARTH RELEASE: MOUNTAIN CRUSHER").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(level, c.ground, "groundshock", SoundEvents.f_11705_, 2.0F, 0.6F);
        ElementPack.LOG.info("{}: Mountain Crusher at {}", p.m_7755_().getString(), aim == null ? "where they looked" : aim.m_7755_().getString());
    }

    static boolean crusherBusy(ServerPlayer p) {
        return ElementPack.busy(p, Crusher.class);
    }

    /** The boulder's middle at age a (formed above, falling from MC_DROP, buried a little after the impact). */
    static double boulderY(float a) {
        if (a < MC_DROP) {
            return MC_HIGH;
        }
        if (a < MC_IMPACT) {
            float k = (a - MC_DROP) / (MC_IMPACT - MC_DROP);
            return MC_HIGH - (MC_HIGH - MC_BOULDER * 0.6D) * k * k;
        }
        return MC_BOULDER * 0.6D - Math.min(1.0D, (a - MC_IMPACT) / 20.0D) * MC_BOULDER * 0.9D;
    }

    /** Packet: a = the ground in the middle, b = the boulder's middle, f = age. */
    static final class Crusher extends ElementPack.Cast {
        final Vec3 ground;

        Crusher(ServerPlayer p, Vec3 ground) {
            super(p);
            this.ground = ground;
        }

        private java.util.List<LivingEntity> inside(double r) {
            java.util.List<LivingEntity> out = new java.util.ArrayList<>();
            Vec3 eye = ground.m_82520_(0.0D, 1.2D, 0.0D);
            for (LivingEntity e : ElementPack.targets(this, new AABB(ground, ground).m_82377_(r, 0.0D, r).m_82363_(0.0D, MC_HIGH, 0.0D).m_82363_(0.0D, -3.0D, 0.0D))) {
                double dx = e.m_20185_() - ground.f_82479_, dz = e.m_20189_() - ground.f_82481_;
                if (dx * dx + dz * dz <= r * r && ElementPack.sees(level, eye, centre(e), p)) {
                    out.add(e);
                }
            }
            return out;
        }

        @Override
        boolean tick() {
            if (age < MC_SPIKES && ElementPack.gone(this)) {
                ElementPack.fx(this, ElementPack.MOUNTAIN_CRUSHER, ground, ground, -1.0F);
                return true;
            }
            if (age == MC_SPIKES) {
                NinjaCombat.scSound(level, ground, "rocks", SoundEvents.f_11705_, 3.0F, 0.6F);
                int n = 0;
                for (LivingEntity e : inside(MC_R)) {
                    ElementPack.ultHit(p, e, 0.12F, 6.0F);
                    Vec3 v = e.m_20184_();
                    e.m_20256_(new Vec3(v.f_82479_ * 0.2D, 1.5D, v.f_82481_ * 0.2D));
                    e.f_19864_ = true;
                    NinjaNet.shake(e, 0.8F);
                    n++;
                }
                ElementPack.LOG.info("{}: Mountain Crusher spikes, hit {}", p.m_7755_().getString(), n);
            }
            if (age == MC_FORM) {
                NinjaCombat.scSound(level, ground.m_82520_(0.0D, MC_HIGH, 0.0D), "rocks", SoundEvents.f_11705_, 3.0F, 0.4F);
            }
            if (age > MC_SPIKES && age < MC_IMPACT) {
                // Hung in the air under it, drawn in to the middle as it comes down.
                for (LivingEntity e : inside(MC_R + 2.0D)) {
                    if (!e.m_20096_()) {
                        Vec3 to = ground.m_82546_(e.m_20182_());
                        Vec3 v = e.m_20184_();
                        e.m_20256_(new Vec3(to.f_82479_ * 0.08D, Math.max(v.f_82480_, age < MC_DROP ? 0.04D : -0.2D), to.f_82481_ * 0.08D));
                        e.f_19864_ = true;
                    }
                }
            }
            if (age == MC_IMPACT) {
                NinjaCombat.scSound(level, ground, "groundshock", SoundEvents.f_11705_, 4.0F, 0.5F);
                NinjaCombat.scSound(level, ground, "explosion", SoundEvents.f_11913_, 3.0F, 0.6F);
                int n = 0;
                for (LivingEntity e : inside(MC_R)) {
                    ElementPack.ultHit(p, e, 0.26F, 10.0F);
                    e.m_20256_(new Vec3(0.0D, -1.5D, 0.0D));
                    e.f_19864_ = true;
                    Hitstun.stun(e, 20);
                    NinjaNet.shake(e, 1.2F);
                    n++;
                }
                for (ServerPlayer o : level.m_6907_()) {
                    if (o.m_20182_().m_82554_(ground) < 40.0D && o != p) {
                        NinjaNet.shake(o, 0.6F);
                    }
                }
                NinjaNet.shake(p, 0.5F);
                ElementPack.LOG.info("{}: Mountain Crusher impact, hit {}", p.m_7755_().getString(), n);
            }
            ElementPack.fx(this, ElementPack.MOUNTAIN_CRUSHER, ground, ground.m_82520_(0.0D, boulderY(age), 0.0D), age);
            return age >= MC_END;
        }
    }
}
