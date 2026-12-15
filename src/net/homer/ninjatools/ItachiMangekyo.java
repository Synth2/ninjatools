package net.homer.ninjatools;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.item.ItemMangekyoSharingan;
import net.narutomod.procedure.ProcedureUtils;

import java.util.function.Function;

/**
 * Itachi's Mangekyo Sharingan (ninjatools:itachi_mangekyo): ShinobiCraft's Mangekyo Sharingan with all its powers
 * (it is one, as a subclass), drawn with Itachi's three-bladed pinwheel instead of Sasuke's pattern. The textures come
 * from tools/itachi_eyes.py. Given by /eye itachi_mangekyo; counts for the crow clone (CrowClone.mangekyo).
 * ShinobiCraft's chakra costs (Amaterasu, Susanoo) are only normal when the helmet is exactly its own Mangekyo, so each
 * key runs with ShinobiCraft's Mangekyo (carrying this eye's data) worn for the call (asMangekyo).
 *
 * SRG names: m_7626_ getName, m_237113_ Component.literal.
 */
final class ItachiMangekyo extends ItemMangekyoSharingan.ItemCustom {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("itachi_mangekyo", ItachiMangekyo::new);

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return "ninjatools:textures/itachi_mangekyo_helmet.png";
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Itachi's Mangekyo Sharingan");
    }

    /** Runs a key with ShinobiCraft's own Mangekyo, carrying this eye's data both ways, worn for the call. */
    static boolean asMangekyo(Player p, ItemStack eye, Function<ItemStack, Boolean> key) {
        ItemStack sc = new ItemStack(ItemMangekyoSharingan.helmet());
        if (eye.m_41782_()) {
            sc.m_41751_(eye.m_41783_().m_6426_());
        }
        if (ProcedureUtils.getOwnerId(sc) == null) {
            ProcedureUtils.setOriginalOwner(p, sc);
        }
        boolean done = SasukeRinnegan.standIn(p, sc, () -> key.apply(sc));
        if (sc.m_41782_()) {
            eye.m_41751_(sc.m_41783_().m_6426_());
        }
        return done;
    }

    /** In a Susanoo: Totsuka Sealing (ItachiSusanoo). Otherwise ShinobiCraft's own. */
    @Override
    public boolean onJutsuKey1(boolean pressed, ItemStack stack, Player p) {
        if (ItachiSusanoo.susanoo(p) != null) {
            if (!pressed && p instanceof net.minecraft.server.level.ServerPlayer sp) {
                ItachiSusanoo.seal(sp);
            }
            return true;
        }
        return asMangekyo(p, stack, s -> super.onJutsuKey1(pressed, s, p));
    }

    @Override
    public boolean onJutsuKey2(boolean pressed, ItemStack stack, Player p) {
        return asMangekyo(p, stack, s -> super.onJutsuKey2(pressed, s, p));
    }

    @Override
    public boolean onSwitchJutsuKey(boolean pressed, ItemStack stack, Player p) {
        return asMangekyo(p, stack, s -> super.onSwitchJutsuKey(pressed, s, p));
    }
}
