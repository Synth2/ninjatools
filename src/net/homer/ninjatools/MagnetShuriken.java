package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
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
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.entity.EntityRasenshuriken;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Six Paths Sage Art: Magnet Release Rasenshuriken, after the Naruto Expansion addon's (EntityMagnetRasenshuriken), in
 * Six Paths Sage Mode without the cloak (the Shoot key; in the cloak that key fires truth-seeking balls): ShinobiCraft's
 * own Rasenshuriken made like LavaShuriken's, in the addon's magnet blue (BALL_COLOUR, drawn by RasenshurikenColours).
 * It homes in on whoever you aim at (within REACH) as it flies, like the addon's. Where it bursts, its magnetism takes
 * hold: for PULL ticks everyone within RADIUS but you is dragged into the middle of the burst (blue arcs from each of
 * them to it), then it lets go all at once: REPEL_SHARE of their max health (senjutsu), a crater (EventSphericalExplosion,
 * CRATER) and everyone flung outward. Unlike the Magnet Release Rasengan (which marks one enemy so your projectiles
 * curve onto them), this one gathers a crowd. COOLDOWN between throws. Logged as "[ninjatools/magnetshuriken]".
 *
 * SRG names: m_21205_ getMainHandItem, m_41619_ isEmpty, m_45933_ getEntities, m_82400_ inflate, m_6469_ hurt,
 * m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_20299_ getEyePosition, m_20184_ getDeltaMovement, m_82553_ length.
 */
final class MagnetShuriken {
    private static final float POWER = 4.0F;
    private static final float DAMAGE_MULTIPLIER = 6.0F;
    static final int BALL_COLOUR = 0xE01E9BFF;
    private static final double REACH = 60.0D;
    /** Gone without bursting after this long: given up on. */
    private static final int LIFE = 400;
    private static final double RADIUS = 14.0D;
    private static final int PULL = 30;
    private static final float REPEL_SHARE = 0.08F;
    private static final int CRATER = 5;
    private static final long COOLDOWN = 240L;
    private static final int BLUE = 0x1E9BFF;
    private static final ParticleOptions MAGNET = new DustParticleOptions(new Vector3f(0.12F, 0.6F, 1.0F), 2.0F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/magnetshuriken");

    private static final class Shuriken {
        final ServerPlayer p;
        final EntityRasenshuriken.EC shuriken;
        final LivingEntity target;
        int age;
        Vec3 burst;
        int pullAge;
        final Set<LivingEntity> caught = new HashSet<>();

        Shuriken(ServerPlayer p, EntityRasenshuriken.EC shuriken, LivingEntity target) {
            this.p = p;
            this.shuriken = shuriken;
            this.target = target;
        }
    }

    private static final List<Shuriken> SHURIKENS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private MagnetShuriken() {
    }

    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(MagnetShuriken::onServerTick);
    }

    static void key(ServerPlayer p) {
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Magnet Release Rasenshuriken: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (!p.m_21205_().m_41619_()) {
            p.m_5661_(Component.m_237113_("Magnet Release Rasenshuriken: empty your hand").m_130940_(ChatFormatting.GRAY), true);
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
            LOG.error("Magnet Release Rasenshuriken failed", ex);
            return;
        }
        LivingEntity target = NinjaCombat.findTarget(p, REACH);
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Magnet Rasenshuriken", COOLDOWN);
        SHURIKENS.add(new Shuriken(p, shuriken, target));
        p.m_5661_(Component.m_237113_("MAGNET RELEASE RASENSHURIKEN").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        LOG.info("Magnet Release Rasenshuriken: {} at {}", p.m_7755_().getString(), target);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SHURIKENS.isEmpty()) {
            return;
        }
        Iterator<Shuriken> it = SHURIKENS.iterator();
        while (it.hasNext()) {
            Shuriken s = it.next();
            if (s.burst != null ? pullTick(s) : fly(s)) {
                it.remove();
            }
        }
    }

    /** In flight: steered onto the target each tick, at its own speed. True if it went without bursting. */
    private static boolean fly(Shuriken s) {
        s.age++;
        EntityRasenshuriken.EC r = s.shuriken;
        if (r.getImpactTicks() > 0) {
            s.burst = r.m_20182_();
            ((ServerLevel) r.m_9236_()).m_6263_(null, s.burst.f_82479_, s.burst.f_82480_, s.burst.f_82481_, SoundEvents.f_12090_,
                    SoundSource.PLAYERS, 3.0F, 0.5F);
            LOG.info("Magnet Release Rasenshuriken: burst after {} ticks, {} from its target", s.age,
                    s.target == null ? "no target" : String.format("%.1f", s.target.m_20182_().m_82554_(s.burst)));
            // Its target is always caught (it "pulled in and flung 0": ShinobiCraft's own blast had thrown the
            // dummy out of reach, or it burst on the ground short of them).
            if (s.target != null && s.target.m_6084_() && s.target.m_20182_().m_82554_(s.burst) <= RADIUS * 2.0D) {
                s.caught.add(s.target);
            }
            return false;
        }
        if (!r.m_213877_() && r.isLaunched()) {
            ServerLevel level = (ServerLevel) r.m_9236_();
            level.m_8767_(MAGNET, r.m_20185_(), r.m_20186_(), r.m_20189_(), 3, 0.6D, 0.6D, 0.6D, 0.0D);
            if (s.target != null && s.target.m_6084_() && !s.target.m_213877_()) {
                Vec3 to = s.target.m_20299_(1.0F).m_82546_(r.m_20182_());
                double speed = Math.max(1.0D, r.m_20184_().m_82553_());
                r.m_20256_(to.m_82541_().m_82490_(speed));
                r.f_19864_ = true;
            }
        }
        return r.m_213877_() || s.age >= LIFE;
    }

    /** The burst's magnetism: everyone near dragged into the middle, then flung out. True when it's over. */
    private static boolean pullTick(Shuriken s) {
        int t = s.pullAge++;
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        Vec3 c = s.burst;
        // A ring of blue closing in on the middle.
        double ring = RADIUS * (1.0D - t / (double) PULL);
        for (int i = 0; i < 20; i++) {
            double a = Math.PI * 2.0D * i / 20.0D + t * 0.2D;
            level.m_8767_(MAGNET, c.f_82479_ + Math.cos(a) * ring, c.f_82480_ + 0.5D, c.f_82481_ + Math.sin(a) * ring, 1, 0.1D, 0.3D, 0.1D, 0.0D);
        }
        java.util.Set<Entity> near = new java.util.LinkedHashSet<>(level.m_45933_(s.p, new AABB(c, c).m_82400_(RADIUS)));
        near.addAll(s.caught);
        for (Entity e : near) {
            if (!(e instanceof LivingEntity living) || !e.m_6084_() || e.m_20182_().m_82554_(c) > RADIUS && !s.caught.contains(e)) {
                continue;
            }
            if (t < PULL) {
                s.caught.add(living);
                Vec3 in = c.m_82546_(living.m_20182_());
                double d = in.m_82553_();
                if (d > 0.8D) {
                    living.m_20256_(in.m_82541_().m_82490_(Math.min(1.2D, 0.25D + d * 0.12D)).m_82520_(0.0D, 0.08D, 0.0D));
                    living.f_19864_ = true;
                }
                if (t % 3 == 0) {
                    level.m_7967_(new EntityLightningArc.Base(level, living.m_20299_(1.0F), c, BLUE, 3, 1.2F, 1.0F));
                }
            }
        }
        if (t < PULL) {
            return false;
        }
        // It lets go: everyone it caught flung outward, hurt, the ground blown out.
        new EventSphericalExplosion(Craters.on(level), s.p, (int) Math.floor(c.f_82479_), (int) Math.floor(c.f_82480_), (int) Math.floor(c.f_82481_),
                CRATER, 0L, 0.0F);
        level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_ + 1.0D, c.f_82481_, 2, 1.0D, 1.0D, 1.0D, 0.0D);
        level.m_8767_(MAGNET, c.f_82479_, c.f_82480_ + 1.0D, c.f_82481_, 120, RADIUS * 0.4D, 2.0D, RADIUS * 0.4D, 0.0D);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 4.0F, 0.7F);
        for (LivingEntity e : s.caught) {
            if (!e.m_6084_()) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeSenjutsuDamage(s.p, s.p), Math.max(4.0F, PvpMelee.share(e, REPEL_SHARE)));
            Vec3 out = e.m_20182_().m_82546_(c);
            out = out.m_82556_() < 0.01D ? new Vec3(1.0D, 0.0D, 0.0D) : out.m_82541_();
            e.m_20256_(out.m_82490_(2.2D).m_82520_(0.0D, 0.9D, 0.0D));
            e.f_19864_ = true;
            HitSounds.heavy(e, 0.9F);
        }
        LOG.info("Magnet Release Rasenshuriken: pulled in and flung {}", s.caught.size());
        return true;
    }
}
