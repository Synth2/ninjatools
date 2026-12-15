package net.homer.ninjatools;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Isobu's Ultimate (Ultimates.TSUNAMI): a wall of real water rises behind you and rolls where you were looking, over the
 * ground, sweeping up everyone it reaches and carrying them along until it breaks on a cliff or runs out, when they're
 * slammed and thrown. Only a band of slices is water at a time: the back of the wall is taken away as the front is laid,
 * and what ran off drains by itself. Only air is replaced. Logged as "[ninjatools/tsunami]".
 *
 * SRG names: m_7731_ setBlock, m_46749_ hasChunkAt, m_8055_ getBlockState, m_60713_ is, m_204336_ is (tag), m_280555_ blocksMotion,
 * m_20334_ setDeltaMovement, f_19864_ hurtMarked, f_19802_ invulnerableTime, m_8767_ sendParticles.
 */
final class Tsunami {
    private static final Logger LOG = LogManager.getLogger("ninjatools/tsunami");
    private static final int RISE = 15;
    private static final double RISE_SPEED = 0.3D;
    private static final double SPEED = 0.8D;
    private static final double TRAVEL = 56.0D;
    private static final double HALF_WIDTH = 14.0D;
    private static final double HEIGHT = 11.0D;
    private static final double CURL = 2.0D;
    private static final double STEP = 0.7D;
    private static final int KEEP_SLICES = 6;
    private static final double BLOCKED_SHARE = 0.7D;
    private static final int BLOCKED_SLICES = 4;
    private static final int COLUMNS = (int) (HALF_WIDTH * 2.0D / STEP) + 2;
    private static final int CLIMB = 3;
    private static final int FALL = 6;
    private static final int HIT_EVERY = 10;
    private static final float WAVE_DAMAGE = 30.0F;
    private static final float CRASH_DAMAGE = 80.0F;
    private static final int SET_QUIET = 2;
    private static final int SET_UPDATE = 3;

    private static final List<Wave> WAVES = new ArrayList<>();

    private Tsunami() {
    }

    private static final class Wave {
        final ServerPlayer by;
        final ServerLevel level;
        final Vec3 start;
        final Vec3 dir;
        final Vec3 side;
        final Deque<List<BlockPos>> slices = new ArrayDeque<>();
        final int[] ground = new int[COLUMNS];
        int blockedRun;
        final Set<LivingEntity> caught = new HashSet<>();
        double front;
        double laid;
        int age;
        boolean broke;

        Wave(ServerPlayer by, Vec3 start, Vec3 dir) {
            this.by = by;
            this.level = by.m_284548_();
            this.start = start;
            this.dir = dir;
            this.side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
            java.util.Arrays.fill(this.ground, (int) Math.floor(start.f_82480_));
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Tsunami::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 3 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p) {
        Vec3 look = p.m_20154_();
        Vec3 dir = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        dir = dir.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : dir.m_82541_();
        WAVES.add(new Wave(p, p.m_20182_().m_82546_(dir.m_82490_(3.0D)), dir));
        p.m_5661_(Component.m_237113_("TSUNAMI").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        p.m_9236_().m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12278_, SoundSource.PLAYERS, 3.0F, 0.5F);
        LOG.info("{} called a tsunami", p.m_7755_().getString());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Wave> it = WAVES.iterator(); it.hasNext();) {
            Wave w = it.next();
            tick(w);
            if (w.broke || w.front >= TRAVEL) {
                crash(w);
                it.remove();
            }
        }
    }

    private static void tick(Wave w) {
        w.age++;
        w.front += w.age < RISE ? RISE_SPEED : SPEED;
        while (w.laid + STEP <= w.front && !w.broke) {
            w.laid += STEP;
            lay(w);
        }
        sweep(w);
        if (w.age % 2 == 0) {
            spray(w);
        }
        if (w.age % 16 == 1) {
            Vec3 c = w.start.m_82549_(w.dir.m_82490_(w.front));
            w.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11917_, SoundSource.PLAYERS, 4.0F, 0.6F);
        }
    }

    /** One more slice on the front; once there are enough, the oldest goes. */
    private static void lay(Wave w) {
        double height = HEIGHT * Math.min(1.0D, (double) w.age / RISE);
        int columns = 0;
        int blocked = 0;
        List<BlockPos> slice = new ArrayList<>();
        for (int column = 0; column < COLUMNS; column++) {
            double l = -HALF_WIDTH + column * STEP;
            Vec3 at = w.start.m_82549_(w.dir.m_82490_(w.laid)).m_82549_(w.side.m_82490_(l));
            columns++;
            if (!follow(w, column, (int) Math.floor(at.f_82479_), (int) Math.floor(at.f_82481_))) {
                blocked++;
                continue;
            }
            int ground = w.ground[column];
            double edge = l / HALF_WIDTH;
            int top = (int) Math.round(height * (1.0D - 0.45D * edge * edge));
            for (int y = 0; y < top; y++) {
                double curl = y / HEIGHT;
                Vec3 p = at.m_82549_(w.dir.m_82490_(CURL * curl * curl));
                BlockPos pos = BlockPos.m_274561_(p.f_82479_, ground + y, p.f_82481_);
                if (w.level.m_46749_(pos) && w.level.m_8055_(pos).m_60795_()) {
                    w.level.m_7731_(pos, Blocks.f_49990_.m_49966_(), SET_QUIET);
                    slice.add(pos);
                }
            }
        }
        w.slices.addLast(slice);
        while (w.slices.size() > KEEP_SLICES) {
            drain(w, w.slices.removeFirst());
        }
        w.blockedRun = blocked > columns * BLOCKED_SHARE ? w.blockedRun + 1 : 0;
        if (w.blockedRun >= BLOCKED_SLICES) {
            w.broke = true;
        }
    }

    /** Moves this column's ground up or down to where the terrain is here; false if a wall is too tall to climb. */
    private static boolean follow(Wave w, int column, int x, int z) {
        int was = w.ground[column];
        int y = was;
        while (solid(w, x, y, z) && y < was + CLIMB) {
            y++;
        }
        if (solid(w, x, y, z)) {
            return false;
        }
        while (!solid(w, x, y - 1, z) && y > was - FALL) {
            y--;
        }
        w.ground[column] = y;
        return true;
    }

    /** What stops water: trees and plants don't, it runs through them. */
    private static boolean solid(Wave w, int x, int y, int z) {
        BlockState s = w.level.m_8055_(new BlockPos(x, y, z));
        return s.m_280555_() && !s.m_204336_(BlockTags.f_13035_) && !s.m_204336_(BlockTags.f_13106_);
    }

    private static void drain(Wave w, List<BlockPos> slice) {
        for (BlockPos pos : slice) {
            if (w.level.m_8055_(pos).m_60713_(Blocks.f_49990_)) {
                w.level.m_7731_(pos, Blocks.f_50016_.m_49966_(), SET_UPDATE);
            }
        }
    }

    /** Anyone in the wall's reach is caught and stays at its front. */
    private static void sweep(Wave w) {
        Vec3 c = w.start.m_82549_(w.dir.m_82490_(w.front));
        double r = HALF_WIDTH + 6.0D;
        AABB box = new AABB(c.f_82479_ - r, w.start.f_82480_ - 8.0D, c.f_82481_ - r, c.f_82479_ + r, w.start.f_82480_ + HEIGHT + 6.0D, c.f_82481_ + r);
        for (LivingEntity e : w.level.m_45976_(LivingEntity.class, box)) {
            if (e == w.by || !e.m_6084_() || w.by.m_7307_(e)) {
                continue;
            }
            Vec3 rel = e.m_20182_().m_82546_(w.start);
            double along = rel.m_82526_(w.dir);
            if (w.caught.contains(e) || Math.abs(rel.m_82526_(w.side)) <= HALF_WIDTH + 1.0D && along >= w.front - 5.0D && along <= w.front + 2.5D) {
                w.caught.add(e);
                double push = Math.min(1.6D, SPEED * 1.15D + Math.max(0.0D, w.front + 1.5D - along) * 0.3D);
                e.m_20334_(w.dir.f_82479_ * push, 0.12D, w.dir.f_82481_ * push);
                e.f_19864_ = true;
                if ((w.age + e.m_19879_()) % HIT_EVERY == 0) {
                    e.f_19802_ = 0;
                    e.m_6469_(ItemJutsu.causeJutsuDamage(w.by, w.by), PvpMelee.jutsuShare(e, WAVE_DAMAGE));
                }
            }
        }
        w.caught.removeIf(e -> !e.m_6084_());
    }

    /** Foam along the crest. */
    private static void spray(Wave w) {
        for (int i = 0; i < 24; i++) {
            double l = (w.level.f_46441_.m_188500_() * 2.0D - 1.0D) * HALF_WIDTH;
            double edge = l / HALF_WIDTH;
            double top = HEIGHT * Math.min(1.0D, (double) w.age / RISE) * (1.0D - 0.45D * edge * edge);
            Vec3 at = w.start.m_82549_(w.dir.m_82490_(w.front + CURL)).m_82549_(w.side.m_82490_(l));
            int ground = w.ground[(int) ((l + HALF_WIDTH) / STEP)];
            w.level.m_8767_(i % 3 == 0 ? ParticleTypes.f_123796_ : ParticleTypes.f_123769_, at.f_82479_, ground + top, at.f_82481_,
                    3, 0.4D, 0.3D, 0.4D, 0.05D);
        }
    }

    private static void crash(Wave w) {
        while (!w.slices.isEmpty()) {
            drain(w, w.slices.removeFirst());
        }
        Vec3 c = w.start.m_82549_(w.dir.m_82490_(w.front));
        w.level.m_8767_(ParticleTypes.f_123769_, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 300, HALF_WIDTH * 0.5D, 3.0D, 3.0D, 0.3D);
        w.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 0.6F);
        for (LivingEntity e : w.caught) {
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamage(w.by, w.by), PvpMelee.jutsuShare(e, CRASH_DAMAGE));
            e.m_20334_(w.dir.f_82479_ * 1.2D, 0.6D, w.dir.f_82481_ * 1.2D);
            e.f_19864_ = true;
            NinjaCombat.trackLaunch(w.by, e);
        }
        LOG.info("tsunami ended after {} ticks at {} blocks, broke {}, caught {}", w.age, String.format("%.1f", w.front), w.broke, w.caught.size());
    }
}
