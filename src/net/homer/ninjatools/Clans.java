package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.items.ItemHandlerHelper;
import net.narutomod.Chakra;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemMokuton;
import net.narutomod.item.ItemSenjutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Clans (user 2026-11-19: "a menu, where you can pick clans, and get passives"; one clan first: SENJU; switch freely;
 * passives AND clan-only locks). Picked in the Ninja Tools menu's Clans tab (NinjaNet.CLAN, value = clan id, -1 = just
 * send me mine), kept in Forge's PlayerPersisted data (survives death), synced to the client (NinjaNet.ClanSync).
 *
 * SENJU:
 * - vitality: +20% max health (HP_ID, multiplied on top of everything) and regeneration (REGEN of max every REGEN_EVERY);
 * - born with Wood Release: joining gives ShinobiCraft's Wood Release item (tagged GIFT) if you don't have one, no White
 *   Zetsu flesh needed; leaving takes the gifted one back (one you got from the flesh stays);
 * - Wood Release jutsu cost 25% less chakra (refunded right after the cast: ShinobiCraft takes the chakra after its cast
 *   event);
 * - LOCK: Wood Sage Mode (ShinobiCraft's SLUG type = Hashirama's) is the Senju's: anyone else in it is taken out of it,
 *   and Kits.woodSage (Wood Pillar, Root Bind, its regeneration, the Wood Dragon Ultimate) needs a Senju.
 *   (Byakugo stays open to everyone: user.)
 * Logged as "[ninjatools/clans]".
 *
 * SRG names: m_21051_ getAttribute, f_22276_ MAX_HEALTH, m_22111_ getModifier, m_22118_ addTransientModifier, m_22120_
 * removeModifier, m_21223_ getHealth, m_21233_ getMaxHealth, m_21153_ setHealth, m_5634_ heal, m_150109_ getInventory,
 * m_6643_ getContainerSize, m_8020_ getItem, m_6836_ setItem, m_41720_ getItem, m_41783_ getTag, m_41784_ getOrCreateTag,
 * m_128379_ putBoolean, m_128471_ getBoolean, m_128469_ getCompound, m_128365_ put, m_128405_ putInt, m_128451_ getInt,
 * f_19797_ tickCount, m_20148_ getUUID, m_9236_ level, f_46443_ isClientSide.
 */
final class Clans {
    private static final Logger LOG = LogManager.getLogger("ninjatools/clans");
    static final int NONE = 0;
    static final int SENJU = 1;
    static final String[] NAMES = {"No clan", "Senju"};
    /** Shown in the menu, by clan id. */
    static final String[][] PASSIVES = {{}, {
            "Vitality: +20% max health, regeneration",
            "Born with Wood Release (no Zetsu flesh)",
            "Wood Release costs 25% less chakra"}};
    static final String[][] LOCKS = {{}, {
            "Wood Sage Mode: Wood Pillar, Root Bind, Wood Dragon"}};
    static final int[] COLOURS = {0xAAAAAA, 0x5FD35F};

    private static final String KEPT = "PlayerPersisted";
    private static final String KEY = "ninjatoolsClan";
    private static final String GIFT = "ninjatoolsClanGift";
    private static final UUID HP_ID = UUID.fromString("6b1f3c2e-8a51-4d0e-9a7b-5e3c1d2f4a10");
    private static final double HP_BONUS = 0.2D;
    private static final int REGEN_EVERY = 40;
    private static final float REGEN = 0.015F;
    private static final double WOOD_REFUND = 0.25D;

    /** The local player's clan (client side, from NinjaNet.ClanSync) and who that is. */
    static int clientClan;
    static UUID clientSelf;

    private record Refund(ServerPlayer p, double amount) {
    }

    private static final List<Refund> REFUNDS = new ArrayList<>();

    private Clans() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Clans::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(Clans::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, ItemJutsu.LivingCastJutsuEvent.class, Clans::onCast);
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                NinjaNet.clan(p, clan(p));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                NinjaNet.clan(p, clan(p));
            }
        });
    }

    static int clan(ServerPlayer p) {
        int c = p.getPersistentData().m_128469_(KEPT).m_128451_(KEY);
        return c >= 0 && c < NAMES.length ? c : NONE;
    }

    /** Senju? Players only (mobs and NPCs are never locked out); on the client, only the local player is known. */
    static boolean senju(LivingEntity e) {
        if (e instanceof ServerPlayer sp) {
            return clan(sp) == SENJU;
        }
        if (e instanceof Player p && p.m_9236_().f_46443_) {
            return !p.m_20148_().equals(clientSelf) || clientClan == SENJU;
        }
        return true;
    }

    /** From the Clans tab: join `id` (its own id again = leave), -1 = just resend. */
    static void select(ServerPlayer p, int id) {
        int old = clan(p);
        if (id >= 0 && id < NAMES.length) {
            int now = id == old ? NONE : id;
            if (now != old) {
                leave(p, old);
                CompoundTag kept = p.getPersistentData().m_128469_(KEPT);
                kept.m_128405_(KEY, now);
                p.getPersistentData().m_128365_(KEPT, kept);
                join(p, now);
                apply(p);
                p.m_5661_(Component.m_237113_(now == NONE ? "You left the " + NAMES[old] + " clan" : "You joined the " + NAMES[now] + " clan")
                        .m_130940_(now == NONE ? ChatFormatting.GRAY : ChatFormatting.GREEN), true);
                LOG.info("{}: {} -> {}", p.m_7755_().getString(), NAMES[old], NAMES[now]);
            }
        }
        NinjaNet.clan(p, clan(p));
    }

    private static void join(ServerPlayer p, int clan) {
        if (clan == SENJU && !hasWood(p)) {
            ItemStack wood = new ItemStack(ItemMokuton.block());
            wood.m_41784_().m_128379_(GIFT, true);
            ItemHandlerHelper.giveItemToPlayer(p, wood);
            LOG.info("{}: given Wood Release (Senju)", p.m_7755_().getString());
        }
    }

    private static void leave(ServerPlayer p, int clan) {
        if (clan == SENJU) {
            takeBackGifts(p);
        }
    }

    /**
     * The Senju gift only works for a Senju: taken out of the inventory of anyone else. Run on leaving and every second
     * (4.305.1: one put in a chest before leaving came back out later, and rejoining gave a second one).
     */
    private static void takeBackGifts(ServerPlayer p) {
        takeBackGifts(p, 0);
    }

    /** Takes back every gifted Wood Release after the first `keep` (a Senju keeps one: a stashed old gift is a spare). */
    private static void takeBackGifts(ServerPlayer p, int keep) {
        Inventory inv = p.m_150109_();
        int seen = 0;
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack s = inv.m_8020_(i);
            if (s.m_41720_() == ItemMokuton.block() && s.m_41783_() != null && s.m_41783_().m_128471_(GIFT) && ++seen > keep) {
                inv.m_6836_(i, ItemStack.f_41583_);
                LOG.info("{}: gifted Wood Release taken back{}", p.m_7755_().getString(), keep > 0 ? " (a spare)" : "");
            }
        }
    }

    private static boolean hasWood(ServerPlayer p) {
        Inventory inv = p.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            if (inv.m_8020_(i).m_41720_() == ItemMokuton.block()) {
                return true;
            }
        }
        return false;
    }

    /** The +20% max health on Senju, off on everyone else. */
    private static void apply(ServerPlayer p) {
        AttributeInstance max = p.m_21051_(Attributes.f_22276_);
        if (max == null) {
            return;
        }
        boolean want = clan(p) == SENJU;
        boolean has = max.m_22111_(HP_ID) != null;
        if (want && !has) {
            max.m_22118_(new AttributeModifier(HP_ID, "ninjatools senju vitality", HP_BONUS, AttributeModifier.Operation.MULTIPLY_TOTAL));
        } else if (!want && has) {
            max.m_22120_(HP_ID);
            if (p.m_21223_() > p.m_21233_()) {
                p.m_21153_(p.m_21233_());
            }
        }
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer p)) {
            return;
        }
        if (p.f_19797_ % 20 == 0) {
            apply(p);
        }
        boolean senju = clan(p) == SENJU;
        if (p.f_19797_ % 20 == 0) {
            // Not Senju: no gift. Senju: one (leaving + rejoining with the old one stashed gave a second one).
            takeBackGifts(p, senju ? 1 : 0);
        }
        if (senju && p.f_19797_ % REGEN_EVERY == 0 && p.m_6084_() && p.m_21223_() < p.m_21233_()) {
            p.m_5634_(p.m_21233_() * REGEN);
        }
        // The lock: Wood Sage Mode is the Senju's.
        if (!senju && p.f_19797_ % 10 == 0 && inWoodSage(p)) {
            ItemSenjutsu.deactivateSageMode(p);
            p.m_5661_(Component.m_237113_("Wood Sage Mode is the Senju's (Ninja Tools menu: Clans)").m_130940_(ChatFormatting.GRAY), true);
            LOG.info("{}: taken out of Wood Sage Mode (not Senju)", p.m_7755_().getString());
        }
    }

    private static boolean inWoodSage(ServerPlayer p) {
        try {
            return Kits.scSage(p) && !Kits.sixPathsSage(p) && ItemSenjutsu.getSageType(p) == ItemSenjutsu.Type.SLUG;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** Senju Wood Release: a quarter of the chakra back (ShinobiCraft takes it just after this event). */
    private static void onCast(ItemJutsu.LivingCastJutsuEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || clan(p) != SENJU || event.itemstack.m_41720_() != ItemMokuton.block()
                || !(event.itemstack.m_41720_() instanceof ItemJutsu.Base b)) {
            return;
        }
        double cost = b.getChakraUsage(event.itemstack, event.jutsuenum, p) * event.power;
        if (cost > 0.0D) {
            REFUNDS.add(new Refund(p, cost * WOOD_REFUND));
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || REFUNDS.isEmpty()) {
            return;
        }
        for (Refund r : REFUNDS) {
            if (r.p().m_6084_()) {
                Chakra.PathwayPlayer c = Chakra.pathway(r.p());
                c.set(Math.min(c.getMax(), c.getAmount() + r.amount()));
            }
        }
        REFUNDS.clear();
    }
}
