package net.homer.ninjatools;

import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.Chakra;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The Curse Mark, from The Shinobi Way addon (ItemCursemark), which ShinobiCraft doesn't have. It takes one of four marks:
 * Heaven (Sasuke), Land (Kimimaro), Sound 1 (Tayuya), Sound 2 (Jirobo). Use it or press the Curse Mark key once for Form
 * 1, again for Form 2, again to end it; sneak + use changes the mark. Form 2 is locked until the mark has been carried for UNLOCK
 * ticks, and until then it hurts you now and then. While on: the addon's buffs, 20-30% chakra back at the start, then 50
 * chakra a second, ending if you fall below where you started. A jinchuriki's cloak refuses it. The look is the addon's
 * models and textures (models/imported/cursemark_*.json, NinjaToolsClient.cursemarkLook). Logged as "[ninjatools/cursemark]".
 *
 * SRG names: m_7203_ use, m_6883_ inventoryTick, m_7373_ appendHoverText, m_7626_ getName, m_19096_ consume,
 * m_41784_ getOrCreateTag, m_128451_ getInt, m_128459_ getDouble, m_128471_ getBoolean.
 */
final class Cursemark extends Item {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> ITEM = ITEMS.register("cursemark", Cursemark::new);

    private static final Logger LOG = LogManager.getLogger("ninjatools/cursemark");
    static final String[] MARKS = {"heaven", "land", "sound1", "sound2"};
    private static final String[] NAMES = {"Heaven", "Land", "Sound (Tayuya)", "Sound (Jirobo)"};
    private static final String TYPE = "ninjatools_mark";
    private static final String FORM = "ninjatools_form";
    private static final String FLOOR = "ninjatools_floor";
    private static final String LEFT = "ninjatools_unlock";
    private static final int UNLOCK = 12000;
    private static final int PAIN_EVERY = 400;
    private static final double DRAIN = 50.0D;
    private static final int LOOK_EVERY = 40;
    private static final UUID REACH = UUID.fromString("bef53773-de26-436e-8e42-02e0a1c8ac01");
    private static final UUID DAMAGE = UUID.fromString("eb52a5af-87df-4186-bc5b-0d2e8a1c5a02");
    private static final UUID ATTACK_SPEED = UUID.fromString("e355807b-e5a3-492a-bb6f-5255056ff673");
    private static final UUID SPEED = UUID.fromString("a4b61189-5fe8-414b-bab8-e0ad06abbf5f");
    private static final UUID HEALTH = UUID.fromString("87078916-c1b6-426f-ae2d-4f1c8a1c5a05");

    /** Strength, Speed and Regeneration levels by mark, Form 1 then Form 2. */
    private static final int[][][] BUFFS = {
            {{1, 0, 1}, {2, 1, 2}},
            {{0, 1, 1}, {2, 15, 2}},
            {{1, 0, 0}, {2, 1, 0}},
            {{2, 0, 2}, {4, 1, 3}},
    };

    Cursemark() {
        super(new Item.Properties().m_41487_(1));
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Cursemark::onPlayerTick);
    }

    private static int form(ItemStack stack) {
        return stack.m_41782_() ? stack.m_41783_().m_128451_(FORM) : 0;
    }

    private static int mark(ItemStack stack) {
        CompoundTag tag = stack.m_41784_();
        if (!tag.m_128441_(TYPE)) {
            tag.m_128405_(TYPE, (int) (Math.random() * MARKS.length));
            tag.m_128405_(LEFT, UNLOCK);
        }
        return tag.m_128451_(TYPE);
    }

    /** The Heaven mark is on (Sasuke's): his Chidori runs black (ChidoriAssist). */
    static boolean heaven(Player p) {
        ItemStack stack = carried(p);
        return !stack.m_41619_() && mark(stack) == 0;
    }

    private static ItemStack carried(Player p) {
        for (ItemStack s : p.m_150109_().f_35974_) {
            if (s.m_41720_() == ITEM.get() && form(s) > 0) {
                return s;
            }
        }
        return ItemStack.f_41583_;
    }

    @Override
    public InteractionResultHolder<ItemStack> m_7203_(Level level, Player p, InteractionHand hand) {
        ItemStack stack = p.m_21120_(hand);
        if (level.f_46443_) {
            return InteractionResultHolder.m_19096_(stack);
        }
        if (p.m_6144_() && form(stack) == 0) {
            int next = (mark(stack) + 1) % MARKS.length;
            stack.m_41783_().m_128405_(TYPE, next);
            p.m_5661_(Component.m_237113_("Curse Mark: " + NAMES[next]).m_130940_(ChatFormatting.LIGHT_PURPLE), true);
            return InteractionResultHolder.m_19096_(stack);
        }
        press((ServerPlayer) p, stack);
        return InteractionResultHolder.m_19096_(stack);
    }

    /** Carrying a Curse Mark (the Modes menu / Transform key). */
    static boolean has(ServerPlayer p) {
        for (ItemStack s : p.m_150109_().f_35974_) {
            if (s.m_41720_() == ITEM.get()) {
                return true;
            }
        }
        return false;
    }

    /** Its form is on (1 or 2). */
    static boolean on(ServerPlayer p) {
        for (ItemStack s : p.m_150109_().f_35974_) {
            if (s.m_41720_() == ITEM.get() && form(s) > 0) {
                return true;
            }
        }
        return false;
    }

    /** The Curse Mark key: the same press, on the mark anywhere in your inventory. */
    static void key(ServerPlayer p) {
        for (ItemStack s : p.m_150109_().f_35974_) {
            if (s.m_41720_() == ITEM.get()) {
                press(p, s);
                return;
            }
        }
        p.m_5661_(Component.m_237113_("You have no Curse Mark").m_130940_(ChatFormatting.GRAY), true);
    }

    /** Off to Form 1, Form 1 to Form 2 (if it's ready), and back to off. */
    private static void press(ServerPlayer p, ItemStack stack) {
        mark(stack);
        CompoundTag tag = stack.m_41784_();
        int now = form(stack);
        if (now == 2 || now == 1 && tag.m_128451_(LEFT) > 0 && !p.m_7500_()) {
            if (now == 1) {
                p.m_5661_(Component.m_237113_("Form 2 isn't ready: " + tag.m_128451_(LEFT) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            }
            off(stack, p);
            return;
        }
        if (EntityBijuManager.cloakLevel(p) > 0) {
            p.m_5661_(Component.m_237113_("Your tailed beast says no!").m_130940_(ChatFormatting.RED), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (now == 0) {
            tag.m_128347_(FLOOR, chakra.getAmount());
        }
        chakra.set(Math.min(chakra.getMax(), chakra.getAmount() + chakra.getMax() * (now == 1 ? 0.3D : 0.2D)));
        tag.m_128405_(FORM, now + 1);
        p.m_9236_().m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11736_, SoundSource.PLAYERS, 1.0F, now == 1 ? 0.7F : 1.2F);
        send(p, stack);
        LOG.info("{} activated {} form {}", p.m_7755_().getString(), MARKS[mark(stack)], now + 1);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.m_41720_() != newStack.m_41720_();
    }

    private static void off(ItemStack stack, ServerPlayer p) {
        CompoundTag tag = stack.m_41784_();
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double floor = tag.m_128459_(FLOOR);
        if (floor > 0.0D && chakra.getAmount() > floor) {
            chakra.set(floor);
        }
        tag.m_128473_(FORM);
        tag.m_128473_(FLOOR);
        NinjaNet.cursemark(p, 0);
    }

    private static void send(ServerPlayer p, ItemStack stack) {
        NinjaNet.cursemark(p, mark(stack) * 2 + form(stack));
    }

    private static void buff(Player p, boolean on) {
        Kits.setModifier(p, ForgeMod.ENTITY_REACH.get(), REACH, "Curse Mark reach", 1.0D, AttributeModifier.Operation.ADDITION, on);
        Kits.setModifier(p, Attributes.f_22281_, DAMAGE, "Curse Mark damage", 2.0D, AttributeModifier.Operation.ADDITION, on);
        Kits.setModifier(p, Attributes.f_22283_, ATTACK_SPEED, "Curse Mark attack speed", 2.0D, AttributeModifier.Operation.MULTIPLY_BASE, on);
        Kits.setModifier(p, Attributes.f_22279_, SPEED, "Curse Mark speed", 1.0D, AttributeModifier.Operation.MULTIPLY_BASE, on);
        Kits.setModifier(p, Attributes.f_22276_, HEALTH, "Curse Mark health", 30.0D, AttributeModifier.Operation.ADDITION, on);
    }

    private static void effect(Player p, MobEffect e, int amp, int ticks) {
        p.m_7292_(new MobEffectInstance(e, ticks, amp, false, false));
    }

    /** Carried with Form 2 still locked: the seal counts down, and bites now and then. */
    @Override
    public void m_6883_(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.f_46443_ || !(entity instanceof Player p) || !stack.m_41782_()) {
            return;
        }
        int left = stack.m_41783_().m_128451_(LEFT);
        if (left <= 0) {
            return;
        }
        stack.m_41783_().m_128405_(LEFT, left - 1);
        if (left % PAIN_EVERY == 0) {
            switch (level.f_46441_.m_188503_(3)) {
                case 0 -> effect(p, MobEffects.f_19613_, 3, 300);
                case 1 -> effect(p, ModEffects.PARALYSIS.get(), 1, 200);
                default -> effect(p, MobEffects.f_19599_, 5, 600);
            }
        }
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.m_9236_().f_46443_ || !(event.player instanceof ServerPlayer p)) {
            return;
        }
        ItemStack stack = carried(p);
        buff(p, !stack.m_41619_());
        if (stack.m_41619_()) {
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (chakra.getAmount() < stack.m_41783_().m_128459_(FLOOR)) {
            off(stack, p);
            return;
        }
        int two = form(stack) - 1;
        int[] b = BUFFS[mark(stack)][two];
        effect(p, MobEffects.f_19600_, b[0], 30);
        effect(p, MobEffects.f_19596_, b[1], 30);
        effect(p, MobEffects.f_19605_, b[2], 30);
        if (two == 1 && mark(stack) == 0) {
            // Sasuke's wings.
            effect(p, MobEffects.f_19603_, 5, 30);
            p.f_19789_ = 0.0F;
        }
        if (p.f_19797_ % 20 == 10) {
            effect(p, MobEffects.f_19618_, 0, 22);
            chakra.consume(DRAIN);
        }
        if (p.f_19797_ % LOOK_EVERY == 0) {
            send(p, stack);
        }
    }

    @Override
    public Component m_7626_(ItemStack stack) {
        return Component.m_237113_("Curse Mark");
    }

    @Override
    public void m_7373_(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        if (stack.m_41782_() && stack.m_41783_().m_128441_(TYPE)) {
            lines.add(Component.m_237113_("Mark: " + NAMES[stack.m_41783_().m_128451_(TYPE)]).m_130940_(ChatFormatting.LIGHT_PURPLE));
            int left = stack.m_41783_().m_128451_(LEFT);
            if (left > 0) {
                lines.add(Component.m_237113_("Form 2 in " + left / 20 + "s").m_130940_(ChatFormatting.GRAY));
            }
        }
        lines.add(Component.m_237113_("Use or press its key: Form 1, again: Form 2, again: off. Sneak + use: change the mark").m_130940_(ChatFormatting.DARK_GRAY));
    }
}
