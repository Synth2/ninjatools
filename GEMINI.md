---
description: Ninjatools (Forge 1.20.1 add-on for the ShinobiCraft Naruto mod) - rules, build, logs, handoff
---

# Ninjatools - read this before doing anything

You are working on **Ninjatools**, the user's Forge 1.20.1 add-on for **ShinobiCraft** (SC, mod id `narutomod`).
Claude normally works on this; you are taking over while Claude is out of usage. Claude will read what you did later.

## The user's rules (they matter a lot - the user has been burned before)

1. **Short, plain replies.** No essays.
2. **Say the plan in 1-3 lines and wait for "yes"** before building anything new or changing a design:
   understood / will change / stays untouched.
3. **Never change or remove something that works** unless asked. A complaint is not a removal request - improve it or ask.
4. **Never pick a key.** Ask the user (AZERTY keyboard). Never steal an existing key/behaviour.
5. **Study ShinobiCraft first.** Before pitching or building a move, search the SC jar (English + Japanese jutsu names),
   the lang file and our own code. If SC already does it, don't replace it. To read SC code, decompile the classes
   you need with `java -jar tools/decomp/vineflower.jar <SC jar> <out folder>` (out folder outside this repo).
6. **Bugs: find the real cause in the game log first. Never guess.** If you haven't checked, say "not checked yet".
7. **Silence = tested and fine.** Never ask "did you test it?" about old changes.
8. **One feature per build.** Every build = a game restart for the user, so fix everything in one go.
9. **Preview image with every new move/VFX**: write a Python script in `tools/preview/` that draws an offline
   picture from the player's camera, save to `~/Pictures/ninjatools-previews/`, and tell the user the path.
10. **Modes**: menus/wheels only SELECT a mode; only the Mode keys transform. Sage Mode is not a mode.
11. Don't re-pitch rejected ideas: jutsu bar/pouch, flight, kenjutsu/sword swings, Rasenshuriken.
12. Hit VFX: few, thin, quick. No screen flash on chainable hits. Moves must play differently (not reskins of barrage/blitz).
    New jutsu should work as combo set-ups / follow-ups for melee - the user loved the Five Elements jutsu for that.

## Paths

- Source: `~/Documents/ninjatools-src` (`src/` Java, `res/` assets + `META-INF/mods.toml`)
- Game instance: Prism Launcher instance "e (1)" =
  `~/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/instances/e1/minecraft`
- Game log (the truth for bugs): `<instance>/logs/latest.log` - our lines start with `[ninjatools/...]`
- SC jar (original, compile against this): `<instance>/mods-backup/AHZNB_shinobicraft-1.20.1-0.3.2-wip261021.jar.orig`
- Full history of every version and decision: `notes/claude-history.md` (very long - search it, newest at the END)
- Handoff log: `HANDOFF.md`

## Code facts

- **No Gradle.** Plain `javac --release 17` against Forge/MC jars. Minecraft methods/fields must use **SRG names**
  (`m_xxxxx_`, `f_xxxxx_`). Look them up with `tools/srg.py`; existing code has many examples - copy them.
- Packets: `NinjaNet.java`. Every packet id must be unique - check before adding one.
- Animations: `tools/anims.py` exports ShinobiCraft-format clips.

## Build steps (in this order)

1. Compile check only: `bash tools/check.sh` (prints the class count or the errors).
2. Rollback point: copy the files you will change to `old/<File>.java.<oldversion>`.
3. Bump the version in **both** `res/META-INF/mods.toml` and `res/META-INF/MANIFEST.MF`
   (current version: see the newest `ninjatools-*.jar` in this folder).
4. `bash build.sh <version>` - compiles, makes the jar, moves the old jar to `old/`, installs into the instance
   (rm + cp, safe while the game runs; the user restarts to load it).
5. `git add -A && git commit -m "<version>: <what changed>" && git push` (private repo, always allowed).
6. Append a short entry to the END of `HANDOFF.md`: version, what changed, files touched, tested or not.
   **Do this every build** - it's how Claude catches up later.

## Never

- Never edit or patch the ShinobiCraft jar, never touch other mods, configs or worlds in the instance.
- Never delete `old/` backups.
- Never say "fixed" without proof in `latest.log`.
