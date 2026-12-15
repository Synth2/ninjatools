package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Team Ultimate, the Parent and Child Rasengan (Naruto and Minato's, the user's pick, built to the Ichiban Kuji art in
 * tools/ref/parent_child_rasengan_ref.png): two teammates side by side (within PAIR), both with a Rasengan out and a full
 * meter. One presses Super on an enemy, the other has WINDOW ticks to press Super too.
 *
 * MERGE: both stand, each with the inner hand out, and their two Rasengans run together between them into one big
 * ball (drawn by ParentChildClient: countless thin wound chakra threads, a bright cyan rim). Flying Thunder God: both
 * vanish in a yellow flash and appear high in front of the enemy, side by side, the ball below their reaching hands
 * (HANG, the screen dimmed). DIVE: down they come, ball first, onto the enemy. GRIND: the ball drives them into the
 * ground, swelling, the ground breaking up round it (GRIND_SHARE of their max health in pulses). Then it goes off: a
 * Rasengan orb, a crater, the enemy flung far along the dive (BLAST_SHARE more).
 *
 * Solo only on a sparring dummy: a shadow clone of you (AnimatedClone) is the other parent. Logged as
 * "[ninjatools/parentchild]".
 *
 * SRG names: m_7307_ isAlliedTo, m_20270_ distanceTo, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_
 * resetFallDistance, m_20242_ setNoGravity, m_9774_ teleport, m_146870_ discard, m_7967_ addFreshEntity, m_6469_ hurt,
 * f_19802_ invulnerableTime, m_255391_ explode, m_45547_ clip, m_8767_ sendParticles, m_6263_ playSound, m_7639_
 * getEntity, m_7640_ getDirectEntity, m_45933_ getEntities, m_6021_ teleportTo, m_146922_ setYRot, m_5616_ setYHeadRot,
 * m_21557_ setNoAi, m_146909_ getXRot, m_146908_ getYRot, m_20154_ getLookAngle, m_6907_ players.
 */
final class ParentChild {
    private static final double PARTNER_RANGE = 40.0D;
    /** How close the two of you must stand. */
    private static final double PAIR = 8.0D;
    private static final double REACH = 50.0D;
    private static final long WINDOW = 40L;
    private static final int MERGE = 16;
    private static final int HANG = 8;
    private static final int DIVE = 7;
    private static final int GRIND = 34;
    private static final int PULSE = 5;
    private static final float GRIND_SHARE = 0.35F;
    private static final float BLAST_SHARE = 0.35F;
    /** The ball's radius: as it forms, when formed, and swollen at the end of the grind. */
    private static final float R_START = 0.35F;
    private static final float R_FORMED = 1.7F;
    private static final float R_END = 3.4F;
    /** Standing to merge: each parent this far to the side of the middle. */
    private static final double SIDE = 0.7D;
    /**
     * The inner hand from the feet in each pose (blocks forward, up), measured offline by tools/preview/scene_preview.py.
     * The dive puts the hands on the ball's top-back (CONTACT_BACK/UP, normalised), HAND_GAP either side of the middle.
     */
    private static final double MERGE_HAND_FWD = 0.86D;
    private static final double MERGE_HAND_UP = 1.19D;
    private static final double DIVE_HAND_FWD = 1.76D;
    private static final double DIVE_HAND_UP = 0.41D;
    private static final double CONTACT_BACK = 0.552D;
    private static final double CONTACT_UP = 0.834D;
    private static final double DIVE_SIDE = 0.52D;
    /** Where the ball appears after the Flying Thunder God: this far back from them and this high. */
    private static final double APEX_BACK = 6.0D;
    private static final double APEX_UP = 8.0D;
    private static final int CRATER = 14;
    private static final float ORB_RADIUS = 20.0F;
    private static final long SAFE_AFTER = 30L;
    private static final String MERGE_RIGHT = "ninjatools:pc_merge_right";
    private static final String MERGE_LEFT = "ninjatools:pc_merge_left";
    private static final String DIVE_RIGHT = "ninjatools:pc_dive_right";
    private static final String DIVE_LEFT = "ninjatools:pc_dive_left";
    private static final Logger LOG = LogManager.getLogger("ninjatools/parentchild");

    private record Request(ServerPlayer from, ServerPlayer partner, LivingEntity target, long until) {
    }

    private static final class Combo {
        final int id;
        final ServerPlayer a;
        /** The other parent: a teammate, or (solo on a dummy) null and a clone stands in. */
        final ServerPlayer b;
        AnimatedClone clone;
        final LivingEntity target;
        final ServerLevel level;
        /** Flat, from the two of you to them. */
        Vec3 dir;
        /** Flat, to the right of dir. */
        Vec3 right;
        /** Which side each one is on: +1 right, -1 left. */
        int aSide;
        Vec3 ball;
        /** Where you stand to merge (the middle between you, at your feet). */
        Vec3 home;
        Vec3 apex;
        Vec3 pin;
        float radius = R_START;
        int t;

        Combo(int id, ServerPlayer a, ServerPlayer b, LivingEntity target) {
            this.id = id;
            this.a = a;
            this.b = b;
            this.target = target;
            this.level = (ServerLevel) target.m_9236_();
        }

        boolean has(Entity e) {
            return e != null && (e == a || e == b || e == clone);
        }

        LivingEntity other() {
            return b != null ? b : clone;
        }
    }

    private static final List<Request> REQUESTS = new ArrayList<>();
    private static final List<Combo> COMBOS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();
    private static boolean dealing;
    private static int nextId = 1;

    private ParentChild() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ParentChild::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, ParentChild::onAttacked);
    }

    static boolean busy(LivingEntity e) {
        for (Combo c : COMBOS) {
            if (c.has(e) || c.target == e) {
                return true;
            }
        }
        return false;
    }

    /** For the Ultimates menu: same as Rasengan x Chidori (a teammate online, or a sparring dummy near). */
    static boolean available(ServerPlayer p) {
        return RasenganChidori.available(p);
    }

    private static long now(Entity e) {
        return e.m_9236_().m_46467_();
    }

    private static boolean hasRasengan(ServerPlayer p) {
        return RasenganAssist.held(p) != null;
    }

    private static void tell(ServerPlayer p, String text, ChatFormatting color) {
        if (p != null) {
            p.m_5661_(Component.m_237113_(text).m_130940_(color), true);
        }
    }

    private static ServerPlayer partner(ServerPlayer p) {
        ServerPlayer best = null;
        for (ServerPlayer o : p.m_9236_().m_7654_().m_6846_().m_11314_()) {
            if (o == p || !o.m_6084_() || o.m_5833_() || o.m_9236_() != p.m_9236_() || !p.m_7307_(o)
                    || p.m_20270_(o) > PARTNER_RANGE || NinjaCombat.meter(o) < 100.0F || busy(o) || !hasRasengan(o)) {
                continue;
            }
            if (best == null || p.m_20270_(o) < p.m_20270_(best)) {
                best = o;
            }
        }
        return best;
    }

    /** Super at full meter on a target, with the Parent and Child Rasengan picked. Pressed again while waiting: called off. */
    static void request(ServerPlayer p, LivingEntity target) {
        if (!hasRasengan(p)) {
            tell(p, "Parent and Child Rasengan: get your Rasengan out first", ChatFormatting.GRAY);
            return;
        }
        if (busy(target) || busy(p)) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (q.from() == p) {
                it.remove();
                tell(q.partner(), "Parent and Child Rasengan called off", ChatFormatting.GRAY);
                tell(p, "Parent and Child Rasengan called off", ChatFormatting.GRAY);
                return;
            }
        }
        ServerPlayer partner = partner(p);
        if (partner == null) {
            if (Sparring.isDummy(target)) {
                NinjaCombat.spendMeter(p);
                start(p, null, target);
            } else {
                tell(p, "Parent and Child Rasengan: a teammate needs a Rasengan out and a full meter", ChatFormatting.GRAY);
            }
            return;
        }
        if (p.m_20270_(partner) > PAIR) {
            String hint = "Parent and Child Rasengan: stand side by side (within " + (int) PAIR + " blocks)";
            tell(p, hint, ChatFormatting.YELLOW);
            tell(partner, hint, ChatFormatting.YELLOW);
            return;
        }
        REQUESTS.add(new Request(p, partner, target, now(p) + WINDOW));
        partner.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, (int) WINDOW, 5));
        partner.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("press Super with " + p.m_7755_().getString() + "!")
                .m_130940_(ChatFormatting.YELLOW)));
        partner.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("PARENT AND CHILD RASENGAN")
                .m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD)));
        tell(p, "Parent and Child Rasengan: waiting for " + partner.m_7755_().getString() + "... (Super again: call it off)", ChatFormatting.AQUA);
        LOG.info("Parent and Child: {} calls {} on {}", p.m_7755_().getString(), partner.m_7755_().getString(), target);
    }

    /** Super at full meter, whatever your pick: answers a teammate's call (true). */
    static boolean answer(ServerPlayer p) {
        if (NinjaCombat.meter(p) < 100.0F) {
            return false;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (q.partner() != p) {
                continue;
            }
            it.remove();
            ServerPlayer from = q.from();
            LivingEntity target = q.target();
            if (now(p) > q.until() || !from.m_6084_() || !target.m_6084_() || target.m_213877_() || busy(target)
                    || NinjaCombat.meter(from) < 100.0F || target.m_9236_() != p.m_9236_()) {
                return false;
            }
            if (!hasRasengan(from) || !hasRasengan(p)) {
                tell(p, "Parent and Child Rasengan: you both need a Rasengan out", ChatFormatting.GRAY);
                return true;
            }
            if (p.m_20270_(from) > PAIR) {
                String hint = "Parent and Child Rasengan: stand side by side (within " + (int) PAIR + " blocks)";
                tell(p, hint, ChatFormatting.YELLOW);
                tell(from, hint, ChatFormatting.YELLOW);
                return true;
            }
            NinjaCombat.spendMeter(from);
            NinjaCombat.spendMeter(p);
            start(from, p, target);
            return true;
        }
        return false;
    }

    private static void start(ServerPlayer a, ServerPlayer b, LivingEntity target) {
        Combo c = new Combo(nextId++, a, b, target);
        Vec3 home = b != null ? a.m_20182_().m_82549_(b.m_20182_()).m_82490_(0.5D) : a.m_20182_();
        Vec3 to = target.m_20182_().m_82546_(home);
        Vec3 flat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
        c.dir = flat.m_82556_() < 1.0E-4D ? NinjaCombat.flatLook(a) : flat.m_82541_();
        c.right = new Vec3(-c.dir.f_82481_, 0.0D, c.dir.f_82479_);
        if (b != null) {
            Vec3 ab = b.m_20182_().m_82546_(a.m_20182_());
            c.aSide = ab.m_82526_(c.right) >= 0.0D ? -1 : 1;
        } else {
            c.aSide = -1;
            // The other parent: a shadow clone of you, appearing at your right.
            c.clone = new AnimatedClone(a);
            Vec3 at = a.m_20182_().m_82549_(c.right.m_82490_(SIDE * 2.0D));
            c.clone.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
            c.clone.m_21557_(true);
            c.clone.m_20242_(true);
            c.level.m_7967_(c.clone);
            c.level.m_8767_(ParticleTypes.f_123759_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 20, 0.3D, 0.6D, 0.3D, 0.03D);
            home = a.m_20182_().m_82549_(c.right.m_82490_(SIDE));
        }
        // Both hand Rasengans are spent: they become the one ball.
        for (ServerPlayer p : new ServerPlayer[] {a, b}) {
            if (p != null) {
                EntityRasengan.EC real = RasenganAssist.held(p);
                if (real != null) {
                    real.m_146870_();
                }
                p.m_20242_(true);
            }
        }
        c.home = home;
        c.ball = mergeBall(c);
        COMBOS.add(c);
        pose(c, false);
        float yaw = yaw(c.dir);
        face(a, yaw);
        face(b, yaw);
        if (c.clone != null) {
            c.clone.m_146922_(yaw);
            c.clone.m_5616_(yaw);
        }
        Component title = Component.m_237113_("PARENT AND CHILD RASENGAN").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD);
        for (ServerPlayer sp : viewers(c)) {
            sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 24, 6));
            sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237119_()));
            sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            NinjaNet.superFx(sp, 0, MERGE);
            NinjaNet.shake(sp, 0.6F);
        }
        NinjaCombat.scSound(a, "rasengan_start", SoundEvents.f_11705_, 2.0F, 0.8F);
        LOG.info("Parent and Child: {} and {} on {}", name(a), b != null ? name(b) : "a clone", target);
    }

    private static float yaw(Vec3 dir) {
        return (float) Math.toDegrees(Math.atan2(-dir.f_82479_, dir.f_82481_));
    }

    /** Turns you to face along the move (yaw/pitch to m_9774_ are absolute: keep your own pitch). */
    private static void face(ServerPlayer p, float yaw) {
        if (p != null) {
            p.f_8906_.m_9774_(p.m_20185_(), p.m_20186_(), p.m_20189_(), yaw, p.m_146909_());
        }
    }

    private static String name(ServerPlayer p) {
        return p == null ? "-" : p.m_7755_().getString();
    }

    private static List<ServerPlayer> viewers(Combo c) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer sp : new ServerPlayer[] {c.a, c.b, c.target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null && !out.contains(sp)) {
                out.add(sp);
            }
        }
        return out;
    }

    /** The inner hand on the ball: the one on the left uses the right hand, the one on the right the left. */
    private static void pose(Combo c, boolean dive) {
        String leftOne = dive ? DIVE_RIGHT : MERGE_RIGHT;
        String rightOne = dive ? DIVE_LEFT : MERGE_LEFT;
        NinjaCombat.holdPose(c.a, c.aSide < 0 ? leftOne : rightOne);
        LivingEntity o = c.other();
        if (o != null) {
            NinjaCombat.holdPose(o, c.aSide < 0 ? rightOne : leftOne);
        }
    }

    private static void onAttacked(LivingAttackEvent event) {
        LivingEntity hurt = event.getEntity();
        Entity by = event.getSource().m_7639_();
        for (Combo c : COMBOS) {
            if (hurt == c.target && !dealing && (c.has(by) || event.getSource().m_7640_() instanceof EntityRasengan.EC)) {
                event.setCanceled(true);
                return;
            }
            if (c.has(hurt)) {
                event.setCanceled(true);
                return;
            }
        }
        if (hurt instanceof ServerPlayer p && by == p) {
            Long until = SAFE_UNTIL.get(p);
            if (until != null && now(p) <= until) {
                event.setCanceled(true);
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (now(q.from()) > q.until()) {
                it.remove();
                tell(q.from(), q.partner().m_7755_().getString() + " didn't answer", ChatFormatting.GRAY);
            }
        }
        for (Iterator<Combo> it = COMBOS.iterator(); it.hasNext(); ) {
            Combo c = it.next();
            c.t++;
            boolean broken = !c.target.m_6084_() || c.target.m_213877_() || !c.a.m_6084_() || c.a.m_9236_() != c.level
                    || c.b != null && (!c.b.m_6084_() || c.b.m_9236_() != c.level) || c.target.m_9236_() != c.level;
            boolean done;
            try {
                done = broken || tick(c);
            } catch (RuntimeException ex) {
                LOG.error("Parent and Child broke at tick {}", c.t, ex);
                done = true;
            }
            if (done) {
                if (broken) {
                    LOG.info("Parent and Child: called off at tick {} (someone left or died)", c.t);
                }
                end(c);
                it.remove();
            }
        }
    }

    /** While merging the ball sits in front of you both at chest height, its middle rising as it swells. */
    private static Vec3 mergeBall(Combo c) {
        return c.home.m_82549_(c.dir.m_82490_(MERGE_HAND_FWD + c.radius)).m_82520_(0.0D, MERGE_HAND_UP + c.radius * 0.25D, 0.0D);
    }

    /**
     * Where each parent's feet go, side +1 right / -1 left. Merging: fixed spots either side of home. Diving (the ref):
     * leaning in behind the ball and a little above it, the inner hand on its top-back.
     */
    private static Vec3 spot(Combo c, int side, boolean dive) {
        if (!dive) {
            return c.home.m_82549_(c.right.m_82490_(side * SIDE));
        }
        double r = c.radius;
        // Shoulder to shoulder, leaning over its top-back, the inner hands on it (the ref).
        return c.ball.m_82549_(c.dir.m_82490_(-CONTACT_BACK * r - DIVE_HAND_FWD)).m_82549_(c.right.m_82490_(side * DIVE_SIDE))
                .m_82520_(0.0D, CONTACT_UP * r - DIVE_HAND_UP, 0.0D);
    }

    private static void place(ServerPlayer p, Vec3 at) {
        p.m_20256_(Vec3.f_82478_);
        p.f_19864_ = true;
        p.m_183634_();
        if (p.m_20182_().m_82554_(at) > 0.05D) {
            p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, p.m_146908_(), p.m_146909_());
        }
    }

    private static void placeAll(Combo c, boolean dive) {
        place(c.a, spot(c, c.aSide, dive));
        Vec3 o = spot(c, -c.aSide, dive);
        if (c.b != null) {
            place(c.b, o);
        } else if (c.clone != null) {
            c.clone.m_6021_(o.f_82479_, o.f_82480_, o.f_82481_);
            c.clone.m_20256_(Vec3.f_82478_);
        }
    }

    private static void holdTarget(Combo c, Vec3 at) {
        LivingEntity t = c.target;
        t.m_20256_(Vec3.f_82478_);
        t.f_19864_ = true;
        t.m_183634_();
        if (t.m_20182_().m_82554_(at) > 0.1D) {
            if (t instanceof ServerPlayer tp) {
                tp.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, tp.m_146908_(), tp.m_146909_());
            } else {
                t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
            }
        }
    }

    private static Vec3 ground(ServerLevel level, Vec3 at, Entity except) {
        BlockHitResult hit = level.m_45547_(new ClipContext(at.m_82520_(0.0D, 1.0D, 0.0D), at.m_82520_(0.0D, -12.0D, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, except));
        return hit.m_6662_() == HitResult.Type.MISS ? at : hit.m_82450_();
    }

    /** True when it's over. */
    private static boolean tick(Combo c) {
        int t = c.t;
        if (t <= MERGE) {
            // Merging: the two Rasengans run together between you, swelling into one.
            float k = t / (float) MERGE;
            c.radius = R_START + (R_FORMED - R_START) * k * k * (3.0F - 2.0F * k);
            c.ball = mergeBall(c);
            placeAll(c, false);
            holdTarget(c, c.target.m_20182_());
            send(c, 0);
            if (t % 4 == 0) {
                NinjaCombat.scSound(c.level, c.ball, "rasengan_during", SoundEvents.f_11739_, 1.5F, 0.7F + k * 0.4F);
            }
            if (t == MERGE) {
                flicker(c);
            }
            return false;
        }
        int h = t - MERGE;
        if (h <= HANG) {
            placeAll(c, true);
            holdTarget(c, c.pin);
            send(c, 1);
            return false;
        }
        int d = h - HANG;
        if (d <= DIVE) {
            // Ball first, down onto them.
            float k = d / (float) DIVE;
            Vec3 goal = c.pin.m_82520_(0.0D, c.target.m_20206_() * 0.5D, 0.0D);
            Vec3 start = c.apex;
            c.ball = start.m_82549_(goal.m_82546_(start).m_82490_(k * k));
            placeAll(c, true);
            holdTarget(c, c.pin);
            send(c, 2);
            if (d == 1) {
                c.level.m_6263_(null, c.ball.f_82479_, c.ball.f_82480_, c.ball.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 2.5F, 0.6F);
            }
            if (d == DIVE) {
                contact(c);
            }
            return false;
        }
        int g = d - DIVE;
        if (g <= GRIND) {
            grind(c, g);
            return false;
        }
        blast(c);
        return true;
    }

    /** Flying Thunder God: both vanish in a flash and appear high in front of them, the ball below their hands. */
    private static void flicker(Combo c) {
        Vec3 tpos = c.target.m_20182_();
        c.pin = ground(c.level, tpos, c.target);
        if (c.pin.f_82480_ < tpos.f_82480_ - 6.0D) {
            c.pin = tpos;
        }
        for (Entity e : new Entity[] {c.a, c.b, c.clone}) {
            if (e != null) {
                Hiraishin.flash(c.level, e.m_20182_());
                if (e instanceof ServerPlayer sp) {
                    NinjaNet.yellowAfterimage(sp);
                }
            }
        }
        c.apex = c.pin.m_82549_(c.dir.m_82490_(-APEX_BACK)).m_82520_(0.0D, APEX_UP, 0.0D);
        c.ball = c.apex;
        placeAll(c, true);
        pose(c, true);
        for (Entity e : new Entity[] {c.a, c.b, c.clone}) {
            if (e != null) {
                Hiraishin.flash(c.level, e.m_20182_());
            }
        }
        c.level.m_6263_(null, c.apex.f_82479_, c.apex.f_82480_, c.apex.f_82481_, NinjaSounds.FLYING_THUNDER_GOD, SoundSource.PLAYERS, 4.0F, 1.0F);
        for (ServerPlayer sp : viewers(c)) {
            NinjaNet.slowMo(sp, HANG);
        }
        LOG.info("Parent and Child: Flying Thunder God to {} above {}", c.apex, c.pin);
    }

    /** The ball lands on them: everything jolts. */
    private static void contact(Combo c) {
        Vec3 at = c.ball;
        c.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 1.4F);
        NinjaCombat.scSound(c.level, at, "rasengan_during", SoundEvents.f_11739_, 3.0F, 0.6F);
        NinjaCombat.holdPose(c.target, "ninjatools:gut_punched");
        for (ServerPlayer sp : viewers(c)) {
            NinjaNet.shake(sp, 3.0F);
            NinjaNet.superFx(sp, 0, GRIND);
        }
        LOG.info("Parent and Child: contact on {}", c.target);
    }

    /** Driving them into the ground: the ball swells, the ground breaks up round it. */
    private static void grind(Combo c, int g) {
        float k = g / (float) GRIND;
        c.radius = R_FORMED + (R_END - R_FORMED) * k;
        Vec3 pinAt = c.pin;
        holdTarget(c, pinAt);
        // The ball sits on them, its bottom at their middle, sinking as it grinds.
        c.ball = pinAt.m_82520_(0.0D, c.target.m_20206_() * 0.5D + c.radius * 0.55D - k * 0.6D, 0.0D);
        placeAll(c, true);
        send(c, 3);
        if (g % PULSE == 0) {
            hurt(c, GRIND_SHARE * PULSE / GRIND);
            for (ServerPlayer sp : viewers(c)) {
                NinjaNet.shake(sp, 1.4F);
            }
            NinjaCombat.scSound(c.level, c.ball, "rasengan_during", SoundEvents.f_11739_, 2.5F, 0.6F + k * 0.3F);
        }
        double r = c.radius * 1.3D + 0.5D;
        for (int i = 0; i < 6; i++) {
            double a = g * 0.7D + i * Math.PI / 3.0D;
            c.level.m_8767_(ParticleTypes.f_123796_, pinAt.f_82479_ + Math.cos(a) * r, pinAt.f_82480_ + 0.2D, pinAt.f_82481_ + Math.sin(a) * r,
                    2, 0.2D, 0.05D, 0.2D, 0.05D);
        }
        if (g == GRIND / 2) {
            new EventSphericalExplosion(Craters.on(c.level), c.a, (int) pinAt.f_82479_, (int) pinAt.f_82480_, (int) pinAt.f_82481_, CRATER / 2, 0L, 0.0F);
        }
    }

    private static void hurt(Combo c, float share) {
        DamageSource source = ItemJutsu.causeJutsuDamageBypassArmor(c.a, c.a);
        c.target.f_19802_ = 0;
        dealing = true;
        try {
            c.target.m_6469_(source, Math.max(4.0F, PvpMelee.share(c.target, share)));
        } finally {
            dealing = false;
        }
    }

    /** It goes off: a Rasengan orb on a crater, the enemy flung far along the dive. */
    private static void blast(Combo c) {
        LivingEntity target = c.target;
        Vec3 at = c.ball;
        hurt(c, BLAST_SHARE);
        for (ServerPlayer p : new ServerPlayer[] {c.a, c.b}) {
            if (p != null) {
                SAFE_UNTIL.put(p, now(p) + SAFE_AFTER);
            }
        }
        c.level.m_255391_(c.a, at.f_82479_, at.f_82480_, at.f_82481_, 6.0F, false, Level.ExplosionInteraction.NONE);
        new EventSphericalExplosion(Craters.on(c.level), c.a, (int) c.pin.f_82479_, (int) c.pin.f_82480_, (int) c.pin.f_82481_, CRATER, 0L, 0.0F);
        c.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 8.0F, 0.6F);
        NinjaCombat.scSound(c.level, at, "rasenshuriken_explode", SoundEvents.f_11913_, 6.0F, 0.8F);
        for (ServerPlayer sp : c.level.m_6907_()) {
            if (sp.m_20182_().m_82554_(at) < 200.0D) {
                NinjaNet.orb(sp, at, ORB_RADIUS, 36, OrbClient.BLUE);
                NinjaNet.rasenganTrail(sp, target.m_19879_(), 30);
            }
        }
        send(c, 4);
        end(c);
        target.m_20256_(new Vec3(c.dir.f_82479_ * 2.6D, 1.3D, c.dir.f_82481_ * 2.6D));
        target.f_19864_ = true;
        NinjaCombat.trackLaunch(c.a, target);
        for (ServerPlayer p : new ServerPlayer[] {c.a, c.b}) {
            if (p != null) {
                p.m_20256_(new Vec3(-c.dir.f_82479_ * 0.6D, 0.8D, -c.dir.f_82481_ * 0.6D));
                p.f_19864_ = true;
            }
        }
        for (Entity e : c.level.m_45933_(c.a, new AABB(at, at).m_82400_(CRATER))) {
            if (e instanceof LivingEntity && e != target && !c.has(e) && e.m_6084_() && !e.m_7307_(c.a)) {
                Vec3 away = e.m_20182_().m_82546_(at).m_82541_();
                e.m_20256_(new Vec3(away.f_82479_ * 1.4D, 0.7D, away.f_82481_ * 1.4D));
                e.f_19864_ = true;
            }
        }
        Component finish = Component.m_237113_("ULTIMATE FINISH!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD);
        for (ServerPlayer sp : viewers(c)) {
            NinjaNet.shake(sp, 3.5F);
            NinjaNet.superFx(sp, 2, 12);
            sp.m_5661_(finish, true);
        }
        LOG.info("Parent and Child: blast at {}", c.pin);
    }

    /** The ball, drawn (ParentChildClient), for everyone near: phase 0 merge, 1 hang, 2 dive, 3 grind, 4 gone. */
    private static void send(Combo c, int phase) {
        for (ServerPlayer sp : c.level.m_6907_()) {
            if (sp.m_20182_().m_82554_(c.ball) < 160.0D) {
                NinjaNet.pcBall(sp, c.id, c.ball, c.radius, phase, c.dir);
            }
        }
    }

    private static void end(Combo c) {
        if (c.clone != null) {
            c.level.m_8767_(ParticleTypes.f_123759_, c.clone.m_20185_(), c.clone.m_20186_() + 1.0D, c.clone.m_20189_(), 20, 0.3D, 0.6D, 0.3D, 0.03D);
            c.clone.m_146870_();
            c.clone = null;
        }
        if (c.ball != null) {
            send(c, 4);
        }
        for (ServerPlayer p : new ServerPlayer[] {c.a, c.b}) {
            if (p != null) {
                p.m_20242_(false);
                p.m_183634_();
                try {
                    if (CustomAnimations.isPlaying(p, MERGE_LEFT) || CustomAnimations.isPlaying(p, MERGE_RIGHT)
                            || CustomAnimations.isPlaying(p, DIVE_LEFT) || CustomAnimations.isPlaying(p, DIVE_RIGHT)) {
                        CustomAnimations.stopAnimation(p);
                    }
                } catch (RuntimeException ex) {
                    // ShinobiCraft's animation code changed.
                }
            }
        }
        try {
            if (CustomAnimations.isPlaying(c.target, "ninjatools:gut_punched")) {
                CustomAnimations.stopAnimation(c.target);
            }
        } catch (RuntimeException ex) {
            // as above
        }
    }
}
