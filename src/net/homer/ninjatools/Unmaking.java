package net.homer.ninjatools;

import com.google.common.collect.ImmutableList;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.narutomod.item.ItemInton;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemYoton;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * UNMAKING (the user's own non-canon Yin-Yang Release jutsu, 2026-11-19; needs Yin + Yang Release like the Erasure).
 * It's a real ShinobiCraft jutsu: added at load to BOTH the Yin Release and the Yang Release items' own jutsu lists
 * (their private jutsuList / defaultCooldownMap / jutsuXpMap, by reflection), so it shows in ShinobiCraft's normal
 * Cycle list ("Yin-Yang Release: Unmaking") and is cast like any jutsu: hold the release, click. It's unlocked on
 * your release items only while you carry both (checked every second), with its mastery filled (no grinding).
 *
 * A palm strike on whoever is in reach UNMAKES what they hold in their main hand (weapon, a release, anything): it
 * crumbles into black and white specks and is GONE for GONE ticks, then reforms - back in that slot if it's free,
 * else into the inventory, else dropped at their feet. COOLDOWN 30 s (user's pick), per caster. Never loses or
 * duplicates the item: it's also written into the victim's data (KEY, a list) the moment it's taken, given back on
 * death (before the drops), logout and server stop, and restored on login if the server went down mid-way.
 * Logged as "[ninjatools/unmaking]".
 *
 * SRG names: m_21205_ getMainHandItem, m_8061_ setItemSlot, m_6844_ getItemBySlot, m_150109_ getInventory, f_35977_
 * selected, m_8020_ getItem, m_6836_ setItem, m_36054_ Inventory.add, m_6643_ getContainerSize, m_41777_ copy,
 * m_41619_ isEmpty, m_41720_ getItem, m_41786_ getHoverName, m_41739_ save, m_41712_ ItemStack.of, m_128365_ put,
 * m_128469_ getCompound, m_128441_ contains, m_128473_ remove, m_128437_ getList, m_128728_ ListTag.getCompound,
 * m_128356_ putLong, m_128454_ getLong, m_128405_ putInt, m_128451_ getInt, m_20148_ getUUID, m_7967_ addFreshEntity,
 * m_32010_ setPickUpDelay, m_20185_/m_20186_/m_20189_ getX/Y/Z, m_6117_ isUsingItem, m_5810_ stopUsingItem.
 */
final class Unmaking {
    private static final Logger LOG = LogManager.getLogger("ninjatools/unmaking");
    static final long COOLDOWN = 600L;
    static final long GONE = 200L;
    private static final double REACH = 4.0D;
    private static final double CHAKRA = 100.0D;
    private static final String KEY = "ninjatools_unmade";
    private static final String NAME = "jutsu.ninjatools.unmaking";
    /** Where it came from. */
    private static final int HAND = 0, MOB_HAND = 2;

    private static final class Taken {
        final LivingEntity victim;
        final ItemStack stack;
        final int from;
        final int slot;
        final long back;
        final long uid;

        Taken(LivingEntity victim, ItemStack stack, int from, int slot, long back, long uid) {
            this.victim = victim;
            this.stack = stack;
            this.from = from;
            this.slot = slot;
            this.back = back;
            this.uid = uid;
        }
    }

    /** Our jutsu on each release item (Yin, Yang). */
    private static final Map<Item, ItemJutsu.JutsuEnum> JUTSU = new HashMap<>();
    private static final List<Taken> TAKEN = new ArrayList<>();
    private static final Map<UUID, Long> READY_AT = new HashMap<>();
    private static long nextUid = System.nanoTime();

    private Unmaking() {
    }

    static void init() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLCommonSetupEvent e) -> e.enqueueWork(Unmaking::inject));
        MinecraftForge.EVENT_BUS.addListener(Unmaking::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Unmaking::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDeathEvent.class, Unmaking::onDeath);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                giveBackAll(p, "logout");
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                restoreSaved(p);
            }
        });
        // A respawn or the End exit makes a new player: carry the "still unmade" record over, so a crash before the
        // item reforms can still give it back at the next login (4.305.1).
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.Clone e) -> {
            CompoundTag old = e.getOriginal().getPersistentData();
            if (old.m_128441_(KEY)) {
                e.getEntity().getPersistentData().m_128365_(KEY, old.m_128437_(KEY, Tag.f_178203_).m_6426_());
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            for (Taken t : new ArrayList<>(TAKEN)) {
                giveBack(t, "server stopping");
            }
            TAKEN.clear();
            // Game times are per world: a cooldown from another world means nothing here (4.305.1).
            READY_AT.clear();
        });
        // A mob that was unloaded (or changed dimension) mid-Unmaking keeps the item in its own data: back in its hand
        // when it comes back (4.305.1).
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.EntityJoinLevelEvent e) -> {
            if (!e.getLevel().m_5776_() && e.getEntity() instanceof LivingEntity mob && !(mob instanceof ServerPlayer)
                    && mob.getPersistentData().m_128441_(KEY)) {
                restoreMob(mob);
            }
        });
    }

    // ---- the jutsu, in ShinobiCraft's own lists ----

    private static final class Callback implements ItemJutsu.IJutsuCallback {
        @Override
        public boolean createJutsu(ItemStack stack, LivingEntity entity, float power) {
            return entity instanceof ServerPlayer p && use(p, stack);
        }

        @Override
        public float getBasePower() {
            return 1.0F;
        }

        @Override
        public float getMaxPower() {
            return 1.0F;
        }

        @Override
        public boolean canBeCopied() {
            return false;
        }
    }

    /** Appends Unmaking to the Yin and Yang Release items' jutsu lists (both sides, at common setup). */
    private static void inject() {
        for (Item item : new Item[] {ItemInton.block(), ItemYoton.block()}) {
            if (!(item instanceof ItemJutsu.Base base) || JUTSU.containsKey(item)) {
                continue;
            }
            try {
                Field listF = ItemJutsu.Base.class.getDeclaredField("jutsuList");
                Field cdF = ItemJutsu.Base.class.getDeclaredField("defaultCooldownMap");
                Field xpF = ItemJutsu.Base.class.getDeclaredField("jutsuXpMap");
                listF.setAccessible(true);
                cdF.setAccessible(true);
                xpF.setAccessible(true);
                @SuppressWarnings("unchecked")
                ImmutableList<ItemJutsu.JutsuEnum> list = (ImmutableList<ItemJutsu.JutsuEnum>) listF.get(base);
                long[] cd = (long[]) cdF.get(base);
                int[] xp = (int[]) xpF.get(base);
                int index = list.size();
                ItemJutsu.JutsuEnum je = new ItemJutsu.JutsuEnum(index, NAME, 'S', 1, CHAKRA, new Callback());
                je.basePower = 1.0F;
                je.powerUpDelay = 0.0F;
                Method setType = ItemJutsu.JutsuEnum.class.getDeclaredMethod("setType", ItemJutsu.JutsuEnum.Type.class);
                setType.setAccessible(true);
                setType.invoke(je, list.get(0).getType());
                long[] cd2 = java.util.Arrays.copyOf(cd, index + 1);
                cd2[index] = -1L;   // locked until you carry both releases
                int[] xp2 = java.util.Arrays.copyOf(xp, index + 1);
                cdF.set(base, cd2);
                xpF.set(base, xp2);
                listF.set(base, ImmutableList.<ItemJutsu.JutsuEnum>builder().addAll(list).add(je).build());
                JUTSU.put(item, je);
                LOG.info("added Unmaking to {} as jutsu #{}", item, index);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                LOG.error("could not add Unmaking to {}", item, ex);
            }
        }
    }

    /** Every second: unlocked on your Yin/Yang Release items only while you carry both (mastery filled). */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || JUTSU.isEmpty()
                || !(event.player instanceof ServerPlayer p) || p.f_19797_ % 20 != 0) {
            return;
        }
        boolean want = YinYangErasure.available(p);
        Inventory inv = p.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack s = inv.m_8020_(i);
            ItemJutsu.JutsuEnum je = s.m_41619_() ? null : JUTSU.get(s.m_41720_());
            if (je == null || !(s.m_41720_() instanceof ItemJutsu.Base b)) {
                continue;
            }
            if (b.isJutsuEnabled(s, je) != want) {
                b.enableJutsu(s, je, want);
                LOG.info("{}: Unmaking {} on {}", p.m_7755_().getString(), want ? "unlocked" : "locked", s.m_41786_().getString());
            }
            if (want && b.getJutsuXp(s, je) < b.getRequiredXp(s, je)) {
                b.addJutsuXp(s, je, b.getRequiredXp(s, je));
            }
        }
    }

    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p.m_20148_());
    }

    /** Cast (ShinobiCraft calls it on release). True = it unmade something (chakra spent, cooldown starts). */
    static boolean use(ServerPlayer p, ItemStack release) {
        if (!YinYangErasure.available(p)) {
            p.m_5661_(Component.m_237113_("Unmaking needs Yin Release and Yang Release").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p.m_20148_());
        if (ready != null && ready > now) {
            p.m_5661_(Component.m_237113_("Unmaking: " + (ready - now + 19L) / 20L + "s").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        LivingEntity target = NinjaCombat.findTarget(p, NinjaCombat.reach(p, REACH));
        NinjaCombat.animate(p, "ninjatools:palm_strike_right", 1.2F);
        if (target == null) {
            p.m_5661_(Component.m_237113_("Unmaking: no one in reach").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        NinjaCombat.scSound(level, target.m_20182_(), "hand_press", SoundEvents.f_12316_, 1.2F, 0.7F);
        Taken t = take(target, now);
        if (t == null) {
            p.m_5661_(Component.m_237113_("Unmaking: their hands are empty").m_130940_(ChatFormatting.GRAY), true);
            LOG.info("{} -> {}: nothing to unmake", p.m_7755_().getString(), target.m_7755_().getString());
            return false;
        }
        // Tracked before the hit: if the hit kills, onDeath gives it back before the death drops (4.305.1: it was lost).
        TAKEN.add(t);
        target.f_19802_ = 0;
        target.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(target, 4.0F));
        NinjaCombat.freeze(target, 4, null);
        READY_AT.put(p.m_20148_(), now + COOLDOWN);
        ItemJutsu.JutsuEnum je = JUTSU.get(release.m_41720_());
        if (je != null && release.m_41720_() instanceof ItemJutsu.Base b) {
            b.setJutsuCooldown(release, je, COOLDOWN);
        }
        Cooldowns.start(p, "Unmaking", COOLDOWN);
        Vec3 hand = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.55D, 0.0D);
        NinjaNet.yinYangErase(level, YinYangClient.UNMAKE, hand, 96.0D);
        NinjaCombat.scSound(level, hand, "hiding_in_ash", SoundEvents.f_12331_, 1.2F, 1.2F);
        String name = t.stack.m_41786_().getString();
        p.m_5661_(Component.m_237113_("Unmade their " + name + " (" + GONE / 20L + "s)").m_130944_(ChatFormatting.WHITE, ChatFormatting.ITALIC), true);
        if (target instanceof ServerPlayer v) {
            v.m_5661_(Component.m_237113_("Your " + name + " was unmade...").m_130944_(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
        }
        LOG.info("{} unmade {}'s {} ({} slot {})", p.m_7755_().getString(), target.m_7755_().getString(), name,
                t.from == HAND ? "hand" : "mob hand", t.slot);
        return true;
    }

    /** Takes the main-hand item out of the world (and records it in the victim's data); null if the hand is empty. */
    private static Taken take(LivingEntity e, long now) {
        if (e instanceof ServerPlayer v) {
            Inventory inv = v.m_150109_();
            int sel = inv.f_35977_;
            ItemStack held = inv.m_8020_(sel);
            if (held.m_41619_()) {
                return null;
            }
            if (v.m_6117_()) {
                v.m_5810_();   // stop charging (no release: nothing fires)
            }
            inv.m_6836_(sel, ItemStack.f_41583_);
            Taken t = new Taken(v, held, HAND, sel, now + GONE, nextUid++);
            writeSaved(v, t);
            return t;
        }
        ItemStack held = e.m_6844_(EquipmentSlot.MAINHAND);
        if (held.m_41619_()) {
            return null;
        }
        e.m_8061_(EquipmentSlot.MAINHAND, ItemStack.f_41583_);
        Taken t = new Taken(e, held, MOB_HAND, 0, now + GONE, nextUid++);
        writeSaved(e, t);
        return t;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TAKEN.isEmpty()) {
            return;
        }
        for (Iterator<Taken> it = TAKEN.iterator(); it.hasNext(); ) {
            Taken t = it.next();
            if (t.victim.m_213877_() && !(t.victim instanceof ServerPlayer)) {
                it.remove();
                net.minecraft.world.entity.Entity.RemovalReason why = t.victim.m_146911_();
                if (why == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK
                        || why == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER
                        || why == net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION) {
                    // Saved with the item in its data (restoreMob puts it back when it loads again).
                    LOG.info("{} left with its {} still unmade ({}): back when it loads", t.victim.m_7755_().getString(),
                            t.stack.m_41786_().getString(), why);
                } else {
                    giveBack(t, "removed");
                }
            } else if (t.victim.m_9236_().m_46467_() >= t.back) {
                it.remove();
                giveBack(t, "time up");
            }
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        for (Iterator<Taken> it = TAKEN.iterator(); it.hasNext(); ) {
            Taken t = it.next();
            if (same(t.victim, event.getEntity())) {
                it.remove();
                giveBack(t, "died");
            }
        }
    }

    private static void giveBackAll(ServerPlayer p, String why) {
        for (Iterator<Taken> it = TAKEN.iterator(); it.hasNext(); ) {
            Taken t = it.next();
            if (same(t.victim, p)) {
                it.remove();
                giveBack(t, why);
            }
        }
    }

    /** The same player even across a respawn or the End exit (new entity, same UUID); any other entity by identity. */
    private static boolean same(LivingEntity a, net.minecraft.world.entity.Entity b) {
        return a == b || a instanceof ServerPlayer && b instanceof ServerPlayer && a.m_20148_().equals(b.m_20148_());
    }

    /** Back where it was if that's free, else into the inventory, else dropped at their feet. */
    private static void giveBack(Taken t, String why) {
        LivingEntity e = t.victim;
        ItemStack s = t.stack;
        boolean placed = false;
        if (e instanceof ServerPlayer old) {
            // The player as they are now (a respawn or the End exit makes a new ServerPlayer; 4.305.1).
            ServerPlayer now = old.m_20194_() == null ? null : old.m_20194_().m_6846_().m_11259_(old.m_20148_());
            if (now == null) {
                // Offline: it stays in their saved data, restoreSaved gives it back when they log in.
                LOG.info("{}'s {} kept for their next login ({})", old.m_7755_().getString(), s.m_41786_().getString(), why);
                return;
            }
            e = now;
        }
        if (e instanceof ServerPlayer v) {
            Inventory inv = v.m_150109_();
            if (t.slot >= 0 && t.slot < inv.m_6643_() && inv.m_8020_(t.slot).m_41619_()) {
                inv.m_6836_(t.slot, s);
                placed = true;
            } else {
                // add() is true even when only part fits and leaves the rest in s: placed only if all of it went in,
                // the rest is dropped below (4.305.1).
                inv.m_36054_(s);
                placed = s.m_41619_();
            }
            clearSaved(v, t.uid);
        } else if (t.from == MOB_HAND && e.m_6084_() && e.m_6844_(EquipmentSlot.MAINHAND).m_41619_()) {
            e.m_8061_(EquipmentSlot.MAINHAND, s);
            placed = true;
        }
        if (!(e instanceof ServerPlayer)) {
            clearSaved(e, t.uid);
        }
        if (!placed && !s.m_41619_()) {
            ItemEntity drop = new ItemEntity(e.m_9236_(), e.m_20185_(), e.m_20186_() + 0.5D, e.m_20189_(), s.m_41777_());
            drop.m_32010_(10);
            // Not a jutsu's terrain drop: the block-drop cleaner must leave it (a block item was deleted; 4.305.1).
            NinjaTools.keepItem(drop);
            e.m_9236_().m_7967_(drop);
        }
        if (e.m_9236_() instanceof ServerLevel level && e.m_6084_()) {
            NinjaNet.yinYangErase(level, YinYangClient.UNMAKE, e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.55D, 0.0D), 96.0D);
        }
        if (e instanceof ServerPlayer v && e.m_6084_()) {
            v.m_5661_(Component.m_237113_("Your " + s.m_41786_().getString() + " reformed").m_130940_(ChatFormatting.GRAY), true);
        }
        LOG.info("gave back {}'s {} ({}, {})", e.m_7755_().getString(), s.m_41786_().getString(), why, placed ? "placed" : "dropped");
    }

    // ---- crash safety: what's taken from a player is also in their own saved data until it's back ----

    private static ListTag saved(LivingEntity v) {
        return v.getPersistentData().m_128437_(KEY, Tag.f_178203_);
    }

    private static void writeSaved(LivingEntity v, Taken t) {
        ListTag list = saved(v);
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("item", t.stack.m_41739_(new CompoundTag()));
        tag.m_128405_("slot", t.slot);
        tag.m_128356_("uid", t.uid);
        list.add(tag);
        v.getPersistentData().m_128365_(KEY, list);
    }

    private static void clearSaved(LivingEntity v, long uid) {
        ListTag list = saved(v);
        list.removeIf(x -> x instanceof CompoundTag c && c.m_128454_("uid") == uid);
        if (list.isEmpty()) {
            v.getPersistentData().m_128473_(KEY);
        } else {
            v.getPersistentData().m_128365_(KEY, list);
        }
    }

    /**
     * A mob loaded (after its chunk unloaded or a crash) or arrived from another dimension (its copy joins before the
     * original is removed) with items still unmade in its data: each one back now, first into its hand, the rest
     * dropped. A matching live entry (the original's, mid-dimension change) is taken over so it can't come back twice.
     */
    private static void restoreMob(LivingEntity mob) {
        List<CompoundTag> list = new ArrayList<>();
        for (Tag x : saved(mob)) {
            if (x instanceof CompoundTag c) {
                list.add(c);
            }
        }
        for (CompoundTag tag : list) {
            long uid = tag.m_128454_("uid");
            TAKEN.removeIf(t -> t.uid == uid);
            ItemStack s = ItemStack.m_41712_(tag.m_128469_("item"));
            if (s.m_41619_()) {
                clearSaved(mob, uid);
                continue;
            }
            giveBack(new Taken(mob, s, MOB_HAND, 0, 0L, uid), "restored on load");
        }
    }

    /** Logged in with items still recorded as taken (the server went down mid-Unmaking): give them back now. */
    private static void restoreSaved(ServerPlayer v) {
        if (!v.getPersistentData().m_128441_(KEY)) {
            return;
        }
        // A copy: giveBack -> clearSaved removes from the saved list while we go through it (it skipped every other one).
        List<CompoundTag> list = new ArrayList<>();
        for (Tag x : saved(v)) {
            if (x instanceof CompoundTag c) {
                list.add(c);
            }
        }
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.get(i);
            long uid = tag.m_128454_("uid");
            boolean live = false;
            for (Taken t : TAKEN) {
                live |= t.uid == uid;
            }
            ItemStack s = ItemStack.m_41712_(tag.m_128469_("item"));
            if (!live && !s.m_41619_()) {
                giveBack(new Taken(v, s, HAND, tag.m_128451_("slot"), 0L, uid), "restored on login");
            }
        }
        v.getPersistentData().m_128473_(KEY);
    }
}
