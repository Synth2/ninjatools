package net.homer.ninjatools;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityRasengan;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The (base) Flying Thunder God Rasengan, after the user's gif (Minato vs Obito, ~/Downloads/flyingthunderrasengan.gif):
 * 1. HOVER: you appear above and behind them, upside down, Rasengan pointed down at their back (pose ftg_handstand,
 *    flipped on screen by FtgClient FLIP); a beat of slow motion for both.
 * 2. SLAM: a flash and you drive them down: if they're in the air they're slammed to the ground, you riding on top.
 * 3. GRIND: they lie face-down (FtgClient LIE) and the Rasengan grinds them into the ground: ground cracks spreading
 *    (AirSliceClient.CRACK), rock debris flying up (block particles of the ground), the ball swelling, the shake building.
 *    Cracks and debris are only visual: no block is broken.
 * 4. RELEASE: a big blue blast and the yellow flash; you hop off, they get a ground bounce so the combo goes on.
 * The damage is ShinobiCraft's own Rasengan hit (its push, which throws grounded targets UP, is cancelled). The real ball
 * goes away on that hit, so an UltRasengan (can't hit, never deleted) stays in your hand through the grind.
 * Logged as "[ninjatools/hiraishin]".
 *
 * SRG names: m_20242_ setNoGravity, f_8906_ connection, m_9774_ teleport, m_20256_ setDeltaMovement, f_19864_ hurtMarked,
 * m_183634_ resetFallDistance, m_20096_ onGround, m_20191_ getBoundingBox, m_20205_ getBbWidth, m_20206_ getBbHeight,
 * m_7967_ addFreshEntity, m_146870_ discard, m_8055_ getBlockState, m_274561_ BlockPos.containing, m_6034_ setPos.
 */
final class FtgRasengan {
    private static final Logger LOG = LogManager.getLogger("ninjatools/hiraishin");
    private static final int HOVER = 6;
    private static final int SLAM_MAX = 10;
    private static final double SLAM_SPEED = 1.6D;
    private static final int GRIND = 12;
    private static final int PULSE = 3;
    static final String POSE = "ninjatools:ftg_handstand";
    /** Crack star lengths and the release blast's radius (user picked the preview 2026-11-14: small, not screen-filling). */
    private static final double CRACK_CONTACT = 1.2D;
    private static final double CRACK_RELEASE = 2.2D;
    private static final float BLAST = 3.0F;
    /** The pose's right hand from the feet (also FtgClient's ball fix). */
    static final double HAND_UP = 2.03D;
    static final double HAND_RIGHT = 0.33D;

    private static final class Strike {
        final ServerPlayer p;
        final LivingEntity t;
        final EntityRasengan.EC real;
        final Vec3 f;
        final float yaw;
        final float scale;
        final double radius;
        final long start;
        long contact = -1L;
        UltRasengan ball;

        Strike(ServerPlayer p, LivingEntity t, EntityRasengan.EC real, Vec3 f, float scale, double radius, long start) {
            this.p = p;
            this.t = t;
            this.real = real;
            this.f = f;
            this.yaw = (float) Math.toDegrees(Math.atan2(-f.f_82479_, f.f_82481_));
            this.scale = scale;
            this.radius = radius;
            this.start = start;
        }
    }

    private static final Map<ServerPlayer, Strike> ACTIVE = new HashMap<>();

    private FtgRasengan() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(FtgRasengan::onServerTick);
    }

    static boolean busy(ServerPlayer p) {
        return ACTIVE.containsKey(p);
    }

    static void start(ServerPlayer p, EntityRasengan.EC real, LivingEntity t) {
        if (ACTIVE.containsKey(p)) {
            return;
        }
        Vec3 look = t.m_20154_();
        Vec3 f = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        if (f.m_165925_() < 1.0E-4D) {
            f = NinjaCombat.flatDir(p, t);
        }
        f = f.m_82541_();
        float scale = 1.0F;
        try {
            scale = Math.max(0.6F, real.getEntityScale());
        } catch (RuntimeException ignored) {
            // keep 1
        }
        double radius = Math.max(0.3D, Math.min(1.5D, real.m_20205_() * 0.5D));
        ServerLevel level = (ServerLevel) p.m_9236_();
        Strike s = new Strike(p, t, real, f, scale, radius, level.m_46467_());
        ACTIVE.put(p, s);
        p.m_20242_(true);
        place(s, standingBack(s));
        NinjaCombat.holdPose(p, POSE);
        fx(level, FtgClient.FLIP, p, s.f, HOVER + SLAM_MAX + GRIND + 2);
        NinjaNet.slowMo(p, HOVER);
        if (t instanceof ServerPlayer tp) {
            NinjaNet.slowMo(tp, HOVER);
        }
        hold(t);
        NinjaCombat.markTarget(t, p);
        LOG.info("FTG Rasengan: {} above {} (ball r {})", p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.2f", radius));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) {
            return;
        }
        Iterator<Strike> it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Strike s = it.next();
            if (!s.p.m_6084_() || !s.t.m_6084_() || s.t.m_213877_() || s.p.m_9236_() != s.t.m_9236_()) {
                end(s, "interrupted");
                it.remove();
                continue;
            }
            if (tick(s)) {
                it.remove();
            }
        }
    }

    /** One server tick of a strike; true when it's over. */
    private static boolean tick(Strike s) {
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        long now = level.m_46467_();
        long age = now - s.start;
        if (s.contact < 0L) {
            if (age >= HOVER) {
                if (age == HOVER) {
                    Hiraishin.flash(level, s.p.m_20182_());
                    NinjaCombat.scSound(s.p, "swoosh", SoundEvents.f_12317_, 1.0F, 1.2F);
                }
                if (s.t.m_20096_() || age >= HOVER + SLAM_MAX) {
                    contact(s, level, now);
                    return false;
                }
                // Slammed down, you riding on top.
                s.t.m_20256_(new Vec3(0.0D, -SLAM_SPEED, 0.0D));
                s.t.f_19864_ = true;
                s.t.m_183634_();
            } else {
                hold(s.t);
            }
            place(s, standingBack(s));
            return false;
        }
        long g = now - s.contact;
        hold(s.t);
        place(s, lyingBack(s));
        if (g < GRIND) {
            if (g > 0 && g % PULSE == 0) {
                int k = (int) (g / PULSE);
                if (s.ball != null) {
                    try {
                        s.ball.setEntityScale(s.scale * (1.0F + 0.12F * k));
                    } catch (RuntimeException ignored) {
                        // keep its size
                    }
                }
                Vec3 ground = ground(s, level);
                debris(level, ground, 8 + 4 * k, 0.3D + 0.06D * k);
                NinjaCombat.scSound(level, ground, "rasengan_during", SoundEvents.f_11913_, 1.3F, 0.95F + 0.08F * k);
                NinjaNet.shake(s.p, 0.6F + 0.25F * k);
                NinjaNet.shake(s.t, 1.2F + 0.35F * k);
            }
            return false;
        }
        release(s, level);
        return true;
    }

    /** The Rasengan reaches their back on the ground: ShinobiCraft's hit, its push cancelled, our ball, them lying. */
    private static void contact(Strike s, ServerLevel level, long now) {
        s.contact = now;
        hold(s.t);
        place(s, lyingBack(s));
        Vec3 hand = lyingBack(s).m_82520_(0.0D, s.radius, 0.0D);
        s.real.m_6034_(hand.f_82479_, hand.f_82480_, hand.f_82481_);
        s.t.f_19802_ = 0;
        Hiraishin.markFtgStrike(s.t, now);
        double y0 = s.t.m_20186_();
        s.real.m_7334_(s.t);
        // ShinobiCraft's pushEntity throws anyone on the ground UP: cancelled before their own tick moves them.
        hold(s.t);
        s.ball = new UltRasengan(s.p, s.scale).grown();
        level.m_7967_(s.ball);
        fx(level, FtgClient.LIE, s.t, s.f, GRIND + 1);
        Vec3 ground = ground(s, level);
        // Cracks: one small sharp star under them (user: the big stacked ones looked like black tentacles).
        NinjaNet.airSlice(level, AirSliceClient.CRACK, ground, new Vec3(CRACK_CONTACT, 0.0D, 0.0D), 50);
        debris(level, ground, 20, 0.4D);
        Vec3 at = s.t.m_20182_().m_82520_(0.0D, 0.4D, 0.0D);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < 160.0D) {
                NinjaNet.orb(o, at, 1.6F, 6, OrbClient.BLUE);
            }
        }
        NinjaCombat.scSound(level, at, "rasengan_during", SoundEvents.f_11913_, 2.0F, 1.0F);
        NinjaNet.shake(s.p, 1.0F);
        NinjaNet.shake(s.t, 2.0F);
        LOG.info("FTG Rasengan contact on {} after {}t (target y {} -> {})", s.t.m_7755_().getString(), now - s.start,
                String.format("%.2f", y0), String.format("%.2f", s.t.m_20186_()));
    }

    private static void release(Strike s, ServerLevel level) {
        Vec3 ground = ground(s, level);
        Vec3 at = s.t.m_20182_().m_82520_(0.0D, 0.5D, 0.0D);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < 160.0D) {
                NinjaNet.orb(o, at, BLAST, 10, OrbClient.BLUE);
            }
        }
        Hiraishin.flash(level, s.t.m_20182_());
        NinjaNet.airSlice(level, AirSliceClient.CRACK, ground, new Vec3(CRACK_RELEASE, 0.0D, 0.0D), 60);
        debris(level, ground, 45, 0.6D);
        level.m_8767_(ParticleTypes.f_123813_, at.f_82479_, at.f_82480_, at.f_82481_, 3, 0.3D, 0.2D, 0.3D, 0.0D);
        NinjaCombat.scSound(level, at, "windblast", SoundEvents.f_11913_, 3.0F, 0.8F);
        NinjaCombat.scSound(level, at, "rasengan_during", SoundEvents.f_11913_, 2.0F, 0.75F);
        NinjaNet.shake(s.p, 1.8F);
        NinjaNet.shake(s.t, 2.6F);
        end(s, "released");
        // You hop off; they bounce up off the crater so the combo goes on.
        s.p.m_20256_(new Vec3(-s.f.f_82479_ * 0.25D, 0.45D, -s.f.f_82481_ * 0.25D));
        s.p.f_19864_ = true;
        NinjaCombat.groundBounce(s.p, s.t);
    }

    private static void end(Strike s, String why) {
        if (s.ball != null) {
            s.ball.m_146870_();
        }
        s.p.m_20242_(false);
        s.p.m_183634_();
        NinjaCombat.stopPoseOf(s.p, POSE);
        LOG.info("FTG Rasengan {}: {}", why, s.t.m_7755_().getString());
    }

    /**
     * While they're still standing: just above their head and a little behind, so the ball can't touch them yet
     * (ShinobiCraft hits on touch: it fired during the hover, its thrust animation replaced your pose; user screenshot
     * 2026-11-14). It reaches their back at the slam.
     */
    private static Vec3 standingBack(Strike s) {
        return s.t.m_20182_().m_82546_(s.f.m_82490_(0.3D)).m_82520_(0.0D, s.t.m_20206_() + 0.25D, 0.0D);
    }

    /** Their back while lying face-down (FtgClient LIE: the model lies along f, its middle near their position). */
    private static Vec3 lyingBack(Strike s) {
        return s.t.m_20182_().m_82549_(s.f.m_82490_(0.2D)).m_82520_(0.0D, 0.32D, 0.0D);
    }

    /** You, upside down, placed so the Rasengan in your hand presses on `back` (camera locked facing f). */
    private static void place(Strike s, Vec3 back) {
        Vec3 hand = back.m_82520_(0.0D, s.radius * 2.0D, 0.0D);
        Vec3 right = new Vec3(-s.f.f_82481_, 0.0D, s.f.f_82479_);
        Vec3 feet = hand.m_82520_(0.0D, HAND_UP, 0.0D).m_82549_(right.m_82490_(HAND_RIGHT));
        s.p.f_8906_.m_9774_(feet.f_82479_, feet.f_82480_, feet.f_82481_, s.yaw, s.p.m_146909_());
        s.p.m_20256_(Vec3.f_82478_);
        s.p.m_183634_();
        // ShinobiCraft keeps a held Rasengan at the hand of the UNflipped model (above you): put it at the flipped hand,
        // between it and their back. Runs after the entities' own tick, so this is where it's seen.
        Vec3 ballAt = hand.m_82520_(0.0D, -s.radius, 0.0D);
        EntityRasengan.EC shown = s.ball != null ? s.ball : s.real;
        if (shown != null && shown.m_6084_()) {
            shown.m_6034_(ballAt.f_82479_, ballAt.f_82480_, ballAt.f_82481_);
        }
    }

    private static void hold(LivingEntity t) {
        t.m_20256_(Vec3.f_82478_);
        t.f_19864_ = true;
        t.m_183634_();
    }

    private static Vec3 ground(Strike s, ServerLevel level) {
        return new Vec3(s.t.m_20185_(), NinjaCombat.groundUnderPublic(level, s.t.m_20182_().m_82520_(0.0D, 0.5D, 0.0D)), s.t.m_20189_());
    }

    /** Rock shards of the ground block flying up (only particles: nothing is broken). */
    private static void debris(ServerLevel level, Vec3 ground, int count, double speed) {
        BlockState state = level.m_8055_(BlockPos.m_274561_(ground.f_82479_, ground.f_82480_ - 0.5D, ground.f_82481_));
        if (state.m_60795_()) {
            return;
        }
        level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, state), ground.f_82479_, ground.f_82480_ + 0.1D,
                ground.f_82481_, count, 0.9D, 0.1D, 0.9D, speed);
    }

    /** FtgClient LIE/FLIP on an entity for everyone nearby: x0 = entity id, y0/z0 = the direction f. */
    static void fx(ServerLevel level, int kind, LivingEntity e, Vec3 f, int ticks) {
        Vec3 a = new Vec3(e.m_19879_(), f.f_82479_, f.f_82481_);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(e.m_20182_()) < 160.0D) {
                NinjaNet.ftg(o, kind, a, Vec3.f_82478_, ticks);
            }
        }
    }
}
