package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

/**
 * Six Paths Sage Art: Magnet Release Rasengan, in Six Paths Mode (sneak + Super key), as in the manga: Naruto mixes
 * Shukaku's Magnet Release into a Rasengan to reinforce its suction, so it's a sand ball with Shukaku's seal markings
 * (RENDER_NAME; MagnetRasenganRenderer colours it) held in your hand, pulling in whoever's close. Smash it into someone
 * like a normal Rasengan and the markings spread over their body (black dust, SPREAD ticks) and immobilise them
 * (ShinobiCraft's paralysis, SEAL_TICKS). COOLDOWN between uses. Logged as "[ninjatools/magnet]".
 *
 * SRG names: m_6593_ setCustomName, m_146870_ discard, m_20334_ setDeltaMovement, f_20916_ hurtTime, f_19864_ hurtMarked,
 * m_8767_ sendParticles, m_7292_ addEffect.
 */
final class MagnetRasengan {
    static final String RENDER_NAME = "ninjatools:magnet_rasengan";
    private static final Logger LOG = LogManager.getLogger("ninjatools/magnet");
    private static final float SCALE = 2.5F;
    private static final int HOLD = 300;
    private static final long COOLDOWN = 400L;
    private static final double SUCTION_RANGE = 8.0D;
    private static final double SUCTION = 0.14D;
    private static final double FIND_HIT = 4.0D;
    private static final int SPREAD = 20;
    private static final int SEAL_TICKS = 80;
    private static final ParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.04F, 0.03F, 0.04F), 1.0F);

    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    private static final List<Ball> BALLS = new ArrayList<>();
    private static final List<Seal> SEALS = new ArrayList<>();

    private MagnetRasengan() {
    }

    private static final class Ball {
        final ServerPlayer owner;
        final EntityRasengan.EC e;
        Vec3 last;
        int age;

        Ball(ServerPlayer owner, EntityRasengan.EC e) {
            this.owner = owner;
            this.e = e;
            this.last = e.m_20182_();
        }
    }

    private static final class Seal {
        final LivingEntity target;
        int age;

        Seal(LivingEntity target) {
            this.target = target;
        }
    }

    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(MagnetRasengan::onServerTick);
    }

    static void key(ServerPlayer p) {
        for (Ball b : BALLS) {
            if (b.owner == p) {
                return;
            }
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Magnet Release Rasengan: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Magnet Rasengan", COOLDOWN);
        EntityRasengan.EC ball = new EntityRasengan.EC(p, SCALE);
        ball.m_6593_(Component.m_237113_(RENDER_NAME));
        p.m_9236_().m_7967_(ball);
        BALLS.add(new Ball(p, ball));
        p.m_5661_(Component.m_237113_("MAGNET RELEASE RASENGAN").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        LOG.info("{} formed a Magnet Release Rasengan", p.m_7755_().getString());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            BALLS.removeIf(MagnetRasengan::tickBall);
            SEALS.removeIf(MagnetRasengan::tickSeal);
        }
    }

    private static boolean tickBall(Ball b) {
        if (!b.e.m_6084_()) {
            LivingEntity target = struck(b);
            if (target != null) {
                seal(b, target);
            }
            return true;
        }
        if (++b.age > HOLD) {
            b.e.m_146870_();
            return true;
        }
        b.last = b.e.m_20182_();
        ServerLevel level = b.owner.m_284548_();
        double a = b.age * 0.5D;
        double r = b.e.m_20205_() * 0.5D + 0.1D;
        for (int i = 0; i < 6; i++) {
            double t = a + i * Math.PI / 3.0D;
            level.m_8767_(BLACK, b.last.f_82479_ + Math.cos(t) * r, b.last.f_82480_ + 0.3D + Math.sin(t * 2.0D) * r * 0.5D,
                    b.last.f_82481_ + Math.sin(t) * r, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        AABB box = new AABB(b.last, b.last).m_82400_(SUCTION_RANGE);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, box)) {
            if (e != b.owner && e.m_6084_() && !b.owner.m_7307_(e)) {
                Vec3 to = b.last.m_82546_(e.m_20182_());
                if (to.m_82556_() > 2.0D && to.m_82553_() <= SUCTION_RANGE) {
                    e.m_20256_(e.m_20184_().m_82549_(to.m_82541_().m_82490_(SUCTION)));
                    e.f_19864_ = true;
                }
            }
        }
        return false;
    }

    /** Who the ball just hit: someone hurt right where it went out. */
    private static LivingEntity struck(Ball b) {
        LivingEntity best = null;
        double closest = FIND_HIT * FIND_HIT;
        for (LivingEntity e : b.owner.m_9236_().m_45976_(LivingEntity.class, new AABB(b.last, b.last).m_82400_(FIND_HIT))) {
            double d = e.m_20238_(b.last);
            if (e != b.owner && e.m_6084_() && e.f_20916_ > 0 && d < closest) {
                closest = d;
                best = e;
            }
        }
        return best;
    }

    private static void seal(Ball b, LivingEntity target) {
        target.m_7292_(new MobEffectInstance(ModEffects.PARALYSIS.get(), SEAL_TICKS, 0, false, true));
        SEALS.add(new Seal(target));
        target.m_9236_().m_6263_(null, target.m_20185_(), target.m_20186_(), target.m_20189_(), SoundEvents.f_11913_, SoundSource.PLAYERS, 1.0F, 1.6F);
        b.owner.m_5661_(Component.m_237113_("SEALED").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        LOG.info("Magnet Release Rasengan sealed {}", target.m_7755_().getString());
    }

    /** The markings run out from the chest over the whole body, then stay while it holds. */
    private static boolean tickSeal(Seal s) {
        LivingEntity t = s.target;
        if (++s.age > SEAL_TICKS || !t.m_6084_()) {
            return true;
        }
        t.m_20334_(0.0D, Math.min(0.0D, t.m_20184_().f_82480_), 0.0D);
        t.f_19864_ = true;
        ServerLevel level = (ServerLevel) t.m_9236_();
        double spread = Math.min(1.0D, (double) s.age / SPREAD);
        double h = t.m_20206_();
        double middle = h * 0.65D;
        double w = t.m_20205_() * 0.65D;
        for (int i = 0; i < 16; i++) {
            double y = middle + (level.f_46441_.m_188500_() * 2.0D - 1.0D) * h * 0.55D * spread;
            double a = s.age * 0.3D + y * 4.0D + i * Math.PI;
            level.m_8767_(BLACK, t.m_20185_() + Math.cos(a) * w, t.m_20186_() + y, t.m_20189_() + Math.sin(a) * w,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        return false;
    }
}
