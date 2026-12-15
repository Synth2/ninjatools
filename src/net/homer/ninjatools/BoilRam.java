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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Kokuo's Ultimate (Ultimates.BOIL_RAM, the Five-Tails): BOIL RAM. Kokuo itself, drawn round you (BoilRamClient:
 * ShinobiCraft's ModelFiveTails in fivetails.png, steaming), charges with you.
 * Close range (the user's call: not aimed from far off): they're caught on the horns at once.
 * 1. FORM: steam boils up round you, Kokuo forms and lifts them on its horns.
 * 2. CHARGE: you charge LENGTH blocks the way they were from you, CHARGE_SPEED a tick, following the ground,
 *    smashing through anything in the way (real blocks: trees, walls, Planetoid.takeable only); anyone you pass is hit and
 *    flung aside; they're caught on the horns and carried.
 * 3. TOSS: Kokuo throws its head up (its own ram swing): they're thrown high, a burst of steam (OrbClient.STEAM).
 * 4. BOIL: the trail behind you erupts, start to end: steam geysers (drawn, BoilRamClient) every GEYSER_GAP blocks,
 *    throwing up anyone standing on it.
 * You're safe from walls, the fall and the steam during it and SAFE ticks after. Needs Kokuo (five tails) and its cloak.
 * Logged as "[ninjatools/boilram]".
 *
 * SRG names: m_7731_ setBlock, m_8055_ getBlockState, m_6924_ getHeight, m_20334_ setDeltaMovement, f_19864_ hurtMarked,
 * m_6021_ teleportTo, m_8767_ sendParticles, m_6263_ playSound, m_45976_ getEntitiesOfClass, m_7307_ isAlliedTo.
 */
final class BoilRam {
    private static final Logger LOG = LogManager.getLogger("ninjatools/boilram");
    static final int FORM = 0;
    static final int CHARGE = 1;
    static final int TOSS = 2;
    static final int END = 3;
    static final int FORM_TICKS = 14;
    static final int TOSS_TICKS = 10;
    static final int END_TICKS = 14;
    /** Kokuo's size (model scale) and where its horns are from you (forward, up), in blocks. */
    static final float SCALE = 8.0F;
    private static final double HORN_FORWARD = 0.55D * SCALE;
    private static final double HORN_UP = 0.4D * SCALE;
    private static final double CHARGE_SPEED = 2.6D;
    /** Close range (the user's call): they're on the horns from the start, and the charge is long. */
    private static final double LENGTH = 75.0D;
    private static final double HIT_R = 3.5D;
    private static final double CATCH_R = 4.5D;
    private static final int SMASH_HALF = 2;
    private static final int SMASH_H = 5;
    private static final float PASS_RAW = 35.0F;
    private static final float CATCH_RAW = 20.0F;
    private static final float TOSS_RAW = 100.0F;
    private static final float GEYSER_RAW = 25.0F;
    private static final double GEYSER_GAP = 3.0D;
    private static final double GEYSER_R = 3.0D;
    /** Geysers erupting per tick along the trail. */
    private static final int GEYSERS_PER_TICK = 2;
    static final int GEYSER_LIFE = 22;
    private static final long SAFE = 60L;
    private static final double SEEN = 192.0D;

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final Set<LivingEntity> hit = new HashSet<>();
        final List<Vec3> trail = new ArrayList<>();
        Vec3 start;
        Vec3 dir;
        double length;
        double done;
        float yaw;
        int age;
        int phaseAt;
        int phase = FORM;
        boolean caught;
        int geysers;
        int smashed;
        boolean finished;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private BoilRam() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(BoilRam::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, BoilRam::onAttacked);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 5 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        Vec3 from = p.m_20182_();
        Vec3 flat = new Vec3(t.m_20185_() - from.f_82479_, 0.0D, t.m_20189_() - from.f_82481_);
        double dist = flat.m_82553_();
        u.dir = dist < 1.0E-3D ? new Vec3(p.m_20154_().f_82479_, 0.0D, p.m_20154_().f_82481_).m_82541_() : flat.m_82490_(1.0D / dist);
        u.start = from;
        u.length = LENGTH;
        // Caught on the horns right away.
        u.caught = true;
        u.hit.add(t);
        hurt(u, t, CATCH_RAW);
        NinjaNet.shake(t, 2.0F);
        u.yaw = (float) Math.toDegrees(Math.atan2(-u.dir.f_82479_, u.dir.f_82481_));
        ULTS.add(u);
        phase(u, FORM);
        NinjaCombat.holdPose(p, "ninjatools:ram_charge");
        p.m_5661_(Component.m_237113_("BOIL RAM").m_130944_(ChatFormatting.WHITE, ChatFormatting.BOLD), true);
        NinjaCombat.scSound(u.level, from, "roar", SoundEvents.f_12363_, 5.0F, 0.9F);
        u.level.m_6263_(null, from.f_82479_, from.f_82480_, from.f_82481_, SoundEvents.f_11937_, SoundSource.PLAYERS, 4.0F, 0.5F);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("Caught on Kokuo's horns!").m_130940_(ChatFormatting.WHITE), true);
        }
        LOG.info("{} on {} at {} blocks: charge {} blocks", p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.1f", dist),
                String.format("%.1f", u.length));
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
        if (src.m_276093_(DamageTypes.f_268612_) || src.m_276093_(DamageTypes.f_268659_) || src.m_276093_(DamageTypes.f_268671_)
                || src.m_276093_(DamageTypes.f_268565_) || src.m_276093_(DamageTypes.f_268448_) || src.m_7639_() == p) {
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
                LOG.error("Boil Ram failed", ex);
                u.finished = true;
            }
            if (u.finished) {
                end(u);
                it.remove();
            }
        }
    }

    private static void tick(Ult u) {
        u.age++;
        ServerPlayer p = u.p;
        if (!p.m_6084_() || p.m_9236_() != u.level || u.age > 400) {
            u.finished = true;
            return;
        }
        p.f_19789_ = 0.0F;
        int k = u.age - u.phaseAt;
        switch (u.phase) {
            case FORM -> {
                p.m_20334_(0.0D, Math.min(0.0D, p.m_20184_().f_82480_), 0.0D);
                p.f_19864_ = true;
                steam(u, p.m_20182_(), 30, 2.5D);
                if (u.t.m_6084_()) {
                    // On the horns while Kokuo forms (lifted up with it).
                    float g = Math.min(1.0F, k / (float) FORM_TICKS);
                    hold(u.t, p.m_20182_().m_82549_(u.dir.m_82490_(HORN_FORWARD * g)).m_82520_(0.0D, HORN_UP * g, 0.0D));
                    u.level.m_8767_(ParticleTypes.f_123796_, u.t.m_20185_(), u.t.m_20186_() + 0.5D, u.t.m_20189_(), 4, 0.6D, 0.3D, 0.6D, 0.02D);
                }
                if (k % 4 == 0) {
                    u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12361_, SoundSource.PLAYERS, 3.0F, 0.6F);
                }
                if (k >= FORM_TICKS) {
                    phase(u, CHARGE);
                    u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12363_, SoundSource.PLAYERS, 5.0F, 0.7F);
                    quake(u, p.m_20182_(), 1.2F);
                }
            }
            case CHARGE -> charge(u, k);
            case TOSS -> {
                p.m_20334_(0.0D, Math.min(0.0D, p.m_20184_().f_82480_), 0.0D);
                p.f_19864_ = true;
                if (k == 3) {
                    toss(u);
                }
                if (k >= TOSS_TICKS) {
                    phase(u, END);
                }
                boil(u);
            }
            default -> {
                boil(u);
                if (k >= END_TICKS && u.geysers >= u.trail.size()) {
                    u.finished = true;
                }
            }
        }
    }

    /** The charge: on along the line, following the ground, smashing through, hitting, carrying them on the horns. */
    private static void charge(Ult u, int k) {
        ServerPlayer p = u.p;
        u.done = Math.min(u.length, u.done + CHARGE_SPEED);
        Vec3 flat = u.start.m_82549_(u.dir.m_82490_(u.done));
        int ground = u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(flat.f_82479_), (int) Math.floor(flat.f_82481_));
        double y = p.m_20186_();
        // Up or down a slope; into a wall, through it.
        if (Math.abs(ground - y) <= 3.0D) {
            y = ground;
        }
        Vec3 want = new Vec3(flat.f_82479_, y, flat.f_82481_);
        smash(u, want);
        Vec3 v = want.m_82546_(p.m_20182_());
        p.m_20334_(v.f_82479_, v.f_82480_, v.f_82481_);
        p.f_19864_ = true;
        // The trail that erupts later.
        while (u.trail.size() * GEYSER_GAP < u.done) {
            Vec3 at = u.start.m_82549_(u.dir.m_82490_(u.trail.size() * GEYSER_GAP));
            u.trail.add(new Vec3(at.f_82479_, u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.f_82479_),
                    (int) Math.floor(at.f_82481_)), at.f_82481_));
        }
        steam(u, p.m_20182_(), 12, 2.0D);
        if (k % 3 == 0) {
            u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11977_, SoundSource.PLAYERS, 4.0F, 0.5F);
            quake(u, p.m_20182_(), 0.5F);
        }
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, p.m_20191_().m_82377_(CATCH_R, 4.0D, CATCH_R))) {
            if (e == p || !e.m_6084_() || e.m_7307_(p) || u.hit.contains(e)) {
                continue;
            }
            double d = new Vec3(e.m_20185_() - p.m_20185_(), 0.0D, e.m_20189_() - p.m_20189_()).m_82553_();
            if (e == u.t && d <= CATCH_R) {
                u.hit.add(e);
                u.caught = true;
                hurt(u, e, CATCH_RAW);
                NinjaNet.shake(e, 2.0F);
                u.level.m_6263_(null, e.m_20185_(), e.m_20186_(), e.m_20189_(), SoundEvents.f_12361_, SoundSource.PLAYERS, 5.0F, 0.4F);
                if (e instanceof ServerPlayer tp) {
                    tp.m_5661_(Component.m_237113_("Caught on Kokuo's horns!").m_130940_(ChatFormatting.WHITE), true);
                }
                LOG.info("caught {} at {} blocks into the charge", e.m_7755_().getString(), String.format("%.1f", u.done));
            } else if (e != u.t && d <= HIT_R) {
                u.hit.add(e);
                hurt(u, e, PASS_RAW);
                Vec3 side = new Vec3(-u.dir.f_82481_, 0.0D, u.dir.f_82479_);
                double s = e.m_20182_().m_82546_(p.m_20182_()).m_82526_(side) >= 0.0D ? 1.0D : -1.0D;
                NinjaCombat.freeze(e, 1, new Vec3(side.f_82479_ * s * 1.4D + u.dir.f_82479_ * 0.6D, 0.9D, side.f_82481_ * s * 1.4D + u.dir.f_82481_ * 0.6D));
                e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 60, 1));
                NinjaNet.shake(e, 1.5F);
            }
        }
        if (u.caught && u.t.m_6084_()) {
            Vec3 horns = p.m_20182_().m_82549_(u.dir.m_82490_(HORN_FORWARD)).m_82520_(0.0D, HORN_UP, 0.0D);
            hold(u.t, horns);
        } else if (u.t.m_6084_()) {
            u.t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
        }
        if (u.done >= u.length) {
            phase(u, TOSS);
            NinjaCombat.animate(p, "ninjatools:ult_uppercut", 1.0F);
        }
    }

    /** Anything in Kokuo's way is smashed: a SMASH_HALF*2+1 wide, SMASH_H tall box ahead. */
    private static void smash(Ult u, Vec3 at) {
        Vec3 side = new Vec3(-u.dir.f_82481_, 0.0D, u.dir.f_82479_);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (double f = 0.0D; f <= 2.0D; f += 1.0D) {
            for (int s = -SMASH_HALF; s <= SMASH_HALF; s++) {
                Vec3 c = at.m_82549_(u.dir.m_82490_(f + 1.0D)).m_82549_(side.m_82490_(s));
                for (int y = 0; y < SMASH_H; y++) {
                    pos.m_122169_(c.f_82479_, at.f_82480_ + y, c.f_82481_);
                    BlockState st = u.level.m_8055_(pos);
                    if (st.m_60795_() || !Planetoid.takeable(u.level, pos, st)) {
                        continue;
                    }
                    if ((u.smashed & 3) == 0) {
                        u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, st), pos.m_123341_() + 0.5D, pos.m_123342_() + 0.5D,
                                pos.m_123343_() + 0.5D, 6, 0.4D, 0.4D, 0.4D, 0.2D);
                    }
                    u.level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 3);
                    u.smashed++;
                }
            }
        }
    }

    private static void hold(LivingEntity t, Vec3 at) {
        t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        t.m_20334_(0.0D, 0.0D, 0.0D);
        t.f_19864_ = true;
        t.f_19789_ = 0.0F;
        t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
    }

    /** Kokuo throws its head up: they fly. */
    private static void toss(Ult u) {
        LivingEntity t = u.t;
        Vec3 front = u.p.m_20182_().m_82549_(u.dir.m_82490_(HORN_FORWARD)).m_82520_(0.0D, HORN_UP, 0.0D);
        if (t.m_6084_() && (u.caught || t.m_20182_().m_82554_(front) < 8.0D)) {
            hurt(u, t, TOSS_RAW);
            NinjaCombat.freeze(t, 1, new Vec3(u.dir.f_82479_ * 0.7D, 2.3D, u.dir.f_82481_ * 0.7D));
            NinjaCombat.trackLaunch(u.p, t);
            NinjaNet.shake(t, 3.0F);
        }
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(front) < 400.0D) {
                NinjaNet.orb(o, front, 11.0F, 22, OrbClient.STEAM);
            }
        }
        u.level.m_8767_(ParticleTypes.f_123796_, front.f_82479_, front.f_82480_, front.f_82481_, 200, 3.0D, 3.0D, 3.0D, 0.3D);
        u.level.m_6263_(null, front.f_82479_, front.f_82480_, front.f_82481_, SoundEvents.f_11937_, SoundSource.PLAYERS, 6.0F, 0.4F);
        NinjaCombat.scSound(u.level, front, "explosion", SoundEvents.f_11913_, 5.0F, 0.9F);
        quake(u, front, 2.0F);
        LOG.info("toss: caught {}, smashed {} blocks, trail {} geysers", u.caught, u.smashed, u.trail.size());
    }

    /** The trail erupts, start to end, a few geysers a tick. */
    private static void boil(Ult u) {
        for (int i = 0; i < GEYSERS_PER_TICK && u.geysers < u.trail.size(); i++) {
            Vec3 at = u.trail.get(u.geysers++);
            for (ServerPlayer o : u.level.m_6907_()) {
                if (o.m_20182_().m_82554_(at) < SEEN) {
                    NinjaNet.geyser(o, at.f_82479_, at.f_82480_, at.f_82481_, GEYSER_LIFE);
                }
            }
            u.level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 40, 1.2D, 2.0D, 1.2D, 0.15D);
            u.level.m_8767_(ParticleTypes.f_123759_, at.f_82479_, at.f_82480_ + 0.5D, at.f_82481_, 15, 1.0D, 0.3D, 1.0D, 0.1D);
            if (u.geysers % 2 == 0) {
                u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11937_, SoundSource.PLAYERS, 3.0F, 0.6F);
            }
            for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(at, at).m_82377_(GEYSER_R, 3.0D, GEYSER_R))) {
                if (e == u.p || !e.m_6084_() || e.m_7307_(u.p)) {
                    continue;
                }
                hurt(u, e, GEYSER_RAW);
                NinjaCombat.freeze(e, 1, new Vec3(0.0D, 1.2D, 0.0D));
            }
        }
    }

    private static void steam(Ult u, Vec3 at, int n, double spread) {
        u.level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_ + 2.0D, at.f_82481_, n, spread, 2.0D, spread, 0.05D);
    }

    private static void phase(Ult u, int phase) {
        u.phase = phase;
        u.phaseAt = u.age;
        int left = switch (phase) {
            case FORM -> FORM_TICKS + 80;
            case CHARGE -> (int) Math.ceil((u.length - u.done) / CHARGE_SPEED) + TOSS_TICKS + END_TICKS + 4;
            case TOSS -> TOSS_TICKS + END_TICKS + 2;
            default -> END_TICKS;
        };
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(u.p.m_20182_()) < SEEN) {
                NinjaNet.kokuo(o, u.p.m_19879_(), phase, u.yaw, left);
            }
        }
    }

    private static void end(Ult u) {
        try {
            if (CustomAnimations.isPlaying(u.p, "ninjatools:ram_charge")) {
                CustomAnimations.stopAnimation(u.p);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
        if (u.phase != END) {
            phase(u, END);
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
