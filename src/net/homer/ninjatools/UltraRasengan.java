package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Six Paths Ultra-Big Ball Rasengan, Naruto's answer to Indra's Arrow: the Super key in Six Paths Mode. Kurama's
 * chakra arms (ChakraArmsClient) hold up ShinobiCraft's own Rasengan grown to SCALE. A Rasengan sits at its owner's
 * hand, so its owner is an invisible armor stand floating above you, which is moved to throw it. Then the same impact
 * as Indra's Arrow: ShinobiCraft's spherical explosion (CRATER), senjutsu damage falling off over it, a flash for
 * everyone near.
 *
 * Valley of the End: if it meets an Indra's Arrow in flight (within CLASH_RANGE), both stop and clash for CLASH_TICKS;
 * both players mash M1 (NinjaNet.struggle turns their clicks into mashes). Then both jutsus go up together in one
 * explosion bigger than either (CLASH_CRATER), on the clash point: the loser takes all of it, the winner
 * WINNER_SHARE. /valleytest arms a solo test: your next thrown Ultra-Big Ball Rasengan is met by an Indra's Arrow
 * from TEST_DISTANCE ahead, whose side mashes on its own every TEST_MASH_EVERY ticks.
 * Logged as "[ninjatools/ultrarasengan]".
 *
 * SRG names: f_20529_ EntityType.ARMOR_STAND, m_20615_ create, m_6842_ setInvisible, m_20242_ setNoGravity, m_20331_
 * setInvulnerable, m_20225_ setSilent, m_6021_ teleportTo, m_146922_ setYRot, f_20883_ yBodyRot, m_19879_ getId,
 * m_7967_ addFreshEntity, m_146870_ discard, m_213877_ isRemoved, m_45547_ clip, m_45933_ getEntities, m_255391_
 * explode, m_8624_ sendParticles(player, force), m_6907_ players, m_6263_ playSound.
 */
final class UltraRasengan {
    private static final float SCALE = 20.0F;
    private static final int CHARGE = 50;
    private static final double RISE = 9.0D;
    private static final double SPEED = 2.0D;
    private static final int FLIGHT = 60;
    private static final double HIT_RADIUS = 7.0D;
    private static final int IMPACT = 40;
    private static final int CRATER = 80;
    private static final float ORB_RADIUS = 86.0F;
    private static final int ORB_LIFE = 70;
    private static final float CENTER_DAMAGE = 200.0F;
    private static final float EDGE_DAMAGE = 40.0F;
    private static final float CENTER_BLAST = 14.0F;
    private static final long COOLDOWN = 1200L;
    private static final double FELT = 250.0D;
    private static final double CLASH_RANGE = 14.0D;
    private static final int CLASH_TICKS = 80;
    private static final int CLASH_CRATER = 120;
    private static final float CLASH_ORB_RADIUS = 128.0F;
    private static final int CLASH_ORB_LIFE = 90;
    private static final float CLASH_CENTER_DAMAGE = 300.0F;
    private static final float CLASH_EDGE_DAMAGE = 60.0F;
    private static final float WINNER_SHARE = 0.25F;
    private static final int CLASH_BLAST = 50;
    private static final double CLASH_FELT = 350.0D;
    private static final double TEST_DISTANCE = 90.0D;
    private static final int TEST_MASH_EVERY = 4;
    private static final int BLUE = 0x6FD0FF;
    private static final int WHITE = 0xFFFFFF;
    private static final int GOLD = 0xFFC030;
    private static final ParticleOptions BLUE_DUST = new DustParticleOptions(new Vector3f(0.45F, 0.8F, 1.0F), 4.0F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/ultrarasengan");

    private static final class Ball {
        final ServerPlayer p;
        final ArmorStand holder;
        final EntityRasengan.EC ball;
        int age;
        Vec3 dir;
        int flight;
        boolean held;
        Vec3 last;
        Vec3 impact;
        int impactAge;
        /** The Six Paths Ultra-Big Ball Rasenshuriken (no SC Rasengan: drawn by RasenshurikenClient at the holder). */
        boolean shuriken;
        final int id = NEXT_ID++;

        Ball(ServerPlayer p, ArmorStand holder, EntityRasengan.EC ball) {
            this.p = p;
            this.holder = holder;
            this.ball = ball;
            last = ball != null ? ball.m_20182_() : holder.m_20182_();
        }
    }

    private static final class Clash {
        final Ball ball;
        final IndraArrow.Shot arrow;
        final Vec3 point;
        int ticks;
        int mashBall;
        int mashArrow;
        long lastBall = -1L;
        long lastArrow = -1L;

        Clash(Ball ball, IndraArrow.Shot arrow, Vec3 point) {
            this.ball = ball;
            this.arrow = arrow;
            this.point = point;
        }
    }

    /** The clash's own explosion, over CLASH_BLAST ticks. */
    private static final class Blast {
        final ServerPlayer winner;
        final ServerPlayer loser;
        final Vec3 at;
        final int arrowColour;
        int age;

        Blast(ServerPlayer winner, ServerPlayer loser, Vec3 at, int arrowColour) {
            this.winner = winner;
            this.loser = loser;
            this.at = at;
            this.arrowColour = arrowColour;
        }
    }

    private static final List<Ball> BALLS = new ArrayList<>();
    private static int NEXT_ID = 1;
    /** The Rasenshuriken: held this high, forming this long, this big (RasenshurikenClient size), its own cooldown. */
    private static final double SHURIKEN_RISE = 13.0D;
    private static final int SHURIKEN_CHARGE = 70;
    private static final float SHURIKEN_SIZE = 7.0F;
    private static final double SHURIKEN_HIT = 10.0D;
    private static final Map<ServerPlayer, Long> SHURIKEN_READY = new WeakHashMap<>();
    /** The drawn Ultra-Big Ball's radius, and the nine Tailed Beast Bombs' blasts round its impact. */
    private static final float BALL_RADIUS = 6.0F;
    private static final double BOMB_RING = 22.0D;
    private static final float BOMB_ORB = 16.0F;
    private static final List<Clash> CLASHES = new ArrayList<>();
    private static final List<Blast> BLASTS = new ArrayList<>();
    private static final Set<ServerPlayer> TEST_ARMED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    private static final Random RANDOM = new Random();

    private UltraRasengan() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
        SHURIKEN_READY.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(UltraRasengan::onServerTick);
    }

    /** /valleytest: the next Ultra-Big Ball Rasengan this player throws meets an Indra's Arrow. */
    static String armTest(ServerPlayer p) {
        TEST_ARMED.add(p);
        return "Valley of the End test armed: in Six Paths Mode, throw a Six Paths: Ultra-Big Ball Rasenshuriken (pick it in Ultimates > Naruto, Super key).";
    }

    static boolean available(ServerPlayer p) {
        return SixPaths.cloak(p);
    }

    static void key(ServerPlayer p) {
        for (Ball b : BALLS) {
            if (b.p == p) {
                return;
            }
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Ultra-Big Ball Rasengan: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        ArmorStand holder = EntityType.f_20529_.m_20615_(level);
        if (holder == null) {
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Ultra-Big Rasengan", COOLDOWN);
        holder.m_6842_(true);
        holder.m_20242_(true);
        holder.m_20331_(true);
        holder.m_20225_(true);
        Vec3 at = holdPos(p);
        holder.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        level.m_7967_(holder);
        // Drawn by UltraBallClient (giant Parent-and-Child-style ball, nine Tailed Beast Bombs circling it), centred on the holder.
        BALLS.add(new Ball(p, holder, null));
        NinjaNet.chakraArms(p, new int[] {holder.m_19879_(), holder.m_19879_()}, CHARGE + 8, 8, 1.1F);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("ULTRA-BIG BALL RASENGAN")
                .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        LOG.info("Ultra-Big Ball Rasengan: {} forms it", p.m_7755_().getString());
    }

    /** Six Paths: Ultra-Big Ball Rasenshuriken (Ultimates.ULTRA_RASENSHURIKEN): formed from a Rasengan and a Truth-Seeking Ball. */
    static void keyShuriken(ServerPlayer p) {
        for (Ball b : BALLS) {
            if (b.p == p) {
                return;
            }
        }
        long now = p.m_9236_().m_46467_();
        Long ready = SHURIKEN_READY.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Ultra-Big Ball Rasenshuriken: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        ArmorStand holder = EntityType.f_20529_.m_20615_(level);
        if (holder == null) {
            return;
        }
        SHURIKEN_READY.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Ultra-Big Rasenshuriken", COOLDOWN);
        holder.m_6842_(true);
        holder.m_20242_(true);
        holder.m_20331_(true);
        holder.m_20225_(true);
        Vec3 at = holdPos(p, SHURIKEN_RISE);
        holder.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        level.m_7967_(holder);
        Ball b = new Ball(p, holder, null);
        b.shuriken = true;
        BALLS.add(b);
        NinjaNet.chakraArms(p, new int[] {holder.m_19879_(), holder.m_19879_()}, SHURIKEN_CHARGE + 8, 8, 1.1F);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 50, 10));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("ULTRA-BIG BALL RASENSHURIKEN")
                .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        LOG.info("Ultra-Big Ball Rasenshuriken: {} forms it", p.m_7755_().getString());
    }

    private static Vec3 center(Ball b) {
        return b.ball != null ? b.ball.m_20182_().m_82520_(0.0D, b.ball.m_20206_() * 0.5D, 0.0D) : b.holder.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
    }

    private static boolean gone(Ball b) {
        return b.ball != null ? b.ball.m_213877_() : b.holder.m_213877_();
    }

    private static int armTarget(Ball b) {
        return b.ball != null ? b.ball.m_19879_() : b.holder.m_19879_();
    }

    /** UltraBallClient update for everyone near. */
    private static void sendBall(Ball b, int phase, Vec3 at, float progress) {
        NinjaNet.ubbrFx((ServerLevel) b.p.m_9236_(), b.id, phase, at, progress, BALL_RADIUS, FELT);
    }

    /** RasenshurikenClient update for everyone near. */
    private static void sendShuriken(Ball b, int phase, Vec3 at, Vec3 dir, float progress) {
        NinjaNet.rasenFx((ServerLevel) b.p.m_9236_(), b.id, phase, at, dir, progress, SHURIKEN_SIZE, FELT);
    }

    private static Vec3 holdPos(ServerPlayer p) {
        return holdPos(p, RISE);
    }

    /** Above you and a little ahead. */
    private static Vec3 holdPos(ServerPlayer p, double rise) {
        double rad = Math.toRadians(p.m_146908_());
        return p.m_20182_().m_82520_(-Math.sin(rad) * 2.0D, rise, Math.cos(rad) * 2.0D);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Iterator<Clash> clashes = CLASHES.iterator();
        while (clashes.hasNext()) {
            if (clashTick(clashes.next())) {
                clashes.remove();
            }
        }
        Iterator<Blast> blasts = BLASTS.iterator();
        while (blasts.hasNext()) {
            if (blastTick(blasts.next())) {
                blasts.remove();
            }
        }
        Iterator<Ball> it = BALLS.iterator();
        while (it.hasNext()) {
            Ball b = it.next();
            b.age++;
            if (!gone(b)) {
                b.last = center(b);
            }
            boolean done;
            if (b.impact != null) {
                done = impactTick(b);
            } else if (b.dir == null) {
                done = charge(b);
            } else {
                done = false;
                if (!b.held) {
                    fly(b);
                }
            }
            if (done && b.impact == null) {
                if (b.shuriken) {
                    sendShuriken(b, RasenshurikenClient.GONE, b.last, Vec3.f_82478_, 0.0F);
                } else {
                    sendBall(b, UltraBallClient.GONE, b.last, 0.0F);
                }
            }
            if (done) {
                it.remove();
            }
        }
        startClashes();
    }

    private static void clear(Ball b) {
        if (b.ball != null) {
            b.ball.m_146870_();
        }
        b.holder.m_146870_();
    }

    /** Held up while it grows; thrown where you look once charged. True if it was broken off. */
    private static boolean charge(Ball b) {
        if (!b.p.m_6084_() || b.p.m_213877_() || gone(b) || b.p.m_9236_() != b.holder.m_9236_()) {
            clear(b);
            NinjaNet.chakraArms(b.p, new int[0], 0, 1, 0.0F);
            LOG.info("Ultra-Big Ball Rasengan: broken off");
            return true;
        }
        Vec3 at = holdPos(b.p, b.shuriken ? SHURIKEN_RISE : RISE);
        b.holder.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        b.holder.m_146922_(b.p.m_146908_());
        b.holder.f_20883_ = b.p.m_146908_();
        ServerLevel level = (ServerLevel) b.p.m_9236_();
        Vec3 c = b.last;
        int charge = b.shuriken ? SHURIKEN_CHARGE : CHARGE;
        if (b.shuriken) {
            sendShuriken(b, RasenshurikenClient.FORM, center(b), b.p.m_20154_(), Math.min(1.0F, b.age / (float) charge));
            if (b.age == (int) (charge * 0.55F)) {
                NinjaCombat.scSound(b.p, "rasenshuriken", SoundEvents.f_11705_, 4.0F, 0.6F);
            }
        } else {
            sendBall(b, UltraBallClient.HOLD, center(b), Math.min(1.0F, b.age / (float) charge));
        }
        if (b.age % 10 == 0) {
            NinjaCombat.scSound(b.p, "rasengan_during", SoundEvents.f_11705_, 3.0F, 0.5F);
            NinjaNet.shake(b.p, 0.6F + b.age / (float) charge);
        }
        if (b.age >= charge) {
            b.dir = b.p.m_20154_();
            NinjaNet.chakraArms(b.p, new int[] {armTarget(b), armTarget(b)}, 8, 1, 1.1F);
            if (b.shuriken && TEST_ARMED.remove(b.p)) {
                // Level with the ball, so it isn't fired from under the ground when you throw downward.
                Vec3 flat = new Vec3(b.dir.f_82479_, 0.0D, b.dir.f_82481_);
                flat = flat.m_82553_() < 1.0E-3D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
                Vec3 from = b.last.m_82549_(flat.m_82490_(TEST_DISTANCE));
                IndraArrow.fireTest(b.p, from, b.last.m_82546_(from).m_82541_());
            }
            NinjaCombat.scSound(b.p, "rasengan_during", SoundEvents.f_12090_, 4.0F, 0.4F);
            LOG.info("Ultra-Big Ball {}: thrown", b.shuriken ? "Rasenshuriken" : "Rasengan");
        }
        return false;
    }

    private static void fly(Ball b) {
        b.flight++;
        ServerLevel level = (ServerLevel) b.p.m_9236_();
        if (gone(b)) {
            land(b, b.last);
            return;
        }
        Vec3 from = b.last;
        Vec3 to = from.m_82549_(b.dir.m_82490_(SPEED));
        double reachAhead = b.shuriken ? SHURIKEN_SIZE * 0.6D : BALL_RADIUS;
        double hitRadius = b.shuriken ? SHURIKEN_HIT : HIT_RADIUS;
        BlockHitResult wall = level.m_45547_(new ClipContext(from, to.m_82549_(b.dir.m_82490_(reachAhead)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b.holder));
        if (wall.m_6662_() != HitResult.Type.MISS) {
            land(b, wall.m_82450_());
            return;
        }
        for (Entity e : level.m_45933_(b.holder, new AABB(to, to).m_82400_(hitRadius))) {
            if (e instanceof LivingEntity && e != b.p && e != b.ball && e.m_6084_() && e.m_20182_().m_82554_(to) <= hitRadius + 1.0D) {
                land(b, e.m_20182_());
                return;
            }
        }
        Vec3 h = b.holder.m_20182_().m_82549_(b.dir.m_82490_(SPEED));
        b.holder.m_6021_(h.f_82479_, h.f_82480_, h.f_82481_);
        if (b.shuriken) {
            sendShuriken(b, RasenshurikenClient.FLY, to, b.dir, 1.0F);
            if (b.flight % 10 == 0) {
                NinjaCombat.scSound(b.holder, "rasenshuriken", SoundEvents.f_11705_, 6.0F, 0.6F);
            }
        } else {
            sendBall(b, UltraBallClient.FLY, to, 1.0F);
        }
        if (b.flight >= FLIGHT) {
            land(b, to);
        }
    }

    private static void land(Ball b, Vec3 at) {
        clear(b);
        b.impact = at;
        if (b.shuriken) {
            sendShuriken(b, RasenshurikenClient.IMPACT, at, b.dir != null ? b.dir : Vec3.f_82478_, 1.0F);
        } else {
            sendBall(b, UltraBallClient.GONE, at, 1.0F);
        }
        LOG.info("Ultra-Big Ball {}: landed after {} ticks", b.shuriken ? "Rasenshuriken" : "Rasengan", b.flight);
    }

    private static void arc(ServerLevel level, Vec3 from, Vec3 to, int colour, int life, float wobble, float thickness) {
        level.m_7967_(new EntityLightningArc.Base(level, from, to, colour, life, wobble, thickness));
    }

    /** The impact, over IMPACT ticks: a dome of wind and light; true when it's over. */
    private static boolean impactTick(Ball b) {
        ServerLevel level = (ServerLevel) b.p.m_9236_();
        Vec3 c = b.impact;
        int t = b.impactAge++;
        if (t == 0) {
            for (ServerPlayer viewer : level.m_6907_()) {
                if (viewer.m_20182_().m_82554_(c) < FELT) {
                    NinjaNet.slowMo(viewer, 0);
                    NinjaNet.shake(viewer, 4.0F);
                    NinjaNet.orb(viewer, c, ORB_RADIUS, ORB_LIFE, OrbClient.BLUE);
                    if (!b.shuriken) {
                        // The nine Tailed Beast Bombs that circled it go off round the blast.
                        for (int i = 0; i < 9; i++) {
                            double a = Math.PI * 2.0D * i / 9.0D;
                            NinjaNet.orb(viewer, c.m_82520_(Math.cos(a) * BOMB_RING, 2.0D, Math.sin(a) * BOMB_RING), BOMB_ORB, 50, OrbClient.BIJUDAMA);
                        }
                    }
                }
            }
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 30.0F, 0.4F);
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 30.0F, 0.6F);
            level.m_255391_(b.p, c.f_82479_, c.f_82480_, c.f_82481_, CENTER_BLAST, false, Level.ExplosionInteraction.NONE);
            new EventSphericalExplosion(Craters.on(level), b.p, (int) c.f_82479_, (int) c.f_82480_, (int) c.f_82481_, CRATER, 0L, 0.0F);
            strike(b, level, c);
        }
        if (b.shuriken || b.ball == null) {
            return t >= IMPACT;
        }
        if (t % 3 == 0 && t <= 24) {
            double r = 6.0D + t * 3.2D;
            for (ServerPlayer viewer : level.m_6907_()) {
                if (viewer.m_20182_().m_82554_(c) < FELT) {
                    level.m_8624_(viewer, ParticleTypes.f_123755_, true, c.f_82479_, c.f_82480_ + r * 0.4D, c.f_82481_, 220, r * 0.6D, r * 0.35D, r * 0.6D, 0.0D);
                    level.m_8624_(viewer, ParticleTypes.f_123796_, true, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 150, r * 0.6D, r * 0.2D, r * 0.6D, 0.6D);
                    level.m_8624_(viewer, ParticleTypes.f_123812_, true, c.f_82479_, c.f_82480_, c.f_82481_, 6, r * 0.5D, 2.0D, r * 0.5D, 0.0D);
                }
            }
        }
        if (t % 4 == 0 && t <= 20) {
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * 2.0D * (i + RANDOM.nextDouble()) / 16.0D;
                double reach = 15.0D + t * 3.0D;
                arc(level, c, c.m_82520_(Math.cos(a) * reach, RANDOM.nextDouble() * 6.0D, Math.sin(a) * reach), i % 2 == 0 ? BLUE : GOLD, 6, 3.0F, 3.0F);
            }
        }
        return t >= IMPACT;
    }

    private static void strike(Ball b, ServerLevel level, Vec3 c) {
        int struck = 0;
        for (Entity e : level.m_45933_(b.p, new AABB(c, c).m_82400_(CRATER))) {
            double d = e.m_20182_().m_82554_(c);
            if (!(e instanceof LivingEntity) || e == b.p || !e.m_6084_() || d > CRATER) {
                continue;
            }
            float damage = (float) (CENTER_DAMAGE - (CENTER_DAMAGE - EDGE_DAMAGE) * d / CRATER);
            e.m_6469_(ItemJutsu.causeJutsuDamage(b.p, b.p), damage);
            Vec3 away = e.m_20182_().m_82546_(c).m_82541_();
            e.m_20256_(new Vec3(away.f_82479_ * 2.5D, 1.2D, away.f_82481_ * 2.5D));
            e.f_19864_ = true;
            struck++;
        }
        LOG.info("Ultra-Big Ball Rasengan: blast struck {}", struck);
    }

    // ---- Valley of the End -----------------------------------------------------------------------------------------

    private static boolean clashing(Ball b) {
        for (Clash c : CLASHES) {
            if (c.ball == b) {
                return true;
            }
        }
        return false;
    }

    private static void startClashes() {
        List<IndraArrow.Shot> arrows = IndraArrow.inFlight();
        if (arrows.isEmpty()) {
            return;
        }
        for (Ball b : BALLS) {
            // Valley of the End: only the Rasenshuriken meets Indra's Arrow (as in the anime), not the Rasengan.
            if (!b.shuriken || b.impact != null || gone(b) || clashing(b)) {
                continue;
            }
            for (IndraArrow.Shot arrow : arrows) {
                Vec3 head = IndraArrow.head(arrow);
                if ((arrow.p == b.p && !arrow.test) || head == null || arrow.p.m_9236_() != b.p.m_9236_()
                        || head.m_82554_(b.last) > CLASH_RANGE) {
                    continue;
                }
                b.held = true;
                IndraArrow.hold(arrow, true);
                CLASHES.add(new Clash(b, arrow, head.m_82549_(b.last).m_82490_(0.5D)));
                for (ServerPlayer p : new ServerPlayer[] {b.p, arrow.p}) {
                    NinjaNet.struggle(p, CLASH_TICKS);
                    p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                    p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("MASH M1!")
                            .m_130944_(ChatFormatting.WHITE, ChatFormatting.BOLD)));
                }
                LOG.info("Valley of the End: {} vs {}{}", b.p.m_7755_().getString(), arrow.p.m_7755_().getString(), arrow.test ? " (test)" : "");
                break;
            }
        }
    }

    /** M1 from a player in a clash (JutsuClash.onMash asks here first); true if it was theirs. */
    static boolean onMash(ServerPlayer p) {
        long now = p.m_9236_().m_46467_();
        for (Clash c : CLASHES) {
            if (p == c.ball.p) {
                if (now != c.lastBall) {
                    c.lastBall = now;
                    c.mashBall++;
                }
                return true;
            }
            if (p == c.arrow.p && !c.arrow.test) {
                if (now != c.lastArrow) {
                    c.lastArrow = now;
                    c.mashArrow++;
                }
                return true;
            }
        }
        return false;
    }

    /** True when the clash is over. */
    private static boolean clashTick(Clash c) {
        c.ticks++;
        ServerLevel level = (ServerLevel) c.ball.p.m_9236_();
        Vec3 head = IndraArrow.head(c.arrow);
        ServerPlayer archer = c.arrow.p;
        if (head == null || !archer.m_6084_() || !c.ball.p.m_6084_() || gone(c.ball)) {
            c.ball.held = false;
            IndraArrow.hold(c.arrow, false);
            return true;
        }
        if (c.arrow.test && c.ticks % TEST_MASH_EVERY == 0) {
            c.mashArrow++;
        }
        // Drawn: the held shuriken pressing on the collision (RasenshurikenClient), the held arrow (IndraClient).
        sendShuriken(c.ball, RasenshurikenClient.CLASH, c.ball.last, c.point.m_82546_(c.ball.last), 1.0F);
        if (c.ticks % 5 == 0) {
            c.ball.p.m_5661_(JutsuClash.bar(c.mashBall, c.mashArrow), true);
            if (!c.arrow.test) {
                archer.m_5661_(JutsuClash.bar(c.mashArrow, c.mashBall), true);
                NinjaNet.shake(archer, 1.5F);
            }
            NinjaNet.shake(c.ball.p, 1.5F);
            level.m_6263_(null, c.point.f_82479_, c.point.f_82480_, c.point.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 10.0F,
                    0.5F + RANDOM.nextFloat() * 0.5F);
        }
        if (c.ticks < CLASH_TICKS) {
            return false;
        }
        boolean rasenganWins = c.mashBall != c.mashArrow ? c.mashBall > c.mashArrow : RANDOM.nextBoolean();
        LOG.info("Valley of the End: {} wins ({} to {})", rasenganWins ? "Rasenshuriken" : "Indra's Arrow", c.mashBall, c.mashArrow);
        // Both go up together, in one explosion bigger than either.
        IndraArrow.cancel(c.arrow);
        clear(c.ball);
        BALLS.remove(c.ball);
        ServerPlayer winner = rasenganWins ? c.ball.p : archer;
        ServerPlayer loser = rasenganWins ? archer : c.ball.p;
        sendShuriken(c.ball, RasenshurikenClient.GONE, c.ball.last, Vec3.f_82478_, 0.0F);
        Component result = Component.m_237113_(rasenganWins ? "THE RASENSHURIKEN WINS" : "INDRA'S ARROW WINS")
                .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer p : new ServerPlayer[] {c.ball.p, archer}) {
            p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
            p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(result));
        }
        BLASTS.add(new Blast(winner, loser, c.point, c.arrow.colour));
        return true;
    }

    /** The clash explosion; true when it's over. */
    private static boolean blastTick(Blast b) {
        ServerLevel level = (ServerLevel) b.winner.m_9236_();
        Vec3 c = b.at;
        int t = b.age++;
        if (t == 0) {
            for (ServerPlayer viewer : level.m_6907_()) {
                if (viewer.m_20182_().m_82554_(c) < CLASH_FELT) {
                    NinjaNet.slowMo(viewer, 0);
                    NinjaNet.shake(viewer, 5.0F);
                    NinjaNet.orb(viewer, c, CLASH_ORB_RADIUS, CLASH_ORB_LIFE, OrbClient.CLASH);
                }
            }
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 40.0F, 0.3F);
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 40.0F, 0.4F);
            level.m_255391_(b.winner, c.f_82479_, c.f_82480_, c.f_82481_, 16.0F, false, Level.ExplosionInteraction.NONE);
            new EventSphericalExplosion(Craters.on(level), b.winner, (int) c.f_82479_, (int) c.f_82480_, (int) c.f_82481_, CLASH_CRATER, 0L, 0.0F);
            int struck = 0;
            for (Entity e : level.m_45933_(null, new AABB(c, c).m_82400_(CLASH_CRATER))) {
                double d = e.m_20182_().m_82554_(c);
                if (!(e instanceof LivingEntity) || !e.m_6084_() || d > CLASH_CRATER) {
                    continue;
                }
                float damage = (float) (CLASH_CENTER_DAMAGE - (CLASH_CENTER_DAMAGE - CLASH_EDGE_DAMAGE) * d / CLASH_CRATER);
                if (e == b.winner && b.winner != b.loser) {
                    damage *= WINNER_SHARE;
                }
                ((LivingEntity) e).f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeSenjutsuDamage(b.winner, b.winner), damage);
                Vec3 away = e.m_20182_().m_82546_(c).m_82541_();
                e.m_20256_(new Vec3(away.f_82479_ * 3.0D, 1.5D, away.f_82481_ * 3.0D));
                e.f_19864_ = true;
                struck++;
            }
            LOG.info("Valley of the End: blast struck {}", struck);
            Catastrophe.start(b.winner, c);
            // Drawn: the Rasenshuriken's burst and Indra's lightning together, both bigger.
            NinjaNet.rasenFx(level, -1, RasenshurikenClient.BLAST, c, Vec3.f_82478_, 1.0F, SHURIKEN_SIZE, CLASH_FELT);
            NinjaNet.indraFx(level, -1, IndraClient.IMPACT, c, new Vec3(0.0D, -1.0D, 0.0D), 1.0F, 18.0F, CLASH_FELT);
        }
        if (t <= 30 && t % 6 == 0) {
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 40.0F, 0.4F + RANDOM.nextFloat() * 0.3F);
        }
        return t >= CLASH_BLAST;
    }
}
