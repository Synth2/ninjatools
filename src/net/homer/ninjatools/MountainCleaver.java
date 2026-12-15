package net.homer.ninjatools;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntitySusanooBase;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Mountain Cleaver, rebuilt (4.239, plan approved by the user): Jutsu 1 in Madara's Susanoo.
 *   WINDUP: the Susanoo gathers chakra into its sword (drawn by MountainCleaverClient), then swings (susanoo_slice).
 *   The swing launches a giant crescent of chakra (HALF_WIDTH each side, drawn) flying straight ahead at SPEED up to
 *   RANGE. Everything it passes in its corridor is CLEAVED: every column whose ground rises above the cut (CUT_ABOVE
 *   over the Susanoo's feet) loses everything from the cut up (to MAX_H), so mountains in its path are sliced through and
 *   their tops sheared off, some thrown away as real falling blocks. BUDGET blocks a tick; the rest carries on after.
 *   Everyone in the corridor is cut once (SHARE of their max health, through armor) and thrown along it.
 * Logged as "[ninjatools/mountaincleaver]".
 *
 * SRG names: m_20182_ position, m_20205_ getBbWidth, m_20206_ getBbHeight, m_20154_ getLookAngle, m_6924_ getHeight,
 * m_8055_ getBlockState, m_7731_ setBlock, m_60795_ isAir, m_155947_ hasBlockEntity, m_60800_ getDestroySpeed,
 * m_45976_ getEntitiesOfClass, m_6263_ playSound, m_6907_ players, m_201971_ FallingBlockEntity.fall.
 */
final class MountainCleaver {
    private static final Logger LOG = LogManager.getLogger("ninjatools/mountaincleaver");
    static final int WINDUP = 22;
    static final double SPEED = 5.0D;
    static final double RANGE = 250.0D;
    static final double HALF_WIDTH = 30.0D;
    static final double BOW = 12.0D;
    static final int CUT_ABOVE = 3;
    /** No cap (was 60: anything taller was left floating above the cut, user clip 2026-11-06). */
    private static final int MAX_H = 512;
    private static final int BUDGET = 30000;
    private static final int THROWN_PER_TICK = 30;
    private static final float SHARE = 0.35F;
    private static final double SEEN = 320.0D;

    private static final class Cleave {
        final ServerPlayer p;
        final EntitySusanooBase sus;
        final Vec3 dir;
        final Vec3 side;
        final Vec3 origin;
        final int yCut;
        final int rgb;
        final int id = NEXT_ID++;
        final Set<LivingEntity> hit = new HashSet<>();
        final ArrayDeque<long[]> columns = new ArrayDeque<>();
        final Set<Long> queued = new HashSet<>();
        double dist;
        int t;
        int sheared;

        Cleave(ServerPlayer p, EntitySusanooBase sus, Vec3 dir) {
            this.p = p;
            this.sus = sus;
            this.dir = dir;
            this.side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
            this.origin = sus.m_20182_().m_82549_(dir.m_82490_(sus.m_20205_() * 0.5D + 2.0D));
            this.yCut = (int) Math.floor(sus.m_20186_()) + CUT_ABOVE;
            this.rgb = MadaraSusanoo.colour(sus);
        }
    }

    private static final List<Cleave> CLEAVES = new ArrayList<>();
    private static int NEXT_ID = 1;

    private MountainCleaver() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(MountainCleaver::onServerTick);
    }

    static void start(ServerPlayer p, EntitySusanooBase sus) {
        Vec3 look = p.m_20154_();
        Vec3 dir = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        dir = dir.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.m_82541_();
        Cleave c = new Cleave(p, sus, dir);
        CLEAVES.add(c);
        NinjaSounds.at(sus, NinjaSounds.SUSANOO_ATTACK, 4.0F, 0.7F);
        LOG.info("{} winds up Mountain Cleaver (Susanoo {} tall, cut at y {})", p.m_7755_().getString(),
                String.format("%.1f", sus.m_20206_()), c.yCut);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !CLEAVES.isEmpty()) {
            CLEAVES.removeIf(MountainCleaver::tick);
        }
    }

    private static boolean tick(Cleave c) {
        ServerLevel level = (ServerLevel) c.p.m_9236_();
        c.t++;
        if (c.t <= WINDUP) {
            if (c.sus.m_213877_() || !c.p.m_6084_()) {
                send(c, MountainCleaverClient.GONE, 0.0F);
                return true;
            }
            send(c, MountainCleaverClient.WINDUP, c.t / (float) WINDUP);
            if (c.t % 5 == 1) {
                MadaraSusanoo.shakeNear(level, c.sus.m_20182_(), 40.0D, 0.6F + 1.4F * c.t / WINDUP);
            }
            if (c.t == WINDUP - 8) {
                NinjaCombat.animate(c.sus, "ninjatools:susanoo_slice", 1.0F);
                NinjaSounds.at(c.sus, NinjaSounds.SUSANOO_ATTACK2, 6.0F, 0.6F);
            }
            if (c.t == WINDUP) {
                level.m_6263_(null, c.origin.f_82479_, c.origin.f_82480_, c.origin.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 10.0F, 0.4F);
                MadaraSusanoo.shakeNear(level, c.origin, 120.0D, 5.0F);
            }
            return false;
        }
        double prev = c.dist;
        if (c.dist < RANGE) {
            c.dist = Math.min(RANGE, c.dist + SPEED);
            queueColumns(c, prev, c.dist);
            cutEntities(c, level, prev, c.dist);
            send(c, MountainCleaverClient.FLY, (float) c.dist);
            if (c.t % 4 == 0) {
                Vec3 at = front(c);
                level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 8.0F, 0.5F);
                MadaraSusanoo.shakeNear(level, at, 60.0D, 2.5F);
            }
        } else if (c.dist >= RANGE && c.t < WINDUP + (int) (RANGE / SPEED) + 12) {
            send(c, MountainCleaverClient.FADE, (float) c.dist);
        }
        shear(c, level);
        boolean flying = c.dist < RANGE || c.t < WINDUP + (int) (RANGE / SPEED) + 12;
        if (!flying && c.columns.isEmpty()) {
            send(c, MountainCleaverClient.GONE, 0.0F);
            LOG.info("Mountain Cleaver done: {} blocks cleaved, {} hit", c.sheared, c.hit.size());
            return true;
        }
        return c.t > WINDUP + 600;
    }

    /** The middle of the crescent's leading edge now, at the cut's height. */
    private static Vec3 front(Cleave c) {
        return new Vec3(c.origin.f_82479_ + c.dir.f_82479_ * c.dist, c.yCut, c.origin.f_82481_ + c.dir.f_82481_ * c.dist);
    }

    /** Every column of the corridor between d0 and d1 (forward from the origin), HALF_WIDTH to each side, queued once. */
    private static void queueColumns(Cleave c, double d0, double d1) {
        for (double d = d0; d <= d1; d += 0.5D) {
            for (double w = -HALF_WIDTH; w <= HALF_WIDTH; w += 0.5D) {
                int x = (int) Math.floor(c.origin.f_82479_ + c.dir.f_82479_ * d + c.side.f_82479_ * w);
                int z = (int) Math.floor(c.origin.f_82481_ + c.dir.f_82481_ * d + c.side.f_82481_ * w);
                if (c.queued.add(((long) x << 32) ^ (z & 0xFFFFFFFFL))) {
                    c.columns.add(new long[] {x, z});
                }
            }
        }
    }

    /** Shear queued columns: everything from the cut up gone, some of the tops thrown away. */
    private static void shear(Cleave c, ServerLevel level) {
        int budget = BUDGET;
        int thrown = 0;
        int removed = 0;
        java.util.Random rnd = new java.util.Random(c.t * 31L + c.id);
        while (!c.columns.isEmpty() && budget > 0) {
            long[] col = c.columns.poll();
            int x = (int) col[0];
            int z = (int) col[1];
            int top = level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            if (top < c.yCut) {
                continue;
            }
            int to = Math.min(top, c.yCut + MAX_H);
            for (int y = to; y >= c.yCut; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                BlockState st = level.m_8055_(pos);
                if (st.m_60795_() || st.m_155947_() || !st.m_60819_().m_76178_()) {
                    continue;
                }
                float hard = st.m_60800_(level, pos);
                if (hard < 0.0F || hard > 50.0F) {
                    continue;
                }
                if (y == to && thrown < THROWN_PER_TICK && rnd.nextInt(5) == 0) {
                    // A chunk of the sheared-off top, flung on ahead of the slash.
                    net.minecraft.world.entity.item.FallingBlockEntity fb = net.minecraft.world.entity.item.FallingBlockEntity.m_201971_(level, pos, st);
                    fb.m_20334_(c.dir.f_82479_ * (1.2D + rnd.nextDouble()) + (rnd.nextDouble() - 0.5D) * 0.6D, 0.7D + rnd.nextDouble() * 0.8D,
                            c.dir.f_82481_ * (1.2D + rnd.nextDouble()) + (rnd.nextDouble() - 0.5D) * 0.6D);
                    fb.f_19864_ = true;
                    thrown++;
                } else {
                    level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 2 | 16);
                }
                removed++;
                budget--;
            }
        }
        c.sheared += removed;
        if (removed > 0 && c.t % 4 == 0) {
            LOG.info("Mountain Cleaver at {} blocks out: {} blocks cleaved this tick, {} columns waiting", (int) c.dist, removed, c.columns.size());
        }
    }

    /** Everyone in the corridor between d0 and d1, from a little under the cut to well above it, cut once. */
    private static void cutEntities(Cleave c, ServerLevel level, double d0, double d1) {
        Vec3 a = c.origin.m_82549_(c.dir.m_82490_(d0));
        Vec3 b = c.origin.m_82549_(c.dir.m_82490_(d1 + BOW));
        AABB box = new AABB(a, b).m_82377_(HALF_WIDTH + 2.0D, 0.0D, HALF_WIDTH + 2.0D);
        box = new AABB(box.f_82288_, c.yCut - 6.0D, box.f_82290_, box.f_82291_, c.yCut + MAX_H, box.f_82293_);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, box)) {
            if (!MadaraSusanoo.foe(c.p, c.sus, e) || c.hit.contains(e)) {
                continue;
            }
            Vec3 off = e.m_20182_().m_82546_(c.origin);
            double fwd = off.m_82526_(c.dir);
            double lat = Math.abs(off.m_82526_(c.side));
            if (lat > HALF_WIDTH + 1.0D || fwd < d0 - 1.0D || fwd > d1 + BOW + 1.0D) {
                continue;
            }
            c.hit.add(e);
            MadaraSusanoo.hurt(c.p, e, SHARE);
            e.m_20256_(c.dir.m_82490_(3.0D).m_82520_(0.0D, 1.0D, 0.0D));
            e.f_19864_ = true;
            NinjaCombat.trackLaunch(c.p, e);
            NinjaSounds.at(e, NinjaSounds.SUSANOO_IMPACT, 3.0F, 0.8F);
            HitSounds.heavy(e, 1.0F);
            LOG.info("Mountain Cleaver cuts {}", e.m_7755_().getString());
        }
    }

    private static void send(Cleave c, int phase, float k) {
        ServerLevel level = (ServerLevel) c.p.m_9236_();
        double h = c.sus.m_213877_() ? 25.0D : c.sus.m_20206_();
        Vec3 hand = c.sus.m_20182_().m_82549_(c.dir.m_82490_(c.sus.m_20205_() * 0.5D + 1.0D)).m_82549_(c.side.m_82490_(-c.sus.m_20205_() * 0.3D))
                .m_82520_(0.0D, h * 0.55D, 0.0D);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(c.origin) < SEEN) {
                NinjaNet.cleaverFx(o, c.id, phase, c.origin, c.dir, c.yCut, hand, k, c.rgb);
            }
        }
    }
}
