package net.homer.ninjatools;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.client.model.ModelNinjaArmor;
import net.narutomod.item.ItemNinjaArmor;

/**
 * NarutoMod 0.3.2's Sage Robe (ItemRobeSage), which ShinobiCraft doesn't have: the red coat with black flames. A chest
 * piece like Naruto's jacket whose own armor model draws a blank texture; the robe itself is the imported model
 * (models/imported/sage_robe.json from ItemRobeSage$ModelRobe2), drawn by a player layer (NinjaToolsClient.sageRobeLook).
 *
 * SRG names: m_171564_ LayerDefinition.bakeRoot, m_7626_ getName, m_237113_ Component.literal, m_6844_ getItemBySlot.
 */
final class SageRobe extends ItemNinjaArmor.Base {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("sage_robe", SageRobe::new);

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static boolean wearing(Player p) {
        return p.m_6844_(EquipmentSlot.CHEST).m_41720_() == ITEM.get();
    }

    SageRobe() {
        super(ItemNinjaArmor.Type.NARUTO_S, EquipmentSlot.CHEST);
    }

    @Override
    protected ItemNinjaArmor.ArmorData setArmorData(ItemNinjaArmor.Type type, EquipmentSlot slot) {
        return new Data();
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Sage Robe");
    }

    private static final class Data extends ItemNinjaArmor.ArmorData {
        @Override
        protected void init() {
            model = new ModelNinjaArmor(ModelNinjaArmor.createBodyLayer().m_171564_(), ItemNinjaArmor.Type.NARUTO_S);
            texture = "ninjatools:textures/entity/blank.png";
        }
    }
}
