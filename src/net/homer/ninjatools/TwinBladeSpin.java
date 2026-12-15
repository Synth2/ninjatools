package net.homer.ninjatools;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntitySusanooBase;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Twin Blade Spin, rebuilt (4.240, plan approved by the user): Jutsu 3 in Madara's Susanoo.
 *   WINDUP: the Susanoo draws back (susanoo_slice), the blades start to glow.
 *   SPIN: the real Perfect Susanoo spins TURNS full turns over SPIN ticks (drawn rotated by TwinBladeSpinClient, so the
 *   rider's controls aren't touched); two chakra blades sweep round it on opposite sides at its reach, leaving a glowing
 *   ring. Everyone within reach is hit once per turn (SHARE each), blown outward on the last. During the first turn the
 *   blades shear a full circle round it: every column within reach whose ground rises above the cut (CUT_ABOVE over its
 *   feet) loses everything from the cut up (to MAX_H): trees and hills round it cleared into a ring arena.
 * Logged as "[ninjatools/twinbladespin]".
 *
 * SRG names: m_20182_ position, m_20205_ getBbWidth, m_20206_ getBbHeight, m_146908_ getYRot, m_6924_ getHeight,
 * m_8055_ getBlockState, m_7731_ setBlock, m_45976_ getEntitiesOfClass, m_6263_ playSound, m_19879_ getId.
 */
final class TwinBladeSpin {
    private static final Logger LOG = LogManager.getLogger("ninjatools/twinbladespin");
    static final int WINDUP = 8;
    static final int SPIN = 16;
    static final int TURNS = 2;
    static final int FADE = 12;
    static final int CUT_ABOVE = 3;
    /** No cap (was 50: anything taller was left floating above the cut). */
    private static final int MAX_H = 512;
    private static final int BUDGET = 30000;
    private static final float SHARE = 0.12F;
    private static final double SEEN = 200.0D;

    private static final class Spin {
        final ServerPlayer p;
        final EntitySusanooBase sus;
        final Vec3 centre;
        final double reach;
        final int yCut;
        final float yaw;
        final int rgb;
        final int id = NEXT_ID++;
        int[] colX;
        int[] colZ;
        float[] colA;
        int next;
        int t;
        int sheared;

        Spin(ServerPlayer p, EntitySusanooBase sus) {
            this.p = p;
            this.sus = sus;
            this.centre = sus.m_20182_();
            this.reach = sus.m_20205_() * 0.5D + sus.m_20206_() * 0.55D + 3.0D;
            this.yCut = (int) Math.floor(sus.m_20186_()) + CUT_ABOVE;
            this.yaw = p.m_146908_();
            this.rgb = MadaraSusanoo.colour(sus);
        }
    }

    private static final List<Spin> SPINS = new ArrayList<>();
    private static int NEXT_ID = 1;

    private TwinBladeSpin() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(TwinBladeSpin::onServerTick);
    }

    static void start(ServerPlayer p, EntitySusanooBase sus) {
        Spin s = new Spin(p, sus);
        prepare(s);
        SPINS.add(s);
        NinjaCombat.animate(sus, "ninjatools:susanoo_slice", 1.0F);
        NinjaSounds.at(sus, NinjaSounds.SUSANOO_ATTACK2, 4.0F, 0.9F);
        LOG.info("{} spins (reach {}, {} columns round it)", p.m_7755_().getString(), String.format("%.1f", s.reach), s.colX.length);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !SPINS.isEmpty()) {
            SPINS.removeIf(TwinBladeSpin::tick);
        }
    }

    /** The blades' angle (degrees round the facing) at time t: 0 through the windup, TURNS turns over SPIN. */
    static float angle(float t) {
        if (t <= WINDUP) {
            return 0.0F;
        }
        float k = Math.min(1.0F, (t - WINDUP) / SPIN);
        return 360.0F * TURNS * k;
    }

    private static boolean tick(Spin s) {
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        s.t++;
        int t = s.t;
        send(s, t);
        if (t == WINDUP) {
            NinjaSounds.at(s.sus, NinjaSounds.SUSANOO_ATTACK, 5.0F, 0.8F);
            NinjaCombat.scSound(s.sus, "windblast", SoundEvents.f_12317_, 5.0F, 0.6F);
        }
        if (t > WINDUP && t <= WINDUP + SPIN) {
            if (t % 3 == 0) {
                level.m_6263_(null, s.centre.f_82479_, s.centre.f_82480_, s.centre.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 5.0F, 0.5F + (t - WINDUP) * 0.02F);
            }
            MadaraSusanoo.shakeNear(level, s.centre, s.reach + 20.0D, 1.2F);
            // The first turn shears the circle, following the blades round.
            float upTo = Math.min(360.0F, angle(t));
            shear(s, level, upTo);
            int turnLength = SPIN / TURNS;
            if ((t - WINDUP) % turnLength == 0) {
                hitRound(s, level, t - WINDUP == SPIN);
            }
        }
        if (t > WINDUP + SPIN && s.colX != null && s.next < s.colX.length) {
            shear(s, level, 361.0F);
        }
        boolean done = t >= WINDUP + SPIN + FADE && (s.colX == null || s.next >= s.colX.length);
        if (done || t > WINDUP + SPIN + 400) {
            LOG.info("Twin Blade Spin done: {} blocks cleared", s.sheared);
            return true;
        }
        return false;
    }

    /** Every column round it within reach (outside its own feet), sorted by angle round the facing, 0..360. */
    private static void prepare(Spin s) {
        int r = (int) Math.ceil(s.reach);
        double inner = Math.max(2.0D, s.sus.m_20205_() * 0.5D);
        List<long[]> cols = new ArrayList<>();
        int cx = (int) Math.floor(s.centre.f_82479_);
        int cz = (int) Math.floor(s.centre.f_82481_);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d2 = dx * dx + dz * dz;
                if (d2 > s.reach * s.reach || d2 < inner * inner) {
                    continue;
                }
                float ang = (float) Math.toDegrees(Math.atan2(-dx, dz)) - s.yaw;
                ang = ((ang % 360.0F) + 360.0F) % 360.0F;
                cols.add(new long[] {cx + dx, cz + dz, Float.floatToIntBits(ang)});
            }
        }
        cols.sort((a, b) -> Float.compare(Float.intBitsToFloat((int) a[2]), Float.intBitsToFloat((int) b[2])));
        s.colX = new int[cols.size()];
        s.colZ = new int[cols.size()];
        s.colA = new float[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            s.colX[i] = (int) cols.get(i)[0];
            s.colZ[i] = (int) cols.get(i)[1];
            s.colA[i] = Float.intBitsToFloat((int) cols.get(i)[2]);
        }
    }

    /** Shear columns up to angle upTo: everything from the cut up gone. */
    private static void shear(Spin s, ServerLevel level, float upTo) {
        int budget = BUDGET;
        int removed = 0;
        while (s.next < s.colX.length && s.colA[s.next] <= upTo && budget > 0) {
            int x = s.colX[s.next];
            int z = s.colZ[s.next];
            s.next++;
            int top = level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            if (top < s.yCut) {
                continue;
            }
            for (int y = Math.min(top, s.yCut + MAX_H); y >= s.yCut; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                BlockState st = level.m_8055_(pos);
                if (st.m_60795_() || st.m_155947_() || !st.m_60819_().m_76178_()) {
                    continue;
                }
                float hard = st.m_60800_(level, pos);
                if (hard < 0.0F || hard > 50.0F) {
                    continue;
                }
                level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 2 | 16);
                removed++;
                budget--;
            }
        }
        s.sheared += removed;
        if (removed > 0) {
            LOG.info("Twin Blade Spin at {} degrees: {} blocks cleared", (int) upTo, removed);
        }
    }

    /** One turn's hit on everyone within reach; the last one blows them out. */
    private static void hitRound(Spin s, ServerLevel level, boolean last) {
        Set<LivingEntity> hit = new HashSet<>();
        for (LivingEntity e : level.m_45976_(LivingEntity.class, s.sus.m_20191_().m_82400_(s.reach))) {
            if (!MadaraSusanoo.foe(s.p, s.sus, e) || e.m_20182_().m_82554_(s.centre) > s.reach + 1.0D || !hit.add(e)) {
                continue;
            }
            MadaraSusanoo.hurt(s.p, e, SHARE);
            Vec3 out = e.m_20182_().m_82546_(s.centre);
            out = new Vec3(out.f_82479_, 0.0D, out.f_82481_);
            out = out.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : out.m_82541_();
            double power = last ? 3.0D : 0.8D;
            e.m_20256_(out.m_82490_(power).m_82520_(0.0D, last ? 0.9D : 0.3D, 0.0D));
            e.f_19864_ = true;
            if (last) {
                NinjaCombat.trackLaunch(s.p, e);
            }
            NinjaSounds.at(e, NinjaSounds.SUSANOO_IMPACT, 2.5F, last ? 0.8F : 1.1F);
            HitSounds.heavy(e, last ? 1.0F : 0.6F);
        }
        LOG.info("Twin Blade Spin turn hits {}{}", hit.size(), last ? " (blown out)" : "");
    }

    private static void send(Spin s, int t) {
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(s.centre) < SEEN) {
                NinjaNet.spinFx(o, s.id, t, s.centre, s.yaw, (float) s.reach, s.yCut, s.rgb, s.sus.m_19879_());
            }
        }
    }
}
