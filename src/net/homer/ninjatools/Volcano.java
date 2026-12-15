package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * Son Goku's Ultimate (Ultimates.VOLCANO, the Four-Tails, Lava Release): GREAT VOLCANO.
 * 1. SWELL: you drive your fists into the ground (pose ninjatools:lava_slam) and a REAL volcano rises under them: a cone
 *    (radius R, height H over each column's own ground) of blackstone, basalt, deepslate and tuff with glowing magma
 *    veins, layer by layer; they ride up on it to the crater at the top. Anyone else on it rides up too. It stays.
 * 2. RUMBLE: the crater glows and pops, they're held there.
 * 3. ERUPT: it blows. A column of lava shoots up out of the crater (drawn on the client, VolcanoClient: vanilla lava
 *    textures, like the Water Spiral), they're blasted up inside it and held there burning; lava meteorites (drawn
 *    lava balls with fiery tails on arcs worked out here; ShinobiCraft's Scorching Rocks flew UP, plain falling blocks
 *    looked like cubes) rain
 *    out of it all round, blowing craters and splashing lava where they land; real
 *    lava pours into the crater and over the rim, running down the slopes (it cools into magma after LAVA_LIFE).
 * 4. COLLAPSE: the column falls and slams them back down into the crater.
 * Needs Son Goku (four tails) and its cloak. You're safe from the lava, the fire and the blasts (SAFE ticks after).
 * Damage as other Ultimates (raw, PvpMelee.jutsuShare for players). Logged as "[ninjatools/volcano]".
 *
 * SRG names: m_7731_ setBlock, m_8055_ getBlockState, m_60795_ isAir, m_247087_ canBeReplaced, m_60819_ getFluidState,
 * m_76178_ isEmpty, m_6021_ teleportTo, m_20334_ setDeltaMovement, f_19864_ hurtMarked, m_20254_ setSecondsOnFire,
 * m_6034_ setPos, m_7967_ addFreshEntity, m_6686_ shoot, m_146870_ discard, m_213877_ isRemoved, m_8767_ sendParticles.
 */
final class Volcano {
    private static final Logger LOG = LogManager.getLogger("ninjatools/volcano");
    static final int R = 18;
    static final int H = 18;
    private static final int CRATER_R = 3;
    private static final int CRATER_DEPTH = 3;
    private static final int SWELL = 30;
    private static final int RUMBLE = 12;
    private static final int ERUPT_AT = SWELL + RUMBLE;
    /** How long they're held up in the column, and how long the column takes to fall (client). */
    static final int CARRY = 56;
    static final int COLLAPSE = 10;
    private static final double CARRY_H = 26.0D;
    private static final int BURN_EVERY = 6;
    private static final float BURN_RAW = 12.0F;
    private static final float SLAM_RAW = 120.0F;
    private static final float BLAST_RAW = 40.0F;
    private static final double BLAST_R = 9.0D;
    private static final int BOMB_EVERY = 2;
    /** Lava meteorites: how far out they're flung (blocks a tick), blast size, lava splashed, hit. */
    private static final double METEOR_MIN_OUT = 0.35D;
    private static final double METEOR_MAX_OUT = 1.0D;
    private static final float METEOR_BLAST = 2.8F;
    private static final int METEOR_LAVA = 2;
    private static final double METEOR_HIT_R = 3.5D;
    private static final float METEOR_RAW = 25.0F;
    private static final double METEOR_GRAVITY = 0.05D;
    private static final int METEOR_MAX_TICKS = 160;
    private static final float METEOR_ORB = 4.5F;
    private static final int RIM_LAVA = 8;
    private static final int LAVA_LIFE = 600;
    private static final long SAFE = 60L;
    private static final double SEEN = 192.0D;
    private static final int SCAN_UP = 8;
    private static final int SCAN_DOWN = 16;

    /** One column of the cone: ground top `base`, cone height `h` above it, blocks already raised. */
    private static final class Column {
        final int x;
        final int z;
        final int base;
        final int h;
        final double d;
        final double angle;
        int raised;

        Column(int x, int z, int base, int h, double d, double angle) {
            this.x = x;
            this.z = z;
            this.base = base;
            this.h = h;
            this.d = d;
            this.angle = angle;
        }
    }

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final BlockPos centre;
        final List<Column> columns = new ArrayList<>();
        final Random rnd = new Random();
        Column middle;
        int craterY;
        int age;
        int placed;
        int bombCount;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
            this.centre = t.m_20183_();
        }
    }

    private record Lava(ServerLevel level, BlockPos pos, long until) {
    }

    /** A lava meteorite: its arc is worked out at launch (path, one point a tick, ending where it hits). */
    private static final class Meteor {
        final ServerPlayer by;
        final ServerLevel level;
        final List<Vec3> path = new ArrayList<>();
        int age;

        Meteor(ServerPlayer by, ServerLevel level) {
            this.by = by;
            this.level = level;
        }
    }

    private static final List<Meteor> METEORS = new ArrayList<>();
    private static int impacts;

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final ArrayDeque<Lava> LAVA = new ArrayDeque<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private Volcano() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Volcano::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, Volcano::onAttacked);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 4 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        plan(u);
        ULTS.add(u);
        NinjaCombat.animate(p, "ninjatools:lava_slam", 1.0F);
        p.m_5661_(Component.m_237113_("GREAT VOLCANO").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        NinjaCombat.scSound(u.level, p.m_20182_(), "fourtails_idle1", SoundEvents.f_11913_, 5.0F, 0.8F);
        u.level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_12030_, SoundSource.PLAYERS, 5.0F, 0.5F);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("The ground under you is rising...").m_130940_(ChatFormatting.RED), true);
        }
        LOG.info("{} on {} at {} blocks: {} columns, crater floor y {}", p.m_7755_().getString(), t.m_7755_().getString(),
                String.format("%.1f", p.m_20270_(t)), u.columns.size(), u.craterY);
    }

    /** Works out every column of the cone: its own ground and how high the cone stands on it. */
    private static void plan(Ult u) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double rim = H * (1.0D - CRATER_R / (double) R);
        for (int dx = -R; dx <= R; dx++) {
            for (int dz = -R; dz <= R; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > R) {
                    continue;
                }
                int x = u.centre.m_123341_() + dx;
                int z = u.centre.m_123343_() + dz;
                int base = Integer.MIN_VALUE;
                for (int y = u.centre.m_123342_() + SCAN_UP; y >= u.centre.m_123342_() - SCAN_DOWN; y--) {
                    BlockState s = u.level.m_8055_(pos.m_122178_(x, y, z));
                    if (!s.m_60795_() && !s.m_247087_() && s.m_60819_().m_76178_()) {
                        base = y;
                        break;
                    }
                }
                if (base == Integer.MIN_VALUE) {
                    base = u.centre.m_123342_() - 1;
                }
                int h = d < CRATER_R ? (int) Math.round(rim) - CRATER_DEPTH : (int) Math.round(H * (1.0D - d / R));
                Column c = new Column(x, z, base, Math.max(0, h), d, Math.atan2(dz, dx));
                u.columns.add(c);
                if (dx == 0 && dz == 0) {
                    u.middle = c;
                }
            }
        }
        u.craterY = u.middle.base + u.middle.h + 1;
    }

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
                || src.m_276093_(DamageTypes.f_268448_) || src.m_276093_(DamageTypes.f_268671_) || src.m_276093_(DamageTypes.f_268631_)
                || src.m_276093_(DamageTypes.f_268468_) || src.m_276093_(DamageTypes.f_268546_) || src.m_276093_(DamageTypes.f_268434_)
                || src.m_7639_() == p) {
            event.setCanceled(true);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        coolLava();
        if (!METEORS.isEmpty()) {
            try {
                meteors();
            } catch (RuntimeException ex) {
                LOG.error("meteors failed", ex);
                METEORS.clear();
            }
        }
        if (ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            SAFE_UNTIL.put(u.p, u.level.m_46467_() + SAFE);
            try {
                tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Great Volcano failed", ex);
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
        if (!u.p.m_6084_() || u.p.m_9236_() != u.level) {
            u.done = true;
            return;
        }
        if (u.age <= SWELL) {
            swell(u);
            return;
        }
        if (u.age < ERUPT_AT) {
            rumble(u);
            return;
        }
        if (u.age == ERUPT_AT) {
            erupt(u);
        }
        int k = u.age - ERUPT_AT;
        if (k < CARRY) {
            carry(u, k);
            if (k % BOMB_EVERY == 0) {
                bomb(u, k);
            }
            if (k == 4) {
                pourLava(u);
            }
        } else if (k == CARRY) {
            collapse(u);
        } else if (k > CARRY + COLLAPSE + 4) {
            u.done = true;
        }
    }

    /** The cone rises a layer at a time; anyone on it rides up. */
    private static void swell(Ult u) {
        int level = (int) Math.ceil(H * (u.age / (double) SWELL));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Column c : u.columns) {
            int to = Math.min(level, c.h);
            while (c.raised < to) {
                int y = c.base + 1 + c.raised;
                BlockState s = u.level.m_8055_(pos.m_122178_(c.x, y, c.z));
                if (s.m_60795_() || s.m_247087_()) {
                    u.level.m_7731_(pos, rock(u, c, c.raised), 2);
                    u.placed++;
                }
                c.raised++;
            }
        }
        // Everyone standing on it is carried up with the ground.
        AABB box = new AABB(u.centre.m_123341_() - R, u.centre.m_123342_() - SCAN_DOWN, u.centre.m_123343_() - R,
                u.centre.m_123341_() + R + 1, u.centre.m_123342_() + H + SCAN_UP + 4, u.centre.m_123343_() + R + 1);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, box)) {
            if (e == u.p || !e.m_6084_()) {
                continue;
            }
            Column c = columnAt(u, e.m_20185_(), e.m_20189_());
            if (c == null) {
                continue;
            }
            double top = c.base + 1 + c.raised;
            if (e == u.t) {
                // They ride the very middle up to the crater.
                Column m = u.middle;
                e.m_6021_(m.x + 0.5D, m.base + 1 + m.raised, m.z + 0.5D);
                e.m_20334_(0.0D, 0.0D, 0.0D);
                e.f_19864_ = true;
                e.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
            } else if (e.m_20186_() < top && e.m_20186_() > c.base - 2) {
                e.m_6021_(e.m_20185_(), top, e.m_20189_());
            }
            e.f_19789_ = 0.0F;
        }
        Vec3 mid = new Vec3(u.middle.x + 0.5D, u.middle.base + 1 + u.middle.raised, u.middle.z + 0.5D);
        u.level.m_8767_(ParticleTypes.f_123755_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 30, R * 0.4D, 1.0D, R * 0.4D, 0.02D);
        u.level.m_8767_(ParticleTypes.f_123756_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 6, 2.0D, 0.5D, 2.0D, 0.0D);
        if (u.age % 5 == 0) {
            u.level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_11728_, SoundSource.PLAYERS, 5.0F, 0.4F);
            u.level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_12030_, SoundSource.PLAYERS, 4.0F, 0.5F);
            quake(u, mid, 1.3F);
        }
        if (u.age == SWELL) {
            LOG.info("cone up: {} blocks", u.placed);
        }
    }

    /** What a block of the cone is made of: magma veins running down it and round the crater, dark rock elsewhere. */
    private static BlockState rock(Ult u, Column c, int y) {
        double vein = Math.abs(Math.sin(c.angle * 5.0D + c.d * 0.25D));
        if (c.d < CRATER_R + 1.5D && y >= c.h - 2 || vein < 0.1D || c.d < CRATER_R) {
            return Blocks.f_50450_.m_49966_();
        }
        int r = u.rnd.nextInt(100);
        Block b = r < 40 ? Blocks.f_50730_ : r < 75 ? Blocks.f_50137_ : r < 90 ? Blocks.f_152551_ : Blocks.f_152496_;
        return b.m_49966_();
    }

    private static Column columnAt(Ult u, double x, double z) {
        int dx = (int) Math.floor(x) - u.centre.m_123341_();
        int dz = (int) Math.floor(z) - u.centre.m_123343_();
        if (dx * dx + dz * dz > R * R) {
            return null;
        }
        for (Column c : u.columns) {
            if (c.x - u.centre.m_123341_() == dx && c.z - u.centre.m_123343_() == dz) {
                return c;
            }
        }
        return null;
    }

    /** The crater glows and pops; they're held in it. */
    private static void rumble(Ult u) {
        Vec3 crater = new Vec3(u.middle.x + 0.5D, u.craterY, u.middle.z + 0.5D);
        hold(u, crater);
        u.level.m_8767_(ParticleTypes.f_123756_, crater.f_82479_, crater.f_82480_, crater.f_82481_, 12, 1.5D, 0.3D, 1.5D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_123778_, crater.f_82479_, crater.f_82480_ + 1.0D, crater.f_82481_, 2, 1.0D, 0.5D, 1.0D, 0.02D);
        if (u.age % 3 == 0) {
            u.level.m_6263_(null, crater.f_82479_, crater.f_82480_, crater.f_82481_, SoundEvents.f_12032_, SoundSource.PLAYERS, 4.0F, 0.6F);
        }
        quake(u, crater, 0.6F + 0.08F * (u.age - SWELL));
    }

    private static void hold(Ult u, Vec3 at) {
        LivingEntity t = u.t;
        if (!t.m_6084_()) {
            return;
        }
        t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        t.m_20334_(0.0D, 0.0D, 0.0D);
        t.f_19864_ = true;
        t.f_19789_ = 0.0F;
        t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
    }

    /** It blows: the column (drawn), a blast round the crater. */
    private static void erupt(Ult u) {
        Vec3 crater = new Vec3(u.middle.x + 0.5D, u.craterY, u.middle.z + 0.5D);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(crater) < SEEN) {
                NinjaNet.volcano(o, crater.f_82479_, crater.f_82480_ - 1.0D, crater.f_82481_, CARRY + COLLAPSE);
            }
        }
        NinjaCombat.holdPose(u.p, "ninjatools:water_raise");
        u.level.m_255391_(u.p, crater.f_82479_, crater.f_82480_, crater.f_82481_, 5.0F, false, Level.ExplosionInteraction.NONE);
        NinjaCombat.scSound(u.level, crater, "explosion", SoundEvents.f_11913_, 6.0F, 0.6F);
        NinjaCombat.scSound(u.level, u.p.m_20182_(), "fourtails_idle2", SoundEvents.f_11913_, 5.0F, 0.8F);
        u.level.m_8767_(ParticleTypes.f_123756_, crater.f_82479_, crater.f_82480_ + 2.0D, crater.f_82481_, 300, 3.0D, 6.0D, 3.0D, 0.4D);
        u.level.m_8767_(ParticleTypes.f_123812_, crater.f_82479_, crater.f_82480_ + 1.0D, crater.f_82481_, 4, 2.0D, 1.0D, 2.0D, 0.0D);
        quake(u, crater, 3.0F);
        if (u.t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("ERUPTION!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(crater, crater).m_82400_(BLAST_R))) {
            if (e == u.p || e == u.t || !e.m_6084_() || e.m_7307_(u.p)) {
                continue;
            }
            Vec3 d = e.m_20182_().m_82546_(crater);
            Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
            flat = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
            hurt(u, e, BLAST_RAW);
            e.m_20254_(6);
            NinjaCombat.freeze(e, 1, new Vec3(flat.f_82479_ * 1.4D, 1.1D, flat.f_82481_ * 1.4D));
        }
    }

    /** They're held up in the column, burning. */
    private static void carry(Ult u, int k) {
        Vec3 crater = new Vec3(u.middle.x + 0.5D, u.craterY, u.middle.z + 0.5D);
        double s = Math.min(1.0D, k / 14.0D);
        double h = CARRY_H * (1.0D - (1.0D - s) * (1.0D - s)) + Math.sin(k * 0.35D) * 0.8D;
        hold(u, crater.m_82520_(Math.cos(k * 0.5D) * 0.6D, h, Math.sin(k * 0.5D) * 0.6D));
        LivingEntity t = u.t;
        if (t.m_6084_()) {
            t.m_20254_(4);
            if (k % BURN_EVERY == 0) {
                hurt(u, t, BURN_RAW);
                u.level.m_8767_(ParticleTypes.f_123756_, t.m_20185_(), t.m_20186_() + 1.0D, t.m_20189_(), 10, 0.5D, 0.6D, 0.5D, 0.0D);
            }
        }
        double top = Math.min(1.0D, k / 6.0D) * 46.0D;
        u.level.m_8767_(ParticleTypes.f_123756_, crater.f_82479_, crater.f_82480_ + top, crater.f_82481_, 8, 2.5D, 1.0D, 2.5D, 0.0D);
        if (k % 2 == 0) {
            u.level.m_8767_(ParticleTypes.f_123778_, crater.f_82479_, crater.f_82480_ + top, crater.f_82481_, 3, 3.0D, 1.0D, 3.0D, 0.04D);
        }
        if (k % 8 == 0) {
            u.level.m_6263_(null, crater.f_82479_, crater.f_82480_ + 10.0D, crater.f_82481_, SoundEvents.f_12030_, SoundSource.PLAYERS, 5.0F, 0.4F);
            quake(u, crater, 0.9F);
        }
    }

    /** A lava meteorite flung out of the column: drawn on the client (VolcanoClient: a glowing lava ball with a fiery
     *  tail; real falling blocks looked like plain cubes), flying the arc worked out here; where it lands it blows a
     *  crater and splashes lava. */
    private static void bomb(Ult u, int k) {
        double top = Math.min(1.0D, k / 6.0D) * 16.0D;
        double a = u.rnd.nextDouble() * Math.PI * 2.0D;
        // Starts outside the column so it doesn't go off on whoever's held inside.
        Vec3 from = new Vec3(u.middle.x + 0.5D + Math.cos(a) * 5.0D, u.craterY + 30.0D + u.rnd.nextDouble() * top,
                u.middle.z + 0.5D + Math.sin(a) * 5.0D);
        double out = METEOR_MIN_OUT + u.rnd.nextDouble() * (METEOR_MAX_OUT - METEOR_MIN_OUT);
        Vec3 v = new Vec3(Math.cos(a) * out, 0.3D + u.rnd.nextDouble() * 0.6D, Math.sin(a) * out);
        Meteor m = new Meteor(u.p, u.level);
        m.path.add(from);
        Vec3 pos = from;
        for (int i = 0; i < METEOR_MAX_TICKS; i++) {
            v = arcStep(v);
            Vec3 next = pos.m_82549_(v);
            BlockHitResult hit = u.level.m_45547_(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, null));
            if (hit.m_6662_() != HitResult.Type.MISS) {
                m.path.add(hit.m_82450_());
                break;
            }
            m.path.add(next);
            pos = next;
        }
        METEORS.add(m);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(from) < SEEN) {
                NinjaNet.meteor(o, m.path);
            }
        }
        u.bombCount++;
        if (u.bombCount == 1) {
            LOG.info("first meteor from y {}, lands after {} ticks", String.format("%.1f", from.f_82480_), m.path.size() - 1);
        }
    }

    /** One tick of a meteor's flight (the client draws the same path from the points it's sent). */
    private static Vec3 arcStep(Vec3 v) {
        return new Vec3(v.f_82479_ * 0.99D, (v.f_82480_ - METEOR_GRAVITY) * 0.99D, v.f_82481_ * 0.99D);
    }

    /** Meteorites in flight: smoke and flame along the path; at its end, the impact. */
    private static void meteors() {
        for (Iterator<Meteor> it = METEORS.iterator(); it.hasNext(); ) {
            Meteor m = it.next();
            m.age++;
            if (m.age < m.path.size() - 1) {
                Vec3 at = m.path.get(m.age);
                m.level.m_8767_(ParticleTypes.f_123755_, at.f_82479_, at.f_82480_, at.f_82481_, 2, 0.4D, 0.4D, 0.4D, 0.01D);
                m.level.m_8767_(ParticleTypes.f_123744_, at.f_82479_, at.f_82480_, at.f_82481_, 2, 0.4D, 0.4D, 0.4D, 0.02D);
                continue;
            }
            it.remove();
            impact(m);
        }
    }

    private static void impact(Meteor m) {
        Vec3 c = m.path.get(m.path.size() - 1);
        m.level.m_255391_(m.by, c.f_82479_, c.f_82480_, c.f_82481_, METEOR_BLAST, true, Level.ExplosionInteraction.TNT);
        for (ServerPlayer o : m.level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < SEEN) {
                NinjaNet.orb(o, c, METEOR_ORB, 16, OrbClient.FIRE);
            }
        }
        m.level.m_8767_(ParticleTypes.f_123756_, c.f_82479_, c.f_82480_ + 0.5D, c.f_82481_, 40, 1.5D, 0.8D, 1.5D, 0.0D);
        m.level.m_8767_(ParticleTypes.f_123755_, c.f_82479_, c.f_82480_ + 1.0D, c.f_82481_, 20, 1.5D, 1.0D, 1.5D, 0.05D);
        // A splash of real lava where it hit.
        Random rnd = new Random();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int splashed = 0;
        for (int i = 0; i < 6 && splashed < METEOR_LAVA; i++) {
            int x = (int) Math.floor(c.f_82479_) + rnd.nextInt(5) - 2;
            int z = (int) Math.floor(c.f_82481_) + rnd.nextInt(5) - 2;
            for (int y = (int) Math.floor(c.f_82480_) + 2; y >= (int) Math.floor(c.f_82480_) - 4; y--) {
                BlockState s = m.level.m_8055_(pos.m_122178_(x, y, z));
                BlockState below = m.level.m_8055_(pos.m_122178_(x, y - 1, z));
                if ((s.m_60795_() || s.m_247087_()) && !below.m_60795_() && !below.m_247087_()) {
                    pos.m_122178_(x, y, z);
                    m.level.m_7731_(pos, Blocks.f_49991_.m_49966_(), 3);
                    LAVA.add(new Lava(m.level, pos.m_7949_(), m.level.m_46467_() + LAVA_LIFE));
                    splashed++;
                    break;
                }
            }
        }
        for (LivingEntity e : m.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82400_(METEOR_HIT_R))) {
            if (e == m.by || !e.m_6084_() || e.m_7307_(m.by)) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamage(m.by, m.by), PvpMelee.jutsuShare(e, METEOR_RAW));
            e.m_20254_(5);
        }
        for (ServerPlayer o : m.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(c);
            if (d < 32.0D) {
                NinjaNet.shake(o, (float) (0.9D * (1.0D - d / 32.0D)));
            }
        }
        if (++impacts % 10 == 1) {
            LOG.info("meteor landed at {} {} {} after {} ticks, lava {}", (int) c.f_82479_, (int) c.f_82480_, (int) c.f_82481_, m.age, splashed);
        }
    }

    /** Real lava into the crater and over the rim: it runs down the slopes. */
    private static void pourLava(Ult u) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int n = 0;
        for (Column c : u.columns) {
            if (c.d < CRATER_R) {
                pos.m_122178_(c.x, c.base + c.raised + 1, c.z);
                if (lava(u, pos)) {
                    n++;
                }
            }
        }
        for (int i = 0; i < RIM_LAVA; i++) {
            double a = i * Math.PI * 2.0D / RIM_LAVA + u.rnd.nextDouble() * 0.4D;
            Column c = columnAt(u, u.middle.x + 0.5D + Math.cos(a) * (CRATER_R + 0.5D), u.middle.z + 0.5D + Math.sin(a) * (CRATER_R + 0.5D));
            if (c != null) {
                pos.m_122178_(c.x, c.base + c.raised + 1, c.z);
                if (lava(u, pos)) {
                    n++;
                }
            }
        }
        LOG.info("lava sources poured: {}", n);
    }

    private static boolean lava(Ult u, BlockPos pos) {
        BlockState s = u.level.m_8055_(pos);
        if (!s.m_60795_() && !s.m_247087_()) {
            return false;
        }
        u.level.m_7731_(pos, Blocks.f_49991_.m_49966_(), 3);
        LAVA.add(new Lava(u.level, pos.m_7949_(), u.level.m_46467_() + LAVA_LIFE));
        return true;
    }

    /** The lava we poured cools into magma after a while (what flowed from it dries up). */
    private static void coolLava() {
        while (!LAVA.isEmpty()) {
            Lava l = LAVA.peekFirst();
            if (l.level.m_46467_() < l.until) {
                return;
            }
            LAVA.pollFirst();
            if (l.level.m_46749_(l.pos) && l.level.m_8055_(l.pos).m_60734_() == Blocks.f_49991_) {
                l.level.m_7731_(l.pos, Blocks.f_50450_.m_49966_(), 3);
            }
        }
    }

    /** The column falls and slams them down into the crater. */
    private static void collapse(Ult u) {
        LivingEntity t = u.t;
        Vec3 crater = new Vec3(u.middle.x + 0.5D, u.craterY, u.middle.z + 0.5D);
        if (t.m_6084_()) {
            hurt(u, t, SLAM_RAW);
            t.m_20334_(0.0D, -2.6D, 0.0D);
            t.f_19864_ = true;
            NinjaNet.shake(t, 2.5F);
        }
        u.level.m_8767_(ParticleTypes.f_123756_, crater.f_82479_, crater.f_82480_ + 12.0D, crater.f_82481_, 400, 4.0D, 12.0D, 4.0D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_123755_, crater.f_82479_, crater.f_82480_ + 2.0D, crater.f_82481_, 120, 5.0D, 2.0D, 5.0D, 0.05D);
        u.level.m_6263_(null, crater.f_82479_, crater.f_82480_, crater.f_82481_, SoundEvents.f_12031_, SoundSource.PLAYERS, 6.0F, 0.4F);
        NinjaCombat.scSound(u.level, crater, "explosion", SoundEvents.f_11913_, 5.0F, 0.8F);
        quake(u, crater, 2.0F);
        LOG.info("collapse on {}: {} meteorites thrown", t.m_7755_().getString(), u.bombCount);
    }

    private static void end(Ult u) {
        try {
            for (String pose : new String[]{"ninjatools:water_raise", "ninjatools:lava_slam"}) {
                if (CustomAnimations.isPlaying(u.p, pose)) {
                    CustomAnimations.stopAnimation(u.p);
                }
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
        LOG.info("ended after {} ticks", u.age);
    }

    private static void hurt(Ult u, LivingEntity e, float raw) {
        e.f_19802_ = 0;
        e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, raw));
    }

    private static void quake(Ult u, Vec3 at, float amount) {
        for (ServerPlayer o : u.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(at);
            if (d < 96.0D) {
                NinjaNet.shake(o, (float) (amount * (1.0D - d / 96.0D * 0.7D)));
            }
        }
    }
}
