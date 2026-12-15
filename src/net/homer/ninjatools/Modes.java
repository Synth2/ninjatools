package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemSenjutsu;

/**
 * The Modes menu (NinjaToolsClient's ModesScreen, from the Ninja Tools menu): every mode you can switch on, with a
 * button for each, working the same as its key (Six Paths Sage Mode: J; Kurama's cloak: sneak + J; Baryon Mode and
 * Samehada Fusion: sneak + Awaken; Karma: the Karma key). Only modes you meet the conditions for can be switched on; any that are on can
 * always be switched off.
 */
final class Modes {
    static final int SAGE = 0;
    static final int CLOAK = 1;
    static final int BARYON = 2;
    static final int SHARK = 3;
    static final int KARMA_BORUTO = 4;
    static final int KARMA_KAWAKI = 5;
    static final int CURSE = 6;
    static final int BYAKUGO = 7;
    /** ShinobiCraft's own (user 2026-11-12, "tailed beast + sage mode" in the two mode slots). */
    static final int TAILED_BEAST = 8;
    static final int SAGE_MODE = 9;
    /** The two mode slots (user 2026-11-12): a mode id each (none = absent), each with its own key (Mode 1 / Mode 2). */
    static final String[] SLOT = {"ninjatools_mode_slot1", "ninjatools_mode_slot2"};
    /** The Transform key (Awaken, K) turns on the mode you last switched on here (the keys merge, 2026-11-05). */
    static final String PICK = "ninjatools_transform";
    /** Short names for the Modes tab's cards and the Modes wheel (hold the menu key), by id. */
    static final String[] SHORT = {"Six Paths Sage", "Kurama's Cloak", "Baryon Mode", "Samehada Fusion", "Boruto's Karma",
            "Kawaki's Karma", "Curse Mark", "Byakugo", "Tailed Beast", "Sage Mode"};
    /** The Modes tab's groups (name, ids); the wheel goes through them in this order, clockwise from the top. */
    static final Object[][] GROUPS = {
            {"Naruto", new int[] {SAGE, CLOAK, BARYON}},
            {"Boruto & Kawaki", new int[] {KARMA_BORUTO, KARMA_KAWAKI}},
            {"Others", new int[] {SHARK, CURSE, BYAKUGO}},
            // Sage Mode taken out 2026-11-12 (user): it is ShinobiCraft's Senjutsu move again - hold to meditate, transform.
            {"ShinobiCraft", new int[] {TAILED_BEAST}},
    };
    /** Name and what it needs, by id (the client shows these). */
    static final String[][] INFO = {
            {"Six Paths Sage Mode", "the Six Paths Senjutsu"},
            {"Kurama's Cloak (Six Paths)", "Six Paths Sage Mode on, Kurama sealed inside you"},
            {"Baryon Mode", "Kurama sealed inside you (burns his life)"},
            {"Samehada Fusion", "Samehada in hand"},
            {"Boruto's Karma", "20% chakra"},
            {"Kawaki's Karma", "20% chakra"},
            {"Curse Mark", "a Curse Mark in your inventory"},
            {"Byakugo (Tsunade)", "Medical Ninjutsu, 30% chakra"},
            {"Tailed Beast Cloak", "a tailed beast sealed inside you"},
            {"Sage Mode", "Senjutsu with Sage Mode learned"},
    };

    private Modes() {
    }

    static boolean active(ServerPlayer p, int id) {
        return switch (id) {
            case SAGE -> SixPaths.active(p);
            case CLOAK -> SixPaths.cloak(p);
            case BARYON -> Baryon.active(p);
            case SHARK -> SharkForm.active(p);
            case KARMA_BORUTO -> Karma.active(p, false);
            case KARMA_KAWAKI -> Karma.active(p, true);
            case CURSE -> Cursemark.on(p);
            case BYAKUGO -> Byakugo.active(p);
            case TAILED_BEAST -> safe(() -> EntityBijuManager.cloakLevel(p) > 0) || TenTailsForms.active(p);
            case SAGE_MODE -> safe(() -> ItemSenjutsu.isSageModeActivated(p));
            default -> false;
        };
    }

    private static boolean safe(java.util.function.BooleanSupplier f) {
        try {
            return f.getAsBoolean();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** Your Senjutsu item (anywhere in the inventory), or empty. */
    private static ItemStack senjutsu(ServerPlayer p) {
        for (int i = 0; i < p.m_150109_().m_6643_(); i++) {
            ItemStack s = p.m_150109_().m_8020_(i);
            if (s.m_41720_() instanceof ItemSenjutsu.RangedItem) {
                return s;
            }
        }
        return ItemStack.f_41583_;
    }

    private static boolean sageReady(ServerPlayer p) {
        ItemStack s = senjutsu(p);
        return !s.m_41619_() && safe(() -> ((ItemSenjutsu.RangedItem) s.m_41720_()).isJutsuEnabled(s, ItemSenjutsu.SAGEMODE));
    }

    /** Sage Mode on through ShinobiCraft's own jutsu (its chakra, cooldown and checks), as if cast from the item. */
    private static void sageOn(ServerPlayer p) {
        ItemStack s = senjutsu(p);
        if (s.m_41619_()) {
            return;
        }
        ItemSenjutsu.RangedItem item = (ItemSenjutsu.RangedItem) s.m_41720_();
        net.narutomod.item.ItemJutsu.JutsuEnum was = item.getCurrentJutsu(s);
        try {
            item.setCurrentJutsu(s, ItemSenjutsu.SAGEMODE);
            item.executeJutsu(s, p, Math.max(1.0F, item.getMaxPower(s, p)));
        } finally {
            if (was != null) {
                item.setCurrentJutsu(s, was);
            }
        }
    }

    private static void sageOff(ServerPlayer p) {
        ItemSenjutsu.deactivateSageMode(p);
    }

    private static boolean kurama(ServerPlayer p) {
        try {
            return EntityBijuManager.getTails(p) == 9;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean available(ServerPlayer p, int id) {
        if (active(p, id)) {
            return true;
        }
        return switch (id) {
            case SAGE -> SixPaths.hasSixPathSenjutsu(p);
            case CLOAK -> SixPaths.active(p) && kurama(p);
            case BARYON -> Baryon.eligible(p);
            case SHARK -> SharkForm.holdingSamehada(p);
            case KARMA_BORUTO, KARMA_KAWAKI -> Karma.ready(p);
            case CURSE -> Cursemark.has(p);
            case BYAKUGO -> Byakugo.has(p);
            case TAILED_BEAST -> safe(() -> EntityBijuManager.isJinchuriki(p));
            case SAGE_MODE -> sageReady(p);
            default -> false;
        };
    }

    static int mask(ServerPlayer p, boolean on) {
        int m = 0;
        for (int id = 0; id < INFO.length; id++) {
            if (on ? active(p, id) : available(p, id)) {
                m |= 1 << id;
            }
        }
        return m;
    }

    /** From the menu: switch that mode on or off (as its key would), then refresh the menu. */
    static void toggle(ServerPlayer p, int id) {
        if (id >= 0 && id < INFO.length && available(p, id) && !KO.downed(p)) {
            switch (id) {
                case SAGE -> SixPaths.onKey(p, false);
                case CLOAK -> SixPaths.onKey(p, true);
                case BARYON -> Baryon.key(p);
                case SHARK -> SharkForm.key(p);
                case KARMA_BORUTO -> Karma.toggle(p, false);
                case KARMA_KAWAKI -> Karma.toggle(p, true);
                case CURSE -> Cursemark.key(p);
                case BYAKUGO -> Byakugo.toggle(p);
                case TAILED_BEAST -> {
                    // A Ten Tails host has no ShinobiCraft cloak: its stages are ours (TenTailsForms).
                    if (TenTailsForms.host(p)) {
                        TenTailsForms.key(p, active(p, TAILED_BEAST));
                    } else {
                        EntityBijuManager.toggleBijuCloak(p);
                    }
                }
                case SAGE_MODE -> {
                    if (active(p, SAGE_MODE)) {
                        sageOff(p);
                    } else {
                        sageOn(p);
                    }
                }
                default -> {
                }
            }
        }
        NinjaNet.modes(p, mask(p, false), mask(p, true));
    }

    static int slot(ServerPlayer p, int which) {
        int id = p.getPersistentData().m_128441_(SLOT[which]) ? p.getPersistentData().m_128451_(SLOT[which]) : -1;
        return id == SAGE_MODE ? -1 : id;   // no Sage Mode in the slots any more (ShinobiCraft's Senjutsu move does it)
    }

    /** The menu's 1 / 2 buttons: put a mode in a slot (again: empty it). */
    static void assign(ServerPlayer p, int which, int id) {
        assign(p, which, id, true);
    }

    /** Puts a mode in a slot; `toggle`: the same mode again empties it (the menu's 1 / 2 buttons). Never transforms. */
    static void assign(ServerPlayer p, int which, int id, boolean toggle) {
        if (which < 0 || which > 1 || id < 0 || id >= INFO.length) {
            return;
        }
        if (toggle && slot(p, which) == id) {
            p.getPersistentData().m_128473_(SLOT[which]);
        } else {
            p.getPersistentData().m_128405_(SLOT[which], id);
        }
        int now = slot(p, which);
        p.m_5661_(net.minecraft.network.chat.Component.m_237113_("Mode " + (which + 1) + ": " + (now < 0 ? "empty" : SHORT[now])), true);
        NinjaNet.modes(p, mask(p, false), mask(p, true));
    }

    /** Both slots for the client, packed above the on-mask: slot+1 in 5 bits each (0 = empty). */
    static int slotBits(ServerPlayer p) {
        return (slot(p, 0) + 1) << 16 | (slot(p, 1) + 1) << 21;
    }

    /**
     * A mode key (Mode 1 / Mode 2): that slot's mode, the way its own key works - on; again = its next stage
     * (Karma stages, tailed beast cloak levels, Curse Mark forms, Kurama's cloak in Six Paths); sneak = off (Karma:
     * release; Six Paths: sneak = Kurama's cloak as before). False if the slot is empty.
     */
    static boolean slotKey(ServerPlayer p, int which, boolean sneak) {
        int id = slot(p, which);
        if (id < 0 || KO.downed(p)) {
            return false;
        }
        if (!available(p, id)) {
            p.m_5661_(net.minecraft.network.chat.Component.m_237113_(SHORT[id] + " needs " + INFO[id][1])
                    .m_130940_(net.minecraft.ChatFormatting.RED), true);
            return true;
        }
        boolean on = active(p, id);
        switch (id) {
            case SAGE, CLOAK -> SixPaths.onKey(p, sneak);
            case KARMA_BORUTO, KARMA_KAWAKI -> {
                if (!on && !Karma.active(p, id != KARMA_KAWAKI)) {
                    Karma.toggle(p, id == KARMA_KAWAKI);
                } else {
                    Karma.key(p);
                }
            }
            case CURSE -> Cursemark.key(p);
            case TAILED_BEAST -> {
                if (TenTailsForms.host(p)) {
                    TenTailsForms.key(p, sneak);   // Ten Tails host: stage 1 -> 2 -> 3 (pillar), sneak = off
                } else if (!on || sneak) {
                    EntityBijuManager.toggleBijuCloak(p);
                } else {
                    EntityBijuManager.increaseCloakLevel(p);
                }
            }
            case SAGE_MODE -> {
                if (on) {
                    sageOff(p);
                } else {
                    sageOn(p);
                }
            }
            default -> toggle(p, id);
        }
        NinjaNet.modes(p, mask(p, false), mask(p, true));
        return true;
    }

    /**
     * The Transform key (Awaken): your picked mode, the way its own key worked (Karma stages and sneak = Discharge,
     * the Curse Mark's forms, sneak = Kurama's cloak in Six Paths). False if there's no pick you can use (then the
     * key Awakens as before).
     */
    static boolean transform(ServerPlayer p, boolean sneak) {
        if (!p.getPersistentData().m_128441_(PICK) || KO.downed(p)) {
            return false;
        }
        int id = p.getPersistentData().m_128451_(PICK);
        if (id < 0 || id >= INFO.length || !available(p, id)) {
            return false;
        }
        switch (id) {
            // Picked either way: K is Six Paths Sage Mode on/off, sneak + K Kurama's cloak on/off (a CLOAK pick made
            // K switch the whole mode off: "sneak + G, no cloak: Magnet Rasenshuriken" never fired).
            case SAGE, CLOAK -> SixPaths.onKey(p, sneak);
            case BARYON -> Baryon.key(p);
            case SHARK -> SharkForm.key(p);
            case KARMA_BORUTO, KARMA_KAWAKI -> {
                if (!sneak && !Karma.active(p, id == KARMA_KAWAKI) && !Karma.active(p, id != KARMA_KAWAKI)) {
                    Karma.toggle(p, id == KARMA_KAWAKI);
                } else {
                    Karma.key(p);
                }
            }
            case CURSE -> Cursemark.key(p);
            default -> {
                return false;
            }
        }
        NinjaNet.modes(p, mask(p, false), mask(p, true));
        return true;
    }
}
