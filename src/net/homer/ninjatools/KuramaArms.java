package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Kurama's chakra arms, in Six Paths Mode or Kurama's cloak (allowed): the Grab key sends a golden arm (ChakraArmsClient) out to whoever you look
 * at within REACH. It lifts them LIFT blocks over the ground in front of you and slams them down (SLAM_DAMAGE senjutsu
 * damage) so hard they bounce back up (NinjaCombat.bounceUp); sneaking, it only yanks them in front of you and holds them there for a combo. COOLDOWN between grabs.
 * Logged as "[ninjatools/kuramaarms]".
 *
 * SRG names: m_6021_ teleportTo, m_9774_ ServerGamePacketListenerImpl.teleport, m_45547_ clip, m_6469_ hurt,
 * m_20334_ setDeltaMovement, m_183634_ resetFallDistance, m_255391_ explode, m_8767_ sendParticles, m_19879_ getId.
 */
final class KuramaArms {
    private static final double REACH = 20.0D;
    private static final int EXTEND = 5;
    private static final int LIFT_TICKS = 10;
    private static final double LIFT = 8.0D;
    private static final int SLAM_TICKS = 5;
    private static final int YANK_TICKS = 6;
    private static final int HOLD_TICKS = 20;
    private static final float SLAM_DAMAGE = 30.0F;
    private static final float ARM_WIDTH = 0.55F;
    private static final long COOLDOWN = 120L;
    private static final Logger LOG = LogManager.getLogger("ninjatools/kuramaarms");

    private static final class Grab {
        final ServerPlayer p;
        final LivingEntity target;
        final boolean yank;
        final Vec3 from;
        int age;

        Grab(ServerPlayer p, LivingEntity target, boolean yank) {
            this.p = p;
            this.target = target;
            this.yank = yank;
            from = target.m_20182_();
        }
    }

    private static final List<Grab> GRABS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private KuramaArms() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(KuramaArms::onServerTick);
    }

    /** In Six Paths Mode, or a Nine-Tails jinchuriki with Kurama's cloak on (any level). */
    static boolean allowed(ServerPlayer p) {
        if (SixPaths.cloak(p)) {
            return true;
        }
        try {
            return EntityBijuManager.getTails(p) == 9 && EntityBijuManager.cloakLevel(p) > 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean grabbing(LivingEntity e) {
        for (Grab g : GRABS) {
            if (g.target == e || g.p == e) {
                return true;
            }
        }
        return false;
    }

    /**
     * The grab for every tailed beast's cloak (the user: Kurama's grab is the good one, the others should be it with their
     * own look) and the Ten Tails; allowed() stays Kurama's own (Six Paths or the Nine-Tails cloak) for what else uses it.
     */
    static boolean grabAllowed(ServerPlayer p) {
        if (allowed(p)) {
            return true;
        }
        try {
            int tails = EntityBijuManager.getTails(p);
            // Ten Tails: only with a form on (user 2026-11-18: no Ten Tails abilities in base form).
            return tails == 10 && TenTailsForms.active(p) || tails >= 1 && tails <= 8 && EntityBijuManager.cloakLevel(p) > 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** The arm's colour by beast: Kurama (and Six Paths) gold; each other beast its own element. */
    static int colour(ServerPlayer p) {
        if (allowed(p)) {
            return 0;
        }
        int tails;
        try {
            tails = EntityBijuManager.getTails(p);
        } catch (RuntimeException ex) {
            return 0;
        }
        return switch (tails) {
            case 1 -> 0xD9B26A;
            case 2 -> 0x4A8CFF;
            case 3 -> 0x4FD0E0;
            case 4 -> 0xFF5A12;
            case 5 -> 0xE8EEF5;
            case 6 -> 0x8CFF4D;
            case 7 -> 0x4DFFC0;
            case 8 -> 0xA040D0;
            case 10 -> 0xB8C8B0;
            default -> 0;
        };
    }

    static void key(ServerPlayer p, boolean yank) {
        if (grabbing(p)) {
            return;
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            return;
        }
        LivingEntity target = NinjaCombat.findTarget(p, REACH);
        if (target == null || grabbing(target)) {
            p.m_5661_(Component.m_237113_("Chakra arms: look at someone").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Chakra Arms", COOLDOWN);
        GRABS.add(new Grab(p, target, yank));
        int life = EXTEND + (yank ? YANK_TICKS + HOLD_TICKS : LIFT_TICKS + SLAM_TICKS) + 2;
        NinjaNet.chakraArms(p, new int[] {target.m_19879_()}, life, EXTEND, ARM_WIDTH, colour(p));
        NinjaCombat.scSound(p, "rasengan_during", SoundEvents.f_11705_, 1.2F, 1.6F);
        LOG.info("Chakra arms: {} grabs {}{}", p.m_7755_().getString(), target, yank ? " (yank)" : "");
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || GRABS.isEmpty()) {
            return;
        }
        Iterator<Grab> it = GRABS.iterator();
        while (it.hasNext()) {
            Grab g = it.next();
            g.age++;
            if (!g.p.m_6084_() || !g.target.m_6084_() || g.target.m_213877_() || g.p.m_9236_() != g.target.m_9236_()) {
                NinjaNet.chakraArms(g.p, new int[0], 0, 1, 0.0F);
                it.remove();
                continue;
            }
            if (g.age <= EXTEND) {
                // Still reaching: they're caught where they stand.
                place(g.target, g.from);
                continue;
            }
            int t = g.age - EXTEND;
            Vec3 front = g.p.m_20182_().m_82549_(NinjaCombat.flatDir(g.p, g.target).m_82490_(2.5D));
            if (g.yank) {
                if (t <= YANK_TICKS) {
                    place(g.target, g.from.m_82549_(front.m_82546_(g.from).m_82490_(t / (double) YANK_TICKS)));
                } else if (t <= YANK_TICKS + HOLD_TICKS) {
                    place(g.target, front);
                } else {
                    it.remove();
                }
                continue;
            }
            Vec3 high = front.m_82520_(0.0D, LIFT, 0.0D);
            if (t <= LIFT_TICKS) {
                place(g.target, g.from.m_82549_(high.m_82546_(g.from).m_82490_(t / (double) LIFT_TICKS)));
            } else if (t < LIFT_TICKS + SLAM_TICKS) {
                Vec3 ground = ground(g.target, high);
                place(g.target, high.m_82549_(ground.m_82546_(high).m_82490_((t - LIFT_TICKS) / (double) SLAM_TICKS)));
            } else {
                slam(g, ground(g.target, high));
                it.remove();
            }
        }
    }

    /** The ground under a point (or LIFT * 3 below it). */
    private static Vec3 ground(LivingEntity e, Vec3 above) {
        BlockHitResult hit = e.m_9236_().m_45547_(new ClipContext(above, above.m_82520_(0.0D, -LIFT * 3.0D, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        return hit.m_6662_() == HitResult.Type.MISS ? above.m_82520_(0.0D, -LIFT * 3.0D, 0.0D) : hit.m_82450_();
    }

    private static void place(LivingEntity e, Vec3 at) {
        e.m_20334_(0.0D, 0.0D, 0.0D);
        e.m_183634_();
        if (e instanceof ServerPlayer sp) {
            sp.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, sp.m_146908_(), sp.m_146909_());
        } else {
            e.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        }
    }

    private static void slam(Grab g, Vec3 at) {
        place(g.target, at);
        g.target.m_6469_(ItemJutsu.causeSenjutsuDamage(g.p, g.p), SLAM_DAMAGE);
        // They bounce back up off the crater, open to an air combo.
        NinjaCombat.bounceUp(g.p, g.target);
        ServerLevel level = (ServerLevel) g.target.m_9236_();
        level.m_255391_(g.p, at.f_82479_, at.f_82480_, at.f_82481_, 2.5F, false, Level.ExplosionInteraction.NONE);
        level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_ + 0.2D, at.f_82481_, 60, 2.5D, 0.2D, 2.5D, 0.2D);
        NinjaCombat.ring(g.target, ParticleTypes.f_123796_, 0.8D);
        NinjaCombat.shakeBoth(g.p, g.target, 1.5F);
        LOG.info("Chakra arms: slammed {}", g.target);
    }
}
