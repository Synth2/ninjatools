package net.homer.ninjatools;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.item.ItemEightGates;
import net.narutomod.particle.Particles;
import net.narutomod.procedure.ProcedureUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Tailed beast cloak and Baryon Mode punches: the 7th/8th Gate shockwave instead of ShinobiCraft's Chakra Enhanced Strength punch
 * (air punch that tears up blocks, flings the target anywhere and costs chakra per hit).
 * - HIGH: mark the target with ShinobiCraft's own "already applied" flag, so its strength hook (NORMAL) skips this hit
 * - LOWEST: the shockwave, copied from ItemEightGates$AttackHook at 7 gates (sound, 25 sonic boom rings, push);
 *   a cancelled hit only gets the leftover flag cleared
 *
 * SRG names: m_7639_ getEntity, m_7640_ getDirectEntity, m_9236_ level, m_20182_ position, m_82546_ subtract,
 * m_82541_ normalize, m_82490_ scale, m_6263_ playSound, m_217043_ getRandom, m_188501_ nextFloat,
 * m_128379_ putBoolean, m_128473_ remove, m_7755_ getName, f_11913_ GENERIC_EXPLODE.
 */
final class CloakShockwave {
    private static final Logger LOG = LogManager.getLogger("ninjatools/cloakpunch");
    private static final String SC_APPLIED = "PotionChakraEnhancedStrengthApplied";
    /** Pushes like the 7th Gate. */
    private static final int GATES = 7;

    private CloakShockwave() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, CloakShockwave::onAttackEarly);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingAttackEvent.class, CloakShockwave::onAttackLate);
        MinecraftForge.EVENT_BUS.addListener(CloakShockwave::onPlayerTick);
    }

    /**
     * User 2026-11-12: no Chakra Enhanced Strength effect at all in the tailed beast form (ShinobiCraft keeps giving
     * it with the cloak): taken off every tick while the cloak is on. m_21023_ hasEffect, m_21195_ removeEffect.
     */
    private static void onPlayerTick(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || event.player.m_9236_().f_46443_) {
            return;
        }
        Player p = event.player;
        if (p.m_21023_(net.narutomod.registry.ModEffects.CHAKRA_ENHANCED_STRENGTH.get()) && Kits.cloak(p)) {
            p.m_21195_(net.narutomod.registry.ModEffects.CHAKRA_ENHANCED_STRENGTH.get());
        }
    }

    /** The cloaked player throwing this melee hit, or null. */
    private static Player cloakedPuncher(LivingAttackEvent event) {
        Entity attacker = event.getSource().m_7639_();
        if (event.getEntity().m_9236_().f_46443_ || attacker != event.getSource().m_7640_()
                || !(attacker instanceof Player p) || !NinjaCombat.enabled.get() || !Kits.cloak(p) && !(p instanceof net.minecraft.server.level.ServerPlayer sp && Baryon.active(sp))) {
            return null;
        }
        return p;
    }

    private static void onAttackEarly(LivingAttackEvent event) {
        if (cloakedPuncher(event) != null) {
            event.getEntity().getPersistentData().m_128379_(SC_APPLIED, true);
        }
    }

    private static void onAttackLate(LivingAttackEvent event) {
        Player p = cloakedPuncher(event);
        if (p == null) {
            return;
        }
        LivingEntity target = event.getEntity();
        // Normally ShinobiCraft's hook has already taken the flag off; not if the hit was cancelled before it.
        target.getPersistentData().m_128473_(SC_APPLIED);
        // Chakra Tail Sweep draws its own hits (KuramaSweepClient): no bubble/rings on top.
        if (p instanceof net.minecraft.server.level.ServerPlayer sp && KuramaSweep.busy(sp)) {
            return;
        }
        if (event.isCanceled()) {
            return;
        }
        // 7+ gates open: ShinobiCraft already does this shockwave.
        if (ItemEightGates.getGatesOpened(p) >= GATES) {
            return;
        }
        target.m_9236_().m_6263_(null, target.m_20185_(), target.m_20186_(), target.m_20189_(), SoundEvents.f_11913_,
                SoundSource.NEUTRAL, 1.0F, target.m_217043_().m_188501_() * 0.5F + 0.5F);
        Vec3 dir = p.m_20182_().m_82546_(target.m_20182_()).m_82541_();
        int rings = 25;
        for (int i = 1; i <= rings; i++) {
            Vec3 v = dir.m_82490_(0.06D * i);
            Particles.spawnParticle(p.m_9236_(), Particles.Types.SONIC_BOOM, target.m_20185_(), target.m_20186_() + 1.4D,
                    target.m_20189_(), 1, 0.0D, 0.0D, 0.0D, v.f_82479_, v.f_82480_, v.f_82481_,
                    0xFFFFFF | (int) ((1.0F - (float) i / rings) * 64.0F) << 24, i * 2, (int) (5.0F * (1.0F + (float) i / rings * 0.5F)));
        }
        // The attacker is a player, so ShinobiCraft's +2.
        float power = 0.2F * GATES + 2.0F;
        if (Kits.cloak(p)) {
            // User 2026-11-12: in the tailed beast form the fling "messes up melee attacks so much" - only the
            // shockwave's look and sound stay there. Baryon keeps the push.
            LOG.info("{} cloak shockwave on {} (visual only)", p.m_7755_().getString(), target.m_7755_().getString());
            return;
        }
        ProcedureUtils.pushEntity(p, target, 10.0D, power);
        // The user: in the cloak "i click once, and my character attacks twice": the fling slammed them into a wall
        // and the Wall Bounce hit them again on its own. Not for shockwave flings.
        NinjaCombat.untrackLaunch(target);
        LOG.info("{} cloak shockwave on {} (power {})", p.m_7755_().getString(), target.m_7755_().getString(), power);
    }
}
