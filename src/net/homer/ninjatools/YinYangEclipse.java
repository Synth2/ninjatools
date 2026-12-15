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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Yin-Yang Release: Eclipse (Ultimates.ECLIPSE, my own non-canon pick, 2026-12-15; the user wants more non-canon
 * Yin-Yang jutsu). Same need as the Erasure: Yin Release + Yang Release in the inventory, full meter.
 * Hands up: a white sun (Yang) and a black sun (Yin) leave your hands and climb high over whoever you faced (or where
 * you look). They circle each other faster and tighter while the sky goes dark and everything under them is dragged
 * toward the middle; they meet in an ECLIPSE (black disc, white corona, black lightning) that holds and drains; you
 * slam your hands down and the eclipse pours down as one pillar of light, hitting the ground with a white shockwave.
 * Blocks are never touched. Drawn by YinYangEclipseClient. Logged as "[ninjatools/eclipse]".
 *
 * SRG names: m_6907_ players, m_20182_ position, m_146892_ getEyePosition, m_20154_ getLookAngle, m_45547_ clip,
 * m_6662_ getType, m_82450_ getLocation, m_45976_ getEntitiesOfClass, m_82400_ inflate, m_6084_ isAlive, m_7307_
 * isAlliedTo, m_5833_ isSpectator, m_7500_ isCreative, f_8906_ connection, m_6469_ hurt, f_19802_ invulnerableTime,
 * m_9236_ level, m_19879_ getId, m_20256_ setDeltaMovement, m_20184_ getDeltaMovement, f_19864_ hurtMarked, m_7292_
 * addEffect, m_183634_ resetFallDistance, m_7755_ getName.
 */
final class YinYangEclipse {
    private static final Logger LOG = LogManager.getLogger("ninjatools/eclipse");
    /** Timeline (ticks), shared with YinYangEclipseClient. */
    static final int RISE = 24;
    static final int MERGE = 96;
    static final int FALL = 120;
    static final int IMPACT = 124;
    static final int END = 172;
    /** How high over the ground the suns meet, and how far apart they start circling. */
    static final float HIGH = 18.0F;
    static final float ORBIT = 7.0F;
    /** Dragged in from this far (blocks, flat), hit by the pillar's shockwave inside this. */
    static final double PULL_R = 14.0D;
    static final double HIT_R = 10.0D;
    private static final double REACH = 40.0D;
    /** Shares of the target's max health, like the other big Ultimates (Kirin's impact 0.4); the jutsu formula did 17 of 520 (4.307.1). */
    private static final float DRAIN_SHARE = 0.02F;
    private static final float IMPACT_SHARE = 0.4F;
    private static final double SEND = 160.0D;

    private static final class Ult {
        final ServerPlayer p;
        final ServerLevel level;
        final Vec3 ground;
        final Set<LivingEntity> hit = new HashSet<>();
        int age;

        Ult(ServerPlayer p, Vec3 ground) {
            this.p = p;
            this.level = (ServerLevel) p.m_9236_();
            this.ground = ground;
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();

    private YinYangEclipse() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(YinYangEclipse::onServerTick);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStoppingEvent e) -> ULTS.clear());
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
        Vec3 ground = groundUnder(p, aim != null ? aim.m_20182_() : lookPoint(p));
        Ult u = new Ult(p, ground);
        ULTS.add(u);
        NinjaCombat.holdPose(p, "ninjatools:ball_overhead");
        NinjaCombat.freeze(p, IMPACT + 2, null);
        Component title = Component.m_237113_("YIN-YANG RELEASE: ECLIPSE").m_130944_(ChatFormatting.WHITE, ChatFormatting.BOLD);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(u.level, p.m_20182_(), "charging_chakra", SoundEvents.f_11736_, 3.0F, 0.6F);
        LOG.info("{} at {}, over {} ({})", p.m_7755_().getString(), p.m_20182_(), ground,
                aim == null ? "where they looked" : aim.m_7755_().getString());
    }

    /** Where you look, up to REACH (stops at a block). */
    private static Vec3 lookPoint(ServerPlayer p) {
        Vec3 eye = p.m_146892_();
        Vec3 to = eye.m_82549_(p.m_20154_().m_82490_(REACH));
        BlockHitResult hit = p.m_9236_().m_45547_(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.m_6662_() == HitResult.Type.MISS ? to : hit.m_82450_();
    }

    /** The ground below a point (up to 40 down), or the point itself over a void. */
    private static Vec3 groundUnder(ServerPlayer p, Vec3 at) {
        Vec3 from = at.m_82520_(0.0D, 0.5D, 0.0D);
        BlockHitResult hit = p.m_9236_().m_45547_(new ClipContext(from, from.m_82520_(0.0D, -40.0D, 0.0D), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        return hit.m_6662_() == HitResult.Type.MISS ? at : hit.m_82450_();
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            boolean done;
            try {
                done = tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Eclipse failed", ex);
                done = true;
            }
            if (done) {
                NinjaCombat.stopPoseOf(u.p, "ninjatools:ball_overhead");
                it.remove();
            }
        }
    }

    private static boolean tick(Ult u) {
        u.age++;
        boolean casting = u.age < IMPACT;
        if (casting && (!u.p.m_6084_() || u.p.m_9236_() != u.level || u.p.m_213877_())) {
            LOG.info("{}: cancelled at {}t (caster gone)", u.p.m_7755_().getString(), u.age);
            NinjaNet.yinYangEclipse(u.level, u.p.m_19879_(), u.p.m_20182_(), u.ground, -1, SEND);
            return true;
        }
        NinjaNet.yinYangEclipse(u.level, u.p.m_19879_(), u.p.m_20182_(), u.ground, u.age, SEND);
        Vec3 top = u.ground.m_82520_(0.0D, HIGH, 0.0D);
        if (u.age == RISE) {
            NinjaCombat.scSound(u.level, top, "magatama_spin", SoundEvents.f_11739_, 4.0F, 0.5F);
        } else if (u.age > RISE && u.age < MERGE && u.age % 12 == 0) {
            // A hum rising as they circle faster.
            NinjaCombat.scSound(u.level, top, "highpitch", SoundEvents.f_11739_, 2.0F, 0.5F + 0.9F * (u.age - RISE) / (MERGE - RISE));
        } else if (u.age == MERGE) {
            NinjaCombat.scSound(u.level, top, "gal_se_hakai_charge_hand", SoundEvents.f_11739_, 5.0F, 0.7F);
            NinjaCombat.scSound(u.level, u.ground, "tenseiblastcharge", SoundEvents.f_11739_, 5.0F, 0.6F);
            shakeAll(u, 0.8F);
        }
        if (u.age > RISE && u.age < FALL) {
            pull(u);
        }
        if (u.age == FALL) {
            NinjaCombat.stopPoseOf(u.p, "ninjatools:ball_overhead");
            NinjaCombat.animate(u.p, "ninjatools:lava_slam", 1.0F);
            NinjaCombat.scSound(u.level, top, "swoosh", SoundEvents.f_11739_, 3.0F, 0.4F);
        }
        if (u.age == IMPACT) {
            impact(u);
        }
        return u.age >= END;
    }

    /** Under the suns: dragged toward the middle (harder once they've met), slowed; the eclipse drains a little. */
    private static void pull(Ult u) {
        float k = u.age < MERGE ? (u.age - RISE) / (float) (MERGE - RISE) : 1.0F;
        double strength = 0.03D + 0.09D * k;
        boolean drain = u.age >= MERGE && (u.age - MERGE) % 8 == 0;
        for (LivingEntity e : targets(u, PULL_R)) {
            Vec3 to = new Vec3(u.ground.f_82479_ - e.m_20185_(), 0.0D, u.ground.f_82481_ - e.m_20189_());
            double d = to.m_82553_();
            if (d > 0.6D) {
                Vec3 v = e.m_20184_();
                Vec3 add = to.m_82490_(strength / d);
                e.m_20256_(new Vec3(v.f_82479_ * 0.8D + add.f_82479_, v.f_82480_, v.f_82481_ * 0.8D + add.f_82481_));
                e.f_19864_ = true;
            }
            e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 10, u.age >= MERGE ? 3 : 1, false, false));
            if (drain) {
                e.f_19802_ = 0;
                NinjaCombat.asUltimate(u.p, () -> e.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(u.p, u.p), Math.max(1.0F, PvpMelee.share(e, DRAIN_SHARE))));
            }
        }
    }

    private static void impact(Ult u) {
        NinjaCombat.scSound(u.level, u.ground, "shinratensei", SoundEvents.f_11705_, 6.0F, 0.8F);
        NinjaCombat.scSound(u.level, u.ground, "explosion", SoundEvents.f_11705_, 6.0F, 0.6F);
        shakeAll(u, 2.2F);
        for (LivingEntity e : targets(u, HIT_R)) {
            if (!u.hit.add(e)) {
                continue;
            }
            Vec3 out = new Vec3(e.m_20185_() - u.ground.f_82479_, 0.0D, e.m_20189_() - u.ground.f_82481_);
            out = out.m_82556_() < 1.0E-4D ? Vec3.f_82478_ : out.m_82541_();
            e.f_19802_ = 0;
            NinjaCombat.asUltimate(u.p, () -> e.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(u.p, u.p), Math.max(8.0F, PvpMelee.share(e, IMPACT_SHARE))));
            NinjaCombat.freeze(e, 1, new Vec3(out.f_82479_ * 1.1D, 0.75D, out.f_82481_ * 1.1D));
        }
        LOG.info("pillar hit {} at {}", u.hit.size(), u.ground);
    }

    /** Who it can touch: not you, your allies, spectators, creative players; near the ground point (flat) and not far above/below. */
    private static List<LivingEntity> targets(Ult u, double r) {
        List<LivingEntity> out = new ArrayList<>();
        AABB box = new AABB(u.ground, u.ground).m_82377_(r, 0.0D, r).m_82363_(0.0D, HIGH, 0.0D).m_82363_(0.0D, -6.0D, 0.0D);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, box)) {
            if (e == u.p || !e.m_6084_() || e instanceof HolderBat || e.m_7307_(u.p)
                    || e instanceof Player pl && (pl.m_5833_() || pl.m_7500_())) {
                continue;
            }
            double dx = e.m_20185_() - u.ground.f_82479_;
            double dz = e.m_20189_() - u.ground.f_82481_;
            if (dx * dx + dz * dz <= r * r) {
                out.add(e);
            }
        }
        return out;
    }

    private static void shakeAll(Ult u, float amount) {
        for (ServerPlayer o : u.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(u.ground);
            if (d < 96.0D) {
                NinjaNet.shake(o, (float) (amount * (1.0D - d / 96.0D * 0.6D)));
            }
        }
    }
}
