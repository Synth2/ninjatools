package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.items.ItemHandlerHelper;
import net.narutomod.Chakra;
import net.narutomod.entity.EntityNinjaMob;
import net.narutomod.item.ItemDojutsu;
import net.narutomod.item.ItemInton;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemKaton;
import net.narutomod.item.ItemMokuton;
import net.narutomod.item.ItemSenjutsu;
import net.narutomod.item.ItemSharingan;
import net.narutomod.item.ItemYoton;
import net.narutomod.registry.ModItems;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Clans (user 2026-11-19: "a menu, where you can pick clans, and get passives"; SENJU first; switch freely; passives AND
 * clan-only locks). Picked in the Ninja Tools menu's Clans tab (NinjaNet.CLAN, value = clan id, -1 = just send me mine),
 * kept in Forge's PlayerPersisted data (survives death), synced to the client (NinjaNet.ClanSync).
 *
 * SENJU (user's design, unchanged): +20% max health + regeneration; born with Wood Release (gift); Wood Release 25%
 * cheaper; LOCK: Wood Sage Mode (SLUG) and Kits.woodSage are the Senju's.
 *
 * The CLANS UPDATE (4.308.0, team autonomy 2026-12-15: the user asked for "a big update"). Passives and a clan gift
 * only, NO locks (a lock takes something away from everyone else - that stays the user's call):
 * - UCHIHA: born with the Sharingan (gift; any Sharingan the gift becomes stays clan-only); Fire Release 25% cheaper;
 *   +10% damage while a Sharingan is on.
 * - HYUGA: born with the Byakugan (gift); Gentle Fist: bare-handed hits drain 4% of the target's chakra (players and
 *   ShinobiCraft ninja), half of it to you; bare-handed hits +10%.
 * - UZUMAKI: +25% max health; chakra recovers 1.5% of max every 2s even in a fight; born with the Adamantine Sealing
 *   Chains scroll (gift), Sealing Chains 50% cheaper.
 * - NARA: born with the Shadow Imitation scroll (gift), Shadow Imitation 50% cheaper; standing still (2s) recovers 1%
 *   of max chakra a second.
 * - AKIMICHI: born with the Multi-Size scroll (gift), Multi-Size 50% cheaper; +20% max health and knockback
 *   resistance; eating restores 10% chakra.
 * Gifts (tagged GIFT) only work for their clan: taken out of anyone else's inventory (and eye slots) every second; a
 * clan member keeps one. A scroll used up by learning its jutsu is simply gone (no new one). A Mangekyo AWAKENED from
 * the gifted Sharingan (ShinobiCraft's own upgrade: battle XP + a death nearby; it gives a new, untagged stack) is
 * earned, so it is yours to keep: by design, not tracked (4.308.0).
 * Logged as "[ninjatools/clans]".
 *
 * SRG names: m_21051_ getAttribute, f_22276_ MAX_HEALTH, f_22278_ KNOCKBACK_RESISTANCE, m_22111_ getModifier,
 * m_22118_ addTransientModifier, m_22120_ removeModifier, m_22218_ AttributeModifier.getAmount, m_21223_ getHealth,
 * m_21233_ getMaxHealth, m_21153_ setHealth, m_5634_ heal, m_150109_ getInventory, m_6643_ getContainerSize, m_8020_
 * getItem, m_6836_ setItem, m_41720_ getItem, m_41783_ getTag, m_41784_ getOrCreateTag, m_128379_ putBoolean,
 * m_128471_ getBoolean, m_128469_ getCompound, m_128365_ put, m_128405_ putInt, m_128451_ getInt, f_19797_ tickCount,
 * m_20148_ getUUID, m_9236_ level, f_46443_ isClientSide, m_6844_ getItemBySlot, m_21205_ getMainHandItem, m_41619_
 * isEmpty, m_41614_ isEdible, m_20206_ getBbHeight, m_8767_ sendParticles, m_7639_ getEntity, m_7640_ getDirectEntity, m_20182_ position, m_82557_ distanceToSqr.
 */
final class Clans {
    private static final Logger LOG = LogManager.getLogger("ninjatools/clans");
    static final int NONE = 0;
    static final int SENJU = 1;
    static final int UCHIHA = 2;
    static final int HYUGA = 3;
    static final int UZUMAKI = 4;
    static final int NARA = 5;
    static final int AKIMICHI = 6;
    static final String[] NAMES = {"No clan", "Senju", "Uchiha", "Hyuga", "Uzumaki", "Nara", "Akimichi"};
    /** Shown in the menu, by clan id. */
    static final String[][] PASSIVES = {{}, {
            "Vitality: +20% max health, regeneration",
            "Born with Wood Release (no Zetsu flesh)",
            "Wood Release costs 25% less chakra"}, {
            "Born with the Sharingan",
            "Fire Release costs 25% less chakra",
            "Sharingan on: +10% damage"}, {
            "Born with the Byakugan",
            "Gentle Fist: bare hands drain 4% chakra",
            "  (half of it comes to you)",
            "Bare-handed hits +10% damage"}, {
            "Life force: +25% max health",
            "Chakra recovers in battle (1.5% / 2s)",
            "Born with the Sealing Chains scroll",
            "Sealing Chains cost 50% less chakra"}, {
            "Born with the Shadow Imitation scroll",
            "Shadow Imitation costs 50% less chakra",
            "Standing still: +1% chakra a second"}, {
            "Born with the Multi-Size scroll",
            "Multi-Size costs 50% less chakra",
            "+20% max health, hard to knock back",
            "Eating restores 10% chakra"}};
    static final String[][] LOCKS = {{}, {
            "Wood Sage Mode: Wood Pillar, Root Bind, Wood Dragon"}, {}, {}, {}, {}, {}};
    static final int[] COLOURS = {0xAAAAAA, 0x5FD35F, 0xD9453A, 0xC2B3F0, 0xF07A3A, 0x7FA35A, 0xF0A83A};

    private static final String KEPT = "PlayerPersisted";
    private static final String KEY = "ninjatoolsClan";
    private static final String GIFT = "ninjatoolsClanGift";
    private static final UUID HP_ID = UUID.fromString("6b1f3c2e-8a51-4d0e-9a7b-5e3c1d2f4a10");
    private static final UUID KB_ID = UUID.fromString("6b1f3c2e-8a51-4d0e-9a7b-5e3c1d2f4a11");
    private static final double[] HP_BONUS = {0.0D, 0.2D, 0.0D, 0.0D, 0.25D, 0.0D, 0.2D};
    private static final double AKIMICHI_KNOCKBACK = 0.4D;
    private static final int REGEN_EVERY = 40;
    private static final float REGEN = 0.015F;
    private static final double WOOD_REFUND = 0.25D;
    private static final double FIRE_REFUND = 0.25D;
    private static final double CLAN_JUTSU_REFUND = 0.5D;
    private static final float SHARINGAN_DAMAGE = 1.1F;
    private static final float GENTLE_FIST_DAMAGE = 1.1F;
    private static final double GENTLE_FIST_DRAIN = 0.04D;
    private static final double UZUMAKI_CHAKRA = 0.015D;
    private static final double NARA_CHAKRA = 0.01D;
    private static final int NARA_STILL = 40;
    private static final double AKIMICHI_FOOD = 0.1D;

    /** The local player's clan (client side, from NinjaNet.ClanSync) and who that is. */
    static int clientClan;
    static UUID clientSelf;

    private record Refund(ServerPlayer p, double amount) {
    }

    private static final List<Refund> REFUNDS = new ArrayList<>();
    /** Nara: where each player stood and since when (ticks standing still). */
    private static final Map<UUID, Object[]> STILL = new HashMap<>();

    private Clans() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Clans::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(Clans::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Clans::onHurt);
        MinecraftForge.EVENT_BUS.addListener(Clans::onAte);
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
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            STILL.remove(e.getEntity().m_20148_());
        });
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStoppingEvent e) -> {
            STILL.clear();
            REFUNDS.clear();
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

    // ---------------------------------------------------------------- gifts

    /** The item a clan is born with (null = none). */
    private static Item giftItem(int clan) {
        return switch (clan) {
            case SENJU -> ItemMokuton.block();
            case UCHIHA -> ModItems.SHARINGAN.get();
            case HYUGA -> ModItems.BYAKUGAN.get();
            case UZUMAKI -> ModItems.SCROLL_SEALING_CHAINS.get();
            case NARA -> ModItems.SCROLL_SHADOW_IMITATION.get();
            case AKIMICHI -> ModItems.SCROLL_MULTI_SIZE.get();
            default -> null;
        };
    }

    /** Which clan's gift this kind of item is (a Sharingan the gift turned into counts as the Uchiha's), or NONE. */
    private static int giftClan(ItemStack s) {
        Item it = s.m_41720_();
        if (it instanceof ItemSharingan.Base) {
            return UCHIHA;
        }
        for (int c = 1; c < NAMES.length; c++) {
            if (it == giftItem(c)) {
                return c;
            }
        }
        return NONE;
    }

    private static boolean isGift(ItemStack s) {
        return !s.m_41619_() && s.m_41783_() != null && s.m_41783_().m_128471_(GIFT);
    }

    private static void join(ServerPlayer p, int clan) {
        Item gift = giftItem(clan);
        if (gift != null && !hasKind(p, clan)) {
            ItemStack s = new ItemStack(gift);
            s.m_41784_().m_128379_(GIFT, true);
            if (gift instanceof ItemDojutsu.Base eye) {
                // Your own eyes, not transplanted ones (ShinobiCraft charges / ejects eyes you don't own).
                eye.setOwner(s, p);
            }
            ItemHandlerHelper.giveItemToPlayer(p, s);
            LOG.info("{}: given {} ({})", p.m_7755_().getString(), s.m_41786_().getString(), NAMES[clan]);
        }
    }

    private static void leave(ServerPlayer p, int clan) {
        if (clan != NONE) {
            takeBackGifts(p, NONE);
        }
    }

    /**
     * Clan gifts only work for their clan: every gifted item in the inventory that isn't `mine`'s is taken back, and of
     * `mine`'s the first is kept (a stashed old gift is a spare; 4.305.1: a chest + leave + rejoin gave a second one).
     * Gifted eyes put away in an eye slot go too.
     */
    private static void takeBackGifts(ServerPlayer p, int mine) {
        Inventory inv = p.m_150109_();
        boolean seen = false;
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack s = inv.m_8020_(i);
            if (!isGift(s)) {
                continue;
            }
            int c = giftClan(s);
            if (c == mine && mine != NONE && !seen) {
                seen = true;
                continue;
            }
            inv.m_6836_(i, ItemStack.f_41583_);
            LOG.info("{}: gifted {} taken back{}", p.m_7755_().getString(), s.m_41786_().getString(), c == mine ? " (a spare)" : "");
        }
        // Eye slots count too: of your own clan's gifts only the first one found anywhere is kept.
        boolean[] kept = {seen};
        int gone = EyeSlots.removeFromSlots(p, s -> {
            if (!isGift(s)) {
                return false;
            }
            if (giftClan(s) == mine && mine != NONE && !kept[0]) {
                kept[0] = true;
                return false;
            }
            return true;
        });
        if (gone > 0) {
            LOG.info("{}: {} gifted eye(s) taken out of the eye slots", p.m_7755_().getString(), gone);
        }
    }

    /** Already has this clan's kind of item (any, gifted or not; a Sharingan of any kind for the Uchiha), or one in an eye slot. */
    private static boolean hasKind(ServerPlayer p, int clan) {
        Inventory inv = p.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack s = inv.m_8020_(i);
            if (!s.m_41619_() && giftClan(s) == clan) {
                return true;
            }
        }
        CompoundTag d = EyeSlots.data(p);
        for (int side : new int[] {EyeSlots.LEFT, EyeSlots.RIGHT}) {
            ItemStack s = EyeSlots.slot(d, side);
            if (!s.m_41619_() && giftClan(s) == clan) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- health, knockback

    /** The clan's max health bonus (and the Akimichi's knockback resistance) on, everything else off. */
    private static void apply(ServerPlayer p) {
        int clan = clan(p);
        AttributeInstance max = p.m_21051_(Attributes.f_22276_);
        if (max != null) {
            double want = HP_BONUS[clan];
            AttributeModifier has = max.m_22111_(HP_ID);
            if (has != null && has.m_22218_() != want) {
                max.m_22120_(HP_ID);
                has = null;
            }
            if (want > 0.0D && has == null) {
                max.m_22118_(new AttributeModifier(HP_ID, "ninjatools " + NAMES[clan].toLowerCase() + " vitality", want, AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
            if (p.m_21223_() > p.m_21233_()) {
                p.m_21153_(p.m_21233_());
            }
        }
        AttributeInstance kb = p.m_21051_(Attributes.f_22278_);
        if (kb != null) {
            boolean want = clan == AKIMICHI;
            boolean has = kb.m_22111_(KB_ID) != null;
            if (want && !has) {
                kb.m_22118_(new AttributeModifier(KB_ID, "ninjatools akimichi weight", AKIMICHI_KNOCKBACK, AttributeModifier.Operation.ADDITION));
            } else if (!want && has) {
                kb.m_22120_(KB_ID);
            }
        }
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer p)) {
            return;
        }
        int clan = clan(p);
        if (p.f_19797_ % 20 == 0) {
            apply(p);
            takeBackGifts(p, clan);
        }
        boolean senju = clan == SENJU;
        if (senju && p.f_19797_ % REGEN_EVERY == 0 && p.m_6084_() && p.m_21223_() < p.m_21233_()) {
            p.m_5634_(p.m_21233_() * REGEN);
        }
        // The lock: Wood Sage Mode is the Senju's.
        if (!senju && p.f_19797_ % 10 == 0 && inWoodSage(p)) {
            ItemSenjutsu.deactivateSageMode(p);
            p.m_5661_(Component.m_237113_("Wood Sage Mode is the Senju's (Ninja Tools menu: Clans)").m_130940_(ChatFormatting.GRAY), true);
            LOG.info("{}: taken out of Wood Sage Mode (not Senju)", p.m_7755_().getString());
        }
        if (!p.m_6084_()) {
            return;
        }
        if (clan == UZUMAKI && p.f_19797_ % 40 == 0) {
            addChakra(p, UZUMAKI_CHAKRA);
        }
        if (clan == NARA && p.f_19797_ % 20 == 0) {
            shadowUpkeep(p);
        }
        if (clan == NARA) {
            Object[] st = STILL.get(p.m_20148_());
            Vec3 at = p.m_20182_();
            if (st == null || ((Vec3) st[0]).m_82557_(at) > 0.0025D) {
                STILL.put(p.m_20148_(), new Object[] {at, p.f_19797_});
            } else if (p.f_19797_ - (int) st[1] >= NARA_STILL && p.f_19797_ % 20 == 0) {
                addChakra(p, NARA_CHAKRA);
            }
        } else if (p.f_19797_ % 100 == 0) {
            STILL.remove(p.m_20148_());
        }
    }

    /** ShinobiCraft's held Shadow Imitation (EntityShadowImitation.EC): its private per-second chakra cost. */
    private static java.lang.reflect.Field shadowBurn;
    private static boolean shadowBurnTried;

    /**
     * Nara: holding Shadow Imitation costs half too. ShinobiCraft takes EC.chakraBurn every 20 ticks without a cast
     * event (Codex 4.308.0), so half of it comes back every second while one of yours is out. No refund if the field
     * can't be read.
     */
    private static void shadowUpkeep(ServerPlayer p) {
        if (!shadowBurnTried) {
            shadowBurnTried = true;
            try {
                shadowBurn = net.narutomod.entity.EntityShadowImitation.EC.class.getDeclaredField("chakraBurn");
                shadowBurn.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                LOG.warn("Shadow Imitation upkeep refund off: {}", ex.toString());
            }
        }
        if (shadowBurn == null) {
            return;
        }
        for (net.narutomod.entity.EntityShadowImitation.EC ec : p.m_9236_().m_45976_(net.narutomod.entity.EntityShadowImitation.EC.class,
                p.m_20191_().m_82400_(48.0D))) {
            if (ec.getUser() == p && ec.m_6084_()) {
                try {
                    double burn = shadowBurn.getDouble(ec);
                    if (burn > 0.0D) {
                        Chakra.PathwayPlayer c = Chakra.pathway(p);
                        c.set(Math.min(c.getMax(), c.getAmount() + burn * CLAN_JUTSU_REFUND));
                    }
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    return;
                }
            }
        }
    }

    /** A share of max chakra back (never past full). */
    private static void addChakra(ServerPlayer p, double share) {
        Chakra.PathwayPlayer c = Chakra.pathway(p);
        if (c.getMax() > 0.0D && c.getAmount() < c.getMax()) {
            c.set(Math.min(c.getMax(), c.getAmount() + c.getMax() * share));
        }
    }

    private static boolean inWoodSage(ServerPlayer p) {
        try {
            return Kits.scSage(p) && !Kits.sixPathsSage(p) && ItemSenjutsu.getSageType(p) == ItemSenjutsu.Type.SLUG;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    // ---------------------------------------------------------------- combat

    /** Uchiha with a Sharingan on: +10%. Hyuga bare-handed: +10% and the Gentle Fist drains chakra. */
    private static void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().m_7639_() instanceof ServerPlayer p) || p == event.getEntity()) {
            return;
        }
        int clan = clan(p);
        if (clan == UCHIHA && p.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof ItemSharingan.Base) {
            event.setAmount(event.getAmount() * SHARINGAN_DAMAGE);
        } else if (clan == HYUGA && event.getSource().m_276093_(DamageTypes.f_268464_) && event.getSource().m_7640_() == p
                && p.m_21205_().m_41619_()) {
            // Player-attack damage only: our jutsu and ultimates use the caster as both entities too.
            event.setAmount(event.getAmount() * GENTLE_FIST_DAMAGE);
            LivingEntity t = event.getEntity();
            if (t instanceof Player || t instanceof EntityNinjaMob.Base) {
                Chakra.Pathway<?> tc = Chakra.pathway(t);
                double take = Math.min(tc.getAmount(), tc.getMax() * GENTLE_FIST_DRAIN);
                if (take > 0.0D) {
                    tc.set(tc.getAmount() - take);
                    Chakra.PathwayPlayer mine = Chakra.pathway(p);
                    mine.set(Math.min(mine.getMax(), mine.getAmount() + take * 0.5D));
                    gentleFistFx(p, t);
                }
            }
        }
    }

    /** A thin stream of pale blue chakra from their chest to yours (few, small, quick: user wants restrained hit effects). */
    private static void gentleFistFx(ServerPlayer p, LivingEntity t) {
        if (!(p.m_9236_() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        Vec3 from = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.6D, 0.0D);
        Vec3 to = p.m_20182_().m_82520_(0.0D, p.m_20206_() * 0.6D, 0.0D);
        net.minecraft.core.particles.DustParticleOptions blue =
                new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.55F, 0.8F, 1.0F), 0.6F);
        for (int i = 0; i <= 6; i++) {
            Vec3 at = from.m_82549_(to.m_82546_(from).m_82490_(i / 6.0D));
            level.m_8767_(blue, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.04D, 0.04D, 0.04D, 0.0D);
        }
    }

    /** Akimichi: food is chakra. */
    private static void onAte(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer p && clan(p) == AKIMICHI && event.getItem().m_41614_()) {
            addChakra(p, AKIMICHI_FOOD);
        }
    }

    /** Clan jutsu cost less: a share of the chakra back right after (ShinobiCraft takes it just after this event). */
    private static void onCast(ItemJutsu.LivingCastJutsuEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.itemstack.m_41720_() instanceof ItemJutsu.Base b)) {
            return;
        }
        int clan = clan(p);
        Item item = event.itemstack.m_41720_();
        double share = 0.0D;
        if (clan == SENJU && item == ItemMokuton.block()) {
            share = WOOD_REFUND;
        } else if (clan == UCHIHA && item == ItemKaton.block()) {
            share = FIRE_REFUND;
        } else if (clan == UZUMAKI && event.jutsuenum == ItemYoton.SEALINGCHAIN
                || clan == NARA && event.jutsuenum == ItemInton.SHADOW_IMITATION
                || clan == AKIMICHI && event.jutsuenum == ItemYoton.MULTISIZE) {
            share = CLAN_JUTSU_REFUND;
        }
        if (share <= 0.0D) {
            return;
        }
        double cost = b.getChakraUsage(event.itemstack, event.jutsuenum, p) * event.power;
        if (cost > 0.0D) {
            REFUNDS.add(new Refund(p, cost * share));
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
