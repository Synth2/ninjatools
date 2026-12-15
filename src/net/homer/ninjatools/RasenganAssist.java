package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.entity.EntityScalableProjectile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Rasengan reach: ShinobiCraft's Rasengan only hits what the small ball at your hand touches. Here anyone within
 * ASSIST_RANGE in front of you gets exactly that hit (its push(Entity), m_7334_: damage, the long push and the
 * whirlpool), as if the ball had touched them. Like ShinobiCraft's own, it only goes off once the ball has formed.
 * Jutsu clashes still come first: someone else holding a jutsu, or a normal/hard sparring dummy (JutsuClash,
 * Sparring.clashesJutsu).
 * Running with it, you run leaning in with the ball trailing at your side (ninjatools:rasengan_run, held still).
 * Whenever your Rasengan hits (this reach or ShinobiCraft's own touch), you drive it in: ninjatools:rasengan_thrust.
 * In a tailed beast cloak, M1 at someone further away (up to ARM_RANGE) sends a chakra arm with it instead (armStrike).
 *
 * SRG names: m_9236_ level, m_45976_ getEntitiesOfClass, m_20191_ getBoundingBox, m_82400_ inflate, m_6084_ isAlive,
 * m_6846_ getPlayerList, m_11314_ getPlayers, m_7307_ isAlliedTo, m_5833_ isSpectator, m_20154_ getLookAngle,
 * m_20182_ position, m_20280_ distanceToSqr, m_7334_ push(Entity), m_7639_ DamageSource.getEntity, m_20142_ isSprinting, m_46467_ getGameTime,
 * m_6034_ setPos, m_20270_ distanceTo, f_19802_ invulnerableTime, m_5661_ displayClientMessage, m_7755_ getName.
 */
final class RasenganAssist {
    private static final double ASSIST_RANGE = 2.5D;
    /** Chakra arm Rasengan reach (tailed beast cloak): past where the cloak's shockwave knocks them (10 blocks). */
    static final double ARM_RANGE = 16.0D;
    /** ShinobiCraft's Rasengan only hits once it has existed this many ticks. */
    private static final int RASENGAN_READY = 30;
    private static final Logger LOG = LogManager.getLogger("ninjatools/armrasengan");
    private static final double ASSIST_FACING = 0.4D;
    /** One thrust per hit, not one per damage tick. */
    private static final long THRUST_GAP = 8L;
    private static final Map<ServerPlayer, Long> LAST_THRUST = new WeakHashMap<>();
    private static final String RUN = "ninjatools:rasengan_run";
    /** Blocks per tick: walking is about 0.2, sprinting 0.28. */
    private static final double RUN_SPEED = 0.15D;
    private static final Map<ServerPlayer, Vec3> LAST_POS = new WeakHashMap<>();

    private RasenganAssist() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(RasenganAssist::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(RasenganAssist::onAttack);
    }

    /** The Rasengan in this player's hand, if any. */
    static EntityRasengan.EC held(ServerPlayer p) {
        for (EntityRasengan.EC r : p.m_9236_().m_45976_(EntityRasengan.EC.class, p.m_20191_().m_82400_(4.0D))) {
            // A thrown or bursting Rasenshuriken is not in the hand: its blast hits everything inside every tick for 10 s, and
            // counting those as Rasengan hits froze and re-launched the target every half second.
            if (r instanceof net.narutomod.entity.EntityRasenshuriken.EC rs && (rs.isLaunched() || rs.getImpactTicks() > 0)) {
                continue;
            }
            if (r.m_6084_() && r.getRasenganOwner() == p) {
                return r;
            }
        }
        return null;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !NinjaCombat.enabled.get()) {
            return;
        }
        for (ServerPlayer p : event.getServer().m_6846_().m_11314_()) {
            EntityRasengan.EC r = p.m_6084_() && !JutsuClash.busy(p) ? held(p) : null;
            // Moving speed, not the sprint flag: ShinobiCraft's bow pose for the Rasengan can turn sprinting off.
            Vec3 pos = p.m_20182_();
            Vec3 last = LAST_POS.put(p, pos);
            double moved = last == null ? 0.0D : Math.hypot(pos.f_82479_ - last.f_82479_, pos.f_82481_ - last.f_82481_);
            runPose(p, r != null && moved > RUN_SPEED);
            LivingEntity target = r == null ? null : inFront(p);
            if (target != null) {
                r.m_7334_(target);
            }
        }
    }

    /** Running with a Rasengan: lean in with the ball trailing at your side (after any thrust or punch finishes). */
    private static void runPose(ServerPlayer p, boolean running) {
        try {
            if (running && !CustomAnimations.isPlaying(p)) {
                NinjaCombat.holdPose(p, RUN);
            } else if (!running && CustomAnimations.isPlaying(p, RUN)) {
                CustomAnimations.stopAnimation(p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed: run normally.
        }
    }

    private static void onAttack(LivingAttackEvent event) {
        if (!(event.getSource().m_7639_() instanceof ServerPlayer p) || event.getEntity() == p || held(p) == null
                || RasenganChidori.busy(p) || ParentChild.busy(p) || BaryonUltimate.active(p) || FtgRasengan.busy(p)) {
            // (The Flying Thunder God Rasengan holds its own upside-down pose: no thrust over it.)
            return;
        }
        long now = p.m_9236_().m_46467_();
        Long last = LAST_THRUST.get(p);
        if (last == null || now - last >= THRUST_GAP || now < last) {
            LAST_THRUST.put(p, now);
            NinjaCombat.animate(p, "ninjatools:rasengan_thrust", 1.0F);
        }
    }

    /**
     * Tailed beast cloak: a chakra arm carries the formed Rasengan to the enemy you aimed at (up to ARM_RANGE): ArmRasengan.
     */
    static void armStrike(ServerPlayer p, LivingEntity target) {
        EntityRasengan.EC r = held(p);
        LOG.info("arm request from {}: ball {}, cloak {}, target {} at {}", p.m_7755_().getString(), r != null, Kits.cloak(p),
                target.m_7755_().getString(), String.format("%.1f", p.m_20270_(target)));
        if (r == null || !Kits.cloak(p) || target == p || !target.m_6084_() || p.m_20270_(target) > ARM_RANGE + 2.0D
                || JutsuClash.busy(p) || RasenganChidori.busy(p) || ParentChild.busy(p) || BaryonUltimate.active(p) || ArmRasengan.active(p)) {
            return;
        }
        if (ticksAlive(r) <= RASENGAN_READY) {
            p.m_5661_(Component.m_237113_("Rasengan still forming").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        ArmRasengan.start(p, target, r);
    }

    private static int ticksAlive(EntityRasengan.EC r) {
        try {
            java.lang.reflect.Field alive = EntityScalableProjectile.Base.class.getDeclaredField("ticksAlive");
            alive.setAccessible(true);
            return alive.getInt(r);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.error("Couldn't read the Rasengan's age", ex);
            return Integer.MAX_VALUE;
        }
    }

    /** The nearest one close in front of you that isn't going to clash instead. */
    private static LivingEntity inFront(ServerPlayer p) {
        Vec3 look = p.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        LivingEntity best = null;
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82400_(ASSIST_RANGE))) {
            if (e == p || e instanceof HolderBat || !e.m_6084_() || e.m_7307_(p) || e instanceof ServerPlayer sp && sp.m_5833_() || JutsuClash.busy(e)) {
                continue;
            }
            // These clash instead (JutsuClash), as before.
            if (e instanceof ServerPlayer sp && JutsuClash.heldJutsu(sp) != null || Sparring.clashesJutsu(e)) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82546_(p.m_20182_());
            Vec3 toFlat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            double dist = toFlat.m_82553_();
            if (dist > ASSIST_RANGE || Math.abs(to.f_82480_) > 2.0D || dist > 0.5D && toFlat.m_82490_(1.0D / dist).m_82526_(flat) < ASSIST_FACING) {
                continue;
            }
            if (best == null || e.m_20280_(p) < best.m_20280_(p)) {
                best = e;
            }
        }
        return best;
    }
}
