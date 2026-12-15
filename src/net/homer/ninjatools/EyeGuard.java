package net.homer.ninjatools;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.item.ItemSharingan;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * ShinobiCraft's Eternal Mangekyo (and so Madara's EMS and Sasuke's Rinnegan, which are one) eats every other Sharingan
 * its owner carries, once a second as the inventory ticks - Itachi's and Shisui's Mangekyo too, gone the moment they're
 * given. Ninjatools' own eyes (ninjatools:* Sharingans) are counted before each player's tick and any it took is put
 * back after, on both sides so nothing flickers.
 *
 * SRG names: m_150109_ getInventory, m_6643_ getContainerSize, m_8020_ getItem, m_41720_ getItem, m_41613_ getCount,
 * m_41764_ setCount.
 */
final class EyeGuard {
    private record Kept(ItemStack stack, int count) {
    }

    private static final Map<Player, List<Kept>> KEPT = new WeakHashMap<>();

    private EyeGuard() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EyeGuard::onPlayerTick);
    }

    private static boolean ours(ItemStack s) {
        if (!(s.m_41720_() instanceof ItemSharingan.Base)) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.m_41720_());
        return id != null && id.m_135827_().equals("ninjatools");
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        Player p = event.player;
        if (event.phase == TickEvent.Phase.START) {
            List<Kept> kept = null;
            Inventory inv = p.m_150109_();
            for (int i = 0; i < inv.m_6643_(); i++) {
                ItemStack s = inv.m_8020_(i);
                if (ours(s)) {
                    if (kept == null) {
                        kept = new ArrayList<>();
                    }
                    kept.add(new Kept(s, s.m_41613_()));
                }
            }
            if (kept != null) {
                KEPT.put(p, kept);
            } else {
                KEPT.remove(p);
            }
            return;
        }
        List<Kept> kept = KEPT.remove(p);
        if (kept != null) {
            for (Kept k : kept) {
                if (k.stack().m_41613_() < k.count()) {
                    k.stack().m_41764_(k.count());
                }
            }
        }
    }
}
