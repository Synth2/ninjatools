package net.homer.ninjatools;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Packets for NinjaCombat: the client tells the server it dashed, released a heavy punch, started a barrage, blinked or flickered; the server asks for screen shake. */
final class NinjaNet {
    /** Dashed: value 1 for a forward chakra dash, 0 for a ninja step. */
    static final byte DASH = 0;
    static final byte HEAVY = 1;
    static final byte BARRAGE = 3;
    static final byte SIXPATHS = 4;
    static final byte SHOOT = 5;
    /** Blink strike: value carries the target entity id (Float.intBitsToFloat). */
    static final byte BLINK = 6;
    /** An attack that hit nothing: blinks after a target you just launched (pursuit). */
    static final byte PURSUE = 7;
    /** Body flicker (Eight Gates open): value carries the target entity id, like BLINK. */
    static final byte FLICKER = 8;
    /** Double jump: the server resets fall damage and shows the puff to everyone. */
    static final byte DOUBLE_JUMP = 9;
    /** Leaf Hurricane: attack after a double jump, a spinning kick around you. */
    static final byte HURRICANE = 10;
    /** Grab: value carries the target entity id; you hold them a moment, then throw them where you look. */
    static final byte GRAB = 11;
    /** Dynamic Entry: sprint-jump attack, value carries the target entity id. */
    static final byte ENTRY = 12;
    /** Leaf Gale: sneak while sprinting, a slide kick that trips. */
    static final byte SLIDE = 13;
    /** Combo breaker: substitution out of a combo you're stuck in, for chakra. */
    static final byte BREAKER = 14;
    /** Awakening: below 25% health, once per life. */
    static final byte AWAKEN = 15;
    /** Chakra charge key held (value 1) or released (0). */
    static final byte CHARGE = 16;
    /** Tech recovery: jump right before landing after being launched. */
    static final byte TECH = 17;
    /** One M1 press during a jutsu clash struggle. */
    static final byte MASH = 18;
    /** Started charging a heavy punch (so a hit now is a counter hit). */
    static final byte HEAVY_CHARGE = 19;
    /** Super key: a full meter is the Ultimate, half a meter readies an EX move. */
    static final byte SUPER = 20;
    /** Flying Thunder God key: warp to your kunai or a marked enemy, whichever you face (else your newest kunai). */
    static final byte WARP = 21;
    /** Kaguya's dimensions (Rinnegan): 0 open / next world, 1 (sneaking) return. */
    static final byte DIMENSION = 22;
    /** Ultimates menu: value -1 asks for the list, -2 picks Auto, else picks that Ultimate (Ultimates). */
    static final byte ULTIMATES = 23;
    /** Modes menu: value -1 asks for the list, else switches that mode (Modes). */
    static final byte MODES = 24;
    /** Tailed beast cloak with a Rasengan: a chakra arm drives it into the enemy (value = their entity id bits). */
    static final byte ARM_RASENGAN = 25;
    /** A barehanded punch or kick swung (hit or miss): the whoosh (HitSounds.swing). */
    static final byte SWING = 26;
    /** Travel menu: value = the place's index in Travel.PLACES. */
    static final byte TRAVEL = 27;
    /** Chakra heal key held (value 1) or released (0): ChakraHeal. */
    static final byte HEAL = 28;
    /** Dojutsu wheel: value = inventory slot of the eye to wear, -1 = take your eyes off (DojutsuWheel). */
    static final byte DOJUTSU = 29;
    /** Cheats tab: asks which toggles are on (NinjaNet.toggles answers). */
    static final byte TOGGLES = 30;
    /** The Curse Mark key: Form 1, Form 2, off. */
    static final byte CURSEMARK = 31;
    /** The Karma key: Stage 1, Stage 2, off; with sneak, Karma Discharge. */
    static final byte KARMA = 32;
    /** A fresh tap of the forward key (W): a 3rd Strike style parry attempt. */
    static final byte PARRY = 33;
    /** Jumped off a wall in the air (the client moved you; this is for the kick's look and sound). */
    static final byte WALL_KICK = 34;
    /** Attack right after a wall kick at someone: a diving kick at them (value = their entity id). */
    static final byte WALL_DIVE = 35;
    /** The shadow clone assist key (value = aimed entity id, or -1: whoever you last hit); sneaking = hold. */
    static final byte CLONE_ASSIST = 36;
    /** A punch thrown before the fist recharged (the client whiffed it): no electric on the next one. */
    static final byte WHIFF = 37;
    /** The punch about to land was clicked on the beat (the client saw its attack indicator just fill): an electric. */
    static final byte ELECTRIC = 38;
    /** Rising Thunder Fist out of a crouch dash (value = target id, -1 = none); the _ELECTRIC one was just-framed. */
    static final byte RISING_FIST = 39;
    static final byte RISING_FIST_ELECTRIC = 40;
    /** Sneak + the Rising key: Dragon Rise, the invincible rising uppercut. */
    static final byte DRAGON_RISE = 41;
    /** Sprinting or airborne + the Rising key: Leaf Tornado, the travelling spin kick (the client moves you). */
    static final byte LEAF_TORNADO = 42;
    /** The Eye key: Izanagi; sneaking: Izanami (any Sharingan worn). */
    static final byte EYE = 43;
    /** Jutsu bar (JutsuBar): value = inventory slot of the release to cast (into your hand), -1 = done (item back). */
    static final byte CAST = 44;
    /** Jutsu bar: value = inventory slot of the release whose next jutsu to select. */
    static final byte CYCLE_RELEASE = 45;
    /** Mode slot keys: value 0/1 = slot, +2 if sneaking (Modes.slotKey). */
    static final byte MODE_KEY = 46;
    /** Modes menu 1 / 2 buttons: value = slot * 100 + mode id (Modes.assign). */
    static final byte MODE_SLOT = 47;
    /** Jutsu pouch: the client's active release (pouch index), so the server can keep e.g. Six Path's balls up. */
    static final byte ACTIVE_RELEASE = 48;
    /** Open the Jutsu Pouch inventory (button next to the inventory screen). */
    static final byte OPEN_POUCH = 49;
    /** Clans tab: value = clan id to join (its own id again = leave), -1 = just send me mine (Clans.select). */
    static final byte CLAN = 50;
    /** Eyes tab: side * 1000 + inventory index = put that eye in the slot; 3000 + side = take it out (EyeSlots.action). */
    static final byte EYE_SLOT = 51;
    /** Taijutsu tab: value = move id to turn on/off, -1 = just send me mine (Taijutsu.toggle). */
    static final byte TAIJUTSU = 52;
    /** Sneak + M1 in complete Kurama mode at someone (value = their entity id bits): KuramaSweep. */
    static final byte ARM_SWEEP = 53;

    record Action(byte kind, float value) {
    }

    /** A cooldown started, for the HUD; empty name = /resetcd cleared them. fixed = /resetcd doesn't touch this one. */
    record Cooldown(String name, int ticks, boolean fixed) {
    }

    /** A player's Curse Mark look: 0 none, else mark * 2 + form (Cursemark). */
    record CursemarkLook(int entity, int look) {
    }

    /** A blast orb for OrbClient. */
    record Orb(double x, double y, double z, float radius, int life, int style) {
    }

    /** The Cheats tab's ON/OFF bits (NinjaTools.toggleBits). */
    record Toggles(int bits) {
    }

    record Shake(float amount) {
    }

    /** Your tailed beast (0 = none) and whether its cloak is on, for the client side of the passives (BeastPassives). */
    record Beast(int tails, boolean cloak) {
    }

    /** Ends the client's dash right away (dash clash). */
    record StopDash() {
    }

    /** Ultimate hit-stop on screen (tint, cinema bars) for this many ticks; 0 = the punch lands (white flash). */
    /** Hitstun: you can't act for this many ticks (0 = free again). */
    record Stun(int ticks) {
    }

    record SlowMo(int ticks) {
    }

    /** A super's screen: kind 0 = dimmed (the power-up freeze), 1 = green speed lines streaking up; for ticks. */
    record SuperFx(int kind, int ticks) {
    }

    /** Copy this player (entity id) as it looks now, to show at this spot in delay ticks: an afterimage (Afterimages). */
    record Afterimage(int id, double x, double y, double z, int delay) {
    }

    /** Caught in a genjutsu for this many ticks: red screen with a spinning Sharingan. */
    record Tsukuyomi(int ticks, boolean victim, int caster) {
    }

    /** Baryon Mode on a player (ticks 0: off), and their beast's tails count, which picks the cloak drawn. */
    record BaryonAura(int entity, int ticks, int tails) {
    }

    /** A Gunbai Tornado's funnel, where it is this tick (TornadoClient). */
    record Tornado(int id, double x, double y, double z, float scale, boolean fire) {
    }

    /** Isobu's Water Spiral drawn round a spot (ground height y) for ticks (WaterSpiralClient). */
    record WaterSpiralFx(double x, double y, double z, int ticks) {
    }

    /** Matatabi's blue flame cat on an entity: phase (BlueCatPounce.FORM..END) starting now, facing yaw, gone in ticks (BlueCatClient). */
    record CatFx(int entity, int phase, float yaw, int ticks) {
    }

    /** A lava meteorite's flight, one point a tick, x y z after each other (VolcanoClient). */
    record MeteorFx(float[] path) {
    }

    /** Kotoamatsukami's moon behind the caster for ticks (KotoClient), with the eye close-up if eye. */
    record KotoFx(int caster, int ticks, boolean eye) {
    }

    /** One of Gyuki's tentacles round a spot (ground y), its base at angle (radians, atan2 z/x), for ticks (GyukiClient.addSingle). */
    record GyukiGrabFx(double x, double y, double z, float angle, int ticks) {
    }

    /** Your own motion, set on your side: a motion packet can't carry more than 3.9 blocks a tick (Byakugo's dive). */
    record SelfMotion(double x, double y, double z) {
    }

    /** The held Kamui swirl of a caster (entity id) at (x, y, z), sent every tick of the hold (KamuiClient.hold). */
    record KamuiHoldFx(int caster, double x, double y, double z, float radius) {
    }

    /** A Kamui swirl at (x, y, z), radius, for life ticks (KamuiClient). */
    record KamuiFx(double x, double y, double z, float radius, int life) {
    }

    /** Goemon's drawn fire wave from (x, y, z) along angle dir (GoemonClient). */
    record GoemonFx(double x, double y, double z, float dir) {
    }

    /** Byakugo's forehead seal shown (or not) on a player (ByakugoClient). */
    record ByakugoSeal(int id, boolean on) {
    }

    /** A chakra dash trail behind an entity for ticks (AirSliceClient.trail). */
    record DashTrail(int id, int ticks) {
    }

    /** Body Flicker streaks (FlickerClient): where, the body's size, vanishing or appearing. */
    record FlickerFx(double x, double y, double z, float width, float height, boolean appear) {
    }

    /** Celestial Air Slice light (AirSliceClient): kind MARK / LINE / STAR / ARC, two points (+ c for ARC), life. */
    record AirSliceFx(int kind, double x, double y, double z, double x2, double y2, double z2, double cx, double cy, double cz, int life) {
    }

    /** Hashirama's Wood Dragon round an entity (target id), dx dz = towards the caster (WoodDragonClient). */
    record WoodDragonFx(int target, double dx, double dz) {
    }

    /** A Divine Tree root bursting up at x y z (ground) for ticks, reaching for an entity (target id), or the trunk (-1) (DivineTreeClient). */
    record DivineTreeFx(int target, double x, double y, double z, int ticks) {
    }

    /** The Sword of Nunoboko's slash: from a point along (dx, dz), width, height, speed, life, range (NunobokoClient). */
    record NunobokoSlash(double x, double y, double z, double dx, double dz, float width, float height, float speed, int ticks, float range) {
    }

    /** Flying Thunder God: a flash at a (kind FtgClient.FLASH) or a kunai streak a -> b over ticks (STREAK). */
    record FtgFx(int kind, double x0, double y0, double z0, double x1, double y1, double z1, int ticks) {
    }

    /** Chakra Tail Sweep (KuramaSweepClient): owner's tails + claws on target, timed from arrival; on = false stops it. */
    record KuramaSweepFx(int owner, int target, boolean on) {
    }

    /** A jutsu clash between a and b: each side's jutsu (RasenganChidoriClient.RASENGAN/CHIDORI), ticks left of total, meeting point moved `lead` toward b. */
    record ClashFx(int a, int b, int aType, int bType, int left, int total, float lead) {
    }

    /** Electric Rising Fist presentation, sent once to observers and the caster. */
    record LeafKickFx(int caster, int kind, int ticks) {}
    record ChaseFx(int target, int mode, int ticks) {}
    record HdFx(int kind, int id, double x, double y, double z, float size) {}
    record Pouch(java.util.UUID owner, java.util.List<net.minecraft.world.item.ItemStack> stacks) {}

    record RisingFistFx(int caster, int target, boolean blocked) {}

    record EntityFlip(int id, int ticks) {
    }

    record MadaraUltFx(int id, int t, double x, double y, double z, float eye, float yaw, float ring, int yCut) {
    }

    record SpinFx(int id, int t, double x, double y, double z, float yaw, float reach, int yCut, int rgb, int susId) {
    }

    /** A Ten Tails host's form stage (TenTailsForms) for TenTailsLook. */
    /** The Yin-Yang Erasure's sphere (YinYangClient): caster id, centre, radius, darkness 0..1, phase, ultimate age. */
    record YinYangOrbFx(int caster, double x, double y, double z, float r, float dark, int phase, int age) {
    }

    /** A player's dojutsu slots (EyeSlots data: L, R, A active, K kept helmet, ML/MR missing) for EyeSlotsClient. */
    record EyeSlotsFx(int id, net.minecraft.nbt.CompoundTag data) {
    }

    /** The player's clan (Clans), for the Clans tab and the client-side Senju checks. */
    record ClanSync(int clan) {
    }

    /** Your taijutsu moves turned OFF (bit per Taijutsu id). */
    record TaijutsuSync(long off) {
    }

    /** Someone being erased (target id), or target -1: the ball went out at (x, y, z). */
    record YinYangEraseFx(int target, double x, double y, double z) {
    }

    /** Five Elements update (ElementPackClient): kind (ElementPack), cast id, age, two points, one number. */
    record ElemFx(int kind, int id, int age, double ax, double ay, double az, double bx, double by, double bz, float f) {
    }

    /** Yin-Yang Release: Eclipse (YinYangEclipseClient): caster id, caster position, ground point, age (-1 = cancelled). */
    record YinYangEclipseFx(int caster, double cx, double cy, double cz, double gx, double gy, double gz, int age) {
    }

    record TenTailsStage(int id, int stage) {
    }

    /** The stage 2 -> 3 pillar: 0 = charge starts, 1 = eruption (TenTailsLook). */
    record TenTailsPillar(int id, double x, double y, double z, int phase) {
    }

    /** Kaguya's giant Truth-Seeking Ball (GiantTsbClient): centre, radius, phase (GiantTsb.Phase), ticks in it, and the
     *  clash point (clash) or the caster's position. */
    record GiantTsbFx(int id, double x, double y, double z, float r, int phase, int t, double ox, double oy, double oz, boolean clash) {
    }

    record CleaverFx(int id, int phase, double ox, double oy, double oz, float dx, float dz, int yCut, double hx, double hy, double hz, float k, int rgb) {
    }

    record SusanooHandFx(int id, int phase, double sx, double sy, double sz, double hx, double hy, double hz, float k, float height, int rgb) {
    }

    record BandagedArms(List<UUID> ids) {
    }

    record LostArms(List<UUID> ids) {
    }

    record UbbrFx(int id, int phase, double x, double y, double z, float progress, float radius) {
    }

    record RasenFx(int id, int phase, double x, double y, double z, float dx, float dy, float dz, float progress, float size) {
    }

    record IndraFx(int id, int phase, double x, double y, double z, float dx, float dy, float dz, float pull, float size) {
    }

    record MeleeClashFx(int kind, double x, double y, double z, float ax, float az, int life, float ground, float bias) {
    }

    record PcBall(int id, double x, double y, double z, float radius, int phase, double dirX, double dirZ) {
    }

    /** Rasengan x Chidori's fusion round a spot: the Rasengan half toward (sideX, sideZ), growing from..to over ticks (RasenganChidoriClient). */
    record RcFusion(double x, double y, double z, double sideX, double sideZ, int ticks, float from, float to) {
    }

    /** A drawn Chidori bolt from one point to another, black or blue, for ticks (ChidoriLook). */
    record ChidoriBolt(double x0, double y0, double z0, double x1, double y1, double z1, int style, int ticks) {
    }

    /** The Rasengan's drill trail round someone it sent flying, for ticks (RasenganTrailClient). */
    record RasenganTrail(int entity, int ticks) {
    }

    /** Chomei round an entity: phase (ScaleDive.FORM..END) starting now, facing yaw, gone in ticks (ScaleDiveClient). */
    record ChomeiFx(int entity, int phase, float yaw, int ticks) {
    }

    /** Saiken's acid wave from a spot, toward dir (radians, atan2 z/x), for ticks (AcidFloodClient). */
    record AcidFloodFx(double x, double y, double z, float dir, int ticks) {
    }

    /** Kokuo round an entity: phase (BoilRam.FORM..END) starting now, facing yaw, gone in ticks (BoilRamClient). */
    record KokuoFx(int entity, int phase, float yaw, int ticks) {
    }

    /** A Boil Ram steam geyser at a spot (ground y) for ticks (BoilRamClient). */
    record GeyserFx(double x, double y, double z, int ticks) {
    }

    /** Gyuki's tentacles round a spot (ground height y) for ticks (GyukiClient). */
    record GyukiFx(double x, double y, double z, int ticks) {
    }

    /** Son Goku's lava column out of a crater (floor height y) for ticks (VolcanoClient). */
    record VolcanoFx(double x, double y, double z, int ticks) {
    }

    /** One of the cat's claw marks raking from (x0,y0,z0) to (x1,y1,z1), drawn for ticks (BlueCatClient). */
    record CatClaw(double x0, double y0, double z0, double x1, double y1, double z1, int ticks) {
    }

    /** Flow's aura on a player for ticks (0 = off), for everyone who can see them (FlowClient). */
    record FlowAura(int entity, int ticks) {
    }

    /** Sukunahikona: an entity's size (1 = normal) for ticks (Kokugan, BorutoClient). */
    record Shrink(int entity, float scale, int ticks) {
    }

    /** Karma Stage 2 marks on a player for ticks (0 = off), Kawaki's or Boruto's (Karma, BorutoClient). */
    record KarmaMarks(int entity, int ticks, boolean kawaki) {
    }

    record ChakraArms(int owner, int[] targets, int life, int extend, float width, int colour) {
    }

    record Genjutsu(int ticks) {
    }

    /** The Ultimates menu: your pick (-1 Auto) and the ones you can pick right now (bit per id). */
    /** available: a bit per Ultimate id (a long: 31 ids filled an int, and bit 31 made it negative = "no data yet"). */
    record UltimateList(int selected, long available) {
    }

    /** This player (entity id) is downed (KO) for this many more ticks; 0 = up again. Sent to everyone. */
    record Downed(int entity, int ticks) {
    }

    /** The Modes menu: the modes you can switch (bit per id) and the ones on. */
    record ModeList(int available, int active) {
    }

    /** Infinite Tsukuyomi: ticks the moon stays red, and ticks you dream (0 if you're awake); 0, 0 ends it. */
    record InfiniteDream(int moon, int dream) {
    }

    /** The players fused with Samehada right now (SharkForm), drawn as the fused Kisame. */
    record SharkPlayers(List<UUID> ids) {
    }

    /** The players in a Jashin ritual right now (Jashin), for Hidan's curse form over their skin. */
    record JashinPlayers(List<UUID> ids) {
    }

    /** The players in Six Paths Sage Mode right now (SixPaths), for the eyes on their faces. */
    /** Who is in Six Paths Sage Mode, and which of them also have the cloak on (stage 2). */
    record SagePlayers(List<UUID> ids, List<UUID> cloaked) {
    }

    /** The players who are Edo Tensei bodies right now (EdoTensei), for the cracks over their skin. */
    record EdoPlayers(List<UUID> ids) {
    }

    /** Teams menu: list / create / join (team name) / leave (Teams). */
    record TeamAction(byte op, String team) {
    }

    /** Teams menu: every team, and the one you're in ("" for none). */
    record TeamList(List<Teams.Entry> teams, String mine) {
    }

    /** Your Six Paths Seal gauge, 0-100, for the HUD bar under the meter. */
    record SealMeter(int value) {
    }

    /** Your super meter, 0-100, for the HUD bar. */
    record Meter(int value) {
    }

    /** Jutsu clash struggle on for this many ticks (0 = over): the client turns M1 into mashing. */
    record Struggle(int ticks) {
    }

    /** Hits in your current combo, for the on-screen counter. */
    record Combo(int hits) {
    }

    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(NinjaTools.MODID, "main"), () -> "1", v -> true, v -> true);

    private NinjaNet() {
    }

    static void init() {
        CHANNEL.registerMessage(0, Action.class,
                (m, buf) -> {
                    buf.writeByte(m.kind());
                    buf.writeFloat(m.value());
                },
                buf -> new Action(buf.readByte(), buf.readFloat()),
                (m, ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    ctx.get().enqueueWork(() -> {
                        if (player != null) {
                            NinjaCombat.onAction(player, m.kind(), m.value());
                        }
                    });
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(23, Beast.class,
                (m, buf) -> {
                    buf.writeInt(m.tails());
                    buf.writeBoolean(m.cloak());
                },
                buf -> new Beast(buf.readInt(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.beast(m.tails(), m.cloak()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, Shake.class,
                (m, buf) -> buf.writeFloat(m.amount()),
                buf -> new Shake(buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.shake(m.amount()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, Combo.class,
                (m, buf) -> buf.writeInt(m.hits()),
                buf -> new Combo(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.combo(m.hits()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, StopDash.class,
                (m, buf) -> {
                },
                buf -> new StopDash(),
                (m, ctx) -> {
                    ctx.get().enqueueWork(NinjaToolsClient::stopDash);
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, Meter.class,
                (m, buf) -> buf.writeInt(m.value()),
                buf -> new Meter(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.meter(m.value()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(16, Downed.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.ticks());
                },
                buf -> new Downed(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.downed(m.entity(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(17, EdoPlayers.class,
                (m, buf) -> {
                    buf.writeInt(m.ids().size());
                    for (UUID id : m.ids()) {
                        buf.m_130077_(id);
                    }
                },
                buf -> {
                    int n = buf.readInt();
                    List<UUID> ids = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        ids.add(buf.m_130259_());
                    }
                    return new EdoPlayers(ids);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.edoPlayers(m.ids()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(22, ModeList.class,
                (m, buf) -> {
                    buf.writeInt(m.available());
                    buf.writeInt(m.active());
                },
                buf -> new ModeList(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.modes(m.available(), m.active()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(21, InfiniteDream.class,
                (m, buf) -> {
                    buf.writeInt(m.moon());
                    buf.writeInt(m.dream());
                },
                buf -> new InfiniteDream(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> InfiniteTsukuyomiClient.set(m.moon(), m.dream()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(20, SharkPlayers.class,
                (m, buf) -> {
                    buf.writeInt(m.ids().size());
                    for (UUID id : m.ids()) {
                        buf.m_130077_(id);
                    }
                },
                buf -> {
                    int n = buf.readInt();
                    List<UUID> ids = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        ids.add(buf.m_130259_());
                    }
                    return new SharkPlayers(ids);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.sharkPlayers(m.ids()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(19, JashinPlayers.class,
                (m, buf) -> {
                    buf.writeInt(m.ids().size());
                    for (UUID id : m.ids()) {
                        buf.m_130077_(id);
                    }
                },
                buf -> {
                    int n = buf.readInt();
                    List<UUID> ids = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        ids.add(buf.m_130259_());
                    }
                    return new JashinPlayers(ids);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.jashinPlayers(m.ids()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(18, SagePlayers.class,
                (m, buf) -> {
                    for (List<UUID> list : List.of(m.ids(), m.cloaked())) {
                        buf.writeInt(list.size());
                        for (UUID id : list) {
                            buf.m_130077_(id);
                        }
                    }
                },
                buf -> {
                    List<List<UUID>> lists = new ArrayList<>();
                    for (int l = 0; l < 2; l++) {
                        int n = buf.readInt();
                        List<UUID> ids = new ArrayList<>();
                        for (int i = 0; i < n; i++) {
                            ids.add(buf.m_130259_());
                        }
                        lists.add(ids);
                    }
                    return new SagePlayers(lists.get(0), lists.get(1));
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.sagePlayers(m.ids(), m.cloaked()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(14, TeamAction.class,
                (m, buf) -> {
                    buf.writeByte(m.op());
                    buf.m_130072_(m.team(), 64);
                },
                buf -> new TeamAction(buf.readByte(), buf.m_130136_(64)),
                (m, ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    ctx.get().enqueueWork(() -> {
                        if (player != null) {
                            Teams.action(player, m.op(), m.team());
                        }
                    });
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(15, TeamList.class,
                (m, buf) -> {
                    buf.writeInt(m.teams().size());
                    for (Teams.Entry e : m.teams()) {
                        buf.m_130072_(e.name(), 64);
                        buf.m_130072_(e.display(), 128);
                        buf.writeInt(e.color());
                        buf.writeInt(e.members().size());
                        for (String member : e.members()) {
                            buf.m_130072_(member, 64);
                        }
                    }
                    buf.m_130072_(m.mine(), 64);
                },
                buf -> {
                    int n = buf.readInt();
                    List<Teams.Entry> teams = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        String name = buf.m_130136_(64);
                        String display = buf.m_130136_(128);
                        int color = buf.readInt();
                        int count = buf.readInt();
                        List<String> members = new ArrayList<>();
                        for (int j = 0; j < count; j++) {
                            members.add(buf.m_130136_(64));
                        }
                        teams.add(new Teams.Entry(name, display, color, members));
                    }
                    return new TeamList(teams, buf.m_130136_(64));
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.teams(m.teams(), m.mine()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(13, SealMeter.class,
                (m, buf) -> buf.writeInt(m.value()),
                buf -> new SealMeter(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.sealMeter(m.value()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(12, UltimateList.class,
                (m, buf) -> {
                    buf.writeInt(m.selected());
                    buf.writeLong(m.available());
                },
                buf -> new UltimateList(buf.readInt(), buf.readLong()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.ultimates(m.selected(), m.available()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(30, Stun.class,
                (m, buf) -> buf.writeInt(m.ticks()),
                buf -> new Stun(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.stun(m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(31, SuperFx.class,
                (m, buf) -> {
                    buf.writeInt(m.kind());
                    buf.writeInt(m.ticks());
                },
                buf -> new SuperFx(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.superFx(m.kind(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, SlowMo.class,
                (m, buf) -> buf.writeInt(m.ticks()),
                buf -> new SlowMo(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.slowMo(m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(7, Afterimage.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeInt(m.delay());
                },
                buf -> new Afterimage(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> Afterimages.add(m.id(), m.x(), m.y(), m.z(), m.delay() & 0xFFFF, (m.delay() & BLUE_GHOST) != 0,
                            (m.delay() & YELLOW_GHOST) != 0, (m.delay() & SMEAR_GHOST) != 0));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(8, Genjutsu.class,
                (m, buf) -> buf.writeInt(m.ticks()),
                buf -> new Genjutsu(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.genjutsu(m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(9, Tsukuyomi.class,
                (m, buf) -> {
                    buf.writeInt(m.ticks());
                    buf.writeBoolean(m.victim());
                    buf.writeInt(m.caster());
                },
                buf -> new Tsukuyomi(buf.readInt(), buf.readBoolean(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> TsukuyomiClient.start(m.ticks(), m.victim(), m.caster()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(10, ChakraArms.class,
                (m, buf) -> {
                    buf.writeInt(m.owner());
                    buf.m_130089_(m.targets());
                    buf.writeInt(m.life());
                    buf.writeInt(m.extend());
                    buf.writeFloat(m.width());
                    buf.writeInt(m.colour());
                },
                buf -> new ChakraArms(buf.readInt(), buf.m_130100_(), buf.readInt(), buf.readInt(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ChakraArmsClient.set(m.owner(), m.targets(), m.life(), m.extend(), m.width(), m.colour()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(24, Shrink.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeFloat(m.scale());
                    buf.writeInt(m.ticks());
                },
                buf -> new Shrink(buf.readInt(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> BorutoClient.shrink(m.entity(), m.scale(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(25, KarmaMarks.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.ticks());
                    buf.writeBoolean(m.kawaki());
                },
                buf -> new KarmaMarks(buf.readInt(), buf.readInt(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> BorutoClient.karma(m.entity(), m.ticks(), m.kawaki()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(26, Cooldown.class,
                (m, buf) -> {
                    buf.m_130070_(m.name());
                    buf.writeInt(m.ticks());
                    buf.writeBoolean(m.fixed());
                },
                buf -> new Cooldown(buf.m_130136_(64), buf.readInt(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> CooldownHud.set(m.name(), m.ticks(), m.fixed()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(27, Toggles.class,
                (m, buf) -> buf.writeInt(m.bits()),
                buf -> new Toggles(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.toggles(m.bits()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(28, Orb.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.radius());
                    buf.writeInt(m.life());
                    buf.writeInt(m.style());
                },
                buf -> new Orb(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> OrbClient.start(m.x(), m.y(), m.z(), m.radius(), m.life(), m.style()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(29, CursemarkLook.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.look());
                },
                buf -> new CursemarkLook(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.cursemark(m.entity(), m.look()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(34, Tornado.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.scale());
                    buf.writeBoolean(m.fire());
                },
                buf -> new Tornado(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> TornadoClient.update(m.id(), m.x(), m.y(), m.z(), m.scale(), m.fire()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(35, CatFx.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.phase());
                    buf.writeFloat(m.yaw());
                    buf.writeInt(m.ticks());
                },
                buf -> new CatFx(buf.readInt(), buf.readInt(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> BlueCatClient.cat(m.entity(), m.phase(), m.yaw(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(36, CatClaw.class,
                (m, buf) -> {
                    buf.writeDouble(m.x0());
                    buf.writeDouble(m.y0());
                    buf.writeDouble(m.z0());
                    buf.writeDouble(m.x1());
                    buf.writeDouble(m.y1());
                    buf.writeDouble(m.z1());
                    buf.writeInt(m.ticks());
                },
                buf -> new CatClaw(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> BlueCatClient.claw(m.x0(), m.y0(), m.z0(), m.x1(), m.y1(), m.z1(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(38, MeteorFx.class,
                (m, buf) -> {
                    buf.writeInt(m.path().length);
                    for (float f : m.path()) {
                        buf.writeFloat(f);
                    }
                },
                buf -> {
                    int n = Math.min(buf.readInt(), 3 * 400);
                    float[] path = new float[n];
                    for (int i = 0; i < n; i++) {
                        path[i] = buf.readFloat();
                    }
                    return new MeteorFx(path);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> VolcanoClient.meteor(m.path()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(52, KotoFx.class,
                (m, buf) -> {
                    buf.writeInt(m.caster());
                    buf.writeInt(m.ticks());
                    buf.writeBoolean(m.eye());
                },
                buf -> new KotoFx(buf.readInt(), buf.readInt(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> KotoClient.start(m.caster(), m.ticks(), m.eye()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(51, GyukiGrabFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.angle());
                    buf.writeInt(m.ticks());
                },
                buf -> new GyukiGrabFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> GyukiClient.addSingle(m.x(), m.y(), m.z(), m.angle(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(78, Pouch.class,
                (m, buf) -> {
                    buf.m_130077_(m.owner());
                    buf.writeInt(m.stacks().size());
                    for (net.minecraft.world.item.ItemStack st : m.stacks()) {
                        buf.m_130055_(st);
                    }
                },
                buf -> {
                    java.util.UUID owner = buf.m_130259_();
                    int n = buf.readInt();
                    java.util.List<net.minecraft.world.item.ItemStack> list = new java.util.ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        list.add(buf.m_130267_());
                    }
                    return new Pouch(owner, list);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> JutsuPouch.clientSync(m.owner(), m.stacks()));
                    ctx.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(77, HdFx.class,
                (m, buf) -> { buf.writeByte(m.kind()); buf.writeInt(m.id()); buf.writeDouble(m.x()); buf.writeDouble(m.y()); buf.writeDouble(m.z()); buf.writeFloat(m.size()); },
                buf -> new HdFx(buf.readByte(), buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> HeavenlyClient.message(m.kind(), m.id(), m.x(), m.y(), m.z(), m.size()));
                    ctx.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(76, ChaseFx.class,
                (m, buf) -> { buf.writeInt(m.target()); buf.writeByte(m.mode()); buf.writeByte(m.ticks()); },
                buf -> new ChaseFx(buf.readInt(), buf.readByte(), buf.readUnsignedByte()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.chase(m.target(), m.mode(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(75, LeafKickFx.class,
                (m, buf) -> { buf.writeInt(m.caster()); buf.writeByte(m.kind()); buf.writeByte(m.ticks()); },
                buf -> new LeafKickFx(buf.readInt(), buf.readByte(), buf.readUnsignedByte()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> LeafKickClient.update(m.caster(), m.kind(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(74, RisingFistFx.class,
                (m, buf) -> { buf.writeInt(m.caster()); buf.writeInt(m.target()); buf.writeBoolean(m.blocked()); },
                buf -> new RisingFistFx(buf.readInt(), buf.readInt(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ThunderFistClient.start(m.caster(), m.target(), m.blocked()));
                    ctx.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(73, EntityFlip.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeShort(m.ticks());
                },
                buf -> new EntityFlip(buf.readInt(), buf.readShort()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> FlipClient.flip(m.id(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(72, MadaraUltFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeShort(m.t());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.eye());
                    buf.writeFloat(m.yaw());
                    buf.writeFloat(m.ring());
                    buf.writeInt(m.yCut());
                },
                buf -> new MadaraUltFx(buf.readInt(), buf.readShort(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
                        buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> MadaraUltClient.update(m.id(), m.t(), m.x(), m.y(), m.z(), m.eye(), m.yaw(), m.ring(), m.yCut()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(71, SpinFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeShort(m.t());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.yaw());
                    buf.writeFloat(m.reach());
                    buf.writeInt(m.yCut());
                    buf.writeInt(m.rgb());
                    buf.writeInt(m.susId());
                },
                buf -> new SpinFx(buf.readInt(), buf.readShort(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
                        buf.readInt(), buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> TwinBladeSpinClient.update(m.id(), m.t(), m.x(), m.y(), m.z(), m.yaw(), m.reach(), m.yCut(), m.rgb(), m.susId()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(79, TenTailsStage.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeByte(m.stage());
                },
                buf -> new TenTailsStage(buf.readInt(), buf.readByte()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> TenTailsLook.stage(m.id(), m.stage()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(80, TenTailsPillar.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeByte(m.phase());
                },
                buf -> new TenTailsPillar(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readByte()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> TenTailsLook.pillar(m.id(), m.x(), m.y(), m.z(), m.phase()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(81, GiantTsbFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.r());
                    buf.writeByte(m.phase());
                    buf.writeInt(m.t());
                    buf.writeDouble(m.ox());
                    buf.writeDouble(m.oy());
                    buf.writeDouble(m.oz());
                    buf.writeBoolean(m.clash());
                },
                buf -> new GiantTsbFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readByte(),
                        buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> GiantTsbClient.update(m.id(), m.x(), m.y(), m.z(), m.r(), m.phase(), m.t(), m.ox(), m.oy(), m.oz(), m.clash()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(70, CleaverFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeByte(m.phase());
                    buf.writeDouble(m.ox());
                    buf.writeDouble(m.oy());
                    buf.writeDouble(m.oz());
                    buf.writeFloat(m.dx());
                    buf.writeFloat(m.dz());
                    buf.writeInt(m.yCut());
                    buf.writeDouble(m.hx());
                    buf.writeDouble(m.hy());
                    buf.writeDouble(m.hz());
                    buf.writeFloat(m.k());
                    buf.writeInt(m.rgb());
                },
                buf -> new CleaverFx(buf.readInt(), buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
                        buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> MountainCleaverClient.update(m.id(), m.phase(), m.ox(), m.oy(), m.oz(), m.dx(), m.dz(), m.yCut(), m.hx(), m.hy(),
                            m.hz(), m.k(), m.rgb()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(67, SusanooHandFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeByte(m.phase());
                    buf.writeDouble(m.sx());
                    buf.writeDouble(m.sy());
                    buf.writeDouble(m.sz());
                    buf.writeDouble(m.hx());
                    buf.writeDouble(m.hy());
                    buf.writeDouble(m.hz());
                    buf.writeFloat(m.k());
                    buf.writeFloat(m.height());
                    buf.writeInt(m.rgb());
                },
                buf -> new SusanooHandFx(buf.readInt(), buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> SusanooHandClient.update(m.id(), m.phase(), m.sx(), m.sy(), m.sz(), m.hx(), m.hy(), m.hz(), m.k(),
                            m.height(), m.rgb()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(68, BandagedArms.class,
                (m, buf) -> {
                    buf.writeInt(m.ids().size());
                    for (UUID id : m.ids()) {
                        buf.m_130077_(id);
                    }
                },
                buf -> {
                    int n = buf.readInt();
                    List<UUID> ids = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        ids.add(buf.m_130259_());
                    }
                    return new BandagedArms(ids);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.bandagedArms(m.ids()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(66, LostArms.class,
                (m, buf) -> {
                    buf.writeInt(m.ids().size());
                    for (UUID id : m.ids()) {
                        buf.m_130077_(id);
                    }
                },
                buf -> {
                    int n = buf.readInt();
                    List<UUID> ids = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        ids.add(buf.m_130259_());
                    }
                    return new LostArms(ids);
                },
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.lostArms(m.ids()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(65, UbbrFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeByte(m.phase());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.progress());
                    buf.writeFloat(m.radius());
                },
                buf -> new UbbrFx(buf.readInt(), buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> UltraBallClient.update(m.id(), m.phase(), m.x(), m.y(), m.z(), m.progress(), m.radius()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(64, RasenFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeByte(m.phase());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.dx());
                    buf.writeFloat(m.dy());
                    buf.writeFloat(m.dz());
                    buf.writeFloat(m.progress());
                    buf.writeFloat(m.size());
                },
                buf -> new RasenFx(buf.readInt(), buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> RasenshurikenClient.update(m.id(), m.phase(), m.x(), m.y(), m.z(), m.dx(), m.dy(), m.dz(), m.progress(), m.size()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(63, IndraFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeByte(m.phase());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.dx());
                    buf.writeFloat(m.dy());
                    buf.writeFloat(m.dz());
                    buf.writeFloat(m.pull());
                    buf.writeFloat(m.size());
                },
                buf -> new IndraFx(buf.readInt(), buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> IndraClient.update(m.id(), m.phase(), m.x(), m.y(), m.z(), m.dx(), m.dy(), m.dz(), m.pull(), m.size()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(62, MeleeClashFx.class,
                (m, buf) -> {
                    buf.writeByte(m.kind());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.ax());
                    buf.writeFloat(m.az());
                    buf.writeShort(m.life());
                    buf.writeFloat(m.ground());
                    buf.writeFloat(m.bias());
                },
                buf -> new MeleeClashFx(buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
                        buf.readShort(), buf.readFloat(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ClashClient.add(m.kind(), m.x(), m.y(), m.z(), m.ax(), m.az(), m.life(), m.ground(), m.bias()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(61, PcBall.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.radius());
                    buf.writeByte(m.phase());
                    buf.writeDouble(m.dirX());
                    buf.writeDouble(m.dirZ());
                },
                buf -> new PcBall(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readByte(),
                        buf.readDouble(), buf.readDouble()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ParentChildClient.update(m.id(), m.x(), m.y(), m.z(), m.radius(), m.phase(), m.dirX(), m.dirZ()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(60, SelfMotion.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                },
                buf -> new SelfMotion(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.selfMotion(m.x(), m.y(), m.z()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(83, YinYangOrbFx.class,
                (m, buf) -> {
                    buf.writeInt(m.caster());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.r());
                    buf.writeFloat(m.dark());
                    buf.writeByte(m.phase());
                    buf.writeInt(m.age());
                },
                buf -> new YinYangOrbFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
                        buf.readByte(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> YinYangClient.orb(m.caster(), m.x(), m.y(), m.z(), m.r(), m.dark(), m.phase(), m.age()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(86, EyeSlotsFx.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.m_130079_(m.data());
                },
                buf -> new EyeSlotsFx(buf.readInt(), buf.m_130260_()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> EyeSlotsClient.update(m.id(), m.data() == null ? new net.minecraft.nbt.CompoundTag() : m.data()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(88, KuramaSweepFx.class,
                (m, buf) -> {
                    buf.writeInt(m.owner());
                    buf.writeInt(m.target());
                    buf.writeBoolean(m.on());
                },
                buf -> new KuramaSweepFx(buf.readInt(), buf.readInt(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> KuramaSweepClient.set(m.owner(), m.target(), m.on()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(87, TaijutsuSync.class,
                (m, buf) -> buf.writeLong(m.off()),
                buf -> new TaijutsuSync(buf.readLong()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.taijutsuSynced(m.off()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(85, ClanSync.class,
                (m, buf) -> buf.writeByte(m.clan()),
                buf -> new ClanSync(buf.readByte()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.clanSynced(m.clan()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(90, ElemFx.class,
                (m, buf) -> {
                    buf.writeInt(m.kind());
                    buf.writeInt(m.id());
                    buf.writeInt(m.age());
                    buf.writeDouble(m.ax());
                    buf.writeDouble(m.ay());
                    buf.writeDouble(m.az());
                    buf.writeDouble(m.bx());
                    buf.writeDouble(m.by());
                    buf.writeDouble(m.bz());
                    buf.writeFloat(m.f());
                },
                buf -> new ElemFx(buf.readInt(), buf.readInt(), buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ElementPackClient.update(m.kind(), m.id(), m.age(), new net.minecraft.world.phys.Vec3(m.ax(), m.ay(), m.az()),
                            new net.minecraft.world.phys.Vec3(m.bx(), m.by(), m.bz()), m.f()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(89, YinYangEclipseFx.class,
                (m, buf) -> {
                    buf.writeInt(m.caster());
                    buf.writeDouble(m.cx());
                    buf.writeDouble(m.cy());
                    buf.writeDouble(m.cz());
                    buf.writeDouble(m.gx());
                    buf.writeDouble(m.gy());
                    buf.writeDouble(m.gz());
                    buf.writeInt(m.age());
                },
                buf -> new YinYangEclipseFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> YinYangEclipseClient.update(m.caster(), new net.minecraft.world.phys.Vec3(m.cx(), m.cy(), m.cz()),
                            new net.minecraft.world.phys.Vec3(m.gx(), m.gy(), m.gz()), m.age()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(84, YinYangEraseFx.class,
                (m, buf) -> {
                    buf.writeInt(m.target());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                },
                buf -> new YinYangEraseFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> YinYangClient.erase(m.target(), m.x(), m.y(), m.z()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(82, KamuiHoldFx.class,
                (m, buf) -> {
                    buf.writeInt(m.caster());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.radius());
                },
                buf -> new KamuiHoldFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> KamuiClient.hold(m.caster(), m.x(), m.y(), m.z(), m.radius()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(59, KamuiFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.radius());
                    buf.writeInt(m.life());
                },
                buf -> new KamuiFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> KamuiClient.add(m.x(), m.y(), m.z(), m.radius(), m.life()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(58, GoemonFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.dir());
                },
                buf -> new GoemonFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> GoemonClient.add(m.x(), m.y(), m.z(), m.dir()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(57, ByakugoSeal.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeBoolean(m.on());
                },
                buf -> new ByakugoSeal(buf.readInt(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ByakugoClient.set(m.id(), m.on()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(56, DashTrail.class,
                (m, buf) -> {
                    buf.writeInt(m.id());
                    buf.writeInt(m.ticks());
                },
                buf -> new DashTrail(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> AirSliceClient.trail(m.id(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(55, FlickerFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.width());
                    buf.writeFloat(m.height());
                    buf.writeBoolean(m.appear());
                },
                buf -> new FlickerFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readBoolean()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> FlickerClient.add(m.x(), m.y(), m.z(), m.width(), m.height(), m.appear()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(54, AirSliceFx.class,
                (m, buf) -> {
                    buf.writeInt(m.kind());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeDouble(m.x2());
                    buf.writeDouble(m.y2());
                    buf.writeDouble(m.z2());
                    buf.writeDouble(m.cx());
                    buf.writeDouble(m.cy());
                    buf.writeDouble(m.cz());
                    buf.writeInt(m.life());
                },
                buf -> new AirSliceFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> AirSliceClient.add(m.kind(), m.x(), m.y(), m.z(), m.x2(), m.y2(), m.z2(),
                            new net.minecraft.world.phys.Vec3(m.cx(), m.cy(), m.cz()), m.life()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(53, WoodDragonFx.class,
                (m, buf) -> {
                    buf.writeInt(m.target());
                    buf.writeDouble(m.dx());
                    buf.writeDouble(m.dz());
                },
                buf -> new WoodDragonFx(buf.readInt(), buf.readDouble(), buf.readDouble()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> WoodDragonClient.add(m.target(), m.dx(), m.dz()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(50, DivineTreeFx.class,
                (m, buf) -> {
                    buf.writeInt(m.target());
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeInt(m.ticks());
                },
                buf -> new DivineTreeFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> DivineTreeClient.add(m.target(), m.x(), m.y(), m.z(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(49, NunobokoSlash.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeDouble(m.dx());
                    buf.writeDouble(m.dz());
                    buf.writeFloat(m.width());
                    buf.writeFloat(m.height());
                    buf.writeFloat(m.speed());
                    buf.writeInt(m.ticks());
                    buf.writeFloat(m.range());
                },
                buf -> new NunobokoSlash(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
                        buf.readFloat(), buf.readFloat(), buf.readInt(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NunobokoClient.add(m.x(), m.y(), m.z(), m.dx(), m.dz(), m.width(), m.height(), m.speed(), m.ticks(),
                            m.range()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(48, FtgFx.class,
                (m, buf) -> {
                    buf.writeInt(m.kind());
                    buf.writeDouble(m.x0());
                    buf.writeDouble(m.y0());
                    buf.writeDouble(m.z0());
                    buf.writeDouble(m.x1());
                    buf.writeDouble(m.y1());
                    buf.writeDouble(m.z1());
                    buf.writeInt(m.ticks());
                },
                buf -> new FtgFx(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> FtgClient.add(m.kind(), m.x0(), m.y0(), m.z0(), m.x1(), m.y1(), m.z1(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(47, ClashFx.class,
                (m, buf) -> {
                    buf.writeInt(m.a());
                    buf.writeInt(m.b());
                    buf.writeInt(m.aType());
                    buf.writeInt(m.bType());
                    buf.writeInt(m.left());
                    buf.writeInt(m.total());
                    buf.writeFloat(m.lead());
                },
                buf -> new ClashFx(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> RasenganChidoriClient.clash(m.a(), m.b(), m.aType(), m.bType(), m.left(), m.total(), m.lead()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(46, RcFusion.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeDouble(m.sideX());
                    buf.writeDouble(m.sideZ());
                    buf.writeInt(m.ticks());
                    buf.writeFloat(m.from());
                    buf.writeFloat(m.to());
                },
                buf -> new RcFusion(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt(),
                        buf.readFloat(), buf.readFloat()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> RasenganChidoriClient.add(m.x(), m.y(), m.z(), m.sideX(), m.sideZ(), m.ticks(), m.from(), m.to()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(45, ChidoriBolt.class,
                (m, buf) -> {
                    buf.writeDouble(m.x0());
                    buf.writeDouble(m.y0());
                    buf.writeDouble(m.z0());
                    buf.writeDouble(m.x1());
                    buf.writeDouble(m.y1());
                    buf.writeDouble(m.z1());
                    buf.writeInt(m.style());
                    buf.writeInt(m.ticks());
                },
                buf -> new ChidoriBolt(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                        buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ChidoriLook.bolt(m.x0(), m.y0(), m.z0(), m.x1(), m.y1(), m.z1(), m.style(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(44, RasenganTrail.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.ticks());
                },
                buf -> new RasenganTrail(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> RasenganTrailClient.add(m.entity(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(43, ChomeiFx.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.phase());
                    buf.writeFloat(m.yaw());
                    buf.writeInt(m.ticks());
                },
                buf -> new ChomeiFx(buf.readInt(), buf.readInt(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> ScaleDiveClient.chomei(m.entity(), m.phase(), m.yaw(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(42, AcidFloodFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeFloat(m.dir());
                    buf.writeInt(m.ticks());
                },
                buf -> new AcidFloodFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> AcidFloodClient.add(m.x(), m.y(), m.z(), m.dir(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(40, KokuoFx.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.phase());
                    buf.writeFloat(m.yaw());
                    buf.writeInt(m.ticks());
                },
                buf -> new KokuoFx(buf.readInt(), buf.readInt(), buf.readFloat(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> BoilRamClient.ram(m.entity(), m.phase(), m.yaw(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(41, GeyserFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeInt(m.ticks());
                },
                buf -> new GeyserFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> BoilRamClient.geyser(m.x(), m.y(), m.z(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(39, GyukiFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeInt(m.ticks());
                },
                buf -> new GyukiFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> GyukiClient.add(m.x(), m.y(), m.z(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(37, VolcanoFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeInt(m.ticks());
                },
                buf -> new VolcanoFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> VolcanoClient.add(m.x(), m.y(), m.z(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(33, WaterSpiralFx.class,
                (m, buf) -> {
                    buf.writeDouble(m.x());
                    buf.writeDouble(m.y());
                    buf.writeDouble(m.z());
                    buf.writeInt(m.ticks());
                },
                buf -> new WaterSpiralFx(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> WaterSpiralClient.add(m.x(), m.y(), m.z(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(32, FlowAura.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.ticks());
                },
                buf -> new FlowAura(buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> FlowClient.set(m.entity(), m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(11, BaryonAura.class,
                (m, buf) -> {
                    buf.writeInt(m.entity());
                    buf.writeInt(m.ticks());
                    buf.writeInt(m.tails());
                },
                buf -> new BaryonAura(buf.readInt(), buf.readInt(), buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> BaryonClient.set(m.entity(), m.ticks(), m.tails()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, Struggle.class,
                (m, buf) -> buf.writeInt(m.ticks()),
                buf -> new Struggle(buf.readInt()),
                (m, ctx) -> {
                    ctx.get().enqueueWork(() -> NinjaToolsClient.struggle(m.ticks()));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    static void cooldown(ServerPlayer player, String name, int ticks, boolean fixed) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Cooldown(name, ticks, fixed));
    }

    static void orb(ServerPlayer player, net.minecraft.world.phys.Vec3 at, float radius, int life, int style) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Orb(at.f_82479_, at.f_82480_, at.f_82481_, radius, life, style));
    }

    static void kuramaSweep(ServerPlayer owner, int target, boolean on) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> owner), new KuramaSweepFx(owner.m_19879_(), target, on));
    }

    static void cursemark(ServerPlayer player, int look) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new CursemarkLook(player.m_19879_(), look));
    }

    static void toggles(ServerPlayer player, int bits) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Toggles(bits));
    }

    static void sendPouch(ServerPlayer player, java.util.List<net.minecraft.world.item.ItemStack> stacks) {
        java.util.List<net.minecraft.world.item.ItemStack> copy = new java.util.ArrayList<>();
        for (net.minecraft.world.item.ItemStack st : stacks) {
            copy.add(st.m_41777_());
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Pouch(player.m_20148_(), copy));
    }

    static void sendAction(byte kind, float value) {
        CHANNEL.sendToServer(new Action(kind, value));
    }

    static void combo(ServerPlayer player, int hits) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Combo(hits));
    }

    static void downed(ServerPlayer player, int ticks) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), new Downed(player.m_19879_(), ticks));
    }

    static void modes(ServerPlayer player, int available, int active) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ModeList(available, active | Modes.slotBits(player)));
    }

    static void infiniteTsukuyomi(ServerPlayer player, int moon, int dream) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new InfiniteDream(moon, dream));
    }

    /** Show the electric uppercut to everyone tracking its caster, including the caster. */
    static void leafKick(ServerPlayer caster, int kind, int ticks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> caster), new LeafKickFx(caster.m_19879_(), kind, ticks));
    }

    /** Heavenly Drill effects (HeavenlyClient) to everyone in this level within 600 blocks of `near`. */
    static void heavenly(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 near, int kind, int id, double x, double y, double z, float size) {
        HdFx msg = new HdFx(kind, id, x, y, z, size);
        for (ServerPlayer sp : level.m_6907_()) {
            if (sp.m_20182_().m_82557_(near) < 600.0D * 600.0D) CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), msg);
        }
    }

    /** Heavenly Drill: to the caster's own client only (MOVE: fly there at `size` blocks a tick). */
    static void heavenlySelf(ServerPlayer p, int kind, double x, double y, double z, float size) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new HdFx(kind, p.m_19879_(), x, y, z, size));
    }

    /** Pursuit flight for the chaser's own client (PursuitChase); mode STOP = land/brake. */
    static void chase(ServerPlayer p, int target, int mode, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new ChaseFx(target, mode, ticks));
    }

    static void risingFistFx(ServerPlayer caster, net.minecraft.world.entity.LivingEntity target, boolean blocked) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> caster),
                new RisingFistFx(caster.m_19879_(), target.m_19879_(), blocked));
    }

    /** Draw this entity flipped for observers and itself (Front Lotus). */
    static void flip(net.minecraft.world.entity.Entity e, int ticks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new EntityFlip(e.m_19879_(), ticks));
    }

    /** Madara's Perfect Susanoo Ultimate drawn (MadaraUltClient), to one viewer. */
    static void madaraUlt(ServerPlayer to, int id, int t, net.minecraft.world.phys.Vec3 at, float eye, float yaw, float ring, int yCut) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new MadaraUltFx(id, t, at.f_82479_, at.f_82480_, at.f_82481_, eye, yaw, ring, yCut));
    }

    /** Twin Blade Spin drawn (TwinBladeSpinClient), to one viewer. */
    static void spinFx(ServerPlayer to, int id, int t, net.minecraft.world.phys.Vec3 at, float yaw, float reach, int yCut, int rgb, int susId) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new SpinFx(id, t, at.f_82479_, at.f_82480_, at.f_82481_, yaw, reach, yCut, rgb, susId));
    }

    /** Mountain Cleaver drawn (MountainCleaverClient), to one viewer. */
    static void cleaverFx(ServerPlayer to, int id, int phase, net.minecraft.world.phys.Vec3 origin, net.minecraft.world.phys.Vec3 dir, int yCut,
                          net.minecraft.world.phys.Vec3 hand, float k, int rgb) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new CleaverFx(id, phase, origin.f_82479_, origin.f_82480_, origin.f_82481_,
                (float) dir.f_82479_, (float) dir.f_82481_, yCut, hand.f_82479_, hand.f_82480_, hand.f_82481_, k, rgb));
    }

    static void eyeSlots(ServerPlayer p, net.minecraft.nbt.CompoundTag data) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new EyeSlotsFx(p.m_19879_(), data));
    }

    static void eyeSlotsTo(ServerPlayer viewer, ServerPlayer of, net.minecraft.nbt.CompoundTag data) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new EyeSlotsFx(of.m_19879_(), data));
    }

    static void taijutsu(ServerPlayer to, long off) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new TaijutsuSync(off));
    }

    static void clan(ServerPlayer to, int clan) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new ClanSync(clan));
    }

    static void yinYangOrb(ServerPlayer to, int caster, net.minecraft.world.phys.Vec3 c, float r, float dark, int phase, int age) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new YinYangOrbFx(caster, c.f_82479_, c.f_82480_, c.f_82481_, r, dark, phase, age));
    }

    static void elemFx(ServerPlayer to, int kind, int id, int age, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, float f) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new ElemFx(kind, id, age, a.f_82479_, a.f_82480_, a.f_82481_, b.f_82479_, b.f_82480_,
                b.f_82481_, f));
    }

    static void yinYangEclipse(net.minecraft.server.level.ServerLevel level, int caster, net.minecraft.world.phys.Vec3 casterPos,
                               net.minecraft.world.phys.Vec3 ground, int age, double range) {
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(ground) < range || o.m_20182_().m_82554_(casterPos) < range) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), new YinYangEclipseFx(caster, casterPos.f_82479_, casterPos.f_82480_,
                        casterPos.f_82481_, ground.f_82479_, ground.f_82480_, ground.f_82481_, age));
            }
        }
    }

    static void yinYangErase(net.minecraft.server.level.ServerLevel level, int target, net.minecraft.world.phys.Vec3 at, double range) {
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < range) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), new YinYangEraseFx(target, at.f_82479_, at.f_82480_, at.f_82481_));
            }
        }
    }

    static void giantTsb(ServerPlayer to, int id, net.minecraft.world.phys.Vec3 c, float r, int phase, int t, net.minecraft.world.phys.Vec3 o,
                         boolean clash) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new GiantTsbFx(id, c.f_82479_, c.f_82480_, c.f_82481_, r, phase, t, o.f_82479_,
                o.f_82480_, o.f_82481_, clash));
    }

    static void tenTailsStage(ServerPlayer to, int id, int stage) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new TenTailsStage(id, stage));
    }

    static void tenTailsPillar(ServerPlayer to, int id, net.minecraft.world.phys.Vec3 at, int phase) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new TenTailsPillar(id, at.f_82479_, at.f_82480_, at.f_82481_, phase));
    }

    /** The Susanoo Hand Grab drawn (SusanooHandClient) for everyone within 96 of the hand. */
    static void susanooHand(net.minecraft.server.level.ServerLevel level, int id, int phase, net.minecraft.world.phys.Vec3 shoulder,
                            net.minecraft.world.phys.Vec3 hand, float k, float height, int rgb) {
        SusanooHandFx fx = new SusanooHandFx(id, phase, shoulder.f_82479_, shoulder.f_82480_, shoulder.f_82481_, hand.f_82479_, hand.f_82480_,
                hand.f_82481_, k, height, rgb);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(hand) < 96.0D) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    static void bandagedArms(ServerPlayer player, List<UUID> ids) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new BandagedArms(ids));
    }

    static void lostArms(ServerPlayer player, List<UUID> ids) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new LostArms(ids));
    }

    static void sharkPlayers(ServerPlayer player, List<UUID> ids) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SharkPlayers(ids));
    }

    static void jashinPlayers(ServerPlayer player, List<UUID> ids) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new JashinPlayers(ids));
    }

    static void sagePlayers(ServerPlayer player, List<UUID> ids, List<UUID> cloaked) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SagePlayers(ids, cloaked));
    }

    static void edoPlayers(ServerPlayer player, List<UUID> ids) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new EdoPlayers(ids));
    }

    static void teamAction(byte op, String team) {
        CHANNEL.sendToServer(new TeamAction(op, team));
    }

    static void teams(ServerPlayer player, List<Teams.Entry> teams, String mine) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new TeamList(teams, mine));
    }

    static void seal(ServerPlayer player, int value) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SealMeter(value));
    }

    static void ultimates(ServerPlayer player, int selected, long available) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new UltimateList(selected, available));
    }

    static void meter(ServerPlayer player, int value) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Meter(value));
    }

    static void stun(ServerPlayer player, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Stun(ticks));
    }

    static void slowMo(ServerPlayer player, int ticks) {
        if (player == null) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SlowMo(ticks));
    }

    /** An afterimage of the player where they are now, showing in delay ticks, for everyone who can see them (and themselves). */
    static void afterimage(ServerPlayer player, int delay) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Afterimage(player.m_19879_(), player.m_20185_(), player.m_20186_(), player.m_20189_(), delay));
    }

    /** Afterimage delay bit: a deep blue copy (a super's trail) instead of the faint one. */
    static final int BLUE_GHOST = 0x10000;
    /** Afterimage delay bit: Minato's golden Yellow Flash copy that lingers (Celestial Air Slice). */
    static final int YELLOW_GHOST = 0x20000;

    /** Afterimage delay bit: the Body Flicker's dark copy smearing into vertical streaks. */
    static final int SMEAR_GHOST = 0x40000;

    /** Where you vanish (before the teleport): the smearing copy and the black streaks, for everyone near. */
    static void flickerVanish(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Afterimage(player.m_19879_(), player.m_20185_(), player.m_20186_(), player.m_20189_(), SMEAR_GHOST));
        flickerFx(player, false);
    }

    /** Where you appear (after the teleport): a few streaks snapping into you. */
    static void flickerAppear(ServerPlayer player) {
        flickerFx(player, true);
    }

    private static void flickerFx(ServerPlayer player, boolean appear) {
        FlickerFx fx = new FlickerFx(player.m_20185_(), player.m_20186_(), player.m_20189_(), player.m_20205_(), player.m_20206_(), appear);
        for (ServerPlayer o : player.m_284548_().m_6907_()) {
            if (o.m_20182_().m_82554_(player.m_20182_()) < 64.0D) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    /** Sets the player's own motion on their side, past the 3.9 a motion packet allows. */
    static void selfMotion(ServerPlayer player, net.minecraft.world.phys.Vec3 v) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SelfMotion(v.f_82479_, v.f_82480_, v.f_82481_));
    }

    /** The Ultra-Big Ball Rasengan drawn (UltraBallClient) for everyone within `range`. */
    static void ubbrFx(net.minecraft.server.level.ServerLevel level, int id, int phase, net.minecraft.world.phys.Vec3 at, float progress,
                       float radius, double range) {
        UbbrFx fx = new UbbrFx(id, phase, at.f_82479_, at.f_82480_, at.f_82481_, progress, radius);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < range) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    /** The Ultra-Big Ball Rasenshuriken drawn (RasenshurikenClient) for everyone within `range`. */
    static void rasenFx(net.minecraft.server.level.ServerLevel level, int id, int phase, net.minecraft.world.phys.Vec3 at,
                        net.minecraft.world.phys.Vec3 dir, float progress, float size, double range) {
        RasenFx fx = new RasenFx(id, phase, at.f_82479_, at.f_82480_, at.f_82481_, (float) dir.f_82479_, (float) dir.f_82480_, (float) dir.f_82481_, progress, size);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < range) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    /** Indra's Arrow drawn (IndraClient) for everyone within `range`. */
    static void indraFx(net.minecraft.server.level.ServerLevel level, int id, int phase, net.minecraft.world.phys.Vec3 at,
                        net.minecraft.world.phys.Vec3 dir, float pull, float size, double range) {
        IndraFx fx = new IndraFx(id, phase, at.f_82479_, at.f_82480_, at.f_82481_, (float) dir.f_82479_, (float) dir.f_82480_, (float) dir.f_82481_, pull, size);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < range) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    /** A drawn melee clash effect (ClashClient) for everyone within 64; ground = NaN in the air. */
    static void clashFx(net.minecraft.server.level.ServerLevel level, int kind, net.minecraft.world.phys.Vec3 at,
                        net.minecraft.world.phys.Vec3 axis, int life, float ground, float bias) {
        MeleeClashFx fx = new MeleeClashFx(kind, at.f_82479_, at.f_82480_, at.f_82481_, (float) axis.f_82479_, (float) axis.f_82481_, life, ground, bias);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < 64.0D) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    /** To everyone within 128 of the spot. */
    static void kamui(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, float radius, int life) {
        KamuiFx fx = new KamuiFx(at.f_82479_, at.f_82480_, at.f_82481_, radius, life);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < 128.0D) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    /** The held Kamui swirl (KamuiAim), to everyone within 128 of the spot and to the caster. */
    static void kamuiHold(net.minecraft.server.level.ServerLevel level, int caster, net.minecraft.world.phys.Vec3 at, float radius) {
        KamuiHoldFx fx = new KamuiHoldFx(caster, at.f_82479_, at.f_82480_, at.f_82481_, radius);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_19879_() == caster || o.m_20182_().m_82554_(at) < 128.0D) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    static void goemon(ServerPlayer player, double x, double y, double z, float dir) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GoemonFx(x, y, z, dir));
    }

    static void byakugoSeal(ServerPlayer player, boolean on) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new ByakugoSeal(player.m_19879_(), on));
    }

    static void dashTrail(ServerPlayer player, int ticks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new DashTrail(player.m_19879_(), ticks));
    }

    static void yellowAfterimage(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Afterimage(player.m_19879_(), player.m_20185_(), player.m_20186_(), player.m_20189_(), YELLOW_GHOST));
    }

    /** A deep blue afterimage of the player where they are now (a super's dash and rise). */
    static void blueAfterimage(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Afterimage(player.m_19879_(), player.m_20185_(), player.m_20186_(), player.m_20189_(), BLUE_GHOST));
    }

    static void superFx(ServerPlayer player, int kind, int ticks) {
        if (player != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SuperFx(kind, ticks));
        }
    }

    static void genjutsu(ServerPlayer player, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Genjutsu(ticks));
    }

    /** Kotoamatsukami's moon for everyone who can see the caster; the eye close-up for the caster and the victim. */
    static void koto(ServerPlayer caster, net.minecraft.world.entity.LivingEntity target, int ticks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> caster), new KotoFx(caster.m_19879_(), ticks, false));
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> caster), new KotoFx(caster.m_19879_(), ticks, true));
        if (target instanceof ServerPlayer tp) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> tp), new KotoFx(caster.m_19879_(), ticks, true));
        }
    }

    static void tsukuyomi(ServerPlayer player, int ticks, boolean victim, int caster) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Tsukuyomi(ticks, victim, caster));
    }

    /** Baryon Mode's aura and horns on this player for everyone who can see them (ticks 0: off). */
    static void shrink(Entity entity, float scale, int ticks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), new Shrink(entity.m_19879_(), scale, ticks));
    }

    static void karma(ServerPlayer player, int ticks, boolean kawaki, int stage) {
        // The stage rides in the high bits of ticks (BorutoClient.karma splits them).
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new KarmaMarks(player.m_19879_(), ticks | stage << 16, kawaki));
    }

    static void tornado(ServerPlayer player, int id, double x, double y, double z, float scale, boolean fire) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Tornado(id, x, y, z, scale, fire));
    }

    static void waterSpiral(ServerPlayer player, double x, double y, double z, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new WaterSpiralFx(x, y, z, ticks));
    }

    static void meteor(ServerPlayer player, java.util.List<net.minecraft.world.phys.Vec3> path) {
        float[] xyz = new float[path.size() * 3];
        for (int i = 0; i < path.size(); i++) {
            xyz[i * 3] = (float) path.get(i).f_82479_;
            xyz[i * 3 + 1] = (float) path.get(i).f_82480_;
            xyz[i * 3 + 2] = (float) path.get(i).f_82481_;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new MeteorFx(xyz));
    }

    static void gyukiGrab(ServerPlayer player, double x, double y, double z, float angle, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GyukiGrabFx(x, y, z, angle, ticks));
    }

    /** To everyone within 96 of a. */
    static void airSlice(net.minecraft.server.level.ServerLevel level, int kind, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, int life) {
        airSlice(level, kind, a, b, net.minecraft.world.phys.Vec3.f_82478_, life);
    }

    /** AirSliceClient.HIDE: entity's body hidden for ticks (0 = shown), to everyone within 96 of them (and themselves). */
    static void airSliceHide(net.minecraft.world.entity.Entity e, int ticks) {
        AirSliceFx fx = new AirSliceFx(AirSliceClient.HIDE, e.m_19879_(), 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, ticks);
        for (ServerPlayer o : ((net.minecraft.server.level.ServerLevel) e.m_9236_()).m_6907_()) {
            if (o == e || o.m_20182_().m_82554_(e.m_20182_()) < 96.0D) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    /** To one player only (AirSliceClient.FLY: their own client flies them along the curve). */
    static void airSliceTo(ServerPlayer player, int kind, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b,
                           net.minecraft.world.phys.Vec3 c, int life) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new AirSliceFx(kind, a.f_82479_, a.f_82480_, a.f_82481_, b.f_82479_, b.f_82480_, b.f_82481_, c.f_82479_, c.f_82480_, c.f_82481_, life));
    }

    /** With a third point c (AirSliceClient.ARC: the curve a -> b passes through c). */
    static void airSlice(net.minecraft.server.level.ServerLevel level, int kind, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b,
                         net.minecraft.world.phys.Vec3 c, int life) {
        AirSliceFx fx = new AirSliceFx(kind, a.f_82479_, a.f_82480_, a.f_82481_, b.f_82479_, b.f_82480_, b.f_82481_, c.f_82479_, c.f_82480_, c.f_82481_, life);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(a) < 96.0D) {
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> o), fx);
            }
        }
    }

    static void woodDragon(ServerPlayer player, int target, double dx, double dz) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new WoodDragonFx(target, dx, dz));
    }

    static void divineTree(ServerPlayer player, int target, double x, double y, double z, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new DivineTreeFx(target, x, y, z, ticks));
    }

    static void nunobokoSlash(ServerPlayer player, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 dir, float width, float height,
                              float speed, int ticks, float range) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new NunobokoSlash(at.f_82479_, at.f_82480_, at.f_82481_, dir.f_82479_, dir.f_82481_, width, height, speed, ticks, range));
    }

    static void ftg(ServerPlayer player, int kind, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new FtgFx(kind, a.f_82479_, a.f_82480_, a.f_82481_, b.f_82479_, b.f_82480_, b.f_82481_, ticks));
    }

    static void clashFx(ServerPlayer player, int a, int b, int aType, int bType, int left, int total, float lead) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ClashFx(a, b, aType, bType, left, total, lead));
    }

    static void pcBall(ServerPlayer player, int id, net.minecraft.world.phys.Vec3 at, float radius, int phase, net.minecraft.world.phys.Vec3 dir) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new PcBall(id, at.f_82479_, at.f_82480_, at.f_82481_, radius, phase, dir.f_82479_, dir.f_82481_));
    }

    static void rcFusion(ServerPlayer player, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 side, int ticks, float from, float to) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new RcFusion(at.f_82479_, at.f_82480_, at.f_82481_, side.f_82479_, side.f_82481_, ticks, from, to));
    }

    static void chidoriBolt(ServerPlayer player, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to, int style, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new ChidoriBolt(from.f_82479_, from.f_82480_, from.f_82481_, to.f_82479_, to.f_82480_, to.f_82481_, style, ticks));
    }

    static void rasenganTrail(ServerPlayer player, int entity, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new RasenganTrail(entity, ticks));
    }

    static void chomei(ServerPlayer player, int entity, int phase, float yaw, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ChomeiFx(entity, phase, yaw, ticks));
    }

    static void acidFlood(ServerPlayer player, double x, double y, double z, float dir, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new AcidFloodFx(x, y, z, dir, ticks));
    }

    static void kokuo(ServerPlayer player, int entity, int phase, float yaw, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new KokuoFx(entity, phase, yaw, ticks));
    }

    static void geyser(ServerPlayer player, double x, double y, double z, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GeyserFx(x, y, z, ticks));
    }

    static void gyuki(ServerPlayer player, double x, double y, double z, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GyukiFx(x, y, z, ticks));
    }

    static void volcano(ServerPlayer player, double x, double y, double z, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new VolcanoFx(x, y, z, ticks));
    }

    static void catFx(ServerPlayer player, int entity, int phase, float yaw, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new CatFx(entity, phase, yaw, ticks));
    }

    static void catClaw(ServerPlayer player, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new CatClaw(from.f_82479_, from.f_82480_, from.f_82481_, to.f_82479_, to.f_82480_, to.f_82481_, ticks));
    }

    static void flowAura(ServerPlayer player, int ticks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new FlowAura(player.m_19879_(), ticks));
    }

    static void baryonAura(ServerPlayer player, int ticks) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new BaryonAura(player.m_19879_(), ticks, Baryon.tails(player)));
    }

    /** Kurama's chakra arms out of this player's back, reaching for these entities, for everyone who can see them. */
    static void beast(ServerPlayer player, int tails, boolean cloak) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Beast(tails, cloak));
    }

    static void chakraArms(ServerPlayer owner, int[] targets, int life, int extend, float width) {
        chakraArms(owner, targets, life, extend, width, 0);
    }

    static void chakraArms(ServerPlayer owner, int[] targets, int life, int extend, float width, int colour) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> owner),
                new ChakraArms(owner.m_19879_(), targets, life, extend, width, colour));
    }

    static void struggle(ServerPlayer player, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Struggle(ticks));
    }

    static void stopDash(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StopDash());
    }

    static void shake(Entity entity, float amount) {
        if (entity instanceof ServerPlayer player) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Shake(amount));
        }
    }
}
