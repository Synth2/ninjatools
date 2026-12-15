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
import net.minecraft.world.level.Level;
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
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Matatabi's Ultimate (Ultimates.BLUE_CAT, the Two-Tails): BLUE FLAME CAT POUNCE. A giant cat of blue flames forms
 * round you (drawn on the client, BlueCatClient: ShinobiCraft's own panther model in Matatabi's own flame texture).
 * 1. FORM: it rises round you.
 * 2. CLAWS: three swipes (right, left, right). Each rakes CLAW_LINES parallel claw marks across the ground through the
 *    target, crossing at them: REAL trenches (top TRENCH_DEPTH ground blocks gone, soul soil floor) with blue (soul) fire
 *    burning in them; the fire goes out after FIRE_LIFE, the trenches stay. Anyone a claw passes is hit and set alight.
 * 3. POUNCE: they're pinned in blue flames; you leap high over them (the cat with you), hang, then dive.
 * 4. IMPACT: a dome of blue fire (OrbClient.MATATABI), a crater, blue fire all over the crater floor, they're blown up,
 *    everyone near is thrown. You're safe from the fire, the blast and the fall (SAFE ticks after).
 * Needs Matatabi (two tails) and its cloak. Damage as other Ultimates (raw, PvpMelee.jutsuShare for players).
 * Logged as "[ninjatools/bluecat]".
 *
 * SRG names: m_7731_ setBlock, m_8055_ getBlockState, m_60795_ isAir, m_247087_ canBeReplaced, m_6924_ getHeight,
 * m_20334_ setDeltaMovement, f_19864_ hurtMarked, m_6021_ teleportTo, m_20254_ setSecondsOnFire, m_8767_ sendParticles,
 * m_6263_ playSound, m_45976_ getEntitiesOfClass, m_7307_ isAlliedTo, m_20095_ clearFire, f_19789_ fallDistance.
 */
final class BlueCatPounce {
    private static final Logger LOG = LogManager.getLogger("ninjatools/bluecat");
    // Phases (also sent to the client, BlueCatClient).
    static final int FORM = 0;
    static final int CLAW_RIGHT = 1;
    static final int CLAW_LEFT = 2;
    static final int LEAP = 3;
    static final int END = 4;
    static final int FORM_TICKS = 12;
    /** When each claw swipe starts (ticks into the Ultimate) and its angle round the target (degrees). */
    private static final int[] CLAW_AT = {FORM_TICKS, FORM_TICKS + 11, FORM_TICKS + 22};
    private static final double[] CLAW_ANGLE = {-22.0D, 22.0D, 0.0D};
    private static final int LEAP_AT = FORM_TICKS + 36;
    private static final int RISE = 14;
    private static final int HANG = 6;
    private static final int DIVE = 6;
    private static final double APEX = 24.0D;
    /** After the impact the cat bursts and fades over this long (and the crater gets its fire). */
    static final int END_TICKS = 16;
    /** Claw marks: how many side by side, how far apart, how fast they rake (blocks a tick), how far past the target. */
    static final int CLAW_LINES = 3;
    static final double CLAW_GAP = 3.2D;
    static final double CLAW_SPEED = 5.0D;
    private static final double CLAW_PAST = 12.0D;
    private static final double CLAW_MIN = 16.0D;
    private static final int TRENCH_DEPTH = 3;
    private static final double CLAW_HIT_R = 2.4D;
    private static final float CLAW_RAW = 30.0F;
    private static final float IMPACT_RAW = 180.0F;
    private static final float SPLASH_RAW = 45.0F;
    private static final double SPLASH_R = 20.0D;
    private static final int CRATER = 14;
    private static final int CRATER_FIRES = 90;
    static final float ORB_RADIUS = 30.0F;
    private static final int ORB_LIFE = 34;
    /** Blue fire goes out after this long (the trenches stay). */
    private static final int FIRE_LIFE = 400;
    private static final long SAFE = 60L;
    private static final double SEEN = 160.0D;

    /** One claw mark being raked: from start to end, its head moving CLAW_SPEED a tick. */
    private static final class Claw {
        final Vec3 start;
        final Vec3 end;
        final double length;
        final Vec3 dir;
        final Vec3 side;
        double done;
        final Set<LivingEntity> hit = new HashSet<>();

        Claw(Vec3 start, Vec3 end) {
            this.start = start;
            this.end = end;
            Vec3 d = end.m_82546_(start);
            this.length = d.m_82553_();
            this.dir = d.m_82490_(1.0D / Math.max(1.0E-4D, length));
            this.side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        }
    }

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final List<Claw> claws = new ArrayList<>();
        int age;
        Vec3 leapFrom;
        Vec3 pinned;
        int impactAt = -1;
        int trenchBlocks;
        int fires;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
        }
    }

    private record Fire(ServerLevel level, BlockPos pos, long until) {
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static final ArrayDeque<Fire> FIRES = new ArrayDeque<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private BlueCatPounce() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(BlueCatPounce::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, BlueCatPounce::onAttacked);
    }

    static boolean available(ServerPlayer p) {
        return EntityBijuManager.getTails(p) == 2 && EntityBijuManager.cloakLevel(p) > 0;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        ULTS.add(u);
        phase(u, FORM, yawTo(p.m_20182_(), t.m_20182_()));
        NinjaCombat.holdPose(p, "ninjatools:water_raise");
        p.m_5661_(Component.m_237113_("BLUE FLAME CAT POUNCE").m_130944_(ChatFormatting.BLUE, ChatFormatting.BOLD), true);
        NinjaCombat.scSound(u.level, p.m_20182_(), "matatabi_roar1", SoundEvents.f_11705_, 5.0F, 1.0F);
        u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11874_, SoundSource.PLAYERS, 4.0F, 0.5F);
        u.level.m_8767_(ParticleTypes.f_123745_, p.m_20185_(), p.m_20186_() + 3.0D, p.m_20189_(), 120, 3.0D, 4.0D, 3.0D, 0.08D);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("Blue flames take the shape of a cat...").m_130940_(ChatFormatting.BLUE), true);
        }
        LOG.info("{} on {} at {} blocks", p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.1f", p.m_20270_(t)));
    }

    /** You: the fire, the blast and the fall can't hurt you during it or SAFE ticks after. */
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
                || src.m_276093_(DamageTypes.f_268468_) || src.m_7639_() == p) {
            event.setCanceled(true);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        putOutFires();
        if (ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            SAFE_UNTIL.put(u.p, u.level.m_46467_() + SAFE);
            try {
                tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Blue Flame Cat Pounce failed", ex);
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
        ServerPlayer p = u.p;
        if (!p.m_6084_() || p.m_9236_() != u.level) {
            u.done = true;
            return;
        }
        p.m_20095_();
        p.f_19789_ = 0.0F;
        for (int i = 0; i < CLAW_AT.length; i++) {
            if (u.age == CLAW_AT[i] && u.t.m_6084_()) {
                swipe(u, i);
            }
        }
        rake(u);
        if (u.impactAt < 0) {
            if (u.age < LEAP_AT) {
                // Rooted while the cat claws (it's you doing it).
                p.m_20334_(0.0D, Math.min(0.0D, p.m_20184_().f_82480_), 0.0D);
                p.f_19864_ = true;
                if (u.age > CLAW_AT[CLAW_AT.length - 1] && u.t.m_6084_()) {
                    // Pinned in blue flames for the pounce.
                    pin(u);
                }
                if (u.age % 3 == 0) {
                    u.level.m_8767_(ParticleTypes.f_123745_, p.m_20185_(), p.m_20186_() + 4.0D, p.m_20189_(), 6, 2.5D, 3.5D, 2.5D, 0.03D);
                }
            } else {
                leap(u);
            }
        } else if (u.age == u.impactAt + 12) {
            craterFires(u);
        } else if (u.age >= u.impactAt + END_TICKS) {
            u.done = true;
        }
        if (u.age > LEAP_AT + RISE + HANG + DIVE + 40) {
            u.done = true;
        }
    }

    /** One claw swipe: CLAW_LINES marks through the target at this swipe's angle, from as far back as you stand. */
    private static void swipe(Ult u, int i) {
        Vec3 from = u.p.m_20182_();
        Vec3 at = u.t.m_20182_();
        Vec3 flat = new Vec3(at.f_82479_ - from.f_82479_, 0.0D, at.f_82481_ - from.f_82481_);
        double dist = flat.m_82553_();
        flat = dist < 1.0E-3D ? new Vec3(u.p.m_20154_().f_82479_, 0.0D, u.p.m_20154_().f_82481_).m_82541_() : flat.m_82490_(1.0D / dist);
        double a = Math.toRadians(CLAW_ANGLE[i]);
        Vec3 dir = new Vec3(flat.f_82479_ * Math.cos(a) - flat.f_82481_ * Math.sin(a), 0.0D, flat.f_82479_ * Math.sin(a) + flat.f_82481_ * Math.cos(a));
        Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        double back = Math.max(CLAW_MIN, dist - 2.0D);
        int phase = i % 2 == 0 ? CLAW_RIGHT : CLAW_LEFT;
        phase(u, phase, yawTo(from, at));
        NinjaCombat.animate(u.p, phase == CLAW_RIGHT ? "ninjatools:cat_claw_right" : "ninjatools:cat_claw_left", 1.0F);
        for (int k = 0; k < CLAW_LINES; k++) {
            double off = (k - (CLAW_LINES - 1) / 2.0D) * CLAW_GAP;
            Vec3 s = at.m_82549_(dir.m_82490_(-back)).m_82549_(side.m_82490_(off));
            Vec3 e = at.m_82549_(dir.m_82490_(CLAW_PAST)).m_82549_(side.m_82490_(off));
            s = new Vec3(s.f_82479_, from.f_82480_, s.f_82481_);
            Claw c = new Claw(s, e);
            u.claws.add(c);
            for (ServerPlayer o : u.level.m_6907_()) {
                if (o.m_20182_().m_82554_(at) < SEEN) {
                    NinjaNet.catClaw(o, s, e, (int) Math.ceil(c.length / CLAW_SPEED) + 30);
                }
            }
        }
        u.level.m_6263_(null, from.f_82479_, from.f_82480_, from.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 5.0F, 0.4F);
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11705_, SoundSource.PLAYERS, 4.0F, 0.6F);
        if (i == 0) {
            NinjaCombat.scSound(u.level, from, "matatabi_roar2", SoundEvents.f_11705_, 4.0F, 1.1F);
        }
        quake(u, at, 0.9F);
    }

    /** Every claw mark's head moves on: carves its trench, sets it burning, hits anyone it passes. */
    private static void rake(Ult u) {
        for (Iterator<Claw> it = u.claws.iterator(); it.hasNext(); ) {
            Claw c = it.next();
            double from = c.done;
            c.done = Math.min(c.length, c.done + CLAW_SPEED);
            for (double d = from; d < c.done; d += 0.7D) {
                Vec3 at = c.start.m_82549_(c.dir.m_82490_(d));
                trench(u, at.m_82549_(c.side.m_82490_(-0.5D)), false, c);
                trench(u, at.m_82549_(c.side.m_82490_(0.5D)), true, c);
            }
            Vec3 head = c.start.m_82549_(c.dir.m_82490_(c.done));
            int gy = surface(u.level, head);
            Vec3 h = new Vec3(head.f_82479_, gy, head.f_82481_);
            u.level.m_8767_(ParticleTypes.f_123745_, h.f_82479_, h.f_82480_ + 1.0D, h.f_82481_, 14, 0.8D, 1.2D, 0.8D, 0.06D);
            for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(h, h).m_82377_(CLAW_HIT_R, 4.0D, CLAW_HIT_R))) {
                if (e == u.p || !e.m_6084_() || e.m_7307_(u.p) || !c.hit.add(e)) {
                    continue;
                }
                hurt(u, e, CLAW_RAW);
                e.m_20254_(5);
                Vec3 push = c.side.m_82490_(e.m_20182_().m_82546_(h).m_82526_(c.side) >= 0.0D ? 0.7D : -0.7D);
                if (e == u.t) {
                    // The target is held for the next claw.
                    e.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 12, 0, false, false));
                    NinjaCombat.freeze(e, 1, new Vec3(push.f_82479_ * 0.3D, 0.25D, push.f_82481_ * 0.3D));
                } else {
                    NinjaCombat.freeze(e, 1, new Vec3(push.f_82479_, 0.45D, push.f_82481_));
                }
                u.level.m_8767_(ParticleTypes.f_123745_, e.m_20185_(), e.m_20186_() + 1.0D, e.m_20189_(), 30, 0.4D, 0.6D, 0.4D, 0.12D);
                NinjaNet.shake(e, 1.0F);
            }
            if (c.done >= c.length) {
                it.remove();
            }
        }
    }

    /** One column of a claw mark: the top TRENCH_DEPTH ground blocks gone, soul soil under, blue fire if `fire`. */
    private static void trench(Ult u, Vec3 at, boolean fire, Claw c) {
        int x = (int) Math.floor(at.f_82479_);
        int z = (int) Math.floor(at.f_82481_);
        int ref = (int) Math.floor(at.f_82480_);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int top = Integer.MIN_VALUE;
        for (int y = ref + 8; y >= ref - 12; y--) {
            BlockState s = u.level.m_8055_(pos.m_122178_(x, y, z));
            if (!s.m_60795_() && !s.m_247087_() && s.m_60819_().m_76178_()) {
                top = y;
                break;
            }
        }
        if (top == Integer.MIN_VALUE) {
            return;
        }
        // Grass and flowers on top go too.
        BlockState above = u.level.m_8055_(pos.m_122178_(x, top + 1, z));
        if (!above.m_60795_() && above.m_247087_() && above.m_60819_().m_76178_()) {
            u.level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 3);
        }
        int bottom = top + 1;
        for (int y = top; y > top - TRENCH_DEPTH; y--) {
            BlockState s = u.level.m_8055_(pos.m_122178_(x, y, z));
            if (!Planetoid.takeable(u.level, pos, s)) {
                break;
            }
            if (((x + y + z) & 3) == 0) {
                u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, s), x + 0.5D, y + 0.5D, z + 0.5D, 4, 0.3D, 0.3D, 0.3D, 0.1D);
            }
            u.level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 3);
            u.trenchBlocks++;
            bottom = y;
        }
        BlockPos floor = new BlockPos(x, bottom - 1, z);
        BlockState f = u.level.m_8055_(floor);
        if (Planetoid.takeable(u.level, floor, f)) {
            u.level.m_7731_(floor, Blocks.f_50136_.m_49966_(), 3);
        }
        if (fire) {
            light(u, floor.m_7494_());
        }
    }

    /** Blue fire at pos if it's free and on soul soil (it goes out after FIRE_LIFE). */
    private static void light(Ult u, BlockPos pos) {
        if (!u.level.m_8055_(pos).m_60795_() || u.level.m_8055_(pos.m_7495_()).m_60734_() != Blocks.f_50136_) {
            return;
        }
        u.level.m_7731_(pos, Blocks.f_50084_.m_49966_(), 3);
        FIRES.add(new Fire(u.level, pos.m_7949_(), u.level.m_46467_() + FIRE_LIFE));
        u.fires++;
    }

    private static void putOutFires() {
        while (!FIRES.isEmpty()) {
            Fire f = FIRES.peekFirst();
            if (f.level.m_46467_() < f.until) {
                return;
            }
            FIRES.pollFirst();
            if (f.level.m_46749_(f.pos) && f.level.m_8055_(f.pos).m_60734_() == Blocks.f_50084_) {
                f.level.m_7731_(f.pos, Blocks.f_50016_.m_49966_(), 3);
            }
        }
    }

    /** Ground height (first free block above the top) at a spot. */
    private static int surface(ServerLevel level, Vec3 at) {
        return level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.f_82479_), (int) Math.floor(at.f_82481_));
    }

    /** They're held where they stand, wrapped in blue flames. */
    private static void pin(Ult u) {
        LivingEntity t = u.t;
        if (u.pinned == null) {
            u.pinned = t.m_20182_();
            if (t instanceof ServerPlayer tp) {
                tp.m_5661_(Component.m_237113_("Pinned by blue flames!").m_130940_(ChatFormatting.BLUE), true);
            }
        }
        t.m_6021_(u.pinned.f_82479_, u.pinned.f_82480_, u.pinned.f_82481_);
        t.m_20334_(0.0D, 0.0D, 0.0D);
        t.f_19864_ = true;
        t.f_19789_ = 0.0F;
        t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
        if (u.age % 2 == 0) {
            u.level.m_8767_(ParticleTypes.f_123745_, t.m_20185_(), t.m_20186_() + 1.0D, t.m_20189_(), 8, 0.5D, 0.9D, 0.5D, 0.02D);
        }
    }

    /** The pounce: up in an arc to APEX over them, a moment's hang, then straight down onto them. */
    private static void leap(Ult u) {
        ServerPlayer p = u.p;
        int k = u.age - LEAP_AT;
        if (u.t.m_6084_()) {
            pin(u);
        }
        if (u.pinned == null) {
            u.pinned = u.t.m_20182_();
        }
        if (k == 0) {
            u.leapFrom = p.m_20182_();
            phase(u, LEAP, yawTo(u.leapFrom, u.pinned));
            NinjaCombat.holdPose(p, "ninjatools:cat_pounce");
            u.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11874_, SoundSource.PLAYERS, 5.0F, 0.6F);
            u.level.m_8767_(ParticleTypes.f_123745_, p.m_20185_(), p.m_20186_() + 0.5D, p.m_20189_(), 160, 3.0D, 0.5D, 3.0D, 0.25D);
            quake(u, p.m_20182_(), 1.0F);
        }
        Vec3 apex = u.pinned.m_82520_(0.0D, APEX, 0.0D);
        Vec3 want;
        if (k < RISE) {
            double s = (k + 1) / (double) RISE;
            double flat = s * s * (3.0D - 2.0D * s);
            double up = 1.0D - (1.0D - s) * (1.0D - s);
            want = new Vec3(u.leapFrom.f_82479_ + (apex.f_82479_ - u.leapFrom.f_82479_) * flat,
                    u.leapFrom.f_82480_ + (apex.f_82480_ - u.leapFrom.f_82480_) * up,
                    u.leapFrom.f_82481_ + (apex.f_82481_ - u.leapFrom.f_82481_) * flat);
        } else if (k < RISE + HANG) {
            if (k == RISE) {
                NinjaNet.slowMo(p, HANG + DIVE);
                if (u.t instanceof ServerPlayer tp) {
                    NinjaNet.slowMo(tp, HANG + DIVE);
                }
                NinjaCombat.scSound(u.level, apex, "matatabi_roar1", SoundEvents.f_11705_, 5.0F, 0.9F);
            }
            want = apex;
        } else {
            double s = (k - RISE - HANG + 1) / (double) DIVE;
            want = apex.m_82520_(0.0D, (u.pinned.f_82480_ + 0.3D - apex.f_82480_) * s * s, 0.0D);
            if (s >= 1.0D || p.m_20182_().m_82554_(u.pinned) < 1.5D) {
                impact(u);
                return;
            }
        }
        Vec3 v = want.m_82546_(p.m_20182_());
        p.m_20334_(v.f_82479_, v.f_82480_, v.f_82481_);
        p.f_19864_ = true;
        u.level.m_8767_(ParticleTypes.f_123745_, p.m_20185_(), p.m_20186_() + 3.0D, p.m_20189_(), 10, 2.5D, 3.0D, 2.5D, 0.04D);
    }

    /** The dive lands: a dome of blue fire, a crater, them blown up, everyone near thrown. */
    private static void impact(Ult u) {
        ServerPlayer p = u.p;
        u.impactAt = u.age;
        Vec3 c = u.pinned;
        p.m_20334_(0.0D, 0.0D, 0.0D);
        p.f_19864_ = true;
        phase(u, END, yawTo(u.leapFrom, c));
        LivingEntity t = u.t;
        if (t.m_6084_()) {
            hurt(u, t, IMPACT_RAW);
            t.m_20254_(8);
            NinjaCombat.freeze(t, 1, new Vec3(0.0D, 1.4D, 0.0D));
            NinjaCombat.trackLaunch(p, t);
            NinjaNet.shake(t, 3.0F);
        }
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < 400.0D) {
                NinjaNet.orb(o, c.m_82520_(0.0D, 1.0D, 0.0D), ORB_RADIUS, ORB_LIFE, OrbClient.MATATABI);
            }
        }
        u.level.m_255391_(p, c.f_82479_, c.f_82480_, c.f_82481_, 6.0F, false, Level.ExplosionInteraction.NONE);
        new EventSphericalExplosion(Craters.on(u.level), p, (int) Math.floor(c.f_82479_), (int) Math.floor(c.f_82480_), (int) Math.floor(c.f_82481_),
                CRATER, 0L, 0.0F);
        u.level.m_8767_(ParticleTypes.f_123745_, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 700, 8.0D, 5.0D, 8.0D, 0.5D);
        u.level.m_8767_(ParticleTypes.f_123746_, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 120, 8.0D, 4.0D, 8.0D, 0.1D);
        u.level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_ + 2.0D, c.f_82481_, 5, 4.0D, 2.0D, 4.0D, 0.0D);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 6.0F, 0.5F);
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11874_, SoundSource.PLAYERS, 6.0F, 0.4F);
        NinjaCombat.scSound(u.level, c, "matatabi_roar2", SoundEvents.f_11705_, 6.0F, 0.8F);
        quake(u, c, 3.0F);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82400_(SPLASH_R))) {
            if (e == p || e == t || !e.m_6084_() || e.m_7307_(p) || e.m_20182_().m_82554_(c) > SPLASH_R) {
                continue;
            }
            Vec3 d = e.m_20182_().m_82546_(c);
            Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
            flat = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
            double k = 1.0D - e.m_20182_().m_82554_(c) / SPLASH_R;
            hurt(u, e, SPLASH_RAW * (float) k);
            e.m_20254_(5);
            NinjaCombat.freeze(e, 1, new Vec3(flat.f_82479_ * (0.8D + 1.4D * k), 0.4D + 0.6D * k, flat.f_82481_ * (0.8D + 1.4D * k)));
        }
        LOG.info("impact on {}: trench blocks {}, fires {}, crater {}", t.m_7755_().getString(), u.trenchBlocks, u.fires, CRATER);
    }

    /** Once the crater is dug: blue fire all over its floor and rim. */
    private static void craterFires(Ult u) {
        Vec3 c = u.pinned;
        java.util.Random rnd = new java.util.Random();
        int before = u.fires;
        for (int i = 0; i < CRATER_FIRES; i++) {
            double a = rnd.nextDouble() * Math.PI * 2.0D;
            double r = 2.0D + rnd.nextDouble() * (CRATER + 3.0D);
            int x = (int) Math.floor(c.f_82479_ + Math.cos(a) * r);
            int z = (int) Math.floor(c.f_82481_ + Math.sin(a) * r);
            int y = u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos floor = new BlockPos(x, y - 1, z);
            if (Math.abs(y - c.f_82480_) > CRATER + 6) {
                continue;
            }
            if (Planetoid.takeable(u.level, floor, u.level.m_8055_(floor))) {
                u.level.m_7731_(floor, Blocks.f_50136_.m_49966_(), 3);
            }
            light(u, floor.m_7494_());
        }
        LOG.info("crater fires {}", u.fires - before);
    }

    private static void end(Ult u) {
        try {
            for (String pose : new String[]{"ninjatools:cat_pounce", "ninjatools:water_raise", "ninjatools:cat_claw_right", "ninjatools:cat_claw_left"}) {
                if (CustomAnimations.isPlaying(u.p, pose)) {
                    CustomAnimations.stopAnimation(u.p);
                }
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
        if (u.impactAt < 0) {
            // Cut short: the cat just fades.
            phase(u, END, u.p.m_146908_());
        }
        u.p.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0, false, false));
        LOG.info("ended after {} ticks", u.age);
    }

    private static void phase(Ult u, int phase, float yaw) {
        int left = switch (phase) {
            case FORM -> LEAP_AT + RISE + HANG + DIVE + END_TICKS + 4;
            case END -> END_TICKS;
            default -> LEAP_AT + RISE + HANG + DIVE + END_TICKS + 4 - u.age;
        };
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(u.p.m_20182_()) < SEEN) {
                NinjaNet.catFx(o, u.p.m_19879_(), phase, yaw, Math.max(1, left));
            }
        }
    }

    /** Minecraft yaw (degrees) looking from a to b. */
    private static float yawTo(Vec3 a, Vec3 b) {
        return (float) Math.toDegrees(Math.atan2(-(b.f_82479_ - a.f_82479_), b.f_82481_ - a.f_82481_));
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
