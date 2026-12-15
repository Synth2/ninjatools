package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.narutomod.item.ItemTenseigan;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Deque;
import java.util.UUID;

/**
 * The Moon (ninjatools:moon; data/ninjatools/dimension/moon.json, a flat world of gray dust over stone): low gravity
 * (GRAVITY of normal for every living thing, falls hurt FALL as much), craters dug into every new chunk (a grid of
 * CELL-block cells, each with a few craters of its own, so they line up across chunk borders), and Hamura's castle at
 * the middle (built the first time someone arrives). The sky (black, stars, Earth hanging overhead) is MoonClient.
 * Travel: with ShinobiCraft's Tenseigan on, the Dimension key takes you there and back home (Travel), or the Travel menu.
 * The Great Crater north of the castle has a shaft down into the HOLLOW moon (data dimension/hollow_moon.json:
 * overworld terrain under a golden artificial sun, one peaceful grassy biome), where the castle stands again as the
 * Otsutsuki palace, islands float overhead (island), and a light gate south of the palace leads back up.
 * Logged as "[ninjatools/moon]".
 *
 * SRG names: m_129880_ getLevel, m_135785_ ResourceKey.create, f_256858_ DIMENSION, m_46472_ dimension, m_135782_
 * location, m_8999_ ServerPlayer.teleportTo(level,...), m_6844_ getItemBySlot, m_41720_ getItem, m_21051_
 * getAttribute, m_22111_ getModifier, m_22118_ addTransientModifier, m_22120_ removeModifier, m_7731_ setBlock,
 * m_8055_ getBlockState, m_60713_ is(Block), m_49966_ defaultBlockState, m_7697_ ChunkAccess.getPos, m_45604_
 * getMinBlockX, m_45605_ getMinBlockZ, m_7328_ getSeed, m_8767_ sendParticles, m_6263_ playSound, m_128461_ getString,
 * m_128347_ putDouble, m_128459_ getDouble, m_128359_ putString, m_128441_ contains, m_128473_ remove.
 */
final class Moon {
    static final ResourceKey<Level> MOON = ResourceKey.m_135785_(Registries.f_256858_, new ResourceLocation("ninjatools", "moon"));
    /** The hollow moon (The Last): green land under an artificial sun, floating islands, the Otsutsuki palace. */
    static final ResourceKey<Level> HOLLOW = ResourceKey.m_135785_(Registries.f_256858_, new ResourceLocation("ninjatools", "hollow_moon"));
    /** The Great Crater on the surface, north of the castle: its shaft drops into the hollow moon. */
    private static final int SHAFT_Z = -110;
    private static final double SHAFT_RADIUS = 5.0D;
    private static final double BOWL_RADIUS = 18.0D;
    private static final int SHAFT_BOTTOM = 3;
    /** Back up from the hollow moon: the light gate south of the palace. */
    private static final int GATE_Z = 58;
    private static final int ISLAND_CELL = 112;
    /** The castle and Great Crater were checked (and built if missing) this server run. */
    private static boolean shaftChecked;
    private static final double GRAVITY = 0.4D;
    private static final float FALL = 0.35F;
    private static final int SURFACE = 63;
    private static final int CELL = 72;
    private static final double CASTLE_CLEAR = 60.0D;
    private static final int CHUNKS_PER_TICK = 4;
    private static final UUID GRAVITY_ID = UUID.fromString("3f6c9b2e-7d41-4a8e-b0c5-91e2d4a7f6c8");
    private static final Logger LOG = LogManager.getLogger("ninjatools/moon");
    private record Pending(ResourceKey<Level> dim, ChunkPos pos) {
    }

    private static final Deque<Pending> TO_CRATER = new java.util.concurrent.ConcurrentLinkedDeque<>();

    private Moon() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Moon::onChunkLoad);
        MinecraftForge.EVENT_BUS.addListener(Moon::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Moon::onLivingTick);
        MinecraftForge.EVENT_BUS.addListener(Moon::onFall);
    }

    /** On the surface (low gravity). */
    static boolean on(LivingEntity e) {
        return e.m_9236_().m_46472_() == MOON;
    }

    /** On the moon or inside it. */
    static boolean onOrIn(LivingEntity e) {
        return on(e) || e.m_9236_().m_46472_() == HOLLOW;
    }

    static boolean tenseigan(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof ItemTenseigan.Base;
    }

    /** Dimension key with the Tenseigan on: to the moon, or back home from it. */
    static void key(ServerPlayer p) {
        MinecraftServer server = p.m_20194_();
        ServerLevel moon = server == null ? null : server.m_129880_(MOON);
        if (moon == null) {
            p.m_5661_(Component.m_237113_("The moon isn't there (ninjatools data missing)").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        flash((ServerLevel) p.m_9236_(), p);
        if (onOrIn(p)) {
            Travel.goHome(p);
            flash((ServerLevel) p.m_9236_(), p);
            LOG.info("{} left the moon", p.m_7755_().getString());
            return;
        }
        Travel.saveHome(p);
        arrive(p);
    }

    /** To Hamura's castle (the way home is the caller's business: Travel). */
    static void arrive(ServerPlayer p) {
        ServerLevel moon = p.m_20194_().m_129880_(MOON);
        if (moon == null) {
            return;
        }
        buildCastle(moon, SURFACE + 1);
        buildShaft(moon);
        p.m_8999_(moon, 0.5D, SURFACE + 1.0D, 40.5D, 180.0F, 0.0F);
        flash(moon, p);
        p.m_5661_(Component.m_237113_("THE MOON - Hamura's castle").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        LOG.info("{} went to the moon", p.m_7755_().getString());
    }

    static void arriveHollow(ServerPlayer p) {
        ServerLevel hollow = p.m_20194_().m_129880_(HOLLOW);
        if (hollow != null) {
            enterHollow(hollow, p);
        }
    }

    private static void flash(ServerLevel level, ServerPlayer p) {
        level.m_8767_(ParticleTypes.f_123810_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 60, 0.5D, 1.0D, 0.5D, 0.3D);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11852_, SoundSource.PLAYERS, 1.0F, 0.6F);
    }

    // ---- low gravity -------------------------------------------------------------------------------

    private static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.m_9236_().f_46443_ || e.f_19797_ % 10 != 0) {
            return;
        }
        AttributeInstance g = e.m_21051_(ForgeMod.ENTITY_GRAVITY.get());
        if (g == null) {
            return;
        }
        boolean want = on(e);
        boolean has = g.m_22111_(GRAVITY_ID) != null;
        if (want && !has) {
            g.m_22118_(new AttributeModifier(GRAVITY_ID, "ninjatools moon gravity", GRAVITY - 1.0D, AttributeModifier.Operation.MULTIPLY_TOTAL));
        } else if (!want && has) {
            g.m_22120_(GRAVITY_ID);
        }
    }

    private static void onFall(LivingFallEvent event) {
        if (on(event.getEntity())) {
            event.setDistance(event.getDistance() * FALL);
        }
    }

    // ---- craters ------------------------------------------------------------------------------------

    private static void onChunkLoad(ChunkEvent.Load event) {
        if (event.isNewChunk() && event.getLevel() instanceof ServerLevel level
                && (level.m_46472_() == MOON || level.m_46472_() == HOLLOW)) {
            TO_CRATER.add(new Pending(level.m_46472_(), event.getChunk().m_7697_()));
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (int i = 0; i < CHUNKS_PER_TICK && !TO_CRATER.isEmpty(); i++) {
            Pending job = TO_CRATER.poll();
            ServerLevel level = event.getServer().m_129880_(job.dim());
            if (level == null) {
                continue;
            }
            if (job.dim() == MOON) {
                crater(level, job.pos());
            } else {
                island(level, job.pos());
            }
        }
        if (event.getServer().m_129921_() % 5 != 0) {
            return;
        }
        // Down the Great Crater's shaft, or up through the light gate.
        ServerLevel moon = event.getServer().m_129880_(MOON);
        ServerLevel hollow = event.getServer().m_129880_(HOLLOW);
        if (moon == null || hollow == null) {
            return;
        }
        // Players already on the moon (logged in there, or arrived before the crater existed): dig it now.
        if (!shaftChecked && !moon.m_6907_().isEmpty()) {
            shaftChecked = true;
            buildCastle(moon, SURFACE + 1);
            buildShaft(moon);
        }
        // Copies: sending someone to the other level changes these lists.
        for (ServerPlayer p : new java.util.ArrayList<>(moon.m_6907_())) {
            if (p.m_20186_() < SHAFT_BOTTOM + 8 && Math.hypot(p.m_20185_() - 0.5D, p.m_20189_() - SHAFT_Z - 0.5D) < SHAFT_RADIUS + 0.5D) {
                enterHollow(hollow, p);
            }
        }
        for (ServerPlayer p : new java.util.ArrayList<>(hollow.m_6907_())) {
            int gy = ground(hollow, 0, GATE_Z);
            if (Math.hypot(p.m_20185_() - 0.5D, p.m_20189_() - GATE_Z - 0.5D) < 1.6D && Math.abs(p.m_20186_() - gy) < 3.0D) {
                flash(hollow, p);
                p.m_8999_(moon, 0.5D, SURFACE + 1.0D, SHAFT_Z + BOWL_RADIUS + 4.5D, 180.0F, 0.0F);
                flash(moon, p);
                p.m_5661_(Component.m_237113_("Back on the surface").m_130940_(ChatFormatting.GRAY), true);
            }
        }
    }

    /** Top of the ground (or water) at x, z, generating the chunk if needed. */
    private static int ground(ServerLevel level, int x, int z) {
        level.m_6325_(x >> 4, z >> 4);
        return level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private static void enterHollow(ServerLevel hollow, ServerPlayer p) {
        int base = ground(hollow, 0, 0) + 1;
        buildCastle(hollow, base);
        buildGate(hollow);
        flash((ServerLevel) p.m_9236_(), p);
        p.m_8999_(hollow, 0.5D, base + 30.0D, 40.5D, 180.0F, 20.0F);
        p.m_7292_(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.f_19591_, 200, 0));
        flash(hollow, p);
        p.m_5661_(Component.m_237113_("THE HOLLOW MOON").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        LOG.info("{} entered the hollow moon", p.m_7755_().getString());
    }

    /** Floating islands over the hollow moon: one per ISLAND_CELL cell or so, a grassy top over a rocky cone. */
    private static void island(ServerLevel level, ChunkPos chunk) {
        long seed = level.m_7328_() ^ 0x1515L;
        int x0 = chunk.m_45604_();
        int z0 = chunk.m_45605_();
        BlockState grass = Blocks.f_50440_.m_49966_();
        BlockState dirt = Blocks.f_50493_.m_49966_();
        BlockState stone = Blocks.f_50069_.m_49966_();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int cx0 = Math.floorDiv(x0, ISLAND_CELL);
        int cz0 = Math.floorDiv(z0, ISLAND_CELL);
        for (int cx = cx0 - 1; cx <= cx0 + 1; cx++) {
            for (int cz = cz0 - 1; cz <= cz0 + 1; cz++) {
                long h = hash(cx, cz, seed);
                if (unit(h, 0) > 0.55D) {
                    continue;
                }
                double ix = cx * ISLAND_CELL + 20 + unit(h, 1) * (ISLAND_CELL - 40);
                double iz = cz * ISLAND_CELL + 20 + unit(h, 2) * (ISLAND_CELL - 40);
                double r = 8.0D + unit(h, 3) * 16.0D;
                int iy = 190 + (int) (unit(h, 4) * 50);
                if (Math.hypot(ix, iz) < 50.0D) {
                    continue;
                }
                for (int dx = 0; dx < 16; dx++) {
                    for (int dz = 0; dz < 16; dz++) {
                        int x = x0 + dx;
                        int z = z0 + dz;
                        double d = Math.hypot(x + 0.5D - ix, z + 0.5D - iz) / r;
                        if (d >= 1.0D) {
                            continue;
                        }
                        int top = iy + (int) Math.round((1.0D - d * d) * 2.0D);
                        int bottom = iy - (int) Math.round(Math.pow(1.0D - d, 1.3D) * r * 0.9D) - 1;
                        for (int y = bottom; y <= top; y++) {
                            BlockState state = y == top ? grass : y >= top - 3 ? dirt : stone;
                            level.m_7731_(pos.m_122178_(x, y, z), state, 2 | 16);
                        }
                    }
                }
            }
        }
    }

    /** The Great Crater: a bowl with a shaft at its heart, ringed with lights, all the way down to the hollow moon. */
    private static void buildShaft(ServerLevel moon) {
        if (moon.m_8055_(new BlockPos(0, SURFACE + 1, SHAFT_Z + (int) SHAFT_RADIUS + 1)).m_60713_(Blocks.f_50386_)) {
            return;
        }
        BlockState air = Blocks.f_50016_.m_49966_();
        BlockState rock = Blocks.f_50334_.m_49966_();
        BlockState lantern = Blocks.f_50386_.m_49966_();
        for (int x = -(int) BOWL_RADIUS - 1; x <= BOWL_RADIUS + 1; x++) {
            for (int z = -(int) BOWL_RADIUS - 1; z <= BOWL_RADIUS + 1; z++) {
                double d = Math.hypot(x, z);
                if (d > BOWL_RADIUS) {
                    continue;
                }
                int top = d < SHAFT_RADIUS ? SHAFT_BOTTOM : SURFACE - (int) Math.round((BOWL_RADIUS - d) * 0.6D);
                for (int y = top; y <= SURFACE + 4; y++) {
                    moon.m_7731_(new BlockPos(x, y, SHAFT_Z + z), air, 2);
                }
                if (d >= SHAFT_RADIUS) {
                    moon.m_7731_(new BlockPos(x, top - 1, SHAFT_Z + z), rock, 2);
                }
            }
        }
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2.0D * i / 16.0D;
            int x = (int) Math.round(Math.cos(a) * (SHAFT_RADIUS + 1.0D));
            int z = (int) Math.round(Math.sin(a) * (SHAFT_RADIUS + 1.0D));
            moon.m_7731_(new BlockPos(x, ground(moon, x, SHAFT_Z + z) - 1, SHAFT_Z + z), lantern, 2);
        }
        moon.m_7731_(new BlockPos(0, SURFACE + 1, SHAFT_Z + (int) SHAFT_RADIUS + 1), lantern, 2);
        LOG.info("Great Crater dug at 0, {}", SHAFT_Z);
    }

    /** The light gate south of the palace: a ring of pillars around a beam; step in to go back up. */
    private static void buildGate(ServerLevel hollow) {
        int gy = ground(hollow, 0, GATE_Z);
        if (hollow.m_8055_(new BlockPos(0, gy - 1, GATE_Z)).m_60713_(Blocks.f_50386_)) {
            return;
        }
        BlockState pillar = Blocks.f_50283_.m_49966_();
        BlockState rod = Blocks.f_50489_.m_49966_();
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2.0D * i / 8.0D;
            int x = (int) Math.round(Math.cos(a) * 3.0D);
            int z = GATE_Z + (int) Math.round(Math.sin(a) * 3.0D);
            int y = ground(hollow, x, z);
            box(hollow, x, y, z, x, y + 3, z, pillar);
            set(hollow, x, y + 4, z, rod);
        }
        set(hollow, 0, gy - 1, GATE_Z, Blocks.f_50386_.m_49966_());
    }

    private static long hash(long a, long b, long seed) {
        long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return h;
    }

    private static double unit(long h, int k) {
        return ((hash(h, k, 0x51ED27L) >>> 11) & ((1L << 53) - 1)) / (double) (1L << 53);
    }

    /** Digs this chunk's part of every crater around it (bowls with raised rims, a darker floor), and speckles the dust. */
    private static void crater(ServerLevel level, ChunkPos chunk) {
        long seed = level.m_7328_();
        int x0 = chunk.m_45604_();
        int z0 = chunk.m_45605_();
        // Craters of the cells around this chunk: center x, z, radius.
        double[][] craters = new double[64][];
        int n = 0;
        int cx0 = Math.floorDiv(x0, CELL);
        int cz0 = Math.floorDiv(z0, CELL);
        for (int cx = cx0 - 1; cx <= cx0 + 1; cx++) {
            for (int cz = cz0 - 1; cz <= cz0 + 1; cz++) {
                long h = hash(cx, cz, seed);
                int count = 2 + (int) (unit(h, 0) * 4);
                for (int k = 0; k < count && n < craters.length; k++) {
                    double x = cx * CELL + unit(h, 1 + k * 3) * CELL;
                    double z = cz * CELL + unit(h, 2 + k * 3) * CELL;
                    double r = k == 0 ? 8.0D + Math.pow(unit(h, 3 + k * 3), 2) * 22.0D : 2.5D + unit(h, 3 + k * 3) * 6.0D;
                    if (Math.hypot(x, z) - r * 1.4D < CASTLE_CLEAR) {
                        continue;
                    }
                    craters[n++] = new double[] {x, z, r};
                }
            }
        }
        BlockState dust = Blocks.f_50514_.m_49966_();
        BlockState light = Blocks.f_50506_.m_49966_();
        BlockState[] floor = {Blocks.f_50334_.m_49966_(), Blocks.f_152496_.m_49966_(), Blocks.f_49994_.m_49966_()};
        BlockState air = Blocks.f_50016_.m_49966_();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx;
                int z = z0 + dz;
                double depth = 0.0D;
                double rim = 0.0D;
                for (int i = 0; i < n; i++) {
                    double[] c = craters[i];
                    double d = Math.hypot(x + 0.5D - c[0], z + 0.5D - c[1]);
                    if (d < c[2]) {
                        depth = Math.max(depth, c[2] * 0.4D * (1.0D - (d / c[2]) * (d / c[2])) + 1.0D);
                    } else if (d < c[2] * 1.4D) {
                        rim = Math.max(rim, c[2] * 0.12D * (1.0D - (d - c[2]) / (c[2] * 0.4D)));
                    }
                }
                long h = hash(x, z, seed ^ 0x77L);
                if (depth > 0.0D) {
                    int top = SURFACE - (int) Math.round(depth);
                    for (int y = top + 1; y <= SURFACE; y++) {
                        level.m_7731_(pos.m_122178_(x, y, z), air, 2 | 16);
                    }
                    level.m_7731_(pos.m_122178_(x, top, z), floor[(int) (unit(h, 0) * floor.length)], 2 | 16);
                } else if (rim >= 0.5D) {
                    int top = SURFACE + (int) Math.round(rim);
                    for (int y = SURFACE + 1; y <= top; y++) {
                        level.m_7731_(pos.m_122178_(x, y, z), dust, 2 | 16);
                    }
                } else if (unit(h, 1) < 0.08D) {
                    level.m_7731_(pos.m_122178_(x, SURFACE, z), unit(h, 2) < 0.5D ? light : floor[0], 2 | 16);
                }
            }
        }
    }

    // ---- Hamura's castle --------------------------------------------------------------------------

    private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
        level.m_7731_(new BlockPos(x, y, z), state, 2);
    }

    private static void box(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    set(level, x, y, z, state);
                }
            }
        }
    }

    /** A square ring (walls) around the middle, `half` out, from y0 to y1. */
    private static void ring(ServerLevel level, int half, int y0, int y1, BlockState state) {
        for (int y = y0; y <= y1; y++) {
            for (int i = -half; i <= half; i++) {
                set(level, i, y, -half, state);
                set(level, i, y, half, state);
                set(level, -half, y, i, state);
                set(level, half, y, i, state);
            }
        }
    }

    /** A sweeping roof: wide eaves at `y` (dark trim), stepping in as it rises. Returns the top y. */
    private static int roof(ServerLevel level, int eaves, int top, int y) {
        BlockState tiles = Blocks.f_152559_.m_49966_();
        BlockState trim = Blocks.f_50379_.m_49966_();
        int half = eaves;
        while (half >= top) {
            box(level, -half, y, -half, half, y, half, tiles);
            ring(level, half, y, y, trim);
            half--;
            y++;
        }
        return y;
    }

    /**
     * Hamura's castle (The Last), built once at the middle of the moon: a stone terrace with a white outer wall and a
     * gate, and a three-tiered white keep under dark tiled roofs, lit by sea lanterns.
     */
    private static void buildCastle(ServerLevel level, int base) {
        if (level.m_8055_(new BlockPos(0, base + 40, 0)).m_60713_(Blocks.f_50386_)) {
            return;
        }
        LOG.info("Building Hamura's castle");
        BlockState air = Blocks.f_50016_.m_49966_();
        BlockState terrace = Blocks.f_50387_.m_49966_();
        BlockState edge = Blocks.f_50222_.m_49966_();
        BlockState white = Blocks.f_50472_.m_49966_();
        BlockState pillar = Blocks.f_50283_.m_49966_();
        BlockState band = Blocks.f_50379_.m_49966_();
        BlockState lantern = Blocks.f_50386_.m_49966_();
        BlockState floor = Blocks.f_50470_.m_49966_();
        // Clear the space, then the terrace (three steps up on the south side).
        box(level, -26, base, -26, 26, base + 45, 26, air);
        box(level, -22, base, -22, 22, base + 2, 22, terrace);
        ring(level, 22, base, base + 2, edge);
        for (int s = 0; s < 3; s++) {
            box(level, -3, base, 23 + s, 3, base + 1 - s, 23 + s, edge);
        }
        // Outer wall with a gate, lanterns on top.
        int wy = base + 3;
        ring(level, 20, wy, wy + 4, white);
        ring(level, 20, wy + 5, wy + 5, band);
        box(level, -2, wy, 20, 2, wy + 3, 20, air);
        for (int i = -20; i <= 20; i += 8) {
            set(level, i, wy + 6, -20, lantern);
            set(level, i, wy + 6, 20, lantern);
            set(level, -20, wy + 6, i, lantern);
            set(level, 20, wy + 6, i, lantern);
        }
        for (int[] c : new int[][] {{-20, -20}, {20, -20}, {-20, 20}, {20, 20}}) {
            box(level, c[0], wy, c[1], c[0], wy + 7, c[1], pillar);
            set(level, c[0], wy + 8, c[1], lantern);
        }
        // Gate posts.
        box(level, -3, wy, 20, -3, wy + 6, 20, pillar);
        box(level, 3, wy, 20, 3, wy + 6, 20, pillar);
        box(level, -4, wy + 7, 20, 4, wy + 7, 20, band);
        // The keep: three tiers.
        int y = wy;
        box(level, -9, y - 1, -9, 9, y - 1, 9, floor);
        ring(level, 9, y, y + 7, white);
        ring(level, 9, y + 3, y + 3, band);
        box(level, -1, y, 9, 1, y + 3, 9, air);
        for (int i = -6; i <= 6; i += 4) {
            box(level, i, y + 5, -9, i, y + 6, -9, lantern);
            box(level, i, y + 5, 9, i, y + 6, 9, lantern);
            box(level, -9, y + 5, i, -9, y + 6, i, lantern);
            box(level, 9, y + 5, i, 9, y + 6, i, lantern);
        }
        y = roof(level, 12, 7, y + 8);
        ring(level, 6, y, y + 5, white);
        ring(level, 6, y + 2, y + 2, band);
        y = roof(level, 9, 4, y + 6);
        ring(level, 4, y, y + 4, white);
        y = roof(level, 7, 0, y + 5);
        box(level, 0, y, 0, 0, y + 2, 0, pillar);
        set(level, 0, base + 40, 0, lantern);
        if (y + 3 < base + 40) {
            box(level, 0, y + 3, 0, 0, base + 39, 0, pillar);
        }
        LOG.info("Hamura's castle built, top at y={}", base + 40);
    }
}
