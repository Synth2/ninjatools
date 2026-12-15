package net.homer.ninjatools;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * A "Ninja Tools" tab in the creative inventory holding every Ninjatools item, new ones included.
 *
 * SRG names: f_279569_ CREATIVE_MODE_TAB, m_257941_ title, m_257737_ icon, m_257501_ displayItems, m_257652_ build,
 * m_246326_ accept, m_135827_ getNamespace.
 */
final class NinjaTab {
    /** Held by Susanoos, not for players. */
    private static final java.util.Set<String> SUSANOO_ONLY = java.util.Set.of("susanoo_totsuka", "yata_mirror", "shisui_blade");
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.f_279569_, "ninjatools");
    static final RegistryObject<CreativeModeTab> TAB = TABS.register("ninjatools", () -> CreativeModeTab.builder()
            .m_257941_(Component.m_237113_("Ninja Tools"))
            .m_257737_(() -> new ItemStack(SageRobe.ITEM.get()))
            .m_257501_((params, output) -> {
                for (ResourceLocation id : ForgeRegistries.ITEMS.getKeys()) {
                    if (id.m_135827_().equals("ninjatools") && !SUSANOO_ONLY.contains(id.m_135815_())) {
                        output.m_246326_(ForgeRegistries.ITEMS.getValue(id));
                    }
                }
            })
            .m_257652_());

    private NinjaTab() {
    }

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
