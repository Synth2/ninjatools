package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.LogicalSide;
import net.narutomod.item.ItemAdamantineNyoi;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemSixPathSenjutsu;
import net.narutomod.item.ItemTaijutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The jutsu bar, server side (user 2026-11-12: "whenever i wanna do taijutsu, my elements get in the way", then "a
 * secondary inventory where you put the releases"): jutsu items (every ShinobiCraft ItemJutsu.Base except the Taijutsu
 * item and the Nyoi staff) live in the JutsuPouch, out of your inventory.
 * - Every 5 ticks a jutsu item found in your inventory (new from a scroll, picked up...) moves into the pouch.
 * - Every tick the pouch items get their inventory tick (ShinobiCraft keeps mastery, cooldowns, unlocks in it).
 * - CAST index: that pouch item goes into your (empty) selected hotbar slot, its pouch place kept EMPTY; the client
 *   uses it like a held right click; CAST -1 puts it back. CYCLE index: its next jutsu. ACTIVE index: the release the
 *   client has picked; Six Path Senjutsu keeps its truth-seeking balls up while it is the active one (ShinobiCraft
 *   only does that while the item is in a hand).
 * - Changes are synced to the client (NinjaNet.Pouch) when the pouch contents change.
 * Logged as "[ninjatools/jutsubar]".
 *
 * SRG names: m_150109_ getInventory, f_35977_ selected, m_8020_ getItem, m_6836_ setItem, m_6117_ isUsingItem,
 * m_5810_ releaseUsingItem, m_41666_ inventoryTick, m_41777_ copy.
 */
final class JutsuBar {
    private static final Logger LOG = LogManager.getLogger("ninjatools/jutsubar");
    /** A cast left open this long (lost packet) is closed anyway. */
    private static final int STALE = 400;

    private record Cast(int index, int hotbar, Item item, long at) {
    }

    private static final Map<ServerPlayer, Cast> CASTS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> ACTIVE = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> SIGNATURE = new WeakHashMap<>();
    private static Method sentryDuty;
    /** Players with the Jutsu Pouch inventory open (its items are in the open container meanwhile). */
    private static final Map<ServerPlayer, Boolean> OPEN = new WeakHashMap<>();

    private JutsuBar() {
    }

    static void init() {
        JutsuPouch.init();
        MinecraftForge.EVENT_BUS.addListener(JutsuBar::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(JutsuBar::onLogout);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDeathEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                end(p);   // a lent jutsu goes back before anything can drop it
            }
        });
        try {
            sentryDuty = ItemSixPathSenjutsu.RangedItem.class.getDeclaredMethod("sentryDuty", ItemStack.class, LivingEntity.class);
            sentryDuty.setAccessible(true);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.warn("Six Path sentryDuty not found: {}", ex.toString());
        }
    }

    /** Goes in the pouch. Client and server. */
    static boolean jutsuItem(ItemStack s) {
        Item i = s.m_41720_();
        return i instanceof ItemJutsu.Base && !(i instanceof ItemTaijutsu.RangedItem) && !(i instanceof ItemAdamantineNyoi.RangedItem);
    }

    /** CAST: index >= 0 lends that pouch item to your hand, index < 0 takes it back. */
    static void cast(ServerPlayer p, int index) {
        if (index < 0) {
            end(p);
            return;
        }
        List<ItemStack> pouch = JutsuPouch.of(p);
        Inventory inv = p.m_150109_();
        int hotbar = inv.f_35977_;
        if (CASTS.containsKey(p) || index >= pouch.size() || !jutsuItem(pouch.get(index)) || !inv.m_8020_(hotbar).m_41619_()) {
            return;
        }
        ItemStack jutsu = pouch.get(index);
        pouch.set(index, ItemStack.f_41583_);
        inv.m_6836_(hotbar, jutsu);
        CASTS.put(p, new Cast(index, hotbar, jutsu.m_41720_(), p.m_9236_().m_46467_()));
        ACTIVE.put(p, index);
    }

    private static void end(ServerPlayer p) {
        Cast c = CASTS.remove(p);
        if (c == null) {
            return;
        }
        Inventory inv = p.m_150109_();
        if (p.m_6117_()) {
            p.m_5810_();
        }
        int at = inv.m_8020_(c.hotbar()).m_41720_() == c.item() ? c.hotbar() : -1;
        for (int i = 0; at < 0 && i < 36; i++) {
            if (inv.m_8020_(i).m_41720_() == c.item()) {
                at = i;   // you scrolled away mid-cast: find it
            }
        }
        if (at < 0) {
            return;   // gone (used up / stashed by ShinobiCraft): the empty place is cleaned up by the tick
        }
        ItemStack jutsu = inv.m_8020_(at);
        inv.m_6836_(at, ItemStack.f_41583_);
        List<ItemStack> pouch = JutsuPouch.of(p);
        if (c.index() < pouch.size() && pouch.get(c.index()).m_41619_()) {
            pouch.set(c.index(), jutsu);
        } else {
            pouch.add(jutsu);
        }
    }

    /** CYCLE: the next jutsu of that release. */
    static void cycle(ServerPlayer p, int index) {
        List<ItemStack> pouch = JutsuPouch.of(p);
        Cast c = CASTS.get(p);
        ItemStack s = c != null && c.index() == index ? p.m_150109_().m_8020_(c.hotbar())
                : index >= 0 && index < pouch.size() ? pouch.get(index) : ItemStack.f_41583_;
        if (jutsuItem(s)) {
            ItemJutsu.Base.switchNextJutsu(s, p);
            ItemJutsu.JutsuEnum j = ((ItemJutsu.Base) s.m_41720_()).getCurrentJutsu(s);
            if (j != null) {
                p.m_5661_(Component.m_237113_(j.getName()).m_130940_(ChatFormatting.YELLOW), true);
            }
        }
    }

    static void active(ServerPlayer p, int index) {
        ACTIVE.put(p, index);
    }

    /**
     * The Jutsu Pouch inventory (user 2026-11-12: "a secondary inventory where you put the releases"): a chest-style
     * screen holding your pouch; drag releases in and out yourself. On close, what is in it becomes the pouch;
     * anything that is not a jutsu item goes back to your inventory.
     */
    static void openPouch(ServerPlayer p) {
        if (OPEN.containsKey(p)) {
            return;
        }
        end(p);
        List<ItemStack> pouch = JutsuPouch.of(p);
        pouch.removeIf(ItemStack::m_41619_);
        int size = pouch.size() > 27 ? 54 : 27;
        net.minecraft.world.SimpleContainer box = new net.minecraft.world.SimpleContainer(size) {
            @Override
            public void m_5785_(Player who) {
                super.m_5785_(who);
                closePouch(p, this);
            }
        };
        for (int i = 0; i < size && i < pouch.size(); i++) {
            box.m_6836_(i, pouch.get(i));
        }
        List<ItemStack> overflow = new java.util.ArrayList<>(pouch.subList(Math.min(size, pouch.size()), pouch.size()));
        pouch.clear();
        pouch.addAll(overflow);
        OPEN.put(p, Boolean.TRUE);
        p.m_5893_(new net.minecraft.world.SimpleMenuProvider((id, inv, who) -> size == 54
                ? net.minecraft.world.inventory.ChestMenu.m_39246_(id, inv, box)
                : net.minecraft.world.inventory.ChestMenu.m_39237_(id, inv, box), Component.m_237113_("Jutsu Pouch")));
        LOG.info("{}: pouch opened ({} slots)", p.m_7755_().getString(), size);
    }

    private static void closePouch(ServerPlayer p, net.minecraft.world.SimpleContainer box) {
        if (OPEN.remove(p) == null) {
            return;
        }
        List<ItemStack> pouch = JutsuPouch.of(p);
        List<ItemStack> kept = new java.util.ArrayList<>();
        for (int i = 0; i < box.m_6643_(); i++) {
            ItemStack s = box.m_8020_(i);
            if (jutsuItem(s)) {
                kept.add(s);
            } else if (!s.m_41619_()) {
                p.m_150109_().m_150079_(s);   // not a jutsu item: back to your inventory
            }
            box.m_6836_(i, ItemStack.f_41583_);
        }
        kept.addAll(pouch);
        pouch.clear();
        pouch.addAll(kept);
        SIGNATURE.remove(p);
        LOG.info("{}: pouch closed, {} items", p.m_7755_().getString(), pouch.size());
    }

    static boolean casting(Player p) {
        return p instanceof ServerPlayer sp && CASTS.containsKey(sp);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer p)) {
            return;
        }
        if (OPEN.containsKey(p)) {
            return;   // its items are in the open Jutsu Pouch screen
        }
        // ROLLBACK 2026-11-12 (user: "remove all this shit back to how it was"): the pouch is retired. Anything still in
        // it goes back into your inventory (dropped at your feet only if the inventory is full), then nothing else runs.
        if (CASTS.containsKey(p)) {
            end(p);
        }
        List<ItemStack> back = JutsuPouch.of(p);
        if (!back.isEmpty()) {
            for (ItemStack s : new java.util.ArrayList<>(back)) {
                if (!s.m_41619_()) {
                    p.m_150109_().m_150079_(s);
                    LOG.info("{}: {} back from the pouch to the inventory", p.m_7755_().getString(), s.m_41786_().getString());
                }
            }
            back.clear();
            JutsuPouch.save(p);
        }
        if (back.isEmpty()) {
            return;
        }
        List<ItemStack> pouch = JutsuPouch.of(p);
        Cast c = CASTS.get(p);
        if (c != null && (!p.m_6084_() || p.m_9236_().m_46467_() - c.at() > STALE)) {
            end(p);
            c = null;
        }
        // ShinobiCraft's own per-item upkeep, as if they were still in the inventory.
        for (int i = 0; i < pouch.size(); i++) {
            ItemStack s = pouch.get(i);
            if (!s.m_41619_()) {
                s.m_41666_(p.m_9236_(), p, -1, false);
            }
        }
        // Six Path Senjutsu: its balls float only while it is "held"; the active release counts as held.
        Integer act = ACTIVE.get(p);
        if (c == null && act != null && act >= 0 && act < pouch.size()
                && pouch.get(act).m_41720_() instanceof ItemSixPathSenjutsu.RangedItem six) {
            try {
                six.updateTSB(pouch.get(act), p);
                if (sentryDuty != null) {
                    sentryDuty.invoke(six, pouch.get(act), p);
                }
            } catch (ReflectiveOperationException | RuntimeException ex) {
                LOG.warn("Six Path upkeep failed: {}", ex.toString());
                sentryDuty = null;
            }
        }
        if (c == null) {
            pouch.removeIf(ItemStack::m_41619_);   // (no auto-move any more: you put releases in the pouch yourself)
        }
        if (p.f_19797_ % 4 == 0) {
            int sig = signature(pouch);
            Integer old = SIGNATURE.get(p);
            if (old == null || old != sig) {
                SIGNATURE.put(p, sig);
                JutsuPouch.sync(p);
            }
        }
    }

    private static int signature(List<ItemStack> pouch) {
        int h = pouch.size();
        for (ItemStack s : pouch) {
            h = h * 31 + System.identityHashCode(s.m_41720_());
            h = h * 31 + (s.m_41782_() ? s.m_41783_().hashCode() : 0);
            h = h * 31 + s.m_41613_();
        }
        return h;
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            end(p);
            JutsuPouch.forget(p);
        }
    }
}
