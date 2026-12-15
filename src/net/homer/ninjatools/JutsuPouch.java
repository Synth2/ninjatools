package net.homer.ninjatools;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The jutsu pouch (user 2026-11-12: "a secondary inventory where you put the releases ... instead it ends up in my own
 * inventory"): every jutsu item (JutsuBar.jutsuItem) lives here, out of the 36 inventory slots.
 * - Server: one list per player (by UUID, so it survives death/respawn and dimension changes), saved in the player's
 *   persistent data "ninjatools_pouch" on save/logout, loaded on first use. JutsuBar fills it, ticks its items and
 *   lends one to your hand for a cast (the slot stays as an EMPTY placeholder meanwhile, so indexes never shift).
 * - Client: CLIENT, synced by NinjaNet.Pouch (id 78).
 * - ShinobiCraft looks for its items in your inventory through ProcedureUtils; tools/patches/PouchLookupPatch makes
 *   those helpers fall back to the public sc* methods below, so learning from scrolls, combinations (Wood needs
 *   Earth + Water), ownership and the rest still find them here.
 */
public final class JutsuPouch {
    private static final Logger LOG = LogManager.getLogger("ninjatools/pouch");
    static final String KEY = "ninjatools_pouch";
    private static final Map<UUID, List<ItemStack>> SERVER = new HashMap<>();
    /** The local player's pouch, as last synced (client only). */
    static List<ItemStack> client = new ArrayList<>();
    static UUID clientOwner;

    private JutsuPouch() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(JutsuPouch::onSave);
    }

    /** The pouch of this player: the live server list, or the synced copy on the client. Never null. */
    static List<ItemStack> of(Player p) {
        if (p == null) {
            return Collections.emptyList();
        }
        if (p.m_9236_().f_46443_) {
            return p.m_20148_().equals(clientOwner) ? client : Collections.emptyList();
        }
        return SERVER.computeIfAbsent(p.m_20148_(), u -> load(p));
    }

    private static List<ItemStack> load(Player p) {
        List<ItemStack> out = new ArrayList<>();
        CompoundTag data = p.getPersistentData();
        if (data.m_128441_(KEY)) {
            ListTag list = data.m_128437_(KEY, 10);
            for (int i = 0; i < list.size(); i++) {
                ItemStack s = ItemStack.m_41712_(list.m_128728_(i));
                if (!s.m_41619_()) {
                    out.add(s);
                }
            }
            LOG.info("{}: pouch loaded, {} items", p.m_7755_().getString(), out.size());
        }
        return out;
    }

    static void save(Player p) {
        List<ItemStack> list = SERVER.get(p.m_20148_());
        if (list == null) {
            return;
        }
        ListTag tag = new ListTag();
        for (ItemStack s : list) {
            if (!s.m_41619_()) {
                tag.add(s.m_41739_(new CompoundTag()));
            }
        }
        p.getPersistentData().m_128365_(KEY, tag);
    }

    private static void onSave(PlayerEvent.SaveToFile event) {
        save(event.getEntity());
    }

    /** Logout (JutsuBar, after a lent jutsu came back): save and drop the in-memory list. */
    static void forget(Player p) {
        save(p);
        SERVER.remove(p.m_20148_());
    }

    static void sync(ServerPlayer p) {
        NinjaNet.sendPouch(p, of(p));
    }

    static void clientSync(UUID owner, List<ItemStack> stacks) {
        clientOwner = owner;
        client = stacks;
    }

    // ---- hooks for the patched ShinobiCraft ProcedureUtils (keep public static, signatures are in the patch) ----

    public static ItemStack scFindItem(Inventory inv, ItemStack like) {
        if (inv == null || like == null) {
            return null;
        }
        return scFindMain(inv.f_35978_, like.m_41720_());
    }

    public static ItemStack scFindMain(Player p, Item item) {
        for (ItemStack s : of(p)) {
            if (!s.m_41619_() && s.m_41720_() == item) {
                return s;
            }
        }
        return null;
    }

    public static ItemStack scFindMatching(Player p, ItemStack like) {
        for (ItemStack s : of(p)) {
            if (!s.m_41619_() && ItemStack.m_41728_(s, like)) {
                return s;
            }
        }
        return null;
    }

    public static ItemStack scFindExact(Player p, ItemStack like) {
        for (ItemStack s : of(p)) {
            if (!s.m_41619_() && s.m_41613_() == like.m_41613_() && s.m_41720_() == like.m_41720_()
                    && s.m_41782_() == like.m_41782_() && (!s.m_41782_() || s.m_41783_().equals(like.m_41783_()))) {
                return s;
            }
        }
        return null;
    }

    public static boolean scAnySubtype(Player p, Class<?> type) {
        for (ItemStack s : of(p)) {
            if (!s.m_41619_() && type.isAssignableFrom(s.m_41720_().getClass())) {
                return true;
            }
        }
        return false;
    }

    public static void scAddSubtype(Player p, Class<?> type, List<ItemStack> out) {
        for (ItemStack s : of(p)) {
            if (!s.m_41619_() && type.isAssignableFrom(s.m_41720_().getClass()) && !out.contains(s)) {
                out.add(s);
            }
        }
    }
}
