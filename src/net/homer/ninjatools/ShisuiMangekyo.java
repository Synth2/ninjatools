package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.item.ItemMangekyoSharingan;

import java.util.List;

/**
 * Shisui's Mangekyo Sharingan (ninjatools:shisui_mangekyo): ShinobiCraft's Mangekyo (Susanoo etc.), like
 * ItachiMangekyo, drawn with Shisui's pattern (tools/shisui_eyes.py, from the user's reference), but without Amaterasu
 * (Jutsu 1 does nothing). It keeps Susanoo, lets you Body Flicker without the Gates (NinjaCombat.flicker), and its
 * Ultimate is Kotoamatsukami. Given by /eye shisui_mangekyo.
 *
 * SRG names: m_7626_ getName, m_237113_ Component.literal, m_237115_ Component.translatable, m_7373_ appendHoverText, m_6844_ getItemBySlot, m_41720_ getItem.
 */
final class ShisuiMangekyo extends ItemMangekyoSharingan.ItemCustom {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("shisui_mangekyo", ShisuiMangekyo::new);

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static boolean wearing(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof ShisuiMangekyo;
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return "ninjatools:textures/shisui_mangekyo_helmet.png";
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Shisui's Mangekyo Sharingan");
    }

    /** No Amaterasu, Shisui never had it: Flicker Strike, or Whisper while sneaking. */
    @Override
    public boolean onJutsuKey1(boolean pressed, ItemStack stack, Player p) {
        if (!pressed && p instanceof net.minecraft.server.level.ServerPlayer sp) {
            Shisui.key(sp);
        }
        return true;
    }

    /** ShinobiCraft's tooltip, with its Amaterasu line swapped for Kotoamatsukami. */
    @Override
    public void m_7373_(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        super.m_7373_(stack, level, lines, flag);
        String amaterasu = Component.m_237115_("tooltip.mangekyo.amaterasu.jutsu1").getString();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).getString().contains(amaterasu)) {
                lines.set(i, Component.m_237113_(ChatFormatting.ITALIC + "Super (full meter): " + ChatFormatting.GRAY + "Kotoamatsukami"));
            }
        }
    }

    @Override
    public boolean onJutsuKey2(boolean pressed, ItemStack stack, Player p) {
        return ItachiMangekyo.asMangekyo(p, stack, s -> super.onJutsuKey2(pressed, s, p));
    }

    @Override
    public boolean onSwitchJutsuKey(boolean pressed, ItemStack stack, Player p) {
        return ItachiMangekyo.asMangekyo(p, stack, s -> super.onSwitchJutsuKey(pressed, s, p));
    }
}
