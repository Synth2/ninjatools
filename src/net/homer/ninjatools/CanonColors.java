package net.homer.ninjatools;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.item.ItemMangekyoSharingan;
import net.narutomod.item.ItemMangekyoSharinganEternal;
import net.narutomod.item.ItemMangekyoSharinganObito;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Canon Susanoo colours. ShinobiCraft gives each Sharingan a random colour (its "color" tag, set when the eye gets its
 * owner) and a Susanoo takes the colour of the eye worn when it's summoned. The eye you wear is given its owner's canon
 * colour once (DONE marks it, so ShinobiCraft's susanooColor command can still change it afterwards): Itachi red-orange, Sasuke purple (SC's own Mangekyo and Eternal Mangekyo are Sasuke's
 * patterns, and Sasuke's Rinnegan), Madara blue, Shisui green, Obito's Kamui eye Kakashi's light blue. Logged as
 * "[ninjatools/colors]" when it changes one.
 *
 * SRG names: m_6844_ getItemBySlot, m_41720_ getItem, m_41784_ getOrCreateTag, m_128471_ getBoolean, m_128379_ putBoolean,
 * m_128405_ putInt,
 * f_19797_ tickCount, m_9236_ level, f_46443_ isClientSide.
 */
final class CanonColors {
    static final int ITACHI = 0xFF4A1C;
    static final int SASUKE = 0x8E3BFF;
    static final int MADARA = 0x2E5BFF;
    static final int SHISUI = 0x29D16A;
    static final int KAKASHI = 0x4FD8FF;
    /** ShinobiCraft marks a colour as set with this bit (ItemSharingan.Base.setColor). */
    private static final int SET = 0x20000000;
    private static final String DONE = "ninjatools_canon_color";
    private static final Logger LOG = LogManager.getLogger("ninjatools/colors");

    private CanonColors() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(CanonColors::canonWeapons);
        MinecraftForge.EVENT_BUS.addListener(CanonColors::onPlayerTick);
    }

    /** The canon colour for this eye, or -1 if it has none. */
    static int of(Item item) {
        if (item instanceof ItachiMangekyo) {
            return ITACHI;
        }
        if (item instanceof ShisuiMangekyo) {
            return SHISUI;
        }
        if (item instanceof MadaraEMS || item instanceof MadaraRinnegan) {
            return MADARA;
        }
        if (item instanceof SasukeRinnegan || item == ItemMangekyoSharingan.helmet() || item == ItemMangekyoSharinganEternal.helmet()) {
            return SASUKE;
        }
        if (item == ItemMangekyoSharinganObito.helmet()) {
            return KAKASHI;
        }
        return -1;
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        Player p = event.player;
        if (event.phase != TickEvent.Phase.END || p.m_9236_().f_46443_ || p.f_19797_ % 5 != 0) {
            return;
        }
        ItemStack eye = p.m_6844_(EquipmentSlot.HEAD);
        int rgb = of(eye.m_41720_());
        if (rgb < 0) {
            return;
        }
        CompoundTag tag = eye.m_41784_();
        // Once per eye, so a colour you pick yourself (ShinobiCraft's susanooColor command) stays.
        if (!tag.m_128471_(DONE)) {
            tag.m_128405_("color", rgb | SET);
            tag.m_128379_(DONE, true);
            LOG.info("{}'s {}: Susanoo colour set to #{}", p.m_7755_().getString(), eye.m_41720_(), String.format("%06X", rgb));
        }
    }

    /**
     * ShinobiCraft's Perfect Susanoo hands its owner the Kagutsuchi Sword for any Eternal Mangekyo or Amaterasu eye and
     * the Kamui Shuriken for any Eternal Mangekyo or Kamui eye, so every Eternal Mangekyo got both (user, 2026-11-06).
     * Canon: the Kagutsuchi Sword is Sasuke's (SC's own Mangekyo/Eternal Mangekyo, Sasuke's Rinnegan), the Kamui
     * Shuriken Kakashi's (Obito's Mangekyo). Anyone else has them taken back (checked twice a second).
     */
    private static void canonWeapons(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        net.minecraft.world.entity.player.Player p = event.player;
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || p.m_9236_().f_46443_ || p.f_19797_ % 10 != 0) {
            return;
        }
        net.minecraft.world.item.Item head = p.m_6844_(net.minecraft.world.entity.EquipmentSlot.HEAD).m_41720_();
        boolean sasuke = head instanceof SasukeRinnegan || head == ItemMangekyoSharingan.helmet() || head == ItemMangekyoSharinganEternal.helmet();
        boolean kakashi = head == ItemMangekyoSharinganObito.helmet();
        net.minecraft.world.entity.player.Inventory inv = p.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            net.minecraft.world.item.Item it = inv.m_8020_(i).m_41720_();
            boolean kagutsuchi = it == net.narutomod.item.ItemKagutsuchiSword.block();
            boolean shuriken = it == net.narutomod.item.ItemKamuiShuriken.block();
            if (kagutsuchi && !sasuke || shuriken && !kakashi) {
                inv.m_6836_(i, net.minecraft.world.item.ItemStack.f_41583_);
                LOG.info("took the {} from {} (not their eye's weapon)", kagutsuchi ? "Kagutsuchi Sword" : "Kamui Shuriken", p.m_7755_().getString());
            }
        }
    }
}
