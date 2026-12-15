package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Five Elements Seal (Gogyo Fuin), Orochimaru's: in Snake Sage Mode, sneak + the Grab key on someone within REACH.
 * Five fingertips lit with purple fire gather (WINDUP ticks, you hold them out), then drive into their stomach: they
 * double over (gut_punched), take STRIKE_SHARE of their max health, and their chakra is sealed for SEAL_TICKS -
 * chakra held at zero and jutsu items dead (NinjaCombat.sealChakra, Gentle Fist's seal) - and every form that runs on
 * chakra drops off and can't be taken up again while it lasts: Baryon Mode, Six Paths Mode, a tailed beast's cloak.
 * The seal's spiral shows on their stomach the whole time. SEAL_CHAKRA of your chakra, COOLDOWN.
 * Logged as "[ninjatools/fiveelements]".
 *
 * SRG names: m_20270_ distanceTo, m_6469_ hurt, f_19802_ invulnerableTime, m_21233_ getMaxHealth, m_8767_ sendParticles,
 * m_6263_ playSound, m_20154_ getLookAngle.
 */
final class FiveElementsSeal {
    private static final double REACH = 4.5D;
    private static final int WINDUP = 10;
    private static final long SEAL_TICKS = 600L;
    private static final float STRIKE_SHARE = 0.06F;
    private static final double SEAL_CHAKRA = 0.2D;
    private static final long COOLDOWN = 900L;
    private static final ParticleOptions PURPLE = new DustParticleOptions(new Vector3f(0.55F, 0.15F, 0.85F), 1.2F);
    private static final ParticleOptions DEEP = new DustParticleOptions(new Vector3f(0.25F, 0.05F, 0.4F), 1.6F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/fiveelements");

    private static final class Strike {
        final ServerPlayer p;
        final LivingEntity target;
        int t;

        Strike(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
        }
    }

    private static final List<Strike> STRIKES = new ArrayList<>();
    private static final Map<LivingEntity, Long> SEALED = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private FiveElementsSeal() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(FiveElementsSeal::onServerTick);
    }

    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    /** Under the Five Elements Seal: no chakra forms (Baryon Mode and Six Paths Mode check this). */
    static boolean sealed(LivingEntity e) {
        Long until = SEALED.get(e);
        return until != null && e.m_9236_().m_46467_() <= until;
    }

    /** True if it was used (the key press is spent either way only then). */
    static boolean key(ServerPlayer p, LivingEntity target) {
        if (!Kits.snakeSage(p) || target == null || target == p) {
            return false;
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready) {
            p.m_5661_(Component.m_237113_("Five Elements Seal: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return true;
        }
        if (p.m_20270_(target) > REACH) {
            p.m_5661_(Component.m_237113_("Five Elements Seal: get closer").m_130940_(ChatFormatting.GRAY), true);
            return true;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * SEAL_CHAKRA;
        if (chakra.getAmount() < cost) {
            p.m_5661_(Component.m_237113_("Five Elements Seal: not enough chakra").m_130940_(ChatFormatting.GRAY), true);
            return true;
        }
        chakra.set(chakra.getAmount() - cost);
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Five Elements Seal", COOLDOWN);
        STRIKES.add(new Strike(p, target));
        NinjaCombat.holdPose(p, "ninjatools:seal_palm_right");
        p.m_5661_(Component.m_237113_("\"Five Elements Seal!\"").m_130940_(ChatFormatting.DARK_PURPLE), true);
        return true;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Strike> it = STRIKES.iterator(); it.hasNext(); ) {
            Strike s = it.next();
            s.t++;
            if (!s.p.m_6084_() || !s.target.m_6084_() || tick(s)) {
                it.remove();
            }
        }
        for (Iterator<Map.Entry<LivingEntity, Long>> it = SEALED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Long> e = it.next();
            LivingEntity sealed = e.getKey();
            if (!sealed.m_6084_() || sealed.m_9236_().m_46467_() > e.getValue()) {
                it.remove();
                if (sealed instanceof ServerPlayer sp && sealed.m_6084_()) {
                    sp.m_5661_(Component.m_237113_("The Five Elements Seal fades").m_130940_(ChatFormatting.GRAY), true);
                }
                continue;
            }
            // Forms that run on chakra stay off.
            if (sealed instanceof ServerPlayer sp) {
                dropForms(sp);
            }
            if (sealed.f_19797_ % 5 == 0) {
                spiral(sealed, sealed.f_19797_, 0.4D);
            }
        }
    }

    private static Vec3 stomach(LivingEntity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    /** True when it's over. */
    private static boolean tick(Strike s) {
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        // Five fingertips of purple fire, held out in front of you.
        Vec3 look = s.p.m_20154_();
        Vec3 hand = s.p.m_146892_().m_82520_(0.0D, -0.4D, 0.0D).m_82549_(look.m_82490_(0.9D));
        Vec3 side = new Vec3(-look.f_82481_, 0.0D, look.f_82479_).m_82541_();
        for (int i = 0; i < 5; i++) {
            Vec3 tip = hand.m_82549_(side.m_82490_((i - 2) * 0.12D)).m_82520_(0.0D, Math.abs(i - 2) * -0.05D + 0.1D, 0.0D);
            level.m_8767_(ParticleTypes.f_123799_, tip.f_82479_, tip.f_82480_, tip.f_82481_, 1, 0.01D, 0.02D, 0.01D, 0.0D);
            level.m_8767_(PURPLE, tip.f_82479_, tip.f_82480_, tip.f_82481_, 1, 0.02D, 0.02D, 0.02D, 0.0D);
        }
        if (s.t < WINDUP) {
            return false;
        }
        // The strike.
        NinjaCombat.animate(s.p, "ninjatools:palm_strike_right", 1.0F);
        LivingEntity t = s.target;
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(s.p, s.p), Math.max(3.0F, PvpMelee.share(t, STRIKE_SHARE)));
        NinjaCombat.holdPose(t, "ninjatools:gut_punched");
        HitSounds.heavy(t, 0.7F);
        Vec3 c = stomach(t);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11862_, SoundSource.PLAYERS, 1.2F, 0.6F);
        level.m_8767_(DEEP, c.f_82479_, c.f_82480_, c.f_82481_, 40, 0.3D, 0.3D, 0.3D, 0.0D);
        level.m_8767_(ParticleTypes.f_123799_, c.f_82479_, c.f_82480_, c.f_82481_, 20, 0.2D, 0.2D, 0.2D, 0.05D);
        for (int r = 0; r < 4; r++) {
            spiral(t, r * 7, 0.25D + r * 0.15D);
        }
        NinjaCombat.sealChakra(t, SEAL_TICKS);
        SEALED.put(t, level.m_46467_() + SEAL_TICKS);
        if (t instanceof ServerPlayer sp) {
            dropForms(sp);
            sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
            sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("your chakra is sealed: no jutsu, no cloaks or modes")
                    .m_130940_(ChatFormatting.GRAY)));
            sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("FIVE ELEMENTS SEAL").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD)));
        }
        NinjaNet.shake(s.p, 1.2F);
        LOG.info("Five Elements Seal: {} sealed {}", s.p.m_7755_().getString(), t);
        return true;
    }

    /** The seal's mark: a spiral of five purple points around their stomach, turning. */
    private static void spiral(LivingEntity e, int turn, double radius) {
        ServerLevel level = (ServerLevel) e.m_9236_();
        Vec3 c = stomach(e);
        for (int i = 0; i < 5; i++) {
            double a = turn * 0.3D + i * Math.PI * 2.0D / 5.0D;
            level.m_8767_(PURPLE, c.f_82479_ + Math.cos(a) * radius, c.f_82480_, c.f_82481_ + Math.sin(a) * radius, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    /** Baryon Mode, Six Paths Mode and a tailed beast's cloak all run on chakra: off. */
    private static void dropForms(ServerPlayer p) {
        if (Baryon.active(p)) {
            Baryon.forceOff(p);
        }
        if (SixPaths.active(p)) {
            SixPaths.deactivate(p);
        }
        try {
            if (EntityBijuManager.cloakLevel(p) > 0) {
                EntityBijuManager.toggleBijuCloak(p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's biju code changed: leave the cloak be.
        }
    }
}
