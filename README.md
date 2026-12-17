# Ninja Tools

An add-on for **ShinobiCraft** (the Naruto mod, mod id `narutomod`) on **Minecraft 1.20.1 / Forge 47**.

It began as a few cheat commands with a menu. It's now a big combat and content overhaul. It adds fighting-game-style
melee, character ultimates, transformation modes, clans, new jutsu and anime visual effects on top of ShinobiCraft.

## The menu

Press the **Open Ninja Tools menu** key to open it (set the key in Controls). Hold the same key to open the Modes wheel.
The menu has these tabs:

| Tab | What it's for |
|---|---|
| **Moves** | Every move and its inputs, written with your own keybinds |
| **Taijutsu** | Pick alternate versions of moves (e.g. Leaf Iron Grip instead of Grab & throw) |
| **Ultimates** | Choose what the Super key does, grouped by character (Naruto, Minato, Uchiha, Sannin, Akatsuki, Beasts, Elements, Team…) or Auto |
| **Modes** | Transformation cards per character: ON / READY / LOCKED, and what each one needs |
| **Clans** | Join Uchiha, Hyuga, Uzumaki, Nara, Akimichi or Senju, each with its own perks |
| **Eyes** | Sharingan, Mangekyo, Rinnegan, Byakugan and other dojutsu |
| **Teams** | Create or join a team: teammates can't hurt each other, and you need one for Team Ultimates |
| **Travel** | Warp to the Chunin Arena, Falls of Truth, Tailed Beast Temple, world spawn, or back home |
| **Cheats** | Max stats/level, heal, fill chakra, infinite chakra, no cooldowns, unlock all jutsu, Sage forms, Biju mastery… |
| **What's New** | The latest additions |

## Melee combat

- **Combos:** a 4-hit string with a finisher. Uppercuts, air slams, charged heavy punches, Sky Launcher and Earth-Splitting Punch.
- **Follow-ups:** Pursuit (sky run after a launch), Lion Combo, wall bounces, ground bounces, aerial jutsu bonus damage.
- **Movement:** chakra dash, ninja step dodge, air jumps, wall kicks, Dynamic Entry, Leaf Hurricane, Leaf Tornado, slide kick.
- **Grabs:** grab & throw, Air Throw, Front Lotus, Hidden Lotus, Leaf Iron Grip, Liger Bomb.
- **Defense:** guard, perfect guard, parry, substitution, clashes, tech recovery, combo breaker, throw tech, hitstun.
- **Super meter:** fills as you fight and powers EX moves and Ultimates.
- **Kits:** you get extra moves automatically from what you have, such as the Eight Gates (Blitz, Body Flicker, Meteor Kick), Byakugan
  (64 Palms), Sharingan (Copy Wheel, Genjutsu Counter), the Sage Modes, Lightning Chakra Mode and tailed beast cloaks.

## Jutsu and ultimates

- **Five Elements jutsu:** new Fire, Water, Wind, Lightning and Earth Release jutsu, made to fit into melee combos,
  plus element ultimates (Searing Migraine, Pressure Damage, Mountain Crusher, Yin-Yang Eclipse…).
- **Element clashes and combos:** jutsu that meet in the air clash (Fire > Wind > Lightning > Earth > Water > Fire),
  and some elements combine (wind feeds fire, water conducts lightning).
- **Character ultimates:** for example Flying Thunder God moves, Tsukuyomi, Indra's Arrow, Ultra-Big Ball Rasengan /
  Rasenshuriken, Kamui Raikiri, Wood Dragon, Heavenly Foot of Pain, Parent and Child Rasengan (team) and many more.
- **Clashes:** Rasengan vs Chidori (Valley of the End), Shuriken Clash, Susanoo Clash, Dash Clash. Mash to win.
- **Reworked looks:** new visuals for ShinobiCraft's Rasengan, Rasenshuriken, Chidori and more.

## Modes and transformations

The Mode keys transform you, and the Modes wheel/tab only picks which mode they use. Modes include Six Paths Mode,
Baryon Mode, Karma (Boruto/Kawaki), Curse Mark, the Ten Tails forms, tailed beast cloaks and more.

## Other features

- Kaguya's dimensions, Edo Tensei, Jashin ritual, Amenotejikara, Izanagi / Izanami.
- Water walking reworked: you stand and move on the surface like on land.
- Damage numbers, cooldown HUD, hit sounds.
- **Sparring dummy:** `/sparring easy|normal|hard|immortal|remove` spawns a ShinobiCraft ninja with your stats to practise on.
- `/playerdamage <10-200>` scales all damage players take (for PvP balance).

## Requirements

- Minecraft 1.20.1, Forge 47.4.28 or newer
- ShinobiCraft `AHZNB_shinobicraft-1.20.1-0.3.2-wip261021`
- Some features rely on small patches to the ShinobiCraft jar (`tools/patches`)
- On a server, the server and every player need the same Ninja Tools version

## Building

No Gradle. `build.sh <version>` compiles `src/` with `javac --release 17` against the Forge/Minecraft jars from the
Prism Launcher install, packs `res/` and the classes into `ninjatools-<version>.jar` and installs it in the Prism instance.
Minecraft methods are called by their SRG names (`m_xxxxx_`). See `tools/srg.py`.

`tools/preview/` holds the scripts that draw offline concept images of moves and effects.

## How it's made

Ninja Tools is built with AI coding agents (Claude Code, Codex, Gemini). I decide what each feature should do and how
it should feel, test every build in-game, and send the agents back when something looks or plays wrong. Agents also
review each other's work in dedicated bug hunts. `HANDOFF.md` is the shared notebook that lets one agent pick up where
another left off, and `tools/*-test` hold regression tests for past bugs.
