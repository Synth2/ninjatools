package net.homer.ninjatools;

import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.items.ItemHandlerHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dojutsu slots (user 2026-11-19, after the 1.12 dojutsu_slot addon and Ninshu Origins): a LEFT and a RIGHT eye slot,
 * filled from the Eyes tab (NinjaNet.EYE_SLOT). ONE eye is active at a time (the Dojutsu Wheel picks Left / Right /
 * Close Eyes): ShinobiCraft only runs an eye from the head slot, so the active eye sits there, and the helmet you wore
 * is KEPT by us meanwhile (KEEP): still drawn on your head (EyeSlotsClient), its armor attributes still on you (KEPT_IDS)
 * and its Protection enchantments still counted (onHurt); durability isn't used. Close Eyes puts it back on.
 * Each side of your face shows its own eye (EyeSlotsClient). Pluck: taking an eye out of a slot (yours, from the Eyes
 * tab) or grabbing a K.O.-downed enemy (NinjaCombat GRAB, after Edo Tensei's soul snatch) leaves that eye MISSING:
 * an empty socket on the face, a dark edge on that side of your screen, until an eye goes in that slot or HEAL ticks
 * pass. All in Forge's PlayerPersisted data (survives death; the kept helmet goes back on the head before the drops).
 * Synced to you and everyone tracking you (NinjaNet.EyeSlotsFx). Logged as "[ninjatools/eyeslots]".
 *
 * SRG names: m_6844_ getItemBySlot, m_8061_ setItemSlot, m_150109_ getInventory, m_8020_ getItem, m_6836_ setItem,
 * f_35974_ items, m_41619_ isEmpty, m_41720_ getItem, m_41777_ copy, m_41739_ save, m_41712_ of, m_41638_
 * getAttributeModifiers, m_21051_ getAttribute, m_22111_ getModifier, m_22118_ addTransientModifier, m_22120_
 * removeModifier, m_22218_ getAmount, m_22217_ getOperation, m_44856_ getDamageProtection, m_19269_
 * getDamageAfterMagicAbsorb, m_128469_ getCompound, m_128365_ put, m_128405_ putInt, m_128451_ getInt, m_128379_
 * putBoolean, m_128471_ getBoolean, m_128356_ putLong, m_128454_ getLong, m_128473_ remove, m_46467_ getGameTime.
 */
final class EyeSlots {
    private static final Logger LOG = LogManager.getLogger("ninjatools/eyeslots");
    static final int NONE = 0, LEFT = 1, RIGHT = 2;
    /** A plucked eye's socket heals on its own after this long (5 minutes, like Ninshu's bandage time). */
    static final long HEAL = 6000L;
    private static final String KEPT = "PlayerPersisted";
    private static final String DATA = "ninjatoolsEyes";

    /** Attribute modifiers we put on for the kept helmet, by player. */
    private static final Map<UUID, List<Object[]>> KEPT_IDS = new HashMap<>();
    private static final Map<UUID, String> KEPT_SIG = new HashMap<>();

    private EyeSlots() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EyeSlots::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, LivingDeathEvent.class, EyeSlots::onDeath);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingHurtEvent.class, EyeSlots::onHurt);
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> sync(e.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            // A respawn (death, or the End exit portal) is a new player entity: our modifiers didn't come along,
            // so forget what was put on and let the next tick put the kept helmet's back (4.305.1).
            KEPT_IDS.remove(e.getEntity().m_20148_());
            KEPT_SIG.remove(e.getEntity().m_20148_());
            sync(e.getEntity());
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> sync(e.getEntity()));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof ServerPlayer target && e.getEntity() instanceof ServerPlayer viewer) {
                NinjaNet.eyeSlotsTo(viewer, target, data(target));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            KEPT_IDS.remove(e.getEntity().m_20148_());
            KEPT_SIG.remove(e.getEntity().m_20148_());
        });
    }

    // ---- data ----

    static CompoundTag data(ServerPlayer p) {
        return p.getPersistentData().m_128469_(KEPT).m_128469_(DATA);
    }

    private static void save(ServerPlayer p, CompoundTag d) {
        CompoundTag kept = p.getPersistentData().m_128469_(KEPT);
        kept.m_128365_(DATA, d);
        p.getPersistentData().m_128365_(KEPT, kept);
        sync(p);
    }

    private static void sync(net.minecraft.world.entity.player.Player pl) {
        if (pl instanceof ServerPlayer p) {
            NinjaNet.eyeSlots(p, data(p));
        }
    }

    private static String key(int side) {
        return side == LEFT ? "L" : "R";
    }

    static ItemStack slot(CompoundTag d, int side) {
        return d.m_128441_(key(side)) ? ItemStack.m_41712_(d.m_128469_(key(side))) : ItemStack.f_41583_;
    }

    private static void setSlot(CompoundTag d, int side, ItemStack s) {
        if (s.m_41619_()) {
            d.m_128473_(key(side));
        } else {
            d.m_128365_(key(side), s.m_41739_(new CompoundTag()));
        }
    }

    /** Clans: empties every (not active) eye slot whose eye `bad` says no to; returns how many. The active eye is on the head (inventory). */
    static int removeFromSlots(ServerPlayer p, java.util.function.Predicate<ItemStack> bad) {
        CompoundTag d = data(p);
        int n = 0;
        for (int side : new int[] {LEFT, RIGHT}) {
            ItemStack s = slot(d, side);
            if (!s.m_41619_() && bad.test(s)) {
                setSlot(d, side, ItemStack.f_41583_);
                n++;
            }
        }
        if (n > 0) {
            save(p, d);
        }
        return n;
    }

    static int active(CompoundTag d) {
        return d.m_128451_("A");
    }

    static ItemStack kept(CompoundTag d) {
        return d.m_128441_("K") ? ItemStack.m_41712_(d.m_128469_("K")) : ItemStack.f_41583_;
    }

    private static void setKept(CompoundTag d, ItemStack s) {
        if (s.m_41619_()) {
            d.m_128473_("K");
        } else {
            d.m_128365_("K", s.m_41739_(new CompoundTag()));
        }
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!s.m_41619_()) {
            ItemHandlerHelper.giveItemToPlayer(p, s);
        }
    }

    // ---- the Eyes tab: put an eye from the inventory into a slot / take one out ----

    /** NinjaNet.EYE_SLOT: side * 1000 + inventory index = put that eye in; 3000 + side = take it out. */
    static void action(ServerPlayer p, int value) {
        if (value >= 3000) {
            takeOut(p, value - 3000);
        } else {
            put(p, value / 1000, value % 1000);
        }
    }

    private static void put(ServerPlayer p, int side, int index) {
        Inventory inv = p.m_150109_();
        if ((side != LEFT && side != RIGHT) || index < 0 || index >= inv.f_35974_.size() || !DojutsuWheel.isEye(inv.m_8020_(index))) {
            return;
        }
        CompoundTag d = data(p);
        if (active(d) == side) {
            close(p, d);
        }
        ItemStack eye = inv.m_8020_(index);
        inv.m_6836_(index, slot(d, side));   // the eye that was there (if any) takes its place
        setSlot(d, side, eye);
        d.m_128473_("M" + key(side));
        save(p, d);
        sound(p, 1.4F);
        LOG.info("{}: {} eye <- {}", p.m_7755_().getString(), key(side), eye.m_41786_().getString());
    }

    private static void takeOut(ServerPlayer p, int side) {
        if (side != LEFT && side != RIGHT) {
            return;
        }
        CompoundTag d = data(p);
        if (active(d) == side) {
            close(p, d);
        }
        ItemStack eye = slot(d, side);
        if (eye.m_41619_()) {
            return;
        }
        setSlot(d, side, ItemStack.f_41583_);
        missing(p, d, side);
        give(p, eye);
        save(p, d);
        sound(p, 0.7F);
        p.m_5661_(Component.m_237113_("You took out your " + (side == LEFT ? "left" : "right") + " eye").m_130940_(ChatFormatting.GRAY), true);
        LOG.info("{}: plucked own {} eye ({})", p.m_7755_().getString(), key(side), eye.m_41786_().getString());
    }

    private static void missing(ServerPlayer p, CompoundTag d, int side) {
        d.m_128356_("M" + key(side), p.m_9236_().m_46467_() + HEAL);
    }

    // ---- the wheel: Left / Right / Close Eyes ----

    /** NinjaNet.DOJUTSU -10 / -11: that slot's eye becomes the active one. */
    static void activate(ServerPlayer p, int side) {
        CompoundTag d = data(p);
        ItemStack eye = slot(d, side);
        if (eye.m_41619_() || active(d) == side) {
            return;
        }
        if (active(d) != NONE) {
            // The other eye goes back in its slot.
            setSlot(d, active(d), p.m_6844_(EquipmentSlot.HEAD));
        } else {
            ItemStack head = p.m_6844_(EquipmentSlot.HEAD);
            if (DojutsuWheel.isEye(head) || !kept(d).m_41619_()) {
                give(p, head);   // an eye worn the old way, or a second helmet: into the inventory
            } else {
                setKept(d, head);   // your helmet: kept for you while the eye is on
            }
        }
        p.m_8061_(EquipmentSlot.HEAD, eye);
        setSlot(d, side, ItemStack.f_41583_);
        d.m_128405_("A", side);
        d.m_128365_("AI", new CompoundTag());
        d.m_128469_("AI").m_128359_("id", String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(eye.m_41720_())));
        save(p, d);
        sound(p, 1.4F);
        LOG.info("{}: active eye {} ({}), kept helmet {}", p.m_7755_().getString(), key(side), eye.m_41786_().getString(),
                kept(d).m_41619_() ? "none" : kept(d).m_41786_().getString());
    }

    /** Close Eyes (or before anything that changes the head): the eye back in its slot, the helmet back on. True if one was active. */
    static boolean close(ServerPlayer p) {
        CompoundTag d = data(p);
        boolean was = close(p, d);
        if (was) {
            save(p, d);
            sound(p, 1.0F);
        }
        return was;
    }

    private static boolean close(ServerPlayer p, CompoundTag d) {
        int side = active(d);
        if (side == NONE) {
            return false;
        }
        setSlot(d, side, p.m_6844_(EquipmentSlot.HEAD));
        p.m_8061_(EquipmentSlot.HEAD, kept(d));
        setKept(d, ItemStack.f_41583_);
        d.m_128473_("A");
        d.m_128473_("AI");
        LOG.info("{}: eyes closed ({} eye back in its slot)", p.m_7755_().getString(), key(side));
        return true;
    }

    private static void sound(ServerPlayer p, float pitch) {
        p.m_9236_().m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11678_, SoundSource.PLAYERS, 0.6F, pitch);
    }

    // ---- pluck a downed enemy's eye ----

    /** NinjaCombat GRAB on a K.O.-downed player: take one of their eyes (the active one first). True if one was taken. */
    static boolean pluck(ServerPlayer by, LivingEntity target) {
        if (!(target instanceof ServerPlayer v) || !KO.downed(v)) {
            return false;
        }
        CompoundTag d = data(v);
        ItemStack eye;
        int side;
        if (active(d) != NONE) {
            side = active(d);
            eye = v.m_6844_(EquipmentSlot.HEAD);
            v.m_8061_(EquipmentSlot.HEAD, kept(d));
            setKept(d, ItemStack.f_41583_);
            d.m_128473_("A");
            d.m_128473_("AI");
        } else if (!slot(d, LEFT).m_41619_()) {
            side = LEFT;
            eye = slot(d, LEFT);
            setSlot(d, LEFT, ItemStack.f_41583_);
        } else if (!slot(d, RIGHT).m_41619_()) {
            side = RIGHT;
            eye = slot(d, RIGHT);
            setSlot(d, RIGHT, ItemStack.f_41583_);
        } else if (DojutsuWheel.isEye(v.m_6844_(EquipmentSlot.HEAD))) {
            side = RIGHT;   // worn the old way (no slots): call it the right one
            eye = v.m_6844_(EquipmentSlot.HEAD);
            v.m_8061_(EquipmentSlot.HEAD, ItemStack.f_41583_);
        } else {
            return false;
        }
        missing(v, d, side);
        save(v, d);
        give(by, eye);
        sound(by, 0.6F);
        by.m_5661_(Component.m_237113_("You plucked their " + eye.m_41786_().getString()).m_130940_(ChatFormatting.DARK_RED), true);
        v.m_5661_(Component.m_237113_("Your " + (side == LEFT ? "left" : "right") + " eye was plucked!").m_130940_(ChatFormatting.DARK_RED), true);
        LOG.info("{} plucked {}'s {} eye ({})", by.m_7755_().getString(), v.m_7755_().getString(), key(side), eye.m_41786_().getString());
        return true;
    }

    // ---- upkeep ----

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer p)
                || p.f_19797_ % 5 != 0) {
            return;
        }
        CompoundTag d = data(p);
        boolean dirty = false;
        if (active(d) != NONE) {
            ItemStack head = p.m_6844_(EquipmentSlot.HEAD);
            String id = String.valueOf(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(head.m_41720_()));
            if (head.m_41619_() || !id.equals(d.m_128469_("AI").m_128461_("id"))) {
                // You took the eye off your head yourself (it's wherever you put it): the slot is empty now and the
                // kept helmet comes back to you.
                LOG.info("{}: active {} eye left the head by hand; slot emptied, kept helmet returned", p.m_7755_().getString(), key(active(d)));
                give(p, kept(d));
                setKept(d, ItemStack.f_41583_);
                d.m_128473_("A");
                d.m_128473_("AI");
                dirty = true;
            }
        }
        long now = p.m_9236_().m_46467_();
        for (int side : new int[] {LEFT, RIGHT}) {
            String m = "M" + key(side);
            if (d.m_128441_(m) && now >= d.m_128454_(m)) {
                d.m_128473_(m);
                dirty = true;
                p.m_5661_(Component.m_237113_("Your " + (side == LEFT ? "left" : "right") + " eye socket has healed").m_130940_(ChatFormatting.GRAY), true);
            }
        }
        if (dirty) {
            save(p, d);
        }
        if (p.f_19797_ % 20 == 0) {
            keptAttributes(p, kept(d));
        }
    }

    /** The kept helmet's armor (and anything else it gives on the head), as our own modifiers. */
    private static void keptAttributes(ServerPlayer p, ItemStack helmet) {
        UUID who = p.m_20148_();
        String sig = helmet.m_41619_() ? "" : String.valueOf(helmet.m_41720_()) + helmet.m_41783_();
        if (sig.equals(KEPT_SIG.getOrDefault(who, ""))) {
            return;
        }
        for (Object[] o : KEPT_IDS.getOrDefault(who, List.of())) {
            AttributeInstance inst = p.m_21051_((Attribute) o[0]);
            if (inst != null) {
                inst.m_22120_((UUID) o[1]);
            }
        }
        List<Object[]> applied = new ArrayList<>();
        if (!helmet.m_41619_()) {
            Multimap<Attribute, AttributeModifier> mods = helmet.m_41638_(EquipmentSlot.HEAD);
            int i = 0;
            for (Map.Entry<Attribute, AttributeModifier> e : mods.entries()) {
                AttributeInstance inst = p.m_21051_(e.getKey());
                if (inst == null) {
                    continue;
                }
                UUID id = UUID.nameUUIDFromBytes(("ninjatools kept helmet " + i++).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                inst.m_22120_(id);
                inst.m_22118_(new AttributeModifier(id, "ninjatools kept helmet", e.getValue().m_22218_(), e.getValue().m_22217_()));
                applied.add(new Object[] {e.getKey(), id});
            }
        }
        KEPT_IDS.put(who, applied);
        KEPT_SIG.put(who, sig);
    }

    /** The kept helmet's Protection enchantments still count. */
    private static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        ItemStack helmet = kept(data(p));
        if (helmet.m_41619_()) {
            return;
        }
        int epf = EnchantmentHelper.m_44856_(List.of(helmet), event.getSource());
        if (epf > 0) {
            event.setAmount(CombatRules.m_19269_(event.getAmount(), (float) epf));
        }
    }

    /** A real death: the eye back in its slot (slots survive death), the kept helmet back on the head so it drops normally. */
    private static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            close(p);
        }
    }
}
