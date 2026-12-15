package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.narutomod.item.ItemDojutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Dojutsu wheel, server side: the client's wheel names an inventory slot and that eye goes on your head (what you
 * wore takes its place), or -1 to take your eyes off.
 *
 * SRG names: m_6844_ getItemBySlot, m_8061_ setItemSlot, m_8020_ getItem, m_6836_ setItem, m_36062_ getFreeSlot,
 * m_150109_ getInventory, f_35974_ items, m_41619_ isEmpty, m_41720_ getItem (stack), m_9236_ level, m_6263_ playSound.
 */
final class DojutsuWheel {
    private static final Logger LOG = LogManager.getLogger("ninjatools/wheel");

    private DojutsuWheel() {
    }

    static boolean isEye(ItemStack stack) {
        return !stack.m_41619_() && stack.m_41720_() instanceof ItemDojutsu.Base;
    }

    static void select(ServerPlayer player, int slot) {
        Inventory inv = player.m_150109_();
        ItemStack worn = player.m_6844_(EquipmentSlot.HEAD);
        if (slot < 0) {
            int free = inv.m_36062_();
            if (worn.m_41619_() || free < 0) {
                return;
            }
            inv.m_6836_(free, worn);
            player.m_8061_(EquipmentSlot.HEAD, ItemStack.f_41583_);
        } else {
            if (slot >= inv.f_35974_.size() || !isEye(inv.m_8020_(slot))) {
                return;
            }
            ItemStack eye = inv.m_8020_(slot);
            inv.m_6836_(slot, worn);
            player.m_8061_(EquipmentSlot.HEAD, eye);
        }
        player.m_9236_().m_6263_(null, player.m_20185_(), player.m_20186_(), player.m_20189_(),
                SoundEvents.f_11678_, SoundSource.PLAYERS, 0.6F, 1.4F);
        LOG.info("{} wheel: slot {} -> wearing {}", player.m_7755_().getString(), slot, player.m_6844_(EquipmentSlot.HEAD).m_41720_());
    }
}
