package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.item.ItemInton;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemYoton;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The user's own (non-canon) Ultimate, Ultimates.YIN_YANG: needs Yin Release AND Yang Release in the inventory.
 * Hands up, a huge pure-white sphere forms over you (Genkidama size, the user's clip, white not blue) with light
 * streaking into it; then it's slowly crushed down, darker as it shrinks, until it's a small ball of pure black, like
 * antimatter. You throw it (homing gently on whoever you faced) and it's silent - no flash, no explosion: the first thing
 * it touches is ERASED - frozen, gone pale, and crumbled away from the head down into black and white specks drifting up
 * (the user's Hakai clip), then dead. Always kills: players (past K.O.), bosses, totems. Drawn by YinYangClient.
 * Logged as "[ninjatools/yinyang]".
 *
 * SRG names: m_6907_ players, m_20182_ position, m_146892_ getEyePosition, m_20154_ getLookAngle, m_45547_ clip,
 * m_6662_ getType, m_82450_ getLocation, m_45976_ getEntitiesOfClass, m_82400_ inflate, m_82371_ AABB.clip, m_20191_
 * getBoundingBox, m_6084_ isAlive, m_7307_ isAlliedTo, m_5833_ isSpectator, m_7500_ isCreative, m_21557_ setNoAi,
 * f_8906_ connection, m_9774_ teleport, m_146908_ getYRot, m_146909_ getXRot, m_6469_ hurt, m_21153_ setHealth,
 * m_6667_ die, f_19802_ invulnerableTime, m_213877_ isRemoved, m_9236_ level, m_19879_ getId.
 */
final class YinYangErasure {
    private static final Logger LOG = LogManager.getLogger("ninjatools/yinyang");
    /** Timeline, shared with YinYangClient. */
    static final int CHARGE = 60;
    static final int COMPRESS = 60;
    static final int THROW_AT = CHARGE + COMPRESS;
    /** The erasing: pale for WHITEN ticks, then the cut runs from the head down to the feet. */
    static final int WHITEN = 12;
    static final int ERASE = 64;
    /** Genkidama size, the compressed ball, how high over the hands. */
    static final float BIG = 4.0F;
    static final float SMALL = 0.35F;
    private static final double HANDS = 2.6D;
    /** The same, for YinYangClient (how far below the ball the ground is). */
    static final float HANDS_UP = (float) HANDS;
    private static final double SPEED = 1.1D;
    private static final int FLY_MAX = 90;
    private static final double TURN = Math.toRadians(7.0D);
    private static final double SEND = 160.0D;
    /** Phases sent to the client. */
    static final int PH_CHARGE = 0, PH_COMPRESS = 1, PH_FLY = 2;

    private static final class Ult {
        final ServerPlayer p;
        final ServerLevel level;
        final LivingEntity aim;
        int age;
        Vec3 ball;
        Vec3 vel;
        int flown;

        Ult(ServerPlayer p, LivingEntity aim) {
            this.p = p;
            this.level = (ServerLevel) p.m_9236_();
            this.aim = aim;
        }
    }

    private static final class Erase {
        final LivingEntity e;
        final ServerPlayer by;
        final Vec3 at;
        int age;

        Erase(LivingEntity e, ServerPlayer by) {
            this.e = e;
            this.by = by;
            this.at = e.m_20182_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final List<Erase> ERASING = new ArrayList<>();

    private YinYangErasure() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(YinYangErasure::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return ElementUlts.has(p, ItemInton.block()) && ElementUlts.has(p, ItemYoton.block());
    }

    static boolean busy(ServerPlayer p) {
        for (Ult u : ULTS) {
            if (u.p == p) {
                return true;
            }
        }
        return false;
    }

    static void start(ServerPlayer p, LivingEntity aim) {
        Ult u = new Ult(p, aim);
        ULTS.add(u);
        NinjaCombat.holdPose(p, "ninjatools:ball_overhead");
        NinjaCombat.freeze(p, THROW_AT + 4, null);
        Component title = Component.m_237113_("YIN-YANG RELEASE: ERASURE").m_130944_(ChatFormatting.WHITE, ChatFormatting.BOLD);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(u.level, p.m_20182_(), "charging_chakra", SoundEvents.f_11736_, 3.0F, 0.7F);
        LOG.info("{} at {}, aimed at {}", p.m_7755_().getString(), p.m_20182_(), aim == null ? "nothing" : aim.m_7755_().getString());
    }

    /** Over the raised hands: the big sphere's bottom stays at the hands as it shrinks. */
    private static Vec3 overHead(ServerPlayer p, float r) {
        return p.m_20182_().m_82520_(0.0D, HANDS + r * 0.95D, 0.0D);
    }

    private static float smooth(float k) {
        k = Math.max(0.0F, Math.min(1.0F, k));
        return k * k * (3.0F - 2.0F * k);
    }

    /** Radius and darkness (0 white .. 1 black) at this age, before the throw. */
    static float radius(float age) {
        if (age < CHARGE) {
            float k = Math.min(1.0F, age / 25.0F);
            return BIG * (1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k));
        }
        return BIG + (SMALL - BIG) * smooth((age - CHARGE) / (float) COMPRESS);
    }

    static float darkness(float age) {
        return age < CHARGE ? 0.0F : smooth((age - CHARGE) / (COMPRESS * 0.85F));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty() && ERASING.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            boolean done;
            try {
                done = tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Erasure failed", ex);
                done = true;
            }
            if (done) {
                NinjaCombat.stopPoseOf(u.p, "ninjatools:ball_overhead");
                it.remove();
            }
        }
        for (Iterator<Erase> it = ERASING.iterator(); it.hasNext(); ) {
            Erase x = it.next();
            boolean done;
            try {
                done = tickErase(x);
            } catch (RuntimeException ex) {
                LOG.error("Erasing failed", ex);
                done = true;
            }
            if (done) {
                it.remove();
            }
        }
    }

    private static void send(Ult u, Vec3 c, float r, float dark, int phase) {
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < SEND) {
                NinjaNet.yinYangOrb(o, u.p.m_19879_(), c, r, dark, phase, u.age);
            }
        }
    }

    private static boolean tick(Ult u) {
        u.age++;
        if (!u.p.m_6084_() || u.p.m_9236_() != u.level) {
            LOG.info("{}: cancelled (caster gone)", u.p.m_7755_().getString());
            return true;
        }
        if (u.age < THROW_AT) {
            float r = radius(u.age);
            float dark = darkness(u.age);
            Vec3 c = overHead(u.p, r);
            send(u, c, r, dark, u.age < CHARGE ? PH_CHARGE : PH_COMPRESS);
            if (u.age == CHARGE) {
                NinjaCombat.scSound(u.level, c, "blast_charge", SoundEvents.f_11739_, 3.0F, 0.6F);
            } else if (u.age > CHARGE && u.age % 15 == 0) {
                // Lower and lower as it's crushed down.
                NinjaCombat.scSound(u.level, c, "highpitch", SoundEvents.f_11739_, 1.2F, 1.4F - 0.9F * dark);
            }
            return false;
        }
        if (u.age == THROW_AT) {
            NinjaCombat.stopPoseOf(u.p, "ninjatools:ball_overhead");
            NinjaCombat.animate(u.p, "ninjatools:air_throw", 1.0F);
            u.ball = overHead(u.p, SMALL);
            Vec3 to = u.aim != null && u.aim.m_6084_() ? centre(u.aim).m_82546_(u.ball) : u.p.m_20154_();
            u.vel = to.m_82541_().m_82490_(SPEED);
            NinjaCombat.scSound(u.level, u.ball, "swoosh", SoundEvents.f_11739_, 0.8F, 0.5F);
            LOG.info("thrown from {}", u.ball);
        }
        // Flying: homes gently on who you faced; silent, no trail.
        if (u.aim != null && u.aim.m_6084_() && u.aim.m_9236_() == u.level) {
            u.vel = turnToward(u.vel, centre(u.aim).m_82546_(u.ball), TURN).m_82541_().m_82490_(SPEED);
        }
        Vec3 from = u.ball;
        Vec3 next = from.m_82549_(u.vel);
        u.flown++;
        LivingEntity hit = firstEntity(u, from, next);
        BlockHitResult block = u.level.m_45547_(new ClipContext(from, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, u.p));
        double blockDist = block.m_6662_() == HitResult.Type.MISS ? Double.MAX_VALUE : block.m_82450_().m_82554_(from);
        if (hit != null && hit.m_20191_().m_82400_(0.3D).m_82371_(from, next).map(v -> v.m_82554_(from)).orElse(0.0D) <= blockDist) {
            u.ball = hit.m_20191_().m_82400_(0.3D).m_82371_(from, next).orElse(next);
            send(u, u.ball, SMALL, 1.0F, PH_FLY);
            erase(hit, u.p);
            return true;
        }
        if (blockDist != Double.MAX_VALUE) {
            // Hit the ground or a wall: it just goes out.
            LOG.info("hit a block at {}, fizzled", block.m_82450_());
            NinjaNet.yinYangErase(u.level, -1, block.m_82450_(), SEND);
            return true;
        }
        u.ball = next;
        send(u, u.ball, SMALL, 1.0F, PH_FLY);
        if (u.flown >= FLY_MAX) {
            LOG.info("flew out at {}", u.ball);
            NinjaNet.yinYangErase(u.level, -1, u.ball, SEND);
            return true;
        }
        return false;
    }

    private static Vec3 centre(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.55D, 0.0D);
    }

    /** v turned toward `to` by at most `max` radians. */
    private static Vec3 turnToward(Vec3 v, Vec3 to, double max) {
        if (to.m_82556_() < 1.0E-6D) {
            return v;
        }
        Vec3 a = v.m_82541_();
        Vec3 b = to.m_82541_();
        double angle = Math.acos(Math.max(-1.0D, Math.min(1.0D, a.m_82526_(b))));
        if (angle <= max) {
            return b;
        }
        double k = max / angle;
        return a.m_82490_(1.0D - k).m_82549_(b.m_82490_(k)).m_82541_();
    }

    /** The first living thing (not the caster, an ally or someone already being erased) the ball's step touches. */
    private static LivingEntity firstEntity(Ult u, Vec3 from, Vec3 to) {
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        AABB sweep = new AABB(from, to).m_82400_(1.5D);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, sweep)) {
            if (e == u.p || !e.m_6084_() || e instanceof HolderBat || e.m_7307_(u.p) || erasing(e)
                    || e instanceof Player pl && (pl.m_5833_() || pl.m_7500_())) {
                continue;
            }
            double d = e.m_20191_().m_82400_(0.3D).m_82371_(from, to).map(v -> v.m_82554_(from)).orElse(Double.MAX_VALUE);
            if (e.m_20191_().m_82400_(0.3D).m_82390_(from)) {
                d = 0.0D;
            }
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    static boolean erasing(LivingEntity e) {
        for (Erase x : ERASING) {
            if (x.e == e) {
                return true;
            }
        }
        return false;
    }

    private static void erase(LivingEntity e, ServerPlayer by) {
        Erase x = new Erase(e, by);
        ERASING.add(x);
        NinjaCombat.freeze(e, ERASE + 4, null);
        if (e instanceof Mob mob) {
            mob.m_21557_(true);
        }
        NinjaNet.yinYangErase((ServerLevel) e.m_9236_(), e.m_19879_(), e.m_20182_(), SEND);
        NinjaCombat.scSound((ServerLevel) e.m_9236_(), e.m_20182_(), "hiding_in_ash", SoundEvents.f_12331_, 2.0F, 0.6F);
        if (e instanceof ServerPlayer sp) {
            sp.m_5661_(Component.m_237113_("You are being erased...").m_130944_(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
        }
        LOG.info("ERASING {} (by {})", e.m_7755_().getString(), by.m_7755_().getString());
    }

    private static boolean tickErase(Erase x) {
        x.age++;
        LivingEntity e = x.e;
        if (e.m_213877_() || !e.m_6084_()) {
            LOG.info("{} gone before the end", e.m_7755_().getString());
            return true;
        }
        // Held where it was hit: no running, no teleporting out.
        NinjaCombat.freeze(e, 2, null);
        if (e.m_20182_().m_82554_(x.at) > 0.3D) {
            if (e instanceof ServerPlayer sp) {
                sp.f_8906_.m_9774_(x.at.f_82479_, x.at.f_82480_, x.at.f_82481_, sp.m_146908_(), sp.m_146909_());
            } else {
                e.m_6034_(x.at.f_82479_, x.at.f_82480_, x.at.f_82481_);
            }
        }
        if (x.age > WHITEN && x.age % 6 == 0) {
            e.m_9236_().m_6263_(null, x.at.f_82479_, x.at.f_82480_ + 1.0D, x.at.f_82481_, SoundEvents.f_12331_,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 0.5F + e.m_9236_().f_46441_.m_188501_() * 0.3F);
        }
        if (x.age < ERASE) {
            return false;
        }
        kill(e, x.by);
        LOG.info("ERASED {}: {}", e.m_7755_().getString(), e.m_6084_() ? "STILL ALIVE?" : "dead");
        return true;
    }

    /** Always kills: past K.O. (a real death), totems and damage reduction. */
    private static void kill(LivingEntity e, ServerPlayer by) {
        DamageSource source = ItemJutsu.causeJutsuDamageBypassArmor(by, by);
        if (e instanceof ServerPlayer sp) {
            KO.finish(sp, source);
            return;
        }
        KO.bypass = true;
        try {
            e.f_19802_ = 0;
            e.m_6469_(source, Float.MAX_VALUE);
            if (e.m_6084_()) {
                e.m_21153_(0.0F);
                e.m_6667_(source);
            }
            if (e.m_6084_()) {
                e.m_6074_();
            }
        } finally {
            KO.bypass = false;
        }
    }
}
