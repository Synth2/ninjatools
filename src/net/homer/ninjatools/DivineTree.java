package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import net.narutomod.CustomAnimations;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * The Sword of Nunoboko's Ultimate (Ultimates.CREATION's id, renamed): DIVINE TREE (the user's Ten Tails pick, replacing
 * the "Creation of All Things" land spiral they found lame; the sword stays). You plant the sword in the ground and the
 * God Tree's roots answer: drawn (DivineTreeClient: bark-textured tubes, like the Water Spiral's drawn style)
 * - the trunk rises behind you, a bud at its top;
 * - ROOTS_EACH roots per enemy within RANGE (up to MAX_TARGETS) burst out of the ground round them, race to them and
 *   coil round them into cocoons (held: ShinobiCraft's Paralysis, pinned);
 * - for DRAIN ticks the cocoons drain them: life (raw DRAIN_RAW every DRAIN_EVERY, half of it healing you) and chakra
 *   (DRAIN_CHAKRA of theirs to you each time);
 * - then they crush (CRUSH_RAW) and wither, and the bud blooms.
 * Logged as "[ninjatools/divinetree]".
 *
 * SRG names: m_6924_ getHeight, m_6021_ teleportTo, m_20334_ setDeltaMovement, f_19864_ hurtMarked, m_5634_ heal,
 * m_8767_ sendParticles, m_45976_ getEntitiesOfClass, m_7307_ isAlliedTo.
 */
final class DivineTree {
    private static final Logger LOG = LogManager.getLogger("ninjatools/divinetree");
    private static final double RANGE = 40.0D;
    private static final int MAX_TARGETS = 12;
    /** Caught anywhere under the tree too (it caught no one when nobody was near you: "it literally does nothing"). */
    private static final double TREE_REACH = 110.0D;
    /** Afterwards the tree lives on this long, draining everyone near it every LIVING_EVERY. */
    private static final int LIVING = 1200;
    private static final int LIVING_EVERY = 40;
    private static final double LIVING_REACH = 100.0D;
    private static final float LIVING_RAW = 6.0F;
    private static final int ROOTS_EACH = 3;
    /** Timeline (ticks): roots burst, reach them, the cocoons close, the drain, the crush. */
    static final int BURST = 8;
    static final int REACH = 14;
    static final int WRAP = 10;
    static final int DRAIN = 60;
    static final int WITHER = 16;
    static final int LIFE = BURST + REACH + WRAP + DRAIN + WITHER;
    private static final int DRAIN_EVERY = 5;
    private static final float DRAIN_RAW = 7.0F;
    private static final double DRAIN_CHAKRA = 0.03D;
    private static final float CRUSH_RAW = 70.0F;
    private static final double SEEN = 192.0D;

    private static final class Ult {
        final ServerPlayer p;
        final ServerLevel level;
        final List<LivingEntity> caught = new ArrayList<>();
        final List<Vec3> pins = new ArrayList<>();
        /** Every block to place, with the tick it goes in (sorted as they're added per part, then by tick). */
        final List<BlockPos> placePos = new ArrayList<>();
        final List<net.minecraft.world.level.block.state.BlockState> placeState = new ArrayList<>();
        final List<Integer> placeAt = new ArrayList<>();
        final List<BlockPos> cocoons = new ArrayList<>();
        Integer[] order;
        Vec3 base;
        boolean grabOnly;
        int next;
        int placed;
        int age;
        float drained;
        boolean done;

        Ult(ServerPlayer p) {
            this.p = p;
            this.level = (ServerLevel) p.m_9236_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();

    /** A tree that's done growing, still alive: whose it is, where, and until when. */
    private record Living(ServerPlayer p, ServerLevel level, Vec3 base, long until) {
    }

    private static final List<Living> LIVING_TREES = new ArrayList<>();

    private DivineTree() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(DivineTree::onServerTick);
    }

    /** Its own cooldown, whatever the meter says (the user: a cooldown even with a full bar). */
    static final long COOLDOWN = 6000L;
    private static final java.util.Map<ServerPlayer, Long> READY_AT = new java.util.WeakHashMap<>();

    /** Seconds left on the cooldown, or 0. */
    static long cooldownLeft(ServerPlayer p) {
        Long ready = READY_AT.get(p);
        long now = p.m_9236_().m_46467_();
        return ready == null || now >= ready || ready - now > COOLDOWN ? 0L : (ready - now + 19) / 20;
    }

    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static boolean available(ServerPlayer p) {
        return Nunoboko.holding(p) && Nunoboko.worthy(p);
    }

    /**
     * The Ten Tails' grab (BeastGrab): just one root and cocoon round them, a short drain, no tree, no title, no cooldown.
     */
    static void grab(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p);
        u.grabOnly = true;
        u.caught.add(t);
        u.pins.add(t.m_20182_());
        planCocoon(u, 0, new Random());
        Integer[] order = new Integer[u.placePos.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (x, y) -> Integer.compare(u.placeAt.get(x), u.placeAt.get(y)));
        u.order = order;
        ULTS.add(u);
        NinjaCombat.scSound(u.level, t.m_20182_(), "woodspawn", SoundEvents.f_11728_, 2.0F, 0.8F);
    }

    private static final int GRAB_DRAIN = 20;

    static void start(ServerPlayer p) {
        READY_AT.put(p, p.m_9236_().m_46467_() + COOLDOWN);
        Cooldowns.start(p, "Divine Tree", COOLDOWN);
        Ult u = new Ult(p);
        Random rnd = new Random();
        Vec3 trunk = p.m_20182_().m_82549_(flat(p).m_82490_(-45.0D));
        u.base = trunk;
        AABB area = new AABB(trunk, trunk).m_82377_(TREE_REACH, 60.0D, TREE_REACH).m_82367_(p.m_20191_().m_82400_(RANGE));
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, area)) {
            if (e == p || !e.m_6084_() || e.m_7307_(p) || u.caught.size() >= MAX_TARGETS) {
                continue;
            }
            double toTree = Math.hypot(e.m_20185_() - trunk.f_82479_, e.m_20189_() - trunk.f_82481_);
            if (e.m_20270_(p) > RANGE && toTree > TREE_REACH) {
                continue;
            }
            u.caught.add(e);
            u.pins.add(e.m_20182_());
        }
        ULTS.add(u);
        // Real blocks now (the user's pick after the drawn tree flopped twice): it grows and stays; the cocoons crumble.
        planTree(u, new BlockPos((int) Math.floor(trunk.f_82479_), (int) ground(u, trunk), (int) Math.floor(trunk.f_82481_)), rnd);
        for (int i = 0; i < u.caught.size(); i++) {
            planCocoon(u, i, rnd);
        }
        Integer[] order = new Integer[u.placePos.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (x, y) -> Integer.compare(u.placeAt.get(x), u.placeAt.get(y)));
        u.order = order;
        NinjaCombat.animate(p, "ninjatools:lava_slam", 1.0F);
        Component title = Component.m_237113_("DIVINE TREE").m_130944_(ChatFormatting.WHITE, ChatFormatting.BOLD);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11728_, SoundSource.PLAYERS, 5.0F, 0.3F);
        NinjaCombat.scSound(u.level, p.m_20182_(), "woodspawn", SoundEvents.f_11728_, 5.0F, 0.6F);
        LOG.info("{} plants the sword: {} caught within {}", p.m_7755_().getString(), u.caught.size(), (int) RANGE);
    }

    // ---- The real-block tree ------------------------------------------------------------------------------------------

    private static final int TREE_MAX = 180;
    private static final int STRANDS = 5;
    private static final int TREE_ROOTS = 10;
    private static final int LAYERS_PER_TICK = 4;

    private static void place(Ult u, BlockPos pos, net.minecraft.world.level.block.state.BlockState state, int at) {
        u.placePos.add(pos.m_7949_());
        u.placeState.add(state);
        u.placeAt.add(at);
    }

    /** A braided trunk of STRANDS strands, roots running out over the land, a blue bud on top; its bloom at the crush. */
    private static void planTree(Ult u, BlockPos base, Random rnd) {
        int h = Math.max(60, Math.min(TREE_MAX, 300 - base.m_123342_()));
        net.minecraft.world.level.block.state.BlockState bark = Blocks.f_50012_.m_49966_();
        net.minecraft.world.level.block.state.BlockState moss = Blocks.f_152544_.m_49966_();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double topX = base.m_123341_();
        double topZ = base.m_123343_();
        for (int y = 0; y <= h; y++) {
            double t = y / (double) h;
            double lean = Math.sin(t * 1.4D) * 0.06D * h;
            for (int s = 0; s < STRANDS; s++) {
                double a = s * Math.PI * 2.0D / STRANDS + t * Math.PI * 2.0D * 3.0D;
                // Thick, braided strands (the first preview was a thin spire), a wide flare at the foot.
                double spread = 10.0D * Math.pow(1.0D - t, 1.5D) + 3.5D;
                double r = 5.0D * (1.0D - t) + 2.2D + (y < 16 ? (16 - y) * 0.45D : 0.0D);
                double cx = base.m_123341_() + 0.5D + Math.cos(a) * spread + lean;
                double cz = base.m_123343_() + 0.5D + Math.sin(a) * spread + lean * 0.4D;
                int ri = (int) Math.ceil(r);
                for (int dx = -ri; dx <= ri; dx++) {
                    for (int dz = -ri; dz <= ri; dz++) {
                        if (dx * dx + dz * dz > r * r) {
                            continue;
                        }
                        pos.m_122178_((int) Math.floor(cx) + dx, base.m_123342_() + y, (int) Math.floor(cz) + dz);
                        place(u, pos, ((pos.m_123341_() * 7 + pos.m_123342_() * 3 + pos.m_123343_() * 13) % 11 == 0) ? moss : bark, 2 + y / LAYERS_PER_TICK);
                    }
                }
            }
            topX = base.m_123341_() + 0.5D + lean;
            topZ = base.m_123343_() + 0.5D + lean * 0.4D;
        }
        int grown = 2 + h / LAYERS_PER_TICK;
        // The bud: a glowing core in a blue shell, taller than wide.
        int top = base.m_123342_() + h;
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -2; dy <= 9; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    double n = (dx * dx + dz * dz) / 16.0D + (dy - 3) * (dy - 3) / 36.0D;
                    if (n > 1.0D) {
                        continue;
                    }
                    pos.m_122178_((int) Math.floor(topX) + dx, top + dy, (int) Math.floor(topZ) + dz);
                    place(u, pos, n < 0.45D ? Blocks.f_50386_.m_49966_() : Blocks.f_50545_.m_49966_(), grown + 2);
                }
            }
        }
        // The bloom: white and pink petals laid out round the bud when the roots crush.
        int bloomAt = BURST + REACH + WRAP + DRAIN;
        for (int k = 0; k < 9; k++) {
            double a = k * Math.PI * 2.0D / 9.0D;
            for (double d = 4.0D; d < 16.0D; d += 0.5D) {
                double w = Math.sin((d - 4.0D) / 12.0D * Math.PI) * 3.0D;
                for (double off = -w; off <= w; off += 0.7D) {
                    double x = topX + Math.cos(a) * d - Math.sin(a) * off;
                    double z = topZ + Math.sin(a) * d + Math.cos(a) * off;
                    pos.m_122169_(x, top + 2 + (d - 4.0D) * 0.25D, z);
                    place(u, pos, Math.abs(off) < w * 0.4D ? Blocks.f_50496_.m_49966_() : Blocks.f_50542_.m_49966_(), bloomAt + (int) (d / 3.0D));
                }
            }
        }
        // The roots: out from the foot, over the land, two strands twisting round each other, thinning.
        for (int k = 0; k < TREE_ROOTS; k++) {
            double ang = k * Math.PI * 2.0D / TREE_ROOTS + rnd.nextDouble() * 0.4D;
            double len = 60.0D + rnd.nextDouble() * 50.0D;
            double bend = (rnd.nextDouble() - 0.5D) * 0.5D;
            for (double d = 6.0D; d < len; d += 1.0D) {
                double t = d / len;
                double a = ang + bend * t;
                double x = base.m_123341_() + 0.5D + Math.cos(a) * d;
                double z = base.m_123343_() + 0.5D + Math.sin(a) * d;
                int gy = u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
                // Arching up out of the trunk's foot, then down onto the land.
                double rise = Math.pow(1.0D - t, 2.5D) * 18.0D;
                for (int s = 0; s < 2; s++) {
                    double tw = s * Math.PI + t * Math.PI * 2.0D * 3.0D;
                    double off = 2.4D * (1.0D - t) + 0.7D;
                    double sx = x - Math.sin(a) * Math.cos(tw) * off;
                    double sz = z + Math.cos(a) * Math.cos(tw) * off;
                    double sy = gy + rise + Math.sin(tw) * off;
                    double r = 4.0D * Math.pow(1.0D - t, 1.2D) + 0.9D;
                    int ri = (int) Math.ceil(r);
                    for (int dx = -ri; dx <= ri; dx++) {
                        for (int dy = -ri; dy <= ri; dy++) {
                            for (int dz = -ri; dz <= ri; dz++) {
                                if (dx * dx + dy * dy + dz * dz > r * r) {
                                    continue;
                                }
                                pos.m_122169_(sx + dx, sy + dy, sz + dz);
                                place(u, pos, bark, 4 + (int) (d / 3.0D));
                            }
                        }
                    }
                }
            }
        }
    }

    /** A root arching up out of the ground near them to a cocoon of woven roots they hang in. */
    private static void planCocoon(Ult u, int i, Random rnd) {
        LivingEntity e = u.caught.get(i);
        Vec3 at = e.m_20182_();
        Vec3 hang = at.m_82520_(0.0D, 4.0D, 0.0D);
        u.pins.set(i, hang);
        double a = rnd.nextDouble() * Math.PI * 2.0D;
        Vec3 from = new Vec3(at.f_82479_ + Math.cos(a) * 7.0D, ground(u, at.m_82520_(Math.cos(a) * 7.0D, 0.0D, Math.sin(a) * 7.0D)) - 1.0D,
                at.f_82481_ + Math.sin(a) * 7.0D);
        Vec3 top = hang.m_82520_(0.0D, 4.5D, 0.0D);
        Vec3 mid = from.m_82549_(top).m_82490_(0.5D).m_82520_(0.0D, 6.0D, 0.0D);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        net.minecraft.world.level.block.state.BlockState roots = Blocks.f_220833_.m_49966_();
        for (int step = 0; step <= 30; step++) {
            double t = step / 30.0D;
            double x = (1 - t) * (1 - t) * from.f_82479_ + 2 * (1 - t) * t * mid.f_82479_ + t * t * top.f_82479_;
            double y = (1 - t) * (1 - t) * from.f_82480_ + 2 * (1 - t) * t * mid.f_82480_ + t * t * top.f_82480_;
            double z = (1 - t) * (1 - t) * from.f_82481_ + 2 * (1 - t) * t * mid.f_82481_ + t * t * top.f_82481_;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > 1) {
                        continue;
                    }
                    pos.m_122169_(x + dx, y, z + dz);
                    place(u, pos, Blocks.f_50012_.m_49966_(), BURST + (int) (t * REACH));
                }
            }
        }
        // The cocoon: a shell of woven roots round them, their space inside left open.
        int cx = (int) Math.floor(hang.f_82479_);
        int cy = (int) Math.floor(hang.f_82480_);
        int cz = (int) Math.floor(hang.f_82481_);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 3; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    double n = (dx * dx + dz * dz) / 3.2D + (dy - 1) * (dy - 1) / 5.0D;
                    if (n > 1.35D || n < 0.55D || dx == 0 && dz == 0 && dy >= 0 && dy <= 1) {
                        continue;
                    }
                    pos.m_122178_(cx + dx, cy + dy, cz + dz);
                    place(u, pos, roots, BURST + REACH + 2 + (dy + 1) * 2);
                    u.cocoons.add(pos.m_7949_());
                }
            }
        }
    }

    /** Places what's due: only into open space (air, plants, water), never through the land or anything built. */
    private static void build(Ult u) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        while (u.next < u.order.length && u.placeAt.get(u.order[u.next]) <= u.age) {
            int i = u.order[u.next++];
            BlockPos p = u.placePos.get(i);
            // Never on anyone: a clear space round you, and round every player who isn't being cocooned
            // (the user: "IT KEEPS BUILDING ITSELF ON ME").
            if (inTheWay(u, p)) {
                continue;
            }
            net.minecraft.world.level.block.state.BlockState now = u.level.m_8055_(p);
            if (now.m_60795_() || now.m_247087_() || !now.m_60819_().m_76178_()) {
                u.level.m_7731_(p, u.placeState.get(i), 2);
                u.placed++;
            }
        }
        if (u.age % 3 == 0) {
            u.level.m_6263_(null, u.p.m_20185_(), u.p.m_20186_(), u.p.m_20189_(), SoundEvents.f_11728_, SoundSource.PLAYERS, 4.0F, 0.4F);
        }
    }

    private static boolean inTheWay(Ult u, BlockPos p) {
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o != u.p && u.caught.contains(o)) {
                continue;
            }
            double clear = o == u.p ? 4.0D : 2.0D;
            double dx = p.m_123341_() + 0.5D - o.m_20185_();
            double dz = p.m_123343_() + 0.5D - o.m_20189_();
            double dy = p.m_123342_() + 0.5D - o.m_20186_();
            if (dx * dx + dz * dz < clear * clear && dy > -1.5D && dy < 3.5D) {
                return true;
            }
        }
        return false;
    }

    /** The cocoons break open (the tree and its roots stay). */
    private static void crumble(Ult u) {
        for (BlockPos p : u.cocoons) {
            if (u.level.m_8055_(p).m_60734_() == Blocks.f_220833_) {
                u.level.m_7731_(p, Blocks.f_50016_.m_49966_(), 3);
                if ((p.m_123341_() + p.m_123343_()) % 3 == 0) {
                    u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_220833_.m_49966_()), p.m_123341_() + 0.5D,
                            p.m_123342_() + 0.5D, p.m_123343_() + 0.5D, 4, 0.3D, 0.3D, 0.3D, 0.1D);
                }
            }
        }
        LOG.info("cocoons crumble; tree done: {} blocks placed", u.placed);
    }

    private static Vec3 flat(ServerPlayer p) {
        Vec3 l = p.m_20154_();
        Vec3 f = new Vec3(l.f_82479_, 0.0D, l.f_82481_);
        return f.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : f.m_82541_();
    }

    private static double ground(Ult u, Vec3 at) {
        return u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.f_82479_), (int) Math.floor(at.f_82481_));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        livingTick();
        if (ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            try {
                tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Divine Tree failed", ex);
                u.done = true;
            }
            if (u.done) {
                end(u);
                it.remove();
            }
        }
    }

    private static void tick(Ult u) {
        u.age++;
        int reached = BURST + REACH;
        int drainFrom = reached + WRAP;
        int crushAt = drainFrom + (u.grabOnly ? GRAB_DRAIN : DRAIN);
        if (!u.p.m_6084_() || u.p.m_9236_() != u.level || u.age > (u.grabOnly ? crushAt + 4 : LIFE)) {
            u.done = true;
            return;
        }
        build(u);
        if (u.age == crushAt) {
            crumble(u);
        }
        if (u.age == BURST) {
            // The ground breaks where they come up.
            for (LivingEntity e : u.caught) {
                BlockPos below = e.m_20183_().m_7495_();
                u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, u.level.m_8055_(below)), e.m_20185_(), e.m_20186_() + 0.2D,
                        e.m_20189_(), 60, 4.0D, 0.3D, 4.0D, 0.2D);
            }
            u.level.m_6263_(null, u.p.m_20185_(), u.p.m_20186_(), u.p.m_20189_(), SoundEvents.f_11728_, SoundSource.PLAYERS, 5.0F, 0.5F);
            quake(u, 1.5F);
        }
        for (int i = 0; i < u.caught.size(); i++) {
            LivingEntity e = u.caught.get(i);
            if (!e.m_6084_()) {
                continue;
            }
            if (u.age >= reached - 2 && u.age < crushAt + 4) {
                // Wrapped and held where the roots caught them.
                Vec3 pin = u.pins.get(i);
                e.m_6021_(pin.f_82479_, pin.f_82480_, pin.f_82481_);
                e.m_20334_(0.0D, 0.0D, 0.0D);
                e.f_19864_ = true;
                e.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
            } else if (u.age < reached - 2) {
                // The roots are coming: they can't get far.
                e.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
            }
            if (u.age >= drainFrom && u.age < crushAt && (u.age - drainFrom) % DRAIN_EVERY == 0) {
                drain(u, e);
            }
            if (u.age == crushAt) {
                hurt(u, e, CRUSH_RAW);
                Vec3 at = e.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
                u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_49999_.m_49966_()), at.f_82479_, at.f_82480_, at.f_82481_,
                        40, 0.5D, 0.8D, 0.5D, 0.2D);
                NinjaNet.shake(e, 2.5F);
            }
        }
        if (u.age == crushAt) {
            u.level.m_6263_(null, u.p.m_20185_(), u.p.m_20186_(), u.p.m_20189_(), SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 0.5F);
            quake(u, 2.0F);
            LOG.info("crush: drained {} health in all", String.format("%.1f", u.drained));
        }
        if (u.age % 10 == 0 && u.age < crushAt) {
            NinjaCombat.scSound(u.level, u.p.m_20182_(), "woodgrow", SoundEvents.f_11728_, 2.0F, 0.6F);
        }
    }

    /** Their life and chakra, into you. */
    private static void drain(Ult u, LivingEntity e) {
        float before = e.m_21223_();
        hurt(u, e, DRAIN_RAW);
        float taken = Math.max(0.0F, before - e.m_21223_());
        u.drained += taken;
        u.p.m_5634_(taken * 0.5F);
        if (e instanceof ServerPlayer tp) {
            try {
                Chakra.PathwayPlayer theirs = Chakra.pathway(tp);
                Chakra.PathwayPlayer mine = Chakra.pathway(u.p);
                double take = Math.min(theirs.getAmount(), theirs.getMax() * DRAIN_CHAKRA);
                theirs.set(theirs.getAmount() - take);
                mine.set(Math.min(mine.getMax(), mine.getAmount() + take));
            } catch (RuntimeException ignored) {
                // ShinobiCraft's chakra changed: just the life then.
            }
        }
        Vec3 at = e.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_123746_, at.f_82479_, at.f_82480_, at.f_82481_, 4, 0.4D, 0.6D, 0.4D, 0.0D);
    }

    private static void hurt(Ult u, LivingEntity e, float raw) {
        e.f_19802_ = 0;
        e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, raw));
    }

    private static void quake(Ult u, float amount) {
        for (ServerPlayer o : u.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(u.p.m_20182_());
            if (d < 96.0D) {
                NinjaNet.shake(o, (float) (amount * (1.0D - d / 96.0D * 0.7D)));
            }
        }
    }

    /** The tree lives on: every LIVING_EVERY it drains everyone near its trunk, feeding you. */
    private static void livingTick() {
        for (Iterator<Living> it = LIVING_TREES.iterator(); it.hasNext(); ) {
            Living t = it.next();
            long now = t.level.m_46467_();
            if (now > t.until || !t.p.m_6084_() || t.p.m_9232_()) {
                it.remove();
                continue;
            }
            if (now % LIVING_EVERY != 0L) {
                continue;
            }
            int n = 0;
            for (LivingEntity e : t.level.m_45976_(LivingEntity.class, new AABB(t.base, t.base).m_82377_(LIVING_REACH, 80.0D, LIVING_REACH))) {
                if (e == t.p || !e.m_6084_() || e.m_7307_(t.p) || Math.hypot(e.m_20185_() - t.base.f_82479_, e.m_20189_() - t.base.f_82481_) > LIVING_REACH) {
                    continue;
                }
                float before = e.m_21223_();
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(t.p, t.p), PvpMelee.jutsuShare(e, LIVING_RAW));
                t.p.m_5634_(Math.max(0.0F, before - e.m_21223_()) * 0.5F);
                e.m_7292_(new MobEffectInstance(net.minecraft.world.effect.MobEffects.f_19597_, 50, 1, false, false));
                if (e instanceof ServerPlayer tp) {
                    try {
                        Chakra.PathwayPlayer theirs = Chakra.pathway(tp);
                        Chakra.PathwayPlayer mine = Chakra.pathway(t.p);
                        double take = Math.min(theirs.getAmount(), theirs.getMax() * 0.02D);
                        theirs.set(theirs.getAmount() - take);
                        mine.set(Math.min(mine.getMax(), mine.getAmount() + take));
                    } catch (RuntimeException ignored) {
                        // ShinobiCraft's chakra changed.
                    }
                }
                // Souls streaming from them to the tree.
                Vec3 from = e.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
                Vec3 to = t.base.m_82520_(0.0D, 20.0D, 0.0D);
                for (int k = 1; k <= 12; k++) {
                    Vec3 at = from.m_82549_(to.m_82546_(from).m_82490_(k / 12.0D));
                    t.level.m_8767_(ParticleTypes.f_123746_, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.2D, 0.2D, 0.2D, 0.0D);
                }
                n++;
            }
            if (n > 0 && now % (LIVING_EVERY * 5) == 0L) {
                LOG.info("living tree drains {} near it", n);
            }
        }
    }

    private static void end(Ult u) {
        if (u.base != null && u.p.m_6084_()) {
            LIVING_TREES.add(new Living(u.p, u.level, u.base, u.level.m_46467_() + LIVING));
            u.p.m_5661_(Component.m_237113_("The Divine Tree drinks from everyone near it").m_130940_(ChatFormatting.GREEN), true);
        }
        try {
            if (CustomAnimations.isPlaying(u.p, "ninjatools:lava_slam")) {
                CustomAnimations.stopAnimation(u.p);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
    }
}
