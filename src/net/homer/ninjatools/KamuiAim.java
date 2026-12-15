package net.homer.ninjatools;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.narutomod.particle.Particles;
import net.narutomod.procedure.ProcedureUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Kamui's warp (ShinobiCraft's ItemMangekyoSharinganObito.kamuiJikukanIdo: sneak + hold Jutsu 1, release to warp),
 * called from ShinobiCraft's own code through the KamuiAimPatch on its jar (tools/patches). Two calls are swapped:
 *
 * aim() replaces ProcedureUtils.objectEntityLookingAt(player, 100, true), which ShinobiCraft asks every tick of the
 * hold and once more on release. ShinobiCraft's was an exact thin ray, read again at release, and "yourself" only when
 * the aimed point fell in the block you stand in. Here: a target hit by the exact ray, or (living things only) by a ray
 * with some slack that grows with distance, is LOCKED for the hold; while it stays alive, in range, in sight and within
 * VIEW degrees of where you look, every call answers with it, release included. Looking down past SELF_PITCH with no
 * target on the exact ray answers with your own position, which ShinobiCraft reads as "yourself". Anything else is
 * ShinobiCraft's own answer. Charge time, chakra, the early-release damage and the warp itself stay ShinobiCraft's.
 *
 * swirl() replaces the Particles.spawnParticle(PORTAL_SPIRAL) of the hold: the Kamui Raikiri vortex (KamuiClient),
 * held open on the target and following it (NinjaNet.kamuiHold every tick; it closes when the ticks stop coming).
 *
 * Logged as "[ninjatools/kamui]". Both methods must stay public static with these exact signatures.
 *
 * SRG names: m_146909_ getXRot, m_20299_ getEyePosition, m_20154_ getLookAngle, m_20182_ position, m_20191_
 * getBoundingBox, m_82399_ getCenter, m_82371_ AABB.clip, m_6084_ isAlive, m_19879_ getId, m_6815_ getEntity(int),
 * m_46467_ getGameTime, m_20148_ getUUID, m_9236_ level, m_284548_ serverLevel, m_45547_ clip, m_6662_ getType,
 * m_82443_ getEntity, m_82426_ BlockHitResult.miss, m_20183_ blockPosition, m_20205_ getBbWidth, m_20206_ getBbHeight,
 * m_128471_ getBoolean, m_7755_ getName, m_82546_ subtract, m_82541_ normalize, m_82526_ dot, m_82554_ distanceTo,
 * m_82520_ add, m_20192_ getEyeHeight.
 */
public final class KamuiAim {
    private static final Logger LOG = LogManager.getLogger("ninjatools/kamui");
    /** ShinobiCraft's own flag: true from the first tick of a hold that is charging, until release. */
    private static final String HOLDING = "kamui_teleport";
    /** Slack of the second ray: the target's box grows by SLACK * distance / 32 on every side. */
    private static final double SLACK = 1.6D;
    /** A locked target stays locked within this many degrees of where you look. */
    private static final double VIEW_COS = Math.cos(Math.toRadians(25.0D));
    /** Looking down at least this steeply (degrees) = yourself. */
    private static final float SELF_PITCH = 65.0F;

    private static final class Lock {
        int target;
        long last;
    }

    private static final Map<UUID, Lock> LOCKS = new HashMap<>();

    // What aim() last answered, for swirl() in the same call of ShinobiCraft's method.
    private static int fxCaster = -1;
    private static long fxTick = Long.MIN_VALUE;
    private static Vec3 fxAt;
    private static float fxRadius;

    private KamuiAim() {
    }

    public static HitResult aim(Entity entity, double range, boolean trackAll) {
        if (!(entity instanceof ServerPlayer p)) {
            return ProcedureUtils.objectEntityLookingAt(entity, range, trackAll);
        }
        ServerLevel level = p.m_284548_();
        long now = level.m_46467_();
        UUID id = p.m_20148_();
        Lock lock = LOCKS.get(id);
        // A new hold starts with no lock. (With no chakra the hold never starts: don't log the same target every tick.)
        int before = -1;
        if (lock != null && (!p.getPersistentData().m_128471_(HOLDING) || now - lock.last > 5L)) {
            if (now - lock.last <= 1L) {
                before = lock.target;
            }
            LOCKS.remove(id);
            lock = null;
        }
        Vec3 eye = p.m_20299_(1.0F);
        Vec3 look = p.m_20154_();
        if (lock != null) {
            Entity t = level.m_6815_(lock.target);
            if (holds(p, t, eye, look, range)) {
                lock.last = now;
                return answer(p, t, now);
            }
            LOG.info("{} lost the lock on {}", p.m_7755_().getString(), t == null ? "#" + lock.target : t.m_7755_().getString());
            LOCKS.remove(id);
        }
        HitResult exact = ProcedureUtils.objectEntityLookingAt(p, range, trackAll);
        Entity found = exact.m_6662_() == HitResult.Type.ENTITY ? ((EntityHitResult) exact).m_82443_() : null;
        String how = "exact ray";
        if (found == null) {
            if (p.m_146909_() >= SELF_PITCH) {
                fx(p, now, p.m_20182_().m_82520_(0.0D, p.m_20206_() * 0.5D, 0.0D), 1.4F);
                // The player's own position: ShinobiCraft compares it block by block with where the player stands.
                return BlockHitResult.m_82426_(p.m_20182_(), Direction.UP, p.m_20183_());
            }
            Predicate<Entity> living = e -> e instanceof LivingEntity;
            HitResult wide = ProcedureUtils.objectEntityLookingAt(p, range, SLACK, trackAll, false, living);
            if (wide.m_6662_() == HitResult.Type.ENTITY) {
                Entity w = ((EntityHitResult) wide).m_82443_();
                if (inSight(p, w, eye)) {
                    found = w;
                    how = "ray with slack";
                }
            }
        }
        if (found != null && found.m_6084_()) {
            Lock l = new Lock();
            l.target = found.m_19879_();
            l.last = now;
            LOCKS.put(id, l);
            if (l.target != before) {
                LOG.info("{} locked Kamui on {} ({}, {} blocks)", p.m_7755_().getString(), found.m_7755_().getString(), how,
                        String.format("%.1f", eye.m_82554_(centre(found))));
            }
            return answer(p, found, now);
        }
        fx(p, now, exact.m_82450_(), 1.2F);
        return exact;
    }

    /** The vortex of the hold, in place of ShinobiCraft's spiral particles (same arguments, most of them unused). */
    public static void swirl(Level world, Particles.Types type, double x, double y, double z, int count, double xOff, double yOff,
                             double zOff, double xSpeed, double ySpeed, double zSpeed, int[] args) {
        if (!(world instanceof ServerLevel level)) {
            return;
        }
        if (fxCaster >= 0 && fxTick == level.m_46467_() && fxAt != null) {
            NinjaNet.kamuiHold(level, fxCaster, fxAt, fxRadius);
        } else {
            NinjaNet.kamuiHold(level, -1, new Vec3(x, y, z), 1.2F);
        }
    }

    private static HitResult answer(ServerPlayer p, Entity t, long now) {
        Vec3 c = centre(t);
        float size = Math.max(t.m_20205_(), t.m_20206_());
        fx(p, now, c, Math.max(1.4F, Math.min(6.0F, size * 0.9F)));
        return new EntityHitResult(t, c);
    }

    private static void fx(ServerPlayer p, long now, Vec3 at, float radius) {
        fxCaster = p.m_19879_();
        fxTick = now;
        fxAt = at;
        fxRadius = radius;
    }

    private static Vec3 centre(Entity e) {
        return e.m_20191_().m_82399_();
    }

    /** Still a valid lock: alive, here, in range, in sight, and roughly where the player looks (or right on the ray). */
    private static boolean holds(ServerPlayer p, Entity t, Vec3 eye, Vec3 look, double range) {
        if (t == null || !t.m_6084_() || t.m_9236_() != p.m_9236_() || t == p) {
            return false;
        }
        Vec3 c = centre(t);
        Vec3 to = c.m_82546_(eye);
        double dist = to.m_82553_();
        if (dist > range) {
            return false;
        }
        boolean looking = dist < 1.0E-3D || to.m_82541_().m_82526_(look) >= VIEW_COS
                || t.m_20191_().m_82371_(eye, eye.m_82549_(look.m_82490_(range))).isPresent();
        return looking && inSight(p, t, eye);
    }

    /** No block between the eye and the target's middle or its eyes. */
    private static boolean inSight(ServerPlayer p, Entity t, Vec3 eye) {
        return clear(p, eye, centre(t)) || clear(p, eye, t.m_20182_().m_82520_(0.0D, t.m_20192_(), 0.0D));
    }

    private static boolean clear(ServerPlayer p, Vec3 from, Vec3 to) {
        return p.m_9236_().m_45547_(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
                .m_6662_() == HitResult.Type.MISS;
    }
}
