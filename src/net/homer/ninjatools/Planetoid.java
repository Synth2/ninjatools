package net.homer.ninjatools;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A Chibaku Tensei planetoid made the Six Paths Seal's way (the user's favourite; SixPathsSeal keeps its own copy):
 * rock tears up from the ground around `from` and flies into a shell of radius `shell` around `center`, bottom first,
 * so it closes in over whoever is held inside. Block displays (vanilla Display.BlockDisplay), never real blocks:
 * each spawns at its place in the shell, drawn back down at the ground it comes from (its transformation's
 * translation), and the next tick is sent flying up into place (the client interpolates over its travel time).
 * Rocks start over `spread` ticks; closed() once the last is in place. Call tick() every tick, crumble() to end it.
 *
 * Taking real blocks (`take`, Sasuke's Ultimate): each rock is a real block torn out of the ground below as it flies
 * (removed from the world, so a crater is left: deepest in the middle, DEPTH down, shallowing out to GATHER), found
 * with the world's surface heightmap, so the ground can be any distance below. Chests and other block entities,
 * bedrock-hard blocks and fluids are left. If there's no ground (over the void), its rocks are plain stone.
 *
 * SRG names: f_268573_ BLOCK_DISPLAY, m_20615_ create, m_6034_ setPos, m_20240_ saveWithoutId, m_20258_ load,
 * m_129202_ writeBlockState, m_128566_ FloatTag.valueOf, m_7967_ addFreshEntity, m_146870_ discard, m_45547_ clip,
 * m_8055_ getBlockState, m_60838_ isCollisionShapeFullBlock, m_274561_ BlockPos.containing, m_8767_ sendParticles.
 */
final class Planetoid {
    private static final double GATHER = 22.0D;
    private static final int DEPTH = 6;
    /** Ticks the rocks fly apart for when it's blown up (explode). */
    static final int BLAST = 12;
    private static final float ROCK_SCALE = 1.5F;
    private static final float CHUNK_SCALE = 0.7F;
    private static final int TRAVEL_MIN = 20;
    private static final int TRAVEL_SPREAD = 15;
    private static final BlockState[] FALLBACK = {Blocks.f_50069_.m_49966_(), Blocks.f_50652_.m_49966_(),
            Blocks.f_50334_.m_49966_(), Blocks.f_152550_.m_49966_(), Blocks.f_152496_.m_49966_()};
    private static final Random RAND = new Random();

    private static final class Rock {
        final Vec3 place;
        final Vec3 from;
        final Quaternionf turn;
        final int spawnAt;
        final int travel;
        final BlockPos source;
        BlockState state;
        Display.BlockDisplay e;

        Rock(Vec3 place, Vec3 from, BlockState state, int spawnAt, int travel, BlockPos source) {
            this.place = place;
            this.from = from;
            this.state = state;
            this.source = source;
            turn = new Quaternionf().rotateXYZ(RAND.nextFloat() * 6.28F, RAND.nextFloat() * 6.28F, RAND.nextFloat() * 6.28F);
            this.spawnAt = spawnAt;
            this.travel = travel;
        }
    }

    final Vec3 center;
    final double shell;
    private final ServerLevel level;
    private final List<Rock> rocks = new ArrayList<>();
    private final int closedAt;
    private int t;
    private int explodedAt = -1;
    final int taken;

    Planetoid(ServerLevel level, Vec3 center, Vec3 from, double shell, int spread, Entity by) {
        this(level, center, from, shell, spread, by, false);
    }

    Planetoid(ServerLevel level, Vec3 center, Vec3 from, double shell, int spread, Entity by, boolean take) {
        this.level = level;
        this.center = center;
        this.shell = shell;
        Vec3 ground = ground(level, from.m_82520_(0.0D, 1.0D, 0.0D), by);
        List<Vec3> places = new ArrayList<>();
        int r = (int) Math.ceil(shell + 0.5D);
        for (int x = -r; x <= r; x++) {
            for (int y = -r; y <= r; y++) {
                for (int z = -r; z <= r; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d >= shell - 0.5D && d < shell + 0.5D) {
                        places.add(center.m_82520_(x, y, z));
                    }
                }
            }
        }
        // Bottom first (roughly); each its jittered height once (a comparator rolling dice breaks the sort).
        Map<Vec3, Double> order = new HashMap<>();
        for (Vec3 v : places) {
            order.put(v, v.f_82480_ + RAND.nextDouble() * 3.0D);
        }
        places.sort(Comparator.comparingDouble(order::get));
        List<BlockPos> sources = take ? sources(level, BlockPos.m_274561_(from.f_82479_, from.f_82480_, from.f_82481_), places.size()) : List.of();
        int last = 0;
        for (int i = 0; i < places.size(); i++) {
            Vec3 src;
            BlockState state;
            BlockPos source = i < sources.size() ? sources.get(i) : null;
            if (source != null) {
                src = new Vec3(source.m_123341_() + 0.5D, source.m_123342_() + 0.5D, source.m_123343_() + 0.5D);
                state = level.m_8055_(source);
            } else {
                double a = RAND.nextDouble() * Math.PI * 2.0D;
                double dist = 2.0D + RAND.nextDouble() * (GATHER - 2.0D);
                src = ground(level, ground.m_82520_(Math.cos(a) * dist, 3.0D, Math.sin(a) * dist), by);
                BlockPos below = BlockPos.m_274561_(src.f_82479_, src.f_82480_ - 0.5D, src.f_82481_);
                state = level.m_8055_(below);
                if (state.m_60795_() || !state.m_60838_(level, below)) {
                    state = FALLBACK[RAND.nextInt(FALLBACK.length)];
                }
            }
            int spawnAt = i * spread / places.size();
            int travel = TRAVEL_MIN + RAND.nextInt(TRAVEL_SPREAD + 1);
            last = Math.max(last, spawnAt + travel + 1);
            rocks.add(new Rock(places.get(i), src, state, spawnAt, travel, source));
        }
        closedAt = last;
        taken = sources.size();
    }

    int rocks() {
        return rocks.size();
    }

    boolean closed() {
        return t >= closedAt;
    }

    void tick() {
        for (Rock r : rocks) {
            if (explodedAt >= 0) {
                break;
            }
            if (t == r.spawnAt) {
                if (r.source != null) {
                    // Torn out of the ground for real (if it's still there).
                    BlockState now = level.m_8055_(r.source);
                    if (takeable(level, r.source, now)) {
                        r.state = now;
                        level.m_46796_(2001, r.source, net.minecraft.world.level.block.Block.m_49956_(now));
                        level.m_7731_(r.source, Blocks.f_50016_.m_49966_(), 3);
                    }
                }
                r.e = spawnRock(r);
                BlockParticleOption bits = new BlockParticleOption(ParticleTypes.f_123794_, r.state);
                level.m_8767_(bits, r.from.f_82479_, r.from.f_82480_, r.from.f_82481_, 8, 0.4D, 0.3D, 0.4D, 0.1D);
            } else if (t == r.spawnAt + 1 && r.e != null) {
                launch(r);
            }
        }
        if (explodedAt >= 0 && t == explodedAt + BLAST) {
            for (Rock r : rocks) {
                if (r.e != null && !r.e.m_213877_()) {
                    r.e.m_146870_();
                }
            }
        }
        if (explodedAt < 0 && !closed() && t % 6 == 0) {
            level.m_6263_(null, center.f_82479_, center.f_82480_, center.f_82481_, SoundEvents.f_12442_, SoundSource.PLAYERS, 3.0F, 0.5F);
        }
        t++;
    }

    /**
     * Blown apart: every rock flies outward from the centre (the client interpolates it over BLAST ticks), breaking up
     * as it goes, and is gone after; crumble() later only clears what's left.
     */
    void explode() {
        for (Rock r : rocks) {
            if (r.e == null || r.e.m_213877_()) {
                continue;
            }
            Vec3 out = r.place.m_82546_(center);
            out = out.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 1.0D, 0.0D) : out.m_82541_();
            CompoundTag tag = r.e.m_20240_(new CompoundTag());
            tag.m_128365_("transformation", transform(r, out.m_82490_(8.0D + RAND.nextDouble() * 10.0D), CHUNK_SCALE));
            tag.m_128405_("interpolation_duration", BLAST);
            tag.m_128405_("start_interpolation", 0);
            r.e.m_20258_(tag);
            if (RAND.nextInt(3) == 0) {
                BlockParticleOption bits = new BlockParticleOption(ParticleTypes.f_123794_, r.state);
                level.m_8767_(bits, r.place.f_82479_, r.place.f_82480_, r.place.f_82481_, 4, 0.5D, 0.5D, 0.5D, 0.3D);
            }
        }
        explodedAt = t;
        level.m_6263_(null, center.f_82479_, center.f_82480_, center.f_82481_, SoundEvents.f_12442_, SoundSource.PLAYERS, 6.0F, 0.5F);
    }

    /** Breaks up and goes. */
    void crumble() {
        for (Rock r : rocks) {
            if (r.e != null && !r.e.m_213877_()) {
                if (RAND.nextInt(4) == 0) {
                    BlockParticleOption bits = new BlockParticleOption(ParticleTypes.f_123794_, r.state);
                    level.m_8767_(bits, r.place.f_82479_, r.place.f_82480_, r.place.f_82481_, 6, 0.5D, 0.5D, 0.5D, 0.1D);
                }
                r.e.m_146870_();
            }
        }
        level.m_6263_(null, center.f_82479_, center.f_82480_, center.f_82481_, SoundEvents.f_12442_, SoundSource.PLAYERS, 4.0F, 0.6F);
    }

    /**
     * Up to `count` real blocks to tear out of the ground around `at`: a crater, columns nearest the middle first and
     * deepest there (DEPTH), shallowing out to GATHER; each column from its surface (the world's heightmap) down.
     */
    private static List<BlockPos> sources(ServerLevel level, BlockPos at, int count) {
        List<int[]> columns = new ArrayList<>();
        int r = (int) GATHER;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= GATHER) {
                    columns.add(new int[] {x, z, (int) Math.max(1.0D, Math.round(DEPTH * (1.0D - d / GATHER)))});
                }
            }
        }
        columns.sort(Comparator.comparingDouble(c -> c[0] * c[0] + c[1] * c[1] + RAND.nextDouble() * 4.0D));
        List<BlockPos> out = new ArrayList<>();
        for (int layer = 0; layer < DEPTH && out.size() < count; layer++) {
            for (int[] c : columns) {
                if (out.size() >= count) {
                    break;
                }
                if (layer >= c[2]) {
                    continue;
                }
                int x = at.m_123341_() + c[0], z = at.m_123343_() + c[1];
                int top = level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                // Down past plants, snow and the like to the first solid ground, then `layer` deeper.
                BlockPos pos = new BlockPos(x, top, z);
                int guard = 0;
                while (pos.m_123342_() > level.m_141937_() && guard++ < 16 && !level.m_8055_(pos).m_60838_(level, pos)) {
                    pos = pos.m_7495_();
                }
                pos = pos.m_6625_(layer);
                if (pos.m_123342_() > level.m_141937_() && takeable(level, pos, level.m_8055_(pos))) {
                    out.add(pos);
                }
            }
        }
        // Sent out in a random order around the sphere.
        java.util.Collections.shuffle(out, RAND);
        return out;
    }

    static boolean takeable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.m_60795_() || !state.m_60819_().m_76178_() || state.m_155947_()) {
            return false;
        }
        float hard = state.m_60800_(level, pos);
        return hard >= 0.0F && hard <= 50.0F;
    }

    /** The ground (blocks only) under a point, up to 40 blocks down, or the point itself. */
    private static Vec3 ground(ServerLevel level, Vec3 from, Entity by) {
        BlockHitResult hit = level.m_45547_(new ClipContext(from, from.m_82520_(0.0D, -40.0D, 0.0D), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, by));
        return hit.m_6662_() == HitResult.Type.MISS ? from : hit.m_82450_();
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) {
            list.add(FloatTag.m_128566_(v));
        }
        return list;
    }

    /** The rock drawn `offset` away from the display, `scale` big, turned its own way, centred. */
    private static CompoundTag transform(Rock r, Vec3 offset, float scale) {
        Vector3f half = new Vector3f(scale * 0.5F, scale * 0.5F, scale * 0.5F).rotate(r.turn);
        CompoundTag tr = new CompoundTag();
        tr.m_128365_("translation", floats((float) offset.f_82479_ - half.x, (float) offset.f_82480_ - half.y, (float) offset.f_82481_ - half.z));
        tr.m_128365_("left_rotation", floats(r.turn.x, r.turn.y, r.turn.z, r.turn.w));
        tr.m_128365_("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        tr.m_128365_("scale", floats(scale, scale, scale));
        return tr;
    }

    private Display.BlockDisplay spawnRock(Rock r) {
        Display.BlockDisplay d = EntityType.f_268573_.m_20615_(level);
        if (d == null) {
            return null;
        }
        d.m_6034_(r.place.f_82479_, r.place.f_82480_, r.place.f_82481_);
        CompoundTag tag = d.m_20240_(new CompoundTag());
        tag.m_128365_("block_state", NbtUtils.m_129202_(r.state));
        tag.m_128365_("transformation", transform(r, r.from.m_82546_(r.place), CHUNK_SCALE));
        tag.m_128405_("interpolation_duration", 0);
        tag.m_128405_("start_interpolation", -1);
        d.m_20258_(tag);
        level.m_7967_(d);
        return d;
    }

    private static void launch(Rock r) {
        CompoundTag tag = r.e.m_20240_(new CompoundTag());
        tag.m_128365_("transformation", transform(r, Vec3.f_82478_, ROCK_SCALE));
        tag.m_128405_("interpolation_duration", r.travel);
        tag.m_128405_("start_interpolation", 0);
        r.e.m_20258_(tag);
    }
}
