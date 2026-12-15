package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.entity.EntityBijuManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

/**
 * The Falls of Truth (Island Turtle): ninjatools:falls_of_truth, a sea with one jungle island at x = OX. The island is
 * generated offline by tools/falls/gen.py (a jungle island, a mountain with the falls pouring from a river at its top
 * into a pool, the meditation rock, a gallery behind the falls, and the Tailed Beast Temple inside the mountain) and
 * stored as data/ninjatools/structures/falls.nts, which buildIsland pastes once. The shrine's glowing door leads to the
 * white space (buildWhite), a dark doorway there leads back. Reached from the Travel menu (Travel). (Version 4.98.0 built a plainer island at x = 0; it is left there,
 * and anyone found near it is moved to the new one.)
 * Sit on the rock (sneak MEDITATE ticks) and your Dark Self (DarkSelf) comes out of the falls to fight you. Beat it
 * as a jinchuriki and you master your beast (MASTERY_KEY, kept for good): BeastPassives run at cloak strength all the
 * time. Logged as "[ninjatools/falls]".
 *
 * SRG names: m_129880_ getLevel, m_129783_ overworld, m_220360_ getSharedSpawnPos, m_8999_ ServerPlayer.teleportTo,
 * m_7731_ setBlock, m_8055_ getBlockState, m_60713_ is, m_49966_ defaultBlockState, m_61124_ setValue, m_6907_
 * players, m_7967_ addFreshEntity, m_20615_ create, m_6144_ isShiftKeyDown, m_20704_ Builder.of, m_20699_ sized,
 * m_20702_ clientTrackingRange, m_20712_ build, m_22265_ build(attributes), m_129921_ getTickCount, m_213846_ sendSystemMessage,
 * m_49965_ getStateDefinition, m_61081_ StateDefinition.getProperty, m_6215_ Property.getValue(String), m_122178_ MutableBlockPos.set,
 * m_186469_ scheduleTick(pos, fluid, delay), f_76193_ Fluids.WATER, m_5661_ displayClientMessage, f_50542_ WHITE_CONCRETE,
 * f_152480_ LIGHT, f_152555_ POLISHED_DEEPSLATE, f_152559_ DEEPSLATE_TILES, f_11736_ BEACON_ACTIVATE.
 */
final class FallsOfTruth {
    static final ResourceKey<Level> FALLS = ResourceKey.m_135785_(Registries.f_256858_, new ResourceLocation("ninjatools", "falls_of_truth"));
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "ninjatools");
    static final RegistryObject<EntityType<DarkSelf>> DARK_SELF = ENTITIES.register("dark_self",
            () -> EntityType.Builder.<DarkSelf>m_20704_(DarkSelf::new, MobCategory.MISC).m_20699_(0.6F, 1.8F).m_20702_(10).m_20712_("dark_self"));
    private static final String KEPT = "PlayerPersisted";
    private static final String MASTERY_KEY = "ninjatools_beast_mastery";
    /** Island centre x; everything below is relative to it (z and y are absolute). Matches tools/falls/gen.py. */
    static final int OX = 4096;
    private static final String STRUCTURE = "/data/ninjatools/structures/falls.nts";
    /** Top of the meditation rock and of the ground around the pool; you stand at TOP + 1. */
    private static final int TOP = 58;
    private static final int ARRIVE_Y = 59;
    private static final int ROCK_Z = -16;
    /** The falls drop down this z, x -5..5, into the pool (surface y 57). */
    private static final int FALLS_Z = -30;
    /** The rock shelf beside the falls, where the Dark Self steps out. */
    private static final double SHELF_X = 10.5, SHELF_Z = -27.5;
    /** The Tailed Beast Temple: the hall (x -28..28, z -103..-40) and the glowing door of its shrine. */
    private static final int HALL_Z = -40;
    private static final int DOOR_Y = 64, DOOR_Z = -81;
    /** The white space: floor y, half width, z range, height. */
    private static final int WHITE_Y = 170, WHITE_R = 30, WHITE_Z1 = 270, WHITE_Z2 = 330, WHITE_H = 30;
    private static final Map<UUID, Integer> DOOR_WAIT = new HashMap<>();
    private static final int MEDITATE = 60;
    private static final Logger LOG = LogManager.getLogger("ninjatools/falls");
    private static final Map<UUID, Integer> SITTING = new HashMap<>();
    private static final Map<UUID, DarkSelf> FIGHTS = new HashMap<>();
    private static final java.util.Set<UUID> IN_TEMPLE = new java.util.HashSet<>();

    private FallsOfTruth() {
    }

    static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener(FallsOfTruth::onAttributes);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(FallsOfTruth::onServerTick);
    }

    private static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(DARK_SELF.get(), DarkSelf.attributes().m_22265_());
    }

    static boolean mastered(ServerPlayer p) {
        return p.getPersistentData().m_128469_(KEPT).m_128471_(MASTERY_KEY);
    }

    private static boolean here(ServerPlayer p) {
        return p.m_9236_().m_46472_() == FALLS;
    }

    /** To the island (Travel saves the way home first). */
    static void arrive(ServerPlayer p) {
        ServerLevel falls = p.m_20194_().m_129880_(FALLS);
        if (falls == null) {
            return;
        }
        buildIsland(falls);
        p.m_8999_(falls, OX + 0.5D, ARRIVE_Y, 40.5D, 180.0F, -8.0F);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("THE FALLS OF TRUTH").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD)));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("Sit on the rock in the pool (sneak) to face yourself. The temple is behind the falls")
                .m_130940_(ChatFormatting.GRAY)));
        LOG.info("{} went to the Falls of Truth", p.m_7755_().getString());
    }

    /** Straight into the temple's hall, at the end of the tunnel. */
    static void toTemple(ServerPlayer p) {
        ServerLevel falls = p.m_20194_().m_129880_(FALLS);
        if (falls == null) {
            return;
        }
        buildIsland(falls);
        p.m_8999_(falls, OX + 0.5D, TOP + 1.0D, HALL_Z - 3.5D, 180.0F, 0.0F);
    }

    // ---- the white space behind the shrine's door -------------------------------------------------------

    /** Through the glowing door: an empty white room far from the island (x OX-30..OX+30, z WHITE_Z1..WHITE_Z2). */
    private static void toWhite(ServerLevel falls, ServerPlayer p) {
        buildWhite(falls);
        Travel.flash(p);
        p.m_8999_(falls, OX + 0.5D, WHITE_Y + 1.0D, WHITE_Z2 - 8.5D, 180.0F, 0.0F);
        falls.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11736_, SoundSource.PLAYERS, 0.7F, 1.4F);
        LOG.info("{} went through the door into the white space", p.m_7755_().getString());
    }

    private static void fromWhite(ServerLevel falls, ServerPlayer p) {
        p.m_8999_(falls, OX + 0.5D, TOP + 4.0D, DOOR_Z + 3.5D, 0.0F, 0.0F);
        Travel.flash(p);
        LOG.info("{} came back out of the white space", p.m_7755_().getString());
    }

    private static void buildWhite(ServerLevel level) {
        if (level.m_8055_(new BlockPos(OX, WHITE_Y, (WHITE_Z1 + WHITE_Z2) / 2)).m_60713_(Blocks.f_50542_)) {
            return;
        }
        BlockState white = Blocks.f_50542_.m_49966_();
        BlockState dark = Blocks.f_152559_.m_49966_();
        BlockState rim = Blocks.f_152555_.m_49966_();
        BlockState light = Blocks.f_152480_.m_49966_();
        BlockState air = Blocks.f_50016_.m_49966_();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int top = WHITE_Y + WHITE_H;
        for (int x = -WHITE_R - 1; x <= WHITE_R + 1; x++) {
            for (int z = WHITE_Z1 - 1; z <= WHITE_Z2 + 1; z++) {
                for (int y = WHITE_Y; y <= top; y++) {
                    boolean shell = y == WHITE_Y || y == top || Math.abs(x) == WHITE_R + 1 || z == WHITE_Z1 - 1 || z == WHITE_Z2 + 1;
                    boolean lit = !shell && (y == WHITE_Y + 1 || y == top - 1) && Math.floorMod(x, 4) == 0 && Math.floorMod(z, 4) == 0;
                    level.m_7731_(pos.m_122178_(OX + x, y, z), shell ? white : lit ? light : air, 2);
                }
            }
        }
        // The dark doorway back: a recess in the south wall, lined with the temple's stone.
        for (int x = -2; x <= 2; x++) {
            for (int y = WHITE_Y; y <= WHITE_Y + 6; y++) {
                for (int z = WHITE_Z2 + 1; z <= WHITE_Z2 + 4; z++) {
                    boolean hole = Math.abs(x) <= 1 && y > WHITE_Y && y <= WHITE_Y + 5 && z <= WHITE_Z2 + 3;
                    level.m_7731_(pos.m_122178_(OX + x, y, z), hole ? air : (y == WHITE_Y || z == WHITE_Z2 + 4 ? dark : rim), 2);
                }
            }
        }
        LOG.info("White space built");
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ServerLevel falls = event.getServer().m_129880_(FALLS);
        if (falls == null || falls.m_6907_().isEmpty()) {
            return;
        }
        buildIsland(falls);
        // Mist where the falls hit the pool; the temple door glows.
        if (event.getServer().m_129921_() % 3 == 0) {
            falls.m_8767_(ParticleTypes.f_123796_, OX + 0.5D, TOP + 0.5D, FALLS_Z + 0.5D, 6, 3.5D, 0.6D, 0.8D, 0.02D);
            falls.m_8767_(ParticleTypes.f_123769_, OX + 0.5D, TOP, FALLS_Z + 0.5D, 8, 3.5D, 0.2D, 0.8D, 0.1D);
            falls.m_8767_(ParticleTypes.f_123760_, OX + 0.5D, DOOR_Y, DOOR_Z + 1.2D, 6, 1.0D, 1.6D, 0.2D, 0.3D);
        }
        for (ServerPlayer p : new ArrayList<>(falls.m_6907_())) {
            // Left over at the old 4.98.0 island: over to the new one.
            if (Math.abs(p.m_20185_() - OX) > 600.0D) {
                p.m_8999_(falls, OX + 0.5D, ARRIVE_Y, 40.5D, 180.0F, -8.0F);
                LOG.info("Moved {} from the old island to the new one", p.m_7755_().getString());
                continue;
            }
            boolean temple = Math.abs(p.m_20185_() - OX) < 29.0D && p.m_20189_() < HALL_Z + 1 && p.m_20189_() > -104.0D && p.m_20186_() < 95.0D;
            if (temple && IN_TEMPLE.add(p.m_20148_())) {
                p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(10, 50, 20));
                p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("TAILED BEAST TEMPLE").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
                p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("").m_130940_(ChatFormatting.GRAY)));
                LOG.info("{} entered the Tailed Beast Temple", p.m_7755_().getString());
            } else if (!temple && p.m_20189_() > HALL_Z + 6) {
                IN_TEMPLE.remove(p.m_20148_());
            }
            // The shrine's glowing door, and the dark doorway back out of the white space.
            int now = event.getServer().m_129921_();
            if (now >= DOOR_WAIT.getOrDefault(p.m_20148_(), 0)) {
                double dx = Math.abs(p.m_20185_() - OX - 0.5D);
                boolean inDoor = dx < 1.6D && p.m_20189_() < DOOR_Z + 1.6D && p.m_20189_() > DOOR_Z - 0.5D
                        && p.m_20186_() > TOP + 3.5D && p.m_20186_() < TOP + 6.0D;
                boolean outDoor = dx < 1.6D && p.m_20189_() > WHITE_Z2 + 0.6D && p.m_20189_() < WHITE_Z2 + 4.0D
                        && p.m_20186_() > WHITE_Y && p.m_20186_() < WHITE_Y + 6.0D;
                if (inDoor || outDoor) {
                    DOOR_WAIT.put(p.m_20148_(), now + 40);
                    if (inDoor) {
                        toWhite(falls, p);
                    } else {
                        fromWhite(falls, p);
                    }
                    continue;
                }
            }
            DarkSelf fight = FIGHTS.get(p.m_20148_());
            if (fight != null && fight.m_6084_()) {
                continue;
            }
            FIGHTS.remove(p.m_20148_());
            boolean onRock = Math.abs(p.m_20185_() - OX - 0.5D) < 1.6D && Math.abs(p.m_20189_() - ROCK_Z - 0.5D) < 1.6D
                    && Math.abs(p.m_20186_() - (TOP + 1)) < 1.0D;
            if (!onRock || !p.m_6144_()) {
                SITTING.remove(p.m_20148_());
                continue;
            }
            int t = SITTING.merge(p.m_20148_(), 1, Integer::sum);
            if (t % 10 == 0) {
                falls.m_8767_(ParticleTypes.f_123810_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 3, 0.4D, 0.4D, 0.4D, 0.01D);
                p.m_5661_(Component.m_237113_("Meditating" + ".".repeat(t / 20 + 1)).m_130940_(ChatFormatting.AQUA), true);
            }
            if (t >= MEDITATE) {
                SITTING.remove(p.m_20148_());
                summon(falls, p);
            }
        }
    }

    /** Out of the falls: your Dark Self. */
    private static void summon(ServerLevel falls, ServerPlayer p) {
        DarkSelf dark = DARK_SELF.get().m_20615_(falls);
        if (dark == null) {
            return;
        }
        dark.m_6021_(OX + SHELF_X, TOP + 1.0D, SHELF_Z);
        dark.mirror(p);
        falls.m_7967_(dark);
        FIGHTS.put(p.m_20148_(), dark);
        falls.m_8767_(ParticleTypes.f_123765_, OX + SHELF_X, TOP + 1.5D, SHELF_Z, 80, 0.6D, 1.0D, 0.6D, 0.05D);
        falls.m_6263_(null, OX + SHELF_X, TOP, SHELF_Z, SoundEvents.f_215771_, SoundSource.HOSTILE, 1.0F, 0.5F);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(5, 40, 15));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("DARK " + p.m_7755_().getString().toUpperCase())
                .m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD)));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("\"Who do you think you are?\"").m_130940_(ChatFormatting.GRAY)));
        LOG.info("{} faces their Dark Self", p.m_7755_().getString());
    }

    /** The Dark Self falls to you. */
    static void defeated(ServerPlayer p) {
        FIGHTS.remove(p.m_20148_());
        int tails;
        try {
            tails = EntityBijuManager.getTails(p);
        } catch (RuntimeException ex) {
            tails = 0;
        }
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("TRUTH ACCEPTED").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        if (tails <= 0) {
            p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("Come back as a jinchuriki to master a tailed beast")
                    .m_130940_(ChatFormatting.GRAY)));
        } else if (mastered(p)) {
            p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("Your beast's power is already yours").m_130940_(ChatFormatting.GRAY)));
        } else {
            CompoundTag data = p.getPersistentData();
            CompoundTag kept = data.m_128469_(KEPT);
            kept.m_128379_(MASTERY_KEY, true);
            data.m_128365_(KEPT, kept);
            p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("BEAST CONTROL: your beast's passive is always at full power")
                    .m_130940_(ChatFormatting.YELLOW)));
            p.m_213846_(Component.m_237113_("You accepted your dark side. Your tailed beast's passive now works at cloak strength all the time.")
                    .m_130940_(ChatFormatting.GOLD));
        }
        LOG.info("{} beat their Dark Self (tails {}, mastered {})", p.m_7755_().getString(), tails, mastered(p));
    }

    // ---- the island ----------------------------------------------------------------------------------

    /** Pastes falls.nts once (marker: a sponge at (OX, 1, 0)), then starts the falls flowing. */
    private static void buildIsland(ServerLevel level) {
        BlockPos marker = new BlockPos(OX, 1, 0);
        if (level.m_8055_(marker).m_60713_(Blocks.f_50056_)) {
            return;
        }
        long start = System.currentTimeMillis();
        LOG.info("Building the Falls of Truth from {}", STRUCTURE);
        try (InputStream raw = FallsOfTruth.class.getResourceAsStream(STRUCTURE)) {
            if (raw == null) {
                LOG.error("{} is missing from the jar", STRUCTURE);
                return;
            }
            DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw), 1 << 16));
            byte[] magic = new byte[4];
            in.readFully(magic);
            int x0 = in.readInt(), y0 = in.readInt(), z0 = in.readInt(), sx = in.readInt(), sy = in.readInt(), sz = in.readInt();
            int n = in.readInt();
            BlockState[] palette = new BlockState[n];
            for (int i = 0; i < n; i++) {
                palette[i] = parse(in.readUTF());
            }
            int runs = in.readInt();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            long cell = 0;
            int placed = 0;
            for (int r = 0; r < runs; r++) {
                int len = readVarInt(in), id = readVarInt(in);
                if (id == 0) {
                    cell += len;
                    continue;
                }
                BlockState state = palette[id - 1];
                for (int k = 0; k < len; k++, cell++) {
                    int z = (int) (cell % sz), y = (int) (cell / sz % sy), x = (int) (cell / ((long) sy * sz));
                    pos.m_122178_(OX + x0 + x, y0 + y, z0 + z);
                    level.m_7731_(pos, state, 2 | 16);
                    placed++;
                }
            }
            int kicks = in.readInt();
            for (int i = 0; i < kicks; i++) {
                BlockPos k = new BlockPos(OX + in.readInt(), in.readInt(), in.readInt());
                level.m_186469_(k, Fluids.f_76193_, 1);
            }
            level.m_7731_(marker, Blocks.f_50056_.m_49966_(), 2);
            LOG.info("Falls of Truth built: {} blocks, {} palette states, {} water starts, {} ms", placed, n, kicks,
                    System.currentTimeMillis() - start);
        } catch (IOException | RuntimeException ex) {
            LOG.error("Could not build the Falls of Truth", ex);
        }
    }

    static int readVarInt(DataInputStream in) throws IOException {
        int v = 0, shift = 0, b;
        do {
            b = in.readUnsignedByte();
            v |= (b & 0x7F) << shift;
            shift += 7;
        } while ((b & 0x80) != 0);
        return v;
    }

    /** "minecraft:jungle_log[axis=y]" -> the block state (unknown blocks: air, unknown properties: left as default). */
    static BlockState parse(String s) {
        int br = s.indexOf('[');
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(br < 0 ? s : s.substring(0, br)));
        if (block == null) {
            LOG.warn("Unknown block {}", s);
            return Blocks.f_50016_.m_49966_();
        }
        BlockState state = block.m_49966_();
        if (br >= 0) {
            for (String kv : s.substring(br + 1, s.length() - 1).split(",")) {
                String[] p = kv.split("=");
                Property<?> prop = block.m_49965_().m_61081_(p[0]);
                if (prop == null) {
                    LOG.warn("Unknown property {} in {}", p[0], s);
                    continue;
                }
                state = with(state, prop, p[1]);
            }
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> prop, String value) {
        return prop.m_6215_(value).map(v -> state.m_61124_(prop, v)).orElse(state);
    }
}
