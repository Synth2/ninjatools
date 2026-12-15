package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.narutomod.block.BlockWaterStill;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemSamehada;
import java.util.Iterator;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Samehada Fusion, Kisame's shark form, like ShinobiCraft's Kisame boss in its water dome: sneak + the Awaken key with
 * Samehada in hand (sneak + Awaken again, or the Modes menu, to end it; it lasts with or without Samehada after). You take the boss's fused bonuses (+15
 * attack damage, +100 max health, +80% knockback resistance: its own numbers) and swim like a shark (Dolphin's Grace,
 * water breathing, Conduit Power), and you're drawn as its fused shark body (NinjaToolsClient draws ShinobiCraft's own
 * Kisame model and fused texture in place of yours, from sharkPlayers).
 *
 * Shark Frenzy (its Ultimate, picked in the Ultimates menu): fused, inside an Exploding Water Shockwave's water
 * (ShinobiCraft's own, BlockWaterStill) with them in it too: they're stunned in the water and you lunge through them
 * LUNGES times from all round (above and below too, it's water), FRENZY_SHARE of their max health each, then a last
 * bite from above (BITE_SHARE) that throws them out. Logged as "[ninjatools/shark]".
 *
 * SRG names: m_21205_ getMainHandItem, m_41720_ getItem, m_21051_ getAttribute, m_22111_ getModifier, m_22118_
 * addTransientModifier, m_22120_ removeModifier(UUID), f_22281_ ATTACK_DAMAGE, f_22276_ MAX_HEALTH, f_22278_
 * KNOCKBACK_RESISTANCE, m_21223_ getHealth, m_21153_ setHealth, m_21233_ getMaxHealth, m_7292_ addEffect, f_19593_
 * DOLPHINS_GRACE, f_19608_ WATER_BREATHING, f_19592_ CONDUIT_POWER, m_20069_ isInWater, m_8767_ sendParticles,
 * f_123769_ SPLASH, f_123795_ BUBBLE, f_12278_ PLAYER_SPLASH_HIGH_SPEED.
 */
final class SharkForm {
    private static final UUID DAMAGE_ID = UUID.fromString("6a1f7e2c-3b44-4d0e-9a51-0c8d2f9b7e11");
    private static final UUID HEALTH_ID = UUID.fromString("6a1f7e2c-3b44-4d0e-9a51-0c8d2f9b7e12");
    private static final UUID KNOCKBACK_ID = UUID.fromString("6a1f7e2c-3b44-4d0e-9a51-0c8d2f9b7e13");
    private static final double DAMAGE = 15.0D;
    private static final double HEALTH = 100.0D;
    private static final double KNOCKBACK = 0.8D;
    private static final Logger LOG = LogManager.getLogger("ninjatools/shark");

    private static final Set<ServerPlayer> FUSED = Collections.newSetFromMap(new WeakHashMap<>());
    /** Who's fused, as last sent to the clients. */
    private static List<UUID> sharkPlayers = List.of();

    private SharkForm() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SharkForm::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(SharkForm::onLogin);
    }

    static boolean holdingSamehada(ServerPlayer p) {
        return p.m_21205_().m_41720_() instanceof ItemSamehada.ItemCustom;
    }

    static boolean active(ServerPlayer p) {
        return FUSED.contains(p);
    }

    /** Sneak + Awaken with Samehada: fuse, or end it. */
    static void key(ServerPlayer p) {
        if (FUSED.contains(p)) {
            end(p, "Samehada Fusion ended");
            return;
        }
        FUSED.add(p);
        modifier(p, Attributes.f_22281_, DAMAGE_ID, "ninjatools.shark.damage", DAMAGE);
        modifier(p, Attributes.f_22276_, HEALTH_ID, "ninjatools.shark.health", HEALTH);
        modifier(p, Attributes.f_22278_, KNOCKBACK_ID, "ninjatools.shark.knockback", KNOCKBACK);
        p.m_21153_(p.m_21233_());
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(ParticleTypes.f_123769_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 80, 0.5D, 1.0D, 0.5D, 0.3D);
        level.m_8767_(ParticleTypes.f_123795_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 40, 0.5D, 1.0D, 0.5D, 0.1D);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12278_, SoundSource.PLAYERS, 1.5F, 0.6F);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("SAMEHADA FUSION")
                .m_130944_(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD)));
        NinjaNet.shake(p, 1.5F);
        LOG.info("Shark form: {} fused with Samehada", p.m_7755_().getString());
    }

    private static void modifier(ServerPlayer p, Attribute attribute, UUID id, String name, double amount) {
        AttributeInstance a = p.m_21051_(attribute);
        if (a != null && a.m_22111_(id) == null) {
            a.m_22118_(new AttributeModifier(id, name, amount, AttributeModifier.Operation.ADDITION));
        }
    }

    private static void end(ServerPlayer p, String why) {
        FUSED.remove(p);
        for (Attribute attribute : new Attribute[] {Attributes.f_22281_, Attributes.f_22276_, Attributes.f_22278_}) {
            AttributeInstance a = p.m_21051_(attribute);
            if (a != null) {
                a.m_22120_(DAMAGE_ID);
                a.m_22120_(HEALTH_ID);
                a.m_22120_(KNOCKBACK_ID);
            }
        }
        p.m_21153_(Math.min(p.m_21223_(), p.m_21233_()));
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(ParticleTypes.f_123769_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 40, 0.4D, 0.9D, 0.4D, 0.2D);
        p.m_5661_(Component.m_237113_(why).m_130940_(ChatFormatting.GRAY), true);
        LOG.info("Shark form: {} ({})", p.m_7755_().getString(), why);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        tickFrenzies();
        for (ServerPlayer p : new ArrayList<>(FUSED)) {
            if (!p.m_6084_() || p.m_9232_()) {
                FUSED.remove(p);
                continue;
            }
            if (p.f_19797_ % 20 == 0) {
                p.m_7292_(new MobEffectInstance(MobEffects.f_19593_, 40, 2, false, false));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19608_, 40, 0, false, false));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19592_, 40, 0, false, false));
            }
            if (p.m_20069_() && p.f_19797_ % 3 == 0) {
                ((ServerLevel) p.m_9236_()).m_8767_(ParticleTypes.f_123795_, p.m_20185_(), p.m_20186_() + 0.8D, p.m_20189_(),
                        2, 0.3D, 0.4D, 0.3D, 0.02D);
            }
        }
        if (event.getServer().m_129921_() % 5 == 0) {
            List<UUID> now = new ArrayList<>();
            for (ServerPlayer p : FUSED) {
                now.add(p.m_20148_());
            }
            if (!now.equals(sharkPlayers)) {
                sharkPlayers = now;
                for (ServerPlayer p : event.getServer().m_6846_().m_11314_()) {
                    NinjaNet.sharkPlayers(p, now);
                }
            }
        }
    }

    // ---- Shark Frenzy ----

    private static final int LUNGES = 6;
    private static final int LUNGE_TICKS = 5;
    private static final double LUNGE_FROM = 6.0D;
    private static final int FRENZY_MAX = (LUNGES + 1) * LUNGE_TICKS + 5;
    private static final float FRENZY_SHARE = 0.06F;
    private static final float BITE_SHARE = 0.1F;

    private static final class Frenzy {
        final ServerPlayer p;
        final LivingEntity target;
        final Vec3 pin;
        int t;
        /** Waypoint: lunge `lunge` starts at its side (even) and runs out through them to the far side (odd). */
        int leg;
        boolean hit;
        net.minecraft.world.entity.decoration.ArmorStand domeHolder;

        Frenzy(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
            pin = target.m_20182_().m_82520_(0.0D, 0.5D, 0.0D);
        }
    }

    private static final List<Frenzy> FRENZIES = new ArrayList<>();

    private static java.lang.reflect.Field domeUser;
    private static java.lang.reflect.Field domeRadius;

    private static void reflectDome() throws ReflectiveOperationException {
        if (domeUser == null) {
            domeUser = net.narutomod.entity.EntityWaterShockwave.EC.class.getDeclaredField("user");
            domeUser.setAccessible(true);
            domeRadius = net.narutomod.entity.EntityWaterShockwave.EC.class.getDeclaredField("radius");
            domeRadius.setAccessible(true);
        }
    }

    /** Inside an Exploding Water Shockwave: within one's radius, or in its water. */
    static boolean inShockwave(LivingEntity e) {
        try {
            if (BlockWaterStill.isInsideBlock(e, false) || BlockWaterStill.isInsideBlock(e, true)) {
                return true;
            }
            reflectDome();
            for (net.narutomod.entity.EntityWaterShockwave.EC dome : e.m_9236_().m_45976_(net.narutomod.entity.EntityWaterShockwave.EC.class,
                    e.m_20191_().m_82400_(48.0D))) {
                if (!dome.m_213877_() && e.m_20182_().m_82554_(dome.m_20182_()) <= domeRadius.getInt(dome) + 1.5D) {
                    return true;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            // Can't tell: not in one.
        }
        return false;
    }

    /**
     * Your own Exploding Water Shockwave follows you, and drains away if you jump far: for the frenzy it's handed to
     * an invisible stand-in where it is (so it stays put round them), and back to you after. The stand-in, or null.
     */
    private static net.minecraft.world.entity.decoration.ArmorStand holdDome(ServerPlayer p) {
        try {
            reflectDome();
            for (net.narutomod.entity.EntityWaterShockwave.EC dome : p.m_9236_().m_45976_(net.narutomod.entity.EntityWaterShockwave.EC.class,
                    p.m_20191_().m_82400_(48.0D))) {
                if (dome.m_213877_() || domeUser.get(dome) != p) {
                    continue;
                }
                ServerLevel level = (ServerLevel) p.m_9236_();
                net.minecraft.world.entity.decoration.ArmorStand holder = net.minecraft.world.entity.EntityType.f_20529_.m_20615_(level);
                if (holder == null) {
                    return null;
                }
                holder.m_6842_(true);
                holder.m_20242_(true);
                holder.m_20331_(true);
                holder.m_20225_(true);
                holder.m_6021_(dome.m_20185_(), dome.m_20186_(), dome.m_20189_());
                level.m_7967_(holder);
                domeUser.set(dome, holder);
                return holder;
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.warn("Shark Frenzy: couldn't hold the dome", ex);
        }
        return null;
    }

    /** The dome back to you. */
    private static void giveDomeBack(ServerPlayer p, net.minecraft.world.entity.decoration.ArmorStand holder) {
        try {
            reflectDome();
            for (net.narutomod.entity.EntityWaterShockwave.EC dome : p.m_9236_().m_45976_(net.narutomod.entity.EntityWaterShockwave.EC.class,
                    holder.m_20191_().m_82400_(48.0D))) {
                if (domeUser.get(dome) == holder) {
                    domeUser.set(dome, p);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            // Left with the stand-in, which goes now: the dome drains away.
        }
        holder.m_146870_();
    }

    /** For the Ultimates menu: fused, in the shockwave's water. */
    static boolean canFrenzy(ServerPlayer p) {
        return active(p) && inShockwave(p);
    }

    static boolean frenzying(LivingEntity e) {
        for (Frenzy f : FRENZIES) {
            if (f.p == e || f.target == e) {
                return true;
            }
        }
        return false;
    }

    static void frenzy(ServerPlayer p, LivingEntity target) {
        Frenzy fz = new Frenzy(p, target);
        fz.domeHolder = holdDome(p);
        FRENZIES.add(fz);
        p.m_20242_(true);
        // Swimming like a shark (the swim pose, everyone's screen).
        p.setForcedPose(net.minecraft.world.entity.Pose.SWIMMING);
        NinjaNet.downed(p, FRENZY_MAX);
        for (ServerPlayer sp : new ServerPlayer[] {p, target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("SHARK FRENZY")
                        .m_130944_(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD)));
                NinjaNet.shake(sp, 1.0F);
            }
        }
        NinjaCombat.scSound(p, "monster_growl", SoundEvents.f_12278_, 2.0F, 0.8F);
        LOG.info("Shark Frenzy: {} on {}", p.m_7755_().getString(), target);
    }

    /** The side lunge `i` comes from: all round them, a little above or level. */
    private static Vec3 side(int i) {
        double a = Math.toRadians(i * 360.0D / LUNGES * 2.5D + 15.0D);
        double up = (i % 2 == 0 ? 0.3D : 0.0D);
        return new Vec3(Math.cos(a), up, Math.sin(a)).m_82541_();
    }

    private static void hurt(ServerPlayer p, LivingEntity target, float share) {
        target.f_19802_ = 0;
        target.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(p, p), Math.max(4.0F, PvpMelee.share(target, share)));
    }

    /**
     * The frenzy: for each lunge you vanish in a burst of bubbles and come out on the next side of them (your camera
     * left as it is: the teleport only moves you), then dash straight through them to the far side in LUNGE_TICKS - 1
     * ticks, biting as you pass; last, a dive down onto them from above. Every point stays at their feet or higher, so
     * no lunge ends in the ground.
     */
    private static void tickFrenzies() {
        for (Iterator<Frenzy> it = FRENZIES.iterator(); it.hasNext(); ) {
            Frenzy f = it.next();
            ServerLevel level = (ServerLevel) f.p.m_9236_();
            int lunge = f.t / LUNGE_TICKS;
            int step = f.t % LUNGE_TICKS;
            f.t++;
            if (!f.p.m_6084_() || !f.target.m_6084_() || lunge > LUNGES) {
                endFrenzy(f);
                it.remove();
                LOG.info("Shark Frenzy over ({} lunges)", lunge);
                continue;
            }
            // Stunned in the water.
            f.target.m_20256_(f.pin.m_82546_(f.target.m_20182_()).m_82490_(0.5D));
            f.target.f_19864_ = true;
            Vec3 mid = f.pin.m_82520_(0.0D, f.target.m_20206_() * 0.5D, 0.0D);
            boolean bite = lunge == LUNGES;
            Vec3 dir = bite ? new Vec3(0.0D, 1.0D, 0.0D) : side(lunge);
            double floor = f.pin.f_82480_ + 0.9D;
            Vec3 from = mid.m_82549_(dir.m_82490_(LUNGE_FROM));
            from = new Vec3(from.f_82479_, Math.max(floor, from.f_82480_), from.f_82481_);
            Vec3 to = bite ? mid : mid.m_82546_(dir.m_82490_(LUNGE_FROM));
            to = new Vec3(to.f_82479_, Math.max(floor, to.f_82480_), to.f_82481_);
            if (step == 0) {
                Vec3 was = f.p.m_20182_().m_82520_(0.0D, 0.9D, 0.0D);
                level.m_8767_(ParticleTypes.f_123795_, was.f_82479_, was.f_82480_, was.f_82481_, 30, 0.4D, 0.4D, 0.4D, 0.1D);
                f.p.m_20256_(Vec3.f_82478_);
                f.p.f_8906_.m_9780_(from.f_82479_, from.f_82480_ - 0.9D, from.f_82481_, f.p.m_146908_(), f.p.m_146909_(),
                        java.util.EnumSet.of(net.minecraft.world.entity.RelativeMovement.X_ROT, net.minecraft.world.entity.RelativeMovement.Y_ROT));
                level.m_8767_(ParticleTypes.f_123795_, from.f_82479_, from.f_82480_, from.f_82481_, 30, 0.4D, 0.4D, 0.4D, 0.1D);
                f.hit = false;
                continue;
            }
            Vec3 v = to.m_82546_(from).m_82490_(1.0D / (LUNGE_TICKS - 1));
            f.p.m_20256_(v);
            f.p.f_19864_ = true;
            f.p.m_183634_();
            Vec3 at = f.p.m_20182_().m_82520_(0.0D, 0.9D, 0.0D);
            level.m_8767_(ParticleTypes.f_123795_, at.f_82479_, at.f_82480_, at.f_82481_, 12, 0.3D, 0.3D, 0.3D, 0.05D);
            level.m_8767_(ParticleTypes.f_123774_, at.f_82479_, at.f_82480_, at.f_82481_, 4, 0.3D, 0.3D, 0.3D, 0.1D);
            if (!f.hit && (at.m_82554_(mid) < 2.5D || step == LUNGE_TICKS / 2 + 1)) {
                f.hit = true;
                hurt(f.p, f.target, bite ? BITE_SHARE : FRENZY_SHARE);
                level.m_8767_(ParticleTypes.f_123769_, mid.f_82479_, mid.f_82480_, mid.f_82481_, bite ? 200 : 60, 0.6D, 0.6D, 0.6D, 0.4D);
                level.m_8767_(ParticleTypes.f_123797_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 15, 0.3D, 0.3D, 0.3D, 0.3D);
                NinjaCombat.scSound(f.target, bite ? "monster_growl" : "spiked", SoundEvents.f_12278_, 2.0F, bite ? 0.6F : 1.1F);
                NinjaCombat.shakeBoth(f.p, f.target, bite ? 2.5F : 1.0F);
                LOG.info("Shark Frenzy: lunge {} hit {}", lunge, f.target);
                if (bite) {
                    Vec3 away = NinjaCombat.flatDir(f.p, f.target);
                    f.target.m_20256_(new Vec3(away.f_82479_ * 1.5D, -1.2D, away.f_82481_ * 1.5D));
                    f.target.f_19864_ = true;
                    f.p.m_5661_(Component.m_237113_("ULTIMATE FINISH!").m_130944_(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD), true);
                }
            }
        }
    }

    private static void endFrenzy(Frenzy f) {
        if (f.domeHolder != null) {
            giveDomeBack(f.p, f.domeHolder);
        }
        f.p.m_20242_(false);
        f.p.m_183634_();
        f.p.setForcedPose(null);
        NinjaNet.downed(f.p, 0);
    }

    private static void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            NinjaNet.sharkPlayers(p, sharkPlayers);
        }
    }
}
