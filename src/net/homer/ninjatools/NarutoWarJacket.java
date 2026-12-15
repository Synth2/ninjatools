package net.homer.ninjatools;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.client.model.ModelNinjaArmor;
import net.narutomod.item.ItemNinjaArmor;

/**
 * Naruto's War Jacket (ninjatools:naruto_war_jacket): ShinobiCraft's Naruto Shippuden jacket (same model, same armor
 * values as its NARUTO_S body piece) worn open, so the mesh shirt of ShinobiCraft's Naruto Shippuden pants shows
 * through. Texture = ShinobiCraft's narutoshippudenarmor.png with the front of the jacket and of its hem cut open
 * (transparent, black trim along the edges). Get it with /give @s ninjatools:naruto_war_jacket.
 *
 * SRG names: m_171564_ LayerDefinition.bakeRoot, f_104207_ ModelPart.visible, m_7626_ getName, m_237113_ Component.literal.
 */
final class NarutoWarJacket extends ItemNinjaArmor.Base {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("naruto_war_jacket", NarutoWarJacket::new);

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    NarutoWarJacket() {
        super(ItemNinjaArmor.Type.NARUTO_S, EquipmentSlot.CHEST);
    }

    @Override
    protected ItemNinjaArmor.ArmorData setArmorData(ItemNinjaArmor.Type type, EquipmentSlot slot) {
        return new Data();
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Naruto's War Jacket");
    }

    /** Like ShinobiCraft's Naruto jacket: its model with the shirt parts hidden (the pants draw the shirt). */
    private static final class Data extends ItemNinjaArmor.ArmorData {
        @Override
        protected void init() {
            ModelNinjaArmor m = new ModelNinjaArmor(ModelNinjaArmor.createBodyLayer().m_171564_(), ItemNinjaArmor.Type.NARUTO_S);
            m.shirt.f_104207_ = false;
            m.shirtRightArm.f_104207_ = false;
            m.shirtLeftArm.f_104207_ = false;
            model = m;
            texture = "ninjatools:textures/naruto_war_jacket.png";
        }
    }
}
