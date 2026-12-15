package net.homer.ninjatools;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.UUID;

/**
 * The taijutsu skill tree (user 2026-11-19: "a skill tree with EVERY taijutsu moves... you can disable them if you
 * dont want it"; picks: our own fist moves only (kit/mode moves stay automatic), free toggles, a tree with branches).
 * Every move starts ON; the Taijutsu tab turns one off (NinjaNet.TAIJUTSU, value = move id; -1 = just send mine).
 * Off = the move doesn't happen and its input does what it would without it (Leaf Gale off: sneaking while sprinting
 * is just a sneak; Uppercut off: a sprinting 4th hit is the normal finisher; ...). Combo punches and guard can't be
 * turned off. Kept in PlayerPersisted (survives death) as a bit set of the OFF moves, synced to the client
 * (NinjaNet.TaijutsuSync) for the moves the client starts itself. Logged as "[ninjatools/taijutsu]".
 *
 * New taijutsu moves get a new id at the END (ids are saved bits) and a spot in BRANCHES.
 */
final class Taijutsu {
    private static final Logger LOG = LogManager.getLogger("ninjatools/taijutsu");

    static final int UPPERCUT = 0, SLAM = 1, COUNTER = 2, PUNISH = 3,
            HEAVY = 4, SKY = 5, RISING_WIND = 6, EARTH_SPLIT = 7,
            PURSUIT = 8, LION = 9, WALL_BOUNCE = 10, GROUND_BOUNCE = 11, HURRICANE = 12, WALL_KICK = 13,
            DASH = 14, STEP = 15, AIR_JUMP = 16, ENTRY = 17, GALE = 18, TORNADO = 19,
            BARRAGE = 20, RISING_RUSH = 21, BLITZ = 22,
            GRAB = 23, AIR_THROW = 24, AIR_CHASE = 25, FRONT_LOTUS = 26, HIDDEN_LOTUS = 27, THROW_TECH = 28,
            PERFECT_GUARD = 29, PARRY = 30, SUBSTITUTION = 31, CLASH = 32, TECH = 33, BREAKER = 34,
            RISING_FIST = 35, DRAGON_RISE = 36, CLONE = 37,
            IRON_GRIP = 38, CRUMPLE = 39;

    /** Short names for the tree's boxes, by id. */
    static final String[] NAMES = {
            "Uppercut", "Slam", "Counter hit", "Punish",
            "Heavy punch", "Sky Launcher", "Leaf Rising Wind", "Earth-Splitting",
            "Pursuit", "Lion Combo", "Wall bounce", "Ground bounce", "Leaf Hurricane", "Wall kick",
            "Chakra dash", "Ninja step", "Air jump", "Dynamic Entry", "Leaf Gale", "Leaf Tornado",
            "Barrage", "Rising Rush", "Blitz",
            "Grab & throw", "Air Throw", "Air Chase", "Front Lotus", "Hidden Lotus", "Throw tech",
            "Perfect guard", "Parry", "Substitution", "Clash", "Tech recovery", "Combo breaker",
            "Rising Thunder Fist", "Dragon Rise", "Clone assist",
            "Leaf Iron Grip", "Crumple Blow"};

    /** What each does / what it falls back to when off (the hover text), by id. */
    static final String[] INFO = {
            "Sprint or sneak + 4th hit: you both go up. Off: a normal finisher",
            "4th hit in the air slams them down. Off: a normal finisher",
            "Hitting someone while they attack does more and stuns",
            "Hitting someone right after their move missed does more",
            "Release a charged punch on the ground: sends them far, breaks guard",
            "Release in the air or sneaking: straight up. Off: a normal heavy punch",
            "Release while sprinting: a rising kick. Off: a normal heavy punch",
            "Full charge looking at the ground splits the earth. Off: a normal heavy punch",
            "Attack at the air after a launch: sky run to them",
            "Barrage right after a launcher: kicks, a punch down, a heel drop. Off: Barrage",
            "Someone you launched into a wall bounces off it, hurt",
            "The air Slam or Meteor Kick bounces them back up",
            "Jump + attack mid-combo, or attack after a double jump: the spinning kicks",
            "Jump next to a wall in the air: kick off it, then a Wall Dive",
            "Dash key forward: rocket at the enemy in front of you",
            "Dash key back or sideways: a quick dodge step",
            "Jump again in the air",
            "Sprint + jump + attack at someone: a flying kick",
            "Sneak while sprinting: slide kick. Off: a normal sneak",
            "Rising key sprinting or in the air: the travelling spin kick",
            "Barrage key on the ground",
            "Barrage key in the air: kicks that carry you both up",
            "Barrage key with the 4th Gate+: hits from every side. Off: Barrage",
            "Grab key on someone standing: grab, then throw",
            "Grab key on someone in the air (no Gates): hurl them far",
            "Chakra dash at someone flying from your Air Throw: stomp them down",
            "Grab key on someone in the air with a Gate open: the pile-driver",
            "Grab key in the air at the 3rd Gate+: the pinball. Off: Front Lotus",
            "Grab key right as you get grabbed: break free",
            "Sneak right before a hit: no damage, they're stunned",
            "Tap forward toward a punch right before it lands",
            "Perfect guard against someone close puts you behind them. Off: just the stun",
            "Punching at the same moment knocks you both apart",
            "Jump right before landing after being launched",
            "Breaker key while being hit (30% chakra)",
            "Rising key: crouch dash and a launching uppercut",
            "Sneak + Rising key: an invincible rising uppercut",
            "Clone key: a shadow clone kicks them up or holds them",
            "Left hand on their throat, 10 fast punches to the gut, the last one sends them flying. No pursuit",
            "Charged punch on the ground: a hook to the stomach, they fold and drop to one knee for 1-1.8 s. Your next hit +25% frees them. No launch"};

    /** The input each move uses: two moves with the same input can't both be on (the tab refuses), by id. */
    static final String[] INPUT = {
            "Sprint or sneak + 4th hit", "4th hit in the air", "Hit them while they attack", "Hit them right after they miss",
            "Charged punch on the ground", "Charged punch in the air or sneaking", "Charged punch while sprinting",
            "Full charge looking at the ground",
            "Attack at the air after a launch", "Barrage key right after a launcher", "Automatic (launched into a wall)",
            "Automatic (Slam / Meteor Kick)", "Jump + attack mid-combo, or attack after a double jump", "Jump next to a wall in the air",
            "Dash key forward", "Dash key back or sideways", "Jump in the air", "Sprint + jump + attack at someone",
            "Sneak while sprinting", "Rising key sprinting or in the air",
            "Barrage key on the ground", "Barrage key in the air", "Barrage key with the 4th Gate+",
            "Grab key on someone standing", "Grab key on someone in the air", "Chakra dash after an Air Throw",
            "Grab key on someone in the air, Gate open", "Grab key in the air, 3rd Gate+", "Grab key while grabbed",
            "Sneak right before a hit", "Tap forward right before a hit", "Perfect guard up close",
            "Automatic (punching at the same moment)", "Jump right before landing", "Breaker key while being hit",
            "Rising key", "Sneak + Rising key", "Clone key",
            "Grab key on someone standing",
            "Charged punch on the ground"};

    /** New moves that take an old move's input start OFF (stored bits are flipped against this). */
    static final long DEFAULT_OFF = 1L << IRON_GRIP | 1L << CRUMPLE;

    /**
     * Mechanics, not moves (user 4.301.2: "the mechanics shouldnt be toggleable stuff like clash, counter hit"): always on,
     * not in the tree, an old saved OFF bit is ignored. Ids kept (saved bits).
     */
    static final long ALWAYS_ON = 1L << COUNTER | 1L << PUNISH | 1L << WALL_BOUNCE | 1L << GROUND_BOUNCE | 1L << CLASH
            | 1L << PERFECT_GUARD | 1L << PARRY | 1L << SUBSTITUTION | 1L << TECH | 1L << THROW_TECH | 1L << BREAKER;

    /** The tree: branch name, then its moves top to bottom. Two rows of four columns. */
    static final String[] BRANCH_NAMES = {"Punches", "Heavy", "Follow-ups", "Movement", "Barrage", "Grabs", "Specials"};
    static final int[][] BRANCHES = {
            {UPPERCUT, SLAM},
            {HEAVY, CRUMPLE, SKY, RISING_WIND, EARTH_SPLIT},
            {PURSUIT, LION, HURRICANE, WALL_KICK},
            {DASH, STEP, AIR_JUMP, ENTRY, GALE, TORNADO},
            {BARRAGE, RISING_RUSH, BLITZ},
            {GRAB, IRON_GRIP, AIR_THROW, AIR_CHASE, FRONT_LOTUS, HIDDEN_LOTUS},
            {RISING_FIST, DRAGON_RISE, CLONE}};

    private static final String KEPT = "PlayerPersisted";
    private static final String KEY = "ninjatoolsTaijutsuOff";

    /** The local player's OFF bits (client, from NinjaNet.TaijutsuSync) and who that is. */
    static long clientOff = DEFAULT_OFF;
    static UUID clientSelf;

    private Taijutsu() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                NinjaNet.taijutsu(p, off(p));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                NinjaNet.taijutsu(p, off(p));
            }
        });
    }

    /** OFF bits (stored bits flipped against DEFAULT_OFF, so a new default-off move is off for everyone). */
    static long off(ServerPlayer p) {
        return p.getPersistentData().m_128469_(KEPT).m_128454_(KEY) ^ DEFAULT_OFF;
    }

    /** Another move that's on and uses the same input as `id`, or -1. off = the OFF bits to check against. */
    static int clash(long off, int id) {
        for (int i = 0; i < INPUT.length; i++) {
            if (i != id && INPUT[i].equals(INPUT[id]) && (off & 1L << i) == 0L) {
                return i;
            }
        }
        return -1;
    }

    /** Is this move on for them? Mobs and other players seen from a client: always. */
    static boolean on(LivingEntity e, int move) {
        if ((ALWAYS_ON & 1L << move) != 0L) {
            return true;
        }
        if (e instanceof ServerPlayer sp) {
            return (off(sp) & 1L << move) == 0L;
        }
        if (e instanceof Player p && p.m_9236_().f_46443_ && p.m_20148_().equals(clientSelf)) {
            return (clientOff & 1L << move) == 0L;
        }
        return true;
    }

    /** From the Taijutsu tab: flip move `id` (-1 = just resend). */
    static void toggle(ServerPlayer p, int id) {
        if (id >= 0 && id < NAMES.length && (ALWAYS_ON & 1L << id) == 0L) {
            long off = off(p);
            if ((off & 1L << id) != 0L && clash(off, id) >= 0) {
                // Turning it on while another move on the same input is on: refused (the tab says why).
                LOG.info("{}: {} refused, {} uses the same input", p.m_7755_().getString(), NAMES[id], NAMES[clash(off, id)]);
                NinjaNet.taijutsu(p, off);
                return;
            }
            CompoundTag kept = p.getPersistentData().m_128469_(KEPT);
            long bits = kept.m_128454_(KEY) ^ 1L << id;
            kept.m_128356_(KEY, bits);
            p.getPersistentData().m_128365_(KEPT, kept);
            LOG.info("{}: {} {}", p.m_7755_().getString(), NAMES[id], ((bits ^ DEFAULT_OFF) & 1L << id) == 0L ? "ON" : "OFF");
        }
        NinjaNet.taijutsu(p, off(p));
    }
}
