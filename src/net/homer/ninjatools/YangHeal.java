package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.narutomod.Chakra;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Six Paths Yang power, in Six Paths Mode: sneak + use (right click) on someone heals them fully, takes every harmful
 * effect off them, puts out fire, gives a player back CHAKRA_BACK of their max chakra and leaves them regenerating, as
 * Naruto restored Kakashi and Guy. COOLDOWN between heals. Logged as "[ninjatools/yang]".
 *
 * SRG names: m_21153_ setHealth, m_21233_ getMaxHealth, m_21220_ getActiveEffects, m_19544_ getEffect, m_19483_
 * getCategory, m_21195_ removeEffect, m_20095_ clearFire, m_7292_ addEffect, m_6144_ isShiftKeyDown, m_8767_
 * sendParticles.
 */
final class YangHeal {
    private static final long COOLDOWN = 600L;
    private static final double CHAKRA_BACK = 0.5D;
    private static final int REGEN_TICKS = 200;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.3F), 1.5F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/yang");
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private YangHeal() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(YangHeal::onInteract);
    }

    private static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND || !p.m_6144_()
                || !SixPaths.active(p) || !(event.getTarget() instanceof LivingEntity target) || !NinjaCombat.enabled.get()) {
            return;
        }
        event.setCanceled(true);
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Yang healing: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Yang Healing", COOLDOWN);
        target.m_21153_(target.m_21233_());
        List<MobEffect> harmful = new ArrayList<>();
        for (MobEffectInstance e : target.m_21220_()) {
            if (e.m_19544_().m_19483_() == MobEffectCategory.HARMFUL) {
                harmful.add(e.m_19544_());
            }
        }
        harmful.forEach(target::m_21195_);
        target.m_20095_();
        target.m_7292_(new MobEffectInstance(MobEffects.f_19605_, REGEN_TICKS, 1));
        if (target instanceof ServerPlayer tp) {
            Chakra.PathwayPlayer chakra = Chakra.pathway(tp);
            chakra.set(Math.min(chakra.getMax(), chakra.getAmount() + chakra.getMax() * CHAKRA_BACK));
            tp.m_5661_(Component.m_237113_("Healed by Six Paths Yang power").m_130940_(ChatFormatting.GOLD), true);
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        double y = target.m_20186_() + target.m_20206_() * 0.5D;
        level.m_8767_(ParticleTypes.f_123767_, target.m_20185_(), y, target.m_20189_(), 40, 0.4D, 0.6D, 0.4D, 0.3D);
        level.m_8767_(GOLD, target.m_20185_(), y, target.m_20189_(), 40, 0.5D, 0.8D, 0.5D, 0.0D);
        NinjaCombat.scSound(target, "sharingansfx", SoundEvents.f_12513_, 0.8F, 1.4F);
        p.m_5661_(Component.m_237113_("YANG HEALING").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        LOG.info("Yang healing: {} healed {} (cleared {} effects)", p.m_7755_().getString(), target, harmful.size());
    }
}
