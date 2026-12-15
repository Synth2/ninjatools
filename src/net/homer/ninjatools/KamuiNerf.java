package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.narutomod.procedure.ProcedureOnLivingUpdate;
import net.narutomod.world.WorldKamuiDimension;

/**
 * Kamui nerf (ShinobiCraft's Obito Mangekyo intangibility, persistent data "kamui_intangible"): your body is in the
 * other dimension, so while phased you can't fly (ShinobiCraft turns flying and no-clip on: both are turned back off,
 * you walk, jump and fall as normal) and you can't hurt anyone (every hit you'd deal is cancelled). Jutsu scrolls not
 * firing while phased is the KamuiNoJutsuPatch on ShinobiCraft's jar. In the Kamui dimension itself, and in creative,
 * nothing changes.
 *
 * SRG names: f_35935_ Abilities.flying, m_150110_ getAbilities, m_6885_ onUpdateAbilities, m_7500_ isCreative,
 * m_5833_ isSpectator, m_9236_ level, m_7639_ getEntity, m_7640_ getDirectEntity.
 */
final class KamuiNerf {
    private static final String TAG = "kamui_intangible";

    private KamuiNerf() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(KamuiNerf::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(KamuiNerf::onAttack);
    }

    static boolean phased(Entity e) {
        return e instanceof Player p && p.getPersistentData().m_128471_(TAG) && !p.m_7500_() && !p.m_5833_()
                && !WorldKamuiDimension.isKamui(p.m_9236_());
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !phased(p)) {
            return;
        }
        if (p.m_150110_().f_35935_) {
            p.m_150110_().f_35935_ = false;
            p.m_6885_();
        }
        if (ProcedureOnLivingUpdate.isNoClip(p)) {
            ProcedureOnLivingUpdate.setNoClip(p, false);
        }
    }

    private static void onAttack(LivingAttackEvent event) {
        if (event.getEntity().m_9236_().f_46443_) {
            return;
        }
        if (phased(event.getSource().m_7639_()) || phased(event.getSource().m_7640_())) {
            event.setCanceled(true);
        }
    }
}
