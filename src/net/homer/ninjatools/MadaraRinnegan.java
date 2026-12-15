package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.item.ItemRinnegan;
import net.narutomod.procedure.ProcedureUtils;

import java.util.function.Function;

/**
 * Madara's Rinnegan (ninjatools:madara_rinnegan): ShinobiCraft's Rinnegan with all its powers (a subclass; every key
 * runs with SC's own Rinnegan standing in, since SC prices its jutsu by the helmet being exactly its item). Madara's EMS
 * swaps to it (Jutsu 3, outside a Susanoo); Sneak + Switch Jutsu swaps back. Both share one stack's data, so the eye's
 * owner, Susanoo colour and chosen Path survive the swaps.
 *
 * SRG names: m_7626_ getName, m_237113_ Component.literal, m_6144_ isShiftKeyDown, m_41782_ hasTag, m_41783_ getTag,
 * m_41751_ setTag, m_6426_ CompoundTag.copy, m_150109_ getInventory, f_35975_ Inventory.armor, m_5661_ displayClientMessage.
 */
final class MadaraRinnegan extends ItemRinnegan.Base {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("madara_rinnegan", MadaraRinnegan::new);

    MadaraRinnegan() {
        super(ItemRinnegan.RINNEGAN_MATERIAL);
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Madara's Rinnegan");
    }

    /** Puts `to` (with `from`'s data) in your head slot in place of `from`. */
    static void swap(Player p, ItemStack from, Item to, String say, ChatFormatting colour) {
        ItemStack next = new ItemStack(to);
        if (from.m_41782_()) {
            next.m_41751_(from.m_41783_().m_6426_());
        }
        if (ProcedureUtils.getOwnerId(next) == null) {
            ProcedureUtils.setOriginalOwner(p, next);
        }
        p.m_150109_().f_35975_.set(3, next);
        NinjaSounds.at(p, to instanceof MadaraRinnegan ? NinjaSounds.RINNEGAN_OPEN : NinjaSounds.MANGEKYO_ACTIVATE, 1.5F, 1.0F);
        p.m_5661_(Component.m_237113_(say).m_130940_(colour), true);
        MadaraSusanoo.LOG.info("{} swaps to {}", p.m_7755_().getString(), say);
    }

    /**
     * ShinobiCraft's black receiver (ItemBlackReceiver.RangedItem.inventoryTick) gives Nausea every second unless your
     * inventory holds exactly ITS Rinnegan item, so wearing Madara's (or Sasuke's) Rinnegan made you dizzy (user bug
     * 2026-11-06). Whoever wears one of those has the receiver's Nausea taken off right after it's put on.
     * SRG: m_21023_ hasEffect, m_21195_ removeEffect, f_19604_ CONFUSION, m_6844_ getItemBySlot.
     */
    static void init() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(MadaraRinnegan::onPlayerTick);
    }

    private static void onPlayerTick(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        Player p = event.player;
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || p.m_9236_().f_46443_
                || !p.m_21023_(net.minecraft.world.effect.MobEffects.f_19604_)) {
            return;
        }
        net.minecraft.world.item.Item head = p.m_6844_(net.minecraft.world.entity.EquipmentSlot.HEAD).m_41720_();
        if (!(head instanceof MadaraRinnegan) && !(head instanceof SasukeRinnegan)) {
            return;
        }
        for (ItemStack s : p.m_150109_().f_35974_) {
            if (s.m_41720_() instanceof net.narutomod.item.ItemBlackReceiver.RangedItem) {
                p.m_21195_(net.minecraft.world.effect.MobEffects.f_19604_);
                return;
            }
        }
        if (p.m_21206_().m_41720_() instanceof net.narutomod.item.ItemBlackReceiver.RangedItem) {
            p.m_21195_(net.minecraft.world.effect.MobEffects.f_19604_);
        }
    }

    private static boolean asRinnegan(Player p, ItemStack eye, Function<ItemStack, Boolean> key) {
        ItemStack sc = new ItemStack(ItemRinnegan.helmet());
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

    @Override
    public boolean onJutsuKey1(boolean pressed, ItemStack stack, Player p) {
        return asRinnegan(p, stack, s -> super.onJutsuKey1(pressed, s, p));
    }

    @Override
    public boolean onJutsuKey2(boolean pressed, ItemStack stack, Player p) {
        return asRinnegan(p, stack, s -> super.onJutsuKey2(pressed, s, p));
    }

    @Override
    public boolean onJutsuKey3(boolean pressed, ItemStack stack, Player p) {
        return asRinnegan(p, stack, s -> super.onJutsuKey3(pressed, s, p));
    }

    @Override
    public boolean onSwitchJutsuKey(boolean pressed, ItemStack stack, Player p) {
        if (p.m_6144_()) {
            if (!pressed) {
                swap(p, stack, MadaraEMS.ITEM.get(), "Eternal Mangekyo Sharingan", ChatFormatting.RED);
            }
            return true;
        }
        return asRinnegan(p, stack, s -> super.onSwitchJutsuKey(pressed, s, p));
    }
}
