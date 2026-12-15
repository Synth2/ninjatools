package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemKunai;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

/**
 * Rasen-Flash Super-Circle Dance Howl Stage Three (Ultimates.RASEN_FLASH), as the user laid it out: you throw a fan of
 * Flying Thunder God kunai. The middle one touches the target and the rest fly on past. You flash to the one that
 * touched and kick the target straight after the others. Your shadow clone flashes to those kunai, which now fly round
 * the target, hitting them from every side, then kicks them back into the Rasengan you've been charging: they're sent
 * flying far and it goes off as a giant glowing orb (OrbClient) on a crater. Logged as "[ninjatools/rasenflash]".
 *
 * SRG names: m_6686_ shoot, m_6034_ setPos, m_21557_ setNoAi, m_20242_ setNoGravity, m_6021_ teleportTo, m_146870_ discard,
 * m_254849_ explode, m_20334_ setDeltaMovement, f_19864_ hurtMarked, f_19802_ invulnerableTime, m_82524_ yRot.
 */
final class RasenFlash {
    private static final Logger LOG = LogManager.getLogger("ninjatools/rasenflash");
    private static final float KUNAI_SPEED = 2.2F;
    /** 13 kunai (the user: more, to spread the 32 hits): the middle one first, then a wide fan, odd ones a little up or down. */
    private static final float[] FAN = {0.0F, -6.0F, 6.0F, -12.0F, 12.0F, -18.0F, 18.0F, -24.0F, 24.0F, -30.0F, 30.0F, -36.0F, 36.0F};
    private static final int MAX_THROW = 25;
    private static final double TOUCH = 1.8D;
    private static final int FLY = 8;
    private static final double FLY_SPEED = 1.5D;
    private static final double DANCE_SPEED = 0.7D;
    /** The dance (reworked 4.212.0, the user: it felt weak): strikes speeding up, each one knocking them, then the kick back. */
    private static final int[] STRIKE_AT = strikes();
    private static final int KICK_AT = 54;

    /**
     * The user: "the clone should hit a looooot more times, to emphasize how fast minato really is". Four quick ones,
     * then every other tick, then one every tick for a second: 32 in all.
     */
    private static int[] strikes() {
        List<Integer> at = new ArrayList<>();
        for (int t = 4; t <= 13; t += 3) {
            at.add(t);
        }
        for (int t = 15; t <= 29; t += 2) {
            at.add(t);
        }
        // One a tick (the combo counter counts one hit per tick: two a tick showed as 27 hits).
        for (int t = 30; t <= 49; t++) {
            at.add(t);
        }
        return at.stream().mapToInt(Integer::intValue).toArray();
    }
    /** How far a strike knocks them off their line (it springs back over the next ticks). */
    private static final double JOLT = 1.0D;
    private static final double AROUND = 3.0D;
    private static final int KICK_BACK = 16;
    /** Loud enough to hear the clone from far off (volume x 16 blocks). */
    private static final float SOUND_VOLUME = 6.0F;
    private static final int AWAY = 26;
    private static final double AWAY_SPEED = 3.6D;
    private static final int DOME_LIFE = 50;
    private static final float ORB_RADIUS = 48.0F;
    private static final int CRATER = 45;
    private static final float BLAST_DAMAGE = 200.0F;
    private static final double FELT = 250.0D;
    private static final ParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.4F, 0.8F, 1.0F), 2.0F);
    private static final float KICK_DAMAGE = 25.0F;
    /** Per strike: 32 of them now (8 x 10 before), about the same in all. */
    private static final float STRIKE_DAMAGE = 2.6F;
    private static final float RASENGAN_DAMAGE = 160.0F;
    private static final float BALL_SCALE = 2.5F;
    private static final double BALL_FRONT = 0.7D;
    private static final double BALL_HEIGHT = 0.95D;
    private static final double BALL_HIT_FRONT = 1.2D;
    private static final int GRIND = 12;
    private static final String[] PUNCHES = {"right_jab", "right_hook", "side_kick", "spinning_back_kick"};

    private enum Phase { THROW, FLY, DANCE, BACK, GRIND, AWAY, DOME }

    private static final List<Ult> ULTS = new ArrayList<>();

    private RasenFlash() {
    }

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity target;
        final ServerLevel level;
        final List<AbstractArrow> kunai = new ArrayList<>();
        Phase phase = Phase.THROW;
        int t;
        AnimatedClone clone;
        UltRasengan ball;
        HolderBat holder;
        Vec3 home;
        Vec3 dir;
        Vec3 side;
        Vec3 from;
        Vec3 at;
        Vec3 centre;
        Vec3 clonePos;
        /** Where the last flash came from (for the light streak), and the knock off their line, decaying. */
        Vec3 lastFlash;
        Vec3 jolt = Vec3.f_82478_;

        Ult(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
            this.level = p.m_284548_();
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(RasenFlash::onServerTick);
    }

    static void start(ServerPlayer p, LivingEntity target) {
        Ult u = new Ult(p, target);
        Vec3 from = p.m_146892_();
        Vec3 aim = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D).m_82546_(from).m_82541_();
        for (float fan : FAN) {
            int i = u.kunai.size();
            float tilt = i == 0 ? 0.0F : (i % 2 == 0 ? 7.0F : -7.0F);
            Vec3 d = aim.m_82496_((float) Math.toRadians(tilt)).m_82524_((float) Math.toRadians(fan));
            AbstractArrow k = new ItemKunai.EntityArrowCustom(u.level, p);
            k.m_6034_(from.f_82479_, from.f_82480_ - 0.3D, from.f_82481_);
            k.m_6686_(d.f_82479_, d.f_82480_, d.f_82481_, KUNAI_SPEED, 0.0F);
            k.m_20242_(true);
            k.f_36705_ = AbstractArrow.Pickup.DISALLOWED;
            u.level.m_7967_(k);
            u.kunai.add(k);
        }
        p.m_6674_(net.minecraft.world.InteractionHand.MAIN_HAND);
        target.m_7292_(new MobEffectInstance(ModEffects.PARALYSIS.get(), 100, 0, false, true));
        p.m_5661_(Component.m_237113_("RASEN-FLASH SUPER-CIRCLE DANCE HOWL").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
        ULTS.add(u);
        LOG.info("{} on {}", p.m_7755_().getString(), target.m_7755_().getString());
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

    private static void flash(Ult u, Vec3 at) {
        u.level.m_8767_(ParticleTypes.f_123759_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 10, 0.3D, 0.5D, 0.3D, 0.02D);
        u.level.m_8767_(ParticleTypes.f_175830_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 6, 0.3D, 0.5D, 0.3D, 0.1D);
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, NinjaSounds.FLYING_THUNDER_GOD, SoundSource.PLAYERS, SOUND_VOLUME, 1.0F);
    }

    private static void hold(LivingEntity t, Vec3 at) {
        t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        t.m_20334_(0.0D, 0.0D, 0.0D);
        t.f_19864_ = true;
    }

    private static boolean tick(Ult u) {
        u.t++;
        boolean thrown = u.phase == Phase.AWAY || u.phase == Phase.DOME;
        if (!thrown && (!u.p.m_6084_() || !u.target.m_6084_() || u.p.m_284548_() != u.level)) {
            // Once the Rasengan has landed the blast goes off whatever happens to either of you.
            return true;
        }
        switch (u.phase) {
            case THROW -> {
                AbstractArrow first = u.kunai.get(0);
                if (!first.m_6084_() || first.m_20270_(u.target) < TOUCH || u.t >= MAX_THROW) {
                    if (!flashKick(u)) {
                        return true;
                    }
                }
            }
            case FLY -> {
                carry(u);
                u.at = u.at.m_82549_(u.dir.m_82490_(FLY_SPEED)).m_82520_(0.0D, 0.12D, 0.0D);
                hold(u.target, u.at);
                ring(u);
                if (u.t >= FLY) {
                    next(u, Phase.DANCE);
                    // The kick has played out: now you settle into forming the Rasengan.
                    NinjaCombat.holdPose(u.p, "ninjatools:rasengan_form");
                    u.clone = new AnimatedClone(u.p);
                    u.clone.m_6034_(u.at.f_82479_, u.at.f_82480_, u.at.f_82481_);
                    u.clone.m_21557_(true);
                    u.clone.m_20242_(true);
                    u.level.m_7967_(u.clone);
                }
            }
            case DANCE -> {
                carry(u);
                u.at = u.at.m_82549_(u.dir.m_82490_(DANCE_SPEED));
                u.jolt = u.jolt.m_82490_(0.6D);
                hold(u.target, u.at.m_82549_(u.jolt));
                ring(u);
                gather(u);
                // Everyone keeps flying: the clone goes with them between flashes.
                if (u.clonePos != null) {
                    u.clonePos = u.clonePos.m_82549_(u.dir.m_82490_(DANCE_SPEED));
                    place(u, u.clonePos);
                }
                for (int n = 0; n < STRIKE_AT.length; n++) {
                    if (u.t == STRIKE_AT[n]) {
                        strike(u, n + 1);
                    }
                }
                if (u.t == KICK_AT) {
                    kickBack(u);
                }
            }
            case BACK -> {
                carry(u);
                double f = Math.min(1.0D, (double) u.t / KICK_BACK);
                Vec3 to = u.home.m_82549_(u.dir.m_82490_(1.6D));
                hold(u.target, u.from.m_82549_(to.m_82546_(u.from).m_82490_(f)));
                if (f >= 1.0D) {
                    contact(u);
                }
            }
            case GRIND -> {
                carry(u);
                hold(u.target, u.home.m_82549_(u.dir.m_82490_(1.6D)));
                grind(u);
                if (u.t >= GRIND) {
                    thrust(u);
                }
            }
            case AWAY -> {
                Vec3 was = u.at;
                u.at = u.at.m_82549_(u.dir.m_82490_(AWAY_SPEED)).m_82520_(0.0D, 0.25D, 0.0D);
                if (u.t % 2 == 0) {
                    NinjaNet.airSlice(u.level, AirSliceClient.BLUE_LINE, was.m_82520_(0.0D, 1.0D, 0.0D), u.at.m_82520_(0.0D, 1.0D, 0.0D), 24);
                }
                hold(u.target, u.at);
                u.level.m_8767_(BLUE, u.at.f_82479_, u.at.f_82480_ + 1.0D, u.at.f_82481_, 12, 0.6D, 0.6D, 0.6D, 0.0D);
                if (u.t >= AWAY) {
                    blow(u);
                }
            }
            case DOME -> {
                return domeTick(u);
            }
            default -> {
            }
        }
        return false;
    }

    /** Keeps the forming ball's centre at your stomach; its position is the bottom of the ball. */
    private static void carry(Ult u) {
        double front = u.phase == Phase.GRIND ? BALL_HIT_FRONT : BALL_FRONT;
        Vec3 centre = u.home.m_82549_(u.dir.m_82490_(front)).m_82520_(0.0D, BALL_HEIGHT + (u.phase == Phase.GRIND ? 0.35D : 0.0D), 0.0D);
        double lift = u.ball.m_20186_() - u.holder.m_20186_();
        u.holder.m_6021_(centre.f_82479_, centre.f_82480_ - u.ball.m_20206_() * 0.5D - lift, centre.f_82481_);
        u.holder.m_20334_(0.0D, 0.0D, 0.0D);
    }

    private static void next(Ult u, Phase phase) {
        u.phase = phase;
        u.t = 0;
    }

    /** The middle kunai touches them: you're there, and they're kicked after the others. False if there's no room. */
    private static boolean flashKick(Ult u) {
        ServerPlayer p = u.p;
        LivingEntity t = u.target;
        AbstractArrow first = u.kunai.remove(0);
        first.m_146870_();
        flash(u, p.m_20182_());
        Vec3 was = p.m_20182_();
        NinjaNet.yellowAfterimage(p);
        if (!NinjaCombat.appearBeside(p, t, false, false)) {
            return false;
        }
        flash(u, p.m_20182_());
        NinjaNet.airSlice(u.level, AirSliceClient.LINE, was.m_82520_(0.0D, 1.1D, 0.0D), p.m_20182_().m_82520_(0.0D, 1.1D, 0.0D), 30);
        NinjaNet.airSlice(u.level, AirSliceClient.HIT, t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.6D, 0.0D), new Vec3(2.5D, 0.0D, 0.0D), 7);
        NinjaCombat.sound(t, NinjaCombat.PUNCH_HEAVY, 2.0F, 0.8F);
        Vec3 d = t.m_20182_().m_82546_(p.m_20182_());
        Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
        u.dir = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
        u.side = new Vec3(-u.dir.f_82481_, 0.0D, u.dir.f_82479_);
        u.home = p.m_20182_();
        u.at = t.m_20182_();
        NinjaCombat.animate(p, "narutomod:side_kick", 1.0F);
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(t, KICK_DAMAGE));
        // Forming in front of you, not on the hand: on the hand ShinobiCraft keeps forcing your arm out.
        u.holder = new HolderBat(u.level);
        u.holder.m_21557_(true);
        u.holder.m_6842_(true);
        u.holder.m_20242_(true);
        u.holder.m_20331_(true);
        u.holder.m_20225_(true);
        Vec3 spot = u.home.m_82549_(u.dir.m_82490_(BALL_FRONT)).m_82520_(0.0D, BALL_HEIGHT, 0.0D);
        u.holder.m_6021_(spot.f_82479_, spot.f_82480_, spot.f_82481_);
        u.level.m_7967_(u.holder);
        u.ball = new UltRasengan(u.holder, BALL_SCALE);
        u.level.m_7967_(u.ball);
        next(u, Phase.FLY);
        return true;
    }

    /** Where kunai i flies round the target: spread over a sphere round them (golden-angle spiral), slowly turning. */
    private static Vec3 ringPoint(Ult u, int i) {
        int n = Math.max(1, u.kunai.size());
        double y = n == 1 ? 0.0D : 1.0D - 2.0D * (i + 0.5D) / n;
        double r = Math.sqrt(Math.max(0.0D, 1.0D - y * y));
        double a = i * 2.39996323D + u.t * 0.05D;
        return u.at.m_82520_(Math.cos(a) * r * AROUND, 1.0D + y * AROUND * 0.8D, Math.sin(a) * r * AROUND);
    }

    private static void ring(Ult u) {
        for (int i = 0; i < u.kunai.size(); i++) {
            AbstractArrow k = u.kunai.get(i);
            Vec3 to = ringPoint(u, i).m_82546_(k.m_20182_());
            double speed = Math.min(3.5D, to.m_82553_() * 0.6D);
            Vec3 v = to.m_82556_() < 1.0E-4D ? u.dir.m_82490_(0.1D) : to.m_82541_().m_82490_(speed);
            k.m_20256_(v);
            k.f_19864_ = true;
        }
    }

    /**
     * The clone flashes to the next kunai and hits from that side: a streak of light from where it was, a burst on
     * them, a heavy punch sound, a knock off their line that springs back; the last two in slow motion.
     */
    private static void strike(Ult u, int n) {
        // Across them each time (opposite kunai), so the hits come from all sides.
        // Hopping across the sphere: a step coprime with the count, so it visits every kunai, far side each time.
        int count = Math.max(1, u.kunai.size());
        int step = count / 2 + 1;
        while (gcd(step, count) != 1) {
            step++;
        }
        Vec3 at = ringPoint(u, (n * step) % count);
        flash(u, at);
        Vec3 from = u.lastFlash != null ? u.lastFlash : u.at;
        NinjaNet.airSlice(u.level, AirSliceClient.LINE, from.m_82520_(0.0D, 1.1D, 0.0D), at.m_82520_(0.0D, 1.1D, 0.0D), n > 12 ? 14 : 22);
        u.lastFlash = at;
        u.clonePos = at;
        place(u, at);
        NinjaCombat.animate(u.clone, PUNCHES[n % PUNCHES.length], 1.6F);
        LivingEntity t = u.target;
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(t, STRIKE_DAMAGE));
        Vec3 chest = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.6D, 0.0D);
        NinjaNet.airSlice(u.level, AirSliceClient.HIT, chest, new Vec3(n >= STRIKE_AT.length - 1 ? 3.2D : n > 12 ? 1.6D : 2.2D, 0.0D, 0.0D), 6);
        Vec3 push = chest.m_82546_(at.m_82520_(0.0D, 1.0D, 0.0D));
        push = push.m_82556_() < 1.0E-4D ? u.dir : push.m_82541_();
        u.jolt = push.m_82490_(n > 12 ? JOLT * 0.5D : JOLT);
        NinjaCombat.sound(t, n % 4 == 0 ? NinjaCombat.PUNCH_HEAVY : NinjaCombat.PUNCH, 1.6F, 0.8F + Math.min(0.6F, n * 0.02F));
        u.level.m_8767_(ParticleTypes.f_123797_, chest.f_82479_, chest.f_82480_, chest.f_82481_, 10, 0.3D, 0.3D, 0.3D, 0.4D);
        NinjaNet.shake(t, 1.2F);
        NinjaNet.shake(u.p, 0.5F);
        if (n == STRIKE_AT.length - 4) {
            NinjaNet.slowMo(u.p, 10);
            if (t instanceof ServerPlayer tp) {
                NinjaNet.slowMo(tp, 10);
            }
        }
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    /** Chakra drawn into your forming Rasengan while the clone works: blue sparks spiralling in. */
    private static void gather(Ult u) {
        if (u.ball == null) {
            return;
        }
        Vec3 c = u.home.m_82549_(u.dir.m_82490_(BALL_FRONT)).m_82520_(0.0D, BALL_HEIGHT, 0.0D);
        for (int i = 0; i < 4; i++) {
            double a = u.level.f_46441_.m_188500_() * Math.PI * 2.0D;
            double y = (u.level.f_46441_.m_188500_() - 0.5D) * 2.0D;
            Vec3 out = new Vec3(Math.cos(a) * 2.5D, y, Math.sin(a) * 2.5D);
            Vec3 at = c.m_82549_(out);
            Vec3 in = out.m_82490_(-1.0D).m_82541_();
            u.level.m_8767_(ParticleTypes.f_123810_, at.f_82479_, at.f_82480_, at.f_82481_, 0, in.f_82479_, in.f_82480_, in.f_82481_, 0.18D);
        }
    }

    private static void place(Ult u, Vec3 at) {
        u.clone.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        Vec3 d = u.at.m_82546_(at);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.f_82479_, d.f_82481_));
        u.clone.m_146922_(yaw);
        u.clone.m_5616_(yaw);
    }

    /** From the far side, the clone sends them back the way they came, at you. */
    private static void kickBack(Ult u) {
        Vec3 at = u.at.m_82549_(u.dir.m_82490_(1.6D));
        flash(u, at);
        u.clonePos = null;
        place(u, at);
        NinjaCombat.animate(u.clone, "spinning_back_kick", 1.2F);
        Vec3 from = u.lastFlash != null ? u.lastFlash : u.at;
        NinjaNet.airSlice(u.level, AirSliceClient.LINE, from.m_82520_(0.0D, 1.1D, 0.0D), at.m_82520_(0.0D, 1.1D, 0.0D), 22);
        NinjaNet.airSlice(u.level, AirSliceClient.HIT, u.target.m_20182_().m_82520_(0.0D, u.target.m_20206_() * 0.6D, 0.0D),
                new Vec3(3.5D, 0.0D, 0.0D), 8);
        NinjaCombat.sound(u.target, NinjaCombat.PUNCH_HEAVY, 2.0F, 0.6F);
        NinjaNet.shake(u.target, 2.0F);
        u.from = u.at.m_82549_(u.jolt);
        u.jolt = Vec3.f_82478_;
        next(u, Phase.BACK);
    }

    /** They arrive: the Rasengan goes in, and everything holds for a moment while it grinds. */
    private static void contact(Ult u) {
        ServerPlayer p = u.p;
        NinjaCombat.animate(p, "ninjatools:rasengan_thrust", 0.6F);
        NinjaCombat.holdPose(u.target, "ninjatools:gut_punched");
        NinjaNet.slowMo(p, GRIND);
        NinjaNet.superFx(p, 0, GRIND);
        if (u.target instanceof ServerPlayer tp) {
            NinjaNet.slowMo(tp, GRIND);
            NinjaNet.superFx(tp, 0, GRIND);
        }
        Vec3 hitAt = u.home.m_82549_(u.dir.m_82490_(BALL_HIT_FRONT)).m_82520_(0.0D, BALL_HEIGHT + 0.35D, 0.0D);
        NinjaNet.airSlice(u.level, AirSliceClient.HIT, hitAt, new Vec3(5.0D, 1.0D, 0.0D), 12);
        NinjaNet.shake(p, 3.0F);
        Vec3 at = u.target.m_20182_();
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 1.6F);
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_12313_, SoundSource.PLAYERS, 2.0F, 0.6F);
        sc(u, at, "rasengan_during", 2.0F, 1.0F);
        next(u, Phase.GRIND);
    }

    /** One of ShinobiCraft's own sounds, by name. */
    private static void sc(Ult u, Vec3 at, String name, float volume, float pitch) {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("narutomod", name));
        if (sound != null) {
            u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, sound, SoundSource.PLAYERS, volume, pitch);
        }
    }

    /** Sparks and wind tearing out of the point of contact. */
    private static void grind(Ult u) {
        Vec3 c = u.home.m_82549_(u.dir.m_82490_(BALL_HIT_FRONT)).m_82520_(0.0D, BALL_HEIGHT + 0.35D, 0.0D);
        Vec3 side = u.side;
        for (int i = 0; i < 10; i++) {
            double a = u.level.f_46441_.m_188500_() * Math.PI * 2.0D;
            Vec3 ray = side.m_82490_(Math.cos(a)).m_82520_(0.0D, Math.sin(a), 0.0D);
            u.level.m_8767_(ParticleTypes.f_123810_, c.f_82479_, c.f_82480_, c.f_82481_, 0, ray.f_82479_, ray.f_82480_, ray.f_82481_, 0.8D);
        }
        u.level.m_8767_(BLUE, c.f_82479_, c.f_82480_, c.f_82481_, 16, 0.5D, 0.5D, 0.5D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_123797_, c.f_82479_, c.f_82480_, c.f_82481_, 8, 0.2D, 0.2D, 0.2D, 0.6D);
        double r = 1.0D + u.t * 0.7D;
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI / 10.0D;
            Vec3 ring = side.m_82490_(Math.cos(a) * r).m_82520_(0.0D, Math.sin(a) * r, 0.0D);
            u.level.m_8767_(ParticleTypes.f_123796_, c.f_82479_ + ring.f_82479_, c.f_82480_ + ring.f_82480_, c.f_82481_ + ring.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.02D);
        }
        if (u.t % 3 == 0) {
            u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12314_, SoundSource.PLAYERS, 1.2F, 0.7F + u.t * 0.05F);
            NinjaNet.airSlice(u.level, AirSliceClient.HIT, c, new Vec3(3.0D + u.t * 0.25D, 1.0D, 0.0D), 6);
        }
    }

    private static void thrust(Ult u) {
        ServerPlayer p = u.p;
        LivingEntity t = u.target;
        Vec3 c = t.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 0.8F);
        if (u.ball != null) {
            u.ball.m_146870_();
            u.ball = null;
        }
        if (u.holder != null) {
            u.holder.m_146870_();
            u.holder = null;
        }
        if (u.clone != null) {
            u.level.m_8767_(ParticleTypes.f_123759_, u.clone.m_20185_(), u.clone.m_20186_() + 1.0D, u.clone.m_20189_(), 20, 0.3D, 0.6D, 0.3D, 0.03D);
            u.clone.m_146870_();
            u.clone = null;
        }
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(t, RASENGAN_DAMAGE));
        // The held gut_punched pose never ended on its own (the dummy stayed bent over after the blast).
        unpose(t);
        u.at = t.m_20182_();
        NinjaNet.shake(p, 2.5F);
        next(u, Phase.AWAY);
        LOG.info("Rasengan landed on {}", t.m_7755_().getString());
    }

    /** Where they've been carried to, the Rasengan goes off: a dome of it, on a crater. */
    private static void blow(Ult u) {
        u.centre = u.at;
        Vec3 c = u.centre;
        for (ServerPlayer viewer : u.level.m_6907_()) {
            if (viewer.m_20182_().m_82554_(c) < FELT) {
                NinjaNet.slowMo(viewer, 0);
                NinjaNet.shake(viewer, 4.0F);
                if (viewer.m_20182_().m_82554_(c) < 160.0D) {
                    NinjaNet.superFx(viewer, 2, 14);
                }
                NinjaNet.orb(viewer, c, ORB_RADIUS, DOME_LIFE, OrbClient.BLUE);
            }
        }
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 30.0F, 0.4F);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 30.0F, 0.6F);
        new EventSphericalExplosion(Craters.on(u.level), u.p, (int) c.f_82479_, (int) c.f_82480_, (int) c.f_82481_, CRATER, 0L, 0.0F);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82400_(CRATER))) {
            double d = e.m_20182_().m_82554_(c);
            if (e != u.p && e.m_6084_() && d <= CRATER) {
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, (float) (BLAST_DAMAGE * (1.0D - d / CRATER * 0.7D))));
            }
        }
        next(u, Phase.DOME);
    }

    private static boolean domeTick(Ult u) {
        Vec3 c = u.centre;
        double r = ORB_RADIUS * Math.min(1.0D, (double) u.t / 14.0D);
        for (ServerPlayer viewer : u.level.m_6907_()) {
            if (viewer.m_20182_().m_82554_(c) < FELT) {
                u.level.m_8624_(viewer, ParticleTypes.f_123796_, true, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 60, r * 0.7D, 1.0D, r * 0.7D, 0.3D);
            }
        }
        return u.t >= DOME_LIFE;
    }

    private static void unpose(LivingEntity e) {
        try {
            if (net.narutomod.CustomAnimations.isPlaying(e, "ninjatools:gut_punched")) {
                net.narutomod.CustomAnimations.stopAnimation(e);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
    }

    private static void clear(Ult u) {
        unpose(u.target);
        for (AbstractArrow k : u.kunai) {
            k.m_146870_();
        }
        if (u.clone != null) {
            u.clone.m_146870_();
        }
        if (u.ball != null) {
            u.ball.m_146870_();
        }
        if (u.holder != null) {
            u.holder.m_146870_();
        }
    }
}
