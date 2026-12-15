package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.item.ItemMangekyoSharinganEternal;

import java.util.ArrayList;
import java.util.List;

/**
 * Madara's Eternal Mangekyo Sharingan (ninjatools:madara_ems): ShinobiCraft's Eternal Mangekyo (Susanoo and its
 * upgrades, run with SC's own EMS standing in: SasukeRinnegan.asEternal), drawn with Madara's pattern
 * (tools/madara_eyes.py, from the user's reference). No Amaterasu or Kamui (Madara never had them): in a Susanoo,
 * Jutsu 1 is Mountain Cleaver, Jutsu 3 Twin Blade Spin and the grab key Susanoo Grab (MadaraSusanoo); outside one, Jutsu 3
 * swaps to Madara's Rinnegan (MadaraRinnegan). Given by /eye madara_ems.
 *
 * SRG names: m_7626_ getName, m_237113_ Component.literal, m_237115_ Component.translatable, m_7373_ appendHoverText,
 * m_6844_ getItemBySlot, m_41720_ getItem, m_150109_ getInventory, m_6643_ getContainerSize, m_8020_ Inventory.getItem,
 * m_41613_ getCount, m_41764_ setCount.
 */
final class MadaraEMS extends ItemMangekyoSharinganEternal.ItemCustom {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("madara_ems", MadaraEMS::new);

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static boolean wearing(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof MadaraEMS;
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return "ninjatools:textures/madara_ems_helmet.png";
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Madara's Eternal Mangekyo Sharingan");
    }

    /** ShinobiCraft's EMS eats every other Sharingan its owner carries, this one included: put back what it takes. */
    @Override
    public void onUpdate(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        List<ItemStack> mine = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        if (entity instanceof Player p) {
            Inventory inv = p.m_150109_();
            for (int i = 0; i < inv.m_6643_(); i++) {
                ItemStack s = inv.m_8020_(i);
                if (s.m_41720_() instanceof MadaraEMS) {
                    mine.add(s);
                    counts.add(s.m_41613_());
                }
            }
        }
        super.onUpdate(stack, level, entity, slot, selected);
        for (int i = 0; i < mine.size(); i++) {
            if (mine.get(i).m_41613_() < counts.get(i)) {
                mine.get(i).m_41764_(counts.get(i));
            }
        }
    }

    /** ShinobiCraft's tooltip with Madara's keys in place of its Amaterasu and Kamui lines. */
    @Override
    public void m_7373_(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        super.m_7373_(stack, level, lines, flag);
        String amaterasu = Component.m_237115_("tooltip.mangekyo.amaterasu.jutsu1").getString();
        String kamui = Component.m_237115_("tooltip.mangekyo.kamui.jutsu1").getString();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).getString();
            if (line.contains(amaterasu)) {
                lines.set(i, Component.m_237113_(ChatFormatting.ITALIC + "Jutsu 1 (in Susanoo): " + ChatFormatting.GRAY
                        + "Mountain Cleaver"));
            } else if (line.contains(kamui)) {
                lines.set(i, Component.m_237113_(ChatFormatting.ITALIC + "Jutsu 3: " + ChatFormatting.GRAY
                        + "Rinnegan, in Susanoo: Twin Blade Spin (grab key: Susanoo Grab)"));
            }
        }
    }

    /** In a Susanoo: Mountain Cleaver. Otherwise nothing: no Amaterasu. (Not sneak: sneaking leaves the Susanoo.) */
    @Override
    public boolean onJutsuKey1(boolean pressed, ItemStack stack, Player p) {
        if (!pressed && p instanceof ServerPlayer sp && MadaraSusanoo.susanoo(sp) != null) {
            MadaraSusanoo.cleaver(sp);
        }
        return true;
    }

    @Override
    public boolean onJutsuKey2(boolean pressed, ItemStack stack, Player p) {
        return SasukeRinnegan.asEternal(p, stack, s -> super.onJutsuKey2(pressed, s, p));
    }

    /** In a Susanoo: Twin Blade Spin (the grab key is Susanoo Grab). Otherwise: swap to Madara's Rinnegan (no Kamui). */
    @Override
    public boolean onJutsuKey3(boolean pressed, ItemStack stack, Player p) {
        if (!pressed && p instanceof ServerPlayer sp) {
            if (MadaraSusanoo.susanoo(sp) != null) {
                MadaraSusanoo.spin(sp);
            } else {
                MadaraRinnegan.swap(sp, stack, MadaraRinnegan.ITEM.get(), "Rinnegan", ChatFormatting.LIGHT_PURPLE);
            }
        }
        return true;
    }

    @Override
    public boolean onSwitchJutsuKey(boolean pressed, ItemStack stack, Player p) {
        return SasukeRinnegan.asEternal(p, stack, s -> super.onSwitchJutsuKey(pressed, s, p));
    }
}
