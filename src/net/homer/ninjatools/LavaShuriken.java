package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.entity.EntityRasenshuriken;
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
 * Six Paths Sage Art: Lava Release Rasenshuriken, in Six Paths Mode (sneak + the Shoot key): ShinobiCraft's own
 * Rasenshuriken, made the way its truth-seeking-ball variant is (its private create, Six Paths damage, POWER,
 * DAMAGE_MULTIPLIER) but with a lava-orange core (BALL_COLOUR). It grows in your hand and flies where you look as
 * ShinobiCraft's does (so your main hand must be empty). Where it bursts it leaves a ring of magma RING blocks across
 * for ZONE ticks (after a fiery explosion that sets everyone near alight, as the Naruto Expansion addon's does; the
 * shuriken is drawn in its lava colours by RasenshurikenColours): everyone inside but you burns, takes BURN_DAMAGE
 * (senjutsu) every BURN_EVERY ticks, is slowed, and is pushed back in at the edge. COOLDOWN between throws; nothing
 * else is set on fire. Logged as "[ninjatools/lava]".
 *
 * SRG names: m_21205_ getMainHandItem, m_41619_ isEmpty, m_45933_ getEntities, m_82400_ inflate, m_20254_ setSecondsOnFire,
 * m_6469_ hurt, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_255391_ explode, m_7967_ addFreshEntity.
 */
final class LavaShuriken {
    private static final float POWER = 4.0F;
    private static final float DAMAGE_MULTIPLIER = 6.0F;
    static final int BALL_COLOUR = 0xE0FF4A10;
    /** Gone without bursting after this long: given up on. */
    private static final int LIFE = 400;
    private static final double RING = 6.0D;
    private static final int ZONE = 100;
    private static final int BURN_EVERY = 10;
    private static final float BURN_DAMAGE = 4.0F;
    private static final long COOLDOWN = 240L;
    private static final int LAVA = 0xFF5A1E;
    private static final ParticleOptions MOLTEN = new DustParticleOptions(new Vector3f(1.0F, 0.35F, 0.05F), 2.5F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/lava");

    private static final class Shuriken {
        final ServerPlayer p;
        final EntityRasenshuriken.EC shuriken;
        int age;
        Vec3 zone;
        int zoneAge;

        Shuriken(ServerPlayer p, EntityRasenshuriken.EC shuriken) {
            this.p = p;
            this.shuriken = shuriken;
        }
    }

    private static final List<Shuriken> SHURIKENS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    private static final Random RANDOM = new Random();

    private LavaShuriken() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(LavaShuriken::onServerTick);
    }

    static void key(ServerPlayer p) {
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Lava Release Rasenshuriken: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (!p.m_21205_().m_41619_()) {
            p.m_5661_(Component.m_237113_("Lava Release Rasenshuriken: empty your hand").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        EntityRasenshuriken.EC shuriken;
        try {
            Method create = EntityRasenshuriken.EC.class.getDeclaredMethod("create", LivingEntity.class, float.class, boolean.class);
            create.setAccessible(true);
            shuriken = (EntityRasenshuriken.EC) create.invoke(null, p, POWER, true);
            Method colour = EntityRasenshuriken.EC.class.getDeclaredMethod("setBallColor", int.class);
            colour.setAccessible(true);
            colour.invoke(shuriken, BALL_COLOUR);
            Field multiplier = EntityRasenshuriken.EC.class.getDeclaredField("impactDamageMultiplier");
            multiplier.setAccessible(true);
            multiplier.setFloat(shuriken, DAMAGE_MULTIPLIER);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.error("Lava Release Rasenshuriken failed", ex);
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Lava Rasenshuriken", COOLDOWN);
        SHURIKENS.add(new Shuriken(p, shuriken));
        p.m_5661_(Component.m_237113_("LAVA RELEASE RASENSHURIKEN").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SHURIKENS.isEmpty()) {
            return;
        }
        Iterator<Shuriken> it = SHURIKENS.iterator();
        while (it.hasNext()) {
            Shuriken s = it.next();
            boolean done = s.zone != null ? zoneTick(s) : watch(s);
            if (done) {
                it.remove();
            }
        }
    }

    private static void arc(ServerLevel level, Vec3 from, Vec3 to, int life, float wobble, float thickness) {
        level.m_7967_(new EntityLightningArc.Base(level, from, to, LAVA, life, wobble, thickness));
    }

    /** Waiting for ShinobiCraft's Rasenshuriken to burst; true if it went without bursting. */
    private static boolean watch(Shuriken s) {
        s.age++;
        EntityRasenshuriken.EC r = s.shuriken;
        if (r.getImpactTicks() > 0) {
            land(s, (ServerLevel) r.m_9236_(), r.m_20182_());
            return false;
        }
        if (!r.m_213877_() && r.isLaunched()) {
            ServerLevel level = (ServerLevel) r.m_9236_();
            level.m_8767_(ParticleTypes.f_123744_, r.m_20185_(), r.m_20186_(), r.m_20189_(), 3, 0.6D, 0.6D, 0.6D, 0.02D);
        }
        return r.m_213877_() || s.age >= LIFE;
    }

    private static void land(Shuriken s, ServerLevel level, Vec3 at) {
        s.zone = at;
        // The burst itself, as the Naruto Expansion addon's: a fiery explosion, and everyone caught set alight.
        level.m_255391_(s.p, at.f_82479_, at.f_82480_, at.f_82481_, 3.0F, true, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        for (Entity e : level.m_45933_(s.p, new AABB(at, at).m_82400_(RING))) {
            if (e instanceof LivingEntity living && e.m_6084_()) {
                living.m_20254_(8);
            }
        }
        level.m_8767_(ParticleTypes.f_123756_, at.f_82479_, at.f_82480_, at.f_82481_, 60, RING * 0.5D, 1.0D, RING * 0.5D, 0.0D);
        LOG.info("Lava Release Rasenshuriken: {} burst", s.p.m_7755_().getString());
    }

    /** The magma ring; true when it's over. */
    private static boolean zoneTick(Shuriken s) {
        int t = s.zoneAge++;
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        Vec3 c = s.zone;
        if (t % 2 == 0) {
            for (int i = 0; i < 4; i++) {
                double a = RANDOM.nextDouble() * Math.PI * 2.0D;
                Vec3 foot = c.m_82520_(Math.cos(a) * RING, 0.0D, Math.sin(a) * RING);
                arc(level, foot, foot.m_82520_(0.0D, 2.5D + RANDOM.nextDouble() * 2.0D, 0.0D), 3, 0.4F, 0.6F);
            }
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2.0D * i / 24.0D;
                level.m_8767_(MOLTEN, c.f_82479_ + Math.cos(a) * RING, c.f_82480_ + 0.2D, c.f_82481_ + Math.sin(a) * RING, 1, 0.1D, 0.2D, 0.1D, 0.0D);
            }
            level.m_8767_(ParticleTypes.f_123756_, c.f_82479_, c.f_82480_ + 0.2D, c.f_82481_, 4, RING * 0.6D, 0.1D, RING * 0.6D, 0.0D);
            level.m_8767_(ParticleTypes.f_123744_, c.f_82479_, c.f_82480_ + 0.3D, c.f_82481_, 6, RING * 0.6D, 0.2D, RING * 0.6D, 0.01D);
        }
        for (Entity e : level.m_45933_(s.p, new AABB(c, c).m_82400_(RING + 1.0D))) {
            if (!(e instanceof LivingEntity living) || !e.m_6084_()) {
                continue;
            }
            Vec3 off = new Vec3(e.m_20185_() - c.f_82479_, 0.0D, e.m_20189_() - c.f_82481_);
            double d = off.m_82553_();
            if (d > RING + 0.5D) {
                continue;
            }
            living.m_20254_(4);
            living.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, 1, false, false));
            if (t % BURN_EVERY == 0) {
                living.f_19802_ = 0;
                living.m_6469_(ItemJutsu.causeSenjutsuDamage(s.p, s.p), BURN_DAMAGE);
            }
            // The ring holds them: pushed back in at the edge.
            if (d > RING - 0.8D && d > 0.01D) {
                Vec3 in = off.m_82541_().m_82490_(-0.6D);
                living.m_20256_(new Vec3(in.f_82479_, living.m_20184_().f_82480_, in.f_82481_));
                living.f_19864_ = true;
            }
        }
        return t >= ZONE;
    }
}
