package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;

/**
 * Hashirama Cells (ninjatools:hashirama_cells), Senju DNA (user idea 2026-11-06): a lost arm (LostArm) doesn't grow
 * back on its own; using these (with the hand you still have) gives you a new arm grown from Hashirama's cells,
 * bandaged like Naruto's after the Valley of the End (drawn by NinjaToolsClient). Crafted: a golden apple in a ring of
 * 4 oak saplings and 4 bone meal (data/ninjatools/recipes/hashirama_cells.json).
 *
 * SRG names: m_7203_ use, m_21120_ getItemInHand, m_41774_ shrink, m_7500_ isCreative, m_7373_ appendHoverText,
 * m_19090_ success, m_19096_ pass, m_150110_ getAbilities, f_35937_ instabuild.
 */
final class HashiramaCells extends Item {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("hashirama_cells", HashiramaCells::new);

    HashiramaCells() {
        super(new Item.Properties().m_41487_(16));
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    @Override
    public void m_7373_(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.m_237113_("Senju DNA. Use it to grow back a lost arm (bandaged, like Naruto's).").m_130940_(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> m_7203_(Level level, Player p, InteractionHand hand) {
        ItemStack stack = p.m_21120_(hand);
        if (level.f_46443_) {
            return InteractionResultHolder.m_19090_(stack);
        }
        if (!(p instanceof ServerPlayer sp) || !LostArm.lost(sp)) {
            p.m_5661_(Component.m_237113_("You have both arms.").m_130940_(ChatFormatting.GRAY), true);
            return InteractionResultHolder.m_19096_(stack);
        }
        LostArm.restore(sp);
        if (!p.m_150110_().f_35937_) {
            stack.m_41774_(1);
        }
        return InteractionResultHolder.m_19090_(stack);
    }
}
