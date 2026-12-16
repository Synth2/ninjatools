package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;

/**
 * The Ultimates menu (NinjaToolsClient's UltimatesScreen, from the Ninja Tools menu): pick which Ultimate the Super key
 * does. Only one you meet the conditions for can be picked, and only fires while you still meet them; otherwise (and on
 * Auto) the Super key works as it always did: Indra's Arrow in a winged Susanoo, the Ultra-Big Ball Rasengan in Six
 * Paths Mode's cloak, Baryon Mode's Rasengan in Baryon Mode, Minato's or Itachi's Ultimate if you have their gear,
 * else the plain one. The pick is kept in the
 * player's data (KEY, copied on respawn by NinjaTools).
 */
final class Ultimates {
    static final String KEY = "ninjatoolsUltimate";
    static final int AUTO = -1;
    static final int PLAIN = 0;
    static final int HIRAISHIN = 1;
    static final int TSUKUYOMI = 2;
    static final int ULTRA_RASENGAN = 3;
    static final int INDRA = 4;
    static final int SEAL = 5;
    static final int RASENGAN_CHIDORI = 6;
    static final int BARYON = 7;
    static final int HEART_STAB = 8;
    static final int WATER_SHARK = 9;
    static final int WATER_DRAGONS = 10;
    static final int WATER_BEAM = 11;
    static final int INFINITE_TSUKUYOMI = 12;
    static final int TWIN_DRAGONS = 13;
    static final int SHARK_FRENZY = 14;
    static final int BOMB_ARROW = 15;
    static final int DOUBLE_RASENSHURIKEN = 16;
    static final int HEAVENLY_DRILL = 17;
    static final int KOTOAMATSUKAMI = 18;
    static final int KIRIN = 19;
    /** Isobu's: was Tsunami, now the Great Water Spiral (same id, so a saved pick still points at it). */
    static final int WATER_SPIRAL = 20;
    static final int SAGE_BALL = 21;
    static final int RASEN_FLASH = 22;
    static final int TRUE_DRAGON = 23;
    static final int SAND_FUNERAL = 24;
    static final int BLUE_CAT = 25;
    static final int VOLCANO = 26;
    static final int TENTACLE_BOMB = 27;
    static final int BOIL_RAM = 28;
    static final int ACID_FLOOD = 29;
    static final int SCALE_DIVE = 30;
    /** The Sword of Nunoboko's: was Creation of All Things (land spiral, user found it lame), now the Divine Tree. */
    static final int CREATION = 31;
    /** Hashirama's (Wood Sage Mode): WoodDragon. */
    static final int WOOD_DRAGON = 32;
    /** Kakashi (Obito's Mangekyo): KamuiRaikiri. Jiraiya (Toad Sage): Goemon. Tsunade (Byakugo on): Byakugo.foot. */
    static final int KAMUI_RAIKIRI = 33;
    static final int GOEMON = 34;
    static final int HEAVENLY_FOOT = 35;
    /** Naruto and Minato's: ParentChild. */
    static final int PARENT_CHILD = 36;
    static final int ULTRA_RASENSHURIKEN = 37;
    static final int PERFECT_SUSANOO = 38;
    /** The user's own (non-canon): YinYangErasure. */
    static final int YIN_YANG = 39;
    /** My own non-canon pick (team autonomy, 2026-12-15): YinYangEclipse. */
    static final int ECLIPSE = 40;
    /** Five Elements update (team autonomy, 2026-12-16): FireJutsu.Migraine. */
    static final int SEARING_MIGRAINE = 41;
    static final int PRESSURE_DAMAGE = 42;
    static final int MOUNTAIN_CRUSHER = 43;
    /** Name, what it needs, and its tab in the menu, by id (the client shows these). */
    static final String[][] INFO = {
            {"Ultimate", "anyone, full meter", "General"},
            {"Flying Thunder God: Rasengan", "a Flying Thunder God kunai, full meter", "Minato"},
            {"Tsukuyomi", "Itachi's Mangekyo, full meter", "Uchiha"},
            {"Ultra-Big Ball Rasengan", "Six Paths Mode with Kurama's cloak", "Naruto"},
            {"Indra's Arrow", "Sasuke's Rinnegan, in a winged Susanoo", "Uchiha"},
            {"Six Paths Seal", "Naruto in Six Paths Mode with Kurama's cloak + Sasuke's Rinnegan, same team, both seal gauges full", "Team"},
            {"Rasengan x Chidori", "a teammate; then Rasengan + Chidori out, them between you, both full meter", "Team"},
            {"Baryon Mode: Rasengan", "Baryon Mode, full meter", "Naruto"},
            {"Jashin: Heart Stab", "standing in your Jashin circle, linked to someone, full meter", "Akatsuki"},
            {"Giant Shark Bomb", "Water Release, full meter", "Elements"},
            {"Triple Water Dragon", "Water Release, full meter", "Elements"},
            {"Great Exploding Water Colliding Shockwave", "Water Release, full meter", "Elements"},
            {"Infinite Tsukuyomi", "Ten Tails stage 3, at night under the open sky, full meter", "Uchiha"},
            {"Twin Rising Dragons", "a shuriken or kunai in hand, full meter", "General"},
            {"Shark Frenzy", "Samehada Fusion, in an Exploding Water Shockwave with them, full meter", "Akatsuki"},
            {"Tailed Beast Bomb Arrow", "a teammate; one riding Kurama, one in a winged Susanoo with Sasuke's Rinnegan, both full meter", "Team"},
            {"Double Rasenshuriken", "Kurama's cloak, full meter", "Naruto"},
            {"Baryon Rasengan: Heavenly Drill", "Baryon Mode, full meter", "Naruto"},
            {"Kotoamatsukami", "Shisui's Mangekyo, full meter", "Uchiha"},
            {"Chibaku Tensei: Black-Flame Kirin", "Sasuke's Rinnegan, full meter", "Uchiha"},
            {"Great Water Spiral", "Isobu (Three-Tails) cloak, full meter", "Beasts"},
            {"Sage Art: Big Ball Rasengan", "Sage Mode, full meter", "Naruto"},
            {"Rasen-Flash Super-Circle Dance Howl", "a Flying Thunder God kunai, full meter", "Minato"},
            {"True Dragon Rise", "fists, full meter", "General"},
            {"Desert Imperial Funeral", "Shukaku (One-Tail) cloak, full meter", "Beasts"},
            {"Blue Flame Cat Pounce", "Matatabi (Two-Tails) cloak, full meter", "Beasts"},
            {"Great Volcano", "Son Goku (Four-Tails) cloak, full meter", "Beasts"},
            {"Tentacle Bomb", "Gyuki (Eight-Tails) cloak, full meter", "Beasts"},
            {"Boil Ram", "Kokuo (Five-Tails) cloak, full meter", "Beasts"},
            {"Acid Flood", "Saiken (Six-Tails) cloak, full meter", "Beasts"},
            {"Scale Dive", "Chomei (Seven-Tails) cloak, full meter", "Beasts"},
            {"Divine Tree", "the Sword of Nunoboko in hand, as a Ten Tails jinchuriki or in Six Paths Mode, full meter", "Beasts"},
            {"Wood Dragon", "Wood Sage Mode (Hashirama's), full meter", "Hashirama"},
            {"Kamui Raikiri", "Obito's Mangekyo (Kakashi's eye), full meter", "Kakashi"},
            {"Sage Art: Goemon", "Toad Sage Mode (Jiraiya's), full meter; aimed where you look", "Sannin"},
            {"Heavenly Foot of Pain", "Byakugo on (Modes menu; Tsunade's, needs Medical Ninjutsu), full meter", "Sannin"},
            {"Parent and Child Rasengan", "a teammate; both Rasengans out, side by side, both full meter", "Team"},
            {"Six Paths: Ultra-Big Ball Rasenshuriken", "Six Paths Mode with Kurama's cloak; meets Indra's Arrow (Valley of the End)", "Naruto"},
            {"Perfect Susanoo", "Madara's EMS, full meter", "Uchiha"},
            {"Yin-Yang Release: Erasure", "Yin Release + Yang Release in your inventory, full meter", "Elements"},
            {"Yin-Yang Release: Eclipse", "Yin Release + Yang Release in your inventory, full meter; over whoever you face", "Elements"},
            {"Fire Release: Searing Migraine", "Fire Release, full meter; at whoever you face (or where you look)", "Elements"},
            {"Wind Release: Pressure Damage", "Wind Release, full meter; at whoever you face (or where you look)", "Elements"},
            {"Earth Release: Mountain Crusher", "Earth Release, full meter; at whoever you face (or where you look)", "Elements"},
    };
    /** The menu's tabs, in order. */
    static final String[] CATEGORIES = {"General", "Naruto", "Minato", "Uchiha", "Kakashi", "Hashirama", "Sannin", "Beasts", "Akatsuki", "Elements", "Team"};
    /** Menu order inside each tab (ids, grouped by tab; anything missing goes last). */
    static final int[] ORDER = {
            PLAIN, TRUE_DRAGON, TWIN_DRAGONS,
            SAGE_BALL, DOUBLE_RASENSHURIKEN, ULTRA_RASENGAN, ULTRA_RASENSHURIKEN, BARYON, HEAVENLY_DRILL,
            HIRAISHIN, RASEN_FLASH,
            TSUKUYOMI, KOTOAMATSUKAMI, KIRIN, INDRA, PERFECT_SUSANOO, INFINITE_TSUKUYOMI,
            KAMUI_RAIKIRI,
            WOOD_DRAGON,
            GOEMON, HEAVENLY_FOOT,
            SAND_FUNERAL, BLUE_CAT, WATER_SPIRAL, VOLCANO, BOIL_RAM, ACID_FLOOD, SCALE_DIVE, TENTACLE_BOMB, CREATION,
            HEART_STAB, SHARK_FRENZY,
            SEARING_MIGRAINE, WATER_SHARK, WATER_DRAGONS, WATER_BEAM, PRESSURE_DAMAGE, MOUNTAIN_CRUSHER, YIN_YANG, ECLIPSE,
            RASENGAN_CHIDORI, PARENT_CHILD, SEAL, BOMB_ARROW,
    };

    private Ultimates() {
    }

    static boolean available(ServerPlayer p, int id) {
        return switch (id) {
            case PLAIN -> true;
            case HIRAISHIN -> NinjaCombat.hasHiraishin(p);
            case TSUKUYOMI -> CrowClone.itachiMangekyo(p);
            case ULTRA_RASENGAN, ULTRA_RASENSHURIKEN -> UltraRasengan.available(p);
            case INDRA -> IndraArrow.available(p);
            case SEAL -> SixPathsSeal.available(p);
            case RASENGAN_CHIDORI -> RasenganChidori.available(p);
            case PARENT_CHILD -> ParentChild.available(p);
            case BARYON -> Baryon.naruto(p);
            case HEART_STAB -> Jashin.canHeartStab(p);
            case WATER_SHARK, WATER_DRAGONS, WATER_BEAM -> ElementUlts.water(p);
            case INFINITE_TSUKUYOMI -> InfiniteTsukuyomi.available(p);
            case TWIN_DRAGONS -> Shurikenjutsu.armed(p);
            case SHARK_FRENZY -> SharkForm.canFrenzy(p);
            case BOMB_ARROW -> TailedBeastArrow.available(p);
            case DOUBLE_RASENSHURIKEN -> DoubleRasenshuriken.available(p);
            case HEAVENLY_DRILL -> Baryon.naruto(p);
            case KOTOAMATSUKAMI -> Kotoamatsukami.available(p);
            case KIRIN -> SasukeKirin.available(p);
            case WATER_SPIRAL -> WaterSpiral.available(p);
            case SAGE_BALL -> SageBigBall.available(p);
            case RASEN_FLASH -> NinjaCombat.hasHiraishin(p);
            case TRUE_DRAGON -> TrueDragon.available(p);
            case SAND_FUNERAL -> SandFuneral.available(p);
            case BLUE_CAT -> BlueCatPounce.available(p);
            case VOLCANO -> Volcano.available(p);
            case TENTACLE_BOMB -> Gyuki.available(p);
            case BOIL_RAM -> BoilRam.available(p);
            case ACID_FLOOD -> AcidFlood.available(p);
            case SCALE_DIVE -> ScaleDive.available(p);
            case CREATION -> DivineTree.available(p);
            case WOOD_DRAGON -> WoodDragon.available(p);
            case KAMUI_RAIKIRI -> KamuiRaikiri.available(p);
            case GOEMON -> Goemon.available(p);
            case HEAVENLY_FOOT -> Byakugo.footAvailable(p);
            case PERFECT_SUSANOO -> MadaraUlt.available(p);
            case YIN_YANG, ECLIPSE -> YinYangErasure.available(p);
            case SEARING_MIGRAINE -> ElementUlts.fire(p);
            case PRESSURE_DAMAGE -> ElementUlts.wind(p);
            case MOUNTAIN_CRUSHER -> ElementUlts.earth(p);
            default -> false;
        };
    }

    /** Bit `id` set for each Ultimate you can pick right now. */
    static long availableMask(ServerPlayer p) {
        long mask = 0L;
        for (int id = 0; id < INFO.length; id++) {
            if (available(p, id)) {
                mask |= 1L << id;
            }
        }
        return mask;
    }

    static int selected(ServerPlayer p) {
        return p.getPersistentData().m_128441_(KEY) ? p.getPersistentData().m_128451_(KEY) : AUTO;
    }

    /** The elemental Ultimate (ElementUlts kind) this id is, or -1. */
    static int element(int id) {
        return switch (id) {
            case WATER_SHARK -> ElementUlts.WATER_SHARK;
            case WATER_DRAGONS -> ElementUlts.WATER_DRAGONS;
            case WATER_BEAM -> ElementUlts.WATER_FLOOD;
            default -> -1;
        };
    }

    /** What the Super key does now: your pick if you still meet its conditions, else AUTO. */
    static int active(ServerPlayer p) {
        int id = selected(p);
        return id != AUTO && available(p, id) ? id : AUTO;
    }

    /** From the menu: AUTO, or an Ultimate you can pick (anything else is ignored); then the menu is refreshed. */
    static void select(ServerPlayer p, int id) {
        if (id == AUTO) {
            p.getPersistentData().m_128473_(KEY);
        } else if (id >= 0 && id < INFO.length && available(p, id)) {
            p.getPersistentData().m_128405_(KEY, id);
        }
        NinjaNet.ultimates(p, selected(p), availableMask(p));
    }
}
