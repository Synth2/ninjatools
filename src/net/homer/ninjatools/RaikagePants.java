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
 * Raikage Pants (ninjatools:raikage_pants): ShinobiCraft's Kumogakure ninja pants (same model, same armor values: +5
 * armor, +1 toughness) with the torso part cut off above the waist, wearing the Raikage's gold belt with the oni buckle
 * (from the 1.12 Naruto Expansion addon's ItemBeltRaikage). The pants' torso box and the belt's box are the same shape
 * (the belt is its lower half), so it's one model and one texture: tools/raikage_pants.py makes it from
 * tools/ref/kumoarmor.png and tools/ref/raikage_belt_1024.png. In the Ninja Tools creative tab, or /give.
 *
 * SRG names: m_171564_ LayerDefinition.bakeRoot, f_104207_ ModelPart.visible, m_7626_ getName, m_237113_ Component.literal.
 */
final class RaikagePants extends ItemNinjaArmor.Base {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("raikage_pants", RaikagePants::new);

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    RaikagePants() {
        super(ItemNinjaArmor.Type.KUMO, EquipmentSlot.LEGS);
    }

    @Override
    protected ItemNinjaArmor.ArmorData setArmorData(ItemNinjaArmor.Type type, EquipmentSlot slot) {
        return new Data();
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Raikage Pants");
    }

    /** ShinobiCraft's Kumo pants model (vest hidden, as its own pants do); the torso cut and the belt are in the texture. */
    private static final class Data extends ItemNinjaArmor.ArmorData {
        @Override
        protected void init() {
            ModelNinjaArmor m = new ModelNinjaArmor(ModelNinjaArmor.createBodyLayer().m_171564_(), ItemNinjaArmor.Type.KUMO);
            m.vest.f_104207_ = false;
            model = m;
            texture = "ninjatools:textures/raikage_pants.png";
        }
    }
}
