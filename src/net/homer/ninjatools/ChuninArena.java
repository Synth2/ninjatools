package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.zip.GZIPInputStream;

/**
 * The Chunin Exam arena (the user's own 2012 build, ~/Downloads/"chunin arena.zip", converted by tools/arena/convert.py
 * into data/ninjatools/structures/arena.nts). Dimension ninjatools:chunin_arena = flat grass (bedrock, dirt x2, grass at
 * y3, like the old superflat world); the arena is pasted once at the origin, floor (sand) at y3.
 * The arena is the only place you can be: an invisible wall around its box (both sides clamp every living thing).
 * Its blocks can't be destroyed: player breaking and explosions are cancelled in the whole dimension, and a repair pass
 * walks every arena block (~1.5 s per round) putting back any whose block changed - that catches jutsus that set blocks
 * directly (SC EventSphericalExplosion, Rasengan breakBlocks...). Blocks placed into empty space are left alone.
 * Logged as "[ninjatools/arena]".
 *
 * SRG names: m_129880_ getLevel, m_8999_ teleportTo, m_46472_ dimension, m_8055_ getBlockState, m_60734_ getBlock,
 * m_7731_ setBlock, m_46749_ hasChunkAt, m_186469_ scheduleTick, m_6907_ players, m_6034_ setPos, m_20184_ getDeltaMovement,
 * m_20334_ setDeltaMovement, m_9774_ connection.teleport, m_5776_ isClientSide.
 */
final class ChuninArena {
    static final ResourceKey<Level> ARENA = ResourceKey.m_135785_(Registries.f_256858_, new ResourceLocation("ninjatools", "chunin_arena"));
    private static final String STRUCTURE = "/data/ninjatools/structures/arena.nts";
    /** The structure's box (arena.nts header: origin -75 0 -65, size 152 x 59 x 131) = the invisible wall. */
    static final double MIN_X = -75.0D, MAX_X = 77.0D, MIN_Z = -65.0D, MAX_Z = 66.0D;
    private static final double MARGIN = 0.35D;
    private static final BlockPos MARKER = new BlockPos(0, 1, 100);
    private static final int REPAIR_PER_TICK = 6000;
    private static final Logger LOG = LogManager.getLogger("ninjatools/arena");

    /** What each protected cell should hold: packed (x, y, z) world positions + the block state. Loaded once per run. */
    private static int[] cellX, cellY, cellZ;
    private static BlockState[] cellState;
    private static int repairAt;
    private static long repairedSince;
    private static boolean loadFailed;

    private ChuninArena() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ChuninArena::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(ChuninArena::onLivingTick);
        MinecraftForge.EVENT_BUS.addListener(ChuninArena::onBreak);
        MinecraftForge.EVENT_BUS.addListener(ChuninArena::onExplosion);
    }

    static boolean here(Level level) {
        return level.m_46472_() == ARENA;
    }

    /** To the middle of the arena floor, facing the main tower (Travel saves the way home first). */
    static void arrive(ServerPlayer p) {
        ServerLevel arena = p.m_20194_().m_129880_(ARENA);
        if (arena == null) {
            p.m_5661_(Component.m_237113_("The arena isn't there (ninjatools data missing)").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        build(arena);
        p.m_8999_(arena, 0.5D, 4.0D, 0.5D, 180.0F, 0.0F);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(10, 50, 20));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("CHUNIN EXAM ARENA").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("Final round").m_130940_(ChatFormatting.GRAY)));
        LOG.info("{} went to the Chunin arena", p.m_7755_().getString());
    }

    // ---- the wall ------------------------------------------------------------------------------------

    private static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!here(e.m_9236_())) {
            return;
        }
        double x = e.m_20185_(), z = e.m_20189_();
        double cx = Math.max(MIN_X + MARGIN, Math.min(MAX_X - MARGIN, x));
        double cz = Math.max(MIN_Z + MARGIN, Math.min(MAX_Z - MARGIN, z));
        if (cx == x && cz == z) {
            return;
        }
        Vec3 v = e.m_20184_();
        e.m_20334_(cx != x ? 0.0D : v.f_82479_, v.f_82480_, cz != z ? 0.0D : v.f_82481_);
        e.m_6034_(cx, e.m_20186_(), cz);
        if (e instanceof ServerPlayer p && (Math.abs(cx - x) > 1.0D || Math.abs(cz - z) > 1.0D)) {
            // The client normally holds its own player in; this is for lag, knockback and teleports.
            p.f_8906_.m_9774_(cx, p.m_20186_(), cz, p.m_146908_(), p.m_146909_());
        }
    }

    // ---- no destruction ------------------------------------------------------------------------------

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && here(level)) {
            event.setCanceled(true);
        }
    }

    private static void onExplosion(ExplosionEvent.Detonate event) {
        if (here(event.getLevel())) {
            event.getAffectedBlocks().clear();
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ServerLevel arena = event.getServer().m_129880_(ARENA);
        if (arena == null || arena.m_6907_().isEmpty()) {
            return;
        }
        build(arena);
        repair(arena);
    }

    private static void repair(ServerLevel level) {
        if (!load()) {
            return;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int n = cellState.length, fixed = 0;
        for (int k = 0; k < REPAIR_PER_TICK && n > 0; k++) {
            if (repairAt >= n) {
                repairAt = 0;
                if (repairedSince > 0) {
                    LOG.info("Repaired {} arena blocks", repairedSince);
                    repairedSince = 0;
                }
            }
            int i = repairAt++;
            pos.m_122178_(cellX[i], cellY[i], cellZ[i]);
            if (!level.m_46749_(pos)) {
                continue;
            }
            BlockState want = cellState[i];
            if (want.m_60795_()) {
                continue;  // empty in the build: whatever is placed there stays
            }
            if (level.m_8055_(pos).m_60734_() != want.m_60734_()) {
                level.m_7731_(pos, want, 2 | 16);
                fixed++;
            }
        }
        repairedSince += fixed;
    }

    // ---- the structure -------------------------------------------------------------------------------

    /** Pastes arena.nts once (marker: a sponge under the grass at MARKER), then starts its water. */
    private static void build(ServerLevel level) {
        if (level.m_8055_(MARKER).m_60713_(Blocks.f_50056_) || !load()) {
            return;
        }
        long start = System.currentTimeMillis();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int placed = 0;
        for (int i = 0; i < cellState.length; i++) {
            pos.m_122178_(cellX[i], cellY[i], cellZ[i]);
            level.m_7731_(pos, cellState[i], 2 | 16);
            placed++;
        }
        for (int[] k : kicks) {
            level.m_186469_(new BlockPos(k[0], k[1], k[2]), Fluids.f_76193_, 1);
        }
        level.m_7731_(MARKER, Blocks.f_50056_.m_49966_(), 2);
        LOG.info("Chunin arena built: {} blocks, {} water starts, {} ms", placed, kicks.size(), System.currentTimeMillis() - start);
    }

    private static final java.util.List<int[]> kicks = new ArrayList<>();

    /**
     * Reads arena.nts into the protected cells: every cell the structure sets to a block, plus the flat ground (bedrock,
     * dirt, grass at y0-3) wherever the structure leaves the world as it is.
     */
    private static synchronized boolean load() {
        if (cellState != null) {
            return true;
        }
        if (loadFailed) {
            return false;
        }
        try (InputStream raw = ChuninArena.class.getResourceAsStream(STRUCTURE)) {
            if (raw == null) {
                throw new IOException(STRUCTURE + " is missing from the jar");
            }
            DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw), 1 << 16));
            in.readFully(new byte[4]);
            int x0 = in.readInt(), y0 = in.readInt(), z0 = in.readInt(), sx = in.readInt(), sy = in.readInt(), sz = in.readInt();
            if (x0 != MIN_X || z0 != MIN_Z || x0 + sx != MAX_X || z0 + sz != MAX_Z) {
                LOG.warn("arena.nts box {} {} size {} {} doesn't match the wall", x0, z0, sx, sz);
            }
            int n = in.readInt();
            BlockState[] palette = new BlockState[n];
            for (int i = 0; i < n; i++) {
                palette[i] = FallsOfTruth.parse(in.readUTF());
            }
            BlockState dirt = FallsOfTruth.parse("minecraft:dirt");
            BlockState[] ground = {FallsOfTruth.parse("minecraft:bedrock"), dirt, dirt, FallsOfTruth.parse("minecraft:grass_block")};
            int runs = in.readInt();
            ArrayList<int[]> cells = new ArrayList<>();
            ArrayList<BlockState> states = new ArrayList<>();
            long cell = 0;
            for (int r = 0; r < runs; r++) {
                int len = FallsOfTruth.readVarInt(in), id = FallsOfTruth.readVarInt(in);
                for (int k = 0; k < len; k++, cell++) {
                    int z = (int) (cell % sz), y = (int) (cell / sz % sy), x = (int) (cell / ((long) sy * sz));
                    int wy = y0 + y;
                    BlockState s = id != 0 ? palette[id - 1] : wy >= 0 && wy < ground.length ? ground[wy] : null;
                    if (s == null || s.m_60795_() && id == 0) {
                        continue;
                    }
                    cells.add(new int[]{x0 + x, wy, z0 + z});
                    states.add(s);
                }
            }
            int nk = in.readInt();
            for (int i = 0; i < nk; i++) {
                kicks.add(new int[]{in.readInt(), in.readInt(), in.readInt()});
            }
            int m = cells.size();
            int[] cx = new int[m], cy = new int[m], cz = new int[m];
            for (int i = 0; i < m; i++) {
                int[] c = cells.get(i);
                cx[i] = c[0];
                cy[i] = c[1];
                cz[i] = c[2];
            }
            cellX = cx;
            cellY = cy;
            cellZ = cz;
            cellState = states.toArray(new BlockState[0]);
            LOG.info("Arena loaded: {} protected cells, {} palette states", m, n);
            return true;
        } catch (IOException | RuntimeException ex) {
            loadFailed = true;
            LOG.error("Could not load the Chunin arena", ex);
            return false;
        }
    }
}
