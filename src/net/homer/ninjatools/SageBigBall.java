package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Sage Mode's Ultimate (Ultimates.SAGE_BALL), the user's idea: two of ShinobiCraft's shadow clones appear either side of
 * the target and pin them, you leap up over them with a big Rasengan (UltRasengan) and drive it down into them. The
 * crash is a Rasengan orb (OrbClient) on a crater. Logged as "[ninjatools/sageball]".
 *
 * SRG names: m_21557_ setNoAi, m_20334_ setDeltaMovement, f_19864_ hurtMarked, m_254849_ explode, m_20331_ setInvulnerable,
 * m_20147_ isInvulnerable, f_19789_ fallDistance.
 */
final class SageBigBall {
    private static final Logger LOG = LogManager.getLogger("ninjatools/sageball");
    private static final int PIN = 20;
    private static final int RISE = 24;
    private static final int HOVER = 8;
    private static final int MAX_DIVE = 30;
    private static final int GRIND = 12;
    private static final double APEX = 30.0D;
    private static final double DIVE_SPEED = 2.4D;
    private static final double HIT = 1.5D;
    private static final double CLONE_SIDE = 0.9D;
    /** As big as the Flying Thunder God Rasengan's. Too big for a hand: a hidden holder carries it over your head. */
    private static final float BALL_SCALE = 12.0F;
    private static final float DAMAGE = 220.0F;
    private static final int CRATER = 26;
    private static final float ORB_RADIUS = 32.0F;
    private static final int ORB_LIFE = 44;
    private static final double FELT = 200.0D;
    private static final String HOLD_POSE = "ninjatools:clash_push";
    private static final String DIVE_POSE = "ninjatools:rasengan_dive";

    private static final List<Ult> ULTS = new ArrayList<>();

    private SageBigBall() {
    }

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity target;
        final ServerLevel level;
        final Vec3 pinned;
        final List<AnimatedClone> clones = new ArrayList<>();
        UltRasengan ball;
        HolderBat holder;
        Vec3 apex;
        int age;
        int grind;

        Ult(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
            this.level = p.m_284548_();
            this.pinned = target.m_20182_();
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SageBigBall::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return Kits.sage(p) && !SixPaths.active(p);
    }

    static void start(ServerPlayer p, LivingEntity target) {
        Ult u = new Ult(p, target);
        Vec3 d = target.m_20182_().m_82546_(p.m_20182_());
        Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
        Vec3 dir = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
        Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        for (int s = -1; s <= 1; s += 2) {
            AnimatedClone clone = new AnimatedClone(p);
            Vec3 at = u.pinned.m_82549_(side.m_82490_(s * CLONE_SIDE));
            clone.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
            float yaw = (float) Math.toDegrees(Math.atan2(-s * dir.f_82481_, -s * dir.f_82479_));
            clone.m_146922_(yaw);
            clone.m_5616_(yaw);
            clone.m_21557_(true);
            u.level.m_7967_(clone);
            u.clones.add(clone);
            u.level.m_8767_(ParticleTypes.f_123759_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 20, 0.3D, 0.6D, 0.3D, 0.03D);
        }
        target.m_7292_(new MobEffectInstance(ModEffects.PARALYSIS.get(), PIN + RISE + HOVER + MAX_DIVE + GRIND, 0, false, true));
        p.m_5661_(Component.m_237113_("SAGE ART: BIG BALL RASENGAN").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        u.apex = u.pinned.m_82546_(dir.m_82490_(2.0D)).m_82520_(0.0D, APEX, 0.0D);
        ULTS.add(u);
        LOG.info("{} pinned {} with clones", p.m_7755_().getString(), target.m_7755_().getString());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext();) {
            Ult u = it.next();
            if (tick(u)) {
                clear(u);
                it.remove();
            }
        }
    }

    private static void move(ServerPlayer p, Vec3 v) {
        p.m_20334_(v.f_82479_, v.f_82480_, v.f_82481_);
        p.f_19864_ = true;
        p.f_19789_ = 0.0F;
    }

    private static boolean tick(Ult u) {
        u.age++;
        ServerPlayer p = u.p;
        LivingEntity t = u.target;
        if (!p.m_6084_() || !t.m_6084_() || p.m_284548_() != u.level) {
            return true;
        }
        t.m_6021_(u.pinned.f_82479_, u.pinned.f_82480_, u.pinned.f_82481_);
        t.m_20334_(0.0D, 0.0D, 0.0D);
        t.f_19864_ = true;
        // The clones land a blow each, then pin them.
        if (u.age == 5 || u.age == 10) {
            NinjaCombat.animate(u.clones.get(u.age == 5 ? 0 : 1), u.age == 5 ? "right_hook" : "side_kick", 1.0F);
            t.f_19802_ = 0;
            t.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(t, 12.0F));
        }
        if (u.age == 16) {
            for (AnimatedClone c : u.clones) {
                NinjaCombat.holdPose(c, HOLD_POSE);
            }
        }
        if (u.age < PIN) {
            return false;
        }
        if (u.age == PIN) {
            u.holder = new HolderBat(u.level);
            u.holder.m_21557_(true);
            u.holder.m_6842_(true);
            u.holder.m_20242_(true);
            u.holder.m_20331_(true);
            u.holder.m_20225_(true);
            u.holder.m_6021_(p.m_20185_(), p.m_20186_() + 3.0D, p.m_20189_());
            u.level.m_7967_(u.holder);
            u.ball = new UltRasengan(u.holder, BALL_SCALE);
            RasenganStyle.tag(u.ball, RasenganStyle.SAGE);
            u.level.m_7967_(u.ball);
            NinjaCombat.holdPose(p, "ninjatools:ball_overhead");
            u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 1.5F, 0.6F);
        }
        if (u.age < PIN + RISE) {
            int left = PIN + RISE - u.age;
            move(p, u.apex.m_82546_(p.m_20182_()).m_82490_(1.0D / left));
            carry(u, new Vec3(0.0D, 2.2D + u.ball.m_20206_() * 0.5D, 0.0D));
            return false;
        }
        if (u.age < PIN + RISE + HOVER) {
            // A beat at the top with it held up, at full size.
            move(p, Vec3.f_82478_);
            carry(u, new Vec3(0.0D, 2.2D + u.ball.m_20206_() * 0.5D, 0.0D));
            return false;
        }
        if (u.age == PIN + RISE + HOVER) {
            NinjaCombat.holdPose(p, DIVE_POSE);
            u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 2.0F, 0.5F);
        }
        if (u.grind > 0) {
            return grind(u);
        }
        Vec3 aim = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.5D, 0.0D).m_82546_(p.m_20182_());
        double radius = u.ball.m_20206_() * 0.5D;
        if (aim.m_82553_() > radius + HIT && u.age < PIN + RISE + HOVER + MAX_DIVE) {
            Vec3 dive = aim.m_82541_();
            move(p, dive.m_82490_(DIVE_SPEED));
            carry(u, dive.m_82490_(radius + 0.8D).m_82520_(0.0D, 1.0D, 0.0D));
            return false;
        }
        u.grind = 1;
        return false;
    }

    /** The ball grinds into them before it goes off. */
    private static boolean grind(Ult u) {
        ServerPlayer p = u.p;
        LivingEntity t = u.target;
        move(p, Vec3.f_82478_);
        Vec3 at = t.m_20182_();
        double r = 3.0D + u.grind * 1.2D;
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12.0D + u.grind * 0.4D;
            u.level.m_8767_(ParticleTypes.f_123796_, at.f_82479_ + Math.cos(a) * r, at.f_82480_ + 0.3D, at.f_82481_ + Math.sin(a) * r, 2, 0.1D, 0.1D, 0.1D, 0.2D);
        }
        u.level.m_8767_(ParticleTypes.f_123797_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 20, 0.6D, 0.6D, 0.6D, 1.0D);
        if (u.grind % 3 == 1) {
            NinjaNet.shake(p, 2.0F);
            u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 1.2F);
        }
        if (++u.grind < GRIND) {
            return false;
        }
        impact(u);
        return true;
    }

    /** Keeps the ball's centre this far from your feet; its position is the bottom of the ball. */
    private static void carry(Ult u, Vec3 from) {
        Vec3 centre = u.p.m_20182_().m_82549_(from);
        double lift = u.ball.m_20186_() - u.holder.m_20186_();
        u.holder.m_6021_(centre.f_82479_, centre.f_82480_ - u.ball.m_20206_() * 0.5D - lift, centre.f_82481_);
        u.holder.m_20334_(0.0D, 0.0D, 0.0D);
    }

    private static void impact(Ult u) {
        ServerPlayer p = u.p;
        LivingEntity t = u.target;
        clear(u);
        p.m_20334_(0.0D, 0.0D, 0.0D);
        p.f_19864_ = true;
        p.f_19789_ = 0.0F;
        p.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0, false, false));
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(t, DAMAGE));
        Vec3 at = t.m_20182_();
        for (ServerPlayer viewer : u.level.m_6907_()) {
            if (viewer.m_20182_().m_82554_(at) < FELT) {
                NinjaNet.slowMo(viewer, 0);
                NinjaNet.shake(viewer, 3.5F);
                NinjaNet.orb(viewer, at, ORB_RADIUS, ORB_LIFE, OrbClient.BLUE);
            }
        }
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 20.0F, 0.5F);
        new EventSphericalExplosion(Craters.on(u.level), p, (int) at.f_82479_, (int) at.f_82480_, (int) at.f_82481_, CRATER, 0L, 0.0F);
        NinjaCombat.trackLaunch(p, t);
        LOG.info("Big Ball Rasengan landed on {}", t.m_7755_().getString());
    }

    private static void clear(Ult u) {
        for (AnimatedClone c : u.clones) {
            if (c.m_6084_()) {
                u.level.m_8767_(ParticleTypes.f_123759_, c.m_20185_(), c.m_20186_() + 1.0D, c.m_20189_(), 20, 0.3D, 0.6D, 0.3D, 0.03D);
            }
            c.m_146870_();
        }
        u.clones.clear();
        if (u.ball != null) {
            u.ball.m_146870_();
            u.ball = null;
        }
        if (u.holder != null) {
            u.holder.m_146870_();
            u.holder = null;
        }
    }
}
