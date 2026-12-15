package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityChidori;
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * The Chidori, reworked on top of ShinobiCraft's (its entity, chakra cost, damage and lightning strike stay theirs).
 *
 * - Holding it makes you fast (Speed III, up to VII at full charge; past half charge without a Sharingan you get
 *   dizzy, nausea). Running with it you lean low with the hand trailing at your hip
 *   (ninjatools:chidori_run) and it tears a trail of sparks and smoke along the ground; every tick of running charges
 *   it, up to CHARGE_BONUS more damage after CHARGE_FULL ticks. Stopping lets the charge drain.
 * - The strike lands on M1 on someone, or after a swing (the client's jutsu rush: homing with a Sharingan, a straight
 *   line without one, so they can sidestep) on the first enemy right in front of you within RUSH_WINDOW ticks; also
 *   when ShinobiCraft's own Chidori would have struck (intercepted). It's ShinobiCraft's own hit
 *   (EntityLightningArc.onStruck, its jutsu damage source, baseDamage * damageMultiplier), plus the charge.
 * - Impact (drawn since 4.243: flash + impact lines through them, a cone of lightning out of their back, dust ring;
 *   lightning along your arm while carried; a last burst and a lightning trail on release; no vanilla particles).
 * - Impale: the Chidori is spent, they're run through and carried on your arm for CARRY_TICKS (ninjatools:
 *   chidori_impale), crackling and bleeding, then you rip free: they're thrown off, paralysed, and bleed for a while.
 * - Swinging before it has formed (ShinobiCraft's first 40 ticks) says so.
 * The game log gets a "[ninjatools/chidori]" line per strike and release.
 *
 * SRG names: m_6846_ getPlayerList, m_11314_ getPlayers, m_9236_ level, m_45976_ getEntitiesOfClass, m_20191_
 * getBoundingBox, m_82400_ inflate, m_6084_ isAlive, f_20911_ swinging, f_20913_ swingTime, f_19797_ tickCount,
 * m_20154_ getLookAngle, m_20182_ position, m_20280_ distanceToSqr, m_7307_ isAlliedTo, m_5833_ isSpectator,
 * m_46467_ getGameTime, m_5661_ displayClientMessage, m_7292_ addEffect, m_146870_ discard, m_7640_ getDirectEntity,
 * m_20334_ setDeltaMovement, f_19864_ hurtMarked, f_19862_ horizontalCollision, m_6021_ teleportTo, m_183634_
 * resetFallDistance, m_6469_ hurt, m_269291_ damageSources, m_269425_ magic, m_8767_ sendParticles, m_6263_ playSound,
 * m_213877_ isRemoved, f_8906_ connection, m_9774_ teleport.
 */
final class ChidoriAssist {
    /** ShinobiCraft's Chidori can't strike before this many ticks. */
    private static final int FORMED_AT = 40;
    /** After a swing, how long the strike waits for someone to be in reach (covers the jutsu rush dash). */
    private static final long RUSH_WINDOW = 16L;
    private static final double REACH = 3.0D;
    private static final double FACING = 0.3D;
    /** One strike per click (the M1 and its swing would otherwise both strike). */
    private static final long STRIKE_GAP = 8L;
    /** Blocks per tick that count as running (walking is about 0.2). */
    private static final double RUN_SPEED = 0.15D;
    private static final int CHARGE_FULL = 40;
    private static final float CHARGE_BONUS = 0.5F;
    /** Speed amplifier while holding it (III), plus up to this much more at full charge (VII). */
    private static final int SPEED_AMP = 2;
    private static final int SPEED_CHARGE_AMP = 4;
    /** Nausea from running it charged without a Sharingan, refreshed every second; lingers a bit after. */
    private static final int DIZZY_TICKS = 100;
    private static final int CARRY_TICKS = 12;
    private static final double CARRY_SPEED = 0.55D;
    private static final int PARALYSIS_TICKS = 45;
    private static final int BLEED_TICKS = 100;
    /** Over 10 so the damage isn't eaten by the hurt cooldown. */
    private static final int BLEED_EVERY = 12;
    private static final float BLEED_DAMAGE = 1.0F;
    private static final ParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55F, 0.0F, 0.02F), 1.1F);
    /** Six Paths Chidori (Sasuke's Rinnegan): flicker reach, extra damage, ShinobiCraft's black (its Six Paths colour). */
    private static final double SIX_REACH = 12.0D;
    private static final float SIX_BONUS = 1.0F;
    private static final int BLACK = 0x101010;
    private static final int WHITE = 0xFFFFFF;
    private static final ParticleOptions BLACK_DUST = new DustParticleOptions(new Vector3f(0.04F, 0.02F, 0.06F), 0.7F);
    private static final Random RANDOM = new Random();
    private static final String RUN = "ninjatools:chidori_run";
    private static final String IMPALE = "ninjatools:chidori_impale";
    private static final Logger LOG = LogManager.getLogger("ninjatools/chidori");

    /** Per player: last swing waiting to strike, last strike, charge, last position, last "still forming" note. */
    private static final class Run {
        long swung = -1L;
        long struck = -1L;
        long told = -1L;
        int charge;
        Vec3 lastPos;
    }

    private static final class Impale {
        final ServerPlayer by;
        final LivingEntity target;
        final Vec3 dir;
        int ticks;

        Impale(ServerPlayer by, LivingEntity target, Vec3 dir) {
            this.by = by;
            this.target = target;
            this.dir = dir;
        }
    }

    private record Bleed(ServerPlayer by, long until) {
    }

    private static final Map<ServerPlayer, Run> RUNS = new WeakHashMap<>();
    private static final List<Impale> IMPALES = new ArrayList<>();
    private static final Map<LivingEntity, Bleed> BLEEDS = new WeakHashMap<>();
    /** Set while our own strike goes through, so the interception of ShinobiCraft's strike lets it pass. */
    private static boolean striking;
    private static Field baseDamage;
    private static Method damageMultiplier;

    private ChidoriAssist() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ChidoriAssist::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, AttackEntityEvent.class, ChidoriAssist::onAttack);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingAttackEvent.class, ChidoriAssist::onJutsuHit);
    }

    /** The Chidori in this player's hand, if any. */
    static EntityChidori.EC held(ServerPlayer p) {
        for (EntityChidori.EC c : p.m_9236_().m_45976_(EntityChidori.EC.class, p.m_20191_().m_82400_(4.0D))) {
            if (c.m_6084_() && c.getOwner() == p) {
                return c;
            }
        }
        return null;
    }

    /** Running someone through right now (either side). */
    static boolean impaling(LivingEntity e) {
        for (Impale i : IMPALES) {
            if (i.by == e || i.target == e) {
                return true;
            }
        }
        return false;
    }

    private static Run run(ServerPlayer p) {
        return RUNS.computeIfAbsent(p, k -> new Run());
    }

    // ---- triggers ------------------------------------------------------------------------------------------------

    /** M1 on someone: the strike instead of a punch. */
    private static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof LivingEntity target)
                || !NinjaCombat.enabled.get() || JutsuClash.busy(p) || impaling(p) || RasenganChidori.busy(p)) {
            return;
        }
        EntityChidori.EC c = held(p);
        if (c == null || !formed(p, c)) {
            return;
        }
        event.setCanceled(true);
        if (!recentlyStruck(p) && !swapping(p)) {
            strike(p, c, target);
        }
    }

    /** ShinobiCraft's own Chidori strike (its crosshair targeting): ours instead, so it impales too. */
    private static void onJutsuHit(LivingAttackEvent event) {
        if (striking || !(event.getSource().m_7640_() instanceof EntityChidori.EC c) || !(c.getOwner() instanceof ServerPlayer p)
                || !NinjaCombat.enabled.get()) {
            return;
        }
        event.setCanceled(true);
        // During the swap strikes only their own stabs and finish count (the click that started them also sets off
        // ShinobiCraft's own lunge, which used to land a normal strike and end the sequence a few ticks in).
        if (c.m_6084_() && !recentlyStruck(p) && !impaling(p) && !swapping(p) && event.getEntity() != p) {
            strike(p, c, event.getEntity());
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !NinjaCombat.enabled.get()) {
            return;
        }
        tickImpales();
        tickSwaps();
        tickBleeds();
        for (ServerPlayer p : event.getServer().m_6846_().m_11314_()) {
            Run r = run(p);
            Vec3 pos = p.m_20182_();
            double moved = r.lastPos == null ? 0.0D : Math.hypot(pos.f_82479_ - r.lastPos.f_82479_, pos.f_82481_ - r.lastPos.f_82481_);
            r.lastPos = pos;
            EntityChidori.EC c = p.m_6084_() && !JutsuClash.busy(p) && !impaling(p) ? held(p) : null;
            if (c == null) {
                r.charge = 0;
                r.swung = -1L;
                stopPose(p, RUN);
                continue;
            }
            // Speed III, up to Speed VII at full charge.
            p.m_7292_(new MobEffectInstance(MobEffects.f_19596_, 10, SPEED_AMP + r.charge * SPEED_CHARGE_AMP / CHARGE_FULL, false, false));
            // That speed is too much for normal eyes: from half charge, without a Sharingan, the world swims.
            if (r.charge * 2 >= CHARGE_FULL && !Kits.sharingan(p) && !sixPaths(p) && p.m_9236_().m_46467_() % 20L == 0L) {
                p.m_7292_(new MobEffectInstance(MobEffects.f_19604_, DIZZY_TICKS, 0, false, false));
            }
            if (moved > RUN_SPEED) {
                runningTick(p, r);
            } else {
                // The Rinnegan's black Chidori builds up just being held (the overload); others run down.
                r.charge = sixPaths(p) ? Math.min(CHARGE_FULL, r.charge + 1) : Math.max(0, r.charge - 2);
                stopPose(p, RUN);
            }
            swingTick(p, r, c);
            if (sixPaths(p)) {
                blackLook(c, r.charge * 100 / CHARGE_FULL);
                blackAura(p, c);
            } else if (Cursemark.heaven(p)) {
                blackLook(c, 0);
                markAura(p, c);
            }
        }
    }

    /** Running with it: the pose, the charge, and the sparks it drags along the ground. */
    private static void runningTick(ServerPlayer p, Run r) {
        r.charge = Math.min(CHARGE_FULL, r.charge + 1);
        try {
            if (!CustomAnimations.isPlaying(p)) {
                NinjaCombat.holdPose(p, RUN);
            }
        } catch (RuntimeException ex) {
            // No pose then.
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 look = p.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        // The right hand's side, a little behind you, on the ground.
        Vec3 hand = p.m_20182_().m_82549_(flat.m_82490_(-0.4D)).m_82520_(-flat.f_82481_ * 0.45D, 0.1D, flat.f_82479_ * 0.45D);
        level.m_8767_(ParticleTypes.f_175830_, hand.f_82479_, hand.f_82480_, hand.f_82481_, 4, 0.12D, 0.05D, 0.12D, 0.15D);
        level.m_8767_(ParticleTypes.f_123762_, hand.f_82479_, hand.f_82480_, hand.f_82481_, 1, 0.05D, 0.0D, 0.05D, 0.01D);
        long now = level.m_46467_();
        if (now % 6L == 0L) {
            NinjaCombat.scSound(p, "electricity", SoundEvents.f_12089_, 0.35F, 1.2F);
        }
        if (now % 10L == 0L) {
            int bars = r.charge * 5 / CHARGE_FULL;
            p.m_5661_(Component.m_237113_("CHIDORI ").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD)
                    .m_7220_(Component.m_237113_("▮".repeat(bars)).m_130940_(ChatFormatting.AQUA))
                    .m_7220_(Component.m_237113_("▯".repeat(5 - bars)).m_130940_(ChatFormatting.DARK_GRAY)), true);
        }
    }

    /** A swing (the jutsu rush): strike the first enemy that ends up right in front of you within RUSH_WINDOW ticks. */
    private static void swingTick(ServerPlayer p, Run r, EntityChidori.EC c) {
        long now = p.m_9236_().m_46467_();
        boolean swingStart = p.f_20911_ && p.f_20913_ <= 1;
        if (swingStart && (r.swung < 0L || now - r.swung > 3L) && !recentlyStruck(p) && formed(p, c)) {
            r.swung = now;
        }
        if (r.swung < 0L) {
            return;
        }
        if (now - r.swung > RUSH_WINDOW || now < r.swung) {
            r.swung = -1L;
            return;
        }
        if (swapping(p)) {
            r.swung = -1L;
            return;
        }
        LivingEntity target = inFront(p);
        if (target == null && sixPaths(p)) {
            // Out of reach with the Rinnegan: Amenotejikara swap strikes (the user's pick for long range).
            LivingEntity far = NinjaCombat.findTarget(p, SWAP_REACH);
            if (far != null && !swapping(p)) {
                r.swung = -1L;
                startSwaps(p, c, far);
                return;
            }
        }
        if (target != null) {
            strike(p, c, target);
        }
    }

    // ---- Six Paths Chidori at range: Amenotejikara swap strikes ------------------------------------------------------

    /** How far they can be; the stabs after the swap; ticks between swaps; each stab's damage. */
    private static final double SWAP_REACH = 24.0D;
    private static final int SWAP_STABS = 3;
    private static final int SWAP_GAP = 4;
    private static final float STAB_RAW = 14.0F;
    private static final double STAB_RADIUS = 1.7D;

    private static final class Swap {
        final ServerPlayer p;
        final EntityChidori.EC c;
        final LivingEntity target;
        int t;
        int stabs;
        double angle;

        Swap(ServerPlayer p, EntityChidori.EC c, LivingEntity target) {
            this.p = p;
            this.c = c;
            this.target = target;
        }
    }

    private static final List<Swap> SWAPS = new ArrayList<>();

    private static boolean swapping(ServerPlayer p) {
        for (Swap s : SWAPS) {
            if (s.p == p) {
                return true;
            }
        }
        return false;
    }

    /** First the swap itself: you and them trade places in a flash. */
    private static void startSwaps(ServerPlayer p, EntityChidori.EC c, LivingEntity target) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 mine = p.m_20182_();
        Vec3 theirs = target.m_20182_();
        swapFlash(level, mine, theirs);
        teleport(p, theirs, mine);
        teleport(target, mine, theirs);
        Swap s = new Swap(p, c, target);
        s.angle = Math.atan2(mine.f_82481_ - theirs.f_82481_, mine.f_82479_ - theirs.f_82479_);
        SWAPS.add(s);
        p.m_5661_(Component.m_237113_("AMENOTEJIKARA!").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), true);
        LOG.info("Six Paths Chidori: {} swapped with {} at {} blocks", p.m_7755_().getString(), target, String.format("%.1f", mine.m_82554_(theirs)));
    }

    private static void tickSwaps() {
        for (Iterator<Swap> it = SWAPS.iterator(); it.hasNext(); ) {
            Swap s = it.next();
            s.t++;
            if (!s.p.m_6084_() || !s.target.m_6084_() || s.p.m_9236_() != s.target.m_9236_() || s.c.m_213877_()) {
                it.remove();
                continue;
            }
            // Held while it happens.
            s.target.m_7292_(new MobEffectInstance((net.minecraft.world.effect.MobEffect) net.narutomod.registry.ModEffects.PARALYSIS.get(),
                    4, 0, false, false));
            if (s.t % SWAP_GAP != 0) {
                continue;
            }
            ServerLevel level = (ServerLevel) s.p.m_9236_();
            Vec3 at = s.target.m_20182_();
            if (s.stabs < SWAP_STABS) {
                // Blink to a new side and stab.
                s.angle += 2.2D + RANDOM.nextDouble() * 0.6D;
                Vec3 to = at.m_82520_(Math.cos(s.angle) * STAB_RADIUS, 0.0D, Math.sin(s.angle) * STAB_RADIUS);
                Vec3 from = s.p.m_20182_();
                bolt(level, from.m_82520_(0.0D, 1.0D, 0.0D), to.m_82520_(0.0D, 1.0D, 0.0D), true, 5);
                level.m_8767_(ParticleTypes.f_123789_, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_, 20, 0.3D, 0.6D, 0.3D, 0.05D);
                teleport(s.p, to, at);
                stab(s, level);
                s.stabs++;
                continue;
            }
            // The last one: out behind them, and the full Six Paths Chidori through them.
            it.remove();
            Vec3 dir = NinjaCombat.flatDir(s.p, s.target);
            Vec3 behind = at.m_82546_(dir.m_82490_(STAB_RADIUS));
            teleport(s.p, behind, at);
            swapFinish = true;
            try {
                strike(s.p, s.c, s.target);
            } finally {
                swapFinish = false;
            }
        }
    }

    /** The swap strikes end in the cut-through, not the overload. */
    private static boolean swapFinish;

    // ---- Six Paths Chidori up close: the Onyx overload ----------------------------------------------------------

    /** Its blast's reach and hit grow with the charge: base + per full charge. */
    private static final double OVERLOAD_R = 4.0D;
    private static final double OVERLOAD_R_CHARGE = 5.0D;
    private static final float OVERLOAD_RAW = 20.0F;
    private static final float OVERLOAD_RAW_CHARGE = 40.0F;
    private static final int OVERLOAD_PIN = 50;

    /**
     * The black Chidori's charge goes off on them: a dome of black lightning (OrbClient.ONYX), bolts every way, a crater
     * and dark cracks across the ground, everyone in reach pinned (ShinobiCraft's Paralysis) and shocked.
     */
    private static void overload(ServerPlayer p, LivingEntity target, float charge) {
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 c = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        double radius = OVERLOAD_R + OVERLOAD_R_CHARGE * charge;
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < 200.0D) {
                NinjaNet.orb(o, c, (float) radius, 18, OrbClient.ONYX);
            }
        }
        for (int k = 0; k < 10 + (int) (8 * charge); k++) {
            Vec3 d = new Vec3(RANDOM.nextGaussian(), RANDOM.nextGaussian() * 0.6D, RANDOM.nextGaussian()).m_82541_()
                    .m_82490_(radius * (0.6D + 0.5D * RANDOM.nextDouble()));
            bolt(level, c, c.m_82549_(d), true, 10);
        }
        Vec3 feet = target.m_20182_();
        new net.narutomod.event.EventSphericalExplosion(level, p, (int) Math.floor(feet.f_82479_), (int) Math.floor(feet.f_82480_),
                (int) Math.floor(feet.f_82481_), (int) Math.round(2.0D + 3.0D * charge), 0L, 0.0F);
        cracks(level, feet, radius);
        float raw = OVERLOAD_RAW + OVERLOAD_RAW_CHARGE * charge;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new net.minecraft.world.phys.AABB(c, c).m_82400_(radius))) {
            if (e == p || !e.m_6084_() || e.m_7307_(p) || e.m_20182_().m_82554_(c) > radius) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeSenjutsuDamage(p, p), PvpMelee.jutsuShare(e, raw));
            e.m_7292_(new MobEffectInstance((net.minecraft.world.effect.MobEffect) net.narutomod.registry.ModEffects.PARALYSIS.get(),
                    OVERLOAD_PIN, 0, false, false));
            if (e != target) {
                bolt(level, c, e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D), true, 8);
            }
        }
        level.m_8767_(BLACK_DUST, c.f_82479_, c.f_82480_, c.f_82481_, 30, radius * 0.4D, 0.6D, radius * 0.4D, 0.0D);
        NinjaCombat.scSound(level, c, "explosion", SoundEvents.f_11913_, 3.0F, 0.9F);
        play(level, c, SoundEvents.f_12090_, 2.0F, 0.6F);
        for (ServerPlayer o : level.m_6907_()) {
            double d = o.m_20182_().m_82554_(c);
            if (d < 48.0D) {
                NinjaNet.shake(o, (float) (2.5D * (1.0D - d / 48.0D)) + 0.3F);
            }
        }
        LOG.info("Onyx overload: {} on {}, charge {}%, radius {}", p.m_7755_().getString(), target, Math.round(charge * 100.0F),
                String.format("%.1f", radius));
    }

    /** Dark cracks running out across the ground (the top block of each step along 7 lines). */
    private static void cracks(ServerLevel level, Vec3 at, double radius) {
        net.minecraft.world.level.block.state.BlockState dark = net.minecraft.world.level.block.Blocks.f_152551_.m_49966_();
        double start = RANDOM.nextDouble() * Math.PI * 2.0D;
        net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int line = 0; line < 7; line++) {
            double a = start + line * Math.PI * 2.0D / 7.0D;
            double wobble = 0.0D;
            for (double d = 1.5D; d < radius * 1.2D; d += 0.8D) {
                wobble += (RANDOM.nextDouble() - 0.5D) * 0.5D;
                double x = at.f_82479_ + Math.cos(a + wobble * 0.3D) * d;
                double z = at.f_82481_ + Math.sin(a + wobble * 0.3D) * d;
                int y = level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x),
                        (int) Math.floor(z)) - 1;
                pos.m_122169_(x, y, z);
                net.minecraft.world.level.block.state.BlockState s = level.m_8055_(pos);
                if (Math.abs(y - at.f_82480_) < 4.0D && Planetoid.takeable(level, pos, s)) {
                    level.m_7731_(pos, dark, 3);
                }
            }
        }
    }

    private static void stab(Swap s, ServerLevel level) {
        LivingEntity t = s.target;
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeSenjutsuDamage(s.c, s.p), PvpMelee.jutsuShare(t, STAB_RAW));
        Vec3 at = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.55D, 0.0D);
        for (int k = 0; k < 3; k++) {
            Vec3 d = new Vec3(RANDOM.nextGaussian(), RANDOM.nextGaussian() * 0.6D, RANDOM.nextGaussian()).m_82541_().m_82490_(1.4D);
            bolt(level, at, at.m_82549_(d), true, 5);
        }
        level.m_8767_(BLOOD, at.f_82479_, at.f_82480_, at.f_82481_, 10, 0.2D, 0.2D, 0.2D, 0.1D);
        NinjaCombat.animate(s.p, IMPALE, 2.0F);
        NinjaCombat.scSound(t, "chidori", SoundEvents.f_12089_, 0.9F, 1.4F);
        NinjaCombat.shakeBoth(s.p, t, 0.8F);
    }

    private static void swapFlash(ServerLevel level, Vec3 a, Vec3 b) {
        for (Vec3 v : new Vec3[]{a, b}) {
            level.m_8767_(ParticleTypes.f_123789_, v.f_82479_, v.f_82480_ + 1.0D, v.f_82481_, 40, 0.4D, 0.8D, 0.4D, 0.1D);
            level.m_8767_(BLACK_DUST, v.f_82479_, v.f_82480_ + 1.0D, v.f_82481_, 6, 0.3D, 0.5D, 0.3D, 0.0D);
            level.m_6263_(null, v.f_82479_, v.f_82480_, v.f_82481_, SoundEvents.f_11757_, net.minecraft.sounds.SoundSource.PLAYERS, 1.2F, 0.6F);
        }
    }

    /** To a spot, turned toward another. */
    private static void teleport(LivingEntity e, Vec3 to, Vec3 lookAt) {
        float yaw = (float) Math.toDegrees(Math.atan2(-(lookAt.f_82479_ - to.f_82479_), lookAt.f_82481_ - to.f_82481_));
        e.m_20334_(0.0D, 0.0D, 0.0D);
        e.m_183634_();
        if (e instanceof ServerPlayer sp) {
            sp.f_8906_.m_9774_(to.f_82479_, to.f_82480_, to.f_82481_, yaw, 0.0F);
        } else {
            e.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
            e.m_146922_(yaw);
        }
    }

    private static boolean recentlyStruck(ServerPlayer p) {
        Run r = run(p);
        long now = p.m_9236_().m_46467_();
        return r.struck >= 0L && now - r.struck < STRIKE_GAP && now >= r.struck;
    }

    private static boolean formed(ServerPlayer p, EntityChidori.EC c) {
        if (c.f_19797_ > FORMED_AT) {
            return true;
        }
        Run r = run(p);
        long now = p.m_9236_().m_46467_();
        if (r.told < 0L || now - r.told >= 10L || now < r.told) {
            r.told = now;
            p.m_5661_(Component.m_237113_("Chidori is still forming...").m_130940_(ChatFormatting.AQUA), true);
        }
        return false;
    }

    // ---- the strike and the impale -------------------------------------------------------------------------------

    /** ShinobiCraft's own Chidori hit plus the charge, then the Chidori is spent and they're run through. */
    private static void strike(ServerPlayer p, EntityChidori.EC c, LivingEntity target) {
        Run r = run(p);
        float charge = r.charge / (float) CHARGE_FULL;
        boolean six = sixPaths(p);
        r.struck = p.m_9236_().m_46467_();
        r.swung = -1L;
        r.charge = 0;
        boolean hit = false;
        float damage = 0.0F;
        striking = true;
        try {
            if (baseDamage == null) {
                baseDamage = EntityChidori.EC.class.getDeclaredField("baseDamage");
                baseDamage.setAccessible(true);
                damageMultiplier = EntityChidori.EC.class.getDeclaredMethod("damageMultiplier");
                damageMultiplier.setAccessible(true);
            }
            damage = baseDamage.getFloat(c) * (Float) damageMultiplier.invoke(c) * (1.0F + CHARGE_BONUS * charge);
            if (six) {
                damage *= 1.0F + SIX_BONUS;
            }
            DamageSource source = six || c.is6PathMode() ? ItemJutsu.causeSenjutsuDamage(c, p) : ItemJutsu.causeJutsuDamage(c, p);
            hit = EntityLightningArc.onStruck(target, source, damage);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.error("Chidori strike failed", ex);
        } finally {
            striking = false;
        }
        LOG.info("Chidori strike on {}: damage {} (charge {}%) landed {}", target, damage, Math.round(charge * 100.0F), hit);
        c.m_146870_();
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 at = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.55D, 0.0D);
        boolean black = six || c.is6PathMode() || Cursemark.heaven(p);
        impact(level, p, target, at, black);
        NinjaCombat.scSound(target, "chidori", SoundEvents.f_12089_, 1.4F, 1.0F);
        play(level, at, SoundEvents.f_12089_, 0.8F, 1.4F);
        NinjaCombat.shakeBoth(p, target, 1.2F);
        NinjaNet.stopDash(p);
        if (six && swapFinish) {
            p.m_5661_(Component.m_237113_("SIX PATHS CHIDORI!").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), true);
            slashThrough(p, target);
            return;
        }
        if (six) {
            // Up close: the charge goes off as a sphere of black lightning.
            p.m_5661_(Component.m_237113_(charge >= 1.0F ? "ONYX OVERLOAD! (FULL CHARGE)" : "ONYX OVERLOAD!")
                    .m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), true);
            overload(p, target, charge);
            return;
        }
        p.m_5661_(Component.m_237113_(charge >= 1.0F ? "CHIDORI! (FULL CHARGE)" : "CHIDORI!")
                .m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        IMPALES.add(new Impale(p, target, NinjaCombat.flatDir(p, target)));
        NinjaCombat.holdPose(p, IMPALE);
    }

    /**
     * The impact, drawn (rework 2026-11-06, no reference: the anime's look): a white-blue flash at your hand with impact
     * lines and streaks punching straight through (ClashClient HIT_HEAVY along the strike), lightning bursting out of
     * their back in a wide cone (EXIT_BOLTS of the Chidori's own drawn bolts), a dust ring rolling out under them.
     */
    private static final int EXIT_BOLTS = 12;
    private static final double EXIT_CONE = Math.toRadians(50.0D);

    private static void impact(ServerLevel level, ServerPlayer p, LivingEntity target, Vec3 at, boolean black) {
        Vec3 dir = NinjaCombat.flatDir(p, target);
        Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        Vec3 hand = at.m_82546_(dir.m_82490_(target.m_20205_() * 0.5D));
        NinjaCombat.hitFx(level, ClashClient.HIT_HEAVY, hand, dir);
        NinjaCombat.hitFx(level, ClashClient.DUST, target.m_20182_().m_82520_(0.0D, 0.5D, 0.0D), null);
        Vec3 exit = at.m_82549_(dir.m_82490_(target.m_20205_() * 0.5D + 0.1D));
        for (int k = 0; k < EXIT_BOLTS; k++) {
            double th = RANDOM.nextDouble() * Math.PI * 2.0D;
            double sp = EXIT_CONE * Math.sqrt(RANDOM.nextDouble());
            Vec3 d = dir.m_82490_(Math.cos(sp)).m_82549_(side.m_82490_(Math.sin(sp) * Math.cos(th)))
                    .m_82520_(0.0D, Math.sin(sp) * Math.sin(th) * 0.8D, 0.0D);
            bolt(level, exit, exit.m_82549_(d.m_82490_(4.5D + RANDOM.nextDouble() * 3.5D)), black, 10);
        }
    }

    /** Carried on your arm: you keep driving forward, they stay skewered in front of you, crackling and bleeding. */
    private static void tickImpales() {
        Iterator<Impale> it = IMPALES.iterator();
        while (it.hasNext()) {
            Impale i = it.next();
            i.ticks++;
            boolean broken = !i.by.m_6084_() || i.by.m_213877_() || !i.target.m_6084_() || i.target.m_213877_()
                    || i.by.m_9236_() != i.target.m_9236_() || JutsuClash.busy(i.by);
            if (broken || i.ticks >= CARRY_TICKS || i.ticks > 2 && i.by.f_19862_) {
                it.remove();
                release(i, broken);
                continue;
            }
            i.by.m_20334_(i.dir.f_82479_ * CARRY_SPEED, Math.min(i.by.m_20184_().f_82480_, 0.0D), i.dir.f_82481_ * CARRY_SPEED);
            i.by.f_19864_ = true;
            i.by.m_183634_();
            Vec3 front = i.by.m_20182_().m_82549_(i.dir.m_82490_(0.9D));
            i.target.m_20334_(0.0D, 0.0D, 0.0D);
            i.target.m_183634_();
            if (i.target instanceof ServerPlayer tp) {
                tp.f_8906_.m_9774_(front.f_82479_, front.f_82480_, front.f_82481_, tp.m_146908_(), tp.m_146909_());
            } else {
                i.target.m_6021_(front.f_82479_, front.f_82480_, front.f_82481_);
            }
            ServerLevel level = (ServerLevel) i.target.m_9236_();
            Vec3 at = front.m_82520_(0.0D, i.target.m_20206_() * 0.55D, 0.0D);
            if (i.ticks % 4 == 0) {
                NinjaCombat.scSound(i.target, "electricity", SoundEvents.f_12089_, 0.7F, 1.0F);
            }
            // Lightning crackling along your arm into them, and out of their back.
            boolean black = Cursemark.heaven(i.by) || sixPaths(i.by);
            Vec3 hand = i.by.m_20182_().m_82520_(0.0D, 1.3D, 0.0D).m_82549_(i.dir.m_82490_(0.3D));
            bolt(level, hand, at.m_82546_(i.dir.m_82490_(0.2D)), black, 3);
            if (i.ticks % 2 == 0) {
                Vec3 exit = at.m_82549_(i.dir.m_82490_(i.target.m_20205_() * 0.5D));
                Vec3 d = i.dir.m_82549_(new Vec3(RANDOM.nextGaussian() * 0.5D, RANDOM.nextGaussian() * 0.4D, RANDOM.nextGaussian() * 0.5D)).m_82541_();
                bolt(level, exit, exit.m_82549_(d.m_82490_(2.0D + RANDOM.nextDouble() * 2.0D)), black, 3);
            }
        }
    }

    /** Ripped free: thrown off your arm, paralysed, bleeding. */
    private static void release(Impale i, boolean broken) {
        stopPose(i.by, IMPALE);
        if (!i.target.m_6084_() || i.target.m_213877_()) {
            return;
        }
        if (!broken) {
            NinjaCombat.freeze(i.target, 3, new Vec3(i.dir.f_82479_ * 0.9D, 0.3D, i.dir.f_82481_ * 0.9D));
            NinjaCombat.trackLaunch(i.by, i.target);
        }
        i.target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, PARALYSIS_TICKS, 4));
        i.target.m_7292_(new MobEffectInstance(MobEffects.f_19613_, PARALYSIS_TICKS, 1));
        BLEEDS.put(i.target, new Bleed(i.by, i.target.m_9236_().m_46467_() + BLEED_TICKS));
        ServerLevel level = (ServerLevel) i.target.m_9236_();
        Vec3 at = i.target.m_20182_().m_82520_(0.0D, i.target.m_20206_() * 0.55D, 0.0D);
        // Ripped free: a last burst of lightning out of them, and a lightning trail as they fly off.
        boolean black = Cursemark.heaven(i.by) || sixPaths(i.by);
        for (int k = 0; k < 8; k++) {
            Vec3 d = new Vec3(RANDOM.nextGaussian(), RANDOM.nextGaussian() * 0.6D, RANDOM.nextGaussian()).m_82541_();
            bolt(level, at, at.m_82549_(d.m_82490_(2.0D + RANDOM.nextDouble() * 2.5D)), black, 6);
        }
        if (!broken) {
            for (ServerPlayer o : level.m_6907_()) {
                if (o.m_20182_().m_82554_(at) < 160.0D) {
                    NinjaNet.rasenganTrail(o, i.target.m_19879_(), 16);
                }
            }
        }
        play(level, at, SoundEvents.f_12089_, 0.6F, 1.8F);
        LOG.info("Chidori release of {} after {} ticks (broken: {})", i.target, i.ticks, broken);
    }

    // ---- Six Paths Chidori ----------------------------------------------------------------------------------------

    static boolean sixPaths(ServerPlayer p) {
        return SasukeRinnegan.wearing(p);
    }

    /** The Chidori's black look (ChidoriLook draws it): this tag on the ball, synced to everyone. */
    static final String BLACK_TAG = "ninjatools:chidori_style:1";

    /** The black tag, plus how charged it is (ChidoriLook swells it), in steps of 10%. */
    private static void blackLook(EntityChidori.EC c, int percent) {
        String name = BLACK_TAG + ":" + (percent / 10 * 10);
        if (c.m_7770_() == null || !c.m_7770_().getString().equals(name)) {
            c.m_6593_(Component.m_237113_(name));
        }
    }

    /**
     * A drawn bolt (ChidoriLook) for everyone near, black or blue. Replaced ShinobiCraft's EntityLightningArc here
     * (2026-11-05 Chidori rework: those arcs read as big flat panels).
     */
    static void bolt(ServerLevel level, Vec3 from, Vec3 to, boolean black, int ticks) {
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(from) < 128.0D) {
                NinjaNet.chidoriBolt(o, from, to, black ? 1 : 0, ticks);
            }
        }
    }

    private static void arc(ServerLevel level, Vec3 from, Vec3 to, int colour, int life, float wobble, float thickness) {
        bolt(level, from, to, colour != WHITE, life + 2);
    }

    /** Sasuke's Curse Mark: the Chidori's lightning runs black and wide from the hand, round a white core. */
    private static void markAura(ServerPlayer p, EntityChidori.EC c) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 at = c.m_20182_();
        // The black lightning itself is the ball's own look now (ChidoriLook); just the smoke of it here.
        level.m_8767_(BLACK_DUST, at.f_82479_, at.f_82480_, at.f_82481_, 2, 0.25D, 0.25D, 0.25D, 0.0D);
    }

    /** Black lightning crackling off the Chidori, over ShinobiCraft's own. */
    private static void blackAura(ServerPlayer p, EntityChidori.EC c) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        if (level.m_46467_() % 2L != 0L) {
            return;
        }
        Vec3 at = c.m_20182_();
        level.m_8767_(BLACK_DUST, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.2D, 0.2D, 0.2D, 0.0D);
    }

    /** Through them and out the other side: a black lightning cut across them, thrown back the way you came. */
    private static void slashThrough(ServerPlayer p, LivingEntity target) {
        Vec3 dir = NinjaCombat.flatDir(p, target);
        Vec3 from = p.m_20182_();
        Vec3 past = target.m_20182_().m_82549_(dir.m_82490_(2.5D));
        p.f_8906_.m_9774_(past.f_82479_, past.f_82480_, past.f_82481_, p.m_146908_(), p.m_146909_());
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 waist = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        Vec3 side = new Vec3(-dir.f_82481_ * 2.2D, 0.3D, dir.f_82479_ * 2.2D);
        arc(level, waist.m_82546_(side), waist.m_82549_(side), BLACK, 10, 0.15F, 1.2F);
        arc(level, waist.m_82546_(side), waist.m_82549_(side), WHITE, 6, 0.05F, 0.3F);
        arc(level, from.m_82520_(0.0D, 1.0D, 0.0D), past.m_82520_(0.0D, 1.0D, 0.0D), BLACK, 6, 0.3F, 0.6F);
        level.m_8767_(BLACK_DUST, waist.f_82479_, waist.f_82480_, waist.f_82481_, 50, 0.6D, 0.4D, 0.6D, 0.0D);
        play(level, waist, SoundEvents.f_12090_, 0.8F, 1.6F);
        release(new Impale(p, target, dir.m_82490_(-1.0D)), false);
        LOG.info("Six Paths Chidori: {} cut through {}", p.m_7755_().getString(), target);
    }

    /** Blood dripping, and a little damage every BLEED_EVERY ticks. */
    private static void tickBleeds() {
        Iterator<Map.Entry<LivingEntity, Bleed>> it = BLEEDS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, Bleed> e = it.next();
            LivingEntity t = e.getKey();
            long now = t.m_9236_().m_46467_();
            if (!t.m_6084_() || t.m_213877_() || now >= e.getValue().until() || now < e.getValue().until() - BLEED_TICKS) {
                it.remove();
                continue;
            }
            ServerLevel level = (ServerLevel) t.m_9236_();
            if (now % 2L == 0L) {
                level.m_8767_(BLOOD, t.m_20185_(), t.m_20186_() + t.m_20206_() * 0.5D, t.m_20189_(), 2, 0.2D, 0.3D, 0.2D, 0.0D);
            }
            if ((e.getValue().until() - now) % BLEED_EVERY == 0L) {
                t.m_6469_(t.m_269291_().m_269425_(), BLEED_DAMAGE);
            }
        }
    }

    private static void stopPose(ServerPlayer p, String id) {
        try {
            if (CustomAnimations.isPlaying(p, id)) {
                CustomAnimations.stopAnimation(p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }

    private static void play(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, sound, SoundSource.PLAYERS, volume, pitch);
    }

    /** The nearest enemy close in front of you. */
    private static LivingEntity inFront(ServerPlayer p) {
        Vec3 look = p.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        LivingEntity best = null;
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82400_(REACH))) {
            if (e == p || !e.m_6084_() || e.m_7307_(p) || e instanceof ServerPlayer sp && sp.m_5833_() || JutsuClash.busy(e)) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82546_(p.m_20182_());
            Vec3 toFlat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            double dist = toFlat.m_82553_();
            if (dist > REACH || Math.abs(to.f_82480_) > 2.5D || dist > 0.5D && toFlat.m_82490_(1.0D / dist).m_82526_(flat) < FACING) {
                continue;
            }
            if (best == null || e.m_20280_(p) < best.m_20280_(p)) {
                best = e;
            }
        }
        return best;
    }
}
