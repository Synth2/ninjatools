package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.client.model.ModelDojutsu;
import net.narutomod.item.ItemDojutsu;
import net.narutomod.item.ItemKetsuryugan;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Boruto items, from the 1.12 BorutoMod Addon (textures and models copied from it; its moves were rebuilt here,
 * two of them never worked there):
 * - Isshiki's Kokugan (ninjatools:kokugan): a ShinobiCraft eye (its eye texture layout) that lets you fly; Jutsu 1
 *   Sukunahikona, Jutsu 2 Daikokuten, Jutsu 3 Samidare spears (Kokugan).
 * - Jōgan (ninjatools:jogan): a ShinobiCraft eye; Jutsu 1 turns its sight on and off: everyone near you shows through
 *   walls (BorutoClient).
 * - Boruto's and Kawaki's Karma: modes, not items (Karma).
 * - Kawaki's chakra weapons: axe, knife, spear, thimble (swords, so Kenjutsu works with them, except the spear).
 * - The Daikokuten cube block, only drawn by Daikokuten's block displays (no item).
 * Given by /eye kokugan, /eye jogan, /give.
 *
 * SRG names: m_7626_ getName, m_7373_ appendHoverText, m_6844_ getItemBySlot, m_41720_ getItem, m_7203_ use,
 * m_5551_ releaseUsing, m_8105_ getUseDuration, m_6164_ getUseAnimation, m_6672_ startUsingItem, m_19096_ consume,
 * m_19100_ fail, m_21120_ getItemInHand, m_6144_ isShiftKeyDown, m_41487_ stacksTo, m_60926_ copy, m_6609_ getUses,
 * m_6624_ getSpeed, m_6631_ getAttackDamageBonus, m_6604_ getLevel, m_6601_ getEnchantmentValue, m_6282_
 * getRepairIngredient, f_43901_ Ingredient.EMPTY, f_50080_ Blocks.OBSIDIAN, f_102817_ crouching, f_102609_ riding, f_102610_ young, m_20159_
 * isPassenger, m_6162_ isBaby, m_171564_ bakeRoot.
 */
final class Boruto {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "ninjatools");

    /** Kawaki's chakra weapons: never wear out, nothing repairs them. */
    private static final Tier CHAKRA = new Tier() {
        @Override
        public int m_6609_() {
            return 0;
        }

        @Override
        public float m_6624_() {
            return 1.0F;
        }

        @Override
        public float m_6631_() {
            return 0.0F;
        }

        @Override
        public int m_6604_() {
            return 0;
        }

        @Override
        public int m_6601_() {
            return 15;
        }

        @Override
        public Ingredient m_6282_() {
            return Ingredient.f_43901_;
        }
    };

    static final RegistryObject<Item> KOKUGAN = ITEMS.register("kokugan",
            () -> new Eye("kokugan_helmet", "Isshiki's Kokugan", true));
    static final RegistryObject<Item> JOGAN = ITEMS.register("jogan", () -> new Eye("jogan_helmet", "Jōgan", false));
    static final RegistryObject<Item> CHAKRA_AXE = ITEMS.register("chakra_axe", () -> new SwordItem(CHAKRA, 11, -3.0F, new Item.Properties()));
    static final RegistryObject<Item> CHAKRA_KNIFE = ITEMS.register("chakra_knife", () -> new SwordItem(CHAKRA, 6, -2.0F, new Item.Properties()));
    static final RegistryObject<Item> CHAKRA_SPEAR = ITEMS.register("chakra_spear", () -> new SwordItem(CHAKRA, 9, -2.6F, new Item.Properties()));
    static final RegistryObject<Item> CHAKRA_THIMBLE = ITEMS.register("chakra_thimble", () -> new SwordItem(CHAKRA, 7, -2.2F, new Item.Properties()));
    static final RegistryObject<Block> DAIKOKUTEN = BLOCKS.register("daikokuten",
            () -> new Block(BlockBehaviour.Properties.m_60926_(Blocks.f_50080_)));

    private Boruto() {
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        BLOCKS.register(modBus);
    }

    static boolean wearingKokugan(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() == KOKUGAN.get();
    }

    static boolean wearingJogan(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() == JOGAN.get();
    }

    /** Kokugan and Jōgan: ShinobiCraft eyes drawn with the addon's textures (same layout as ShinobiCraft's). */
    static final class Eye extends ItemDojutsu.Base {
        private final ResourceLocation texture;
        private final String name;
        private final boolean kokugan;

        Eye(String texture, String name, boolean kokugan) {
            super(ItemKetsuryugan.KETSURYUGAN_MATERIAL);
            this.texture = new ResourceLocation("ninjatools", "textures/" + texture + ".png");
            this.name = name;
            this.kokugan = kokugan;
        }

        @Override
        public ItemDojutsu.Type getDojutsuType() {
            return ItemDojutsu.Type.KETSURYUGAN;
        }

        @Override
        public Component m_7626_(ItemStack stack) {
            return Component.m_237113_(name);
        }

        @Override
        public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
            return texture.toString();
        }

        @Override
        public void initializeClient(Consumer<IClientItemExtensions> consumer) {
            consumer.accept(new IClientItemExtensions() {
                private ModelDojutsu model;

                @Override
                public HumanoidModel<?> getHumanoidArmorModel(LivingEntity living, ItemStack stack, EquipmentSlot slot,
                                                             HumanoidModel<?> defaultModel) {
                    if (model == null) {
                        model = new ModelDojutsu(ModelDojutsu.createBodyLayer().m_171564_());
                    }
                    model.f_102817_ = living.m_6144_();
                    model.f_102609_ = living.m_20159_();
                    model.f_102610_ = living.m_6162_();
                    model.headwearHide = true;
                    model.foreheadHide = true;
                    model.onface.f_104207_ = false;
                    model.texture = texture;
                    return model;
                }
            });
        }

        @Override
        public void m_7373_(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
            super.m_7373_(stack, level, lines, flag);
            if (kokugan) {
                lines.add(Component.m_237113_("You can fly").m_130940_(ChatFormatting.GRAY));
                lines.add(Component.m_237113_("Jutsu 1: Sukunahikona (shrink them, or yourself)").m_130940_(ChatFormatting.GRAY));
                lines.add(Component.m_237113_("Jutsu 2: Daikokuten (a giant cube falls on them)").m_130940_(ChatFormatting.GRAY));
                lines.add(Component.m_237113_("Jutsu 3: Samidare spears; sneaking: spears from the ground").m_130940_(ChatFormatting.GRAY));
            } else {
                lines.add(Component.m_237113_("Jutsu 1: Jōgan sight on/off (see everyone near you through walls)").m_130940_(ChatFormatting.GRAY));
            }
        }

        @Override
        public boolean onJutsuKey1(boolean pressed, ItemStack stack, Player p) {
            if (!pressed || !(p instanceof ServerPlayer sp)) {
                return false;
            }
            if (kokugan) {
                Kokugan.sukunahikona(sp);
            } else {
                boolean on = !stack.m_41784_().m_128471_("JoganSight");
                stack.m_41784_().m_128379_("JoganSight", on);
                sp.m_5661_(Component.m_237113_("Jōgan sight " + (on ? "on" : "off")).m_130940_(ChatFormatting.AQUA), true);
            }
            return true;
        }

        @Override
        public boolean onJutsuKey2(boolean pressed, ItemStack stack, Player p) {
            if (pressed && kokugan && p instanceof ServerPlayer sp) {
                Kokugan.daikokuten(sp);
                return true;
            }
            return false;
        }

        @Override
        public boolean onJutsuKey3(boolean pressed, ItemStack stack, Player p) {
            if (pressed && kokugan && p instanceof ServerPlayer sp) {
                if (sp.m_6144_()) {
                    Kokugan.groundSpears(sp);
                } else {
                    Kokugan.samidare(sp);
                }
                return true;
            }
            return false;
        }
    }
}
