package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.particle.Particles;
import net.narutomod.procedure.ProcedureUtils;
import net.narutomod.util.EntityDamageApplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Chakra Arm Rasengan (tailed beast cloak, RasenganAssist.armStrike): your Rasengan leaves your hand in the fist of a
 * golden chakra arm (ChakraArmsClient), travels TRAVEL ticks to the target, hits with a hit-stop, grinds into them for
 * GRIND ticks, then blows them away like ShinobiCraft's own hit (push 20, whirlpool) plus sonic boom rings and a wall
 * bounce. The damage is ShinobiCraft's (getImpactDamage, its damage source): CONTACT_SHARE on contact, the rest at the blast.
 * The ball out on the arm is an UltRasengan held by an invisible bat (ShinobiCraft draws a player's at their hand).
 *
 * SRG names: m_146892_ getEyePosition, m_20154_ getLookAngle, m_20182_ position, m_20206_ getBbHeight, m_6021_ teleportTo,
 * m_20334_ setDeltaMovement, m_183634_ resetFallDistance, m_146870_ discard, m_213877_ isRemoved, m_6084_ isAlive,
 * m_7967_ addFreshEntity, m_20615_ create, m_21557_ setNoAi, m_6842_ setInvisible, m_20242_ setNoGravity, m_20331_
 * setInvulnerable, m_20225_ setSilent, m_8767_ sendParticles, m_6263_ playSound, m_19879_ getId, f_19802_ invulnerableTime,
 * m_269291_ damageSources, m_269075_ playerAttack, m_5661_ displayClientMessage, m_7755_ getName, m_7639_ getEntity, m_7640_ getDirectEntity.
 */
final class ArmRasengan {
    private static final int TRAVEL = 5;
    private static final int HITSTOP = 4;
    private static final int GRIND = 10;
    private static final float CONTACT_SHARE = 0.3F;
    private static final float ARM_WIDTH = 0.55F;
    private static final Logger LOG = LogManager.getLogger("ninjatools/armrasengan");

    private static final class Shot {
        final ServerPlayer p;
        final LivingEntity target;
        final Bat holder;
        final UltRasengan ball;
        final DamageSource source;
        final float damage;
        Vec3 held;
        int age;

        Shot(ServerPlayer p, LivingEntity target, Bat holder, UltRasengan ball, DamageSource source, float damage) {
            this.p = p;
            this.target = target;
            this.holder = holder;
            this.ball = ball;
            this.source = source;
            this.damage = damage;
        }
    }

    private static final List<Shot> SHOTS = new ArrayList<>();

    private ArmRasengan() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ArmRasengan::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, ArmRasengan::onAttacked);
    }

    static boolean active(ServerPlayer p) {
        for (Shot s : SHOTS) {
            if (s.p == p) {
                return true;
            }
        }
        return false;
    }

    /** The bat and its ball never hurt anyone themselves (the shot deals the damage). */
    private static void onAttacked(LivingAttackEvent event) {
        Entity by = event.getSource().m_7640_();
        for (Shot s : SHOTS) {
            if (by == s.holder || by == s.ball || event.getEntity() == s.holder) {
                event.setCanceled(true);
                return;
            }
        }
    }

    /** Takes the formed Rasengan out of your hand and sends it out on the arm. */
    static void start(ServerPlayer p, LivingEntity target, EntityRasengan.EC r) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        float scale = r.getEntityScale();
        float damage = r.getImpactDamage();
        DamageSource source = r.getDamageSource() != null ? r.getDamageSource() : p.m_269291_().m_269075_(p);
        r.m_146870_();
        Bat holder = EntityType.f_20549_.m_20615_(level);
        if (holder == null) {
            return;
        }
        holder.m_21557_(true);
        holder.m_6842_(true);
        holder.m_20242_(true);
        holder.m_20331_(true);
        holder.m_20225_(true);
        Vec3 hand = hand(p);
        holder.m_6021_(hand.f_82479_, hand.f_82480_, hand.f_82481_);
        level.m_7967_(holder);
        UltRasengan ball = new UltRasengan(holder, scale).grown();
        RasenganStyle.tag(ball, Baryon.active(p) ? RasenganStyle.BARYON : SixPaths.active(p) ? RasenganStyle.SIX_PATHS : RasenganStyle.CLOAK);
        level.m_7967_(ball);
        SHOTS.add(new Shot(p, target, holder, ball, source, damage));
        NinjaNet.chakraArms(p, new int[]{ball.m_19879_()}, TRAVEL + HITSTOP + GRIND + 3, TRAVEL, ARM_WIDTH);
        NinjaCombat.animate(p, "ninjatools:rasengan_thrust", 1.0F);
        NinjaCombat.scSound(p, "rasengan_start", SoundEvents.f_11705_, 1.0F, 1.3F);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 1.0F, 0.6F);
        p.m_5661_(Component.m_237113_("CHAKRA ARM RASENGAN!").m_130940_(ChatFormatting.GOLD), true);
        LOG.info("{} arm Rasengan out at {} (scale {}, damage {})", p.m_7755_().getString(), target.m_7755_().getString(),
                scale, damage);
    }

    private static Vec3 hand(ServerPlayer p) {
        return p.m_146892_().m_82520_(0.0D, -0.4D, 0.0D).m_82549_(p.m_20154_().m_82490_(0.6D));
    }

    private static Vec3 middle(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    /** The ball sits a little above its holder's feet: move the bat so the ball ends up at `at`. */
    private static void placeBall(Shot s, Vec3 at) {
        double lift = s.ball.m_20186_() - s.holder.m_20186_();
        if (s.age <= 1 || Math.abs(lift) > 3.0D) {
            lift = 0.0D;
        }
        s.holder.m_6021_(at.f_82479_, at.f_82480_ - lift, at.f_82481_);
        s.holder.m_20334_(0.0D, 0.0D, 0.0D);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SHOTS.isEmpty()) {
            return;
        }
        Iterator<Shot> it = SHOTS.iterator();
        while (it.hasNext()) {
            Shot s = it.next();
            s.age++;
            if (!s.p.m_6084_() || !s.target.m_6084_() || s.target.m_213877_() || s.ball.m_213877_()) {
                LOG.info("arm Rasengan cut short at tick {} (player alive {}, target alive {}, ball gone {})", s.age,
                        s.p.m_6084_(), s.target.m_6084_(), s.ball.m_213877_());
                end(s);
                it.remove();
                continue;
            }
            if (s.age < TRAVEL) {
                placeBall(s, hand(s.p).m_165921_(middle(s.target), s.age / (double) TRAVEL));
            } else if (s.age == TRAVEL) {
                contact(s);
            } else if (s.age <= TRAVEL + HITSTOP + GRIND) {
                grind(s);
            } else {
                blast(s);
                end(s);
                it.remove();
            }
        }
    }

    /** Hit-stop: you both freeze for a moment, then it grinds in. */
    private static void contact(Shot s) {
        s.held = s.target.m_20182_();
        placeBall(s, middle(s.target));
        NinjaCombat.freeze(s.p, HITSTOP, null);
        NinjaCombat.freeze(s.target, HITSTOP + GRIND, null);
        s.target.f_19802_ = 0;
        EntityDamageApplier.hurtVanilla(s.target, s.source, s.damage * CONTACT_SHARE);
        ServerLevel level = (ServerLevel) s.target.m_9236_();
        Vec3 c = middle(s.target);
        level.m_8767_(ParticleTypes.f_123813_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 0.8F, 1.4F);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_215778_, SoundSource.PLAYERS, 1.0F, 0.8F);
        NinjaCombat.shakeBoth(s.p, s.target, 1.4F);
    }

    /** Pinned on the ball while it drills in: spinning air and sparks. */
    private static void grind(Shot s) {
        s.target.m_6021_(s.held.f_82479_, s.held.f_82480_, s.held.f_82481_);
        s.target.m_20334_(0.0D, 0.0D, 0.0D);
        s.target.m_183634_();
        Vec3 c = middle(s.target);
        placeBall(s, c);
        ServerLevel level = (ServerLevel) s.target.m_9236_();
        double a = s.age * 0.9D;
        for (int i = 0; i < 4; i++) {
            double t = a + i * Math.PI / 2.0D;
            level.m_8767_(ParticleTypes.f_123766_, c.f_82479_ + Math.cos(t) * 0.9D, c.f_82480_ + Math.sin(t * 0.5D) * 0.4D,
                    c.f_82481_ + Math.sin(t) * 0.9D, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        level.m_8767_(ParticleTypes.f_123797_, c.f_82479_, c.f_82480_, c.f_82481_, 4, 0.3D, 0.3D, 0.3D, 0.5D);
        if (s.age % 3 == 0) {
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, NinjaCombat.PUNCH_HEAVY, SoundSource.PLAYERS, 0.6F, 1.6F);
            NinjaNet.shake(s.target, 0.5F);
        }
    }

    /** ShinobiCraft's push and whirlpool, the rest of the damage, sonic boom rings, and a wall bounce. */
    private static void blast(Shot s) {
        LivingEntity t = s.target;
        NinjaCombat.unfreeze(t);
        t.f_19802_ = 0;
        EntityDamageApplier.hurtVanilla(t, s.source, s.damage * (1.0F - CONTACT_SHARE));
        Vec3 push = ProcedureUtils.pushEntity(s.p, t, 20.0D, 2.0F);
        Vec3 c = middle(t);
        ServerLevel level = (ServerLevel) t.m_9236_();
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 1.4F, 0.7F);
        level.m_8767_(ParticleTypes.f_123813_, c.f_82479_, c.f_82480_, c.f_82481_, 2, 0.4D, 0.4D, 0.4D, 0.0D);
        // ShinobiCraft's own whirlpool streak along the push.
        if (push != null && push.m_82553_() > 1.0E-4D) {
            Particles.Renderer r = new Particles.Renderer(level);
            for (int i = 1; i <= 100; i++) {
                double d = i * push.m_82553_() * 0.05D;
                Vec3 v = push.m_82541_().m_82490_(d);
                r.spawnParticles(Particles.Types.WHIRLPOOL, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D,
                        v.f_82479_, v.f_82480_, v.f_82481_, -2135293955, (int) (d * 20.0D), (int) d, 240);
            }
            r.send();
        }
        // The Gates' sonic boom rings, coming off the impact back toward you.
        Vec3 dir = s.p.m_20182_().m_82546_(t.m_20182_()).m_82541_();
        for (int i = 1; i <= 25; i++) {
            Vec3 v = dir.m_82490_(0.06D * i);
            Particles.spawnParticle(level, Particles.Types.SONIC_BOOM, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D,
                    v.f_82479_, v.f_82480_, v.f_82481_, 0xFFFFFF | (int) ((1.0F - i / 25.0F) * 64.0F) << 24, i * 3,
                    (int) (8.0F * (1.0F + i / 25.0F * 0.5F)));
        }
        NinjaCombat.shakeBoth(s.p, t, 1.8F);
        NinjaCombat.trackLaunch(s.p, t);
        LOG.info("arm Rasengan blast on {} (push {})", t.m_7755_().getString(), push);
    }

    private static void end(Shot s) {
        NinjaNet.chakraArms(s.p, new int[0], 0, 1, ARM_WIDTH);
        if (!s.ball.m_213877_()) {
            s.ball.m_146870_();
        }
        if (!s.holder.m_213877_()) {
            s.holder.m_146870_();
        }
    }
}
