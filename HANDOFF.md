# NinjaTools handoff — 2026-11-08

## Current build: 4.247.0

User approved the Electric Rising Fist concept preview ("hey i really like what you made").
Built and installed into Prism `instances/e1/minecraft/mods/ninjatools-4.247.0.jar` using `build.sh`.
The user may alternate between Codex and Claude; keep this file and the existing Claude project memory current.

### Electric Rising Fist visual rework

- `ThunderFistClient.java`: 12-tick client effect, reusing `ChidoriLook.jagged/stroke` for blue-glow, white-core bolts. Fist crackle, three-strand upward sweep, eight contact spokes, brief crackle/trailing bolts on the launched target. Blocked hits omit the airborne stage. Effects expire on world change/disconnect and are capped at 64 concurrent casts.
- Hand centres were derived from the existing `tools/anims.py` uppercut key poses and interpolated at animation rate 1.3. This approximates the actual Catmull-Rom animation; it does not attach to a live model bone. Check alignment in-game, including first person.
- `NinjaNet.RisingFistFx`, packet **74**, sends caster/target IDs and blocked flag to `TRACKING_ENTITY_AND_SELF`. Observers need the new build too. Protocol version was not changed (existing project practice).
- `ThunderFx.java`: sends the visual packet, retains original sound/shake and the delayed tick-6 crackle sound. Removed the old flash particle, 120 sparks, ground arcs and ground-to-target lightning column. Pending sound entries clear on server stop.
- `NinjaCombat.electricImpact` has a boolean visual overload; Rising Fist suppresses only the generic electric-hit visual block. Its sound, shake, stun, and slowness remain. Other electric attacks still use their original effects.
- Rising Fist damage, cooldown, inputs, animation, freeze, launch, slow falling, combo assistance and messages remain as before. The original small launch particle ring also remains.
- `NinjaToolsClient` initializes the renderer. Updated `mods.toml` and manifest to 4.247.0 (they previously lagged behind JAR filenames).

### Validation and outstanding check

Full build passed (existing deprecation/removal warnings). Verified ZIP CRCs, installed/source JAR SHA-256 equality, Java 17 class versions, metadata and unique packet IDs. Compared Rising Fist method with backup: only the two intended VFX calls changed.

**NOT yet verified in-game.** User must restart Minecraft to load the new JAR, then land one electric Rising Fist. Read Prism `instances/e1/minecraft/logs/latest.log`: `[ninjatools/rising-fist]` logs the server trigger; `[ninjatools/rising-fist-client]` logs receipt and first render. These prove dispatch/render execution, not visual quality. Ask for/read a clip if the appearance or hand alignment is wrong; don't guess from a successful build.

Build output: `.build/electric-fist-build.log`.
Original source/metadata backup: `old/electric-fist-before-4.247.0/`.
Previous JAR: `old/ninjatools-4.246.1.jar`.

Preview: `tools/preview/electric_fist_preview.py` and `tools/preview/output/electric_fist_concept.png`. It is an offline concept using existing poses, not game footage or an exact rendering of the final shader/timing. Only added this preview and the rework; no other features were changed.

## Pending proposal — Leaf Tornado and Leaf Hurricane

User requested reworks of both and explicitly selected **visuals, animations, and mechanics**. Codex prepared concept previews, not runtime changes. Proposed Tornado: travelling three-hit body spin with compact wind ribbons, discrete push/carry per kick, final launch or wall splat. Proposed Hurricane: lower sweep/stagger followed by a rising roundhouse and aerial follow-up window, one broader fading crescent. Existing input bindings are the intended starting point. Precise timings, damage distribution, directional hit checks and recovery are not implemented or finalized.

Preview script: `tools/preview/leaf_kicks_preview.py`; images `tools/preview/output/leaf_tornado_concept.png`, `leaf_hurricane_concept.png`; slowed pose study `leaf_kicks_motion_concept.gif`. These are offline approximations using proposed poses; no in-game verification or exact shader/animation match. Camera stays separate from whole-body rotation. **Await user feedback on these previews before building new poses/mechanics**, following the user's preview-first preference. Current installed build remains 4.247.0.

## Current build: 4.248.0 — Leaf kicks implemented (2026-11-08)

Supersedes the pending proposal above: user approved it with "sounds good". Built and installed using build.sh; current local Prism e1 JAR is 4.248.0. User reports only 10% usage remaining: keep replies brief.

- New LeafKicks.java server state machine: Tornado 18 ticks, three contacts at 4/9/14; Hurricane 12 ticks, sweep at 3, rising kick at 7. Tornado damage multipliers .75/.75/1.35; Hurricane .45/1.05 (minimum damage 1.5 per initial kick, 3 on final). No target teleport or per-tick hard hold. Each unblocked hit applies velocity; final launches and calls assistLaunched for follow-ups. Tornado reuses wallSplat once per pushed target.
- Directional contact checks: Tornado front cone, Hurricane wider front/sides; reach 2.8/3.2 blocks plus .4 centre tolerance; vertical limit 1.8, line of sight, excludes caster/allies/AnimatedClone. A target must be in range on each contact; continuation is not guaranteed after a dodge/block.
- New LeafKickClient.java rotates the whole posed body, not camera/hitbox; draws pale tapered wind ribbons with depth. Packet 75 LeafKickFx uses TRACKING_ENTITY_AND_SELF for start/stop. Client motion begins on server acceptance, brakes before target, gently follows height, slows during recovery. Hurricane briefly damps sideways motion/falling for its kicks.
- New exported clips leaf_tornado_v2 / leaf_hurricane_v2 in tools/anims.py, matching preview poses; entire prior animation definitions verified byte-identical. Existing tornado_spin remains available but no longer drives this move.
- Existing inputs/cooldowns retained: sprinting/airborne + Rise for Tornado; double jump + M1 for Hurricane. Server and client prevent overlapping melee/dash/slide/jump inputs during the short cast; a fresh forward press does not cancel it. Breaker/tech can cancel. Death, stun, dimension change, disabled combat, unequipping fists and duration expire server casts; client clears on world change/disconnect. Collision ends Tornado and sends STOP. Existing audio for kicks, new contact traces. Moves screen updated.
- Full build passed, existing deprecation warnings only. Checked archive CRC, installed SHA-256, Java 17 classes, exported clip properties, version metadata, unique network message IDs. Build log .build/leaf-kicks-build.log. Backups old/leaf-kicks-before-4.248.0/ and old/ninjatools-4.247.0.jar.
- **Not yet tested in game.** Restart Minecraft, test each move (hit, whiff, block, wall, airborne), inspect Prism e1 logs/latest.log for ninjatools/leaf-kicks (start, each beat/hit count, wall, stop reason) and ninjatools/leaf-kicks-client (receipt/render). Logs prove execution, not appearance. Full-body spin alignment, wind direction, travel feel and two-hit Hurricane need visual confirmation. No automated Minecraft gameplay test was available.
- Rising Fist 4.247.0 remains included; not changed in this rework.

## 4.248.1 — old-world melee/water effect clock fix (2026-11-08)

User approved fixing the multiplayer effect stutter. Server is healthy at 20 TPS/~3.4 ms. Server gameTime is ~222786594 ticks. ClashClient and WaterWalkClient stored absolute gameTime as float and added fractional ticks to it, causing 16-tick quantization. Fresh local worlds conceal this bug.

Changed only ClashClient (melee/Barrage) and WaterWalkClient (ripples) timestamps to long. New pure EffectTime.age subtracts long timestamps BEFORE float conversion, then adds partialTick. Also updated metadata to 4.248.1. Full build succeeded (existing warnings); installed in Prism e1. Archive diff is exactly the two renderers and their records, timing helper, and metadata. NinjaNet, NinjaCombat and WaterWalk class bytes unchanged. No packets or server behavior changed. Server still has 4.248.0: first test needs only client restart. Original source/JAR/metadata backup: old/effect-clock-before-4.248.1/.

Regression test tools/effect-clock-test/EffectTimeTest.java passed fractional frames, future starts, expiration ages, the actual old-server clock and clocks >2^53 (long subtraction); build log .build/effect-clock-build.log. Installed SHA256 f3ca7ece792a0a86f5502f3c14eabd69f1ff57b84a7b04b440bcff807c664501.

NOT YET VISUALLY VERIFIED. Restart client and test Barrage and water walking on original server, then check clip. Other client renderers also use absolute float gameTime; these were not silently broadened into this patch and may need a subsequent audit if other effects stutter. Do not reset server world time as a workaround.

## 4.248.2 — Wood Dragon and Rasengan/Chidori clocks (2026-11-08)
User reports these ultimate effects also stutter. Same root cause confirmed in source. WoodDragonClient stores long start/current ticks and uses EffectTime.age; RasenganChidoriClient uses long Fusion.start and Clash.start/end, long now, and subtracts before casting for both age and fractional expiry. Includes the 4.248.1 melee/water changes. Build passed; byte comparison against 4.248.1 shows only these two renderers and nested data classes plus metadata changed; networking, server logic, and other class bytes identical. Installed in Prism e1. Original backups old/ultimate-clock-before-4.248.2/. Precision regression test passed again. No server change required for first local visual test; restart Minecraft. Not yet verified in game. Other renderers may still need the same clock audit; do not claim every mod effect is fixed. Clone assist current key confirmed options.txt key.ninjatools.clone = key.keyboard.right.bracket; sneak+key holds target.

## 4.248.3 — expanded client visual clock audit
Visual clock audit 4.248.3
29 additional source renderers fixed (26 initial Client classes, ParentChildClient continuous animation, Afterimages, ChidoriLook), plus EffectTime helper. BijudamaLook recompiled to call widened shared API. Prior four fixes retained. 36 clock-related client sources inspected; safe integer timestamp differences retained.
Absolute animation clocks kept in double precision where continuous phases are required; subtract before float conversion. Long timestamp clocks retained for originally fixed effects and new afterimages/Chidori bolts. Angles bounded in double before float render API calls. Creature model animation uses small elapsed phase age.
Full Java17 build and precision regression tests passed; ZIP CRCs, installed hash, source/bytecode clock audits and unchanged server/network code verified.
This is a source audit of the old-world clock problem, not proof all visual bugs are fixed. No in-game visual verification yet. Restart Minecraft and test several effects on original old server. Server update not required for this client rendering test.
Backups: old/visual-clock-audit-before-4.248.3/.


## 4.248.4 — Leaf Hurricane contact reliability (2026-11-09)
User says it activates but misses hits. Downloaded server log has many successful Hurricane casts with both hits=0. Existing hit checks occurred only at age3 and7 and used 3D feet-distance and +/-1.8 feet-height, rejecting nearby airborne/body overlaps.
Hurricane now checks active windows 3..5 and7..9, with separate per-cast sets preventing each target from taking damage more than once per beat. Geometry uses horizontal centre radius3.6 and bounding-box vertical overlap padded by1 block. Original cone, LOS, allies, block handling, damage, knockback, timings/cooldowns and Tornado contacts preserved. Sound plays only on original contact beat rather than every retry. LeafKickContact is a pure helper with tests for windows/recovery/out-of-range/vertical gaps and an airborne overlap case. Full build passed; archive diff exactly LeafKicks/Cast, helper and metadata; network class unchanged; installed and Downloads copies verified identical. Backups old/hurricane-before-4.248.4/.
Installed locally in Prism e1. User MUST stop Hosterfy server, back up/remove old enabled ninjatools JAR and upload ~/Downloads/ninjatools-4.248.4.jar, then restart server and Minecraft. Server update not performed by agent (no remote access). Runtime hits/feel not yet verified. Need test against nearby stationary target while airborne, at reach edge, and moving/dodging opponent. Client retains all visual clock fixes through4.248.3.

## Pending regular Rasenshuriken remake
User chose both visuals and mechanics, anime-style, regular Wind Release. Prepared tools/preview/output/regular_rasenshuriken_concept.svg/png and regular_rasenshuriken_design.md; script tools/preview/regular_rasenshuriken_concept.py. Schematic preview only, no runtime implementation yet. Current installed4.248.4. Regular base is ShinobiCraft EntityRasenshuriken.EC; RasenshurikenColours delegates regular rendering, custom Double/Ultra are separate. Need design feedback and guard correct variant when implementing.


## 4.249.0 — regular Wind Release Rasenshuriken remake (2026-11-09)
Supersedes pending proposal above: user approved the regular anime-style concept with “sounds good”. Built and installed locally in Prism e1; identical server upload copy ~/Downloads/ninjatools-4.249.0.jar. Server NOT updated remotely. Requires server AND all clients updated and restarted because it registers a new entity type.

- WindRasenshuriken replaces fresh exact base EntityRasenshuriken.EC casts only: ServerPlayer owner, ordinary non-senjutsu damage, default color, no custom name, not loaded from disk. Subclass/custom Double/Ultra and senjutsu/Lava/Magnet are excluded. Lava/Magnet recolor after spawn, so senjutsu exclusion at spawn is important. Duplicate regular casts while already charging are canceled. Failed custom spawn leaves original available.
- Preserves original jutsu activation/chakra path; custom entity handles 24-tick hand charge, locks aim at release, flies straight at1.4 blocks/tick for at most80 ticks. Swept block/entity collision prevents tunneling. No homing, terrain destruction or extended hard stun.
- Impact: 3-tick compression, spherical expansion to radius2.5+.75*power by tick18, disappears at32. Four damage pulses at6/12/18/24; total raw per-target budget12+18*power (power finite/clamped .1..4), ordinary armor handling retained. Closest target-box point must be inside sphere and center LOS clear; excludes owner, allies, spectators, AnimatedClone. Last pulse applies modest outward/lift velocity. Generic base Rasengan entity clash detection is not inherited by this direct custom Entity; no new clash integration was implemented.
- WindRasenshurikenRenderer draws layered blue-white core filaments, four sharp rotating blades, flight wake, translucent expanding shell/cutting arcs and outward fade. Bounded procedural geometry, no base particle flood; uses short entity/phase age rather than absolute world float time. Client position interpolation and one-tick tracking updates. Two appended animation clips form/throw plus properties; all old animation definitions unchanged.
- Common registration in NinjaTools; client renderer registration in NinjaToolsClient. Existing metadata updated to4.249.0. New common classes have no client references. Entity is transient and not saved.
- Full Java17 build passed (existing deprecation warnings). Pure tests passed for variant selector, finite power, exactly four pulses/raw damage cap, compression/expansion and spherical geometry; clock and Hurricane regressions also passed. Archive CRC, Java17 bytecode, scoped archive diff, prior animation preservation, unchanged instructions for shifted nested classes, metadata, single installed JAR and source/installed/Downloads SHA256 verified. Report .build/regular-rasenshuriken-package-report.txt; build log .build/regular-rasenshuriken-build.log. SHA2569b0f01847cf6ac8bc90b6f67fffe23d5bb23a910f69a86d2199a861d5ad21f7e.
- NOT YET TESTED IN GAME. No Minecraft launch or remote server action performed. Test regular charge/aim/throw, target and block impacts, nearby/edge/outside targets, walls, allies, cancellation by stun/death, multiplayer sync, and unaffected variants. Logs [ninjatools/wind-rasenshuriken] show charge/throw/impact/pulse hits; logs prove execution, not visual quality or FPS. Need gameplay/clip confirmation of hand alignment, blades, impact and damage feel.
- Backup old/regular-rasenshuriken-before-4.249.0/ contains prior4.248.4 JAR, integration sources, animation resource and metadata. Includes Hurricane4.248.4 and all prior visual clock fixes.


## Rasenshuriken remake rejected — rolled back to4.248.4 (2026-11-09)
User tested4.249.0 and said they hated all of it (visuals/animation and throwing/hits). Rolled back local Prism e1, project root JAR, common/client integration sources, animations and metadata to backed-up4.248.4. Removed new WindRasenshuriken source files and animation properties from active source/resource trees; preserved rejected implementation and JAR in old/rejected-regular-rasenshuriken-4.249.0/. Downloads now has4.248.4 and rejected4.249.0 upload removed. Verified backed-up archive CRC and identical installed/project/Downloads JAR hashes. No runtime state changed; restart Minecraft to load rollback. Remote server not modified: if it has4.249.0, stop it and replace with4.248.4; clients must match. Earlier Hurricane contact and visual clock fixes remain. Do not reuse rejected design without discussing a different direction. No replacement remake is approved yet.

## 4.250.0 — plain Rasenshuriken drawn in the Ultra look (Claude, 2026-11-10)
User asked for a Rasenshuriken rework, has NO reference image, previous remake (4.249.0) was rejected. This time: CLIENT-ONLY visual change, ShinobiCraft's EntityRasenshuriken.EC (flight, damage, impact, sounds) untouched, no new entity/packet -> server does NOT need updating.
- RegularShurikenLook.java: called first thing from RasenshurikenColours.m_7392_. Takes over only if ball colour == default (1084874495) AND owner is a Player (Lava/Magnet/TSB are recoloured; Double Rasenshuriken's balls are owned by holder bats). Held: white-blue core + 4 blades unfolding over ticks 8..30 (RasenshurikenClient.HELD, no trail); flying: spinning shuriken facing velocity + wind trail (FLY); impact: SC model NOT drawn, wind-needle dome burst sized to the real blast radius (0.41 x scale-at-impact, grows over 18 ticks like SC's 20 growth ticks) holding until impactTicks 200 then fading.
- RasenshurikenClient: new HELD phase, updatePlain (no black heart, white core disc), burstAt(at,size,hold), drop(id); Burst now has a hold field (default 25 = old behaviour). Ultra/Valley/Double code paths unchanged.
- SC's own 50 smoke particles/tick during impact are still spawned server-side (untouched).
- Logs: [ninjatools/regular-shuriken] "plain Rasenshuriken drawn", [ninjatools/rasenshuriken-fx] "plain burst drawn". NOT TESTED IN GAME. Backup: old/regular-look-before-4.250.0/, previous jar old/ninjatools-4.248.4.jar. Rollback = reinstall that jar.

## 4.250.1 — fixes after first test (Claude, 2026-11-10)
User screenshots of 4.250.0: (1) the held shuriken was drawn around their body/feet; (2) a second, grey translucent dome inside ours.
- (1) Cause: held balls are positioned by SC's own renderer (RenderRasengan measures the hand and calls handleClientPacket -> private `angles` -> sent to server); 4.250.0 skipped that renderer. Now RasenshurikenColours still runs super.m_7392_ for a held ball but into RegularShurikenLook.VOID (discarding buffer), and RegularShurikenLook.hand() reads `angles` by reflection (owner's own client) so our core sits exactly at the hand.
- (2) Cause: SC's EntityRasenshuriken$EC$1.onRIncrement spawns 4 nested Types.EXPANDING_SPHERE particles per impact tick (server packets). RegularShurikenLook.registerParticles (RegisterParticleProvidersEvent, LOWEST, mod ordering AFTER narutomod) wraps SC's ExpandingSphere.Provider and returns null for spheres within 4 blocks of a launched plain (eligible) Rasenshuriken; all other spheres unchanged. Client only. Log: "dropped ShinobiCraft's own expanding sphere...".
- NOT tested in game. Backup of pre-4.250 sources: old/regular-look-before-4.250.0/.

## 4.250.2 — solid wind body for the plain Rasenshuriken blast (Claude, 2026-11-10)
User: "explosion too thin / see-through". Burst now has a `solid` flag (true only for RasenshurikenClient.burstAt = plain Rasenshuriken; Ultra/Valley/Double bursts unchanged). windBody(): two nested translucent additive spheres (radius R and 0.72R, 40x20 mesh, both windings so it reads from inside too) with spiral light bands turning opposite ways, alpha 0.20/0.17 x fade (x up to 2 in the first 6 ticks), drawn under the needles/rim. Untested in game; if too bright/dull tune alpha and band exponents in windBody/shell. Previous source: old/regular-look-before-4.250.0/RasenshurikenClient.java.4250_1.

## 4.250.3 + 4.251.0 (Claude, 2026-11-10)
- 4.250.3 BUG FIX (server logic, so the Hosterfy server needs this jar too; copy in ~/Downloads/ninjatools-4.251.0.jar): after the plain Rasenshuriken burst, "Rasengan hit" re-fired every 10 ticks for the whole 200-tick blast (user clip Replay_2026-11-10_21-00-17: log "Rasengan hit"/"wall bounce"/"burst drawn" every 0.5 s, thrust anim drawn 1446x, player frozen). Cause: RasenganAssist.held(p) returns ANY EntityRasengan.EC owned by p within 4 blocks (a Rasenshuriken subclass included); SC's blast damages everything each tick with the ball's own damage source, which RasenganImpact.onAttack accepts -> hit-stop 5t + launch 2.7 + trackLaunch wall bounce every GAP=10. Fix: held() skips EntityRasenshuriken.EC that isLaunched() or getImpactTicks()>0. Old file: old/regular-look-before-4.250.0/RasenganAssist.java.4250_2.
- 4.251.0 explosion look from user reference (Image: pale cyan sphere wound with many thin white wind bands, loose white bands sweeping outside; second ref = Rasenshuriken ball seen from above: bright white four-armed pinwheel, small cyan core, thin translucent shell - NOT yet applied to the ball). RasenshurikenClient.windBody: cyan-white body (brighter top) + cyan heart glow + 26 latitude wind bands (broken into 3 turning arcs, tilt wobble, alternating directions, thicker mid) + 3 loose outer bands; plain burst no longer draws the camera-facing white circle, ground ring, only 24 needles. Offline preview tools/preview/rasenshuriken_blast_preview.py -> output/rasenshuriken_blast_preview.png. Untested in game. Previous: old/regular-look-before-4.250.0/RasenshurikenClient.java.4250_3.

## 4.251.1 — pinwheel ball (Claude, 2026-11-10)
User's second reference (Rasenshuriken from above: bright white four-armed pinwheel, fat curved arms ending on one round rim, small gaps, small cyan core, thin translucent rim) applied to the plain Rasenshuriken ball, held and flying (RasenshurikenClient.pinwheel, used when Star.plain; `grown` unfolds it from 30% over the charge). Ultra/Six Paths/Double/Valley keep the old blade look. Lava/Magnet still SC's recoloured model. Preview tools/preview/rasenshuriken_ball_preview.py -> output/rasenshuriken_ball_preview.png. Untested in game. Previous: old/regular-look-before-4.250.0/RasenshurikenClient.java.4251_0. Upload copy: ~/Downloads/ninjatools-4.251.1.jar (replaces 4.251.0).

## 4.252.0 — Lava / Magnet / Double Rasenshuriken get the new look; thrown disc horizontal (Claude, 2026-11-10)
User: "the regular rasenshurikens in sage paths mode (Lava, Magnet) should get a rework, the Double too" -> looks only, ALL MECHANICS UNCHANGED (magma ring, magnet pull/repel, Double arms/homing). And (screenshot of 4.251.1): thrown pinwheel turned like a wheel facing the camera; wants it HORIZONTAL when thrown.
- RegularShurikenLook.eligible now also: ball colour LavaShuriken.BALL_COLOUR / MagnetShuriken.BALL_COLOUR, and owner = Player OR an invisible no-AI Bat (the Double's holder bats; client can't see the Held subclass). Accent colours: Lava orange (1,.5,.15), Magnet blue (.3,.65,1), plain/Double null = blue-white. RasenshurikenClient: Star/Burst `accent` -> pinwheel arms/core/rim/glow and the band-sphere body/bands tinted (arms/bands only 30-35% toward the accent, core/glow/body fully).
- Size: sizeFor(scale) = 0.72 per scale up to 2 then 0.3 per extra (scale-4 balls ~2 blocks radius so the Double's two shoulder balls don't overlap you). Bat-held balls drawn at y+0.175*scale (SC's own offset), held disc faces the nearest player's look direction; RasenshurikenColours only runs SC's hand-measuring render for Player owners.
- Thrown (FLY, plain): planeNormal = world up (flat disc, frisbee); trail uses new flightDir(s) (real velocity). Held discs still face the thrower. Ultra/Six Paths/Valley unchanged.
- SC's EXPANDING_SPHERE shells are also dropped near these blasts now (eligible && launched). Untested in game. Backups old/regular-look-before-4.250.0/*.4251_1. Upload copy ~/Downloads/ninjatools-4.252.0.jar.

## 4.252.1 — Lava Rasenshuriken gets its own molten-dome blast (Claude, 2026-11-10)
User screenshot of 4.252.0 ("lava rasenshuriken kinda fucking sucks"): inside the 16-block dome = murky brown with scattered white-orange dashes (the WIND band sphere merely tinted orange). Asked which look; user picked "Molten dome + magma ring". Look only; LavaShuriken mechanics unchanged (RING 6 radius magma ring, ZONE 100 ticks).
- RasenshurikenClient.moltenDome (Burst.molten, only for LavaShuriken.BALL_COLOUR): dome radius 7 (burstAt size 0.7, SC's own blast stays 16), 48x24 mesh with crust + glowing lava veins by heat (white-yellow hot, orange, red), white-hot heart + orange halo discs, glowing ground rings at 0.9R/0.6R, 46 rising embers; holds 60 ticks then sinks flat/fades by tick 100 (= ZONE). No wind bands/needles/camera circle. Hold 100 instead of SC's 180.
- Magnet keeps the wind band sphere in blue; Double/plain unchanged.
- Preview: tools/preview/lava_dome_preview.py -> output/lava_dome_preview.png. Untested in game. Backups old/regular-look-before-4.250.0/*.4252_0. Upload copy ~/Downloads/ninjatools-4.252.1.jar.

## 4.252.2 — drop ShinobiCraft's smoke around drawn Rasenshurikens (Claude, 2026-11-10)
User clip Replay_2026-11-10_21-24-21 (Lava blast in 4.252.1): the molten dome was visible (frames ~9-12) but buried under a huge white-grey fog for the whole blast and a white puff cloud while holding/throwing. Cause: SC EntityRasenshuriken.EC.onImpactUpdate spawns 50 Types.SMOKE per tick for 200 ticks (size newScale*16), and renderParticles spawns growTime*3 smoke per tick in flight/hold. Fix (client only): RegularShurikenLook.registerParticles also re-registers Smoke via registerSpriteSet wrapping SC's own net.narutomod.particle.Smoke.Provider(sprites) and returns null when within 5 blocks of a ball we draw (TRACK map id -> last position/game time, expires after 8 ticks, updated every render). Other smoke untouched. Log "dropped ShinobiCraft's own smoke around a drawn Rasenshuriken".
Not touched: orange blocky flashes during the Lava blast = LavaShuriken's own MOLTEN dust particles (size 2.5) and the per-tick blast hit counter (SC blast damages every tick for 10 s). Untested. Upload copy ~/Downloads/ninjatools-4.252.2.jar.

## 4.252.3 — block ShinobiCraft's own ball model; smaller lava dust (Claude, 2026-11-10)
User clip Replay_2026-11-10_21-30-20 (Lava, 4.252.2): fog gone, molten dome + ring good; but a SOLID ORANGE 3D BALL (exact colour BALL_COLOUR 0xE0FF4A10) in front of the pinwheel while holding, and big pixelated orange rectangles flanking the dome.
- Cause 1: SC's ModelRasenshuriken draws through GPU display lists (ModelRasenshuriken$GpuDisplayList) that ignore the buffer passed in, so my VOID buffer did NOT stop its held-phase draw (default colour alpha 0x40 is translucent, Lava alpha 0xE0 is nearly opaque). Fix: RasenshurikenColours overrides renderModel and returns for RegularShurikenLook.eligible(entity). (VOID call still runs so SC measures the hand.)
- Cause 2: LavaShuriken.MOLTEN dust (size 2.5, along the ring every tick for ZONE) -> 0.9 (SERVER-side particle option; only the visual size).
- Cosmetic: RasenshurikenClient log says "clash drawn" for the HELD phase (phase label), harmless. Untested. Upload copy ~/Downloads/ninjatools-4.252.3.jar.

## 4.253.0 — Lava Rasenshuriken redone from a pick sheet (Claude, 2026-11-10)
User, after testing 4.252.3: "i really dont like it at all"; asked which parts: ball (hand+flight), molten dome, opening fireball (all three). No reference, so a PICK SHEET of 4 blast concepts + a ball concept was rendered offline (tools/preview/lava_concepts.py -> output/lava_concepts.png); user picked **D molten blade burst** and **E molten pinwheel**.
- Client: RasenshurikenClient.lavaBurst replaces moltenDome: 18 curved molten slashes (orange body, yellow-white edge) sweeping out across the ground to the 6-block ring over 20 ticks, fading 24-56; 56 ballistic molten drops; ground ring (radius reach*0.97) + inner ring + faint pool, pulsing, fading 80-100; embers; no dome, no generic flash disc. Lava ball: pinwheel with accent == RasenshurikenClient.LAVA_ACCENT (identity) = arms 90% orange, hotter yellow inner layer, white-hot core, 16 falling drips.
- Server (LavaShuriken): removed the vertical SC EntityLightningArc.Base orange bolts at the ring (thick orange bars, likely the orange "rectangles"), burst explosion radius 3.0 -> 2.0 (fire=true kept). Damage/burn/slow/ring rules UNCHANGED. SERVER jar needed for those two.
- Magnet keeps the blue wind-band blast; plain/Double unchanged. Untested. Backups old/regular-look-before-4.250.0/*.4252_3. Upload copy ~/Downloads/ninjatools-4.253.0.jar.

## 4.253.1 — Lava reverted to its original look (Claude, 2026-11-10)
User on 4.253.0 (molten blade burst + molten pinwheel): "fucking horrible" (no clip). After 5 rejected Lava redos, Lava is back to exactly the pre-session state: RegularShurikenLook.LAVA_NEW_LOOK = false (Lava not eligible -> ShinobiCraft's model in the orange texture via RasenshurikenColours, SC smoke/spheres as before) and LavaShuriken.java restored from old/regular-look-before-4.250.0/LavaShuriken.java.4252_2 (original: arcs, explosion 3.0, dust 2.5). The new Lava code (RasenshurikenClient.lavaBurst, LAVA_ACCENT pinwheel branch) stays in place, switched off. Magnet, Double, plain keep the new look. Do NOT redo Lava without a reference image from the user. Upload copy ~/Downloads/ninjatools-4.253.1.jar.

## 4.254.0 — Rasenshuriken REMADE (Claude Fable 5.2, 2026-11-11)
User: "remake the rasenshuriken with your new abilities". Same two user references (ball from above = white four-armed pinwheel, cyan heart, thin shell; blast = pale cyan ball wound with white wind bands). Look only; ShinobiCraft's flight/damage untouched; client-only (no server change). Applies to plain, Magnet and Double; Lava stays original (LAVA_NEW_LOOK=false).
- NEW ShurikenFx.java: pure geometry (no Minecraft classes), two passes: SOFT (alpha blend, sorted far to near, so it reads on a bright sky) + GLOW (additive). ball(): soft-edged arms with cyan fringe, 3 motion afterimages, lens-shaped fresnel shell, rim ring, wind arcs, cyan heart, short wake in flight. blast(): body sphere (thinned when the eye is inside), 30 tapered latitude bands on a leaning axis (dimmer on the far side), crown spiral, 4 loose outer arcs, 12 inner bands, growth x1.15/tick for 20 ticks exactly like SC's hit area, unwinds over the last 20 ticks; everything within ~4 blocks of the eye fades (no white-out).
- NEW FxTypes.java: custom RenderTypes SOFT/GLOW = POSITION_COLOR, no depth WRITE, no cull (vanilla lightning writes depth -> coplanar glows z-fought = the striped heart seen in 4.251.1).
- NEW faithful offline preview: tools/preview/fx/run.sh compiles ShurikenFx + tools/preview/fx/ShurikenPreview.java (software rasteriser, third-person camera 4 behind the eyes, FOV 70, pitch 15, depth-tested against ground + a box player) -> tools/preview/output/shuriken_{held,thrown,blast,refs}.png. USE THIS for any further tuning: it draws the game's own code.
- RasenshurikenClient: plain stars/bursts go through remade() (ShurikenFx + flush to FxTypes); old pinwheel/windBody/body removed; thrown disc tips from its held facing to flat over 5 ticks, banked 0.38 toward the thrower; burstAt(..., already) starts the blast clock at SC's impact tick. RegularShurikenLook: form = ticksAlive/30, own first-person ball drawn at 35%.
- Hot paths write corners straight into the mesh (no per-vertex allocations).
- NOT TESTED IN GAME (sorting/blending in the real renderer is the unverified part). Backup: old/shuriken-remake-before-4.254.0/, previous jar old/ninjatools-4.253.1.jar. Known: thrown disc is small/hidden behind the player when thrown straight ahead in third person (inherent to flat flight); Magnet's tint is close to Wind's.

## 4.268.0 (2026-11-12, Claude Opus 5.5)
- Jutsu bar cycle looped between two releases: the user has duplicate release items (2 Wind, 2 Water) and the active one was tracked by item id. JutsuBarClient now tracks the slot (activeAt) with id fallback.
- Cast key removed (user: casting used to be right click): hold right click with an empty main hand casts the active release; doors/chests/levers/block-entity blocks still interact. Log `[ninjatools/jutsubar-client]`.
- Pending: controls redo (layout proposed, not approved), jutsu bar -> roulette (user request, design unanswered), then Kenjutsu.

## 4.269.0 (2026-11-12, Claude Opus 5.5)
- Right-click cast restarted every ~11 ticks while held (GLFW polling read released). Now tracked from InputEvent.MouseButton.Pre. Borrowed jutsu hidden from hotbar + no item-name popup during a cast; slot list frozen during a cast.
- Jutsu bar -> compact dial roulette (JutsuHud.dial), bottom-left, no hints. User chose the dial mockup, wants it unobtrusive.

## 4.271.0 (2026-11-12, Claude Opus 5.5)
- Jutsu pouch (JutsuPouch.java): jutsu items live outside the inventory; ShinobiCraft jar patched (tools/patches/PouchLookupPatch.java, backup mods-backup/*.pre-pouch) so its ProcedureUtils lookups also search the pouch. Pouch items ticked by JutsuBar; Six Path balls kept up while it is the active release.
- Mouse 5: tap = next jutsu, hold = release wheel. Mode key: tap = slot 1, hold = modes wheel. Mode 2 key removed. Karma Stage 3 float removed.
- Verify via latest.log: [ninjatools/pouch] "pouch loaded", [ninjatools/jutsubar] "moved into the jutsu pouch", [ninjatools/jutsubar-client] casts.

## 4.314.0 (2026-12-20, Gemini 4 Neon)
- Added **Water Release: Water Severing Wave (Suidanha)** (`jutsu.ninjatools.water_sever`, rank A, 80 chakra, 180t cooldown) to `ItemSuiton` via `ElementPack` (`WATER_SEVER = 13`, no new key).
- Mechanics (`WaterJutsu.Sever`): 14-block pressurized water jet from mouth height (out in 2t, active sweep through t10, fades t10..13) tracking live aim with 3 swept sub-rays per tick (block-clipped). Cuts each target once: breaks sneak-guard (`NinjaCombat.guardBreak`, made package-private) and vanilla shields (`disableShield`), deals 10 raw jutsu damage, applies 8t `Hitstun.stun`, and pops targets upward (`+0.38`) + slightly along the sweep (`0.34`) for melee follow-ups. Water Wall still blocks it via `ElementPack.hurt`.
- VFX (`WaterJutsuClient` + `ElementPackClient.atB`/short tip path): thin fast-scrolling `water1.png` tube, crisp white core ribbon, subtle cyan glow (no flash), thin mist sweep wake across recent tips, and small 3D tip spray.
- Preview: `tools/preview/water_sever_preview.py` -> `~/Pictures/ninjatools-previews/water_severing_wave.png`.
- Files touched: `ElementPack.java`, `ElementPackClient.java`, `WaterJutsu.java`, `WaterJutsuClient.java`, `NinjaCombat.java`, `res/assets/ninjatools/lang/en_us.json`, `res/META-INF/mods.toml`, `res/META-INF/MANIFEST.MF`, `tools/preview/water_sever_preview.py`, `HANDOFF.md`. Backups in `old/*.java.4.313.0` and `old/ninjatools-4.313.0.jar`.
- **Not yet tested in game.** Verify via `latest.log`: `[ninjatools/elements]` "Water Severing Wave" and "Water Severing Wave cut ...".

## 4.314.0 rolled back to 4.313.0 (2026-12-20, Gemini 4 Neon)
- User tested Water Severing Wave (Suidanha) in-game (fired/hit in `latest.log`) and disliked visuals, damage, feel, and knockback; asked to scrap it.
- Restored `ElementPack.java`, `ElementPackClient.java`, `WaterJutsu.java`, `WaterJutsuClient.java`, `NinjaCombat.java`, `res/assets/ninjatools/lang/en_us.json`, `res/META-INF/mods.toml`, and `res/META-INF/MANIFEST.MF` to `4.313.0` (`dca5e4c`); removed `tools/preview/water_sever_preview.py`.
- Rebuilt and installed `ninjatools-4.313.0.jar` into Prism `e1/minecraft/mods/` (moved `ninjatools-4.314.0.jar` to `old/`). Five Elements pack (`4.309.0`–`4.313.0`) untouched. Restart Minecraft to load `4.313.0`.

## 4.315.0 (2026-12-20, Gemini 4 Neon) — 3D Target Lock-On
- Added client-only **Target Lock-On** (`LockOnClient.java`, key `key.ninjatools.lock_on`, default **H** as chosen by user; no server/packet changes needed).
- Smooth frame-rate-independent camera + player facing tracking in `TickEvent.RenderTickEvent` (`Phase.START`, `EventPriority.LOW`, before `Camera.setup` so 1st and 3rd person both track with zero 1-frame lag; pauses while screens/pause/`ModesWheel`/`DimensionWheel` are open).
- Acquires visible non-ally target within 28 blocks (prefers players/mobs/SC ninjas near crosshair); auto-unlocks on death, world change, invisibility, >36 blocks, or 2 s out of line of sight.
- Hooks into `NinjaToolsClient.aimedTarget` so Chakra Dash, Ninja Step orbiting, M1 assist, Blink Strikes, Body Flicker, Grab, Dynamic Entry, Rising Fist, Tornado, and Jutsu Rush stay locked on your target.
- Renders a minimal rotating diamond L-bracket reticle pulled cleanly in front of the target's chest (`FxTypes.SOFT` + `GLOW`, small elapsed `lockAge` clock) and a compact top-center target name/distance/HP pill; added to Moves tab.
- Preview: `tools/preview/lock_on_preview.py` -> `~/Pictures/ninjatools-previews/lock_on.png`.
- Files touched: `LockOnClient.java` (new), `NinjaToolsClient.java`, `ModesWheel.java`, `DimensionWheel.java`, `res/assets/ninjatools/lang/en_us.json`, `res/META-INF/mods.toml`, `res/META-INF/MANIFEST.MF`, `tools/preview/lock_on_preview.py`, `HANDOFF.md`. Backups in `old/*.java.4.313.0`.
- **Not yet tested in game.** Verify via `latest.log`: `[ninjatools/lockon]` lock/unlock lines.

## 4.316.0 (2026-12-20, Gemini 4 Neon) — Storm-style Chakra Dash & Ninja Step rework
- **Chakra Dash (`W` / `W+A` / `W+D` / neutral + Dash):**
  - `W+A` and `W+D` now trigger a **curved Chakra Dash** arcing around the side into the target instead of misfiring a Ninja Step.
  - Ground `dashStrike` now acts as a true combo starter (`Hitstun.stun(10)` + tiny `0.22` stagger right in front of you) instead of kicking enemies out of M1 range, and immediately clears `dashPose`/`dashUntil`.
  - Early manual cancel on Jump, Sneak (guard), or Attack immediately stops the dash and sends `NinjaNet.DASH` `-1.0F` so the server drops `ninjatools:chakra_dash` pose right away.
  - Pressing Dash during a Heavy charge cancels/feints the charge; pressing forward Dash within 12 ticks of an M1 hit triggers a **Dash Cancel** (`value = 2.0F`, spends 15 chakra to reset combo string).
- **Ninja Step (`A` / `D` / `S` + Dash):**
  - Separate shorter cooldown (`7t` vs `14t` for Chakra Dash) plus separate air step so you can sidestep → immediately Chakra Dash punish.
  - Snappier 6-tick tapered burst (`1.35` speed with crisp ground hop `vy = 0.22`, zero ice-slide), **true 3D circular orbit** around your locked target when stepping sideways, clean 6-tick dodge frames, and no random bump-strike (`s.dashUntil = -1L`).
- Files touched: `NinjaToolsClient.java`, `NinjaCombat.java`, `res/META-INF/mods.toml`, `res/META-INF/MANIFEST.MF`, `HANDOFF.md`. Backups in `old/{NinjaToolsClient,NinjaCombat}.java.4.315.0`. (Server + client both updated if multiplayer.)
- **Not yet tested in game.**

## 4.317.0 (2026-12-20, Gemini 4 Neon) — Barehanded M1 combat overhaul
- **Input buffering & faster cadence (`NinjaToolsClient.java` / `NinjaCombat.java`):**
  - Removed the barehanded whiff-reset penalty in `mashGate` (and server `onAttack` `m_36334_()` reset); early barehanded clicks now buffer cleanly for 6 ticks (`punchQueuedAt`) and swing automatically the instant `BAREHAND_MIN_STRENGTH` (`0.65F`, down from `0.85F`) is ready. Kenjutsu sword queue (`0.85F`) untouched.
- **No mud / real combo glue:**
  - Removed the Slowness-VII self-freeze on the attacker during hits 1–4 (`COMBO_HITSTOP` reduced to `{1, 1, 2, 2}` applied to target only).
  - Added `TIGHT_KB` in `onKnockBack` (`0.18x` vanilla knockback on barehanded hits 1–4) and smooth forward step-in on direct crosshair hits too (including while Locked On) so hits stay glued together instead of drifting out of reach.
- **5-hit barehanded combo with 3D finisher routes:**
  - `right_jab` → `ninjatools:palm_strike_left` → `right_hook` → `side_kick` (air: `ninjatools:rising_kick`) → Hit 5 Finisher: Neutral (`spinning_back_kick` launch), Sprint/Sneak (`ult_uppercut`), Air (`axe_kick` Slam), or **Back (`S`)** (`ninjatools:slide_kick` **Low Sweep**: 16t hitstun + Slowness IV right at your feet for jutsu/grab/heavy follow-ups, signaled via existing `NinjaNet.WHIFF` `1.0F`). Kenjutsu stays 4-hit.
- Files touched: `NinjaCombat.java`, `NinjaToolsClient.java`, `res/META-INF/mods.toml`, `res/META-INF/MANIFEST.MF`, `HANDOFF.md`. Backups in `old/{NinjaCombat,NinjaToolsClient}.java.4.316.0`. (Server + client both updated if multiplayer.)
- **Not yet tested in game.**

## 4.318.0 (2026-12-20, Gemini 4 Neon) — Tekken-style grounded Sidestep, Sidewalk & Sidestep Punish
- User tested `4.317.0` and confirmed M1s feel better; requested Tekken-style sidestepping.
- **Grounded tight Sidestep (`A`/`D` + Dash) & Backdash (`S` + Dash):** removed the hop (`vy = 0.22`), tightened to a crisp 4-tick grounded pivot-step (`STEP_SPEED = 0.82`, `STEP_COOLDOWN = 5`, curve `{1.22, 1.02, 0.72, 0.35}`) orbiting tightly around your locked target's flank (`min 2.1` blocks) with low foot-dust instead of chest smoke.
- **Tekken Sidewalk:** keeping `Dash` + `A`/`D` held after the initial sidestep smoothly continues circling around your locked opponent's flank (`SIDEWALK_SPEED = 0.44`, up to 18t).
- **Instant Tekken cancels:** pressing **Sneak (Guard)**, **Attack**, or **Jump** at any point during a Sidestep or Sidewalk brakes cleanly and cancels straight into Guard/Attack/Jump (`stopStep`).
- **Sidestep Punish (`NinjaCombat.java`):** evading an attack during a Sidestep arms `stepPunishUntil` (20t); your next melee hit lands a **SIDESTEP PUNISH!** (`1.25x` damage + `Hitstun.stun(12)` if unblocked).
- Files touched: `NinjaToolsClient.java`, `NinjaCombat.java`, `res/META-INF/mods.toml`, `res/META-INF/MANIFEST.MF`, `HANDOFF.md`. Backups in `old/{NinjaToolsClient,NinjaCombat}.java.4.317.0`. (Server + client both updated if multiplayer.)
- **Not yet tested in game.**

## 4.319.0 (2026-12-20, Gemini 4 Neon) — High-speed anime Flash-Step + 5-hit Taijutsu animation fix
- User tested `4.318.0`: Tekken sidestep/sidewalk was way too slow for Naruto speeds.
- Removed slow Tekken Sidewalk (`0.44`) and upgraded Ninja Step (`A`/`D`/`S` + Dash) to a **high-speed anime flash-step** (`STEP_SPEED = 1.65` scaling with Gates/Speed/Cloak, `STEP_TICKS = 5`, `STEP_COOLDOWN = 6`, wide lock-on orbit `2.4..12.0`, keeps instant Guard/Attack/Jump cancel and `SIDESTEP PUNISH!`).
- Fixed ShinobiCraft's Taijutsu item overriding our 5-hit barehanded M1 animations (`latest.log` showed `narutomod:right_jab` x3): `NinjaCombat.onAttack` now drives our full 5-hit `COMBO_ANIMS` whenever not holding a blade/sword.
- Files touched: `NinjaToolsClient.java`, `NinjaCombat.java`, `res/META-INF/mods.toml`, `res/META-INF/MANIFEST.MF`, `HANDOFF.md`. Backups in `old/{NinjaToolsClient,NinjaCombat}.java.4.318.0`. (Server + client both updated if multiplayer.)
- **Not yet tested in game.**

## 4.320.0 (2026-12-20, Gemini 4 Neon) — True Anime Flash Step (Shunshin)
- User tested `4.319.0`: pointed out a 5-tick velocity slide is not a real Flash Step.
- Turned Ninja Step (`A`/`D`/`S` + Dash) into a **true instant anime Flash Step (Shunshin)** (`NinjaCombat.flashStep`, encoded in existing `NinjaNet.DASH` as `-10 - atan2(sx, sz)` — no new packet):
  - Captures a real fading player-model afterimage (`NinjaNet.afterimage`, `BLUE_GHOST` in Lightning Mode) at departure + SC `swoosh` sound + wind/spark snap.
  - Collision-safe swept instant blink across 5.5–10 blocks (scales with movement speed/Gates/Cloak/Lightning; steps cleanly up/down 1-block ledges, stops before solid walls, zero ice-slide on arrival).
  - While Locked On (`H`), `A`/`D` snaps 75°–95° into the opponent's flank/blind-spot and `S` snaps straight back; `STEP_COOLDOWN = 8` (1 air Flash Step per jump), keeps 6t dodge window and `SIDESTEP PUNISH!`.
- Files touched: `NinjaToolsClient.java`, `NinjaCombat.java`, `res/META-INF/mods.toml`, `res/META-INF/MANIFEST.MF`, `HANDOFF.md`. Backups in `old/{NinjaToolsClient,NinjaCombat}.java.4.319.0`. (Server + client both updated if multiplayer.)
- **Not yet tested in game.**
