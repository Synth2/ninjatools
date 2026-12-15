package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.entity.EntitySusanooBase;
import net.narutomod.item.ItemMangekyoSharinganEternal;
import net.narutomod.item.ItemRinnegan;
import net.narutomod.procedure.ProcedureUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Sasuke's eyes (ninjatools:sasuke_rinnegan): ShinobiCraft's Eternal Mangekyo with all its powers (it is one, as a
 * subclass), the left eye drawn as Sasuke's six-tomoe Rinnegan. The textures come from tools/sasuke_eyes.py. Given by
 * /eye sasuke_rinnegan; its own power is Amenotejikara.
 *
 * ShinobiCraft's Switch Jutsu key (which the Eternal Mangekyo only uses inside a Susanoo) toggles the Rinnegan's Deva
 * Path: then Jutsu 1 is Shinra Tensei, Jutsu 2 Chibaku Tensei (sneaking: Tengai Shinsei where you look) and Jutsu 3
 * Bansho Ten'in, exactly as on ShinobiCraft's Rinnegan (its own public functions, called the way its keys call them).
 * Otherwise the keys stay Amaterasu, Susanoo and Kamui. ShinobiCraft prices its jutsu by your helmet being exactly its
 * own Rinnegan or Eternal Mangekyo item (anything else: unaffordable), so during each key call that item stands in for
 * this eye (asRinnegan, asEternal), carrying this eye's data (owner, Susanoo colour) both ways.
 *
 * SRG names: m_7626_ getName, m_237113_ Component.literal, m_6844_ getItemBySlot, m_41720_ getItem, m_150109_
 * getInventory, m_6643_ getContainerSize, m_8020_ Inventory.getItem, m_41613_ getCount, m_41764_ setCount, m_41782_
 * hasTag, m_41783_ getTag, m_41784_ getOrCreateTag, m_41751_ setTag, m_6426_ CompoundTag.copy, m_128379_ putBoolean, m_128471_ getBoolean, m_20202_ getVehicle,
 * f_35975_ Inventory.armor (3: head), m_6144_ isShiftKeyDown, m_19907_ pick, m_82425_ getBlockPos, m_5661_ displayClientMessage.
 */
final class SasukeRinnegan extends ItemMangekyoSharinganEternal.ItemCustom {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("sasuke_rinnegan", SasukeRinnegan::new);

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    private static final String DEVA = "ninjatools_deva";
    /** How far Tengai Shinsei can be aimed (as on ShinobiCraft's Rinnegan). */
    private static final double METEOR_RANGE = 100.0D;

    static boolean wearing(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof SasukeRinnegan;
    }

    /**
     * ShinobiCraft's Eternal Mangekyo eats every other Sharingan its owner carries (it replaces the plain Mangekyo), and
     * this counts as one, so it would eat itself within a second: whatever it takes of these is put back.
     */
    @Override
    public void onUpdate(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        List<ItemStack> mine = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        if (entity instanceof Player p) {
            Inventory inv = p.m_150109_();
            for (int i = 0; i < inv.m_6643_(); i++) {
                ItemStack s = inv.m_8020_(i);
                if (s.m_41720_() instanceof SasukeRinnegan) {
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

    /** Runs a Rinnegan jutsu with a Rinnegan you own in your head slot for the call, then this eye back. */
    private static void asRinnegan(Player p, Runnable jutsu) {
        ItemStack rinnegan = new ItemStack(ItemRinnegan.helmet());
        ProcedureUtils.setOriginalOwner(p, rinnegan);
        standIn(p, rinnegan, () -> {
            jutsu.run();
            return true;
        });
    }

    /** Runs an Eternal Mangekyo key with ShinobiCraft's own Eternal Mangekyo (this eye's data on it) worn for the call. */
    static boolean asEternal(Player p, ItemStack eye, Function<ItemStack, Boolean> key) {
        ItemStack eternal = new ItemStack(ItemMangekyoSharinganEternal.helmet());
        if (eye.m_41782_()) {
            eternal.m_41751_(eye.m_41783_().m_6426_());
        }
        if (ProcedureUtils.getOwnerId(eternal) == null) {
            ProcedureUtils.setOriginalOwner(p, eternal);
        }
        boolean done = standIn(p, eternal, () -> key.apply(eternal));
        if (eternal.m_41782_()) {
            eye.m_41751_(eternal.m_41783_().m_6426_());
        }
        return done;
    }

    static boolean standIn(Player p, ItemStack helmet, BooleanSupplier call) {
        NonNullList<ItemStack> armor = p.m_150109_().f_35975_;
        ItemStack eye = armor.get(3);
        armor.set(3, helmet);
        try {
            return call.getAsBoolean();
        } finally {
            armor.set(3, eye);
        }
    }

    private static boolean deva(ItemStack stack) {
        return stack.m_41782_() && stack.m_41783_().m_128471_(DEVA);
    }

    @Override
    public boolean onSwitchJutsuKey(boolean pressed, ItemStack stack, Player p) {
        if (p.m_20202_() instanceof EntitySusanooBase) {
            return asEternal(p, stack, s -> super.onSwitchJutsuKey(pressed, s, p));
        }
        if (!pressed) {
            boolean on = !deva(stack);
            stack.m_41784_().m_128379_(DEVA, on);
            p.m_5661_(on ? Component.m_237113_("Rinnegan: Deva Path").m_130940_(ChatFormatting.LIGHT_PURPLE)
                    : Component.m_237113_("Eternal Mangekyo Sharingan").m_130940_(ChatFormatting.RED), true);
        }
        return true;
    }

    /** Deva Path: Shinra Tensei. */
    @Override
    public boolean onJutsuKey1(boolean pressed, ItemStack stack, Player p) {
        if (!deva(stack)) {
            return asEternal(p, stack, s -> super.onJutsuKey1(pressed, s, p));
        }
        asRinnegan(p, () -> ItemRinnegan.shinraTensei(pressed, p));
        return true;
    }

    /** Deva Path: Chibaku Tensei, or Tengai Shinsei where you look when sneaking (on release). */
    @Override
    public boolean onJutsuKey2(boolean pressed, ItemStack stack, Player p) {
        if (!deva(stack)) {
            return asEternal(p, stack, s -> super.onJutsuKey2(pressed, s, p));
        }
        if (!pressed) {
            if (p.m_6144_()) {
                HitResult hit = p.m_19907_(METEOR_RANGE, 1.0F, false);
                if (hit instanceof BlockHitResult block) {
                    BlockPos at = block.m_82425_();
                    asRinnegan(p, () -> ItemRinnegan.meteorStrike(p, at.m_123341_(), at.m_123342_(), at.m_123343_()));
                }
            } else {
                asRinnegan(p, () -> ItemRinnegan.chibakuTensei(p, (int) p.m_20185_(), (int) p.m_20186_(), (int) p.m_20189_()));
            }
        }
        return true;
    }

    /** Deva Path: Bansho Ten'in. */
    @Override
    public boolean onJutsuKey3(boolean pressed, ItemStack stack, Player p) {
        if (!deva(stack)) {
            return asEternal(p, stack, s -> super.onJutsuKey3(pressed, s, p));
        }
        asRinnegan(p, () -> ItemRinnegan.banshoTenin(pressed, p));
        return true;
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return "ninjatools:textures/sasuke_rinnegan_helmet.png";
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Sasuke's Rinnegan");
    }
}
