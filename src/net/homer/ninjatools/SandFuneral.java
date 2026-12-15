package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.event.EventSphericalExplosion;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJiton;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Shukaku's Ultimate (Ultimates.SAND_FUNERAL), the user's design at tailed beast scale:
 * 1. FIELD: the ground all round turns into real sand, spreading out RINGS_PER_TICK rings a tick to RADIUS blocks, the top
 *    DEPTH ground blocks of every column (and a patch round them if they stand near the edge). The sand stays.
 * 2. RISE: a mountain of real sand (a solid half-ellipsoid, MOUND_R wide, MOUND_H tall) heaves up out of the field over
 *    them, layer by layer, with ShinobiCraft's own sand swarm (ItemJiton.SwarmTarget, what its Sand Binding uses) pouring
 *    in: they're buried where they stand (ShinobiCraft's Paralysis, pinned).
 * 3. SQUEEZE: you clench; the mountain grinds down on them (slow motion, crushing hits).
 * 4. FUNERAL: it bursts: ShinobiCraft's EventSphericalExplosion blows a CRATER-radius crater through it, real sand is flung
 *    out all round (falling blocks, they land and stay), everyone near is thrown, the ground shakes far off.
 * Needs Shukaku (one tail) and its cloak, like Tsunami. You can't be hurt by the sand or the blast (SAFE ticks after).
 * Damage as other Ultimates (raw, PvpMelee.jutsuShare for players). Logged as "[ninjatools/sandfuneral]".
 *
 * SRG names: m_8055_ getBlockState, m_7731_ setBlock, m_204336_ is(tag), m_60734_ getBlock, m_155947_ hasBlockEntity,
 * m_60800_ getDestroySpeed, m_49966_ defaultBlockState, m_60795_ isAir, m_247087_ canBeReplaced, m_201971_
 * FallingBlockEntity.fall, m_6021_ teleportTo, m_20191_ getBoundingBox, m_6469_ hurt, f_19802_ invulnerableTime,
 * m_8767_ sendParticles, m_6263_ playSound, m_255391_ explode, m_276093_ DamageSource.is, m_6907_ players.
 */
final class SandFuneral {
    private static final Logger LOG = LogManager.getLogger("ninjatools/sandfuneral");
    /** The sand field: this far round you (and a patch round them, if they're near its edge), this many blocks deep. */
    private static final int RADIUS = 40;
    private static final int RINGS_PER_TICK = 2;
    private static final int TARGET_PATCH = 10;
    private static final int DEPTH = 6;
    /** Where to look for the ground in each column, from the centre's feet. */
    private static final int SCAN_UP = 10;
    private static final int SCAN_DOWN = 18;
    /** The mountain of sand: half width, height, and the ticks it takes to heave up. */
    private static final int MOUND_R = 9;
    private static final int MOUND_H = 13;
    private static final int RISE = 18;
    private static final int SQUEEZE = 18;
    private static final float SQUEEZE_RAW = 25.0F;
    private static final float BURST_RAW = 200.0F;
    private static final float SHOCK_RAW = 30.0F;
    private static final int CRATER = 15;
    private static final double SHOCK_RANGE = 26.0D;
    private static final double QUAKE_RANGE = 96.0D;
    private static final int FLUNG = 160;
    private static final int SWARM = 150;
    /** You're safe from the sand and the blast this long after it ends. */
    private static final long SAFE = 60L;
    private static final int SAND_COLOR = ItemJiton.Type.SAND.getColor();

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final BlockPos centre;
        final int targetRing;
        int age;
        int ring;
        int patchRing;
        BlockPos patchCentre;
        /** Tick the mountain starts rising; -1 until the field has reached them. */
        int riseAt = -1;
        BlockPos mound;
        int layer = -1;
        Vec3 held;
        ItemJiton.SwarmTarget<?> swarm;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
            this.centre = p.m_20183_();
            this.targetRing = (int) Math.floor(Math.sqrt(sq(t.m_20185_() - centre.m_123341_()) + sq(t.m_20189_() - centre.m_123343_())));
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private SandFuneral() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SandFuneral::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, SandFuneral::onAttacked);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 1 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        if (u.targetRing > RADIUS - TARGET_PATCH) {
            u.patchCentre = t.m_20183_();
        }
        ULTS.add(u);
        NinjaCombat.holdPose(p, "ninjatools:sand_reach");
        p.m_5661_(Component.m_237113_("DESERT IMPERIAL FUNERAL").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12332_, SoundSource.PLAYERS, 4.0F, 0.4F);
        quake(u, p.m_20182_(), 1.2F);
        LOG.info("{} on {} at {} blocks", p.m_7755_().getString(), t.m_7755_().getString(), u.targetRing);
    }

    /** You: the sand you raise, the walls, the blast and the fall can't hurt you. */
    private static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        Long until = SAFE_UNTIL.get(p);
        if (until == null || p.m_9236_().m_46467_() > until) {
            return;
        }
        DamageSource src = event.getSource();
        if (src.m_276093_(DamageTypes.f_268612_) || src.m_276093_(DamageTypes.f_268659_) || src.m_276093_(DamageTypes.f_268565_)
                || src.m_276093_(DamageTypes.f_268448_) || src.m_276093_(DamageTypes.f_268671_) || src.m_7639_() == p) {
            event.setCanceled(true);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            SAFE_UNTIL.put(u.p, u.level.m_46467_() + SAFE);
            try {
                tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Sand Funeral failed", ex);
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
        // The field spreads round you, and round them if they stand near its edge.
        for (int i = 0; i < RINGS_PER_TICK && u.ring <= RADIUS; i++) {
            sandRing(u, u.centre, u.ring++);
        }
        if (u.patchCentre != null) {
            for (int i = 0; i < RINGS_PER_TICK && u.patchRing <= TARGET_PATCH; i++) {
                sandRing(u, u.patchCentre, u.patchRing++);
            }
        }
        if (u.age % 3 == 0 && u.ring <= RADIUS) {
            u.level.m_6263_(null, u.p.m_20185_(), u.p.m_20186_(), u.p.m_20189_(), SoundEvents.f_12332_, SoundSource.PLAYERS, 3.0F,
                    0.35F + u.ring * 0.012F);
            quake(u, u.p.m_20182_(), 0.5F);
        }
        if (!u.p.m_6084_() || !u.t.m_6084_() || u.t.m_9236_() != u.level) {
            u.done = true;
            return;
        }
        if (u.riseAt < 0 && (u.ring > Math.min(RADIUS, u.targetRing + 3))) {
            u.riseAt = u.age;
            rise(u);
        }
        if (u.riseAt < 0) {
            return;
        }
        int t = u.age - u.riseAt;
        pin(u);
        if (t < RISE) {
            // The mountain heaves up over them, layer by layer.
            int upTo = (int) Math.floor((t + 1) * (double) MOUND_H / RISE);
            while (u.layer < upTo) {
                u.layer++;
                moundLayer(u, u.layer);
            }
            u.swarm.setTarget(u.t.m_20191_(), 2.5F, 0.03F, false);
            if (t % 3 == 0) {
                u.level.m_6263_(null, u.t.m_20185_(), u.t.m_20186_(), u.t.m_20189_(), SoundEvents.f_12332_, SoundSource.PLAYERS, 4.0F, 0.3F);
                quake(u, u.t.m_20182_(), 0.9F);
            }
        } else if (t < RISE + SQUEEZE) {
            // The funeral: you clench, it grinds down on them.
            int sq = t - RISE;
            u.swarm.setTarget(u.t.m_20191_(), 0.95F, 0.01F, false);
            if (sq == 0) {
                NinjaCombat.animate(u.p, "ninjatools:sand_clench", 1.0F);
                NinjaNet.slowMo(u.p, SQUEEZE);
                if (u.t instanceof ServerPlayer tp) {
                    NinjaNet.slowMo(tp, SQUEEZE);
                }
            }
            if (sq % 4 == 2) {
                hurt(u, u.t, SQUEEZE_RAW);
                Vec3 top = Vec3.m_82539_(u.mound).m_82520_(0.0D, MOUND_H * 0.6D, 0.0D);
                u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_49992_.m_49966_()), top.f_82479_, top.f_82480_,
                        top.f_82481_, 80, MOUND_R * 0.6D, MOUND_H * 0.3D, MOUND_R * 0.6D, 0.2D);
                u.level.m_6263_(null, top.f_82479_, top.f_82480_, top.f_82481_, SoundEvents.f_12331_, SoundSource.PLAYERS, 4.0F, 0.4F);
                quake(u, top, 1.3F);
            }
        } else {
            burst(u);
            u.done = true;
            return;
        }
        u.swarm.onUpdate();
    }

    /** The mountain starts: where they stand, and the swarm pouring up out of the field round them. */
    private static void rise(Ult u) {
        LivingEntity t = u.t;
        u.mound = t.m_20183_();
        u.held = t.m_20182_();
        NinjaCombat.holdPose(t, "ninjatools:sand_bound");
        AABB start = new AABB(t.m_20185_() - MOUND_R, t.m_20186_() - 0.5D, t.m_20189_() - MOUND_R,
                t.m_20185_() + MOUND_R, t.m_20186_() + 0.2D, t.m_20189_() + MOUND_R);
        u.swarm = new ItemJiton.SwarmTarget<>(u.level, SWARM, start, t.m_20191_(), new Vec3(0.1D, 0.5D, 0.1D), 2.5F, 0.03F,
                false, 3.5F, SAND_COLOR, 15);
        u.level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 0.4F);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("The desert swallows you").m_130940_(ChatFormatting.GOLD), true);
        }
        LOG.info("mountain rising over {} (field ring {})", t.m_7755_().getString(), u.ring);
    }

    /** One layer of the mountain: every free spot inside the half-ellipsoid at that height turns to sand. */
    private static void moundLayer(Ult u, int layer) {
        BlockState sand = Blocks.f_49992_.m_49966_();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double h = layer / (double) MOUND_H;
        double r = MOUND_R * Math.sqrt(Math.max(0.0D, 1.0D - h * h));
        int ri = (int) Math.ceil(r);
        int y = u.mound.m_123342_() + layer;
        for (int dx = -ri; dx <= ri; dx++) {
            for (int dz = -ri; dz <= ri; dz++) {
                if (dx * dx + dz * dz > r * r) {
                    continue;
                }
                pos.m_122178_(u.mound.m_123341_() + dx, y, u.mound.m_123343_() + dz);
                BlockState s = u.level.m_8055_(pos);
                if (s.m_60795_() || s.m_247087_() && !s.m_155947_()) {
                    u.level.m_7731_(pos, sand, 2);
                }
            }
        }
        u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, sand), u.mound.m_123341_() + 0.5D, y + 1.0D,
                u.mound.m_123343_() + 0.5D, 40, r * 0.6D, 0.3D, r * 0.6D, 0.15D);
    }

    /** Buried where they stood (ShinobiCraft's Paralysis, as its own Sand Binding does). */
    private static void pin(Ult u) {
        u.t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 3, 0, false, false));
        u.t.m_6021_(u.held.f_82479_, u.held.f_82480_, u.held.f_82481_);
        u.t.m_20256_(Vec3.f_82478_);
        u.t.f_19789_ = 0.0F;
    }

    private static void hurt(Ult u, LivingEntity e, float raw) {
        e.f_19802_ = 0;
        e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, raw));
    }

    /** Everyone close enough feels it. */
    private static void quake(Ult u, Vec3 at, float amount) {
        for (ServerPlayer o : u.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(at);
            if (d < QUAKE_RANGE) {
                NinjaNet.shake(o, (float) (amount * (1.0D - d / QUAKE_RANGE * 0.7D)));
            }
        }
    }

    /** The funeral: the mountain bursts. A crater through it, real sand flung all round, everyone near thrown. */
    private static void burst(Ult u) {
        LivingEntity t = u.t;
        Vec3 c = Vec3.m_82539_(u.mound).m_82520_(0.0D, 2.0D, 0.0D);
        hurt(u, t, BURST_RAW);
        BlockState sand = Blocks.f_49992_.m_49966_();
        // Sand flung out of the mountain, before the crater takes it: it lands all round and stays.
        java.util.Random rnd = new java.util.Random();
        for (int i = 0; i < FLUNG; i++) {
            double a = rnd.nextDouble() * Math.PI * 2.0D;
            double speed = 0.5D + rnd.nextDouble() * 0.9D;
            BlockPos at = BlockPos.m_274561_(c.f_82479_ + Math.cos(a) * 2.0D, c.f_82480_ + 2.0D + rnd.nextInt(MOUND_H - 4),
                    c.f_82481_ + Math.sin(a) * 2.0D);
            FallingBlockEntity grain = FallingBlockEntity.m_201971_(u.level, at, sand);
            grain.m_20256_(new Vec3(Math.cos(a) * speed, 0.5D + rnd.nextDouble() * 0.7D, Math.sin(a) * speed));
        }
        u.level.m_255391_(u.p, c.f_82479_, c.f_82480_, c.f_82481_, 8.0F, false, Level.ExplosionInteraction.NONE);
        new EventSphericalExplosion(Craters.on(u.level), u.p, (int) Math.floor(c.f_82479_), (int) Math.floor(c.f_82480_), (int) Math.floor(c.f_82481_),
                CRATER, 0L, 0.0F);
        u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, sand), c.f_82479_, c.f_82480_ + 3.0D, c.f_82481_,
                600, MOUND_R * 0.7D, MOUND_H * 0.5D, MOUND_R * 0.7D, 0.6D);
        u.level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 6, 4.0D, 3.0D, 4.0D, 0.0D);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 6.0F, 0.5F);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12331_, SoundSource.PLAYERS, 6.0F, 0.3F);
        quake(u, c, 3.0F);
        // They're blown up out of it; everyone else near is thrown.
        NinjaCombat.freeze(t, 1, new Vec3(0.0D, 1.5D, 0.0D));
        t.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 80, 2));
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82400_(SHOCK_RANGE))) {
            if (e == u.p || e == t || !e.m_6084_() || e.m_7307_(u.p) || e.m_20182_().m_82554_(c) > SHOCK_RANGE) {
                continue;
            }
            Vec3 d = e.m_20182_().m_82546_(c);
            Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
            flat = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
            double k = 1.0D - e.m_20182_().m_82554_(c) / SHOCK_RANGE;
            hurt(u, e, SHOCK_RAW * (float) k);
            NinjaCombat.freeze(e, 1, new Vec3(flat.f_82479_ * (0.8D + 1.4D * k), 0.4D + 0.6D * k, flat.f_82481_ * (0.8D + 1.4D * k)));
        }
        LOG.info("funeral on {}: crater {}, {} grains flung", t.m_7755_().getString(), CRATER, FLUNG);
    }

    private static void end(Ult u) {
        if (u.swarm != null) {
            u.swarm.forceRemove();
        }
        try {
            if (CustomAnimations.isPlaying(u.t, "ninjatools:sand_bound")) {
                CustomAnimations.stopAnimation(u.t);
            }
            if (CustomAnimations.isPlaying(u.p, "ninjatools:sand_reach")) {
                CustomAnimations.stopAnimation(u.p);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
    }

    /** One ring of the field (distance r from the centre): every column's top DEPTH ground blocks become sand. */
    private static void sandRing(Ult u, BlockPos centre, int r) {
        BlockState sand = Blocks.f_49992_.m_49966_();
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.f_123794_, sand);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int changed = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if ((int) Math.floor(Math.sqrt(dx * dx + dz * dz)) != r) {
                    continue;
                }
                int x = centre.m_123341_() + dx;
                int z = centre.m_123343_() + dz;
                int top = Integer.MIN_VALUE;
                for (int y = centre.m_123342_() + SCAN_UP; y >= centre.m_123342_() - SCAN_DOWN; y--) {
                    if (ground(u.level, pos.m_122178_(x, y, z))) {
                        top = y;
                        break;
                    }
                }
                if (top == Integer.MIN_VALUE) {
                    continue;
                }
                for (int y = top; y > top - DEPTH; y--) {
                    BlockState s = u.level.m_8055_(pos.m_122178_(x, y, z));
                    if (!ground(u.level, pos)) {
                        break;
                    }
                    if (s.m_60734_() != Blocks.f_49992_) {
                        u.level.m_7731_(pos, sand, 3);
                        changed++;
                    }
                }
                if (((dx * 7 + dz * 13) & 7) == 0) {
                    u.level.m_8767_(dust, x + 0.5D, top + 1.1D, z + 0.5D, 3, 0.3D, 0.1D, 0.3D, 0.05D);
                }
            }
        }
        if (r == RADIUS) {
            LOG.info("sand field done (radius {})", RADIUS);
        }
    }

    /** Natural ground that turns to sand: dirt, stone, gravel, clay, terracotta, sandstone, snow (never anything with a block entity). */
    private static boolean ground(ServerLevel level, BlockPos pos) {
        BlockState s = level.m_8055_(pos);
        if (s.m_155947_() || s.m_60800_(level, pos) < 0.0F) {
            return false;
        }
        Block b = s.m_60734_();
        return s.m_204336_(BlockTags.f_144274_) || s.m_204336_(BlockTags.f_13061_) || s.m_204336_(BlockTags.f_198156_)
                || s.m_204336_(BlockTags.f_13029_) || b == Blocks.f_49994_ || b == Blocks.f_50129_ || b == Blocks.f_50127_
                || b == Blocks.f_50062_ || b == Blocks.f_50394_;
    }

    private static double sq(double v) {
        return v * v;
    }
}
