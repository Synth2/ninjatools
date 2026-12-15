# Regular Wind Release Rasenshuriken — implemented 4.249.0

User approved both visuals and mechanics, anime style, regular Wind Release.

Implemented layered blue-white core, four sharp wind blades, hand charge and committed aimed throw; contact compression, expanding transparent cutting sphere, outward fading ribbons. Existing regular jutsu activation retained. Charge24 ticks, flight1.4 blocks/tick up to80 ticks, impact32 ticks with four capped damage pulses. No homing or extended hard stun. Server and all clients must update because the remake adds a registered entity type.

See HANDOFF.md for selector safeguards, timings, damage/radius formulas, tests and runtime checks. Build/package and pure logic tests pass; appearance and gameplay are not yet verified in Minecraft.

Preview SVG/PNG is an approved schematic storyboard, not game footage or an exact final shader rendering. Source tools/preview/regular_rasenshuriken_concept.py. The preview generator may regenerate its original proposal text if rerun.
