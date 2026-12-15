package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntitySusanooBase;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Susanoo Hand Grab, for anyone in a Susanoo, any stage (any eye; user request 2026-11-06 with the anime
 * frame of Sasuke's Susanoo arm grabbing Danzo): the Grab key shoots a giant Susanoo arm out of your shoulder at whoever
 * is in front of you (REACH), its hand closes round them and lifts them (drawn by SusanooHandClient, the Susanoo's own
 * colour), crushes them in pulses (SHARE of their max health over HOLD), then hurls them where you look. The Grab key
 * again throws early. Madara's full-Susanoo grab (MadaraSusanoo) stays for the bigger stages.
 * Logged as "[ninjatools/susanoohand]".
 *
 * SRG names: m_20202_ getVehicle, m_6021_ teleportTo, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_
 * resetFallDistance, m_20154_ getLookAngle, m_146892_ getEyePosition, m_6263_ playSound.
 */
final class SusanooHand {
    private static final Logger LOG = LogManager.getLogger("ninjatools/susanoohand");
    static final double RANGE = 13.0D;
    private static final int REACH = 6;
    private static final int LIFT = 10;
    private static final int HOLD = 44;
    private static final int PULSE = 8;
    private static final float SHARE = 0.2F;
    private static final double CHAKRA = 0.08D;
    private static final long COOLDOWN = 200L;
    private static final double THROW = 3.0D;
    private static final double LIFT_BY = 1.6D;

    private static final class Grab {
        final ServerPlayer p;
        final EntitySusanooBase sus;
        final LivingEntity target;
        final int id = NEXT_ID++;
        final double dist;
        int t;
        float dealt;
        boolean release;

        Grab(ServerPlayer p, EntitySusanooBase sus, LivingEntity target, double dist) {
            this.p = p;
            this.sus = sus;
            this.target = target;
            this.dist = dist;
        }
    }

    private static final List<Grab> GRABS = new ArrayList<>();
    private static int NEXT_ID = 1;

    private SusanooHand() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SusanooHand::onServerTick);
    }

    /** In any Susanoo (user 2026-11-06: "make the grab for every susanoo stages"; replaces Madara's old big-Susanoo grab). */
    static boolean available(ServerPlayer p) {
        return p.m_20202_() instanceof EntitySusanooBase;
    }

    /** Bigger Susanoos reach further. */
    private static double range(EntitySusanooBase sus) {
        return RANGE + Math.max(0.0D, sus.m_20206_() - 3.0D) * 0.8D;
    }

    static boolean holding(LivingEntity e) {
        for (Grab g : GRABS) {
            if (g.target == e) {
                return true;
            }
        }
        return false;
    }

    /** The Grab key: grab whoever is in front, or (already holding) throw now. */
    static void key(ServerPlayer p) {
        for (Grab g : GRABS) {
            if (g.p == p) {
                if (g.t > REACH) {
                    g.release = true;
                }
                return;
            }
        }
        EntitySusanooBase sus = (EntitySusanooBase) p.m_20202_();
        LivingEntity target = MadaraSusanoo.inFront(p, sus, range(sus));
        if (target == null) {
            p.m_5661_(Component.m_237113_("Susanoo Grab: no one in front of you").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (!MadaraSusanoo.pay(p, "Susanoo Grab", COOLDOWN, CHAKRA)) {
            return;
        }
        Vec3 off = target.m_20182_().m_82546_(p.m_20182_());
        double flatDist = Math.sqrt(off.f_82479_ * off.f_82479_ + off.f_82481_ * off.f_82481_);
        Grab g = new Grab(p, sus, target, Math.max(2.5D, Math.min(range(sus), flatDist)));
        GRABS.add(g);
        NinjaSounds.at(sus, NinjaSounds.SUSANOO_RIB, 2.5F, 1.1F);
        p.m_9236_().m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 2.0F, 0.6F);
        LOG.info("{} reaches for {} ({} away)", p.m_7755_().getString(), target.m_7755_().getString(), String.format("%.1f", g.dist));
    }

    /** The shoulder the arm comes out of: your right, at shoulder height of the Susanoo round you. */
    private static Vec3 shoulder(Grab g) {
        Vec3 f = flat(g.p.m_20154_());
        Vec3 side = new Vec3(-f.f_82481_, 0.0D, f.f_82479_);
        double h = Math.max(1.6D, g.sus.m_20206_() * 0.62D);
        return g.sus.m_20182_().m_82520_(0.0D, h, 0.0D).m_82549_(side.m_82490_(-Math.max(0.75D, g.sus.m_20205_() * 0.35D)));
    }

    /** Where the hand holds them (their middle): out in front at the grab's reach, lifted once caught. */
    private static Vec3 grip(Grab g) {
        Vec3 f = flat(g.p.m_20154_());
        double lift = g.t <= REACH ? 0.0D : LIFT_BY * Math.min(1.0D, (g.t - REACH) / (double) LIFT);
        double reach = g.dist * 0.85D;
        // Lifted higher by a bigger Susanoo (held up at its chest, not at your feet).
        double up = Math.max(g.target.m_20206_() * 0.5D + 0.3D, g.sus.m_20206_() * 0.35D);
        return g.p.m_20182_().m_82549_(f.m_82490_(reach)).m_82520_(0.0D, up + lift, 0.0D);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !GRABS.isEmpty()) {
            GRABS.removeIf(SusanooHand::tick);
        }
    }

    private static boolean tick(Grab g) {
        ServerLevel level = (ServerLevel) g.p.m_9236_();
        LivingEntity t = g.target;
        if (!t.m_6084_() || !g.p.m_6084_() || g.sus.m_213877_() || g.p.m_20202_() != g.sus || t.m_9236_() != level) {
            send(g, SusanooHandClient.GONE, 0.0F);
            LOG.info("grab broken off (dealt {})", String.format("%.2f", g.dealt));
            return true;
        }
        g.t++;
        if (g.t <= REACH) {
            // The arm shooting out: the hand travels from the shoulder to them, still open.
            send(g, SusanooHandClient.REACH, g.t / (float) REACH);
            if (g.t == REACH) {
                NinjaCombat.scSound(t, "bonecrack", SoundEvents.f_11668_, 2.0F, 0.7F);
                NinjaNet.shake(g.p, 1.0F);
                if (t instanceof ServerPlayer tp) {
                    NinjaNet.shake(tp, 2.0F);
                }
            }
            return false;
        }
        Vec3 at = grip(g).m_82520_(0.0D, -t.m_20206_() * 0.5D, 0.0D);
        t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        t.m_20256_(Vec3.f_82478_);
        t.f_19864_ = true;
        t.m_183634_();
        int held = g.t - REACH;
        send(g, SusanooHandClient.HOLD, Math.min(1.0F, held / 4.0F));
        if (held % PULSE == 0) {
            float share = SHARE / (HOLD / (float) PULSE);
            g.dealt += share;
            MadaraSusanoo.hurt(g.p, t, share);
            NinjaCombat.scSound(t, "bonecrack", SoundEvents.f_11668_, 1.4F, 0.6F + held / 90.0F);
            NinjaNet.shake(g.p, 0.6F);
            if (t instanceof ServerPlayer tp) {
                NinjaNet.shake(tp, 1.4F);
            }
        }
        if (held < HOLD && !g.release) {
            return false;
        }
        // Hurl them where you look.
        Vec3 look = g.p.m_20154_();
        t.m_20256_(new Vec3(look.f_82479_ * THROW, Math.max(0.4D, look.f_82480_ * THROW + 0.6D), look.f_82481_ * THROW));
        t.f_19864_ = true;
        NinjaCombat.trackLaunch(g.p, t);
        send(g, SusanooHandClient.THROW, 0.0F);
        level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 2.5F, 0.5F);
        NinjaSounds.at(t, NinjaSounds.SUSANOO_IMPACT, 2.5F, 1.1F);
        LOG.info("{} hurled {} (crushed for {} of max health)", g.p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.2f", g.dealt));
        return true;
    }

    /** SusanooHandClient: the shoulder, the hand (their middle), the stage, and the Susanoo's colour. */
    private static void send(Grab g, int phase, float k) {
        Vec3 hand = g.t <= REACH ? shoulder(g).m_82549_(target(g).m_82546_(shoulder(g)).m_82490_(Math.max(0.0F, k))) : grip(g);
        // The hand's size: big enough for them, and in proportion to a big Susanoo.
        float size = Math.max(g.target.m_20206_(), g.sus.m_20206_() * 0.3F);
        NinjaNet.susanooHand((ServerLevel) g.p.m_9236_(), g.id, phase, shoulder(g), hand, k, size, MadaraSusanoo.colour(g.sus));
    }

    /** Their middle now (where the reaching hand is heading). */
    private static Vec3 target(Grab g) {
        return g.target.m_20182_().m_82520_(0.0D, g.target.m_20206_() * 0.5D, 0.0D);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.f_82479_, 0.0D, v.f_82481_);
        return f.m_82556_() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : f.m_82541_();
    }
}
