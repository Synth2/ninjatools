package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Saiken's Ultimate (Ultimates.ACID_FLOOD, the Six-Tails): ACID FLOOD. A huge wave of acid slime (drawn on the client,
 * AcidFloodClient: vanilla slime texture, a breaking-wave profile swept round an arc) rolls out from you in a cone
 * (HALF_ANGLE either side of the target), START to RANGE blocks at SPEED a tick, and MELTS everything it passes: every
 * Planetoid.takeable block from FLOOR below your feet up to TOP above (trees, walls, houses, the top of the ground) dissolves,
 * leaving a flat corroded channel. Anyone the front reaches is engulfed: carried along at the front, held (Paralysis),
 * corroding (ShinobiCraft's Corrosion effect + damage). At RANGE it crashes down on them, an acid burst (OrbClient.ACID).
 * The target is held where they are while it gathers (FORM). You're safe from it. Needs Saiken (six tails) and its cloak.
 * Logged as "[ninjatools/acidflood]".
 *
 * SRG names: m_7731_ setBlock, m_8055_ getBlockState, m_6021_ teleportTo, m_20334_ setDeltaMovement, f_19864_ hurtMarked,
 * m_8767_ sendParticles, m_6263_ playSound, m_45976_ getEntitiesOfClass, m_7307_ isAlliedTo.
 */
final class AcidFlood {
    private static final Logger LOG = LogManager.getLogger("ninjatools/acidflood");
    static final int FORM_TICKS = 12;
    static final double START = 3.0D;
    static final double RANGE = 45.0D;
    static final double SPEED = 1.6D;
    static final double HALF_ANGLE = Math.toRadians(50.0D);
    static final int CRASH_TICKS = 10;
    /** What it melts: from FLOOR below your feet to TOP above. */
    private static final int FLOOR = 2;
    private static final int TOP = 9;
    private static final double ENGULF_BEHIND = 3.0D;
    private static final int BURN_EVERY = 4;
    private static final float BURN_RAW = 8.0F;
    private static final float CRASH_RAW = 70.0F;
    private static final float TARGET_CRASH_RAW = 110.0F;
    private static final long SAFE = 60L;
    private static final double SEEN = 192.0D;
    private static final DustParticleOptions ACID = new DustParticleOptions(new Vector3f(0.55F, 0.95F, 0.2F), 2.0F);

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final Vec3 origin;
        final double dir;
        final Map<LivingEntity, Double> engulfed = new LinkedHashMap<>();
        int age;
        double r = START;
        int melted;
        boolean crashed;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
            this.origin = p.m_20182_();
            this.dir = Math.atan2(t.m_20189_() - origin.f_82481_, t.m_20185_() - origin.f_82479_);
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private AcidFlood() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(AcidFlood::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, AcidFlood::onAttacked);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 6 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        ULTS.add(u);
        int life = FORM_TICKS + (int) Math.ceil((RANGE - START) / SPEED) + CRASH_TICKS + 2;
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(u.origin) < SEEN) {
                NinjaNet.acidFlood(o, u.origin.f_82479_, u.origin.f_82480_, u.origin.f_82481_, (float) u.dir, life);
            }
        }
        NinjaCombat.holdPose(p, "ninjatools:sand_reach");
        p.m_5661_(Component.m_237113_("ACID FLOOD").m_130944_(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
        NinjaCombat.scSound(u.level, u.origin, "roar", SoundEvents.f_12388_, 5.0F, 1.2F);
        u.level.m_6263_(null, u.origin.f_82479_, u.origin.f_82480_, u.origin.f_82481_, SoundEvents.f_12389_, SoundSource.PLAYERS, 4.0F, 0.5F);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("A wave of acid is coming!").m_130940_(ChatFormatting.GREEN), true);
        }
        LOG.info("{} on {} at {} blocks", p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.1f", p.m_20270_(t)));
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
        if (src.m_276093_(DamageTypes.f_268612_) || src.m_276093_(DamageTypes.f_268671_) || src.m_7639_() == p) {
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
                LOG.error("Acid Flood failed", ex);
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
        if (!u.p.m_6084_() || u.p.m_9236_() != u.level || u.age > 300) {
            u.done = true;
            return;
        }
        if (u.age <= FORM_TICKS) {
            // Acid gathers in front of you; they're held.
            Vec3 f = u.origin.m_82520_(Math.cos(u.dir) * 3.0D, 1.5D, Math.sin(u.dir) * 3.0D);
            u.level.m_8767_(ACID, f.f_82479_, f.f_82480_, f.f_82481_, 30, 2.0D, 1.5D, 2.0D, 0.0D);
            u.level.m_8767_(ParticleTypes.f_123753_, f.f_82479_, f.f_82480_, f.f_82481_, 10, 2.0D, 1.5D, 2.0D, 0.1D);
            if (u.t.m_6084_()) {
                u.t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
            }
            if (u.age % 4 == 0) {
                u.level.m_6263_(null, f.f_82479_, f.f_82480_, f.f_82481_, SoundEvents.f_12388_, SoundSource.PLAYERS, 3.0F, 0.5F);
            }
            return;
        }
        if (u.r < RANGE) {
            double from = u.r;
            u.r = Math.min(RANGE, u.r + SPEED);
            melt(u, from, u.r);
            engulf(u);
            carry(u);
            if (u.age % 3 == 0) {
                Vec3 front = u.origin.m_82520_(Math.cos(u.dir) * u.r, 1.0D, Math.sin(u.dir) * u.r);
                u.level.m_6263_(null, front.f_82479_, front.f_82480_, front.f_82481_, SoundEvents.f_12031_, SoundSource.PLAYERS, 4.0F, 0.6F);
                u.level.m_6263_(null, front.f_82479_, front.f_82480_, front.f_82481_, SoundEvents.f_11968_, SoundSource.PLAYERS, 4.0F, 0.5F);
                quake(u, front, 0.7F);
            }
            return;
        }
        if (!u.crashed) {
            crash(u);
        }
        if (u.age > FORM_TICKS + (RANGE - START) / SPEED + CRASH_TICKS) {
            u.done = true;
        }
    }

    private static boolean inCone(Ult u, double x, double z) {
        double a = Math.atan2(z - u.origin.f_82481_, x - u.origin.f_82479_) - u.dir;
        a = Math.atan2(Math.sin(a), Math.cos(a));
        return Math.abs(a) <= HALF_ANGLE;
    }

    /** Everything in the band the front just crossed melts away, FLOOR below your feet to TOP above. */
    private static void melt(Ult u, double r0, double r1) {
        int ox = (int) Math.floor(u.origin.f_82479_);
        int oz = (int) Math.floor(u.origin.f_82481_);
        int oy = (int) Math.floor(u.origin.f_82480_);
        int reach = (int) Math.ceil(r1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d < r0 || d >= r1 || !inCone(u, ox + dx + 0.5D, oz + dz + 0.5D)) {
                    continue;
                }
                boolean any = false;
                for (int y = oy + TOP; y >= oy - FLOOR; y--) {
                    pos.m_122178_(ox + dx, y, oz + dz);
                    BlockState s = u.level.m_8055_(pos);
                    if (s.m_60795_() || !Planetoid.takeable(u.level, pos, s)) {
                        continue;
                    }
                    u.level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 2);
                    u.melted++;
                    any = true;
                }
                if (any && ((dx * 7 + dz * 13) & 3) == 0) {
                    u.level.m_8767_(ACID, ox + dx + 0.5D, oy - FLOOR + 0.5D, oz + dz + 0.5D, 3, 0.4D, 0.3D, 0.4D, 0.0D);
                    u.level.m_8767_(ParticleTypes.f_123755_, ox + dx + 0.5D, oy - FLOOR + 0.8D, oz + dz + 0.5D, 1, 0.3D, 0.2D, 0.3D, 0.02D);
                }
            }
        }
    }

    /** Anyone the front has reached is swallowed. */
    private static void engulf(Ult u) {
        AABB box = new AABB(u.origin, u.origin).m_82377_(u.r + 1.0D, TOP + 4.0D, u.r + 1.0D);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, box)) {
            if (e == u.p || !e.m_6084_() || e.m_7307_(u.p) || u.engulfed.containsKey(e)) {
                continue;
            }
            double d = Math.sqrt(Math.pow(e.m_20185_() - u.origin.f_82479_, 2) + Math.pow(e.m_20189_() - u.origin.f_82481_, 2));
            if (d <= u.r + 0.5D && d >= u.r - ENGULF_BEHIND - SPEED && inCone(u, e.m_20185_(), e.m_20189_())) {
                double a = Math.atan2(e.m_20189_() - u.origin.f_82481_, e.m_20185_() - u.origin.f_82479_);
                u.engulfed.put(e, a);
                e.m_7292_(new MobEffectInstance(ModEffects.CORROSION.get(), 200, 2));
                NinjaNet.shake(e, 1.2F);
                u.level.m_6263_(null, e.m_20185_(), e.m_20186_(), e.m_20189_(), SoundEvents.f_12388_, SoundSource.PLAYERS, 3.0F, 0.6F);
                if (e instanceof ServerPlayer sp) {
                    sp.m_5661_(Component.m_237113_("Swallowed by the acid!").m_130940_(ChatFormatting.GREEN), true);
                }
                LOG.info("engulfed {} at {}", e.m_7755_().getString(), String.format("%.1f", u.r));
            }
        }
    }

    /** Everyone swallowed rides the front, tumbling, corroding. */
    private static void carry(Ult u) {
        int i = 0;
        for (Iterator<Map.Entry<LivingEntity, Double>> it = u.engulfed.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Double> en = it.next();
            LivingEntity e = en.getKey();
            if (!e.m_6084_() || e.m_9236_() != u.level) {
                it.remove();
                continue;
            }
            double a = en.getValue();
            double rr = u.r - 1.2D;
            double y = u.origin.f_82480_ + 1.5D + Math.sin(u.age * 0.4D + i) * 0.8D;
            e.m_6021_(u.origin.f_82479_ + Math.cos(a) * rr, y, u.origin.f_82481_ + Math.sin(a) * rr);
            e.m_20334_(0.0D, 0.0D, 0.0D);
            e.f_19864_ = true;
            e.f_19789_ = 0.0F;
            e.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
            if ((u.age + i) % BURN_EVERY == 0) {
                hurt(u, e, BURN_RAW);
                u.level.m_8767_(ACID, e.m_20185_(), e.m_20186_() + 1.0D, e.m_20189_(), 10, 0.5D, 0.6D, 0.5D, 0.0D);
            }
            i++;
        }
    }

    /** At the end the wave comes down on everyone it swallowed. */
    private static void crash(Ult u) {
        u.crashed = true;
        Vec3 front = u.origin.m_82520_(Math.cos(u.dir) * RANGE, 1.0D, Math.sin(u.dir) * RANGE);
        for (LivingEntity e : u.engulfed.keySet()) {
            if (!e.m_6084_()) {
                continue;
            }
            hurt(u, e, e == u.t ? TARGET_CRASH_RAW : CRASH_RAW);
            e.m_20334_(0.0D, -1.8D, 0.0D);
            e.f_19864_ = true;
            e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 100, 2));
            NinjaNet.shake(e, 2.5F);
        }
        Vec3 at = u.t.m_6084_() && u.engulfed.containsKey(u.t) ? u.t.m_20182_() : front;
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < 400.0D) {
                NinjaNet.orb(o, at, 12.0F, 24, OrbClient.ACID);
            }
        }
        u.level.m_8767_(ACID, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 400, 8.0D, 2.0D, 8.0D, 0.0D);
        u.level.m_8767_(ParticleTypes.f_123753_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 200, 8.0D, 2.0D, 8.0D, 0.3D);
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_12389_, SoundSource.PLAYERS, 6.0F, 0.4F);
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_12031_, SoundSource.PLAYERS, 6.0F, 0.5F);
        quake(u, at, 2.0F);
        LOG.info("crash: engulfed {}, melted {} blocks", u.engulfed.size(), u.melted);
    }

    private static void end(Ult u) {
        try {
            if (CustomAnimations.isPlaying(u.p, "ninjatools:sand_reach")) {
                CustomAnimations.stopAnimation(u.p);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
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
