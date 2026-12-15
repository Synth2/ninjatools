package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.narutomod.Chakra;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Baryon Mode, Naruto and Kurama's last form, open to any jinchuriki (after the 1.12 Baryon Expansion addon, which gave
 * the other eight beasts' jinchuriki their own Baryon cloaks): sneak + the Awaken key, sneak + Awaken again to end it.
 * Each is drawn in their own beast's Baryon cloak (BaryonClient; the server sends the tails count). The Rasengan moves
 * (Baryon Rasengan, Heavenly Drill, the Rasengan finishers) are Naruto's: Nine-Tails only (naruto). You're far faster and stronger, and every hit burns away the target's life: HIT_DRAIN or HIT_DRAIN_SHARE
 * of their max health, whichever is more (down to MIN_MAX_HEALTH / MIN_MAX_SHARE of it), for DRAIN_TICKS after their
 * last such hit, while a little of it heals you.
 *
 * It burns the tailed beast's life to do it (Kurama's, for Naruto; the life and its bar are named for whoever's sealed): every hit you land costs KURAMA_PER_HIT of Kurama's life (KURAMA_LIFE, shown as a
 * bar), which never comes back (kept on the player across deaths, in the PlayerPersisted data Forge copies). When it
 * runs out, Kurama dies: the mode ends and you are no longer the Nine-Tails' jinchuriki. A new Kurama starts full.
 * Turning it off leaves you exhausted; COOLDOWN before it can start again. It doesn't stack with the other forms: Six
 * Paths Mode and the Nine-Tails cloak go off when it starts and can't be put on during it (dropCloaks). Logged as "[ninjatools/baryon]".
 */
final class Baryon {
    /** Speed and Jump Boost amplifiers, as ShinobiCraft's 7th Gate gives them. */
    private static final int SPEED = 76;
    private static final int JUMP = 8;
    private static final long COOLDOWN = 200L;
    private static final double KURAMA_LIFE = 100.0D;
    private static final double KURAMA_PER_HIT = 2.5D;
    private static final String KURAMA_KEY = "ninjatools_kurama_life";
    /** Forge copies this part of a player's data to the respawned player. */
    private static final String KEPT = "PlayerPersisted";
    private static final int BAR = 20;
    /** How long one aura message keeps it on screen; resent every 40 ticks. */
    private static final int AURA_TICKS = 60;
    /** Per hit: HIT_DRAIN health or HIT_DRAIN_SHARE of their full max health, whichever is more (so it scales to big health pools). */
    private static final double HIT_DRAIN = 3.0D;
    private static final double HIT_DRAIN_SHARE = 0.03D;
    /** Their max health never goes below MIN_MAX_HEALTH or MIN_MAX_SHARE of what it was. */
    private static final double MIN_MAX_HEALTH = 4.0D;
    private static final double MIN_MAX_SHARE = 0.2D;
    private static final long DRAIN_TICKS = 1200L;
    /** You heal HIT_HEAL or HIT_HEAL_SHARE of your own max health, whichever is more. */
    private static final float HIT_HEAL = 1.0F;
    private static final float HIT_HEAL_SHARE = 0.01F;
    private static final int EXHAUSTED_TICKS = 100;
    private static final String GONE_KEY = "ninjatools_kurama_gone";
    private static final UUID GONE_ID = UUID.fromString("9d4e2a71-3c8b-4f15-b6e0-2a7c5d9f1e33");
    private static final double GONE_HEALTH = 0.3D;
    private static final double GONE_CHAKRA = 0.5D;
    /** Damage you deal while weakened (not Weakness: its flat -4 makes bare fists do nothing). */
    private static final float GONE_DAMAGE = 0.75F;
    private static final UUID DRAIN_ID = UUID.fromString("6b1c2f0e-5a3d-4e8b-9c71-0d2e4f6a8b11");
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(0.95F, 0.15F, 0.1F), 1.6F);
    private static final ParticleOptions EMBER = new DustParticleOptions(new Vector3f(1.0F, 0.35F, 0.2F), 0.6F);
    private static final ParticleOptions PINK = new DustParticleOptions(new Vector3f(1.0F, 0.7F, 0.7F), 1.3F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/baryon");

    private record Drain(double amount, long until) {
    }

    private static final int MARKS = 3;
    private static final long MARK_TICKS = 160L;
    private static final float ERUPTION_DAMAGE = 70.0F;
    private static final int ERUPTION_BURN = 4;
    private static final Map<LivingEntity, long[]> BURNS = new WeakHashMap<>();
    private static boolean erupting;
    private static final double COUNTER_RANGE = 7.0D;
    private static final long COUNTER_COOLDOWN = 60L;
    private static final int COUNTER_FREEZE = 10;
    private static final float COUNTER_DAMAGE = 2.5F;
    private static final Map<ServerPlayer, Long> COUNTER_READY = new WeakHashMap<>();
    private static final Set<ServerPlayer> ACTIVE = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<LivingEntity, Drain> DRAINED = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private Baryon() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Baryon::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Baryon::onHurt);
        MinecraftForge.EVENT_BUS.addListener(Baryon::onPlayerTick);
    }

    /** Kurama died in you, and you haven't died since (not in PlayerPersisted, so a respawn clears it). */
    static boolean kuramaGone(ServerPlayer p) {
        return p.getPersistentData().m_128471_(GONE_KEY);
    }

    private static void setKuramaGone(ServerPlayer p, boolean gone) {
        p.getPersistentData().m_128379_(GONE_KEY, gone);
    }

    /**
     * After Kurama's death you're weakened (GONE_HEALTH less max health, chakra capped at GONE_CHAKRA of its max,
     * GONE_DAMAGE of your damage, in onHurt) until you die or a tailed beast is sealed in you again.
     */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.f_19797_ % 20 != 0) {
            return;
        }
        boolean gone = kuramaGone(p);
        if (gone) {
            int tails;
            try {
                tails = EntityBijuManager.getTails(p);
            } catch (RuntimeException ex) {
                tails = 0;
            }
            if (tails > 0) {
                setKuramaGone(p, false);
                gone = false;
                p.m_5661_(Component.m_237113_("A tailed beast's chakra fills you again").m_130940_(ChatFormatting.GOLD), true);
                LOG.info("{} is a jinchuriki again: no longer weakened", p.m_7755_().getString());
            }
        }
        AttributeInstance max = p.m_21051_(Attributes.f_22276_);
        if (max != null) {
            boolean has = max.m_22111_(GONE_ID) != null;
            if (gone && !has) {
                max.m_22118_(new AttributeModifier(GONE_ID, "ninjatools kurama gone", -GONE_HEALTH, AttributeModifier.Operation.MULTIPLY_TOTAL));
                if (p.m_21223_() > p.m_21233_()) {
                    p.m_21153_(p.m_21233_());
                }
            } else if (!gone && has) {
                max.m_22120_(GONE_ID);
            }
        }
        if (gone) {
            Chakra.Pathway<?> chakra = Chakra.pathway(p);
            double cap = chakra.getMax() * GONE_CHAKRA;
            if (chakra.getAmount() > cap) {
                chakra.set(cap);
            }
        }
    }

    /**
     * Any Rasengan of yours in Baryon Mode (ShinobiCraft's own jutsu, the finishers' balls) crackles with the same red
     * lightning as the Ultimate's (BaryonUltimate.redLightning). The Ultimates draw their own full aura.
     */
    private static void rasenganLightning(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !ACTIVE.contains(p)
                || BaryonUltimate.active(p) || HeavenlyDrill.busy(p)) {
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        for (net.narutomod.entity.EntityRasengan.EC r : level.m_6443_(net.narutomod.entity.EntityRasengan.EC.class,
                p.m_20191_().m_82400_(12.0D), e -> e.getRasenganOwner() == p && e.m_6084_())) {
            Vec3 c = r.m_20182_().m_82520_(0.0D, r.m_20206_() * 0.5D, 0.0D);
            BaryonUltimate.redLightning(level, c, 0.7D * r.getEntityScale(), p.f_19797_);
        }
    }

    static boolean active(ServerPlayer p) {
        return ACTIVE.contains(p);
    }

    /** Ninjatools' taijutsu treats Baryon Mode like this many Gates open (NinjaCombat.gates): Blitz, reach, blinks. */
    static final int GATES = 7;
    private static final float RASENGAN_SCALE = 2.0F;
    private static final ParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.35F, 0.65F, 1.0F), 1.6F);

    /** A Rasengan in your hand for a few ticks (the finishers' look; the hit itself is NinjaCombat's). */
    private record Ball(UltRasengan ball, long until) {
    }

    private static final java.util.List<Ball> BALLS = new java.util.ArrayList<>();

    /** Baryon finishers (Blitz's last hit, a full heavy): a Rasengan forms in your hand for `ticks`. */
    static void formRasengan(ServerPlayer p, int ticks) {
        UltRasengan ball = new UltRasengan(p, RASENGAN_SCALE).grown();
        RasenganStyle.tag(ball, RasenganStyle.BARYON);
        p.m_9236_().m_7967_(ball);
        BALLS.add(new Ball(ball, p.m_9236_().m_46467_() + ticks));
        NinjaCombat.scSound(p, "rasengan_start", SoundEvents.f_11705_, 1.2F, 1.1F);
    }

    /** The Rasengan driven into them: a burst of chakra, a whirl and its sound; the ball is spent. */
    static void rasenganHit(ServerPlayer p, LivingEntity target) {
        for (java.util.Iterator<Ball> it = BALLS.iterator(); it.hasNext(); ) {
            Ball b = it.next();
            if (b.ball().getRasenganOwner() == p) {
                b.ball().m_146870_();
                it.remove();
            }
        }
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 mid = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        level.m_8767_(BLUE, mid.f_82479_, mid.f_82480_, mid.f_82481_, 60, 0.6D, 0.6D, 0.6D, 0.0D);
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8.0D;
            level.m_8767_(BLUE, mid.f_82479_ + Math.cos(a) * 1.4D, mid.f_82480_, mid.f_82481_ + Math.sin(a) * 1.4D, 0,
                    -Math.sin(a), 0.0D, Math.cos(a), 0.3D);
        }
        NinjaCombat.ring(target, RED, 0.6D);
        NinjaCombat.scSound(target, "rasengan_during", SoundEvents.f_11705_, 1.5F, 0.8F);
    }

    static boolean eligible(ServerPlayer p) {
        int tails = tails(p);
        return tails >= 1 && tails <= 9;
    }

    static int tails(ServerPlayer p) {
        try {
            return EntityBijuManager.getTails(p);
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    /** Baryon Mode with Kurama: Naruto's own, with the Rasengan moves. */
    static boolean naruto(ServerPlayer p) {
        return active(p) && tails(p) == 9;
    }

    /** The sealed beast's name (Kurama, Shukaku...), for messages. */
    static String beast(ServerPlayer p) {
        if (tails(p) == 9) {
            return "Kurama";
        }
        try {
            String name = EntityBijuManager.getNameOfJinchurikisBiju(p);
            return name == null || name.isEmpty() ? "your tailed beast" : name;
        } catch (RuntimeException ex) {
            return "your tailed beast";
        }
    }

    /** Kurama's life left, 0 to KURAMA_LIFE. */
    static double kurama(ServerPlayer p) {
        CompoundTag kept = p.getPersistentData().m_128469_(KEPT);
        return kept.m_128441_(KURAMA_KEY) ? kept.m_128459_(KURAMA_KEY) : KURAMA_LIFE;
    }

    private static void setKurama(ServerPlayer p, double life) {
        CompoundTag data = p.getPersistentData();
        CompoundTag kept = data.m_128469_(KEPT);
        kept.m_128347_(KURAMA_KEY, life);
        data.m_128365_(KEPT, kept);
    }

    static void key(ServerPlayer p) {
        long now = p.m_9236_().m_46467_();
        if (ACTIVE.contains(p)) {
            end(p, now, true);
            return;
        }
        if (FiveElementsSeal.sealed(p)) {
            p.m_5661_(Component.m_237113_("Your chakra is sealed").m_130940_(ChatFormatting.DARK_PURPLE), true);
            return;
        }
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Baryon Mode: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        dropCloaks(p);
        ACTIVE.add(p);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("every hit burns their life... and " + beast(p) + "'s")
                .m_130940_(ChatFormatting.GRAY)));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("BARYON MODE").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD)));
        NinjaNet.baryonAura(p, AURA_TICKS);
        NinjaCombat.ring(p, RED, 0.6D);
        NinjaCombat.scSound(p, "gyuki_roar", SoundEvents.f_11913_, 1.5F, 1.2F);
        NinjaNet.shake(p, 2.0F);
        LOG.info("Baryon Mode: {} ({} tails, {} at {})", p.m_7755_().getString(), tails(p), beast(p), kurama(p));
    }

    /**
     * Baryon Mode is its own form, not one more layer: Six Paths Mode and the Nine-Tails cloak go off when it starts,
     * and a cloak put on during it is taken off again (true if there was one).
     */
    private static boolean dropCloaks(ServerPlayer p) {
        boolean any = false;
        if (SixPaths.active(p)) {
            SixPaths.deactivate(p);
            any = true;
        }
        try {
            if (EntityBijuManager.cloakLevel(p) > 0) {
                EntityBijuManager.toggleBijuCloak(p);
                any = true;
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's biju code changed: leave the cloak be.
        }
        return any;
    }

    /** Forced off from outside (the Five Elements Seal), no exhaustion. */
    static void forceOff(ServerPlayer p) {
        end(p, p.m_9236_().m_46467_(), false);
    }

    /** Off (exhausted, if you turned it off yourself). */
    private static void end(ServerPlayer p, long now, boolean exhausted) {
        ACTIVE.remove(p);
        NinjaNet.baryonAura(p, 0);
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Baryon Mode", COOLDOWN);
        if (exhausted) {
            p.m_7292_(new MobEffectInstance(MobEffects.f_19613_, EXHAUSTED_TICKS, 1));
            p.m_7292_(new MobEffectInstance(MobEffects.f_19597_, EXHAUSTED_TICKS, 1));
            p.m_5661_(Component.m_237113_("Baryon Mode off - " + beast(p) + " at " + (int) Math.ceil(kurama(p)) + "%").m_130940_(ChatFormatting.GRAY), true);
        }
    }

    /** The beast's life is spent: it dies, and it's gone from you. */
    private static void kuramaDies(ServerPlayer p) {
        String name = beast(p);
        boolean kurama = tails(p) == 9;
        long now = p.m_9236_().m_46467_();
        end(p, now, false);
        if (SixPaths.active(p)) {
            SixPaths.deactivate(p);
        }
        try {
            EntityBijuManager.unsetPlayerAsJinchuriki(p);
        } catch (RuntimeException ex) {
            LOG.error("Couldn't take {} from {}", name, p.m_7755_().getString(), ex);
        }
        // A new Kurama, if they ever get one, starts full. Until then they're weakened (onPlayerTick).
        setKurama(p, KURAMA_LIFE);
        setKuramaGone(p, true);
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(10, 80, 30));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_(kurama ? "\"...Goodbye, Naruto.\"" : "its chakra is spent")
                .m_130940_(ChatFormatting.GOLD)));
        p.m_213846_(Component.m_237113_("Without " + name + " you're weakened: less max health, half your chakra, less damage - until you die or a tailed beast is sealed in you again.")
                .m_130940_(ChatFormatting.RED));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_(name.toUpperCase() + " IS GONE").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD)));
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(RED, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 120, 0.8D, 1.5D, 0.8D, 0.0D);
        level.m_8767_(EMBER, p.m_20185_(), p.m_20186_() + 2.0D, p.m_20189_(), 80, 0.6D, 2.5D, 0.6D, 0.0D);
        Component news = Component.m_237113_(p.m_7755_().getString() + "'s " + name + " is gone.").m_130940_(ChatFormatting.RED);
        for (ServerPlayer other : level.m_6907_()) {
            if (other != p && other.m_20270_(p) < 64.0F) {
                other.m_5661_(news, true);
            }
        }
        LOG.info("Baryon Mode: {}'s {} died", p.m_7755_().getString(), name);
    }

    private static Component bar(ServerPlayer p, double life) {
        int full = (int) Math.ceil(life / KURAMA_LIFE * BAR);
        return Component.m_237113_(beast(p).toUpperCase() + " ").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .m_7220_(Component.m_237113_("|".repeat(full)).m_130940_(life > 30.0D ? ChatFormatting.GOLD : ChatFormatting.RED))
                .m_7220_(Component.m_237113_("|".repeat(BAR - full)).m_130940_(ChatFormatting.DARK_GRAY))
                .m_7220_(Component.m_237113_(" " + (int) Math.ceil(life) + "%").m_130940_(ChatFormatting.GOLD));
    }

    /** Sets (or clears, at 0) one of our max-health modifiers, keeping health within the new max. */
    private static void maxHealth(LivingEntity e, UUID id, double minus) {
        AttributeInstance max = e.m_21051_(Attributes.f_22276_);
        if (max == null) {
            return;
        }
        max.m_22120_(id);
        if (minus > 0.0D) {
            max.m_22118_(new AttributeModifier(id, "ninjatools baryon", -minus, AttributeModifier.Operation.ADDITION));
        }
        if (e.m_21223_() > e.m_21233_()) {
            e.m_21153_(e.m_21233_());
        }
    }

    // ---- Life Burn Mark and Blink Counter -----------------------------------------------------------------

    /** Each of Naruto's punches burns a mark on them; with MARKS on them the next one sets them all off. */
    private static void burnMark(ServerPlayer p, LivingEntity t, long now) {
        if (erupting) {
            return;
        }
        long[] mark = BURNS.get(t);
        int count = mark != null && now <= mark[1] ? (int) mark[0] : 0;
        if (count < MARKS) {
            BURNS.put(t, new long[] {count + 1L, now + MARK_TICKS});
            ((ServerLevel) t.m_9236_()).m_8767_(EMBER, t.m_20185_(), t.m_20186_() + t.m_20206_() * 0.6D, t.m_20189_(), 12, 0.3D, 0.4D, 0.3D, 0.0D);
            return;
        }
        BURNS.remove(t);
        ServerLevel level = (ServerLevel) t.m_9236_();
        Vec3 c = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.5D, 0.0D);
        level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(RED, c.f_82479_, c.f_82480_, c.f_82481_, 80, 1.0D, 1.2D, 1.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123756_, c.f_82479_, c.f_82480_, c.f_82481_, 30, 0.8D, 0.8D, 0.8D, 0.0D);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 1.2F);
        Vec3 away = t.m_20182_().m_82546_(p.m_20182_());
        Vec3 flat = new Vec3(away.f_82479_, 0.0D, away.f_82481_);
        flat = flat.m_82556_() < 1.0E-4D ? p.m_20154_() : flat.m_82541_();
        erupting = true;
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(t, ERUPTION_DAMAGE));
        erupting = false;
        t.m_20254_(ERUPTION_BURN);
        t.m_20334_(flat.f_82479_ * 1.6D, 0.7D, flat.f_82481_ * 1.6D);
        t.f_19864_ = true;
        NinjaCombat.trackLaunch(p, t);
        NinjaNet.shake(p, 2.0F);
        p.m_5661_(Component.m_237113_("LIFE BURN").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        LOG.info("{} erupted the marks on {}", p.m_7755_().getString(), t.m_7755_().getString());
    }

    /** A dodge or perfect guard in Baryon Mode: you're behind them at once, hitting hard. False if not (no room, too soon). */
    static boolean blinkCounter(ServerPlayer p, LivingEntity attacker) {
        long now = p.m_9236_().m_46467_();
        Long ready = COUNTER_READY.get(p);
        if (ready != null && now < ready || attacker == p || !attacker.m_6084_() || p.m_20270_(attacker) > COUNTER_RANGE) {
            return false;
        }
        Vec3 from = p.m_20182_();
        NinjaNet.afterimage(p, 0);
        if (!NinjaCombat.appearBeside(p, attacker, true)) {
            return false;
        }
        COUNTER_READY.put(p, now + COUNTER_COOLDOWN);
        ServerLevel level = p.m_284548_();
        level.m_8767_(RED, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_, 30, 0.3D, 0.6D, 0.3D, 0.0D);
        NinjaCombat.animate(p, "right_hook", 1.4F);
        NinjaCombat.freeze(attacker, COUNTER_FREEZE, Vec3.f_82478_);
        attacker.f_19802_ = 0;
        attacker.m_6469_(p.m_269291_().m_269075_(p), NinjaCombat.moveAttack(p) * COUNTER_DAMAGE);
        level.m_8767_(ParticleTypes.f_123813_, attacker.m_20185_(), attacker.m_20188_(), attacker.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 1.2F, 0.7F);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12313_, SoundSource.PLAYERS, 1.5F, 0.7F);
        p.m_5661_(Component.m_237113_("BLINK COUNTER").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        return true;
    }

    /** Marks burn on them for all to see: more marks, more embers. */
    private static void tickBurns(long tick) {
        for (var it = BURNS.entrySet().iterator(); it.hasNext();) {
            var e = it.next();
            LivingEntity t = e.getKey();
            if (!t.m_6084_() || t.m_9236_().m_46467_() > e.getValue()[1]) {
                it.remove();
            } else if (tick % 4L == 0L) {
                ((ServerLevel) t.m_9236_()).m_8767_(EMBER, t.m_20185_(), t.m_20186_() + t.m_20206_() * 0.6D, t.m_20189_(),
                        (int) e.getValue()[0] * 3, 0.3D, t.m_20206_() * 0.3D, 0.3D, 0.0D);
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        tickBurns(event.getServer().m_129921_());
        BALLS.removeIf(b -> {
            if (b.ball().m_213877_() || b.ball().m_9236_().m_46467_() >= b.until()) {
                b.ball().m_146870_();
                return true;
            }
            return false;
        });
        Iterator<ServerPlayer> it = ACTIVE.iterator();
        while (it.hasNext()) {
            ServerPlayer p = it.next();
            long now = p.m_9236_().m_46467_();
            if (!p.m_6084_() || p.m_213877_() || !eligible(p)) {
                it.remove();
                NinjaNet.baryonAura(p, 0);
                continue;
            }
            if (now % 10L == 0L && dropCloaks(p)) {
                p.m_5661_(Component.m_237113_("Baryon Mode doesn't stack with a cloak - end it first (sneak + Awaken)")
                        .m_130940_(ChatFormatting.GRAY), true);
            }
            if (now % 10L == 0L) {
                // A taijutsu form: moves like the 7th Gate it counts as (ShinobiCraft's 7th Gate: Speed 76, Jump 8, Haste 3).
                p.m_7292_(new MobEffectInstance(MobEffects.f_19596_, 20, SPEED, false, false));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19600_, 20, 2, false, false));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19606_, 20, 0, false, false));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19603_, 20, JUMP, false, false));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19598_, 20, 3, false, false));
                p.m_5661_(bar(p, kurama(p)), true);
            }
            // Again now and then, for anyone who came into sight since (it lasts AURA_TICKS on their screens).
            if (now % 40L == 0L) {
                NinjaNet.baryonAura(p, AURA_TICKS);
            }
            // A few embers drifting off you (the flame tails themselves are drawn by BaryonClient).
            if (now % 5L == 0L) {
                ServerLevel level = (ServerLevel) p.m_9236_();
                level.m_8767_(EMBER, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 1, 0.4D, 0.6D, 0.4D, 0.0D);
            }
        }
        Iterator<Map.Entry<LivingEntity, Drain>> drains = DRAINED.entrySet().iterator();
        while (drains.hasNext()) {
            Map.Entry<LivingEntity, Drain> e = drains.next();
            LivingEntity t = e.getKey();
            if (!t.m_6084_() || t.m_9236_().m_46467_() >= e.getValue().until()) {
                maxHealth(t, DRAIN_ID, 0.0D);
                drains.remove();
            }
        }
    }

    /** A hit in Baryon Mode: their life burns away, a little of it into you. */
    private static void onHurt(LivingHurtEvent event) {
        if (event.getSource().m_7639_() instanceof ServerPlayer weak && kuramaGone(weak)) {
            event.setAmount(event.getAmount() * GONE_DAMAGE);
        }
        if (!(event.getSource().m_7639_() instanceof ServerPlayer p) || !ACTIVE.contains(p) || event.getEntity() == p) {
            return;
        }
        LivingEntity t = event.getEntity();
        long now = t.m_9236_().m_46467_();
        if (event.getSource().m_7640_() == p && naruto(p)) {
            burnMark(p, t, now);
        }
        Drain old = DRAINED.get(t);
        double amount = old == null ? 0.0D : old.amount();
        AttributeInstance max = t.m_21051_(Attributes.f_22276_);
        if (max == null) {
            return;
        }
        double full = max.m_22135_() + amount;
        double room = full - Math.max(MIN_MAX_HEALTH, full * MIN_MAX_SHARE);
        amount = Math.min(amount + Math.max(HIT_DRAIN, full * HIT_DRAIN_SHARE), Math.max(0.0D, room));
        DRAINED.put(t, new Drain(amount, now + DRAIN_TICKS));
        maxHealth(t, DRAIN_ID, amount);
        p.m_5634_(Math.max(HIT_HEAL, p.m_21233_() * HIT_HEAL_SHARE));
        double life = kurama(p) - KURAMA_PER_HIT;
        setKurama(p, Math.max(0.0D, life));
        p.m_5661_(bar(p, Math.max(0.0D, life)), true);
        ServerLevel level = (ServerLevel) t.m_9236_();
        Vec3 from = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.6D, 0.0D);
        Vec3 to = p.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
        for (int i = 0; i <= 8; i++) {
            Vec3 at = from.m_82549_(to.m_82546_(from).m_82490_(i / 8.0D));
            level.m_8767_(i % 2 == 0 ? RED : PINK, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.05D, 0.05D, 0.05D, 0.0D);
        }
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("Your life is burning away... (max health " + (int) t.m_21233_() + ")")
                    .m_130940_(ChatFormatting.RED), true);
        }
        if (life <= 0.0D) {
            kuramaDies(p);
        }
    }
}
