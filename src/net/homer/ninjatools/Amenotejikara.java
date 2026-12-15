package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.narutomod.Chakra;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Amenotejikara, Sasuke's Rinnegan (SasukeRinnegan): the Dimension key instantly swaps you with what you look at
 * within RANGE: someone, a mob, a thrown kunai or a dropped item. Sneak + the key marks someone (they glow); sneak +
 * the key on a second one swaps those two instead. Costs CHAKRA_COST of your max chakra; COOLDOWN between swaps.
 * Logged as "[ninjatools/amenotejikara]".
 *
 * SRG names: m_146892_ getEyePosition, m_20154_ getLookAngle, m_19907_ pick, m_82450_ getLocation, m_82369_
 * expandTowards, m_82400_ inflate, m_82371_ AABB.clip, m_45933_ getEntities, m_6021_ teleportTo, f_19789_ fallDistance,
 * m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_5833_ isSpectator, m_7292_ addEffect, m_8767_ sendParticles.
 */
final class Amenotejikara {
    private static final double RANGE = 30.0D;
    private static final long COOLDOWN = 60L;
    private static final long MARK_TICKS = 100L;
    private static final double CHAKRA_COST = 0.05D;
    private static final ParticleOptions RIPPLE = new DustParticleOptions(new Vector3f(0.62F, 0.45F, 0.85F), 1.3F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/amenotejikara");

    private record Mark(Entity entity, long until) {
    }

    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    private static final Map<ServerPlayer, Mark> MARKS = new WeakHashMap<>();

    private Amenotejikara() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void key(ServerPlayer p, boolean sneaking) {
        long now = p.m_9236_().m_46467_();
        Entity seen = looked(p);
        if (seen == null) {
            p.m_5661_(Component.m_237113_("Amenotejikara: look at someone or something").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (sneaking) {
            Mark mark = MARKS.get(p);
            if (mark == null || now > mark.until() || !mark.entity().m_6084_() || mark.entity() == seen
                    || mark.entity().m_9236_() != p.m_9236_()) {
                MARKS.put(p, new Mark(seen, now + MARK_TICKS));
                if (seen instanceof LivingEntity living) {
                    living.m_7292_(new MobEffectInstance(MobEffects.f_19619_, (int) MARK_TICKS, 0, false, false));
                }
                ripple(seen);
                p.m_5661_(Component.m_237113_("Marked: sneak + key on another to swap them").m_130940_(ChatFormatting.LIGHT_PURPLE), true);
                return;
            }
            if (!ready(p, now)) {
                return;
            }
            MARKS.remove(p);
            swap(p, mark.entity(), seen);
            return;
        }
        if (ready(p, now)) {
            swap(p, p, seen);
        }
    }

    private static boolean ready(ServerPlayer p, long now) {
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            return false;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * CHAKRA_COST;
        if (chakra.getAmount() < cost) {
            p.m_5661_(Component.m_237113_("Not enough chakra").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        chakra.set(chakra.getAmount() - cost);
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Amenotejikara", COOLDOWN);
        return true;
    }

    /** The nearest swappable thing under your crosshair, not behind a block. */
    private static Entity looked(ServerPlayer p) {
        Vec3 eye = p.m_146892_();
        Vec3 end = eye.m_82549_(p.m_20154_().m_82490_(RANGE));
        double wall = p.m_19907_(RANGE, 1.0F, false).m_82450_().m_82554_(eye);
        Entity best = null;
        double bestDist = wall;
        AABB area = p.m_20191_().m_82369_(end.m_82546_(eye)).m_82400_(1.0D);
        for (Entity e : p.m_9236_().m_45933_(p, area)) {
            if (!(e instanceof LivingEntity || e instanceof Projectile || e instanceof ItemEntity) || !e.m_6084_()
                    || (e instanceof Player pl && pl.m_5833_())) {
                continue;
            }
            Optional<Vec3> hit = e.m_20191_().m_82400_(0.4D).m_82371_(eye, end);
            if (hit.isPresent() && hit.get().m_82554_(eye) < bestDist) {
                best = e;
                bestDist = hit.get().m_82554_(eye);
            }
        }
        return best;
    }

    private static void swap(ServerPlayer p, Entity a, Entity b) {
        Vec3 at = a.m_20182_();
        Vec3 bt = b.m_20182_();
        ripple(a);
        ripple(b);
        move(a, bt);
        move(b, at);
        NinjaCombat.scSound(p, "sharingansfx", SoundEvents.f_12317_, 1.0F, 1.6F);
        p.m_5661_(Component.m_237113_("AMENOTEJIKARA").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), true);
        LOG.info("Amenotejikara: {} swapped {} and {}", p.m_7755_().getString(), a, b);
    }

    private static void move(Entity e, Vec3 to) {
        e.f_19789_ = 0.0F;
        e.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
        if (e instanceof LivingEntity) {
            e.m_20256_(Vec3.f_82478_);
            e.f_19864_ = true;
        }
        ripple(e);
    }

    private static void ripple(Entity e) {
        ServerLevel level = (ServerLevel) e.m_9236_();
        double y = e.m_20186_() + e.m_20206_() * 0.5D;
        level.m_8767_(ParticleTypes.f_123789_, e.m_20185_(), y, e.m_20189_(), 15, 0.3D, 0.5D, 0.3D, 0.05D);
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2.0D * i / 16.0D;
            level.m_8767_(RIPPLE, e.m_20185_() + Math.cos(a) * 0.8D, y, e.m_20189_() + Math.sin(a) * 0.8D, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }
}
