package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Isobu's Ultimate (Ultimates.WATER_SPIRAL, replaced Tsunami; the user's idea): a giant spiral of water rises round
 * them (drawn on the client, WaterSpiralClient: real water blocks merged into one ugly solid tower), ARMS helix arms widening into a funnel MAX_H blocks tall and turning every tick, and they're stuck in it: pulled in,
 * whirled round inside and carried up. Anyone else close is sucked in too. Then it collapses: the water's gone, a huge
 * splash, and everyone caught is slammed down. Needs Isobu (three tails) and its cloak. Damage as other
 * Ultimates (raw, PvpMelee.jutsuShare for players). Logged as "[ninjatools/waterspiral]".
 *
 * SRG names: m_7731_ setBlock, m_46749_ hasChunkAt, m_8055_ getBlockState, m_60713_ is, m_60795_ isAir, m_247087_
 * canBeReplaced, m_155947_ hasBlockEntity, m_6021_ teleportTo, m_20334_ setDeltaMovement, f_19864_ hurtMarked,
 * f_19802_ invulnerableTime, m_6469_ hurt, m_8767_ sendParticles, m_6263_ playSound, m_45976_ getEntitiesOfClass.
 */
final class WaterSpiral {
    private static final Logger LOG = LogManager.getLogger("ninjatools/waterspiral");
    static final int ARMS = 3;
    static final int MAX_H = 32;
    /** Radius at the bottom and how much it widens per block up (a funnel). */
    static final double BASE_R = 3.0D;
    static final double FLARE = 0.17D;
    /** How tightly the arms wind round (radians per block up) and how fast the spiral turns (radians a tick). */
    static final double TWIST = 0.32D;
    static final double SPIN = 0.32D;
    static final int GROW = 20;
    static final int TRAP = 90;
    /** Inside: whirled round at this radius, carried up to this height over the trap. */
    private static final double ORBIT_R = 2.2D;
    private static final double ORBIT_SPIN = 0.45D;
    private static final double CARRY_H = 20.0D;
    private static final double SUCK_R = 14.0D;
    private static final int HIT_EVERY = 9;
    private static final float SPIN_RAW = 18.0F;
    private static final float SLAM_RAW = 120.0F;

    private static final class Spiral {
        final ServerPlayer p;
        final ServerLevel level;
        final Vec3 centre;
        final int ground;
        /** Everyone caught, and when (their place on the orbit is spread out by the order they came in). */
        final Map<LivingEntity, Integer> caught = new LinkedHashMap<>();
        int age;
        double turn;
        boolean done;

        Spiral(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.level = (ServerLevel) p.m_9236_();
            this.centre = new Vec3(t.m_20185_(), t.m_20186_(), t.m_20189_());
            this.ground = (int) Math.floor(t.m_20186_());
        }
    }

    private static final List<Spiral> SPIRALS = new ArrayList<>();

    private WaterSpiral() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(WaterSpiral::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 3 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Spiral s = new Spiral(p, t);
        s.caught.put(t, 0);
        SPIRALS.add(s);
        for (ServerPlayer o : s.level.m_6907_()) {
            if (o.m_20182_().m_82554_(s.centre) < 192.0D) {
                NinjaNet.waterSpiral(o, s.centre.f_82479_, s.ground, s.centre.f_82481_, GROW + TRAP + 1);
            }
        }
        NinjaCombat.holdPose(p, "ninjatools:water_raise");
        p.m_5661_(Component.m_237113_("GREAT WATER SPIRAL").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        s.level.m_6263_(null, s.centre.f_82479_, s.centre.f_82480_, s.centre.f_82481_, SoundEvents.f_12278_, SoundSource.PLAYERS, 4.0F, 0.4F);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("The water takes you").m_130940_(ChatFormatting.AQUA), true);
        }
        LOG.info("{} on {}", p.m_7755_().getString(), t.m_7755_().getString());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SPIRALS.isEmpty()) {
            return;
        }
        for (Iterator<Spiral> it = SPIRALS.iterator(); it.hasNext(); ) {
            Spiral s = it.next();
            try {
                tick(s);
            } catch (RuntimeException ex) {
                LOG.error("Water Spiral failed", ex);
                s.done = true;
            }
            if (s.done) {
                collapse(s);
                it.remove();
            }
        }
    }

    private static void tick(Spiral s) {
        s.age++;
        s.turn += SPIN;
        if (!s.p.m_6084_() || s.age > GROW + TRAP) {
            s.done = true;
            return;
        }
        int height = (int) Math.min(MAX_H, Math.ceil(MAX_H * Math.min(1.0D, s.age / (double) GROW)));
        suck(s, height);
        whirl(s);
        spray(s, height);
        if (s.age % 10 == 0) {
            s.level.m_6263_(null, s.centre.f_82479_, s.centre.f_82480_ + height * 0.5D, s.centre.f_82481_, SoundEvents.f_11776_,
                    SoundSource.PLAYERS, 4.0F, 0.6F);
            s.level.m_6263_(null, s.centre.f_82479_, s.centre.f_82480_, s.centre.f_82481_, SoundEvents.f_12278_, SoundSource.PLAYERS,
                    3.0F, 0.5F);
            for (ServerPlayer o : s.level.m_6907_()) {
                double d = o.m_20182_().m_82554_(s.centre);
                if (d < 64.0D) {
                    NinjaNet.shake(o, (float) (0.8D * (1.0D - d / 64.0D)) + 0.2F);
                }
            }
        }
    }

    /** Anyone near the spiral is dragged in. */
    private static void suck(Spiral s, int height) {
        AABB box = new AABB(s.centre.f_82479_ - SUCK_R, s.ground - 2.0D, s.centre.f_82481_ - SUCK_R,
                s.centre.f_82479_ + SUCK_R, s.ground + height + 2.0D, s.centre.f_82481_ + SUCK_R);
        for (LivingEntity e : s.level.m_45976_(LivingEntity.class, box)) {
            if (e == s.p || !e.m_6084_() || e.m_7307_(s.p) || s.caught.containsKey(e)) {
                continue;
            }
            Vec3 d = new Vec3(s.centre.f_82479_ - e.m_20185_(), 0.0D, s.centre.f_82481_ - e.m_20189_());
            double dist = d.m_82553_();
            if (dist > SUCK_R) {
                continue;
            }
            if (dist < BASE_R + 1.5D) {
                s.caught.put(e, s.age);
                LOG.info("{} sucked in", e.m_7755_().getString());
                continue;
            }
            Vec3 pull = d.m_82541_().m_82490_(0.35D + 0.6D * (1.0D - dist / SUCK_R));
            e.m_20334_(pull.f_82479_, 0.1D, pull.f_82481_);
            e.f_19864_ = true;
        }
    }

    /** Everyone caught whirls round inside, carried up, held fast (ShinobiCraft's Paralysis), hit now and then. */
    private static void whirl(Spiral s) {
        int i = 0;
        int n = s.caught.size();
        for (Iterator<Map.Entry<LivingEntity, Integer>> it = s.caught.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Integer> en = it.next();
            LivingEntity e = en.getKey();
            if (!e.m_6084_() || e.m_9236_() != s.level) {
                it.remove();
                continue;
            }
            double k = Math.min(1.0D, Math.max(0.0D, (s.age - Math.max(en.getValue(), GROW / 2)) / (double) (TRAP + GROW / 2)));
            double h = 1.0D + CARRY_H * Math.sin(k * Math.PI / 2.0D);
            double a = s.age * ORBIT_SPIN + i * Math.PI * 2.0D / Math.max(1, n);
            double r = ORBIT_R + 0.6D * Math.sin(s.age * 0.2D + i);
            e.m_6021_(s.centre.f_82479_ + Math.cos(a) * r, s.ground + h, s.centre.f_82481_ + Math.sin(a) * r);
            e.m_20334_(0.0D, 0.0D, 0.0D);
            e.f_19789_ = 0.0F;
            e.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 3, 0, false, false));
            if ((s.age + i * 3) % HIT_EVERY == 0) {
                hurt(s, e, SPIN_RAW);
                s.level.m_8767_(ParticleTypes.f_123769_, e.m_20185_(), e.m_20186_() + 1.0D, e.m_20189_(), 20, 0.4D, 0.5D, 0.4D, 0.2D);
            }
            i++;
        }
    }

    /** Spray off the arms and bubbles up the middle. */
    private static void spray(Spiral s, int height) {
        for (int i = 0; i < 18; i++) {
            double y = s.level.f_46441_.m_188500_() * height;
            double r = BASE_R + y * FLARE + 0.8D;
            double a = s.turn + y * TWIST + (i % ARMS) * Math.PI * 2.0D / ARMS;
            s.level.m_8767_(i % 3 == 0 ? ParticleTypes.f_123796_ : ParticleTypes.f_123769_, s.centre.f_82479_ + Math.cos(a) * r,
                    s.ground + y, s.centre.f_82481_ + Math.sin(a) * r, 3, 0.3D, 0.3D, 0.3D, 0.1D);
        }
        s.level.m_8767_(ParticleTypes.f_123774_, s.centre.f_82479_, s.ground + 1.0D, s.centre.f_82481_, 10, 1.0D, 0.5D, 1.0D, 0.3D);
    }

    private static void hurt(Spiral s, LivingEntity e, float raw) {
        e.f_19802_ = 0;
        e.m_6469_(ItemJutsu.causeJutsuDamage(s.p, s.p), PvpMelee.jutsuShare(e, raw));
    }

    /** It collapses: all the water's taken back, a huge splash, and everyone caught is slammed down. */
    private static void collapse(Spiral s) {
        Vec3 c = s.centre.m_82520_(0.0D, MAX_H * 0.4D, 0.0D);
        s.level.m_8767_(ParticleTypes.f_123769_, c.f_82479_, c.f_82480_, c.f_82481_, 900, 7.0D, MAX_H * 0.3D, 7.0D, 0.6D);
        s.level.m_8767_(ParticleTypes.f_123804_, c.f_82479_, c.f_82480_, c.f_82481_, 400, 8.0D, MAX_H * 0.3D, 8.0D, 0.0D);
        s.level.m_8767_(ParticleTypes.f_123796_, s.centre.f_82479_, s.ground + 1.0D, s.centre.f_82481_, 200, 6.0D, 0.5D, 6.0D, 0.3D);
        s.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11917_, SoundSource.PLAYERS, 6.0F, 0.4F);
        s.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 4.0F, 0.6F);
        for (LivingEntity e : s.caught.keySet()) {
            if (!e.m_6084_()) {
                continue;
            }
            hurt(s, e, SLAM_RAW);
            e.m_20334_(0.0D, -2.6D, 0.0D);
            e.f_19864_ = true;
            NinjaNet.shake(e, 2.5F);
        }
        try {
            if (CustomAnimations.isPlaying(s.p, "ninjatools:water_raise")) {
                CustomAnimations.stopAnimation(s.p);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
        NinjaNet.shake(s.p, 1.5F);
        LOG.info("spiral collapsed after {} ticks, caught {}", s.age, s.caught.size());
    }
}
