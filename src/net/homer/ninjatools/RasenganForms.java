package net.homer.ninjatools;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

/**
 * The plain Rasengan changes with your form. In a tailed beast cloak it's bigger, in a red-orange aura, and carries
 * whoever it hits along and bursts; in Six Paths it's much bigger, in a gold aura, and its hit sends a ring out, throws
 * everyone in it and pops the target up for a combo. In Toad Sage Mode you hold a second one in your left hand, which
 * lands with the first. Logged as "[ninjatools/rasengan]".
 *
 * SRG names: m_19879_ getId, f_20916_ hurtTime, f_19864_ hurtMarked, f_19802_ invulnerableTime, f_19862_ horizontalCollision,
 * m_6084_ isAlive, m_7770_ getCustomName.
 */
final class RasenganForms {
    private static final Logger LOG = LogManager.getLogger("ninjatools/rasengan");
    private static final float CLOAK_SIZE = 1.3F;
    private static final float SIX_PATHS_SIZE = 1.8F;
    private static final double FIND_HIT = 4.0D;
    private static final int DRAG_TICKS = 10;
    private static final double DRAG_SPEED = 1.6D;
    private static final double BURST_RADIUS = 4.0D;
    private static final float BURST_DAMAGE = 60.0F;
    private static final double RING_RADIUS = 7.0D;
    private static final float RING_DAMAGE = 40.0F;
    /** The left ball's custom name: this + its owner's entity id, so the client can pin it to their hand. */
    static final String TWIN_NAME = "ninjatools:twin_rasengan:";
    private static final float TWIN_DAMAGE = 50.0F;
    /** The client draws the left ball on the arm, so its holder stays up out of reach of everything around you. */
    private static final double HOLDER_ABOVE = 12.0D;
    private static final double LEFT_SIDE = 0.45D;
    private static final double LEFT_FRONT = 0.3D;
    private static final double LEFT_HEIGHT = 0.85D;

    private static final DustParticleOptions GOLD_AURA = new DustParticleOptions(new Vector3f(1.0F, 0.8F, 0.2F), 1.3F);
    private static final DustParticleOptions CLOAK_AURA = new DustParticleOptions(new Vector3f(1.0F, 0.3F, 0.08F), 1.3F);
    private static final int AURA_POINTS = 10;
    private static final double AURA_GAP = 0.35D;

    private static final List<Ball> BALLS = new ArrayList<>();
    private static final List<Drag> DRAGS = new ArrayList<>();
    private static final List<Ring> RINGS = new ArrayList<>();
    private static final List<Twin> TWINS = new ArrayList<>();
    private static Field fullScale;

    private RasenganForms() {
    }

    private static final class Ball {
        final EntityRasengan.EC e;
        final ServerPlayer owner;
        final boolean sixPaths;
        Vec3 last;

        Ball(EntityRasengan.EC e, ServerPlayer owner, boolean sixPaths) {
            this.e = e;
            this.owner = owner;
            this.sixPaths = sixPaths;
            this.last = e.m_20182_();
        }
    }

    private static final class Drag {
        final ServerPlayer by;
        final LivingEntity target;
        final Vec3 dir;
        int age;

        Drag(ServerPlayer by, LivingEntity target, Vec3 dir) {
            this.by = by;
            this.target = target;
            this.dir = dir;
        }
    }

    private static final class Ring {
        final ServerLevel level;
        final ServerPlayer by;
        final Vec3 center;
        final Set<LivingEntity> hit = new HashSet<>();
        double radius;

        Ring(ServerPlayer by, Vec3 center, LivingEntity target) {
            this.level = by.m_284548_();
            this.by = by;
            this.center = center;
            this.hit.add(target);
        }
    }

    /** Toad Sage: a second ball in the left hand, with an invisible bat for its owner so it isn't pulled to the right. */
    private static final class Twin {
        final EntityRasengan.EC right;
        final ServerPlayer owner;
        final HolderBat holder;
        final UltRasengan left;
        Vec3 last;

        Twin(EntityRasengan.EC right, ServerPlayer owner, HolderBat holder, UltRasengan left) {
            this.right = right;
            this.owner = owner;
            this.holder = holder;
            this.left = left;
            this.last = right.m_20182_();
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(RasenganForms::onJoin);
        MinecraftForge.EVENT_BUS.addListener(RasenganForms::onServerTick);
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (event.getLevel().m_5776_() || e.getClass() != EntityRasengan.EC.class || e.m_7770_() != null) {
            return;
        }
        EntityRasengan.EC ball = (EntityRasengan.EC) e;
        if (!(ball.getRasenganOwner() instanceof ServerPlayer owner)) {
            return;
        }
        if (Baryon.active(owner)) {
            // Baryon Mode's look beats the cloak's (it's Kurama's cloak too).
            RasenganStyle.tag(ball, RasenganStyle.BARYON);
        }
        boolean sixPaths = SixPaths.active(owner);
        if (!sixPaths && Kits.toadSage(owner)) {
            twin(ball, owner);
        }
        if (!sixPaths && !Kits.cloak(owner)) {
            if (Kits.toadSage(owner)) {
                RasenganStyle.tag(ball, RasenganStyle.SAGE);
            }
            return;
        }
        try {
            if (fullScale == null) {
                fullScale = EntityRasengan.EC.class.getDeclaredField("fullScale");
                fullScale.setAccessible(true);
            }
            fullScale.setFloat(ball, fullScale.getFloat(ball) * (sixPaths ? SIX_PATHS_SIZE : CLOAK_SIZE));
        } catch (ReflectiveOperationException ex) {
            LOG.warn("couldn't resize the Rasengan: {}", ex.toString());
        }
        BALLS.add(new Ball(ball, owner, sixPaths));
        RasenganStyle.tag(ball, sixPaths ? RasenganStyle.SIX_PATHS : RasenganStyle.CLOAK);
        LOG.info("{} made a {} Rasengan", owner.m_7755_().getString(), sixPaths ? "Six Paths" : "cloak");
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Ball> it = BALLS.iterator(); it.hasNext();) {
            Ball b = it.next();
            if (b.e.m_6084_()) {
                b.last = b.e.m_20182_();
                aura(b);
                continue;
            }
            it.remove();
            LivingEntity target = struck(b.owner, b.last);
            if (target == null) {
                continue;
            }
            LOG.info("{} Rasengan hit {}", b.sixPaths ? "Six Paths" : "cloak", target.m_7755_().getString());
            if (b.sixPaths) {
                RINGS.add(new Ring(b.owner, b.last, target));
                NinjaCombat.bounceUp(b.owner, target);
                b.owner.m_284548_().m_6263_(null, b.last.f_82479_, b.last.f_82480_, b.last.f_82481_,
                        SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 1.5F);
            } else {
                Vec3 look = b.owner.m_20154_();
                Vec3 dir = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
                DRAGS.add(new Drag(b.owner, target, dir.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : dir.m_82541_()));
            }
        }
        TWINS.removeIf(RasenganForms::tickTwin);
        DRAGS.removeIf(RasenganForms::tickDrag);
        RINGS.removeIf(RasenganForms::tickRing);
    }

    /** Specks of the form's colour on a sphere just outside the ball, pulled round it by their own drift. */
    private static void aura(Ball b) {
        ServerLevel level = b.owner.m_284548_();
        Vec3 c = b.e.m_20191_().m_82399_();
        double r = b.e.m_20205_() * 0.5D + AURA_GAP;
        for (int i = 0; i < AURA_POINTS; i++) {
            double y = level.f_46441_.m_188500_() * 2.0D - 1.0D;
            double a = level.f_46441_.m_188500_() * Math.PI * 2.0D;
            double flat = Math.sqrt(1.0D - y * y);
            level.m_8767_(b.sixPaths ? GOLD_AURA : CLOAK_AURA, c.f_82479_ + Math.cos(a) * flat * r, c.f_82480_ + y * r, c.f_82481_ + Math.sin(a) * flat * r,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private static void twin(EntityRasengan.EC right, ServerPlayer owner) {
        ServerLevel level = owner.m_284548_();
        HolderBat holder = new HolderBat(level);
        holder.m_21557_(true);
        holder.m_6842_(true);
        holder.m_20242_(true);
        holder.m_20331_(true);
        holder.m_20225_(true);
        Vec3 at = leftHand(owner).m_82520_(0.0D, HOLDER_ABOVE, 0.0D);
        holder.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        level.m_7967_(holder);
        float scale = 1.0F;
        try {
            if (fullScale == null) {
                fullScale = EntityRasengan.EC.class.getDeclaredField("fullScale");
                fullScale.setAccessible(true);
            }
            scale = fullScale.getFloat(right);
        } catch (ReflectiveOperationException ex) {
            LOG.warn("couldn't read the Rasengan's size: {}", ex.toString());
        }
        UltRasengan left = new UltRasengan(holder, scale);
        left.m_6593_(Component.m_237113_(TWIN_NAME + owner.m_19879_()));
        level.m_7967_(left);
        TWINS.add(new Twin(right, owner, holder, left));
        LOG.info("{} made twin Rasengans", owner.m_7755_().getString());
    }

    /** From the feet to the left hand, for this body yaw (the client draws the ball with it too, MagnetRasenganRenderer). */
    static Vec3 leftHandOffset(float bodyYaw) {
        double yaw = Math.toRadians(bodyYaw);
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        return new Vec3(fz * LEFT_SIDE + fx * LEFT_FRONT, LEFT_HEIGHT, -fx * LEFT_SIDE + fz * LEFT_FRONT);
    }

    private static Vec3 leftHand(ServerPlayer p) {
        return p.m_20182_().m_82549_(leftHandOffset(p.f_20883_));
    }

    /** The left ball follows the hand; when the right one lands, it lands too. */
    private static boolean tickTwin(Twin t) {
        if (t.right.m_6084_() && t.owner.m_6084_()) {
            t.last = t.right.m_20182_();
            Vec3 at = leftHand(t.owner).m_82520_(0.0D, HOLDER_ABOVE, 0.0D);
            double lift = t.left.m_20186_() - t.holder.m_20186_();
            t.holder.m_6021_(at.f_82479_, at.f_82480_ - lift, at.f_82481_);
            t.holder.m_20334_(0.0D, 0.0D, 0.0D);
            return false;
        }
        LivingEntity target = struck(t.owner, t.last);
        if (target != null) {
            target.f_19802_ = 0;
            target.m_6469_(ItemJutsu.causeJutsuDamage(t.owner, t.owner), PvpMelee.jutsuShare(target, TWIN_DAMAGE));
            t.owner.m_284548_().m_8767_(ParticleTypes.f_123813_, target.m_20185_(), target.m_20188_(), target.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
            LOG.info("twin Rasengans hit {}", target.m_7755_().getString());
        }
        t.left.m_146870_();
        t.holder.m_146870_();
        return true;
    }

    /** Who the ball just hit: someone hurt right where it went out. A ball that fizzled has no one. */
    private static LivingEntity struck(ServerPlayer owner, Vec3 last) {
        LivingEntity best = null;
        double closest = FIND_HIT * FIND_HIT;
        AABB box = new AABB(last, last).m_82400_(FIND_HIT);
        for (LivingEntity e : owner.m_9236_().m_45976_(LivingEntity.class, box)) {
            double d = e.m_20238_(last);
            if (e != owner && e.m_6084_() && e.f_20916_ > 0 && d < closest) {
                closest = d;
                best = e;
            }
        }
        return best;
    }

    /** The cloak ball carries them along, then bursts. */
    private static boolean tickDrag(Drag d) {
        d.age++;
        LivingEntity t = d.target;
        if (!t.m_6084_()) {
            return true;
        }
        ServerLevel level = d.by.m_284548_();
        t.m_20334_(d.dir.f_82479_ * DRAG_SPEED, 0.05D, d.dir.f_82481_ * DRAG_SPEED);
        t.f_19864_ = true;
        level.m_8767_(ParticleTypes.f_123744_, t.m_20185_(), t.m_20188_() - 0.5D, t.m_20189_(), 10, 0.5D, 0.5D, 0.5D, 0.05D);
        if (d.age < DRAG_TICKS && !t.f_19862_) {
            return false;
        }
        Vec3 at = t.m_20182_();
        level.m_8767_(ParticleTypes.f_123812_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123744_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 80, 1.8D, 1.2D, 1.8D, 0.15D);
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.5F, 0.8F);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new AABB(at, at).m_82400_(BURST_RADIUS))) {
            if (e != d.by && e.m_6084_() && e.m_20238_(at) <= BURST_RADIUS * BURST_RADIUS) {
                Vec3 away = e.m_20182_().m_82546_(at);
                away = away.m_82556_() < 0.01D ? d.dir : away.m_82541_();
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(d.by, d.by), PvpMelee.jutsuShare(e, BURST_DAMAGE));
                e.m_20334_(away.f_82479_ * 1.2D, 0.5D, away.f_82481_ * 1.2D);
                e.f_19864_ = true;
                NinjaCombat.trackLaunch(d.by, e);
            }
        }
        return true;
    }

    /** The Six Paths ring runs outward along the ground, throwing each person it reaches. */
    private static boolean tickRing(Ring r) {
        r.radius += 1.0D;
        int points = (int) (r.radius * 14.0D);
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2.0D / points;
            double x = r.center.f_82479_ + Math.cos(a) * r.radius;
            double z = r.center.f_82481_ + Math.sin(a) * r.radius;
            r.level.m_8767_(i % 2 == 0 ? ParticleTypes.f_123810_ : ParticleTypes.f_123755_, x, r.center.f_82480_ + 0.3D, z, 1, 0.0D, 0.1D, 0.0D, 0.0D);
        }
        for (LivingEntity e : r.level.m_45976_(LivingEntity.class, new AABB(r.center, r.center).m_82377_(r.radius, 3.0D, r.radius))) {
            double dx = e.m_20185_() - r.center.f_82479_;
            double dz = e.m_20189_() - r.center.f_82481_;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (e != r.by && e.m_6084_() && d <= r.radius && r.hit.add(e)) {
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(r.by, r.by), PvpMelee.jutsuShare(e, RING_DAMAGE));
                double s = Math.max(0.1D, d);
                e.m_20334_(dx / s * 1.0D, 0.9D, dz / s * 1.0D);
                e.f_19864_ = true;
                NinjaCombat.trackLaunch(r.by, e);
            }
        }
        return r.radius >= RING_RADIUS;
    }
}
