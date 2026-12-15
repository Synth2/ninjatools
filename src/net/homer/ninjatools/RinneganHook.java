package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Called from ShinobiCraft's patched ItemRinnegan.helmetTick (tools/patches/RinneSharinganPatch.java) in place of
 * `entity.equals(EntityTenTails.getBijuManager().getJinchurikiPlayer())`. ShinobiCraft forces the Rinne Sharingan on
 * every tick for the Ten Tails jinchuriki wearing a Rinnegan, which gives all its powers (flight, 90% damage reduction,
 * healing, Six Paths robe, staff, Six Path Senjutsu) with no form on. User 2026-11-18: NO Ten Tails abilities with the
 * Rinnegan UNLESS YOU TRANSFORM -> only counts as the jinchuriki here while a Ten Tails form (TenTailsForms stage) is on.
 */
public final class RinneganHook {
    private RinneganHook() {
    }

    public static boolean tenTailsJinchuriki(Player entity, Object jinchuriki) {
        if (!entity.equals(jinchuriki)) {
            return false;
        }
        return !(entity instanceof ServerPlayer sp) || TenTailsForms.stage(sp) > 0;
    }
}
