package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.Chakra;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityEightTrigrams;
import net.narutomod.entity.EntityHiraishin;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.item.ItemByakugan;
import net.narutomod.item.ItemEightGates;
import net.narutomod.item.ItemGunbai;
import net.narutomod.item.ItemJutsu;
import net.narutomod.procedure.ProcedureUtils;
import net.narutomod.item.ItemKunaiHiraishin;
import net.narutomod.taijutsu.TaijutsuCombat;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Barehanded close combat, inspired by JujutsuCraft:
 * - punch combos; the 4th hit is a finisher (sprinting or sneaking = uppercut, in the air = slam);
 *   hits on airborne targets keep you both up for juggles
 * - heavy punch: hold attack, release (client sends HEAVY); released mid-jump or sneaking it is a sky launcher (straight up); dash (a Storm chakra dash or ninja step, flown by the client) hits whoever you run into
 * - barrage: a flurry of alternating punches on everyone in front, ending in a knockback hit (client sends BARRAGE)
 * - guard by sneaking, perfect guard if timed right (stuns and readies a counter finisher);
 *   against a melee attacker it's a substitution: you poof away and reappear behind them
 * - blink strikes (client toggle): attack an enemy out of reach to teleport in front of it and hit;
 *   blinking to someone in the air holds you both up for an air combo
 * - pursuit: after a finisher or heavy punch launches someone, attack within a second to blink after them
 * - clash: two players punching each other at the same moment both get knocked back
 * - kick clash: a heavy punch released at someone charging their own heavy (or, sometimes, at a full-power one into a
 *   normal/hard sparring dummy) locks both into a back kick held at its peak (ShinobiCraft's animation, nearly stopped);
 *   both mash M1, and whoever mashed more kicks the other away (a close one blasts both apart)
 * - barrage clash: starting a barrage at someone already barraging you (or, sometimes, at a normal/hard dummy) locks
 *   both flurries together; same mashing, and the winner's barrage breaks through into its finisher
 * - counter hit: hitting someone in the middle of their own attack (just attacked, charging a heavy, dashing, barrage,
 *   Blitz) does more damage, staggers them and stops what they were doing
 * - punish: a heavy, barrage or Blitz that misses leaves you open; the next hit on you is a punish (more damage)
 * - throw tech: press grab right as you're grabbed (or grab each other at once) to break free
 * - super meter: fills as you deal and take damage; half (super key) makes the next heavy/barrage/Blitz EX, full is
 *   the Ultimate: an uppercut that sends the enemy in front sky high, a flicker up to them, and a punch that sends them
 *   flying where you look until they crash into something, which explodes; not affected by combo scaling
 * - momentum: a punch or kick thrown while moving fast (after a dash, at Gates speed) hits harder and sends them further
 * - combo scaling: after 3 hits in a row, each hit someone takes does 7% less, down to 35%
 * - dash clash: two players chakra dashing into each other collide in a shockwave and bounce apart; whoever hits the
 *   other first right after gets a free finisher
 * - Leaf Rising Wind: heavy punch while sprinting kicks them straight up (any charge)
 * - Lion's Barrage: after an uppercut, sky launcher or rising wind, attack (or swing at air) to appear above them,
 *   kick a few times and axe-kick them into the ground (crater shockwave)
 * - Front Lotus: grab someone in the air to wrap them up and piledrive them into the ground
 * - Hidden Lotus: the same grab with the 3rd Gate or higher open: kick them high, then pinball them around the sky: each
 *   hit sends them flying to the next point of a star, and you're already waiting where they're headed, leaving
 *   see-through afterimages of yourself (Afterimages); then drive them into the ground with the biggest crater
 * - Dynamic Entry: sprint-jump attack at an enemy for a flying kick that sends them far
 * - Leaf Gale: sneak while sprinting for a slide kick that trips whoever it hits
 * - blink strikes in the Gates knock back harder the more gates are open
 * - Gate assist: with the Eight Gates open, aimed moves lock on wider and reach further, and combo/pursuit windows
 *   are longer (10% more per gate), to keep up with the speed; the Eight Gates item in hand counts as barehanded
 * - Rising Rush: the barrage started in the air is a kick flurry carrying you both upward, the last kick launching
 *   them higher (opens the jutsu follow-up window / instant cast, and pursuit)
 * - afterimage dodge: for a split second after dashing, hits that land leave a smoke afterimage instead
 * - combo counter: hits you deal in quick succession are counted on screen (NinjaToolsClient)
 * - earth-splitting punch: a full-power heavy punch aimed at the ground cracks it in a line, launching everyone on it
 * - Eight Trigrams 64 Palms: with ShinobiCraft's trigram field up (Byakugan), punching someone: Neji's stance, then
 *   the actual 64 strikes (2, 4, 8, 16, 32, 64, faster each call), each lighting a chakra point on them, then a last
 *   palm blasts them away with their chakra points sealed
 * - Gentle Fist (Byakugan worn): combo punches drain the target's chakra, and the 4th hit seals their chakra points
 *   (chakra held at zero and jutsu items refused for a few seconds)
 * - jutsu follow-ups: after you launch someone (in the air, or up to 2s after they land), your jutsu charge 3x faster
 *   (stacking with /chargespeed, max 10x) and a jutsu hit on them is an AERIAL JUTSU: +50% damage and a crater
 * - instant cast: starting a jutsu mid-combo (a hit landed in the last 1.5s, or a follow-up window open) starts it
 *   already at half power, so a tap fires it right away; holding still charges on from there (NinjaTools)
 * - sparring dummies (Sparring) guard, dodge and tech against these moves
 * - kunai and swords count as barehanded: same moves, with slashes; a sword's combo is Kenjutsu's swings
 * - guard break: a heavy punch or Dynamic Entry against someone guarding breaks the guard and stuns them
 * - awakening (key): below 25% health, once per life: 15s of more damage, regeneration and chakra
 * - chakra charge (hold key): recover chakra fast, but you can't move or guard and a hit interrupts it
 * - tech recovery: jump right before landing after being launched to land on your feet, no crater or stun
 * - combo breaker (key): while being hit, spend 30% chakra to substitution away from your attacker
 * - the air slam (4th hit in the air) hits harder the higher you are above the ground, with a crater when they land
 * - other kits (Kits): Sharingan prediction, Sage Mode Frog Kata, cloak dash and chakra arm grab, chakra-enhanced body
 * - kit moves: Sharingan evasion (a hit sidestepped with an afterimage, every 8s); Sage Mode Giant Fist (a full heavy
 *   punch reaches 8 blocks, with a shockwave); tailed beast cloak Roar (combo breaker key: blasts everyone away and frees
 *   you, every 30s); Lightning Chakra Mode Lariat (heavy punch: lightning rush into a clothesline) and Liger Bomb (grab
 *   on the ground: lift them overhead and slam them down in a lightning blast); also in Lightning Chakra Mode: armor
 *   (punches on you do 20% less and shock the attacker), Flash Step (faster dash, longer dodge, lightning trail),
 *   Guillotine Drop (heavy in the air: heel drop from above, spiking them into a lightning crater), Lightning Fists
 *   (combo punches crackle, hit a bit harder and lock them up for a moment), and the barrage key on the ground does
 *   Lightning Oppression Horizontal (three heavy stepping chops, each hitting everyone in a wide arc and throwing them
 *   sideways) or, sprinting, Lightning Straight Rush (zip through enemy after enemy, punching each; with fewer enemies,
 *   back through the same ones from crossing angles; the last pass is a straight punch firing them forward)
 * - Sage Mode kits: Toad Frog Leap (air jump) and Frog Stomp (heavy during the leap: dive and a shockwave ring that
 *   launches everyone around), Snake Strikes (longer reach, combo hits reel them in) and Snake Shedding (combo breaker
 *   key: leave your skin behind and come out behind the attacker, ready to counter; no chakra, every 20s)
 * - Sharingan: Copy Wheel (a Lariat, Guillotine Drop, Giant Fist, Liger Bomb or Wood Pillar used on you is copied:
 *   your next heavy punch within 15s is that move) and Genjutsu Counter (a perfect guard traps the attacker in a
 *   genjutsu: frozen 1.5s, their screen red with ShinobiCraft's spinning Sharingan)
 * - ShinobiCraft's own sounds (narutomod:...) on the kit moves, with vanilla ones as fallback
 * - Flying Thunder God (warp key): instantly to your own Hiraishin kunai (flying or stuck) or an enemy you marked,
 *   picking the one closest to where you face (no aiming at it), else your newest kunai; arriving next to an enemy
 *   strikes them from behind. Punching someone while carrying Hiraishin kunai marks them until they die. With many
 *   kunai around, the one nearest the middle of your view wins (a little preference for closer ones).
 * - grab (key): hold the enemy in front of you for a moment, then throw them where you look
 * - wall bounce: someone launched by a finisher, heavy punch or throw who slams into a wall bounces off, stunned
 * - ground bounce: someone driven down by the air Slam or a Meteor Kick bounces back up off the crater, floating, so
 *   the combo goes on; once per GROUND_BOUNCE_EVERY (a second Slam right after just craters)
 * - Leaf Hurricane: attack after a double jump for a spinning kick that hits and knocks away everyone around you
 * - double jump: press jump again in the air (client side, the server resets fall damage)
 * - body flicker (key, needs ShinobiCraft's Eight Gates open): teleport behind the enemy you aim at, no hit;
 *   on someone in the air you both hang there for a moment, and pressing it again then is a meteor kick into the ground;
 *   on someone on the ground, pressing it again is Shadow of the Dancing Leaf: kick them up and follow into an air ambush
 * Big hits freeze the target for a few ticks (hit-stop) and shake the screen.
 * Moves play ShinobiCraft's own taijutsu animations (jab, hook, side kick, spinning back kick), synced to everyone nearby.
 * Works with ShinobiCraft's taijutsu punches too, since those also fire AttackEntityEvent and hurt with a player damage source.
 *
 * SRG names: m_21205_ getMainHandItem, m_36403_ getAttackStrengthScale, m_6144_ isShiftKeyDown,
 * m_7639_ getEntity, m_7640_ getDirectEntity, m_7270_ getSourcePosition, m_269533_ is(tag),
 * f_276146_ BYPASSES_SHIELD, m_20154_ getLookAngle, m_20182_ position, m_20184_/m_20256_/m_20334_ get/setDeltaMovement,
 * f_19864_ hurtMarked, m_8767_ sendParticles, m_6263_ playSound, m_5661_ displayClientMessage, m_130940_ withStyle,
 * m_7292_ addEffect, m_20270_ distanceTo, m_6084_ isAlive, m_5833_ isSpectator, m_20206_ getBbHeight,
 * m_82546_ subtract, m_82541_ normalize, m_82526_ dot, m_82490_ scale, m_82549_ add, m_165925_ horizontalDistanceSqr,
 * f_82479_/f_82480_/f_82481_ Vec3 x/y/z, m_20096_ onGround, m_183634_ resetFallDistance,
 * m_21133_ getAttributeValue, f_22281_ ATTACK_DAMAGE, m_269291_ damageSources, m_269075_ playerAttack, m_6469_ hurt,
 * m_21011_ swing, m_45976_ getEntitiesOfClass, m_20191_ getBoundingBox, m_82400_ inflate, m_146892_ getEyePosition,
 * m_7307_ isAlliedTo, f_19802_ invulnerableTime, m_6815_ getEntity(id), m_20205_ getBbWidth, m_82383_ AABB.move,
 * m_8055_ getBlockState, m_60795_ isAir, m_20183_ blockPosition, m_7495_ below, m_32010_ setPickUpDelay, f_41837_ OAK_LOG,
 * m_7967_ addFreshEntity, m_6021_ teleportTo, f_19789_ fallDistance, f_82478_ Vec3.ZERO, m_82386_ AABB.move(xyz), m_20142_ isSprinting, m_45756_ noCollision, f_8906_ connection, m_9774_ teleport, m_146909_ getXRot, m_5706_ attack.
 */
final class NinjaCombat {
    private static final org.apache.logging.log4j.Logger GUNBAI_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/gunbai");
    private static final org.apache.logging.log4j.Logger ARM_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/armbounce");
    private static final org.apache.logging.log4j.Logger CHASE_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/airchase");
    private static final org.apache.logging.log4j.Logger ELECTRIC_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/electric");
    private static final org.apache.logging.log4j.Logger PARRY_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/parry");
    private static final org.apache.logging.log4j.Logger GRIP_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/irongrip");
    private static final org.apache.logging.log4j.Logger FLOW_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/flow");
    /** Ticks allowed between punches before the combo drops. */
    private static final long COMBO_WINDOW = 30L;
    /** Wall Dive: how long after a wall kick, and how far (blocks) the target may be. */
    static final long WALL_DIVE_WINDOW = 15L;
    /** Rising Thunder Fist: reach (blocks), cooldown, and how long a whiff leaves you stuck (ticks). */
    static final double RISING_FIST_REACH = 4.0D;
    /** Toad Sage idle pose: ticks standing still before the arms cross. */
    private static final int IDLE_AFTER = 10;
    /** Dragon Rise: rising ticks, invincible ticks, landing recovery, cooldown. */
    private static final long DRAGON_RISE_TICKS = 10L;
    private static final long DRAGON_INVULN = 6L;
    private static final int DRAGON_RECOVERY = 14;
    private static final long DRAGON_COOLDOWN = 30L;
    /** Leaf Tornado: length (as the client's), a kick every this many ticks, at most this many per target, cooldown. */
    static final long TORNADO_TICKS = LeafKicks.TORNADO_LENGTH;
    private static final long TORNADO_COOLDOWN = 40L;
    private static final long RISING_FIST_COOLDOWN = 15L;
    private static final int RISING_FIST_WHIFF = 10;
    static final double WALL_DIVE_RANGE = 12.0D;
    private static final float[] COMBO_DAMAGE = {1.0F, 1.08F, 1.18F, 1.32F, 1.85F};
    /** Crisp target micro-hitstop (ticks) for combo hits 1-4 (no attacker Slowness-VII self-freeze). */
    private static final int[] COMBO_HITSTOP = {1, 1, 2, 2};
    private static final String[] COMBO_ANIMS = {"right_jab", "ninjatools:palm_strike_left", "right_hook", "side_kick", "spinning_back_kick"};
    /**
     * Electric (Tekken's just-frame): the next combo punch pressed right as your fist is fully recharged, no later
     * than this many ticks after, is a PERFECT hit: more damage, longer hit-stop, blue lightning.
     */
    /** Client side: the beat runs from the moment the attack indicator fills to this many ticks after. */
    static final int ELECTRIC_LATE = 8;
    /** A barehanded punch needs the fist this recharged to land (matches client 0.65 with lag headroom). */
    private static final float MASH_MIN_STRENGTH = 0.45F;
    /** Client sword recharge threshold (Kenjutsu); barehanded uses BAREHAND_MIN_STRENGTH for faster combo flow. */
    static final float CLIENT_MASH_MIN_STRENGTH = 0.85F;
    static final float BAREHAND_MIN_STRENGTH = 0.65F;
    private static final float ELECTRIC_DAMAGE = 1.5F;
    private static final int ELECTRIC_HITSTOP = 5;
    /** An electric: hitstun on them (ticks). */
    private static final int ELECTRIC_STUN = 16;
    /** A guard pressed this many ticks before a hit is a perfect guard... */
    private static final long PERFECT_WINDOW = 6L;
    /** ...unless the previous press was this recent (no spamming sneak). */
    private static final long PERFECT_SPAM_GAP = 15L;
    private static final long COUNTER_WINDOW = 30L;
    /** Parry (3rd Strike): W tapped at most this many ticks before a melee hit... */
    private static final long PARRY_WINDOW = 4L;
    /** ...a tap that parried nothing locks you out this much longer (a parry that worked doesn't: chain them). */
    private static final long PARRY_WHIFF_LOCK = 8L;
    /** How long the attacker is stuck after being parried; you only pause a moment, so you act first. */
    private static final int PARRIED_FREEZE = 10;
    private static final int PARRY_HITSTOP = 2;
    private static final ParticleOptions PARRY_BLUE = new DustParticleOptions(new Vector3f(0.3F, 0.6F, 1.0F), 1.4F);
    private static final float GUARD_DAMAGE = 0.3F;
    private static final long HEAVY_COOLDOWN = 20L;
    /** Long enough to cover a full homing chakra dash. */
    private static final long CHAKRA_DASH_HIT_TICKS = 22L;
    private static final long BARRAGE_TICKS = 30L;
    private static final long BARRAGE_COOLDOWN = 80L;
    private static final double BARRAGE_REACH = 3.2D;
    /** Barrage: how far in front targets are held, your push forward per tick, and the finisher's launch speed. */
    private static final double BARRAGE_HOLD = 1.6D;
    private static final double BARRAGE_WALK = 0.12D;
    private static final double BARRAGE_LAUNCH = 2.2D;
    /** Rising Rush: how fast you both rise during the kicks, and the last kick's launch up. */
    private static final double RISING_SPEED = 0.25D;
    private static final double RISING_LAUNCH = 1.6D;
    /** Blitz: from this gate on the barrage key is Blitz; lock-on range; hits at the 4th Gate (+1 per gate after). */
    private static final int BLITZ_GATE = 4;
    private static final double BLITZ_RANGE = 8.0D;
    private static final int BLITZ_BASE_STEPS = 5;
    /** Golden angle: each hit comes from a new side, never the same one twice in a row. */
    private static final float BLITZ_TURN = 137.5F;
    /** Blink strikes (Eight Gates style): how far away you can blink to a target, and ticks between blinks. */
    static final double BLINK_RANGE = 12.0D;
    private static final long BLINK_COOLDOWN = 4L;
    /** Blink strike knockback in the Gates: base plus this much per open gate (vanilla punch is about 0.4). */
    private static final double BLINK_KNOCKBACK = 0.4D;
    private static final double BLINK_KNOCKBACK_PER_GATE = 0.1D;
    /** Ticks after a launch during which an attack blinks after the target, and how far it may have flown. */
    private static final long PURSUIT_WINDOW = 40L;
    private static final double PURSUIT_RANGE = 24.0D;
    static final double FLICKER_RANGE = 24.0D;
    private static final long FLICKER_COOLDOWN = 30L;
    private static final double HURRICANE_RADIUS = 3.5D;
    private static final long HURRICANE_COOLDOWN = 40L;
    static final double GRAB_RANGE = 3.5D;
    private static final long GRAB_HOLD = 8L;
    private static final long GRAB_HOLD_HIRAISHIN = 20L;
    private static final long GRAB_COOLDOWN = 40L;
    /** How long a launched entity can still wall bounce, and how fast (blocks per tick) it must be flying. */
    private static final long BOUNCE_WINDOW = 40L;
    private static final double BOUNCE_SPEED = 0.45D;
    private static final long ENTRY_COOLDOWN = 40L;
    private static final double ENTRY_HIT_DIST = 3.2D;
    private static final org.apache.logging.log4j.Logger ENTRY_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/entry");
    /** Air Throw: hold ticks, fling speed (under the chakra dash's 2.0, so you can catch them), Air Chase window. */
    private static final int AIR_THROW_HOLD = 9;
    private static final double AIR_THROW_SPEED = 2.4D;
    private static final long AIR_THROW_FLY = 10L;
    private static final long AIR_CHASE_WINDOW = 40L;
    private static final int AIR_CHASE_STOP = 6;
    /** How close a chase dash must get (server positions) to catch them: generous, see tickChaseDash. */
    private static final double AIR_CHASE_REACH = 7.0D;
    /** Most ticks a Dynamic Entry flies before it's a miss (the client gives up at 14). */
    private static final long ENTRY_FLIGHT = 22L;
    static final double ENTRY_RANGE = 12.0D;
    private static final long SLIDE_TICKS = 8L;
    /**
     * Lion Combo: following close behind them as they rise, a hit on each of LION_HITS (alternating a kick from behind
     * and a kick from their flank), each sending them up faster (LION_RISE), then a punch down (LION_PUNCH) and the
     * heel drop (LION_DROP) back to the ground: the higher they were, the harder they land.
     */
    private static final long[] LION_HITS = {3L, 7L, 11L, 15L};
    private static final double[] LION_RISE = {0.7D, 0.95D, 1.2D, 1.45D};
    private static final long LION_PUNCH = 19L;
    private static final long LION_DROP = 23L;
    /** Front Lotus: rise together, then drive down on this tick. */
    private static final long LOTUS_DIVE = 8L;
    /** Front Lotus, reworked (user 2026-11-06): kick up, Shadow of the Dancing Leaf under them, bandage wrap, spinning pile driver. */
    private static final long LOTUS_SHADOW = 6L;
    private static final long LOTUS_WRAP = 13L;
    private static final long LOTUS_DRIVE = 23L;
    /** The pile driver: falling together this fast, spinning, until near the ground (or LOTUS_DRIVE_MAX ticks). */
    private static final double LOTUS_DRIVE_SPEED = 1.6D;
    private static final long LOTUS_DRIVE_MAX = 24L;
    /** Hidden Lotus: an M1 this close to a strike is a beat hit; the bandage yo-yo finish takes YOYO_TICKS; the Gates' cost. */
    private static final long HIDDEN_BEAT = 3L;
    /** The yo-yo, slowed so it reads (user: "I don't see a difference"): flung out, hanging, then yanked back over the rest. */
    private static final long YOYO_TICKS = 20L;
    private static final long YOYO_FLING = 6L;
    private static final long YOYO_HANG = 4L;
    private static final float HIDDEN_HEALTH_COST = 0.1F;
    /** Hidden Lotus: launch, then a hit every few ticks from all around, then the finishing dive. */
    private static final int HIDDEN_GATE = 3;
    private static final long HIDDEN_FIRST_HIT = 6L;
    private static final long HIDDEN_HIT_EVERY = 4L;
    private static final int HIDDEN_HITS = 7;
    private static final long HIDDEN_COOLDOWN = 200L;
    /**
     * Hidden Lotus pinball: each hit sends them to the next point of a star (radius, turn between points, how much
     * higher each point) around where the first hit landed, at most this fast; you appear this far behind them.
     */
    private static final double HIDDEN_STAR_RADIUS = 3.0D;
    private static final double HIDDEN_STAR_TURN = Math.toRadians(135.0D);
    private static final double HIDDEN_RISE = 0.25D;
    private static final double HIDDEN_MAX_SPEED = 2.5D;
    private static final double HIDDEN_SPOT = 1.4D;
    /** Kit moves: Sharingan evasion (cooldown, sidestep), Giant Fist reach, Roar (cooldown, radius, push), Lariat reach, Liger Bomb lift. */
    private static final long EVADE_COOLDOWN = 160L;
    private static final double EVADE_STEP = 2.5D;
    private static final double GIANT_FIST_REACH = 8.0D;
    private static final long ROAR_COOLDOWN = 600L;
    private static final double ROAR_RADIUS = 6.0D;
    private static final double ROAR_PUSH = 1.6D;
    private static final double LARIAT_REACH = 8.0D;
    private static final long LIGER_LIFT = 10L;
    /** Sage Mode: Frog Stomp dive speed, radius and launch; Snake Strike pull; shedding cooldown. */
    private static final double STOMP_DIVE = 2.8D;
    private static final double STOMP_RADIUS = 5.0D;
    private static final double STOMP_LAUNCH = 1.0D;
    private static final double SNAKE_PULL = 0.6D;
    private static final long SHED_COOLDOWN = 400L;
    /** Wood Sage Mode: pillar range from your eyes, height, how long it stands, catch radius; Root Bind hold. */
    private static final double PILLAR_RANGE = 12.0D;
    private static final int PILLAR_HEIGHT = 4;
    private static final long PILLAR_STANDS = 60L;
    private static final double PILLAR_CATCH = 1.5D;
    private static final int ROOT_TICKS = 40;
    /** Sharingan: how long a copied move stays ready, the copyable moves, Genjutsu Counter hold. */
    private static final long COPY_TICKS = 300L;
    private static final int COPY_LARIAT = 1;
    private static final int COPY_GUILLOTINE = 2;
    private static final int COPY_GIANT_FIST = 3;
    private static final int COPY_LIGER = 4;
    private static final int COPY_PILLAR = 5;
    private static final String[] COPY_NAMES = {"", "LARIAT", "GUILLOTINE DROP", "GIANT FIST", "LIGER BOMB", "WOOD PILLAR"};
    private static final int GENJUTSU_TICKS = 30;
    /** Flying Thunder God: range, how wide around your view counts as facing it (look dot), cooldown, strike reach. */
    private static final double WARP_RANGE = 64.0D;
    private static final double WARP_CONE = 0.5D;
    private static final long WARP_COOLDOWN = 10L;
    private static final double WARP_STRIKE_REACH = 3.0D;
    private static final double WARP_RASENGAN_REACH = 4.5D;
    /** Kick clash: how long their heavy must have charged, how long it lasts, mash lead for a win, dummy chance, spacing. */
    private static final long KICK_CLASH_MIN_CHARGE = 10L;
    private static final int KICK_CLASH_TICKS = 50;
    private static final int KICK_CLASH_DRAW = 2;
    private static final float KICK_CLASH_DUMMY_CHANCE = 0.5F;
    private static final double KICK_CLASH_SPACING = 0.8D;
    /** Where in the back kick to hold the pose (share of the animation), and the near-stopped play rate holding it. */
    private static final float KICK_PEAK = 0.5F;
    private static final float KICK_HOLD_RATE = 0.002F;
    /** Lightning Chakra Mode: armor (damage taken, shock at most this often), Flash Step extra dodge, Guillotine reach, Lightning Fists. */
    private static final float ARMOR_DAMAGE_TAKEN = 0.8F;
    private static final long SHOCK_EVERY = 10L;
    private static final long FLASH_STEP_DODGE = 6L;
    private static final double GUILLOTINE_REACH = 6.0D;
    private static final float LIGHTNING_FIST_DAMAGE = 1.1F;
    /** Lightning Oppression Horizontal: when each chop lands, the arc (look dot), reach, and the last chop's reach. */
    private static final long[] CHOP_AT = {0L, 8L, 18L};
    private static final double CHOP_ARC = -0.1D;
    private static final double CHOP_REACH = 4.0D;
    private static final double CHOP_LAST_REACH = 5.0D;
    /** Lightning Straight Rush: passes, ticks apart, range to the next target, landing past them, crossing angle, launch. */
    private static final int RUSH_PASSES = 5;
    private static final long RUSH_EVERY = 3L;
    private static final double RUSH_RANGE = 10.0D;
    private static final double RUSH_THROUGH = 2.0D;
    private static final double RUSH_CROSS = Math.toRadians(30.0D);
    private static final double RUSH_LAUNCH = 3.5D;
    /** Air ambush after a body flicker onto someone airborne: how long you both hang. */
    private static final long AMBUSH_TICKS = 25L;
    private static final long DODGE_TICKS = 5L;
    /** Hits more than this many ticks apart (scaled by gate assist) start a new combo count. */
    private static final long COUNT_WINDOW = 40L;
    /** Momentum: faster than this (blocks/tick; sprinting is about 0.28) hits get a bonus, up to these caps. */
    /** Counter hit: their own hit this recently counts as attacking. Heavy charge counts this long at most. */
    private static final long COUNTER_ATTACK_WINDOW = 4L;
    private static final long HEAVY_CHARGE_MAX = 80L;
    private static final float COUNTER_HIT_DAMAGE = 1.3F;
    private static final float PUNISH_DAMAGE = 1.4F;
    private static final float STEP_PUNISH_DAMAGE = 1.25F;
    private static final long WHIFF_WINDOW = 20L;
    /** Super meter: gained per point of damage dealt and taken, capped per hit so big hits don't fill it at once; EX costs half; EX damage. */
    private static final float METER_DEAL = 0.4F;
    private static final float METER_TAKE = 0.25F;
    private static final float METER_DEAL_MAX = 3.0F;
    private static final float METER_TAKE_MAX = 2.0F;
    private static final float EX_DAMAGE = 1.5F;
    private static final long EX_READY = 60L;
    /** Ultimate: uppercut launch, hit-stop before the sky punch, flight speed and time, crash explosion; damage in base hits. */
    private static final double ULT_LAUNCH = 2.6D;
    private static final int ULT_RISE_MAX = 30;
    private static final int ULT_HITSTOP = 8;
    private static final double ULT_FLY_SPEED = 3.0D;
    private static final int ULT_FLY_TICKS = 40;
    private static final int ULT_FALL_TICKS = 100;
    private static final float ULT_EXPLOSION = 4.0F;
    private static final float ULT_UPPERCUT_DAMAGE = 3.0F;
    private static final float ULT_PUNCH_DAMAGE = 6.0F;
    private static final double SUPER_RANGE = 10.0D;
    private static final double MOMENTUM_MIN_SPEED = 0.6D;
    private static final float MOMENTUM_MAX_BONUS = 0.4F;
    private static final double MOMENTUM_MAX_PUSH = 1.5D;
    /** Moving further than this in one tick is a teleport, not speed. */
    private static final double TELEPORT_STEP = 7.0D;
    private static final List<Freeze> PUSHES = new ArrayList<>();
    /**
     * Combo scaling: the first few hits someone takes in a row do full damage, then each one less, down to a floor, so a
     * long combo can't take a whole health bar. Counted on the one getting hit (any players hitting them), reset after
     * this long without being hit.
     */
    private static final int SCALING_FREE_HITS = 3;
    private static final float SCALING_PER_HIT = 0.07F;
    private static final float SCALING_FLOOR = 0.35F;
    private static final long SCALING_RESET = 30L;
    /** Per victim: hits taken in the current combo, and when the last one landed. */
    private static final Map<LivingEntity, long[]> COMBO_TAKEN = new WeakHashMap<>();
    private static final long CRACK_LENGTH = 12L;
    private static final long BREAKER_COOLDOWN = 200L;
    private static final double BREAKER_CHAKRA = 0.3D;
    /** Being hit within this many ticks counts as being in a combo, for the combo breaker. */
    private static final long BREAKER_WINDOW = 20L;
    private static final long GUARD_BREAK_TICKS = 30L;
    private static final long AWAKEN_TICKS = 300L;
    private static final float AWAKEN_DAMAGE = 1.3F;
    private static final double AWAKEN_HEALTH = 0.25D;
    /** Chakra charge: share of max chakra recovered per tick while holding the key. */
    /** Share of max chakra a tick of charging gives (nerfed 0.02 -> 0.006, user 2026-11-06: charge + heal looped forever). */
    private static final double CHARGE_PER_TICK = 0.006D;
    /** No charging or healing this soon after being hit (ChakraHeal uses it too). */
    static final long COMBAT_LOCK = 80L;
    private static final long TECH_COOLDOWN = 20L;
    /**
     * 64 Palms: the stance, then each call's strikes over its ticks (2, 4, 8, 16, 32, 64: faster and faster), a beat,
     * and the last palm; how long the struck chakra points keep glowing, and their chakra stays sealed.
     */
    private static final int PALMS = 64;
    private static final int[] PALM_CALLS = {2, 4, 8, 16, 32, 64};
    private static final int[] PALM_CALL_TICKS = {6, 6, 6, 7, 8, 10};
    private static final int PALM_STANCE = 16;
    private static final int PALM_BEAT = 6;
    private static final long PALM_GLOW = 60L;
    private static final long PALM_SEAL = 200L;
    private static final ParticleOptions CHAKRA_POINT = new DustParticleOptions(new Vector3f(0.4F, 0.9F, 1.0F), 0.6F);
    private static final ParticleOptions PALM_BLUR = new DustParticleOptions(new Vector3f(0.85F, 0.95F, 1.0F), 0.5F);
    /** Gentle Fist: share of the target's max chakra drained per combo punch, and how long sealed chakra points last. */
    private static final double GENTLE_DRAIN = 0.04D;
    private static final long SEAL_TICKS = 80L;
    /** Entities whose chakra points are sealed, until this game time. */
    private static final Map<LivingEntity, Long> SEALED = new WeakHashMap<>();
    /** Jutsu follow-up window: open while the target is airborne, and this long after it lands. */
    private static final long JUTSU_LANDED_TICKS = 40L;
    private static final long JUTSU_MAX_TICKS = 200L;
    static final int COMBO_CAST_MULT = 3;
    static final float INSTANT_CAST_POWER = 0.5F;
    private static final long INSTANT_CAST_WINDOW = 30L;
    private static final float AERIAL_JUTSU_DAMAGE = 1.5F;

    /** A target you launched: who launched it, when, and when it landed (-1 while airborne). */
    private static final class JutsuWindow {
        final ServerPlayer by;
        final long opened;
        long landed = -1L;

        JutsuWindow(ServerPlayer by, long opened) {
            this.by = by;
            this.opened = opened;
        }
    }

    private static final Map<LivingEntity, JutsuWindow> WINDOWS = new WeakHashMap<>();
    private static final double STRENGTH_CAP = 24.0D;
    /** Two players hitting each other within this many ticks clash. */
    private static final long CLASH_WINDOW = 5L;
    /** Dash clash: two chakra dashes this close and facing each other collide; frozen this long, then a window this long for the free hit. */
    private static final double DASH_CLASH_RANGE = 4.0D;
    private static final int DASH_CLASH_FREEZE = 14;
    private static final double DASH_CLASH_DUMMY_CHANCE = 0.5D;
    private static final long DASH_CLASH_WINDOW = 20L;

    static ForgeConfigSpec.BooleanValue enabled;

    private static final class State {
        int combo;
        long lastHit = -1000L;
        long pendingTick = -1L;
        int pendingStep;
        /** The pending combo hit is an electric; how many in a row. */
        boolean pendingElectric;
        int electrics;
        /** A punch whiffed for being too early since your last hit: no electric on the next one. */
        boolean mashed;
        long risingFistReadyAt;
        /** Dragon Rise: ready again at, rising until, invincible until, who it hit, waiting to land for its recovery. */
        long dragonReadyAt;
        long dragonUntil = -1000L;
        long dragonInvulnUntil = -1000L;
        final Set<LivingEntity> dragonHits = new java.util.HashSet<>();
        boolean dragonLanding;
        /** Leaf Tornado: ready again at, spinning until, hits so far per target, everyone it touched. */
        long tornadoReadyAt;
        /** Toad Sage idle pose: where you were last tick, ticks standing still, the pose is on. */
        Vec3 idleLastPos;
        int stillTicks;
        boolean idlePose;

        /** When the client said the coming punch is on the beat. */
        long electricClaimAt = -1000L;
        boolean wasGuarding;
        long guardStart = -1000L;
        /** Parry: when W was tapped (-1000 = used up), and no new try before parryLockUntil. */
        long parryAt = -1000L;
        long parryLockUntil;
        long prevGuardStart = -1000L;
        /** Dynamic Entry in flight: who at, until when. */
        LivingEntity entryTarget;
        long entryUntil;
        /** The flying kick in flight is a Wall Dive (off a wall), not Dynamic Entry. */
        boolean entryDive;
        double entryClosest;
        /** Last wall kick: a Wall Dive may follow until WALL_DIVE_WINDOW after it. */
        long wallKickAt = -1000L;
        /** guardStart of the press that already made a perfect guard: one press, one perfect guard. */
        long perfectUsedPress = -2000L;
        long counterUntil = -1L;
        long heavyReadyAt;
        long barrageStart = -1000L;
        long barrageReadyAt;
        boolean barrageAir;
        /** Lightning barrages: when the chops / the rush started (-1: not going), and who the rush hit. */
        long chopStart = -1L;
        int chopDone;
        long rushStart = -1L;
        long rushNextAt;
        int rushPass;
        LivingEntity rushLast;
        final Set<LivingEntity> rushHit = Collections.newSetFromMap(new WeakHashMap<>());
        long blinkReadyAt;
        long flickerReadyAt;
        long hurricaneReadyAt;
        LivingEntity grabbed;
        long grabUntil = -1L;
        /** Leaf Iron Grip: who you hold by the throat, since when. */
        LivingEntity grip;
        long gripStart;
        long grabReadyAt;
        LivingEntity lastTarget;
        LivingEntity pursuit;
        long pursuitUntil = -1L;
        /** The pursuit follows a launcher that sent them up, so it becomes a Lion's Barrage. */
        boolean pursuitLion;
        LivingEntity lion;
        long lionStart;
        LivingEntity lotus;
        /** Air Throw: who's held (then thrown), and who's flying from it that an Air Chase dash can catch. */
        LivingEntity airThrow;
        long airThrowStart;
        LivingEntity thrown;
        long thrownUntil;
        long thrownFlyUntil;
        Vec3 thrownFling;
        /** Air Chase: who is about to get stomped, and when the catch happened. */
        LivingEntity chase;
        long chaseStart;
        boolean chaseDash;
        long lotusStart;
        LivingEntity hidden;
        long hiddenStart;
        /** Front Lotus (4.245): started from the ground (kicked up first). Hidden Lotus: last M1 (beat hits). */
        boolean lotusFromGround;
        long lotusDriveStart = -1L;
        double lotusGround;
        double lotusHeight;
        long hiddenSwing = -1000L;
        int hiddenBeats;
        Vec3 yoyoFrom;
        long hiddenReadyAt;
        /** Hidden Lotus pinball: the star's center and current angle, and the target's flight until the next hit. */
        Vec3 hiddenCenter;
        double hiddenAngle;
        Vec3 hiddenFlight;
        long evadeReadyAt;
        long roarReadyAt;
        /** Liger Bomb: who's lifted overhead, since when. */
        LivingEntity liger;
        long ligerStart;
        long shockReadyAt;
        /** Frog Leap in the air (a heavy now is a Frog Stomp), the stomp's dive and its charge; shedding cooldown. */
        boolean frogLeap;
        long stompStart = -1L;
        float stompCharge;
        long shedReadyAt;
        /** Root Bind: who the roots hold, until when. */
        LivingEntity rooted;
        long rootedUntil;
        /** Sharingan Copy Wheel: the copied move (COPY_*, 0 for none) and until when it's ready. */
        int copiedMove;
        long copiedUntil;
        long warpReadyAt;
        /** The current dash is a Flash Step (Lightning Chakra Mode): a lightning trail behind it. */
        boolean flashStep;
        long dodgeUntil = -1L;
        long stepPunishUntil = -1L;
        long dummyClashRoll = -1L;
        long dashUntil = -1L;
        long backHeldTick = -1000L;
        float meter;
        int meterSent = -1;
        /** The Six Paths Seal's gauge (0 to 100), for Naruto and Sasuke: fills with the meter, SEAL_RATE as fast. */
        float seal;
        int sealSent = -1;
        long exReadyUntil = -1L;
        long exActiveUntil = -1L;
        /** The Ultimate's finishing hit is landing. */
        boolean superMode;
        /** Ultimate: its target, the current phase and when it started, flight direction, target's last position. */
        LivingEntity ult;
        int ultPhase;
        long ultStart;
        Vec3 ultDir;
        Vec3 ultLast;
        int ultStalled;
        long heavyChargeSince = -1000L;
        /** Kenjutsu flash cut: who it passed through, cut at flashAt (after you're past them), its charge. */
        java.util.List<LivingEntity> flashTargets = new java.util.ArrayList<>();
        long flashAt = -1000L;
        float flashCharge;
        /** Kenjutsu barrage: when it started (-1000 = none), heavy cleave or flurry, who it has hit. */
        long swordBarrageStart = -1000L;
        boolean swordBarrageHeavy;
        java.util.Set<LivingEntity> swordBarrageHits = new java.util.HashSet<>();
        /** Kenjutsu rising cut: when it started (-1000 = none), where, facing, who it carries. */
        long riseStart = -1000L;
        Vec3 riseOrigin = Vec3.f_82478_;
        Vec3 riseDir = new Vec3(0.0D, 0.0D, 1.0D);
        java.util.List<LivingEntity> riseTargets = new java.util.ArrayList<>();
        long whiffUntil = -1L;
        /** How fast this player is moving (blocks per tick, horizontal), decaying, for momentum hits. */
        double speed;
        Vec3 prevPos;
        /** The current dash is a forward chakra dash (not a ninja step). */
        boolean chakraDash;
        /** The chakra dash pose is held (until you stop or the dash window ends). */
        boolean dashPose;
        /** Tick of your last big hit (finisher, heavy, dash strike): only those get the cloak shockwave. */
        long lastBigHit = -1L;
        long dashStart;
        ServerPlayer clashWith;
        /** Set while this player lands a guard-breaking hit (heavy punch, Dynamic Entry). */
        boolean breaking;
        long guardBrokenUntil = -1L;
        boolean awakeningUsed;
        long awakenUntil = -1L;
        /** Flow (a rare comeback from a K.O.): used this life, lasts till, last dodge tick, which side the next one slips to. */
        boolean flowUsed;
        long flowUntil = -1L;
        long flowDodgeAt = -1L;
        boolean flowLeft;
        boolean charging;
        LivingEntity palms;
        long palmsStart;
        /** 64 Palms: the chakra points struck so far (offsets from the target's feet), glowing until palmGlowUntil. */
        final List<Vec3> palmPoints = new ArrayList<>();
        LivingEntity palmGlow;
        long palmGlowUntil;
        long techReadyAt;
        int hits;
        long lastCountedHit = -1000L;
        long lastHurtAt = -1000L;
        LivingEntity lastAttacker;
        long breakerReadyAt;
        long crackStart = -1000L;
        Vec3 crackOrigin;
        Vec3 crackDir;
        final Set<Entity> crackHits = Collections.newSetFromMap(new WeakHashMap<>());
        /** Blitz (barrage key from the 4th Gate): hits from every side around this target, then a slam from above. */
        LivingEntity blitz;
        long blitzStart;
        int blitzSteps;
        int blitzInterval;
        float blitzYaw;
        LivingEntity ambush;
        long ambushUntil = -1L;
        /** After a body flicker onto someone on the ground: flicker again to kick them up (Shadow of the Dancing Leaf). */
        LivingEntity shadow;
        long shadowUntil = -1L;
        long noFallUntil = -1L;
        long entryReadyAt;
        long slideUntil = -1L;
        final Set<Entity> slideHits = Collections.newSetFromMap(new WeakHashMap<>());
        final Set<LivingEntity> barrageHits = Collections.newSetFromMap(new WeakHashMap<>());
        final Set<Entity> dashHits = Collections.newSetFromMap(new WeakHashMap<>());
    }

    /** An entity held still until a game time (hit-stop), then optionally sent flying. */
    /** Crumple Blow: until when they're down, when it started, which way the blow slid them. */
    private record Crumple(long until, long start, Vec3 dir) {
    }

    private static final Map<LivingEntity, Crumple> CRUMPLES = new java.util.WeakHashMap<>();
    private static final org.apache.logging.log4j.Logger CRUMPLE_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/crumple");
    /** Down for 20 ticks, up to 36 at full charge (the "crumple" clip is 36 ticks). */
    private static final int CRUMPLE_TICKS = 20, CRUMPLE_EXTRA = 16;
    /** The blow slides them back (to ~2 blocks, so they show past you in F5) for this many ticks, then they're held. */
    private static final int CRUMPLE_SLIDE = 4;
    private static final double CRUMPLE_PUSH = 0.42D;
    private static final float CRUMPLE_HIT_DAMAGE = 1.25F;

    private record Freeze(Entity entity, long until, Vec3 launch) {
    }

    private static final Map<Player, State> STATES = new WeakHashMap<>();
    /** Flying Thunder God seals: who marked whom. They last until the marked one dies. */
    private record Mark(UUID by) {
    }

    private static final Map<LivingEntity, Mark> MARKS = new WeakHashMap<>();

    /** Two fighters locked in a back kick (or both barrages) against each other: a from one side of center along axis, b from the other. */
    private static final class KickClash {
        final LivingEntity a;
        final LivingEntity b;
        final long start;
        final Vec3 center;
        final Vec3 axis;
        /** A barrage clash: flurries instead of a held kick, and the barrage finisher for the winner. */
        boolean barrage;
        int mashA;
        int mashB;
        long lastMashA = -1L;
        long lastMashB = -1L;

        KickClash(LivingEntity a, LivingEntity b, long start, Vec3 center, Vec3 axis) {
            this.a = a;
            this.b = b;
            this.start = start;
            this.center = center;
            this.axis = axis;
        }
    }

    private static final List<KickClash> KICK_CLASHES = new ArrayList<>();
    /** Set while lightning armor shocks someone, so that hit doesn't set off armor itself. */
    private static boolean shocking;
    private static final List<Freeze> FREEZES = new ArrayList<>();

    /** An entity sent flying by a player, watched for hitting a wall. */
    private static final class Launch {
        final LivingEntity entity;
        final ServerPlayer by;
        final long until;
        Vec3 lastPos;
        Vec3 lastStep = Vec3.f_82478_;

        Launch(LivingEntity entity, ServerPlayer by, long until) {
            this.entity = entity;
            this.by = by;
            this.until = until;
            this.lastPos = entity.m_20182_();
        }
    }

    private static final List<Launch> LAUNCHES = new ArrayList<>();

    /** An entity driven into the ground: when it lands, a crater shockwave. */
    private record Spike(LivingEntity entity, ServerPlayer by, long until, float damage, double radius, boolean bounce) {
    }

    /** Ground bounce: one per this many ticks on the same target, so it can't loop. */
    private static final long GROUND_BOUNCE_EVERY = 80L;
    private static final Map<LivingEntity, Long> GROUND_BOUNCED = new java.util.WeakHashMap<>();

    private static final List<Spike> SPIKES = new ArrayList<>();

    private NinjaCombat() {
    }

    static void defineConfig(ForgeConfigSpec.Builder config) {
        enabled = config
                .comment("Barehanded combat: punch combos, heavy punch, guard by sneaking, perfect guard, dash key.")
                .define("fistCombat", true);
    }

    static void init() {
        // A grabber logging out mid-Iron Grip lets go (the victim's held pose is stopped; 4.306.1).
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                State st = STATES.get(p);
                if (st != null && st.grip != null) {
                    endGrip(p, st);
                }
            }
        });
        MinecraftForge.EVENT_BUS.addListener(NinjaCombat::onAttack);
        MinecraftForge.EVENT_BUS.addListener(NinjaCombat::onLivingAttack);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, net.minecraftforge.event.entity.living.LivingDeathEvent.class,
                NinjaCombat::onFlowDeath);
        MinecraftForge.EVENT_BUS.addListener(NinjaCombat::onLivingHurt);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, NinjaCombat::onComboScaling);
        MinecraftForge.EVENT_BUS.addListener(NinjaCombat::onKnockBack);
        MinecraftForge.EVENT_BUS.addListener(NinjaCombat::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(NinjaCombat::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(NinjaCombat::onUseSealed);
        DamageNumbers.init();
        Sparring.init();
        Hitstun.init();
        NinjaNet.init();
    }

    static String toggle() {
        boolean on = !enabled.get();
        enabled.set(on);
        enabled.save();
        return on ? "Fist combat ON (combos, hold attack for a heavy punch, sneak to guard, dash key R)." : "Fist combat OFF.";
    }

    private static State state(Player player) {
        return STATES.computeIfAbsent(player, p -> new State());
    }

    /** How many of the Eight Gates are open (0 if none, or ShinobiCraft can't tell). Works on the client too. */
    static int gates(LivingEntity e) {
        int g;
        try {
            g = ItemEightGates.getGatesOpened(e);
        } catch (RuntimeException ex) {
            g = 0;
        }
        // Baryon Mode fights like the 7th Gate (its 8th Gate tricks stay the Gates' own).
        boolean baryon = e instanceof ServerPlayer sp ? Baryon.active(sp) : clientBaryon.test(e);
        return baryon ? Math.max(g, Baryon.GATES) : g;
    }

    /** On a client: whether someone is in Baryon Mode (BaryonClient sets this; the server asks Baryon itself). */
    static java.util.function.Predicate<Entity> clientBaryon = e -> false;

    /** Gate assist: ranges and timing windows scale up by 10% per open gate. */
    static double assist(LivingEntity e) {
        return 1.0D + 0.1D * gates(e);
    }

    /**
     * Attack used to size Ninjatools moves: your attack without the Strength effect, plus at most STRENGTH_CAP of what
     * Strength adds. The Eight Gates give Strength up to level 349 (+1050 damage), which would make every multiplied
     * move a one-shot; this keeps Gates moves strong (+24 at most, the 4th Gate's bonus) without going absurd.
     */
    static float moveAttack(LivingEntity e) {
        double attack = e.m_21133_(Attributes.f_22281_);
        MobEffectInstance strength = e.m_21124_(MobEffects.f_19600_);
        if (strength != null) {
            double bonus = 3.0D * (strength.m_19564_() + 1);
            attack = attack - bonus + Math.min(bonus, STRENGTH_CAP);
        }
        return (float) Math.max(1.0D, attack);
    }

    /** A move's reach with gate assist. */
    static double reach(LivingEntity e, double base) {
        return base * assist(e);
    }

    /** Blink strikes reach much further in the Gates (taijutsu is all a gates user has): +4 blocks per gate, 40 at the 7th. */
    static double blinkRange(LivingEntity e) {
        return BLINK_RANGE + 4.0D * gates(e);
    }

    static boolean barehanded(Player player) {
        return !player.m_5833_() && (player.m_21205_().m_41619_() || player.m_21205_().m_41720_() instanceof ItemEightGates.RangedItem
                || holdingBlade(player) || holdingLightningMode(player) || Shurikenjutsu.holding(player) || holdingGunbai(player));
    }

    /** Madara's gunbai in hand (not thrown out on its chain): he fights with it, so the fist combos stay on. */
    static boolean holdingGunbai(Player player) {
        return player.m_21205_().m_41720_() instanceof ItemGunbai.RangedItem gunbai && !gunbai.isThrown(player.m_21205_());
    }

    /** The Lightning Release item in hand with Lightning Chakra Mode on: you fight with your fists, like the Raikage. */
    private static boolean holdingLightningMode(Player player) {
        try {
            return player.m_21205_().m_41720_() == ItemJutsu.JutsuEnum.Type.RAITON.getItem() && Kits.lightningMode(player);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * A weapon in hand (sword, kunai, shuriken, Madara's gunbai): no electrics with it, only fists get them (user
     * 2026-11-14: "weapons shouldnt be able to do electrics"). The Eight Gates and Taijutsu items count as fists.
     */
    static boolean weaponInHand(Player player) {
        return holdingBlade(player) || Kenjutsu.holding(player) || Shurikenjutsu.holding(player) || holdingGunbai(player);
    }

    /** A ShinobiCraft kunai or any sword in the main hand: taijutsu works with it, with slashes (kenjutsu). */
    static boolean holdingBlade(Player player) {
        if (player.m_21205_().m_41720_() instanceof SwordItem || Kenjutsu.shinobiCraftSword(player)) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(player.m_21205_().m_41720_());
        return id != null && id.m_135827_().equals("narutomod") && id.m_135815_().contains("kunai");
    }

    /** Guarding against this hit (sneaking, facing it): it's blocked, so no hitstun (it's blockstun, you keep guarding). */
    static boolean blocks(Entity e, DamageSource source) {
        return e instanceof Player p && guarding(p) && inFront(p, source);
    }

    private static boolean guarding(Player player) {
        return enabled.get() && barehanded(player) && player.m_6144_() && now(player) > state(player).guardBrokenUntil
                && !state(player).charging && !Hitstun.stunned(player);
    }

    private static long now(Entity e) {
        return e.m_9236_().m_46467_();
    }

    // ---- punches -------------------------------------------------------------------------------

    /** Entities hit by barehanded combo hits 1-4 this tick: tighten vanilla knockback so targets stay in combo range. */
    private static final Map<LivingEntity, Long> TIGHT_KB = new WeakHashMap<>();

    /** This attack is ShinobiCraft's biju cloak lunge hitting for you, not a click. */
    private static boolean fromCloakLunge() {
        return StackWalker.getInstance().walk(f -> f.anyMatch(e -> e.getClassName().equals("net.narutomod.item.ItemBijuCloak")));
    }

    private static void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (!(player instanceof ServerPlayer) || !enabled.get() || !barehanded(player)
                || !(event.getTarget() instanceof LivingEntity)) {
            return;
        }
        if (LeafKicks.busy(player) || PursuitChase.busy((ServerPlayer) player)) {
            event.setCanceled(true);
            return;
        }
        // No mashing: a punch thrown before your fist has recharged (a quarter second) whiffs, and starts the
        // recharge over, so clicking faster lands fewer punches, not more. The client whiffs them by what its attack
        // indicator shows (NinjaToolsClient.onClickInput); this looser check is only a backstop against lag tricks.
        float strength = player.m_36403_(0.5F);
        if (strength < MASH_MIN_STRENGTH) {
            event.setCanceled(true);
            return;
        }
        // Tailed beast form: ShinobiCraft's cloak lunge (ItemBijuCloak.applyEffects) hits whatever you swung at
        // itself, 2-3 ticks after the swing, on top of your own punch: one click = two hits (user 2026-11-12).
        // Its hit is dropped only when your own punch already landed on that target on that same swing; when your
        // punch missed (target farther away) SC's lunge hit goes through as it always did.
        if (Kits.cloak(player) && fromCloakLunge()) {
            State cs = state(player);
            net.minecraft.nbt.CompoundTag lunge = player.getPersistentData().m_128469_("lungeAttackData");
            long swingAt = now(player) - lunge.m_128451_("attackTime") - 4L;
            boolean landed = cs.lastTarget == event.getTarget() && cs.lastHit >= swingAt;
            ELECTRIC_LOG.info("cloak lunge hit {} (your punch {}t ago, lunge {}t)", landed ? "DROPPED" : "kept",
                    now(player) - cs.lastHit, lunge.m_128451_("attackTime"));
            if (landed) {
                event.setCanceled(true);
                return;
            }
        }
        State s = state(player);
        long now = now(player);
        if (s.palms == null && event.getTarget() instanceof LivingEntity palmTarget && trigramsUp(player)) {
            event.setCanceled(true);
            s.palms = palmTarget;
            s.palmsStart = now;
            player.m_5661_(Component.m_237113_("EIGHT TRIGRAMS...").m_130940_(ChatFormatting.AQUA), true);
            return;
        }
        if (s.palms != null) {
            event.setCanceled(true);
            return;
        }
        if (event.getTarget() instanceof ServerPlayer other && clash((ServerPlayer) player, s, other, now)) {
            event.setCanceled(true);
            return;
        }
        // First hit after a dash clash: the free finisher is yours, the other player's chance is gone.
        if (s.clashWith != null && now <= s.counterUntil) {
            State o = STATES.get(s.clashWith);
            if (o != null && o.clashWith == player) {
                o.counterUntil = -1L;
                o.clashWith = null;
            }
        }
        s.clashWith = null;
        s.lastTarget = (LivingEntity) event.getTarget();
        if (now - s.lastHit > COMBO_WINDOW * assist(player)) {
            s.combo = 0;
            s.electrics = 0;
        }
        // Electric combo punches ("perfect M1s", on the beat) were removed in 4.299.0 (user: too strong).
        s.pendingElectric = false;
        s.mashed = false;
        s.electricClaimAt = -1000L;
        s.electrics = s.pendingElectric ? s.electrics + 1 : 0;
        boolean sword = Kenjutsu.holding(player);
        int maxCombo = sword ? 4 : COMBO_DAMAGE.length;
        s.combo = now <= s.counterUntil ? maxCombo : s.combo + 1;
        s.counterUntil = -1L;
        s.lastHit = now;
        s.pendingTick = now;
        // Combo punches come faster than Minecraft's hurt invincibility (half a second): without this a punch weaker
        // than the one before it (after an electric, or a new combo right after a finisher) did nothing at all.
        ((LivingEntity) event.getTarget()).f_19802_ = 0;
        s.pendingStep = s.combo;
        // With the Taijutsu item ShinobiCraft already animates clicks itself, but its chain counts on its own and
        // drifts from our combo, so we drive our 5-hit string cleanly.
        if (sword) {
            // Kenjutsu: ShinobiCraft's sword swings, cutting through everyone in front.
            Kenjutsu.swing((ServerPlayer) player, s.combo, (LivingEntity) event.getTarget());
        } else if (!holdingBlade(player) || !freshPunch(player)) {
            // Always drive our full 5-hit barehanded string even when ShinobiCraft's Taijutsu item is equipped.
            String clip = !player.m_20096_() && s.combo == 4 ? "ninjatools:rising_kick" : COMBO_ANIMS[s.combo - 1];
            animate(player, clip, 1.0F);
        }
        if (holdingGunbai(player)) {
            GUNBAI_LOG.info("{} gunbai combo hit {} on {}", player.m_7755_().getString(), s.combo, event.getTarget().m_7755_().getString());
        }
        if (holdingBlade(player) && !sword) {
            Entity t = event.getTarget();
            hitFx(((ServerLevel) t.m_9236_()), ClashClient.HIT_MED, t.m_20185_(), t.m_20186_() + t.m_20206_() * 0.6D, t.m_20189_());
            sound(t, SoundEvents.f_12317_, 0.7F, 1.4F);
        }
        if (s.combo >= maxCombo) {
            s.combo = 0;
        }
    }

    /** If the other player punched us a moment ago, nobody's hit lands: both get knocked apart. */
    private static boolean clash(ServerPlayer player, State s, ServerPlayer other, long now) {
        State o = STATES.get(other);
        if (o == null || o.lastTarget != player || now - o.lastHit > CLASH_WINDOW
                || !Taijutsu.on(player, Taijutsu.CLASH) || !Taijutsu.on(other, Taijutsu.CLASH)) {
            return false;
        }
        o.lastHit = -1000L;
        s.lastHit = -1000L;
        o.combo = 0;
        s.combo = 0;
        Vec3 away = flatDir(other, player);
        freeze(player, 3, new Vec3(away.f_82479_ * 1.1D, 0.35D, away.f_82481_ * 1.1D));
        freeze(other, 3, new Vec3(-away.f_82479_ * 1.1D, 0.35D, -away.f_82481_ * 1.1D));
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 mid = player.m_20182_().m_82549_(other.m_20182_()).m_82490_(0.5D).m_82520_(0.0D, 1.2D, 0.0D);
        NinjaNet.clashFx(level, ClashClient.PUNCH, mid, away, 10, clashGround(level, mid), 0.0F);
        sound(player, SoundEvents.f_11913_, 0.8F, 1.4F);
        sound(player, SoundEvents.f_215778_, 1.0F, 0.7F);
        shakeBoth(player, other, 1.2F);
        Component msg = Component.m_237113_("CLASH!").m_130940_(ChatFormatting.RED);
        player.m_5661_(msg, true);
        other.m_5661_(msg, true);
        return true;
    }

    /** Two chakra dashes meeting: checked from the dash's start, since the dashes stop short of each other. */
    private static void dashClashCheck(ServerPlayer player, State s) {
        for (ServerPlayer other : player.m_9236_().m_45976_(ServerPlayer.class, player.m_20191_().m_82400_(DASH_CLASH_RANGE))) {
            State o = STATES.get(other);
            if (other == player || o == null || !o.chakraDash || now(other) > o.dashUntil || !other.m_6084_()) {
                continue;
            }
            Vec3 to = flatDir(player, other);
            Vec3 back = flatDir(other, player);
            if (flatLook(player).m_82526_(to) < 0.3D || flatLook(other).m_82526_(back) < 0.3D) {
                continue;
            }
            dashClash(player, s, other, o);
            return;
        }
        // A normal or hard sparring dummy meets your dash half the time, so it can be practised alone; never an easy or
        // immortal one, nor one in the air or in hitstun (you're chasing it, it can't dash back).
        if (s.dummyClashRoll != s.dashUntil) {
            for (LivingEntity dummy : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(DASH_CLASH_RANGE))) {
                if (Sparring.isDummy(dummy) && Sparring.clashesJutsu(dummy) && dummy.m_6084_() && dummy.m_20096_()
                        && !Hitstun.stunned(dummy) && flatLook(player).m_82526_(flatDir(player, dummy)) >= 0.3D) {
                    s.dummyClashRoll = s.dashUntil;
                    if (player.m_217043_().m_188500_() < DASH_CLASH_DUMMY_CHANCE) {
                        dashClash(player, s, dummy, null);
                    }
                    return;
                }
            }
        }
    }

    static Vec3 flatLook(Entity e) {
        Vec3 look = e.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        return flat.m_165925_() < 1.0E-4D ? flat : flat.m_82541_();
    }

    private static void dashClash(ServerPlayer player, State s, LivingEntity other, State o) {
        long now = now(player);
        s.dashUntil = -1L;
        s.chakraDash = false;
        s.combo = 0;
        s.lastHit = -1000L;
        NinjaNet.stopDash(player);
        if (o != null) {
            o.dashUntil = -1L;
            o.chakraDash = false;
            o.combo = 0;
            o.lastHit = -1000L;
            NinjaNet.stopDash((ServerPlayer) other);
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 dir = flatDir(player, other);
        Vec3 mid = player.m_20182_().m_82549_(other.m_20182_()).m_82490_(0.5D);
        double y = Math.max(player.m_20186_(), other.m_20186_()) + 0.4D;
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.f_82479_, dir.f_82481_));
        // Face to face at arm's length, fists meeting in between.
        player.f_8906_.m_9774_(mid.f_82479_ - dir.f_82479_ * 1.05D, y, mid.f_82481_ - dir.f_82481_ * 1.05D, yaw, 0.0F);
        if (other instanceof ServerPlayer op) {
            op.f_8906_.m_9774_(mid.f_82479_ + dir.f_82479_ * 1.05D, y, mid.f_82481_ + dir.f_82481_ * 1.05D, yaw + 180.0F, 0.0F);
        } else {
            other.m_6021_(mid.f_82479_ + dir.f_82479_ * 1.05D, y, mid.f_82481_ + dir.f_82481_ * 1.05D);
            other.m_146922_(yaw + 180.0F);
            other.m_5616_(yaw + 180.0F);
        }
        float rate = 10.0F / DASH_CLASH_FREEZE;
        animate(player, "ninjatools:fist_clash", rate);
        animate(other, "ninjatools:fist_clash", rate);
        freeze(player, DASH_CLASH_FREEZE, new Vec3(-dir.f_82479_ * 1.4D, 0.45D, -dir.f_82481_ * 1.4D));
        freeze(other, DASH_CLASH_FREEZE, new Vec3(dir.f_82479_ * 1.4D, 0.45D, dir.f_82481_ * 1.4D));
        // Whoever lands the first hit after the bounce gets a finisher.
        s.counterUntil = now + DASH_CLASH_FREEZE + DASH_CLASH_WINDOW;
        s.clashWith = other instanceof ServerPlayer ? (ServerPlayer) other : null;
        if (o != null) {
            o.counterUntil = now + DASH_CLASH_FREEZE + DASH_CLASH_WINDOW;
            o.clashWith = player;
        }
        NinjaNet.slowMo(player, DASH_CLASH_FREEZE);
        if (other instanceof ServerPlayer op) {
            NinjaNet.slowMo(op, DASH_CLASH_FREEZE);
        }
        Vec3 fists = new Vec3(mid.f_82479_, y + 1.35D, mid.f_82481_);
        DashClash.start(level, fists, dir, DASH_CLASH_FREEZE);
        level.m_6263_(null, mid.f_82479_, y, mid.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 1.5F, 1.1F);
        level.m_6263_(null, mid.f_82479_, y, mid.f_82481_, SoundEvents.f_215778_, SoundSource.PLAYERS, 1.5F, 1.0F);
        NinjaNet.shake(player, 3.0F);
        NinjaNet.shake(other, 3.0F);
        Component msg = Component.m_237113_("DASH CLASH!").m_130940_(ChatFormatting.GOLD);
        player.m_5661_(msg, true);
        if (other instanceof ServerPlayer op) {
            op.m_5661_(msg, true);
        }
    }

    private static void onLivingHurt(LivingHurtEvent event) {
        HitSounds.blade = false;
        LivingEntity target = event.getEntity();
        if (target.m_9236_().m_5776_() || !enabled.get()) {
            return;
        }
        DamageSource source = event.getSource();
        if (source.m_7639_() instanceof ServerPlayer attacker && attacker != target) {
            countHit(attacker);
            // A thrown Hiraishin kunai that hits marks them (ShinobiCraft only seals them when the kunai has an owner,
            // which it only writes in creative).
            if (source.m_7640_() instanceof ItemKunaiHiraishin.EntityCustom) {
                MARKS.put(target, new Mark(attacker.m_20148_()));
            }
            if (source.m_7640_() == attacker) {
                momentum(attacker, state(attacker), target, event);
            }
            // Crumple Blow follow-up: its own bonus instead of Counter/Punish (they don't stack).
            if (!(source.m_7640_() == attacker && crumpleHit(attacker, target, event))) {
                State as = state(attacker);
                if (source.m_7640_() == attacker && now(attacker) <= as.stepPunishUntil) {
                    as.stepPunishUntil = -1L;
                    event.setAmount(event.getAmount() * STEP_PUNISH_DAMAGE);
                    if (!blocks(target, source)) {
                        Hitstun.stun(target, 12);
                    }
                    sound(target, SoundEvents.f_12316_, 0.85F, 1.35F);
                    shakeBoth(attacker, target, 0.5F);
                    attacker.m_5661_(Component.m_237113_("SIDESTEP PUNISH!").m_130940_(ChatFormatting.AQUA), true);
                } else {
                    counterOrPunish(attacker, target, event);
                }
            }
            if (Kits.highChakra(attacker)) {
                event.setAmount(event.getAmount() * Kits.CHAKRA_BODY_DAMAGE);
            }
            if (now(attacker) <= state(attacker).awakenUntil) {
                event.setAmount(event.getAmount() * AWAKEN_DAMAGE);
            }
            JutsuWindow w = WINDOWS.get(target);
            if (w != null && w.by == attacker && isJutsu(source, attacker)) {
                WINDOWS.remove(target);
                aerialJutsu(attacker, target, event);
            }
        }
        if (target instanceof ServerPlayer victim && source.m_7639_() instanceof LivingEntity from && from != victim) {
            State v = state(victim);
            v.lastHurtAt = now(victim);
            v.lastAttacker = from;
        }

        if (target instanceof ServerPlayer charger && state(charger).charging) {
            state(charger).charging = false;
            charger.m_5661_(Component.m_237113_("Chakra charge interrupted!").m_130940_(ChatFormatting.RED), true);
        }
        if (target instanceof ServerPlayer guard && guarding(guard) && inFront(guard, source)
                && source.m_7639_() instanceof ServerPlayer breaker && state(breaker).breaking) {
            guardBreak(breaker, guard);
        } else if (target instanceof ServerPlayer guard && guarding(guard) && inFront(guard, source)) {
            event.setAmount(event.getAmount() * GUARD_DAMAGE);
            effects(guard, ParticleTypes.f_123797_, 6, SoundEvents.f_12346_, 0.8F, 1.2F);
            HitSounds.blocked(guard);
            NinjaNet.shake(guard, 0.3F);
        }
        // Lightning Chakra Mode armor: punches and kicks on you do less, and shock whoever threw them.
        if (target instanceof ServerPlayer armored && source.m_7639_() instanceof LivingEntity hitter && hitter != armored
                && source.m_7640_() == hitter && !shocking && Kits.lightningMode(armored)) {
            event.setAmount(event.getAmount() * ARMOR_DAMAGE_TAKEN);
            shock(armored, hitter);
        }

        if (!(source.m_7639_() instanceof ServerPlayer player) || source.m_7640_() != player) {
            return;
        }
        State s = STATES.get(player);
        if (s == null || s.pendingTick != now(player)) {
            return;
        }
        s.pendingTick = -1L;
        boolean sword = Kenjutsu.holding(player);
        int maxCombo = sword ? 4 : COMBO_DAMAGE.length;
        HitSounds.blade = sword;
        int step = s.pendingStep;
        float dmgMult = sword && step >= maxCombo ? 1.8F : COMBO_DAMAGE[Math.min(step, COMBO_DAMAGE.length) - 1];
        event.setAmount(event.getAmount() * dmgMult);
        boolean electric = s.pendingElectric;
        s.pendingElectric = false;
        if (electric) {
            event.setAmount(event.getAmount() * ELECTRIC_DAMAGE);
            electricImpact(player, target, s.electrics);
        }
        // Frog Kata: nature energy makes every punch hit harder and ripple out a little.
        if (Kits.toadSage(player)) {
            event.setAmount(event.getAmount() * Kits.FROG_KATA_DAMAGE);
            shockwave(player, target, 1.8D, event.getAmount() * 0.3F);
        }
        // Gentle Fist: every punch drains chakra; the finisher seals their chakra points.
        if (ItemByakugan.wearingAny(player)) {
            gentleFist(player, target, step >= maxCombo);
        }
        Vec3 dir = flatDir(player, target);
        // Carrying Hiraishin kunai: your punches leave the Flying Thunder God seal on them.
        if (hasHiraishin(player)) {
            Mark old = MARKS.put(target, new Mark(player.m_20148_()));
            if (old == null || !old.by().equals(player.m_20148_())) {
                ((ServerLevel) target.m_9236_()).m_8767_(ParticleTypes.f_123810_, target.m_20185_(), target.m_20186_() + target.m_20206_() * 0.6D,
                        target.m_20189_(), 12, 0.3D, 0.3D, 0.3D, 0.05D);
                player.m_5661_(Component.m_237113_("MARKED (Flying Thunder God)").m_130940_(ChatFormatting.YELLOW), true);
            }
        }
        // Lightning Fists: in Lightning Chakra Mode every combo hit crackles and locks them up for a moment.
        if (Kits.lightningMode(player)) {
            event.setAmount(event.getAmount() * LIGHTNING_FIST_DAMAGE);
            target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 8, 4, false, false));
            ((ServerLevel) target.m_9236_()).m_8767_(ParticleTypes.f_175830_, target.m_20185_(), target.m_20186_() + target.m_20206_() * 0.6D,
                    target.m_20189_(), 12, 0.3D, 0.4D, 0.3D, 0.2D);
            sound(target, SoundEvents.f_12089_, 0.4F, 1.8F);
        }

        if (step < maxCombo) {
            if (!sword) {
                TIGHT_KB.put(target, now(player));
            }
            comboImpact(player, target, step);
            HitSounds.combo(target, step);
            shakeBoth(player, target, 0.18F + 0.09F * step);
            player.m_5661_(electric ? electricText(step, s.electrics)
                    : Component.m_237113_("Combo x" + step).m_130940_(ChatFormatting.YELLOW), true);
        } else {
            finisher(player, s, target, dir);
            if (electric) {
                player.m_5661_(electricText(step, s.electrics), true);
            }
            return;
        }
        // Hits in the air keep both fighters up so the combo can continue (juggle).
        boolean air = !target.m_20096_();
        Vec3 after = air ? new Vec3(dir.f_82479_ * 0.14D, step == 4 ? 0.50D : 0.40D, dir.f_82481_ * 0.14D) : null;
        if (Kits.snakeSage(player) && player.m_20270_(target) > 2.0F) {
            // Snake Strikes: the hit lashes out like a snake and reels them in.
            after = new Vec3(-dir.f_82479_ * SNAKE_PULL, air ? 0.42D : 0.15D, -dir.f_82481_ * SNAKE_PULL);
            ServerLevel level = (ServerLevel) player.m_9236_();
            Vec3 from = player.m_146892_().m_82520_(0.0D, -0.3D, 0.0D);
            Vec3 to = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.6D, 0.0D);
            for (int i = 1; i <= 10; i++) {
                Vec3 p = from.m_82549_(to.m_82546_(from).m_82490_(i / 10.0D));
                level.m_8767_(ParticleTypes.f_123771_, p.f_82479_, p.f_82480_, p.f_82481_, 1, 0.05D, 0.05D, 0.05D, 0.0D);
            }
        }
        // Kenjutsu: a sword hit on the ground pushes them back a little, keeping the fight at sword range.
        if (after == null && !air && sword) {
            after = Kenjutsu.pushBack(dir);
        }
        // Crisp target micro-hitstop only (never glue the attacker in ground Slowness-VII mud).
        int stop = COMBO_HITSTOP[Math.min(step, COMBO_HITSTOP.length) - 1] + (electric ? ELECTRIC_HITSTOP : 0);
        freeze(target, stop, after);
        if (!player.m_20096_()) {
            Vec3 v = player.m_20184_();
            Vec3 up = new Vec3(v.f_82479_, Math.max(v.f_82480_, step == 4 ? 0.36D : 0.28D), v.f_82481_);
            player.m_20256_(up);
            player.f_19864_ = true;
            player.m_183634_();
        }
    }

    /**
     * Each combo hit has its own impact where the fist lands, growing with the chain: 1 a dust puff, 2 a sweep and a
     * shock ring, 3 a flash and a burst.
     */
    /** An electric: blue lightning bursting out of the hit, a crack, a white flash. */
    /**
     * An electric: a quick, crisp crackle, not a light show (a chain of them must stay readable). ShinobiCraft's own
     * lightning arcs (its Chidori's), thin and gone in a few ticks: a few round your fist, one snapping into them,
     * two short sparks off the hit; a small spark burst; the crack.
     */
    private static void electricImpact(ServerPlayer player, LivingEntity target, int streak) {
        electricImpact(player, target, streak, true);
    }

    private static void electricImpact(ServerPlayer player, LivingEntity target, int streak, boolean visuals) {
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 dir = flatDir(player, target);
        Vec3 hit = new Vec3(target.m_20185_() - dir.f_82479_ * target.m_20205_() * 0.5D, target.m_20186_() + target.m_20206_() * 0.6D,
                target.m_20189_() - dir.f_82481_ * target.m_20205_() * 0.5D);
        Vec3 right = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        Vec3 fist = player.m_20182_().m_82520_(0.0D, player.m_20206_() * 0.7D, 0.0D).m_82549_(right.m_82490_(-0.35D)).m_82549_(dir.m_82490_(0.6D));
        if (visuals) {
            for (int i = 0; i < 3; i++) {
                arc(level, fist.m_82520_(rnd(level, 0.15D), rnd(level, 0.15D), rnd(level, 0.15D)),
                        fist.m_82520_(rnd(level, 0.45D), rnd(level, 0.45D), rnd(level, 0.45D)), ELECTRIC_BLUE, 3, 0.2F, 0.07F);
            }
            arc(level, fist, hit, ELECTRIC_BLUE, 2, 0.12F, 0.1F);
            for (int i = 0; i < 2; i++) {
                arc(level, hit, hit.m_82549_(dir.m_82490_(0.4D)).m_82520_(rnd(level, 0.6D), rnd(level, 0.6D), rnd(level, 0.6D)),
                        ELECTRIC_BLUE, 3, 0.25F, 0.07F);
            }
            level.m_8767_(ParticleTypes.f_175830_, hit.f_82479_, hit.f_82480_, hit.f_82481_, 12 + 4 * Math.min(streak, 3), 0.1D, 0.15D, 0.1D, 0.5D);
        } // Dedicated Rising Fist VFX replaces only this visual block.
        scSound(target, "electricity", SoundEvents.f_12089_, 1.5F, 1.4F);
        sound(target, SoundEvents.f_12090_, 1.2F, 1.5F);
        sound(target, SoundEvents.f_12314_, 1.0F, 0.6F);
        shakeBoth(player, target, 1.4F);
        // They stay stunned longer (unless they blocked it): more time to keep the combo going.
        if (!blocks(target, player.m_269291_().m_269075_(player))) {
            Hitstun.stun(target, ELECTRIC_STUN);
            target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, ELECTRIC_STUN, 4, false, false));
        }
    }

    private static final int ELECTRIC_BLUE = 0x4FB0FF;

    static double rnd(ServerLevel level, double spread) {
        return (level.f_46441_.m_188500_() - 0.5D) * 2.0D * spread;
    }

    /** One of ShinobiCraft's lightning arcs (what its Chidori crackles with), from one point to another. */
    static void arc(ServerLevel level, Vec3 from, Vec3 to, int colour, int life, float wobble, float thickness) {
        level.m_7967_(new net.narutomod.entity.EntityLightningArc.Base(level, from, to, colour, life, wobble, thickness));
    }

    private static Component electricText(int step, int streak) {
        String s = (step >= COMBO_DAMAGE.length ? "PERFECT FINISHER!" : "Combo x" + step + "  PERFECT!") + (streak >= 2 ? " x" + streak : "");
        return Component.m_237113_(s).m_130940_(ChatFormatting.AQUA);
    }

    private static void comboImpact(ServerPlayer player, LivingEntity target, int step) {
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 dir = flatDir(player, target);
        double x = target.m_20185_() - dir.f_82479_ * target.m_20205_() * 0.5D;
        double y = target.m_20186_() + target.m_20206_() * 0.6D;
        double z = target.m_20189_() - dir.f_82481_ * target.m_20205_() * 0.5D;
        hitFx(level, step <= 1 ? ClashClient.HIT_LIGHT : ClashClient.HIT_MED, new Vec3(x, y, z), dir);
    }

    /** 4th hit: sprinting or sneaking it's an uppercut, in the air it's a slam, otherwise a launching punch. */
    /** A finisher, heavy or dash strike this tick (CloakShockwave: not on every jab, flurry hit or grab). */
    static boolean bigHit(Player p) {
        return state(p).lastBigHit == now(p);
    }

    private static void finisher(ServerPlayer player, State s, LivingEntity target, Vec3 dir) {
        s.lastBigHit = now(player);
        shakeBoth(player, target, 1.2F);
        HitSounds.heavy(target, 0.5F);
        SixPaths.launchBall(player, target);
        if ((player.m_20142_() || player.m_6144_()) && Taijutsu.on(player, Taijutsu.UPPERCUT)) {
            target.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
            freeze(target, 4, new Vec3(dir.f_82479_ * 0.2D, 1.15D, dir.f_82481_ * 0.2D));
            // You fly up right behind them, slightly lower, and fall just as slowly, so the combo can go on in the air.
            player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
            freeze(player, 4, new Vec3(dir.f_82479_ * 0.25D, 1.08D, dir.f_82481_ * 0.25D));
            player.m_183634_();
            animate(player, "ninjatools:ult_uppercut", 1.0F);
            effects(target, ParticleTypes.f_123766_, 3, SoundEvents.f_12314_, 1.0F, 1.2F);
            ring(target, ParticleTypes.f_123796_, 0.3D);
            sound(target, SoundEvents.f_215778_, 0.8F, 1.3F);
            player.m_5661_(Component.m_237113_("UPPERCUT!").m_130940_(ChatFormatting.GOLD), true);
            openWindow(player, target);
            startPursuit(player, s, target, true);
        } else if (!player.m_20096_() && Taijutsu.on(player, Taijutsu.SLAM)) {
            // The higher above the ground, the faster they go down and the bigger the crater.
            int height = heightAboveGround(player);
            animate(player, "ninjatools:axe_kick", 1.1F);
            freeze(target, 2, new Vec3(0.0D, -1.8D - Math.min(height, 30) * 0.05D, 0.0D));
            float atk = (float) moveAttack(player);
            spike(player, target, Math.min(24.0F, Math.max(2.0F, atk * 0.5F) + height * 0.6F), 3.0D + Math.min(height, 25) * 0.15D, true);
            effects(target, ParticleTypes.f_123813_, 2, SoundEvents.f_11913_, 0.7F, 0.9F);
            sound(target, SoundEvents.f_215778_, 1.0F, 0.8F);
            player.m_5661_(Component.m_237113_(height >= 4 ? "SLAM! (" + height + " blocks)" : "SLAM!").m_130940_(ChatFormatting.GOLD), true);
        } else if (player.m_20096_() && !Kenjutsu.holding(player) && now(player) - s.backHeldTick <= 2L) {
            // Hold Back (S) on Hit 5: Low Sweep trips them right at your feet for jutsu/grab/heavy follow-ups.
            animate(player, "ninjatools:slide_kick", 1.15F);
            TIGHT_KB.put(target, now(player));
            if (!blocks(target, player.m_269291_().m_269075_(player))) {
                Hitstun.stun(target, 16);
                target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, 3, false, false));
            }
            freeze(target, 2, new Vec3(dir.f_82479_ * 0.18D, 0.24D, dir.f_82481_ * 0.18D));
            effects(target, ParticleTypes.f_123759_, 12, SoundEvents.f_12316_, 0.9F, 0.75F);
            ring(target, ParticleTypes.f_123796_, 0.28D);
            player.m_5661_(Component.m_237113_("LOW SWEEP!").m_130940_(ChatFormatting.AQUA), true);
            openWindow(player, target);
        } else {
            target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, 1));
            freeze(target, 5, new Vec3(dir.f_82479_ * 1.4D, 0.45D, dir.f_82481_ * 1.4D));
            freeze(player, 5, null);
            effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.8F);
            effects(target, ParticleTypes.f_123797_, 20, SoundEvents.f_11913_, 0.4F, 1.6F);
            ring(target, ParticleTypes.f_123796_, 0.35D);
            sound(target, SoundEvents.f_215778_, 0.7F, 1.1F);
            player.m_5661_(Component.m_237113_("FINISHER!").m_130940_(ChatFormatting.GOLD), true);
            startPursuit(player, s, target, false);
            trackLaunch(player, target);
        }
    }

    // ---- moves sent by the client ----------------------------------------------------------------

    static void onAction(ServerPlayer player, byte kind, float value) {
        // The jutsu bar first: always let a cast close (your item back), whatever state you're in.
        if (kind == NinjaNet.CAST) {
            JutsuBar.cast(player, Math.round(value));
            return;
        }
        if (kind == NinjaNet.CYCLE_RELEASE) {
            JutsuBar.cycle(player, Math.round(value));
            return;
        }
        if (kind == NinjaNet.OPEN_POUCH) {
            JutsuBar.openPouch(player);
            return;
        }
        if (kind == NinjaNet.EYE_SLOT) {
            EyeSlots.action(player, Math.round(value));
            return;
        }
        if (kind == NinjaNet.CLAN) {
            Clans.select(player, Math.round(value));
            return;
        }
        if (kind == NinjaNet.TAIJUTSU) {
            Taijutsu.toggle(player, Math.round(value));
            return;
        }
        if (kind == NinjaNet.ACTIVE_RELEASE) {
            JutsuBar.active(player, Math.round(value));
            return;
        }
        if (LeafKicks.busy(player)) {
            if (kind == NinjaNet.BREAKER || kind == NinjaNet.TECH) {
                LeafKicks.cancel(player);
            } else if (kind == NinjaNet.PARRY || kind == NinjaNet.HEAVY || kind == NinjaNet.HEAVY_CHARGE || kind == NinjaNet.BARRAGE
                    || kind == NinjaNet.GRAB || kind == NinjaNet.FLICKER || kind == NinjaNet.DASH
                    || kind == NinjaNet.ENTRY || kind == NinjaNet.HURRICANE || kind == NinjaNet.LEAF_TORNADO
                    || kind == NinjaNet.RISING_FIST || kind == NinjaNet.RISING_FIST_ELECTRIC
                    || kind == NinjaNet.DRAGON_RISE || kind == NinjaNet.SLIDE || kind == NinjaNet.SUPER) {
                return;
            }
        }
        // Before the KO check, so letting go of the key while downed still counts.
        if (kind == NinjaNet.HEAL) {
            ChakraHeal.key(player, value > 0.5F);
            return;
        }
        if (kind == NinjaNet.TOGGLES) {
            NinjaNet.toggles(player, NinjaTools.toggleBits(player));
            return;
        }
        // Downed (KO): only the Awaken key works, as a comeback (Awakening, or Baryon Mode).
        if (KO.downed(player) && kind != NinjaNet.AWAKEN && kind != NinjaNet.ULTIMATES && kind != NinjaNet.MODES) {
            return;
        }
        // Hitstun: only the escapes work (parry, combo breaker, tech, mashing a struggle).
        if (Hitstun.stunned(player) && kind != NinjaNet.PARRY && kind != NinjaNet.BREAKER && kind != NinjaNet.TECH
                && kind != NinjaNet.MASH && kind != NinjaNet.AWAKEN) {
            // The Grab key's throw tech is an escape too (Iron Grip's punches stun you; Breaker already got through).
            if (kind == NinjaNet.GRAB && enabled.get()) {
                throwTech(player);
            }
            return;
        }
        if (kind == NinjaNet.CURSEMARK) {
            Cursemark.key(player);
            return;
        }
        if (kind == NinjaNet.KARMA) {
            Karma.key(player);
            return;
        }
        // Sneak + Barrage with Karma on: Karma Discharge.
        if (kind == NinjaNet.BARRAGE && player.m_6144_() && Karma.discharge(player)) {
            return;
        }
        if (kind == NinjaNet.EYE) {
            Izanagi.key(player);
            return;
        }
        if (kind == NinjaNet.DOJUTSU) {
            int pick = (int) value;
            if (pick == -10 || pick == -11) {
                EyeSlots.activate(player, pick == -10 ? EyeSlots.LEFT : EyeSlots.RIGHT);
            } else if (pick < 0) {
                if (!EyeSlots.close(player)) {
                    DojutsuWheel.select(player, pick);
                }
            } else {
                EyeSlots.close(player);   // a slot eye goes back in its slot first, the kept helmet back on
                DojutsuWheel.select(player, pick);
            }
            return;
        }
        if (kind == NinjaNet.SIXPATHS) {
            SixPaths.onKey(player, value > 0.5F);
            return;
        }
        if (kind == NinjaNet.SHOOT) {
            if (value > 0.5F && SixPaths.active(player) && enabled.get()) {
                LavaShuriken.key(player);
            } else if (SixPaths.active(player) && !SixPaths.cloak(player) && enabled.get()) {
                // Six Paths Sage Mode without the cloak (no truth-seeking balls to shoot): the Magnet Rasenshuriken.
                MagnetShuriken.key(player);
            } else {
                SixPaths.shoot(player);
            }
            return;
        }
        if (kind == NinjaNet.MASH) {
            JutsuClash.onMash(player);
            return;
        }
        if (kind == NinjaNet.HEAVY_CHARGE) {
            state(player).heavyChargeSince = now(player);
            // Kenjutsu: the sword goes up overhead while the chop charges (released in swordHeavy).
            // Sprinting it's the flash cut's charge: the iai stance on top while your legs keep running (user: the
            // overhead pose while running looked wrong).
            if (enabled.get() && Kenjutsu.holding(player) && player.m_20096_()) {
                holdPose(player, player.m_20142_() ? SWORD_IAI_POSE : SWORD_CHARGE_POSE);
            }
            return;
        }
        if (kind == NinjaNet.DIMENSION) {
            if (enabled.get()) {
                if (value > Kaguya.PICK_RETURN - 0.5F) {
                    // A pick from Kaguya's Dimension wheel: always hers, even with a Tenseigan or Sasuke's Rinnegan on (4.306.1).
                    Kaguya.key(player, value);
                } else if (Moon.tenseigan(player)) {
                    // Hamura's eye: to the moon and back.
                    Moon.key(player);
                } else if (SasukeRinnegan.wearing(player)) {
                    Amenotejikara.key(player, value > 0.5F);
                } else {
                    // Without the Rinne Sharingan, the key raises (or, sneaking, releases) Edo Tensei bodies if you have any.
                    // Ten Tails stage 3 (or a pick from the Dimension wheel): Kaguya's dimensions.
                    if (value > Kaguya.PICK_RETURN - 0.5F || Kaguya.allowed(player) || !EdoTensei.key(player, value > 0.5F)) {
                        Kaguya.key(player, value);
                    }
                }
            }
            return;
        }
        if (kind == NinjaNet.WARP) {
            // 3: key down (Space-Time Barrier if something's about to hit you); 0: tapped (warp, unless that press was
            // the barrier); 1: sneaking (Celestial Air Slice); 2: held (kunai rain).
            if (!enabled.get()) {
                return;
            }
            if (value > 2.5F) {
                Hiraishin.barrier(player);
            } else if (value > 1.5F) {
                Hiraishin.rain(player);
            } else if (value > 0.5F) {
                AirSlice.start(player, hasHiraishin(player));
            } else if (!AirSlice.active(player) && !Hiraishin.justRedirected(player)) {
                warp(player, state(player));
            }
            return;
        }
        if (kind == NinjaNet.SUPER) {
            if (enabled.get() && LostArm.lost(player)) {
                // Ultimates need hand signs (or both hands).
                LostArm.refuse(player, "no Ultimates with one arm");
                return;
            }
            if (enabled.get()) {
                int pick = Ultimates.active(player);
                if (SixPathsSeal.answer(player) || RasenganChidori.answer(player) || ParentChild.answer(player) || TailedBeastArrow.answer(player)) {
                    // A teammate called for a team Ultimate: this press answers it, whatever you picked.
                    return;
                }
                // Six Paths Mode: sneaking, the Magnet Release Rasengan; else the Ultra-Big Ball Rasengan (on Auto).
                if (SixPaths.active(player) && value > 0.5F) {
                    MagnetRasengan.key(player);
                } else if (pick == Ultimates.ULTRA_RASENSHURIKEN && UltraRasengan.available(player)) {
                    UltraRasengan.keyShuriken(player);
                } else if (pick == Ultimates.ULTRA_RASENGAN || pick == Ultimates.AUTO && SixPaths.cloak(player)) {
                    UltraRasengan.key(player);
                } else {
                    superKey(player, state(player), pick);
                }
            }
            return;
        }
        if (kind == NinjaNet.TRAVEL) {
            Travel.go(player, Math.round(value));
            return;
        }
        if (kind == NinjaNet.SWING && state(player).hidden != null) {
            // Hidden Lotus beat hits: the last swing's time.
            state(player).hiddenSwing = now(player);
        }
        if (kind == NinjaNet.SWING) {
            if (enabled.get() && barehanded(player)) {
                HitSounds.swing(player, state(player).combo);
            }
            return;
        }
        if (kind == NinjaNet.ARM_SWEEP) {
            if (enabled.get() && player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity target) {
                KuramaSweep.start(player, target);
            }
            return;
        }
        if (kind == NinjaNet.ARM_RASENGAN) {
            if (enabled.get() && player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity target) {
                RasenganAssist.armStrike(player, target);
            }
            return;
        }
        if (kind == NinjaNet.MODE_SLOT) {
            int v = Math.round(value);
            // >= 1000: select only (wheel / card click), never empties the slot
            Modes.assign(player, v % 1000 / 100, v % 100, v < 1000);
            return;
        }
        if (kind == NinjaNet.MODE_KEY) {
            int v = Math.round(value);
            boolean sneak = v >= 2;
            // Mode 1 with nothing in it: the old Karma key.
            if (!Modes.slotKey(player, v % 2, sneak) && v % 2 == 0) {
                Karma.key(player);
            } else if (Modes.slot(player, v % 2) < 0) {
                player.m_5661_(net.minecraft.network.chat.Component.m_237113_("Mode 2 is empty: pick one in the Modes tab (N)"), true);
            }
            return;
        }
        if (kind == NinjaNet.MODES) {
            // The Modes menu: value -1 asks for the list, else switches that mode.
            int id = Math.round(value);
            if (id == -1) {
                NinjaNet.modes(player, Modes.mask(player, false), Modes.mask(player, true));
            } else {
                Modes.toggle(player, id);
            }
            return;
        }
        if (kind == NinjaNet.ULTIMATES) {
            // The Ultimates menu: value -1 asks for the list, else picks that Ultimate (or Auto, -2).
            int id = Math.round(value);
            if (id == -1) {
                NinjaNet.ultimates(player, Ultimates.selected(player), Ultimates.availableMask(player));
            } else {
                Ultimates.select(player, id == -2 ? Ultimates.AUTO : id);
            }
            return;
        }
        State s = state(player);
        if (kind == NinjaNet.BLINK) {
            if (player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity target
                    && player.m_20270_(target) <= blinkRange(player) + 2.0D && now(player) >= s.blinkReadyAt) {
                blink(player, s, target);
            }
            return;
        }
        if (kind == NinjaNet.FLICKER) {
            if (s.ambush != null && now(player) <= s.ambushUntil) {
                meteorKick(player, s);
            } else if (s.shadow != null && now(player) <= s.shadowUntil) {
                dancingLeafShadow(player, s);
            } else if (player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity target) {
                if (!ShisuiMangekyo.wearing(player) || Shisui.spend(player)) {
                    flicker(player, s, target);
                }
            } else if (ShisuiMangekyo.wearing(player)) {
                Shisui.jump(player);
            }
            return;
        }
        if (kind == NinjaNet.AWAKEN) {
            // Sneaking, for a Nine-Tails jinchuriki: Baryon Mode.
            boolean down = KO.downed(player);
            if (value > 0.5F && !down && (SharkForm.holdingSamehada(player) || SharkForm.active(player))) {
                // Sneaking with Samehada: Samehada Fusion (Kisame's shark form).
                SharkForm.key(player);
            } else if (value > 0.5F && Baryon.eligible(player)) {
                if (down && Baryon.active(player)) {
                    return;
                }
                Baryon.key(player);
                if (down && Baryon.active(player)) {
                    KO.comeback(player, BARYON_COMEBACK, "BARYON MODE - back on your feet!");
                }
            } else {
                boolean had = s.awakeningUsed;
                awaken(player, s);
                if (down && !had && s.awakeningUsed) {
                    KO.comeback(player, AWAKEN_COMEBACK, "AWAKENED - back on your feet!");
                }
            }
            return;
        }
        if (kind == NinjaNet.CHARGE) {
            boolean want = value > 0.5F && enabled.get();
            if (want && inCombat(player)) {
                player.m_5661_(Component.m_237113_("Can't charge chakra right after being hit (" + combatLockLeft(player) + "s)")
                        .m_130940_(ChatFormatting.RED), true);
                want = false;
            } else if (want && ChakraHeal.healing(player)) {
                player.m_5661_(Component.m_237113_("Can't charge chakra while healing").m_130940_(ChatFormatting.RED), true);
                want = false;
            }
            s.charging = want;
            return;
        }
        if (kind == NinjaNet.TECH) {
            if (Taijutsu.on(player, Taijutsu.TECH)) {
                tech(player, s);
            }
            return;
        }
        if (kind == NinjaNet.BREAKER) {
            // Now the Grab key while you're being hit: being held is still a throw tech.
            if (enabled.get() && throwTech(player)) {
                return;
            }
            if (Kits.cloak(player)) {
                roar(player, s);
            } else if (Kits.snakeSage(player)) {
                shed(player, s);
            } else if (Taijutsu.on(player, Taijutsu.BREAKER)) {
                comboBreaker(player, s);
            }
            return;
        }
        if (kind == NinjaNet.ENTRY) {
            if (enabled.get() && barehanded(player) && Taijutsu.on(player, Taijutsu.ENTRY)
                    && player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity target) {
                dynamicEntry(player, s, target);
            }
            return;
        }
        if (kind == NinjaNet.ELECTRIC) {
            s.electricClaimAt = now(player);
            return;
        }
        if (kind == NinjaNet.RISING_FIST || kind == NinjaNet.RISING_FIST_ELECTRIC) {
            if (enabled.get() && barehanded(player) && Taijutsu.on(player, Taijutsu.RISING_FIST)) {
                int id = Float.floatToRawIntBits(value);
                risingFist(player, s, id >= 0 && player.m_9236_().m_6815_(id) instanceof LivingEntity l ? l : null,
                        kind == NinjaNet.RISING_FIST_ELECTRIC && !weaponInHand(player));
            }
            return;
        }
        if (kind == NinjaNet.DRAGON_RISE) {
            if (enabled.get() && barehanded(player) && Taijutsu.on(player, Taijutsu.DRAGON_RISE)) {
                dragonRise(player, s);
            }
            return;
        }
        if (kind == NinjaNet.LEAF_TORNADO) {
            if (enabled.get() && barehanded(player) && Taijutsu.on(player, Taijutsu.TORNADO)) {
                leafTornado(player, s);
            }
            return;
        }
        if (kind == NinjaNet.WHIFF) {
            if (value > 0.5F) {
                s.backHeldTick = now(player);
            } else {
                s.mashed = true;
            }
            return;
        }
        if (kind == NinjaNet.CLONE_ASSIST) {
            if (enabled.get() && Taijutsu.on(player, Taijutsu.CLONE)) {
                int id = Float.floatToRawIntBits(value);
                LivingEntity target = id >= 0 && player.m_9236_().m_6815_(id) instanceof LivingEntity l ? l
                        : now(player) - s.lastHit < 60L ? s.lastTarget : null;
                CloneAssist.use(player, target, player.m_6144_());
            }
            return;
        }
        if (kind == NinjaNet.WALL_KICK) {
            if (enabled.get() && Taijutsu.on(player, Taijutsu.WALL_KICK)) {
                wallKick(player, s);
            }
            return;
        }
        if (kind == NinjaNet.WALL_DIVE) {
            if (enabled.get() && barehanded(player) && Taijutsu.on(player, Taijutsu.WALL_KICK)
                    && player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity target) {
                wallDive(player, s, target);
            }
            return;
        }
        if (kind == NinjaNet.PARRY) {
            long t = now(player);
            if (enabled.get() && t >= s.parryLockUntil && Taijutsu.on(player, Taijutsu.PARRY)) {
                s.parryAt = t;
                s.parryLockUntil = t + PARRY_WINDOW + PARRY_WHIFF_LOCK;
            }
            return;
        }
        if (kind == NinjaNet.SLIDE) {
            if (enabled.get() && barehanded(player) && player.m_20096_() && Taijutsu.on(player, Taijutsu.GALE)) {
                s.slideUntil = now(player) + SLIDE_TICKS;
                s.slideHits.clear();
                holdPose(player, "ninjatools:slide_kick");
                sound(player, SoundEvents.f_12317_, 0.7F, 0.8F);
            }
            return;
        }
        if (kind == NinjaNet.GRAB && LostArm.lost(player)) {
            LostArm.refuse(player, "you can't grab with one arm");
            return;
        }
        if (kind == NinjaNet.GRAB && SusanooHand.available(player)) {
            // In a ribcage or skeleton Susanoo (anyone): its arm shoots out and grabs (or throws who it holds).
            SusanooHand.key(player);
            return;
        }
        if (kind == NinjaNet.GRAB) {
            // Madara in his Susanoo: its hand grabs instead.
            if (MadaraEMS.wearing(player) && MadaraSusanoo.susanoo(player) != null) {
                MadaraSusanoo.grab(player);
                return;
            }
            if (enabled.get() && throwTech(player)) {
                return;
            }
            // Someone downed, in Snake Sage Mode: take their soul for Edo Tensei.
            if (player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity downed && KO.downed(downed)
                    && EdoTensei.snatch(player, downed)) {
                return;
            }
            // Someone downed: pluck one of their eyes (dojutsu slots).
            if (player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity downed && KO.downed(downed)
                    && EyeSlots.pluck(player, downed)) {
                return;
            }
            // With a shuriken: Manipulated Shuriken (wires).
            if (enabled.get() && Shurikenjutsu.holding(player)) {
                Shurikenjutsu.wire(player);
                return;
            }
            // Sneaking, in Snake Sage Mode: the Five Elements Seal instead of a grab.
            if (enabled.get() && player.m_6144_() && Kits.snakeSage(player)
                    && FiveElementsSeal.key(player, player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity t ? t : null)) {
                return;
            }
            // Sneaking, with Hiraishin kunai: Contract Seal instead of a grab.
            if (enabled.get() && player.m_6144_() && hasHiraishin(player)
                    && player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity sealed) {
                Hiraishin.contractSeal(player, sealed);
                return;
            }
            // Kurama's chakra arms instead (sneaking: just a yank), in Six Paths Mode or the Nine-Tails cloak.
            // Every tailed beast's cloak (and the Ten Tails) uses the arms too, each in its own colour (KuramaArms.colour).
            if (enabled.get() && KuramaArms.grabAllowed(player)) {
                KuramaArms.key(player, player.m_6144_());
                return;
            }
            if (enabled.get() && barehanded(player)
                    && player.m_9236_().m_6815_(Float.floatToRawIntBits(value)) instanceof LivingEntity target) {
                grab(player, s, target);
            }
            return;
        }
        if (kind == NinjaNet.HURRICANE) {
            if (enabled.get() && barehanded(player)) {
                // With a sword, mid-combo jump + attack: the two-handed rising cut (double jump + attack stays Leaf Hurricane).
                if (value > 0.5F && Kenjutsu.holding(player)) {
                    swordRise(player, s);
                } else if (Taijutsu.on(player, Taijutsu.HURRICANE)) {
                    hurricane(player, s, value > 0.5F);
                }
            }
            return;
        }
        if (kind == NinjaNet.DOUBLE_JUMP) {
            if (enabled.get()) {
                player.m_183634_();
                if (value > 0.5F && Kits.toadSage(player)) {
                    s.frogLeap = true;
                    s.noFallUntil = now(player) + 100L;
                    ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123759_, player.m_20185_(), player.m_20186_(),
                            player.m_20189_(), 20, 0.5D, 0.05D, 0.5D, 0.05D);
                    sound(player, SoundEvents.f_215695_, 1.0F, 0.8F);
                } else if (gates(player) >= 8) {
                    explosiveJump(player);
                } else {
                    ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123759_, player.m_20185_(), player.m_20186_(),
                            player.m_20189_(), 8, 0.3D, 0.05D, 0.3D, 0.03D);
                    sound(player, SoundEvents.f_11893_, 0.4F, 1.6F);
                }
            }
            return;
        }
        if (kind == NinjaNet.PURSUE) {
            if (Taijutsu.on(player, Taijutsu.PURSUIT)) {
                pursue(player, s);
            }
            return;
        }
        if (!enabled.get() || !barehanded(player) || !player.m_6084_()) {
            return;
        }
        long now = now(player);
        if (kind == NinjaNet.BARRAGE && LostArm.lost(player)) {
            LostArm.refuse(player, "no Barrage with one arm");
            return;
        }
        if (kind == NinjaNet.DASH) {
            if (value < -5.0F) {
                // True anime Flash Step (Shunshin): encoded horizontal angle = -(value + 10).
                if (!Taijutsu.on(player, Taijutsu.STEP)) {
                    return;
                }
                s.flashStep = Kits.lightningMode(player);
                flashStep(player, s, -(value + 10.0D), now);
                return;
            }
            if (value < -0.5F) {
                s.dashUntil = -1L;
                s.chakraDash = false;
                s.chaseDash = false;
                stopDashPose(player, s);
                return;
            }
            if (!Taijutsu.on(player, value > 0.5F ? Taijutsu.DASH : Taijutsu.STEP)) {
                return;
            }
            s.flashStep = Kits.lightningMode(player);
            if (value <= 0.5F) {
                // Tekken-style grounded Sidestep / Backstep: crisp dodge window, low foot-dust, no bump-strike.
                s.dodgeUntil = now + 5L + (s.flashStep ? FLASH_STEP_DODGE : 0L);
                s.dashUntil = -1L;
                s.chakraDash = false;
                s.chaseDash = false;
                stopDashPose(player, s);
                ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123759_, player.m_20185_(), player.m_20186_() + 0.15D,
                        player.m_20189_(), 4, 0.18D, 0.08D, 0.18D, 0.02D);
                return;
            }
            // Storm-style Chakra Dash (2.0F = mid-combo Dash Cancel: spends small chakra to reset string cleanly).
            if (value >= 1.5F && Chakra.pathway(player).consume(15.0D)) {
                s.combo = 0;
                ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123796_, player.m_20185_(), player.m_20186_() + 0.9D,
                        player.m_20189_(), 6, 0.25D, 0.35D, 0.25D, 0.04D);
            }
            s.dodgeUntil = now + DODGE_TICKS + (s.flashStep ? FLASH_STEP_DODGE : 0L);
            s.dashUntil = now + CHAKRA_DASH_HIT_TICKS;
            s.chakraDash = true;
            s.dashHits.clear();
            if (enabled.get()) {
                holdPose(player, "ninjatools:chakra_dash");
                s.dashPose = true;
                s.dashStart = now;
                Vec3 back = player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D).m_82549_(flatLook(player).m_82490_(-0.6D));
                NinjaNet.airSlice((ServerLevel) player.m_9236_(), AirSliceClient.HIT, back, new Vec3(1.4D, 1.0D, 0.0D), 6);
                NinjaNet.dashTrail(player, (int) CHAKRA_DASH_HIT_TICKS);
            }
            // A chakra dash after someone you just air-threw: an Air Chase attempt (caught in tickChaseDash).
            s.chaseDash = s.thrown != null && now <= s.thrownUntil && Taijutsu.on(player, Taijutsu.AIR_CHASE);
        } else if (kind == NinjaNet.HEAVY && (now < s.heavyReadyAt || kickClashOf(player) != null)) {
            // Not ready: no heavy, and the sword comes down from its charge pose.
            stopSwordCharge(player);
        } else if (kind == NinjaNet.HEAVY && now >= s.heavyReadyAt && kickClashOf(player) == null) {
            s.heavyReadyAt = now + HEAVY_COOLDOWN;
            s.heavyChargeSince = -1000L;
            useEx(player, s, now, 3L);
            if (Shurikenjutsu.holding(player)) {
                // With a shuriken: the Windmill Shuriken.
                Shurikenjutsu.windmill(player, Math.max(0.0F, Math.min(1.0F, value)));
            } else {
                heavyPunch(player, s, Math.max(0.0F, Math.min(1.0F, value)));
            }
        } else if (kind == NinjaNet.BARRAGE && value > 0.5F && SixPaths.active(player) && enabled.get()) {
            // Six Paths: sneak + Barrage shoots (was its own key): in the air the Lava Rasenshuriken, else a
            // truth-seeking ball (cloak) or the Magnet Rasenshuriken.
            String shot = value > 1.5F ? "Lava Rasenshuriken (in the air)" : !SixPaths.cloak(player) ? "Magnet Rasenshuriken (no cloak)" : "truth-seeking ball (cloak)";
            ARM_LOG.info("Six Paths shot: {} -> {} (main hand: {})", player.m_7755_().getString(), shot, player.m_21205_().m_41619_() ? "empty" : player.m_21205_().m_41720_());
            if (value > 1.5F) {
                LavaShuriken.key(player);
            } else if (!SixPaths.cloak(player)) {
                MagnetShuriken.key(player);
            } else {
                SixPaths.shoot(player);
            }
        } else if (kind == NinjaNet.BARRAGE && holdingGunbai(player)) {
            GunbaiTornado.cast(player);
        } else if (kind == NinjaNet.BARRAGE && Shurikenjutsu.holding(player)) {
            // With a shuriken: the Shuriken Shadow Clone.
            Shurikenjutsu.swarm(player);
        } else if (kind == NinjaNet.BARRAGE && enabled.get() && barehanded(player) && s.pursuitLion && Taijutsu.on(player, Taijutsu.LION)
                && s.pursuit != null && now <= s.pursuitUntil && s.pursuit.m_6084_() && player.m_20270_(s.pursuit) <= PURSUIT_RANGE * assist(player)) {
            // Right after a launcher (Leaf Rising Wind, uppercut, sky launcher, a bounce): the Lion Combo, after them.
            LivingEntity target = s.pursuit;
            s.pursuit = null;
            lionsBarrage(player, s, target);
        } else if (kind == NinjaNet.BARRAGE) {
            if (now < s.barrageReadyAt) {
                player.m_5661_(Component.m_237113_("Barrage ready in " + (s.barrageReadyAt - now + 19) / 20 + "s")
                        .m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            // Kenjutsu on the ground: the sword flurry, or with a heavy sword the big cleave.
            if (player.m_20096_() && Kenjutsu.holding(player) && enabled.get()) {
                s.barrageReadyAt = now + BARRAGE_COOLDOWN;
                Cooldowns.startFixed(player, "Barrage", BARRAGE_COOLDOWN);
                startSwordBarrage(player, s, Kenjutsu.heavy(player));
                return;
            }
            // Lightning Chakra Mode on the ground: three heavy chops, or sprinting the chain dash.
            if (player.m_20096_() && Kits.lightningMode(player)) {
                s.barrageReadyAt = now + BARRAGE_COOLDOWN;
                Cooldowns.startFixed(player, "Barrage", BARRAGE_COOLDOWN);
                if (player.m_20142_()) {
                    startRush(player, s);
                } else {
                    startChop(player, s);
                }
                return;
            }
            if (gates(player) >= BLITZ_GATE && Taijutsu.on(player, Taijutsu.BLITZ)) {
                startBlitz(player, s, now);
                return;
            }
            if (!Taijutsu.on(player, player.m_20096_() ? Taijutsu.BARRAGE : Taijutsu.RISING_RUSH)) {
                return;
            }
            if (player.m_20096_() && tryBarrageClash(player)) {
                s.barrageReadyAt = now + BARRAGE_COOLDOWN;
                Cooldowns.startFixed(player, "Barrage", BARRAGE_COOLDOWN);
                return;
            }
            useEx(player, s, now, BARRAGE_TICKS + 2L);
            s.barrageStart = now;
            s.barrageAir = !player.m_20096_();
            s.barrageReadyAt = now + BARRAGE_COOLDOWN;
            Cooldowns.startFixed(player, "Barrage", BARRAGE_COOLDOWN);
            s.barrageHits.clear();
            player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, (int) BARRAGE_TICKS, 1, false, false));
            player.m_5661_(Component.m_237113_(s.barrageAir ? "RISING RUSH!" : "BARRAGE!").m_130940_(ChatFormatting.GOLD), true);
        }
    }

    /** Teleport in front of the target and punch it, like the Seventh Gate. The punch goes through attack(), so combos still count. */
    private static void blink(ServerPlayer player, State s, LivingEntity target) {
        if (target == player || !target.m_6084_() || !player.m_6084_() || player.m_5833_()) {
            return;
        }
        if (!appearBeside(player, target, false)) {
            return;
        }
        blinkStrike(player, s, target);
    }

    /** The blink's strike once you're next to them (also the sky-run pursuit's arrival): hold in the air + a real punch. */
    static void blinkStrike(ServerPlayer player, LivingEntity target) {
        blinkStrike(player, state(player), target);
    }

    private static void blinkStrike(ServerPlayer player, State s, LivingEntity target) {
        s.blinkReadyAt = now(player) + BLINK_COOLDOWN;
        sound(player, SoundEvents.f_12317_, 0.8F, 1.8F);
        // Blinking to someone in the air holds you both there for a moment so the combo can go on.
        if (!target.m_20096_()) {
            freeze(target, 6, null);
            freeze(player, 6, null);
            target.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0));
            player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0));
        }
        player.m_5706_(target);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        // In the Gates a blink strike sends them flying (about 3x normal knockback at the 8th), ready for the next blink.
        int g = gates(player);
        if (g > 0 && target.m_20096_() && target.m_6084_()) {
            Vec3 dir = flatDir(player, target);
            double power = BLINK_KNOCKBACK + BLINK_KNOCKBACK_PER_GATE * g;
            freeze(target, 1, new Vec3(dir.f_82479_ * power, 0.25D + 0.03D * g, dir.f_82481_ * power));
            trackLaunch(player, target);
        }
    }

    /** Body flicker: with the Eight Gates open (or Shisui's Mangekyo on), vanish and reappear behind the target, without hitting. */
    private static void flicker(ServerPlayer player, State s, LivingEntity target) {
        long now = now(player);
        if (target == player || !target.m_6084_() || !player.m_6084_() || player.m_5833_()
                || player.m_20270_(target) > FLICKER_RANGE * assist(player) + 2.0D) {
            return;
        }
        if (ItemEightGates.getGatesOpened(player) < 1 && !ShisuiMangekyo.wearing(player)) {
            player.m_5661_(Component.m_237113_("Body Flicker needs the Eight Gates open or Shisui's Mangekyo").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (now < s.flickerReadyAt && !ShisuiMangekyo.wearing(player)) {
            return;
        }
        if (!appearBeside(player, target, true)) {
            return;
        }
        s.flickerReadyAt = now + FLICKER_COOLDOWN;
        sound(player, SoundEvents.f_12317_, 1.0F, 0.5F);
        if (!target.m_20096_()) {
            s.ambush = target;
            s.ambushUntil = now + AMBUSH_TICKS;
            s.noFallUntil = now + AMBUSH_TICKS + 40L;
            player.m_5661_(Component.m_237113_("AIR AMBUSH! (flicker again: meteor kick)").m_130940_(ChatFormatting.GREEN), true);
            return;
        }
        s.shadow = target;
        s.shadowUntil = now + AMBUSH_TICKS;
        player.m_5661_(Component.m_237113_("BODY FLICKER! (again: kick them up)").m_130940_(ChatFormatting.GREEN), true);
    }

    /** Shadow of the Dancing Leaf: kick them straight up and follow right behind, into an air ambush at the top. */
    private static void dancingLeafShadow(ServerPlayer player, State s) {
        LivingEntity target = s.shadow;
        s.shadow = null;
        if (!target.m_6084_() || player.m_20270_(target) > 5.0F) {
            return;
        }
        long now = now(player);
        float atk = (float) moveAttack(player);
        animate(player, "spinning_back_kick", 1.0F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(2.0F, atk * 0.6F));
        HitSounds.heavy(target, 0.7F);
        freeze(target, 2, new Vec3(0.0D, 1.5D, 0.0D));
        freeze(player, 2, new Vec3(0.0D, 1.45D, 0.0D));
        target.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
        player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
        s.ambush = target;
        s.ambushUntil = now + 2L + AMBUSH_TICKS + 10L;
        s.noFallUntil = now + 80L;
        effects(target, ParticleTypes.f_123766_, 2, SoundEvents.f_12314_, 1.0F, 1.1F);
        ring(target, ParticleTypes.f_123796_, 0.35D);
        shakeBoth(player, target, 0.8F);
        player.m_5661_(Component.m_237113_("SHADOW OF THE DANCING LEAF!").m_130940_(ChatFormatting.GREEN), true);
        openWindow(player, target);
    }

    /** During an air ambush you both hover: falling is cancelled, but hits that launch still send them flying. */
    private static void holdAmbush(ServerPlayer player, State s) {
        LivingEntity target = s.ambush;
        if (now(player) > s.ambushUntil || !target.m_6084_() || !player.m_6084_() || player.m_20270_(target) > 12.0F) {
            s.ambush = null;
            return;
        }
        for (Entity e : new Entity[] {player, target}) {
            Vec3 v = e.m_20184_();
            if (v.f_82480_ < 0.0D && v.f_82480_ > -0.5D) {
                e.m_20334_(v.f_82479_, 0.0D, v.f_82481_);
                e.f_19864_ = true;
            }
        }
    }

    /** Flicker again during an air ambush: appear above and axe-kick them into the ground. */
    private static void meteorKick(ServerPlayer player, State s) {
        LivingEntity target = s.ambush;
        s.ambush = null;
        if (!target.m_6084_()) {
            return;
        }
        Vec3 above = target.m_20182_().m_82520_(0.0D, target.m_20206_() + 0.4D, 0.0D);
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (level.m_45756_(player, player.m_20191_().m_82383_(above.m_82546_(player.m_20182_())))) {
            level.m_8767_(ParticleTypes.f_123759_, player.m_20185_(), player.m_20186_() + 1.0D, player.m_20189_(), 6, 0.2D, 0.5D, 0.2D, 0.02D);
            player.f_8906_.m_9774_(above.f_82479_, above.f_82480_, above.f_82481_, player.m_146908_(), 80.0F);
        }
        float atk = (float) moveAttack(player);
        animate(player, "ninjatools:stomp", 1.6F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, atk * 1.5F));
        HitSounds.heavy(target, 0.8F);
        freeze(target, 1, new Vec3(0.0D, -2.8D, 0.0D));
        player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0));
        s.noFallUntil = now(player) + 60L;
        effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.6F);
        shakeBoth(player, target, 1.0F);
        spike(player, target, Math.max(4.0F, atk * 1.2F), 4.0D, true);
        player.m_5661_(Component.m_237113_("METEOR KICK!").m_130940_(ChatFormatting.GOLD), true);
    }

    /** Two-part airborne sweep: stagger, then a rising roundhouse. */
    private static void hurricane(ServerPlayer player, State s, boolean rising) {
        long now = now(player);
        if (now < s.hurricaneReadyAt || player.m_20096_() || !player.m_6084_() || LeafKicks.busy(player)) return;
        s.hurricaneReadyAt = now + HURRICANE_COOLDOWN;
        s.noFallUntil = now + 50L;
        // Mid-combo (jump + attack) it's the rising kick; after a double jump, the spin in place.
        LeafKicks.start(player, rising ? LeafKicks.RISE : LeafKicks.HURRICANE, (float) moveAttack(player));
        player.m_5661_(Component.m_237113_("LEAF HURRICANE!").m_130940_(ChatFormatting.GREEN), true);
    }

    private static void grab(ServerPlayer player, State s, LivingEntity target) {
        long now = now(player);
        double normal = GRAB_RANGE * assist(player) + 1.0D;
        boolean arm = player.m_20270_(target) > normal && Kits.cloak(player);
        boolean roots = player.m_20270_(target) > normal && !arm && Kits.woodSage(player);
        if (inFlow(target) && now >= s.grabReadyAt) {
            s.grabReadyAt = now + 20L;
            flowDodge((ServerPlayer) target, player.m_269291_().m_269075_(player));
            return;
        }
        if (now < s.grabReadyAt || s.grabbed != null || target == player || !target.m_6084_()
                || player.m_20270_(target) > (arm ? Kits.CHAKRA_ARM_RANGE + 2.0D : roots ? Kits.ROOT_RANGE + 2.0D : normal)) {
            return;
        }
        s.grabReadyAt = now + GRAB_COOLDOWN;
        if (roots) {
            rootBind(player, s, target);
            return;
        }
        if (arm) {
            chakraArm(player, target);
            armBounce(player, s, target);
            return;
        }
        boolean hidden = gates(player) >= HIDDEN_GATE && now >= s.hiddenReadyAt && Taijutsu.on(player, Taijutsu.HIDDEN_LOTUS);
        boolean front = gates(player) > 0 && Taijutsu.on(player, Taijutsu.FRONT_LOTUS);
        if (!target.m_20096_()) {
            if (hidden) {
                hiddenLotus(player, s, target, false);
            } else if (front) {
                frontLotus(player, s, target, false);
            } else if (Taijutsu.on(player, Taijutsu.AIR_THROW)) {
                airThrow(player, s, target);
            }
            return;
        }
        // Sprint + Grab on someone standing, with a Gate open: kick them up and go into a Lotus (4.245).
        if (player.m_20142_() && (hidden || front)) {
            if (hidden) {
                hiddenLotus(player, s, target, true);
            } else {
                frontLotus(player, s, target, true);
            }
            return;
        }
        if (Kits.lightningMode(player)) {
            ligerBomb(player, s, target);
            return;
        }
        // Taijutsu tab: Leaf Iron Grip instead of Grab & throw (same input; only one can be on).
        if (Taijutsu.on(player, Taijutsu.IRON_GRIP)) {
            ironGrip(player, s, target);
            return;
        }
        if (!Taijutsu.on(player, Taijutsu.GRAB)) {
            return;
        }
        s.grabbed = target;
        // With Hiraishin kunai on you, held long enough to warp away with them (Hiraishin.carry).
        s.grabUntil = now + (hasHiraishin(player) ? GRAB_HOLD_HIRAISHIN : GRAB_HOLD);
        holdPose(player, "ninjatools:grab_hold");
        holdPose(target, "ninjatools:gut_punched");
        sound(target, SoundEvents.f_12316_, 1.0F, 0.6F);
        player.m_5661_(Component.m_237113_("GRAB!").m_130940_(ChatFormatting.GOLD), true);
    }

    /** The cloak's chakra arm: a line of flame from your chest to the middle of the target. */
    static void armLine(ServerPlayer player, LivingEntity target) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 from = player.m_146892_().m_82520_(0.0D, -0.3D, 0.0D);
        Vec3 to = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        Vec3 step = to.m_82546_(from);
        int n = (int) Math.ceil(step.m_82553_() * 2.0D);
        for (int i = 0; i <= n; i++) {
            Vec3 p = from.m_82549_(step.m_82490_(i / (double) n));
            level.m_8767_(ParticleTypes.f_123744_, p.f_82479_, p.f_82480_, p.f_82481_, 2, 0.08D, 0.08D, 0.08D, 0.0D);
        }
    }

    /** Tailed beast cloak: a chakra arm shoots out and drags the target right in front of you. */
    private static void chakraArm(ServerPlayer player, LivingEntity target) {
        armLine(player, target);
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        Vec3 front = player.m_20182_().m_82549_(flat.m_82490_(1.2D + target.m_20205_() * 0.5D));
        target.m_6021_(front.f_82479_, front.f_82480_, front.f_82481_);
        target.f_19789_ = 0.0F;
        sound(target, SoundEvents.f_11913_, 0.6F, 1.6F);
        player.m_5661_(Component.m_237113_("CHAKRA ARM!").m_130940_(ChatFormatting.GOLD), true);
    }

    /**
     * After the chakra arm drags them in: slammed into the ground so they bounce up high, falling slowly, open to an air
     * combo (Lion's Barrage pursuit, like the uppercut).
     */
    private static void armBounce(ServerPlayer player, State s, LivingEntity target) {
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(3.0F, (float) moveAttack(player)));
        HitSounds.heavy(target, 0.7F);
        bounceUp(player, target);
        animate(player, "side_kick", 1.0F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        hitFx(((ServerLevel) player.m_9236_()), ClashClient.HIT_HEAVY, target.m_20185_(), target.m_20186_(), target.m_20189_());
        ring(target, ParticleTypes.f_123796_, 0.4D);
        sound(target, SoundEvents.f_215778_, 1.0F, 0.8F);
        sound(target, SoundEvents.f_11913_, 0.7F, 1.0F);
        shakeBoth(player, target, 1.2F);
        player.m_5661_(Component.m_237113_("CHAKRA ARM - BOUNCE!").m_130940_(ChatFormatting.GOLD), true);
        ARM_LOG.info("{} chakra arm bounce on {}", player.m_7755_().getString(), target.m_7755_().getString());
    }

    /** Slammed into the ground by a chakra arm: they bounce up high and fall slowly, open to an air combo. */
    static void dodge(Player player, long ticks) {
        State s = state(player);
        s.dodgeUntil = now(player) + ticks;
    }

    /**
     * True if ShinobiCraft started a punch for this click. Its chain ignores clicks that come faster than its swing (or
     * while another of our moves is playing), and then the hit would land with no punch shown.
     */
    private static boolean freshPunch(Player player) {
        CustomAnimations.Playback playing = CustomAnimations.getPlayback(player);
        return playing != null && playing.age(player) <= 1L;
    }

    /** Already up in the air from one of our moves (KuramaSweep): the jutsu window and the pursuit (Lion's Barrage too), no extra launch. */
    static void airOpen(ServerPlayer player, LivingEntity target) {
        openWindow(player, target);
        startPursuit(player, state(player), target, true);
    }

    static void bounceUp(ServerPlayer player, LivingEntity target) {
        target.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
        freeze(target, 3, new Vec3(0.0D, 1.25D, 0.0D));
        openWindow(player, target);
        startPursuit(player, state(player), target, true);
    }

    /** While grabbed the target hangs in front of you; when time is up they're thrown where you look. */
    private static void holdGrab(ServerPlayer player, State s) {
        LivingEntity target = s.grabbed;
        if (!target.m_6084_() || !player.m_6084_() || player.m_20270_(target) > 8.0F) {
            s.grabbed = null;
            return;
        }
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        Vec3 hold = player.m_20182_().m_82549_(flat.m_82490_(1.2D + target.m_20205_() * 0.5D)).m_82520_(0.0D, 0.3D, 0.0D);
        if (now(player) < s.grabUntil) {
            target.m_6021_(hold.f_82479_, hold.f_82480_, hold.f_82481_);
            target.m_20334_(0.0D, 0.0D, 0.0D);
            target.f_19864_ = true;
            target.f_19789_ = 0.0F;
            return;
        }
        s.grabbed = null;
        target.f_19802_ = 0;
        float damage = Math.max(3.0F, (float) moveAttack(player));
        target.m_6469_(player.m_269291_().m_269075_(player), damage);
        HitSounds.heavy(target, 0.6F);
        // Thrown where you look: aim up to throw high, down to spike them.
        freeze(target, 2, new Vec3(look.f_82479_ * 2.2D, look.f_82480_ * 1.6D + 0.35D, look.f_82481_ * 2.2D));
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        animate(player, "ninjatools:grab_throw", 1.0F);
        try {
            CustomAnimations.stopAnimation(target);
        } catch (Throwable ignored) {
        }
        effects(target, ParticleTypes.f_123766_, 2, SoundEvents.f_12314_, 1.0F, 0.7F);
        sound(target, SoundEvents.f_215778_, 0.8F, 0.9F);
        shakeBoth(player, target, 0.8F);
        player.m_5661_(Component.m_237113_("THROW!").m_130940_(ChatFormatting.GOLD), true);
        trackLaunch(player, target);
        startPursuit(player, s, target, false);
    }

    // ---- Leaf Iron Grip (Taijutsu tab, instead of Grab & throw) ----------------------------------------------------
    // User 2026-11-19: "you grab your opponent by the neck, with your left arm, and you barrage them in the gut at high
    // speed, and the last punch sends them fly (you cant pursuit)". Storyboard tools/preview/neck_grab_preview.py.
    private static final double GRIP_GAP = 0.9D;
    private static final double GRIP_LIFT = 0.08D;
    private static final int GRIP_FIRST = 4;
    private static final int GRIP_EVERY = 3;
    private static final int GRIP_PUNCHES = 10;
    private static final int GRIP_FINISH_AT = GRIP_FIRST + GRIP_EVERY * GRIP_PUNCHES + 1;
    private static final float GRIP_PUNCH = 0.3F;
    private static final float GRIP_LAST = 2.5F;
    private static final double GRIP_FLING = 2.4D;
    private static final double GRIP_FLING_UP = 0.45D;

    private static void ironGrip(ServerPlayer player, State s, LivingEntity target) {
        s.grip = target;
        s.gripStart = now(player);
        freeze(player, GRIP_FINISH_AT + 2, null);
        holdPose(player, "ninjatools:iron_grip_choke");
        holdPose(target, "ninjatools:iron_grip_held");
        sound(target, SoundEvents.f_12316_, 1.0F, 0.5F);
        player.m_5661_(Component.m_237113_("LEAF IRON GRIP!").m_130940_(ChatFormatting.GOLD), true);
        GRIP_LOG.info("{} grips {} by the throat", player.m_7755_().getString(), target.m_7755_().getString());
    }

    private static void tickGrip(ServerPlayer player, State s) {
        LivingEntity t = s.grip;
        long age = now(player) - s.gripStart;
        // Also let go of someone knocked down (the punches would execute them after KO's grace), gone, or in another
        // dimension (distance compares coordinates only) (4.306.1).
        if (!t.m_6084_() || t.m_213877_() || KO.downed(t) || player.m_9236_() != t.m_9236_()
                || !player.m_6084_() || player.m_20270_(t) > 6.0F || KO.downed(player) || Hitstun.stunned(player)) {
            GRIP_LOG.info("{}: grip broken after {}t", player.m_7755_().getString(), age);
            endGrip(player, s);
            return;
        }
        Vec3 dir = flatLook(player);
        if (age < GRIP_FINISH_AT) {
            // Held up by the throat at arm's length, right in front of you.
            Vec3 hold = player.m_20182_().m_82549_(dir.m_82490_(GRIP_GAP + t.m_20205_() * 0.5D)).m_82520_(0.0D, GRIP_LIFT, 0.0D);
            t.m_6021_(hold.f_82479_, hold.f_82480_, hold.f_82481_);
            t.m_20334_(0.0D, 0.0D, 0.0D);
            t.f_19864_ = true;
            t.f_19789_ = 0.0F;
            long since = age - GRIP_FIRST;
            if (since >= 0 && since % GRIP_EVERY == 0 && since / GRIP_EVERY < GRIP_PUNCHES) {
                int n = (int) (since / GRIP_EVERY);
                t.f_19802_ = 0;
                t.m_6469_(player.m_269291_().m_269075_(player), Math.max(1.0F, (float) moveAttack(player) * GRIP_PUNCH));
                t.m_20334_(0.0D, 0.0D, 0.0D);
                animate(player, n % 2 == 0 ? "ninjatools:iron_grip_jab" : "ninjatools:iron_grip_jab2", 1.0F);
                Vec3 gut = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.45D, 0.0D).m_82549_(dir.m_82490_(-t.m_20205_() * 0.5D));
                hitFx((ServerLevel) player.m_9236_(), ClashClient.HIT_LIGHT, gut, dir);
                sound(t, PUNCH, 0.55F, 1.0F + 0.06F * (n % 4));
                NinjaNet.shake(player, 0.25F);
            }
            return;
        }
        // The last one: the choke lets go and everything goes into a rising straight. No pursuit after it.
        s.grip = null;
        stopPose(player, "ninjatools:iron_grip_choke");
        try {
            CustomAnimations.stopAnimation(t);
        } catch (Throwable ignored) {
        }
        animate(player, "ninjatools:iron_grip_finish", 1.0F);
        animate(t, "ninjatools:parried", 1.0F);
        s.lastBigHit = now(player);
        t.f_19802_ = 0;
        t.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, (float) moveAttack(player) * GRIP_LAST));
        freeze(t, 2, new Vec3(dir.f_82479_ * GRIP_FLING, GRIP_FLING_UP, dir.f_82481_ * GRIP_FLING));
        s.pursuit = null;
        HitSounds.heavy(t, 1.0F);
        HitSounds.crack(t);
        effects(t, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.7F);
        ring(t, ParticleTypes.f_123796_, 0.5D);
        shakeBoth(player, t, 1.4F);
        player.m_5661_(Component.m_237113_("LEAF IRON GRIP!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        GRIP_LOG.info("{}: iron grip finished on {}", player.m_7755_().getString(), t.m_7755_().getString());
    }

    private static void endGrip(ServerPlayer player, State s) {
        LivingEntity t = s.grip;
        s.grip = null;
        stopPose(player, "ninjatools:iron_grip_choke");
        unfreeze(player);
        if (t != null) {
            try {
                CustomAnimations.stopAnimation(t);
            } catch (Throwable ignored) {
            }
        }
    }

    /** For the clone assist: their hit launched someone; you get the wall bounce watch and a pursuit. */
    static void assistLaunched(ServerPlayer by, LivingEntity target) {
        trackLaunch(by, target);
        startPursuit(by, state(by), target, false);
    }

    /** For the clone assist: driven into the ground, cratering and ground bouncing like a Slam. */
    static void assistSpike(ServerPlayer by, LivingEntity target, float damage) {
        spike(by, target, damage, 3.5D, true);
    }

    /** Watch a launched entity so it can wall bounce. */
    /** No wall bounce for this flight (CloakShockwave: its fling made the bounce an extra hit nobody clicked for). */
    static void untrackLaunch(LivingEntity target) {
        LAUNCHES.removeIf(l -> l.entity == target);
    }

    static void trackLaunch(ServerPlayer by, LivingEntity target) {
        openWindow(by, target);
        LAUNCHES.removeIf(l -> l.entity == target);
        LAUNCHES.add(new Launch(target, by, now(target) + BOUNCE_WINDOW));
    }

    private static void tickLaunches() {
        Iterator<Launch> it = LAUNCHES.iterator();
        while (it.hasNext()) {
            Launch l = it.next();
            LivingEntity e = l.entity;
            if (!e.m_6084_() || now(e) > l.until) {
                it.remove();
                continue;
            }
            Vec3 pos = e.m_20182_();
            Vec3 step = pos.m_82546_(l.lastPos);
            Vec3 flatStep = new Vec3(step.f_82479_, 0.0D, step.f_82481_);
            Vec3 lastFlat = new Vec3(l.lastStep.f_82479_, 0.0D, l.lastStep.f_82481_);
            l.lastPos = pos;
            l.lastStep = step;
            // Was flying fast, suddenly stopped, and there's a wall right where it was heading.
            if (lastFlat.m_165925_() < BOUNCE_SPEED * BOUNCE_SPEED || flatStep.m_165925_() > 0.15D * 0.15D) {
                continue;
            }
            Vec3 dir = lastFlat.m_82541_();
            if (e.m_9236_().m_45756_(e, e.m_20191_().m_82386_(dir.f_82479_ * 0.4D, 0.0D, dir.f_82481_ * 0.4D))) {
                continue;
            }
            it.remove();
            if (Taijutsu.on(l.by, Taijutsu.WALL_BOUNCE) && !Sparring.tryTech(e)) {
                wallBounce(l.by, e, dir);
            }
        }
    }

    private static void wallBounce(ServerPlayer by, LivingEntity e, Vec3 dir) {
        ARM_LOG.info("wall bounce: {} -> {}", by.m_7755_().getString(), e.m_7755_().getString());
        openWindow(by, e);
        e.f_19802_ = 0;
        float damage = Math.max(3.0F, (float) moveAttack(by) * 0.75F);
        e.m_6469_(by.m_269291_().m_269075_(by), damage);
        e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 2));
        freeze(e, 6, new Vec3(-dir.f_82479_ * 0.6D, 0.45D, -dir.f_82481_ * 0.6D));
        effects(e, ParticleTypes.f_123813_, 1, SoundEvents.f_11913_, 0.7F, 1.1F);
        ring(e, ParticleTypes.f_123759_, 0.3D);
        sound(e, SoundEvents.f_215778_, 1.0F, 0.6F);
        shakeBoth(by, e, 1.0F);
        Component msg = Component.m_237113_("WALL BOUNCE!").m_130940_(ChatFormatting.RED);
        by.m_5661_(msg, true);
        if (e instanceof ServerPlayer p) {
            p.m_5661_(msg, true);
        }
        startPursuit(by, state(by), e, false);
    }

    // ---- taijutsu: Lion's Barrage, Front Lotus, Dynamic Entry, Leaf Gale --------------------

    /** Appear above the target, kick a few times while you both hang there, then axe-kick them into the ground. */
    /** Lion Combo: into their shadow, right behind them as they rise. */
    private static void lionsBarrage(ServerPlayer player, State s, LivingEntity target) {
        if (!target.m_6084_() || !player.m_6084_() || !appearBeside(player, target, true)) {
            return;
        }
        s.lion = target;
        s.lionStart = now(player);
        s.noFallUntil = now(player) + LION_DROP + 60L;
        unfreeze(target);
        unfreeze(player);
        sound(player, SoundEvents.f_12317_, 0.8F, 1.8F);
        player.m_5661_(Component.m_237113_("LION COMBO!").m_130940_(ChatFormatting.GOLD), true);
    }

    /** Real ground (blocks only) under them, how far down (up to `max`). */
    private static double dropHeight(LivingEntity e, double max) {
        Vec3 from = e.m_20182_();
        BlockHitResult hit = e.m_9236_().m_45547_(new ClipContext(from, from.m_82520_(0.0D, -max, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        return hit.m_6662_() == HitResult.Type.MISS ? max : from.f_82480_ - hit.m_82450_().f_82480_;
    }

    private static void tickLion(ServerPlayer player, State s) {
        LivingEntity target = s.lion;
        long t = now(player) - s.lionStart;
        if (!target.m_6084_() || !player.m_6084_() || player.m_20270_(target) > 8.0F || t > LION_DROP) {
            s.lion = null;
            return;
        }
        Vec3 dir = flatDir(player, target);
        int hit = -1;
        for (int i = 0; i < LION_HITS.length; i++) {
            if (t >= LION_HITS[i]) {
                hit = i;
            }
        }
        if (t < LION_PUNCH) {
            // Rising together, faster after every hit; you stay right behind (or, for the flank kicks, beside) them.
            double rise = hit < 0 ? 0.55D : LION_RISE[hit];
            target.m_20256_(new Vec3(0.0D, rise, 0.0D));
            target.f_19864_ = true;
            target.m_183634_();
            boolean flank = hit % 2 == 1;
            Vec3 side = flank ? new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_).m_82490_(hit == 3 ? -1.2D : 1.2D) : dir.m_82490_(-1.2D);
            Vec3 want = target.m_20182_().m_82549_(side).m_82520_(0.0D, -0.3D, 0.0D);
            player.m_20256_(new Vec3(0.0D, rise, 0.0D).m_82549_(want.m_82546_(player.m_20182_()).m_82490_(0.4D)));
            player.f_19864_ = true;
            player.m_183634_();
            if (t % 2 == 0) {
                ((ServerLevel) target.m_9236_()).m_8767_(ParticleTypes.f_123796_, target.m_20185_(), target.m_20186_(), target.m_20189_(),
                        2, 0.2D, 0.1D, 0.2D, 0.01D);
            }
        }
        for (int i = 0; i < LION_HITS.length; i++) {
            if (t == LION_HITS[i]) {
                // The faster they're going, the more it hurts.
                animate(player, i % 2 == 1 ? "spinning_back_kick" : "side_kick", 1.0F);
                player.m_21011_(InteractionHand.MAIN_HAND, true);
                target.f_19802_ = 0;
                PvpMelee.rapid = true;
                target.m_6469_(player.m_269291_().m_269075_(player), Math.max(2.0F, (float) moveAttack(player) * (0.45F + 0.15F * i)));
                PvpMelee.rapid = false;
                HitSounds.rapid(player, target);
                hitFx(((ServerLevel) target.m_9236_()), ClashClient.HIT_LIGHT, target.m_20185_(), target.m_20186_() + target.m_20206_() * 0.5D, target.m_20189_());
                ring(target, ParticleTypes.f_123796_, 0.2D + 0.1D * i);
                shakeBoth(player, target, 0.4F + 0.15F * i);
            }
        }
        if (t == LION_PUNCH) {
            // Over them: a punch that stops them dead and starts them down.
            Vec3 above = target.m_20182_().m_82520_(0.0D, target.m_20206_() + 0.5D, 0.0D);
            if (player.m_9236_().m_45756_(player, player.m_20191_().m_82383_(above.m_82546_(player.m_20182_())))) {
                player.f_8906_.m_9774_(above.f_82479_, above.f_82480_, above.f_82481_, player.m_146908_(), 75.0F);
            }
            animate(player, "right_jab", 1.0F);
            player.m_21011_(InteractionHand.MAIN_HAND, true);
            target.f_19802_ = 0;
            target.m_6469_(player.m_269291_().m_269075_(player), Math.max(2.0F, (float) moveAttack(player) * 0.8F));
            HitSounds.heavy(target, 0.5F);
            freeze(target, (int) (LION_DROP - LION_PUNCH), null);
            freeze(player, (int) (LION_DROP - LION_PUNCH), null);
            shakeBoth(player, target, 0.8F);
        }
        if (t == LION_DROP) {
            // The heel drop: the higher they are, the harder they land.
            s.lion = null;
            double height = dropHeight(target, 60.0D);
            animate(player, "ninjatools:axe_kick", 1.6F);
            player.m_21011_(InteractionHand.MAIN_HAND, true);
            target.f_19802_ = 0;
            target.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, (float) moveAttack(player) * 1.5F));
            HitSounds.heavy(target, 1.0F);
            HitSounds.crack(target);
            freeze(target, 1, new Vec3(0.0D, -3.0D, 0.0D));
            player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
            effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.6F);
            shakeBoth(player, target, 1.5F);
            spike(player, target, Math.min(30.0F, Math.max(3.0F, (float) moveAttack(player)) + (float) height * 0.6F),
                    3.0D + Math.min(height, 25.0D) * 0.15D);
            player.m_5661_(Component.m_237113_("LION COMBO! (" + (int) height + " blocks)").m_130940_(ChatFormatting.GOLD), true);
        }
    }

    /** Wrap up someone in the air: rise together, then dive and piledrive them into the ground. */
    /**
     * Air Throw (an air grab with no Gates open): you catch them by the collar and hang there, heave them up over your
     * head, and hurl them forward. They fly fast and straight (THROW_FLY ticks, a smoke trail), and crash into whatever
     * they hit. While they fly, a chakra dash at them is an Air Chase (dashStrike): you catch them mid-flight and axe
     * kick them down into the ground.
     */
    private static void airThrow(ServerPlayer player, State s, LivingEntity target) {
        s.airThrow = target;
        s.airThrowStart = now(player);
        s.noFallUntil = now(player) + 100L;
        animate(player, "ninjatools:air_grab", 1.0F);
        holdPose(target, "ninjatools:gut_punched");
        freeze(player, AIR_THROW_HOLD, null);
        sound(target, SoundEvents.f_12316_, 1.0F, 0.6F);
        sound(target, PUNCH, 0.8F, 0.7F);
        effects(target, ParticleTypes.f_123797_, 10, SoundEvents.f_12317_, 0.8F, 0.6F);
        shakeBoth(player, target, 0.6F);
        player.m_5661_(Component.m_237113_("AIR THROW!").m_130940_(ChatFormatting.GOLD), true);
    }

    private static void tickAirThrow(ServerPlayer player, State s) {
        LivingEntity target = s.airThrow;
        long t = now(player) - s.airThrowStart;
        if (!target.m_6084_() || !player.m_6084_()) {
            s.airThrow = null;
            return;
        }
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        if (t < AIR_THROW_HOLD) {
            // Held at arm's length, then heaved up over your head (following the animation's arms).
            double k = Math.min(1.0D, Math.max(0.0D, (t - 1.0D) / (AIR_THROW_HOLD - 3.0D)));
            k = k * k * (3.0D - 2.0D * k);
            Vec3 front = flat.m_82490_(1.2D).m_82520_(0.0D, 0.2D, 0.0D);
            Vec3 over = flat.m_82490_(-0.2D).m_82520_(0.0D, 2.1D, 0.0D);
            Vec3 at = player.m_20182_().m_82549_(front.m_82549_(over.m_82546_(front).m_82490_(k)));
            target.m_20256_(Vec3.f_82478_);
            target.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
            target.m_183634_();
            if (t == AIR_THROW_HOLD - 3) {
                sound(target, SoundEvents.f_12317_, 1.0F, 0.5F);
            }
            return;
        }
        // The hurl.
        s.airThrow = null;
        Vec3 dir = new Vec3(look.f_82479_, Math.max(-0.4D, Math.min(0.4D, look.f_82480_)), look.f_82481_).m_82541_();
        animate(player, "ninjatools:air_throw", 1.0F);
        try {
            CustomAnimations.stopAnimation(target);
        } catch (Throwable ignored) {
        }
        Vec3 from = player.m_20182_().m_82549_(flat.m_82490_(1.0D)).m_82520_(0.0D, 1.6D, 0.0D);
        target.m_6021_(from.f_82479_, from.f_82480_, from.f_82481_);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(5.0F, (float) moveAttack(player) * 1.4F));
        HitSounds.heavy(target, 0.8F);
        ServerLevel level = (ServerLevel) player.m_9236_();
        hitFx(level, ClashClient.HIT_MED, from.f_82479_, from.f_82480_, from.f_82481_);
        hitFx(level, ClashClient.HIT_HEAVY, from.f_82479_, from.f_82480_, from.f_82481_);
        for (int i = 0; i < 20; i++) {
            // A ring of wind around the throw line, flying outward.
            double a = Math.PI * 2.0D * i / 20.0D;
            Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_).m_82541_();
            Vec3 up = dir.m_82537_(side).m_82541_();
            Vec3 out = side.m_82490_(Math.cos(a)).m_82549_(up.m_82490_(Math.sin(a)));
            level.m_8767_(ParticleTypes.f_123796_, from.f_82479_, from.f_82480_, from.f_82481_, 0, out.f_82479_, out.f_82480_, out.f_82481_, 0.35D);
        }
        sound(target, SoundEvents.f_215778_, 1.0F, 0.7F);
        sound(target, SoundEvents.f_11913_, 0.6F, 1.4F);
        shakeBoth(player, target, 1.3F);
        s.thrown = target;
        s.thrownFling = dir.m_82490_(AIR_THROW_SPEED);
        s.thrownFlyUntil = now(player) + AIR_THROW_FLY;
        s.thrownUntil = now(player) + AIR_CHASE_WINDOW;
        // You hang there a moment, so the chakra dash after them goes straight.
        freeze(player, 3, new Vec3(0.0D, 0.1D, 0.0D));
        player.m_183634_();
    }

    /** Someone you air-threw, flying: straight and fast with a trail, then falling; crashing into something hurts. */
    private static void tickThrown(ServerPlayer player, State s) {
        LivingEntity target = s.thrown;
        long now = now(player);
        if (!target.m_6084_() || now > s.thrownUntil) {
            s.thrown = null;
            return;
        }
        if (now > s.thrownFlyUntil) {
            if (target.m_20096_()) {
                s.thrown = null;
            }
            return;
        }
        ServerLevel level = (ServerLevel) target.m_9236_();
        level.m_8767_(ParticleTypes.f_123796_, target.m_20185_(), target.m_20186_() + 0.8D, target.m_20189_(), 3, 0.2D, 0.2D, 0.2D, 0.01D);
        level.m_8767_(ParticleTypes.f_123759_, target.m_20185_(), target.m_20186_() + 0.8D, target.m_20189_(), 1, 0.1D, 0.1D, 0.1D, 0.0D);
        boolean crashed = target.f_19862_ || (target.m_20096_() && now > s.thrownFlyUntil - AIR_THROW_FLY + 2L);
        if (crashed) {
            s.thrown = null;
            hitFx(level, ClashClient.HIT_HEAVY, target.m_20185_(), target.m_20186_() + 0.8D, target.m_20189_());
            ring(target, ParticleTypes.f_123796_, 0.45D);
            sound(target, SoundEvents.f_11913_, 1.0F, 0.8F);
            target.f_19802_ = 0;
            target.m_6469_(player.m_269291_().m_269075_(player), Math.max(3.0F, (float) moveAttack(player) * 0.7F));
            freeze(target, 4, new Vec3(0.0D, 0.2D, 0.0D));
            NinjaNet.shake(target, 1.2F);
            Component msg = Component.m_237113_("CRASH!").m_130940_(ChatFormatting.GOLD);
            player.m_5661_(msg, true);
            if (target instanceof ServerPlayer tp) {
                tp.m_5661_(msg, true);
            }
            return;
        }
        target.m_20256_(s.thrownFling);
        target.f_19864_ = true;
        target.m_183634_();
    }

    /**
     * Front Lotus (reworked 4.245, user-approved plan): from the ground they're kicked up first; then Shadow of the
     * Dancing Leaf (you appear right under them, rising with them), the bandage wrap at the top (drawn spiral), and the
     * spinning pile driver: the higher you were, the harder and the bigger the crater.
     */
    private static void frontLotus(ServerPlayer player, State s, LivingEntity target, boolean fromGround) {
        s.lotus = target;
        s.lotusStart = now(player);
        s.lotusFromGround = fromGround;
        s.lotusDriveStart = -1L;
        s.noFallUntil = now(player) + 80L;
        animate(player, fromGround ? "ninjatools:ult_uppercut" : "right_hook", 1.0F);
        freeze(target, 1, new Vec3(0.0D, fromGround ? 1.6D : 1.3D, 0.0D));
        ring(target, ParticleTypes.f_123796_, 0.3D);
        ServerLevel lvl = (ServerLevel) player.m_9236_();
        hitFx(lvl, ClashClient.HIT_HEAVY, target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.4D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D));
        for (int i = 0; i < 6; i++) {
            Vec3 b = target.m_20182_().m_82520_((player.m_217043_().m_188500_() - 0.5D) * 1.6D, 0.0D, (player.m_217043_().m_188500_() - 0.5D) * 1.6D);
            speedLine(lvl, b, b.m_82520_(0.0D, 6.0D + player.m_217043_().m_188500_() * 3.0D, 0.0D), 7);
        }
        sound(target, SoundEvents.f_12314_, 1.0F, 0.7F);
        player.m_5661_(Component.m_237113_("FRONT LOTUS!").m_130940_(ChatFormatting.GOLD), true);
    }

    private static void tickLotus(ServerPlayer player, State s) {
        LivingEntity target = s.lotus;
        long t = now(player) - s.lotusStart;
        boolean driving = s.lotusDriveStart >= 0L;
        if (!target.m_6084_() || !player.m_6084_() || target.m_9236_() != player.m_9236_()
                || driving && now(player) - s.lotusDriveStart > LOTUS_DRIVE_MAX) {
            s.lotus = null;
            stopPose(player, "ninjatools:grab_hold");
            return;
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (driving) {
            driveTick(player, s, target, level);
            return;
        }
        if (t < LOTUS_SHADOW) {
            return;
        }
        if (t == LOTUS_SHADOW) {
            // Shadow of the Dancing Leaf: right behind them and a little under, so your camera sees them ahead of you.
            Vec3 from = player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
            Vec3 dir = flatDir(player, target);
            Vec3 behind = target.m_20182_().m_82546_(dir.m_82490_(1.0D)).m_82520_(0.0D, -0.7D, 0.0D);
            if (level.m_45756_(player, player.m_20191_().m_82383_(behind.m_82546_(player.m_20182_())))) {
                Vec3 look = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D).m_82546_(behind.m_82520_(0.0D, player.m_20192_(), 0.0D));
                float yaw = (float) Math.toDegrees(Math.atan2(-look.f_82479_, look.f_82481_));
                player.f_8906_.m_9774_(behind.f_82479_, behind.f_82480_, behind.f_82481_, yaw, -20.0F);
            }
            speedLine(level, from, player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D), 6);
            sound(player, SoundEvents.f_12317_, 0.8F, 1.6F);
        }
        if (t < LOTUS_WRAP) {
            // Rising together.
            target.m_20256_(new Vec3(0.0D, 0.55D, 0.0D));
            target.f_19864_ = true;
            player.m_20256_(new Vec3(0.0D, 0.55D, 0.0D));
            player.f_19864_ = true;
            target.m_183634_();
            player.m_183634_();
            return;
        }
        if (t == LOTUS_WRAP) {
            holdPose(player, "ninjatools:grab_hold");
            sound(target, SoundEvents.f_12316_, 1.0F, 0.5F);
            player.m_5661_(Component.m_237113_("BANDAGE WRAP!").m_130940_(ChatFormatting.GOLD), true);
        }
        if (t < LOTUS_DRIVE) {
            // The wrap at the top: both held, bandages from your hands winding round them.
            target.m_20256_(Vec3.f_82478_);
            player.m_20256_(Vec3.f_82478_);
            target.f_19864_ = true;
            player.f_19864_ = true;
            Vec3 hands = player.m_20182_().m_82520_(0.0D, 1.2D, 0.0D);
            double a = (t - LOTUS_WRAP) * 1.3D;
            Vec3 round = target.m_20182_().m_82520_(Math.cos(a) * 0.45D, target.m_20206_() * (0.25D + 0.6D * ((t - LOTUS_WRAP) / (double) (LOTUS_DRIVE - LOTUS_WRAP))), Math.sin(a) * 0.45D);
            NinjaNet.airSlice(level, AirSliceClient.BANDAGE, hands, round, 2);
            if (t % 3 == 0) {
                NinjaNet.airSlice(level, AirSliceClient.SPIRAL, target.m_20182_(), new Vec3(0.55D, target.m_20206_(), 1.5D), 4);
            }
            return;
        }
        // The spinning pile driver starts: you on top, both flipped upside down and spinning (FlipClient), still holding
        // them (grab_hold kept), falling together (driveTick), the higher the harder.
        s.lotusGround = groundUnder(level, target.m_20182_());
        s.lotusHeight = Math.max(0.0D, target.m_20186_() - s.lotusGround);
        s.lotusDriveStart = now(player);
        int fall = (int) Math.ceil(s.lotusHeight / LOTUS_DRIVE_SPEED) + 4;
        NinjaNet.flip(player, fall);
        NinjaNet.flip(target, fall);
        holdPose(target, "ninjatools:gut_punched");
        sound(target, SoundEvents.f_12317_, 1.0F, 0.4F);
        driveTick(player, s, target, level);
    }

    /** One tick of the drive: both falling, you on top, a small wind spiral spinning round you both; lands near the ground. */
    private static void driveTick(ServerPlayer player, State s, LivingEntity target, ServerLevel level) {
        Vec3 pos = target.m_20182_();
        double next = Math.max(s.lotusGround, pos.f_82480_ - LOTUS_DRIVE_SPEED);
        Vec3 to = new Vec3(pos.f_82479_, next, pos.f_82481_);
        target.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
        target.m_20256_(Vec3.f_82478_);
        target.f_19864_ = true;
        target.m_183634_();
        Vec3 onTop = to.m_82520_(0.0D, target.m_20206_(), 0.0D);
        // Your camera stays as it is (no spinning or forced look-down).
        player.f_8906_.m_9774_(onTop.f_82479_, onTop.f_82480_, onTop.f_82481_, player.m_146908_(), player.m_146909_());
        player.m_183634_();
        NinjaNet.airSlice(level, AirSliceClient.SPIRAL, to.m_82520_(0.0D, -0.5D, 0.0D), new Vec3(1.3D, target.m_20206_() + 2.4D, 1.5D), 3);
        speedLine(level, to.m_82520_(0.0D, target.m_20206_() + 1.0D, 0.0D), to.m_82520_(0.0D, target.m_20206_() + 4.0D, 0.0D), 3);
        if (next > s.lotusGround + 1.0D) {
            return;
        }
        s.lotus = null;
        stopPose(player, "ninjatools:grab_hold");
        try {
            CustomAnimations.stopAnimation(target);
        } catch (RuntimeException ex) {
            // Nothing playing.
        }
        float scale = (float) Math.min(3.0D, 1.0D + s.lotusHeight / 8.0D);
        LOG_LOTUS.info("Front Lotus pile driver from {} blocks up (x{})", String.format("%.1f", s.lotusHeight), String.format("%.2f", scale));
        spike(player, target, Math.max(6.0F, (float) moveAttack(player) * 2.5F) * scale, Math.min(9.0D, 4.5D + s.lotusHeight / 6.0D));
    }

    private static final org.apache.logging.log4j.Logger LOG_LOTUS = org.apache.logging.log4j.LogManager.getLogger("ninjatools/lotus");

    /** Stops a held pose if it's the one playing. */
    private static void stopPose(ServerPlayer p, String id) {
        try {
            if (CustomAnimations.isPlaying(p, id)) {
                CustomAnimations.stopAnimation(p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }

    /** The top of the ground under pos (up to 64 down). m_46859_ isEmptyBlock. */
    static double groundUnderPublic(ServerLevel level, Vec3 pos) {
        return groundUnder(level, pos);
    }

    static void stopPoseOf(ServerPlayer p, String id) {
        stopPose(p, id);
    }

    private static double groundUnder(ServerLevel level, Vec3 pos) {
        net.minecraft.core.BlockPos b = net.minecraft.core.BlockPos.m_274561_(pos.f_82479_, pos.f_82480_, pos.f_82481_);
        for (int i = 0; i < 64; i++) {
            if (!level.m_46859_(b)) {
                return b.m_123342_() + 1.0D;
            }
            b = b.m_7495_();
        }
        return pos.f_82480_ - 64.0D;
    }

    private static void hiddenLotus(ServerPlayer player, State s, LivingEntity target, boolean fromGround) {
        long now = now(player);
        // The Gates' price: it burns some of your health (never below half a heart).
        player.m_21153_(Math.max(1.0F, player.m_21223_() - player.m_21233_() * HIDDEN_HEALTH_COST));
        s.hiddenBeats = 0;
        s.hiddenSwing = -1000L;
        s.hidden = target;
        s.hiddenStart = now;
        s.hiddenReadyAt = now + HIDDEN_COOLDOWN;
        Cooldowns.startFixed(player, "Hidden Lotus", HIDDEN_COOLDOWN);
        s.hiddenFlight = null;
        s.noFallUntil = now + HIDDEN_FIRST_HIT + HIDDEN_HIT_EVERY * HIDDEN_HITS + YOYO_TICKS + 60L;
        animate(player, "spinning_back_kick", 1.0F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        freeze(target, 1, new Vec3(0.0D, 1.7D, 0.0D));
        freeze(player, 1, new Vec3(0.0D, 1.5D, 0.0D));
        effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.6F);
        ring(target, ParticleTypes.f_123796_, 0.5D);
        shakeBoth(player, target, 1.0F);
        NinjaSounds.at(target, NinjaSounds.URA_RENGE, 2.0F, 1.0F);
        player.m_5661_(Component.m_237113_("HIDDEN LOTUS!").m_130940_(ChatFormatting.RED), true);
    }

    private static void tickHidden(ServerPlayer player, State s) {
        LivingEntity target = s.hidden;
        long t = now(player) - s.hiddenStart;
        long dive = HIDDEN_FIRST_HIT + HIDDEN_HIT_EVERY * HIDDEN_HITS;
        if (!target.m_6084_() || !player.m_6084_() || target.m_9236_() != player.m_9236_() || t > dive + YOYO_TICKS) {
            s.hidden = null;
            return;
        }
        if (t > dive) {
            yoyo(player, s, target, t - dive);
            return;
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (t < HIDDEN_FIRST_HIT || (t - HIDDEN_FIRST_HIT) % HIDDEN_HIT_EVERY != 0) {
            // Halfway through a strike: copy yourself mid-punch, to show as an afterimage once you flicker away.
            long since = t - HIDDEN_FIRST_HIT;
            if (since >= 0 && since % HIDDEN_HIT_EVERY == HIDDEN_HIT_EVERY / 2 && since / HIDDEN_HIT_EVERY < HIDDEN_HITS) {
                NinjaNet.afterimage(player, (int) (HIDDEN_HIT_EVERY - HIDDEN_HIT_EVERY / 2));
            }
            // Between hits they fly on to the next point of the star, trailing speed lines.
            if (s.hiddenFlight != null) {
                target.m_20256_(s.hiddenFlight);
                target.f_19864_ = true;
                target.m_183634_();
                Vec3 mid = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
                if (t % 2 == 0) {
                    speedLine(level, mid.m_82546_(s.hiddenFlight.m_82490_(2.5D)), mid, 5);
                }
            }
            return;
        }
        int hit = (int) ((t - HIDDEN_FIRST_HIT) / HIDDEN_HIT_EVERY);
        boolean last = hit >= HIDDEN_HITS;
        Vec3 pos = target.m_20182_();
        // Pinball: this hit sends them to the next point of a star around where the first hit landed. The points are
        // 135 degrees apart, so every flight crosses near the middle and the path draws a star.
        Vec3 dir = null;
        s.hiddenFlight = null;
        if (!last) {
            if (hit == 0) {
                s.hiddenCenter = pos;
                s.hiddenAngle = Math.atan2(pos.f_82481_ - player.m_20189_(), pos.f_82479_ - player.m_20185_());
            } else {
                s.hiddenAngle += HIDDEN_STAR_TURN;
            }
            Vec3 next = s.hiddenCenter.m_82520_(Math.cos(s.hiddenAngle) * HIDDEN_STAR_RADIUS,
                    HIDDEN_RISE * (hit + 1) + (hit % 2 == 0 ? 0.6D : -0.4D), Math.sin(s.hiddenAngle) * HIDDEN_STAR_RADIUS);
            Vec3 to = next.m_82546_(pos);
            double dist = to.m_82553_();
            dir = dist < 0.5D ? flatDir(player, target) : to.m_82490_(1.0D / dist);
            s.hiddenFlight = dir.m_82490_(Math.min(HIDDEN_MAX_SPEED, Math.max(1.0D, dist) / HIDDEN_HIT_EVERY));
        }
        // Get there first (your afterimage stays behind): on the side of them this hit sends them away from (right
        // above them for the last one), facing them.
        Vec3 blinkFrom = player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
        Vec3 above = pos.m_82520_(0.0D, target.m_20206_() + 0.4D, 0.0D);
        Vec3[] spots = last ? new Vec3[] {above}
                : new Vec3[] {pos.m_82546_(dir.m_82490_(HIDDEN_SPOT)), pos.m_82546_(dir.m_82490_(HIDDEN_SPOT * 0.6D)), above};
        Vec3 from = player.m_20182_();
        Vec3 aim = pos.m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        for (Vec3 spot : spots) {
            if (level.m_45756_(player, player.m_20191_().m_82383_(spot.m_82546_(from)))) {
                Vec3 look = aim.m_82546_(spot.m_82520_(0.0D, player.m_20192_(), 0.0D));
                float yaw = (float) Math.toDegrees(Math.atan2(-look.f_82479_, look.f_82481_));
                float pitch = last ? 80.0F
                        : (float) -Math.toDegrees(Math.atan2(look.f_82480_, Math.sqrt(look.f_82479_ * look.f_82479_ + look.f_82481_ * look.f_82481_)));
                player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, yaw, pitch);
                break;
            }
        }
        // The blink: a sharp white line from where you were to where you strike.
        speedLine(level, blinkFrom, player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D), 6);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        target.f_19802_ = 0;
        float atk = (float) moveAttack(player);
        if (!last) {
            animate(player, COMBO_ANIMS[hit % COMBO_ANIMS.length], 1.0F);
            // A beat hit: M1 right on the strike adds a harder hit.
            // Forgiving (user: "too hard to pull off"): any M1 since the last strike counts, one per strike.
            boolean beat = now(player) - s.hiddenSwing <= HIDDEN_HIT_EVERY + HIDDEN_BEAT;
            if (beat) {
                s.hiddenSwing = -1000L;
            }
            if (beat) {
                s.hiddenBeats++;
                player.m_5661_(Component.m_237113_("BEAT! x" + s.hiddenBeats).m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
            }
            PvpMelee.rapid = true;
            target.m_6469_(player.m_269291_().m_269075_(player), Math.max(2.0F, atk * 0.5F) * (beat ? 1.8F : 1.0F));
            PvpMelee.rapid = false;
            HitSounds.rapid(player, target);
            // The hit's own knockback is replaced by the flight to the next point.
            target.m_20256_(s.hiddenFlight);
            target.f_19864_ = true;
            target.m_183634_();
            freeze(player, (int) HIDDEN_HIT_EVERY, null);
            // A flash for the impact, like the manga's bursts.
            hitFx(level, ClashClient.HIT_HEAVY, aim.f_82479_, aim.f_82480_, aim.f_82481_);
            effects(target, ParticleTypes.f_123797_, 10, SoundEvents.f_12316_, 1.0F, 0.9F + 0.08F * hit);
            sound(player, SoundEvents.f_12317_, 0.5F, 1.6F + 0.05F * hit);
            NinjaNet.shake(player, 0.4F);
            NinjaNet.shake(target, 0.4F);
            return;
        }
        // The last strike sends them flying away; the bandage catches them for the yo-yo (yoyo()).
        animate(player, "side_kick", 1.0F);
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, atk));
        Vec3 away = flatDir(player, target);
        target.m_20256_(away.m_82490_(1.5D).m_82520_(0.0D, 0.25D, 0.0D));
        target.f_19864_ = true;
        sound(player, SoundEvents.f_12317_, 1.0F, 0.6F);
        player.m_5661_(Component.m_237113_("BANDAGE!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
    }

    /**
     * Hidden Lotus finish (4.245): the bandage whips them back to you (drawn bandage line, yanked in over YOYO_TICKS),
     * and you meet them with a punch and kick together that drives them into the ground. Beat hits make it harder.
     */
    private static void yoyo(ServerPlayer player, State s, LivingEntity target, long k) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 hand = player.m_20182_().m_82520_(0.0D, 1.2D, 0.0D);
        Vec3 dir = flatDir(player, target);
        player.m_20256_(Vec3.f_82478_);
        player.f_19864_ = true;
        // The bandage from your hand to them, the whole time.
        NinjaNet.airSlice(level, AirSliceClient.BANDAGE, hand, target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D), 2);
        if (k <= YOYO_FLING) {
            // Flying out to the end of the bandage (the last strike's push).
            target.m_183634_();
            return;
        }
        if (k <= YOYO_FLING + YOYO_HANG) {
            // Hanging at the end of it, taut.
            target.m_20256_(Vec3.f_82478_);
            target.f_19864_ = true;
            if (k == YOYO_FLING + 1) {
                s.yoyoFrom = target.m_20182_();
                sound(target, SoundEvents.f_12316_, 1.0F, 0.5F);
            }
            return;
        }
        // Yanked back to meet your punch and kick.
        Vec3 from = s.yoyoFrom != null ? s.yoyoFrom : target.m_20182_();
        Vec3 meet = player.m_20182_().m_82549_(dir.m_82490_(1.4D));
        double f = Math.min(1.0D, (k - YOYO_FLING - YOYO_HANG) / (double) (YOYO_TICKS - YOYO_FLING - YOYO_HANG));
        Vec3 to = from.m_82549_(meet.m_82546_(from).m_82490_(f * f));
        target.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
        target.m_20256_(Vec3.f_82478_);
        target.f_19864_ = true;
        if (k == YOYO_FLING + YOYO_HANG + 1) {
            sound(target, SoundEvents.f_12317_, 1.2F, 0.5F);
            animate(player, "right_jab", 1.0F);
        }
        if (k < YOYO_TICKS) {
            return;
        }
        // The meet: a moment of slow motion as the punch and kick land.
        NinjaNet.slowMo(player, 8);
        if (target instanceof ServerPlayer tp) {
            NinjaNet.slowMo(tp, 8);
        }
        s.hidden = null;
        float atk = (float) moveAttack(player);
        float bonus = 1.0F + 0.25F * Math.min(4, s.hiddenBeats);
        animate(player, "spinning_back_kick", 1.0F);
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(6.0F, atk * 2.0F) * bonus);
        HitSounds.heavy(target, 1.0F);
        Vec3 aim = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        hitFx(level, ClashClient.HIT_HEAVY, aim, dir);
        hitFx(level, ClashClient.BURST, aim, dir);
        freeze(target, 1, new Vec3(0.0D, -3.2D, 0.0D));
        player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
        NinjaNet.airSlice(level, AirSliceClient.BLUE_LINE, aim, aim.m_82520_(0.0D, -12.0D, 0.0D), 8);
        NinjaSounds.at(target, NinjaSounds.URA_RENGE, 2.0F, 1.0F);
        shakeBoth(player, target, 1.8F);
        LOG_LOTUS.info("Hidden Lotus yo-yo finish ({} beat hits, x{})", s.hiddenBeats, String.format("%.2f", bonus));
        spike(player, target, Math.max(8.0F, atk * 3.0F) * bonus, 6.0D);
    }

    /** Whatever anyone had going on this player stops: holds, launches, lotuses, grabs, chases, the Ultimate. */
    private static void breakFree(ServerPlayer player) {
        FREEZES.removeIf(f -> f.entity() == player);
        if (CRUMPLES.remove(player) != null) {
            endCrumple(player, true);
        }
        SPIKES.removeIf(sp -> sp.entity() == player);
        LAUNCHES.removeIf(l -> l.entity == player);
        for (State a : STATES.values()) {
            if (a.pursuit == player) {
                a.pursuit = null;
            }
            if (a.lion == player) {
                a.lion = null;
            }
            if (a.lotus == player) {
                a.lotus = null;
            }
            if (a.hidden == player) {
                a.hidden = null;
            }
            if (a.ambush == player) {
                a.ambush = null;
            }
            if (a.grabbed == player) {
                a.grabbed = null;
            }
            if (a.blitz == player) {
                a.blitz = null;
            }
            if (a.ult == player) {
                a.ult = null;
            }
            if (a.liger == player) {
                a.liger = null;
            }
            a.barrageHits.remove(player);
        }
    }

    /** Sharingan: you see the hit coming and sidestep it, leaving an afterimage (once every few seconds). */
    private static boolean sharinganEvade(ServerPlayer player, DamageSource source) {
        Entity from = source.m_7639_();
        if (!enabled.get() || from == null || from == player || !player.m_6084_() || guarding(player) || !Kits.sharingan(player)) {
            return false;
        }
        State s = state(player);
        long now = now(player);
        if (now < s.evadeReadyAt) {
            return false;
        }
        s.evadeReadyAt = now + EVADE_COOLDOWN;
        Cooldowns.startFixed(player, "Sharingan Evasion", EVADE_COOLDOWN);
        // The rest of that attack misses too.
        s.dodgeUntil = now + 6L;
        NinjaNet.afterimage(player, 0);
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 pos = player.m_20182_();
        Vec3 away = flatDir(from, player);
        Vec3 side = new Vec3(-away.f_82481_, 0.0D, away.f_82479_);
        double first = level.f_46441_.m_188501_() < 0.5F ? 1.0D : -1.0D;
        for (double sign : new double[] {first, -first}) {
            Vec3 spot = pos.m_82549_(side.m_82490_(EVADE_STEP * sign));
            if (level.m_45756_(player, player.m_20191_().m_82383_(spot.m_82546_(pos)))) {
                float yaw = (float) Math.toDegrees(Math.atan2(-(from.m_20185_() - spot.f_82479_), from.m_20189_() - spot.f_82481_));
                player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, yaw, player.m_146909_());
                break;
            }
        }
        level.m_8767_(ParticleTypes.f_123759_, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_, 8, 0.3D, 0.5D, 0.3D, 0.02D);
        sound(player, SoundEvents.f_12317_, 0.8F, 1.8F);
        player.m_5661_(Component.m_237113_("SHARINGAN EVASION!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        if (from instanceof ServerPlayer fp) {
            fp.m_5661_(Component.m_237113_("EVADED!").m_130940_(ChatFormatting.RED), true);
        }
        return true;
    }

    /** Lightning Chakra Mode heavy: rush in at lightning speed and clothesline them. */
    private static void lariat(ServerPlayer player, State s, LivingEntity target, float charge) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 from = player.m_20182_();
        if (player.m_20270_(target) > 2.5F) {
            appearBeside(player, target, false);
        }
        // The lightning streak you leave on the way.
        Vec3 to = player.m_20182_();
        for (int i = 0; i <= 16; i++) {
            Vec3 p = from.m_82549_(to.m_82546_(from).m_82490_(i / 16.0D));
            level.m_8767_(ParticleTypes.f_175830_, p.f_82479_, p.f_82480_ + 1.0D, p.f_82481_, 3, 0.15D, 0.4D, 0.15D, 0.05D);
        }
        Vec3 dir = flatDir(player, target);
        float damage = (float) moveAttack(player) * (2.6F + 2.6F * charge);
        s.breaking = true;
        target.m_6469_(player.m_269291_().m_269075_(player), damage);
        HitSounds.heavy(target, 0.8F);
        s.breaking = false;
        trackLaunch(player, target);
        startPursuit(player, s, target, false);
        double power = 1.6D + charge;
        freeze(target, 3, new Vec3(dir.f_82479_ * power, 0.7D, dir.f_82481_ * power));
        animate(player, "right_hook", 1.0F);
        level.m_8767_(ParticleTypes.f_175830_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 40, 0.4D, 0.6D, 0.4D, 0.4D);
        scSound(target, "electricity", SoundEvents.f_12089_, 1.0F, 1.0F);
        sound(target, SoundEvents.f_12314_, 1.0F, 0.7F);
        shakeBoth(player, target, 1.5F);
        sharinganCopy(target, COPY_LARIAT);
        player.m_5661_(Component.m_237113_("LARIAT!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
    }

    /** Lightning armor: whoever punched you gets shocked back, staggered and pushed off (at most every SHOCK_EVERY ticks). */
    private static void shock(ServerPlayer armored, LivingEntity hitter) {
        State s = state(armored);
        long now = now(armored);
        if (now < s.shockReadyAt) {
            return;
        }
        s.shockReadyAt = now + SHOCK_EVERY;
        shocking = true;
        try {
            hitter.f_19802_ = 0;
            // Plain lightning damage, not an attack of yours: no combo, momentum or counter hit from a shock.
            hitter.m_6469_(armored.m_269291_().m_269548_(), Math.max(1.0F, (float) moveAttack(armored) * 0.3F));
        } finally {
            shocking = false;
        }
        Vec3 away = flatDir(armored, hitter);
        hitter.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 10, 3, false, false));
        freeze(hitter, 2, new Vec3(away.f_82479_ * 0.5D, 0.2D, away.f_82481_ * 0.5D));
        ((ServerLevel) hitter.m_9236_()).m_8767_(ParticleTypes.f_175830_, hitter.m_20185_(), hitter.m_20186_() + 1.0D, hitter.m_20189_(),
                20, 0.3D, 0.5D, 0.3D, 0.3D);
        sound(hitter, SoundEvents.f_12089_, 0.5F, 1.6F);
        if (hitter instanceof ServerPlayer hp) {
            hp.m_5661_(Component.m_237113_("SHOCKED!").m_130940_(ChatFormatting.YELLOW), true);
        }
    }

    /** Lightning Chakra Mode heavy in the air: appear above them and heel-drop them into the ground. */
    private static void guillotineDrop(ServerPlayer player, State s, LivingEntity target, float charge) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 from = player.m_20182_();
        Vec3 above = target.m_20182_().m_82520_(0.0D, target.m_20206_() + 0.5D, 0.0D);
        if (level.m_45756_(player, player.m_20191_().m_82383_(above.m_82546_(from)))) {
            NinjaNet.afterimage(player, 0);
            player.f_8906_.m_9774_(above.f_82479_, above.f_82480_, above.f_82481_, player.m_146908_(), 80.0F);
        }
        animate(player, "ninjatools:axe_kick", 2.0F);
        float atk = (float) moveAttack(player);
        s.breaking = true;
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), atk * (2.0F + 2.0F * charge));
        HitSounds.heavy(target, 0.9F);
        s.breaking = false;
        FREEZES.removeIf(f -> f.entity() == target);
        freeze(target, 1, new Vec3(0.0D, -3.0D, 0.0D));
        spike(player, target, Math.max(8.0F, atk * (3.0F + 2.0F * charge)), 4.5D);
        level.m_8767_(ParticleTypes.f_175830_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 50, 0.4D, 0.8D, 0.4D, 0.4D);
        sound(target, SoundEvents.f_12090_, 0.8F, 1.4F);
        sound(target, SoundEvents.f_12314_, 1.0F, 0.6F);
        s.noFallUntil = now(player) + 60L;
        shakeBoth(player, target, 1.6F);
        sharinganCopy(target, COPY_GUILLOTINE);
        player.m_5661_(Component.m_237113_("GUILLOTINE DROP!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
    }

    /** A wooden pillar going up, then (after PILLAR_STANDS) taking away exactly the logs it placed. */
    private static final class Pillar {
        final ServerLevel level;
        final BlockPos base;
        final long removeAt;
        final List<BlockPos> placed = new ArrayList<>();
        int grown;

        Pillar(ServerLevel level, BlockPos base, long removeAt) {
            this.level = level;
            this.base = base;
            this.removeAt = removeAt;
        }
    }

    private static final List<Pillar> PILLARS = new ArrayList<>();

    /** Wood Pillar: launch whoever stands over that spot, then grow logs up out of the ground there. */
    private static void woodPillar(ServerPlayer player, BlockPos ground, float charge) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 top = Vec3.m_82539_(ground.m_7494_());
        // Under the nearest one standing close to where you aimed, if any.
        LivingEntity under = null;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new AABB(top, top).m_82400_(2.5D))) {
            if (e != player && e.m_6084_() && !e.m_7307_(player)
                    && (under == null || e.m_20182_().m_82554_(top) < under.m_20182_().m_82554_(top))) {
                under = e;
            }
        }
        BlockPos base = under != null ? under.m_20183_().m_7495_() : ground;
        Vec3 center = Vec3.m_82539_(base.m_7494_());
        float damage = (float) moveAttack(player) * (1.5F + 1.5F * charge);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new AABB(center, center).m_82400_(PILLAR_CATCH).m_82363_(0.0D, PILLAR_HEIGHT, 0.0D))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player)) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            FREEZES.removeIf(f -> f.entity() == e);
            freeze(e, 1, new Vec3(0.0D, 1.4D + 0.4D * charge, 0.0D));
            trackLaunch(player, e);
            NinjaNet.shake(e, 1.2F);
            sharinganCopy(e, COPY_PILLAR);
        }
        PILLARS.add(new Pillar(level, base, now(player) + PILLAR_STANDS));
        level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_49999_.m_49966_()), center.f_82479_, center.f_82480_,
                center.f_82481_, 40, 0.6D, 0.2D, 0.6D, 0.1D);
        scSound(level, center, "woodspawn", SoundEvents.f_12630_, 1.2F, 1.0F);
        sound(player, SoundEvents.f_11913_, 0.5F, 1.4F);
        player.m_5661_(Component.m_237113_("WOOD RELEASE: PILLAR!").m_130944_(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD), true);
    }

    /** Grow each pillar a log per tick (only into empty space), and take its logs away when its time is up. */
    private static void tickPillars() {
        Iterator<Pillar> it = PILLARS.iterator();
        while (it.hasNext()) {
            Pillar p = it.next();
            if (p.level.m_46467_() >= p.removeAt) {
                for (BlockPos pos : p.placed) {
                    if (p.level.m_8055_(pos).m_60713_(Blocks.f_49999_)) {
                        p.level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 3);
                    }
                }
                it.remove();
                continue;
            }
            if (p.grown < PILLAR_HEIGHT) {
                BlockPos pos = p.base.m_6630_(p.grown + 1);
                p.grown++;
                if (p.level.m_8055_(pos).m_60795_()) {
                    p.level.m_7731_(pos, Blocks.f_49999_.m_49966_(), 3);
                    p.placed.add(pos);
                    scSound(p.level, Vec3.m_82512_(pos), "woodgrow", SoundEvents.f_12635_, 0.6F, 1.0F);
                } else {
                    // Something solid in the way: the pillar stops growing there.
                    p.grown = PILLAR_HEIGHT;
                }
            }
        }
    }

    /** Root Bind: roots burst out of the ground and hold them in place. */
    private static void rootBind(ServerPlayer player, State s, LivingEntity target) {
        s.rooted = target;
        s.rootedUntil = now(player) + ROOT_TICKS;
        FREEZES.removeIf(f -> f.entity() == target);
        freeze(target, ROOT_TICKS, null);
        ServerLevel level = (ServerLevel) player.m_9236_();
        level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_49999_.m_49966_()), target.m_20185_(), target.m_20186_() + 0.3D,
                target.m_20189_(), 40, 0.4D, 0.3D, 0.4D, 0.1D);
        scSound(target, "wood_click", SoundEvents.f_12635_, 1.2F, 1.0F);
        sound(target, SoundEvents.f_12630_, 1.0F, 0.7F);
        Component msg = Component.m_237113_("WOOD RELEASE: ROOT BIND!").m_130944_(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD);
        player.m_5661_(msg, true);
        if (target instanceof ServerPlayer tp) {
            tp.m_5661_(msg, true);
        }
    }

    /** Roots creeping up the bound one until they let go. */
    private static void tickRoots(ServerPlayer player, State s) {
        LivingEntity target = s.rooted;
        if (!target.m_6084_() || now(player) >= s.rootedUntil) {
            s.rooted = null;
            return;
        }
        if (now(player) % 3 == 0) {
            ((ServerLevel) target.m_9236_()).m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_49999_.m_49966_()),
                    target.m_20185_(), target.m_20186_() + 0.4D, target.m_20189_(), 6, 0.35D, 0.4D, 0.35D, 0.0D);
        }
    }

    /** Frog Stomp: dive straight down, then a shockwave ring on landing that launches everyone around. */
    private static void tickStomp(ServerPlayer player, State s) {
        if (!player.m_6084_() || now(player) - s.stompStart > 60L) {
            s.stompStart = -1L;
            return;
        }
        if (!player.m_20096_()) {
            player.m_20334_(0.0D, -STOMP_DIVE, 0.0D);
            player.f_19864_ = true;
            return;
        }
        s.stompStart = -1L;
        ServerLevel level = (ServerLevel) player.m_9236_();
        float damage = (float) moveAttack(player) * (1.5F + 1.5F * s.stompCharge);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(STOMP_RADIUS))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player) || e.m_20270_(player) > STOMP_RADIUS
                    || Math.abs(e.m_20186_() - player.m_20186_()) > 3.0D) {
                continue;
            }
            Vec3 out = flatDir(player, e);
            e.f_19802_ = 0;
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            FREEZES.removeIf(f -> f.entity() == e);
            freeze(e, 2, new Vec3(out.f_82479_ * 0.8D, STOMP_LAUNCH + 0.3D * s.stompCharge, out.f_82481_ * 0.8D));
            trackLaunch(player, e);
            NinjaNet.shake(e, 1.4F);
        }
        hitFx(level, ClashClient.BURST, player.m_20185_(), player.m_20186_(), player.m_20189_());
        ring(player, ParticleTypes.f_123796_, 1.0D);
        ring(player, ParticleTypes.f_123759_, 0.7D);
        sound(player, SoundEvents.f_11913_, 1.0F, 0.6F);
        sound(player, SoundEvents.f_215778_, 1.0F, 0.5F);
        NinjaNet.shake(player, 1.5F);
    }

    /** Snake Sage Mode combo breaker: shed your skin and come out behind whoever is hitting you, ready to counter. */
    private static void shed(ServerPlayer player, State s) {
        long now = now(player);
        if (now - s.lastHurtAt > BREAKER_WINDOW || s.lastAttacker == null) {
            player.m_5661_(Component.m_237113_("Nothing to shed out of").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (now < s.shedReadyAt) {
            player.m_5661_(Component.m_237113_("Shedding ready in " + (s.shedReadyAt - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        s.shedReadyAt = now + SHED_COOLDOWN;
        Cooldowns.startFixed(player, "Snake Shedding", SHED_COOLDOWN);
        LivingEntity attacker = s.lastAttacker;
        breakFree(player);
        if (attacker instanceof ServerPlayer ap) {
            state(ap).combo = 0;
        }
        // The skin you leave behind.
        NinjaNet.afterimage(player, 0);
        ServerLevel level = (ServerLevel) player.m_9236_();
        level.m_8767_(ParticleTypes.f_123771_, player.m_20185_(), player.m_20186_() + 1.0D, player.m_20189_(), 25, 0.3D, 0.6D, 0.3D, 0.05D);
        scSound(player, "snake_hiss", SoundEvents.f_12388_, 1.0F, 1.0F);
        if (attacker.m_6084_() && attacker.m_9236_() == level) {
            appearBeside(player, attacker, true);
        }
        s.counterUntil = now + COUNTER_WINDOW;
        s.dodgeUntil = now + 6L;
        player.m_5661_(Component.m_237113_("SNAKE SHEDDING - counter!").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), true);
    }

    private static void startChop(ServerPlayer player, State s) {
        s.chopStart = now(player);
        s.chopDone = 0;
        player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, (int) CHOP_AT[CHOP_AT.length - 1] + 4, 1, false, false));
        player.m_5661_(Component.m_237113_("LIGHTNING OPPRESSION HORIZONTAL!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
    }

    private static void tickChop(ServerPlayer player, State s) {
        long t = now(player) - s.chopStart;
        if (!player.m_6084_()) {
            s.chopStart = -1L;
            return;
        }
        // Counted, not matched to exact ticks, so a key press landing after this tick's update still gets every chop.
        while (s.chopDone < CHOP_AT.length && t >= CHOP_AT[s.chopDone]) {
            chop(player, s.chopDone, s.chopDone == CHOP_AT.length - 1);
            s.chopDone++;
        }
        if (s.chopDone >= CHOP_AT.length) {
            s.chopStart = -1L;
        }
    }

    /** One stepping chop: everyone in a wide arc in front is hit and thrown sideways (the last one: out to both sides). */
    private static void chop(ServerPlayer player, int index, boolean last) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        Vec3 side = new Vec3(-flat.f_82481_, 0.0D, flat.f_82479_);
        if (player.m_20096_()) {
            player.m_20334_(flat.f_82479_ * 0.5D, player.m_20184_().f_82480_, flat.f_82481_ * 0.5D);
            player.f_19864_ = true;
        }
        animate(player, last ? "ninjatools:lightning_chop_cross" : index == 0 ? "ninjatools:lightning_chop_right" : "ninjatools:lightning_chop_left", 1.0F);
        double reach = last ? CHOP_LAST_REACH : CHOP_REACH;
        float atk = (float) moveAttack(player);
        // The sweep: a fan of slashes and sparks around you.
        Vec3 chest = player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
        for (int deg = -95; deg <= 95; deg += 19) {
            double a = Math.toRadians(deg);
            Vec3 d = new Vec3(flat.f_82479_ * Math.cos(a) - flat.f_82481_ * Math.sin(a), 0.0D, flat.f_82479_ * Math.sin(a) + flat.f_82481_ * Math.cos(a));
            Vec3 p = chest.m_82549_(d.m_82490_(reach * 0.7D));
            level.m_8767_(ParticleTypes.f_123766_, p.f_82479_, p.f_82480_, p.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.m_8767_(ParticleTypes.f_175830_, p.f_82479_, p.f_82480_, p.f_82481_, 2, 0.1D, 0.1D, 0.1D, 0.05D);
        }
        sound(player, SoundEvents.f_12317_, 1.0F, last ? 0.5F : 0.7F);
        for (LivingEntity target : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(reach))) {
            if (target == player || !target.m_6084_() || target.m_7307_(player)) {
                continue;
            }
            Vec3 to = target.m_20182_().m_82546_(player.m_20182_());
            Vec3 toFlat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            double dist = toFlat.m_82553_();
            if (dist > reach + 0.5D || Math.abs(to.f_82480_) > 2.5D || (dist > 0.8D && toFlat.m_82490_(1.0D / dist).m_82526_(flat) < CHOP_ARC)) {
                continue;
            }
            // Thrown sideways: the first chop one way, the second the other, the last out to whichever side they're on.
            double sign = last ? (toFlat.m_82526_(side) < 0.0D ? -1.0D : 1.0D) : index == 0 ? 1.0D : -1.0D;
            double power = last ? 2.2D : 1.0D;
            target.f_19802_ = 0;
            target.m_6469_(player.m_269291_().m_269075_(player), atk * (last ? 3.0F : 1.2F));
            freeze(target, 3, new Vec3(side.f_82479_ * sign * power + flat.f_82479_ * 0.3D, last ? 0.6D : 0.3D,
                    side.f_82481_ * sign * power + flat.f_82481_ * 0.3D));
            if (last) {
                trackLaunch(player, target);
            }
            level.m_8767_(ParticleTypes.f_175830_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 15, 0.3D, 0.4D, 0.3D, 0.3D);
            effects(target, ParticleTypes.f_123797_, 6, SoundEvents.f_12316_, 1.0F, last ? 0.6F : 0.9F);
            NinjaNet.shake(target, last ? 1.4F : 0.6F);
        }
        if (last) {
            sound(player, SoundEvents.f_12090_, 0.8F, 1.3F);
            sound(player, SoundEvents.f_11913_, 0.6F, 1.2F);
        }
        NinjaNet.shake(player, last ? 1.2F : 0.5F);
    }

    private static void startRush(ServerPlayer player, State s) {
        s.rushStart = now(player);
        s.rushNextAt = s.rushStart;
        s.rushPass = 0;
        s.rushHit.clear();
        s.rushLast = null;
        player.m_5661_(Component.m_237113_("LIGHTNING STRAIGHT RUSH!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
    }

    /** Every few ticks: zip through the next enemy (one not hit yet, else the last one again from a crossing angle). */
    private static void tickRush(ServerPlayer player, State s) {
        long now = now(player);
        if (!player.m_6084_() || s.rushPass >= RUSH_PASSES) {
            s.rushStart = -1L;
            return;
        }
        if (now < s.rushNextAt) {
            return;
        }
        s.rushNextAt = now + RUSH_EVERY;
        int pass = s.rushPass++;
        boolean last = pass == RUSH_PASSES - 1;
        ServerLevel level = (ServerLevel) player.m_9236_();
        LivingEntity target = null;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(RUSH_RANGE))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player) || s.rushHit.contains(e) || e.m_20270_(player) > RUSH_RANGE) {
                continue;
            }
            if (target == null || e.m_20280_(player) < target.m_20280_(player)) {
                target = e;
            }
        }
        boolean again = target == null;
        if (again) {
            target = s.rushLast;
        }
        if (target == null || !target.m_6084_() || target.m_9236_() != level || target.m_20270_(player) > RUSH_RANGE * 1.5D) {
            if (pass == 0) {
                player.m_5661_(Component.m_237113_("Lightning Straight Rush: no one in range").m_130940_(ChatFormatting.GRAY), true);
            }
            s.rushStart = -1L;
            return;
        }
        // Through them and out the other side, angled left and right on repeat passes so the streaks cross.
        Vec3 dir = flatDir(player, target);
        if (again) {
            double a = pass % 2 == 0 ? RUSH_CROSS : -RUSH_CROSS;
            dir = new Vec3(dir.f_82479_ * Math.cos(a) - dir.f_82481_ * Math.sin(a), 0.0D, dir.f_82479_ * Math.sin(a) + dir.f_82481_ * Math.cos(a));
        }
        Vec3 pos = target.m_20182_();
        Vec3 from = player.m_20182_();
        // The last pass stops in front of them for the straight punch.
        Vec3[] spots = last ? new Vec3[] {pos.m_82546_(dir.m_82490_(1.2D))}
                : new Vec3[] {pos.m_82549_(dir.m_82490_(RUSH_THROUGH)), pos.m_82549_(dir.m_82490_(1.0D))};
        NinjaNet.afterimage(player, 0);
        for (Vec3 spot : spots) {
            if (level.m_45756_(player, player.m_20191_().m_82383_(spot.m_82546_(from)))) {
                float yaw = (float) Math.toDegrees(Math.atan2(-(pos.f_82479_ - spot.f_82479_), pos.f_82481_ - spot.f_82481_));
                player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, yaw, 0.0F);
                break;
            }
        }
        Vec3 to = player.m_20182_();
        for (int i = 0; i <= 12; i++) {
            Vec3 p = from.m_82549_(to.m_82546_(from).m_82490_(i / 12.0D));
            level.m_8767_(ParticleTypes.f_175830_, p.f_82479_, p.f_82480_ + 1.0D, p.f_82481_, 2, 0.1D, 0.3D, 0.1D, 0.02D);
        }
        freeze(player, (int) RUSH_EVERY, null);
        s.rushHit.add(target);
        s.rushLast = target;
        float atk = (float) moveAttack(player);
        target.f_19802_ = 0;
        if (!last) {
            animate(player, pass % 2 == 0 ? "right_jab" : "right_hook", 1.0F);
            PvpMelee.rapid = true;
            target.m_6469_(player.m_269291_().m_269075_(player), Math.max(2.0F, atk * 0.9F));
            PvpMelee.rapid = false;
            HitSounds.rapid(player, target);
            freeze(target, (int) RUSH_EVERY, null);
            level.m_8767_(ParticleTypes.f_175830_, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_, 12, 0.3D, 0.4D, 0.3D, 0.3D);
            sound(target, SoundEvents.f_12089_, 0.5F, 1.5F + 0.1F * pass);
            sound(player, SoundEvents.f_12317_, 0.6F, 1.6F);
            NinjaNet.shake(target, 0.5F);
            return;
        }
        // Lightning Straight: fired forward like a bullet.
        s.rushStart = -1L;
        animate(player, "right_hook", 1.0F);
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(6.0F, atk * 2.5F));
        HitSounds.heavy(target, 0.8F);
        LivingEntity fired = target;
        FREEZES.removeIf(f -> f.entity() == fired);
        freeze(target, 3, new Vec3(dir.f_82479_ * RUSH_LAUNCH, 0.3D, dir.f_82481_ * RUSH_LAUNCH));
        trackLaunch(player, target);
        startPursuit(player, s, target, false);
        level.m_8767_(ParticleTypes.f_235902_, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_175830_, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_, 40, 0.4D, 0.4D, 0.4D, 0.5D);
        sound(target, SoundEvents.f_12314_, 1.0F, 0.7F);
        sound(target, SoundEvents.f_12090_, 0.6F, 1.5F);
        shakeBoth(player, target, 1.8F);
        player.m_5661_(Component.m_237113_("LIGHTNING STRAIGHT!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
    }

    /** Lightning Chakra Mode grab: lift them overhead, then (tickLiger) slam them down. */
    private static void ligerBomb(ServerPlayer player, State s, LivingEntity target) {
        s.liger = target;
        s.ligerStart = now(player);
        sharinganCopy(target, COPY_LIGER);
        freeze(player, (int) LIGER_LIFT, null);
        animate(player, "right_hook", 1.0F);
        sound(target, SoundEvents.f_12316_, 1.0F, 0.6F);
        player.m_5661_(Component.m_237113_("LIGER BOMB!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
    }

    private static void tickLiger(ServerPlayer player, State s) {
        LivingEntity target = s.liger;
        long t = now(player) - s.ligerStart;
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (!target.m_6084_() || !player.m_6084_() || target.m_9236_() != level) {
            s.liger = null;
            return;
        }
        if (t < LIGER_LIFT) {
            // Held up over your head, crackling.
            Vec3 up = player.m_20182_().m_82520_(0.0D, player.m_20206_() + 0.3D, 0.0D);
            target.m_20334_(0.0D, 0.0D, 0.0D);
            target.m_183634_();
            if (target instanceof ServerPlayer p) {
                p.f_8906_.m_9774_(up.f_82479_, up.f_82480_, up.f_82481_, p.m_146908_(), p.m_146909_());
            } else {
                target.m_6021_(up.f_82479_, up.f_82480_, up.f_82481_);
            }
            level.m_8767_(ParticleTypes.f_175830_, up.f_82479_, up.f_82480_ + 0.8D, up.f_82481_, 4, 0.4D, 0.4D, 0.4D, 0.1D);
            return;
        }
        // Slam: driven into the ground in a lightning blast.
        s.liger = null;
        float atk = (float) moveAttack(player);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, atk * 1.5F));
        HitSounds.heavy(target, 0.9F);
        // Thrown down in front of you, not onto your own feet.
        Vec3 look = player.m_20154_();
        Vec3 ahead = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        ahead = ahead.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : ahead.m_82541_();
        freeze(target, 1, new Vec3(ahead.f_82479_ * 0.6D, -2.5D, ahead.f_82481_ * 0.6D));
        spike(player, target, Math.max(8.0F, atk * 3.5F), 4.5D);
        Vec3 at = player.m_20182_();
        level.m_8767_(ParticleTypes.f_175830_, at.f_82479_, at.f_82480_ + 0.5D, at.f_82481_, 80, 1.5D, 0.5D, 1.5D, 0.5D);
        hitFx(level, ClashClient.HIT_HEAVY, at.f_82479_, at.f_82480_ + 0.5D, at.f_82481_);
        sound(player, SoundEvents.f_12090_, 1.0F, 1.2F);
        scSound(player, "lightning_shoot", SoundEvents.f_12089_, 1.0F, 0.8F);
        animate(player, "spinning_back_kick", 1.0F);
        shakeBoth(player, target, 1.8F);
    }

    /** Tailed beast cloak, combo breaker key: a chakra roar that blasts everyone near away and frees you. */
    private static void roar(ServerPlayer player, State s) {
        long now = now(player);
        if (now < s.roarReadyAt) {
            player.m_5661_(Component.m_237113_("Roar ready in " + (s.roarReadyAt - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        s.roarReadyAt = now + ROAR_COOLDOWN;
        Cooldowns.startFixed(player, "Cloak Roar", ROAR_COOLDOWN);
        breakFree(player);
        ServerLevel level = (ServerLevel) player.m_9236_();
        float damage = Math.max(2.0F, (float) moveAttack(player));
        Component msg = Component.m_237113_("TAILED BEAST ROAR!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(ROAR_RADIUS))) {
            if (e == player || !e.m_6084_() || e.m_20270_(player) > ROAR_RADIUS) {
                continue;
            }
            Vec3 dir = flatDir(player, e);
            e.f_19802_ = 0;
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            FREEZES.removeIf(f -> f.entity() == e);
            freeze(e, 2, new Vec3(dir.f_82479_ * ROAR_PUSH, 0.6D, dir.f_82481_ * ROAR_PUSH));
            NinjaNet.shake(e, 1.5F);
            if (e instanceof ServerPlayer p) {
                p.m_5661_(msg, true);
            }
        }
        level.m_8767_(ParticleTypes.f_235902_, player.m_20185_(), player.m_20186_() + 1.0D, player.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
        ring(player, ParticleTypes.f_123796_, 1.2D);
        ring(player, ParticleTypes.f_123744_, 0.8D);
        scSound(player, "gyuki_roar", SoundEvents.f_12363_, 2.0F, 1.0F);
        sound(player, SoundEvents.f_11913_, 0.8F, 0.6F);
        NinjaNet.shake(player, 1.2F);
        player.m_5661_(msg, true);
    }

    static boolean hasHiraishin(ServerPlayer player) {
        try {
            net.minecraft.world.item.Item kunai = ForgeRegistries.ITEMS.getValue(new ResourceLocation("narutomod", "kunai_hiraishin"));
            return kunai != null && ProcedureUtils.getMatchingItemStack(player, kunai) != null;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static java.lang.reflect.Field sealUser;

    /** ShinobiCraft's own Flying Thunder God seal (from a kunai hit or the jutsu), placed by this player. */
    private static boolean sealedBy(EntityHiraishin.EC seal, ServerPlayer player) {
        try {
            if (sealUser == null) {
                sealUser = EntityHiraishin.EC.class.getDeclaredField("userUuid");
                sealUser.setAccessible(true);
            }
            return player.m_20148_().equals(sealUser.get(seal));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    /** Puts this player's Flying Thunder God mark on them (permanent until they die). */
    static void markTarget(LivingEntity e, ServerPlayer player) {
        MARKS.put(e, new Mark(player.m_20148_()));
    }

    static boolean markedBy(LivingEntity e, ServerPlayer player) {
        Mark m = MARKS.get(e);
        return m != null && m.by().equals(player.m_20148_()) && e.m_6084_();
    }

    /**
     * Flying Thunder God: warp to the kunai, seal or marked enemy closest to where you face (inside a wide cone, no exact
     * aim), else to your newest kunai. Seals are ShinobiCraft's own (EntityHiraishin.EC): on someone, you go to them; on
     * the ground, to the spot. Landing next to an enemy strikes them from behind.
     */
    private static void warp(ServerPlayer player, State s) {
        long now = now(player);
        if (now < s.warpReadyAt) {
            return;
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 look = player.m_20154_();
        // Grabbing someone (with Hiraishin kunai on you): they come along.
        LivingEntity carried = s.grabbed != null && s.grabbed.m_6084_() && now <= s.grabUntil + 2L && hasHiraishin(player) ? s.grabbed : null;
        Entity dest = warpDestination(player, carried);
        if (dest == null) {
            player.m_5661_(Component.m_237113_("No kunai, seal or mark of yours in range").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        s.warpReadyAt = now + WARP_COOLDOWN;
        Vec3 from = player.m_20182_();
        NinjaNet.afterimage(player, 0);
        Hiraishin.flash(level, from);
        hitFx(level, ClashClient.HIT_HEAVY, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_);
        level.m_8767_(ParticleTypes.f_123810_, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_, 15, 0.3D, 0.6D, 0.3D, 0.05D);
        scSound(player, "swoosh", SoundEvents.f_12317_, 0.8F, 1.6F);
        NinjaSounds.both(player, NinjaSounds.FLYING_THUNDER_GOD, 1.2F, 1.0F);
        if (carried != null) {
            s.grabbed = null;
            Hiraishin.carry(player, carried, dest);
            return;
        }
        EntityRasengan.EC rasengan = hasHiraishin(player) ? RasenganAssist.held(player) : null;
        LivingEntity strike = null;
        if (dest instanceof LivingEntity marked) {
            strike = marked;
        } else {
            // Onto the kunai (stuck in a wall or the ground: just beside it; still flying: in mid-air).
            Vec3 at = dest.m_20182_();
            Vec3 back = look.m_82490_(-0.8D);
            for (Vec3 spot : new Vec3[] {at, at.m_82520_(0.0D, 1.0D, 0.0D), at.m_82549_(back), at.m_82549_(back).m_82520_(0.0D, 1.0D, 0.0D)}) {
                if (level.m_45756_(player, player.m_20191_().m_82383_(spot.m_82546_(from)))) {
                    player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, player.m_146908_(), player.m_146909_());
                    break;
                }
            }
            player.m_183634_();
            s.noFallUntil = now + 40L;
            // An enemy right there gets the strike (a Rasengan reaches a bit further).
            double reach = rasengan != null ? WARP_RASENGAN_REACH : WARP_STRIKE_REACH;
            for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(reach))) {
                if (e != player && e.m_6084_() && !e.m_7307_(player) && !(e instanceof Player p && p.m_5833_())
                        && (strike == null || e.m_20280_(player) < strike.m_20280_(player))) {
                    strike = e;
                }
            }
        }
        if (strike != null && rasengan != null) {
            Hiraishin.rasenganStrike(player, rasengan, strike);
            s.lastHit = now;
        } else if (strike != null) {
            thunderGodStrike(player, s, strike);
        }
        Vec3 to = player.m_20182_();
        Hiraishin.flash(level, to);
        hitFx(level, ClashClient.HIT_HEAVY, to.f_82479_, to.f_82480_ + 1.0D, to.f_82481_);
        level.m_8767_(ParticleTypes.f_123810_, to.f_82479_, to.f_82480_ + 1.0D, to.f_82481_, 15, 0.3D, 0.6D, 0.3D, 0.05D);
    }

    /**
     * Where Flying Thunder God takes this player: the kunai, seal or marked enemy closest to where they face (inside a
     * wide cone, no exact aim), else their newest kunai, else the nearest seal or mark around. Never `exclude`.
     */
    static Entity warpDestination(ServerPlayer player, Entity exclude) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 eye = player.m_146892_();
        Vec3 look = player.m_20154_();
        Entity best = null;
        double bestDot = WARP_CONE;
        Entity newest = null;
        Entity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (Entity found : level.m_45976_(Entity.class, player.m_20191_().m_82400_(WARP_RANGE))) {
            // ShinobiCraft only writes the owner onto the kunai item in creative; in survival it's just the thrower.
            boolean kunai = found instanceof ItemKunaiHiraishin.EntityCustom k
                    && (player.m_20148_().equals(k.getOwnerId()) || k.getOwnerId() == null && k.m_19749_() == player);
            Entity e = kunai ? found : null;
            if (found instanceof EntityHiraishin.EC seal && found.m_6084_() && sealedBy(seal, player)) {
                Entity on = seal.getTarget();
                e = on instanceof LivingEntity le && le.m_6084_() ? on : on == null ? seal : null;
            } else if (!kunai && found instanceof LivingEntity le && le.m_6084_() && markedBy(le, player)) {
                e = le;
            }
            if (e == null || e == player || e == exclude) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D).m_82546_(eye);
            double dist = to.m_82553_();
            if (dist > WARP_RANGE || dist < 1.5D) {
                continue;
            }
            // Nearest the middle of your view wins, with a slight preference for closer ones.
            double dot = to.m_82490_(1.0D / dist).m_82526_(look) + 0.05D * (1.0D - dist / WARP_RANGE);
            if (dot > bestDot) {
                bestDot = dot;
                best = e;
            }
            if (kunai && (newest == null || e.f_19797_ < newest.f_19797_)) {
                newest = e;
            }
            if (!kunai && (nearest == null || dist < nearestDist)) {
                nearest = e;
                nearestDist = dist;
            }
        }
        // Nothing in front: your newest kunai, else the nearest seal or mark anywhere around.
        return best != null ? best : newest != null ? newest : nearest;
    }

    /** Appear behind them and hit, sending them forward. */
    private static void thunderGodStrike(ServerPlayer player, State s, LivingEntity target) {
        appearBeside(player, target, true);
        Vec3 dir = flatDir(player, target);
        animate(player, "right_hook", 1.0F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(3.0F, (float) moveAttack(player) * 2.0F));
        HitSounds.heavy(target, 0.8F);
        freeze(target, 2, new Vec3(dir.f_82479_ * 1.2D, 0.4D, dir.f_82481_ * 1.2D));
        trackLaunch(player, target);
        s.lastHit = now(player);
        effects(target, ParticleTypes.f_123797_, 10, SoundEvents.f_12316_, 1.0F, 1.2F);
        shakeBoth(player, target, 1.0F);
        player.m_5661_(Component.m_237113_("FLYING THUNDER GOD!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
    }

    private static KickClash kickClashOf(Entity e) {
        for (KickClash k : KICK_CLASHES) {
            if (k.a == e || k.b == e) {
                return k;
            }
        }
        return null;
    }

    /** A heavy released at someone charging theirs (or sometimes a full one at a normal/hard dummy): kick clash. */
    private static boolean tryKickClash(ServerPlayer player, LivingEntity target, float charge) {
        if (player.m_20270_(target) > 4.5F || kickClashOf(player) != null || kickClashOf(target) != null) {
            return false;
        }
        boolean charging = false;
        if (target instanceof ServerPlayer o) {
            long since = now(o) - state(o).heavyChargeSince;
            charging = since >= KICK_CLASH_MIN_CHARGE && since <= HEAVY_CHARGE_MAX;
        }
        boolean dummy = Sparring.clashesJutsu(target) && charge >= 1.0F && player.m_9236_().f_46441_.m_188501_() < KICK_CLASH_DUMMY_CHANCE;
        if (!charging && !dummy) {
            return false;
        }
        if (target instanceof ServerPlayer o) {
            // Their charge goes into the clash.
            state(o).heavyChargeSince = -1000L;
        }
        startClash(player, target, false);
        return true;
    }

    /** Starting a barrage at someone already barraging you (or sometimes at a normal/hard dummy): barrage clash. */
    private static boolean tryBarrageClash(ServerPlayer player) {
        LivingEntity target = findTarget(player, BARRAGE_REACH + 1.5D);
        if (target == null || kickClashOf(player) != null || kickClashOf(target) != null) {
            return false;
        }
        boolean barraging = false;
        if (target instanceof ServerPlayer o) {
            State os = state(o);
            long since = now(o) - os.barrageStart;
            barraging = since >= 0L && since < BARRAGE_TICKS && !os.barrageAir;
        }
        boolean dummy = Sparring.clashesJutsu(target) && player.m_9236_().f_46441_.m_188501_() < KICK_CLASH_DUMMY_CHANCE;
        if (!barraging && !dummy) {
            return false;
        }
        for (LivingEntity e : new LivingEntity[] {player, target}) {
            if (e instanceof ServerPlayer p) {
                State ps = state(p);
                ps.barrageStart = -1000L;
                ps.barrageHits.clear();
            }
        }
        startClash(player, target, true);
        return true;
    }

    /** Lock the two together facing each other, frozen, mashing. */
    private static void startClash(ServerPlayer player, LivingEntity target, boolean barrage) {
        Vec3 center = player.m_20182_().m_82549_(target.m_20182_()).m_82490_(0.5D);
        KickClash k = new KickClash(player, target, now(player), center, flatDir(player, target));
        k.barrage = barrage;
        KICK_CLASHES.add(k);
        placeFacing(player, center.m_82546_(k.axis.m_82490_(KICK_CLASH_SPACING)), center);
        placeFacing(target, center.m_82549_(k.axis.m_82490_(KICK_CLASH_SPACING)), center);
        for (LivingEntity e : new LivingEntity[] {player, target}) {
            FREEZES.removeIf(f -> f.entity() == e);
            freeze(e, KICK_CLASH_TICKS + 2, null);
            if (!barrage) {
                holdKickPose(e);
            }
            if (e instanceof ServerPlayer p) {
                NinjaNet.struggle(p, KICK_CLASH_TICKS);
                p.m_5661_(Component.m_237113_(barrage ? "BARRAGE CLASH! MASH M1!" : "KICK CLASH! MASH M1!")
                        .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
            }
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 fxAt = center.m_82520_(0.0D, barrage ? 1.25D : 1.0D, 0.0D);
        NinjaNet.clashFx(level, barrage ? ClashClient.BARRAGE : ClashClient.KICK, fxAt, k.axis, KICK_CLASH_TICKS, clashGround(level, fxAt), 0.0F);
        scSound(player, "throwpunch", SoundEvents.f_12317_, 1.0F, 0.8F);
        sound(player, SoundEvents.f_12314_, 1.0F, 0.6F);
        shakeBoth(player, target, 1.2F);
    }

    /** A drawn hit effect (ClashClient HIT_LIGHT/MED/HEAVY, BURST, DUST) for everyone within 64; dir may be null. */
    static void hitFx(ServerLevel level, int kind, Vec3 at, Vec3 dir) {
        int life = switch (kind) {
            case ClashClient.HIT_LIGHT -> 4;
            case ClashClient.HIT_MED -> 6;
            case ClashClient.HIT_HEAVY -> 8;
            case ClashClient.BURST -> 12;
            default -> 10;
        };
        float ground = kind == ClashClient.DUST || kind == ClashClient.BURST ? clashGround(level, at) : Float.NaN;
        NinjaNet.clashFx(level, kind, at, dir == null ? Vec3.f_82478_ : dir, life, ground, dir == null ? 0.0F : 1.0F);
    }

    static void hitFx(ServerLevel level, int kind, double x, double y, double z) {
        hitFx(level, kind, new Vec3(x, y, z), null);
    }

    /** Top of the ground within 4 blocks under a clash (for its dust ring), or NaN in the air. m_46859_ isEmptyBlock. */
    static float clashGround(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.m_274561_(at.f_82479_, at.f_82480_, at.f_82481_);
        for (int i = 0; i < 5; i++) {
            if (!level.m_46859_(pos)) {
                return pos.m_123342_() + 1.0F;
            }
            pos = pos.m_7495_();
        }
        return Float.NaN;
    }

    private static void placeFacing(LivingEntity e, Vec3 at, Vec3 lookAt) {
        float yaw = (float) Math.toDegrees(Math.atan2(-(lookAt.f_82479_ - at.f_82479_), lookAt.f_82481_ - at.f_82481_));
        e.m_20334_(0.0D, 0.0D, 0.0D);
        if (e instanceof ServerPlayer p) {
            p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, 0.0F);
        } else {
            e.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
            e.m_146922_(yaw);
            e.f_20885_ = yaw;
            e.f_20883_ = yaw;
        }
    }

    /** ShinobiCraft's back kick started at its peak and played almost stopped, so the pose holds for the clash. */
    private static void holdKickPose(LivingEntity e) {
        try {
            CustomAnimations.Move move = CustomAnimations.get("spinning_back_kick");
            if (move == null) {
                move = CustomAnimations.get("narutomod:spinning_back_kick");
            }
            if (move == null) {
                return;
            }
            float peak = move.playbackDuration() * KICK_PEAK;
            long start = now(e) - (long) (peak / KICK_HOLD_RATE);
            CustomAnimations.playAnimation(e, new CustomAnimations.Playback(move, start,
                    Math.max(1, Math.round(move.playbackDuration() / KICK_HOLD_RATE)), KICK_HOLD_RATE));
        } catch (RuntimeException ex) {
            // No pose then; the clash still works.
        }
    }

    /** M1 from someone in a kick clash (passed on by JutsuClash and BombClash). */
    static void kickMash(ServerPlayer player) {
        KickClash k = kickClashOf(player);
        if (k == null) {
            return;
        }
        long now = now(player);
        if (player == k.a && now != k.lastMashA) {
            k.lastMashA = now;
            k.mashA++;
        } else if (player == k.b && now != k.lastMashB) {
            k.lastMashB = now;
            k.mashB++;
        }
    }

    private static void tickKickClashes() {
        Iterator<KickClash> it = KICK_CLASHES.iterator();
        while (it.hasNext()) {
            KickClash k = it.next();
            if (!k.a.m_6084_() || !k.b.m_6084_() || k.a.m_9236_() != k.b.m_9236_()) {
                endKickClash(k);
                it.remove();
                continue;
            }
            long t = now(k.a) - k.start;
            // Dummies (and other mobs) mash on their own.
            for (LivingEntity e : new LivingEntity[] {k.a, k.b}) {
                int every = Math.max(1, Sparring.mashEvery(e) > 0 ? Sparring.mashEvery(e) : 4);
                if (!(e instanceof ServerPlayer) && t % every == 0) {
                    if (e == k.a) {
                        k.mashA++;
                    } else {
                        k.mashB++;
                    }
                }
            }
            ServerLevel level = (ServerLevel) k.a.m_9236_();
            Vec3 c = k.center.m_82520_(0.0D, 1.0D, 0.0D);
            if (k.barrage) {
                // Both flurries: alternating jabs and hooks, fists meeting all over the space between.
                if (t % 4 == 0) {
                    for (LivingEntity e : new LivingEntity[] {k.a, k.b}) {
                        animate(e, t % 8 == 0 ? "right_jab" : "right_hook", 1.0F);
                        e.m_21011_(InteractionHand.MAIN_HAND, true);
                    }
                }
                if (t % 2 == 0) {
                    sound(k.a, t % 4 == 0 ? SoundEvents.f_12316_ : SoundEvents.f_12318_, 0.6F, 0.9F + level.f_46441_.m_188501_() * 0.5F);
                }
            }
            if (t % 4 == 0) {
                sound(k.a, SoundEvents.f_12316_, 0.6F, 0.8F + level.f_46441_.m_188501_() * 0.4F);
            }
            if (t % 2 == 0) {
                for (LivingEntity e : new LivingEntity[] {k.a, k.b}) {
                    if (e instanceof ServerPlayer p) {
                        boolean isA = e == k.a;
                        p.m_5661_(JutsuClash.bar(isA ? k.mashA : k.mashB, isA ? k.mashB : k.mashA), true);
                        NinjaNet.shake(p, 0.4F);
                    }
                }
            }
            if (t >= KICK_CLASH_TICKS) {
                endKickClash(k);
                resolveKickClash(k);
                it.remove();
            }
        }
    }

    private static void endKickClash(KickClash k) {
        NinjaNet.clashFx((ServerLevel) k.a.m_9236_(), ClashClient.STOP, k.center.m_82520_(0.0D, 1.0D, 0.0D), k.axis, 1, Float.NaN, 0.0F);
        for (LivingEntity e : new LivingEntity[] {k.a, k.b}) {
            try {
                CustomAnimations.stopAnimation(e);
            } catch (RuntimeException ex) {
                // Nothing to stop.
            }
            FREEZES.removeIf(f -> f.entity() == e);
            if (e instanceof ServerPlayer p) {
                NinjaNet.struggle(p, 0);
            }
        }
    }

    /** Whoever mashed more kicks through and sends the other flying; too close and both are blasted apart. */
    private static void resolveKickClash(KickClash k) {
        ServerLevel level = (ServerLevel) k.a.m_9236_();
        Vec3 c = k.center.m_82520_(0.0D, k.barrage ? 1.25D : 1.0D, 0.0D);
        boolean draw = Math.abs(k.mashA - k.mashB) <= KICK_CLASH_DRAW;
        // The burst throws its sparks the way the loser flies (both ways on a draw).
        Vec3 flyAxis = draw || k.mashA > k.mashB ? k.axis : k.axis.m_82490_(-1.0D);
        NinjaNet.clashFx(level, ClashClient.BURST, c, flyAxis, 12, clashGround(level, c), draw ? 0.0F : 1.0F);
        sound(k.a, SoundEvents.f_11913_, 1.0F, 1.2F);
        if (draw) {
            freeze(k.a, 1, new Vec3(-k.axis.f_82479_ * 1.4D, 0.35D, -k.axis.f_82481_ * 1.4D));
            freeze(k.b, 1, new Vec3(k.axis.f_82479_ * 1.4D, 0.35D, k.axis.f_82481_ * 1.4D));
            shakeBoth(k.a, k.b, 1.4F);
            for (LivingEntity e : new LivingEntity[] {k.a, k.b}) {
                if (e instanceof ServerPlayer p) {
                    p.m_5661_(Component.m_237113_("DRAW! BLASTED APART").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
                }
            }
            return;
        }
        boolean aWins = k.mashA > k.mashB;
        LivingEntity winner = aWins ? k.a : k.b;
        LivingEntity loser = aWins ? k.b : k.a;
        Vec3 out = aWins ? k.axis : k.axis.m_82490_(-1.0D);
        animate(winner, "spinning_back_kick", 1.0F);
        loser.f_19802_ = 0;
        loser.m_6469_(winner instanceof ServerPlayer wp ? wp.m_269291_().m_269075_(wp) : winner.m_269291_().m_269333_(winner),
                Math.max(4.0F, moveAttack(winner) * 3.0F));
        // The barrage's finisher (up and away), or the kick's straight launch.
        double power = k.barrage ? BARRAGE_LAUNCH : 2.4D;
        freeze(loser, 2, new Vec3(out.f_82479_ * power, k.barrage ? 0.75D : 0.6D, out.f_82481_ * power));
        if (winner instanceof ServerPlayer wp) {
            trackLaunch(wp, loser);
            if (k.barrage) {
                startPursuit(wp, state(wp), loser, false);
            }
            wp.m_5661_(Component.m_237113_(k.barrage ? "YOUR BARRAGE BREAKS THROUGH!" : "YOUR KICK BREAKS THROUGH!")
                    .m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        }
        if (loser instanceof ServerPlayer lp) {
            lp.m_5661_(Component.m_237113_(k.barrage ? "OUT-PUNCHED!" : "KICKED AWAY!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
        sound(loser, SoundEvents.f_12314_, 1.0F, 0.6F);
        shakeBoth(winner, loser, 1.8F);
    }

    /** A ShinobiCraft sound by name (narutomod:<name>), or the fallback if it isn't there. */
    static void scSound(Entity at, String name, SoundEvent fallback, float volume, float pitch) {
        scSound((ServerLevel) at.m_9236_(), at.m_20182_().m_82520_(0.0D, at.m_20206_() * 0.6D, 0.0D), name, fallback, volume, pitch);
    }

    static void scSound(ServerLevel level, Vec3 at, String name, SoundEvent fallback, float volume, float pitch) {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("narutomod", name));
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, sound != null ? sound : fallback, SoundSource.PLAYERS, volume, pitch);
    }

    /** Sharingan Copy Wheel: a Sharingan user hit by one of these moves copies it for their next heavy punch. */
    private static void sharinganCopy(LivingEntity victim, int move) {
        if (!(victim instanceof ServerPlayer vp) || !enabled.get() || !Kits.sharingan(vp)) {
            return;
        }
        State v = state(vp);
        v.copiedMove = move;
        v.copiedUntil = now(vp) + COPY_TICKS;
        scSound(vp, "sharingansfx", SoundEvents.f_12317_, 0.8F, 1.0F);
        vp.m_5661_(Component.m_237113_("SHARINGAN: COPIED " + COPY_NAMES[move] + " (next heavy punch)")
                .m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
    }

    private static void copyUsed(ServerPlayer player, int move) {
        scSound(player, "magatama_spin", SoundEvents.f_12317_, 1.0F, 1.0F);
        player.m_5661_(Component.m_237113_("SHARINGAN COPY: " + COPY_NAMES[move] + "!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
    }

    /** Use the copied move (not the Giant Fist, which runs through the normal heavy punch); false if no one is in reach. */
    private static boolean useCopy(ServerPlayer player, State s, int move, float charge) {
        double reach = move == COPY_LARIAT ? LARIAT_REACH : move == COPY_GUILLOTINE ? GUILLOTINE_REACH : move == COPY_PILLAR ? PILLAR_RANGE
                : GRAB_RANGE + 1.0D;
        LivingEntity target = findTarget(player, reach);
        if (target == null) {
            return false;
        }
        s.copiedMove = 0;
        s.combo = 0;
        s.pendingTick = -1L;
        copyUsed(player, move);
        if (move == COPY_LARIAT) {
            lariat(player, s, target, charge);
        } else if (move == COPY_GUILLOTINE) {
            guillotineDrop(player, s, target, charge);
        } else if (move == COPY_LIGER) {
            ligerBomb(player, s, target);
        } else {
            woodPillar(player, target.m_20183_().m_7495_(), charge);
        }
        return true;
    }

    /** Sharingan perfect guard: the attacker is caught in a genjutsu, frozen with a red screen and a spinning Sharingan. */
    private static void genjutsuCounter(ServerPlayer guard, LivingEntity attacker) {
        FREEZES.removeIf(f -> f.entity() == attacker);
        freeze(attacker, GENJUTSU_TICKS, null);
        if (attacker instanceof ServerPlayer ap) {
            NinjaNet.genjutsu(ap, GENJUTSU_TICKS);
            ap.m_5661_(Component.m_237113_("CAUGHT IN A GENJUTSU!").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        }
        ((ServerLevel) attacker.m_9236_()).m_8767_(ParticleTypes.f_123765_, attacker.m_20185_(), attacker.m_20186_() + attacker.m_20206_(),
                attacker.m_20189_(), 20, 0.3D, 0.2D, 0.3D, 0.02D);
        scSound(attacker, "genjutsu", SoundEvents.f_11894_, 1.0F, 1.0F);
        scSound(attacker, "heartbeat", SoundEvents.f_11894_, 1.0F, 1.0F);
        scSound(guard, "sharingansfx", SoundEvents.f_12317_, 0.8F, 1.0F);
        guard.m_5661_(Component.m_237113_("GENJUTSU COUNTER!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
    }

    /** A guard-breaking hit on someone guarding: the guard shatters and they're stunned for a moment. */
    private static void guardBreak(ServerPlayer breaker, ServerPlayer guard) {
        state(guard).guardBrokenUntil = now(guard) + GUARD_BREAK_TICKS;
        guard.m_7292_(new MobEffectInstance(MobEffects.f_19597_, (int) GUARD_BREAK_TICKS, 3));
        guard.m_7292_(new MobEffectInstance(MobEffects.f_19613_, (int) GUARD_BREAK_TICKS, 1));
        freeze(guard, 8, null);
        effects(guard, ParticleTypes.f_175830_, 25, SoundEvents.f_12346_, 1.0F, 0.5F);
        sound(guard, SoundEvents.f_11913_, 0.6F, 1.6F);
        shakeBoth(breaker, guard, 1.2F);
        Component msg = Component.m_237113_("GUARD BREAK!").m_130940_(ChatFormatting.RED);
        breaker.m_5661_(msg, true);
        guard.m_5661_(msg, true);
    }

    /** Baryon Mode's Rasengan heavy: this much more damage and knockback. */
    private static final float BARYON_RASENGAN = 1.5F;

    /** Awakening or Baryon Mode while downed gets you back up with this much health. */
    private static final float AWAKEN_COMEBACK = 0.4F;
    private static final float BARYON_COMEBACK = 0.5F;

    private static void awaken(ServerPlayer player, State s) {
        if (!enabled.get()) {
            return;
        }
        if (s.awakeningUsed) {
            player.m_5661_(Component.m_237113_("Already awakened this life").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (player.m_21223_() > player.m_21233_() * AWAKEN_HEALTH) {
            player.m_5661_(Component.m_237113_("Awakening needs you below 25% health").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        s.awakeningUsed = true;
        s.awakenUntil = now(player) + AWAKEN_TICKS;
        player.m_7292_(new MobEffectInstance(MobEffects.f_19605_, (int) AWAKEN_TICKS, 1));
        ring(player, ParticleTypes.f_123745_, 0.5D);
        ring(player, ParticleTypes.f_123796_, 0.4D);
        sound(player, SoundEvents.f_12563_, 0.6F, 1.4F);
        shakeBoth(player, player, 1.5F);
        Component msg = Component.m_237113_(player.m_7755_().getString() + " AWAKENED!").m_130940_(ChatFormatting.RED);
        for (Player p : player.m_9236_().m_6907_()) {
            if (p.m_20270_(player) < 48.0F) {
                p.m_5661_(msg, true);
            }
        }
    }

    /** Flow: the chance a K.O. turns into a flow state instead (once per life). */
    static final double FLOW_CHANCE = 0.10D;
    private static final long FLOW_TICKS = 1200L;
    /** The beat after the hit that should have dropped you, before it kicks in. */
    private static final int FLOW_ENTER = 10;
    private static final ParticleOptions FLOW_PALE = new DustParticleOptions(new Vector3f(0.75F, 0.88F, 1.0F), 0.6F);

    /** Rolls Flow for a K.O. about to happen. True = it fired and the K.O. is off. */
    static boolean rollFlow(ServerPlayer victim, Player by) {
        if (!enabled.get()) {
            return false;
        }
        State s = state(victim);
        if (s.flowUsed) {
            return false;
        }
        double roll = victim.m_217043_().m_188500_();
        FLOW_LOG.info("Flow roll for {}: {} (needs < {})", victim.m_7755_().getString(), String.format("%.3f", roll), FLOW_CHANCE);
        if (roll >= FLOW_CHANCE) {
            return false;
        }
        enterFlow(victim, by);
        return true;
    }

    /** /flowtest: Flow right now (resets the once-per-life). */
    static String flowTest(ServerPlayer p) {
        state(p).flowUsed = false;
        enterFlow(p, null);
        return "Flow.";
    }

    static boolean inFlow(Entity e) {
        return e instanceof ServerPlayer p && now(p) <= state(p).flowUntil;
    }

    /** The hit that should have dropped them doesn't: a quiet beat, then the aura, and nothing touches them for 10s. No power. */
    private static void enterFlow(ServerPlayer p, Player by) {
        State s = state(p);
        s.flowUsed = true;
        s.flowUntil = now(p) + FLOW_ENTER + FLOW_TICKS;
        p.m_21153_(Math.max(1.0F, p.m_21223_()));
        Hitstun.clear(p);
        SPIKES.removeIf(sp -> sp.entity() == p);
        LAUNCHES.removeIf(l -> l.entity == p);
        FREEZES.removeIf(f -> f.entity() == p);
        freeze(p, FLOW_ENTER, null);
        NinjaNet.slowMo(p, FLOW_ENTER);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(FLOW_PALE, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 16, 0.3D, 0.6D, 0.3D, 0.0D);
        NinjaNet.flowAura(p, (int) (FLOW_ENTER + FLOW_TICKS));
        sound(p, SoundEvents.f_11736_, 0.7F, 1.6F);
        p.m_5661_(Component.m_237113_("Flow").m_130940_(ChatFormatting.AQUA), true);
        FLOW_LOG.info("Flow: {} (knocked by {})", p.m_7755_().getString(), by == null ? "-" : by.m_7755_().getString());
    }

    /** In flow: the aura is drawn on the client (FlowClient); here the white sparkles rising off it. */
    private static void flowTick(ServerPlayer p, State s) {
        long now = now(p);
        long left = s.flowUntil - now;
        if (now % 2 == 0 && left > 0) {
            double a = p.m_217043_().m_188500_() * Math.PI * 2.0D;
            double r = 0.3D + p.m_217043_().m_188500_() * 0.3D;
            // count 0: the offset is the direction, so it drifts straight up and fades.
            ((ServerLevel) p.m_9236_()).m_8767_(ParticleTypes.f_123810_, p.m_20185_() + Math.cos(a) * r,
                    p.m_20186_() + 0.1D + p.m_217043_().m_188500_() * 1.6D, p.m_20189_() + Math.sin(a) * r, 0, 0.0D, 1.0D, 0.0D, 0.05D);
        }
        // Again now and then, for anyone who came close after it started.
        if (left > 0 && left % 40 == 0) {
            NinjaNet.flowAura(p, (int) left);
        }
        if (left == 0) {
            NinjaNet.flowAura(p, 0);
            p.m_5661_(Component.m_237113_("Flow faded").m_130940_(ChatFormatting.GRAY), true);
            sound(p, SoundEvents.f_144243_, 0.6F, 0.7F);
        }
    }

    /** Died in flow anyway (the void, a finish): the aura goes with them. */
    private static void onFlowDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer p && inFlow(p)) {
            state(p).flowUntil = -1L;
            NinjaNet.flowAura(p, 0);
        }
    }

    /** In flow, an attack never lands: they slip aside, leaving a blue afterimage where it was aimed. */
    private static void flowDodge(ServerPlayer p, DamageSource source) {
        State s = state(p);
        long now = now(p);
        Hitstun.clear(p);
        SPIKES.removeIf(sp -> sp.entity() == p);
        LAUNCHES.removeIf(l -> l.entity == p);
        FREEZES.removeIf(f -> f.entity() == p);
        if (now - s.flowDodgeAt < 3L || now - (s.flowUntil - FLOW_TICKS) < 0L) {
            return;
        }
        s.flowDodgeAt = now;
        Entity from = source.m_7640_() != null ? source.m_7640_() : source.m_7639_();
        Vec3 dir = from == null ? flatLook(p) : flatDir(from, p);
        if (dir.m_82556_() < 1.0E-4D) {
            dir = flatLook(p);
        }
        s.flowLeft = !s.flowLeft;
        double side = s.flowLeft ? 1.0D : -1.0D;
        Vec3 slip = new Vec3(-dir.f_82481_ * side * 0.65D + dir.f_82479_ * 0.15D, p.m_20096_() ? 0.05D : p.m_20184_().f_82480_,
                dir.f_82479_ * side * 0.65D + dir.f_82481_ * 0.15D);
        NinjaNet.blueAfterimage(p);
        p.m_20256_(slip);
        p.f_19864_ = true;
        ((ServerLevel) p.m_9236_()).m_8767_(FLOW_PALE, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 4, 0.2D, 0.4D, 0.2D, 0.0D);
        sound(p, SoundEvents.f_12317_, 0.5F, 2.0F);
    }

    /** Awakened: a burning aura and chakra flowing back. */
    private static void awakenTick(ServerPlayer player, State s) {
        if (now(player) % 2 == 0) {
            ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123745_, player.m_20185_(), player.m_20186_() + 1.0D,
                    player.m_20189_(), 3, 0.35D, 0.6D, 0.35D, 0.02D);
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        chakra.set(Math.min(chakra.getMax(), chakra.getAmount() + chakra.getMax() * 0.005D));
        if (now(player) == s.awakenUntil) {
            player.m_5661_(Component.m_237113_("Awakening faded").m_130940_(ChatFormatting.GRAY), true);
        }
    }

    /** Hit by someone within COMBAT_LOCK ticks. */
    static boolean inCombat(ServerPlayer player) {
        return now(player) - state(player).lastHurtAt < COMBAT_LOCK;
    }

    static long combatLockLeft(ServerPlayer player) {
        return Math.max(1L, (COMBAT_LOCK - (now(player) - state(player).lastHurtAt) + 19L) / 20L);
    }

    /** Holding the charge key: stand still in a chakra aura and fill up. */
    private static void chargeChakra(ServerPlayer player) {
        if (ChakraHeal.healing(player)) {
            state(player).charging = false;
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        chakra.set(Math.min(chakra.getMax(), chakra.getAmount() + chakra.getMax() * CHARGE_PER_TICK));
        player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 3, 10, false, false));
        ServerLevel level = (ServerLevel) player.m_9236_();
        level.m_8767_(ParticleTypes.f_123809_, player.m_20185_(), player.m_20186_() + 1.0D, player.m_20189_(), 6, 0.4D, 0.7D, 0.4D, 0.4D);
        if (now(player) % 4 == 0) {
            level.m_8767_(ParticleTypes.f_123796_, player.m_20185_(), player.m_20186_() + 0.1D, player.m_20189_(), 2, 0.4D, 0.0D, 0.4D, 0.02D);
        }
        if (now(player) % 20 == 0) {
            player.m_5661_(Component.m_237113_("Charging chakra: " + Math.round(chakra.getAmount() / chakra.getMax() * 100.0D) + "%")
                    .m_130940_(ChatFormatting.AQUA), true);
        }
    }

    /** Tech recovery: if you were just launched or spiked, cancel it and land on your feet. */
    private static void tech(ServerPlayer player, State s) {
        long now = now(player);
        boolean launched = SPIKES.stream().anyMatch(sp -> sp.entity() == player) || LAUNCHES.stream().anyMatch(l -> l.entity == player);
        if (!launched || now < s.techReadyAt || !enabled.get()) {
            return;
        }
        s.techReadyAt = now + TECH_COOLDOWN;
        SPIKES.removeIf(sp -> sp.entity() == player);
        LAUNCHES.removeIf(l -> l.entity == player);
        FREEZES.removeIf(f -> f.entity() == player);
        player.m_20334_(0.0D, 0.3D, 0.0D);
        player.f_19864_ = true;
        player.m_183634_();
        s.dodgeUntil = now + 6L;
        ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123759_, player.m_20185_(), player.m_20186_(), player.m_20189_(),
                10, 0.4D, 0.05D, 0.4D, 0.03D);
        sound(player, SoundEvents.f_12317_, 0.8F, 1.5F);
        player.m_5661_(Component.m_237113_("TECH!").m_130940_(ChatFormatting.AQUA), true);
    }

    private static void gentleFist(ServerPlayer player, LivingEntity target, boolean seal) {
        try {
            Chakra.Pathway<?> chakra = Chakra.pathway(target);
            chakra.set(Math.max(0.0D, chakra.getAmount() - chakra.getMax() * GENTLE_DRAIN));
        } catch (RuntimeException ex) {
            return;
        }
        ((ServerLevel) target.m_9236_()).m_8767_(ParticleTypes.f_123809_, target.m_20185_(), target.m_20186_() + target.m_20206_() * 0.6D,
                target.m_20189_(), 8, 0.3D, 0.3D, 0.3D, 0.6D);
        if (!seal) {
            return;
        }
        SEALED.put(target, now(target) + SEAL_TICKS);
        effects(target, ParticleTypes.f_123796_, 10, SoundEvents.f_12346_, 0.8F, 0.6F);
        Component msg = Component.m_237113_("CHAKRA POINTS SEALED!").m_130940_(ChatFormatting.AQUA);
        player.m_5661_(msg, true);
        if (target instanceof ServerPlayer p) {
            p.m_5661_(msg, true);
        }
    }

    /** Seals someone's chakra for `ticks` (Gentle Fist's seal, also the Five Elements Seal's): zero chakra, no jutsu items. */
    static void sealChakra(LivingEntity target, long ticks) {
        long until = now(target) + ticks;
        SEALED.merge(target, until, Math::max);
    }

    /** Sealed chakra points: chakra stays at zero until the seal wears off. */
    private static void tickSealed() {
        Iterator<Map.Entry<LivingEntity, Long>> it = SEALED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, Long> e = it.next();
            LivingEntity entity = e.getKey();
            if (!entity.m_6084_() || now(entity) > e.getValue()) {
                it.remove();
                continue;
            }
            try {
                Chakra.pathway(entity).set(0.0D);
            } catch (RuntimeException ex) {
                it.remove();
            }
        }
    }

    /** Sealed chakra points: jutsu items won't work. */
    private static void onUseSealed(PlayerInteractEvent.RightClickItem event) {
        Long until = SEALED.get(event.getEntity());
        if (until != null && now(event.getEntity()) <= until && event.getItemStack().m_41720_() instanceof ItemJutsu.Base) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer p) {
                p.m_5661_(Component.m_237113_("Your chakra points are sealed!").m_130940_(ChatFormatting.RED), true);
            }
        }
    }

    /** ShinobiCraft's Eight Trigrams field (64 Palms scroll) is up around this player. */
    private static boolean trigramsUp(Player player) {
        try {
            return ItemByakugan.wearingAny(player) && new EntityEightTrigrams.EC.Jutsu().isActivated(player);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** Palms struck by this many ticks into the strikes (after the stance). */
    private static int palmsBy(int t) {
        int done = 0;
        int prev = 0;
        for (int i = 0; i < PALM_CALLS.length; i++) {
            int ticks = PALM_CALL_TICKS[i];
            if (t < ticks) {
                return prev + (PALM_CALLS[i] - prev) * t / ticks;
            }
            t -= ticks;
            prev = PALM_CALLS[i];
            done = prev;
        }
        return done;
    }

    private static int palmStrikeTicks() {
        int total = 0;
        for (int ticks : PALM_CALL_TICKS) {
            total += ticks;
        }
        return total;
    }

    /**
     * One tick of 64 Palms: Neji's stance ("within my field of divination"), then two-finger strikes at chakra points
     * that light up and stay lit, faster with every call (2, 4, 8 ... 64 flashed on both screens), a beat, and the last
     * palm blasting them away with their chakra points sealed.
     */
    private static void tickPalms(ServerPlayer player, State s) {
        LivingEntity target = s.palms;
        int t = (int) (now(player) - s.palmsStart);
        if (!target.m_6084_() || !player.m_6084_() || player.m_20270_(target) > 6.0F) {
            s.palms = null;
            return;
        }
        freeze(target, 2, null);
        freeze(player, 2, null);
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (t == 0) {
            s.palmPoints.clear();
            s.palmGlow = target;
            holdPose(player, "ninjatools:gentle_fist_stance");
            Component quote = Component.m_237113_("You're within my field of divination.").m_130940_(ChatFormatting.AQUA);
            player.m_5661_(quote, true);
            if (target instanceof ServerPlayer p) {
                p.m_5661_(quote, true);
            }
            sound(player, SoundEvents.f_12317_, 0.6F, 0.6F);
        }
        s.palmGlowUntil = now(player) + PALM_GLOW;
        if (t < PALM_STANCE) {
            return;
        }
        int strikeT = t - PALM_STANCE;
        int strikes = palmStrikeTicks();
        if (strikeT < strikes) {
            int before = palmsBy(strikeT);
            int after = palmsBy(strikeT + 1);
            int stage = 0;
            while (stage < PALM_CALLS.length - 1 && after > PALM_CALLS[stage]) {
                stage++;
            }
            float atk = (float) moveAttack(player);
            Vec3 toPlayer = flatDir(target, player);
            Vec3 side = new Vec3(-toPlayer.f_82481_, 0.0D, toPlayer.f_82479_);
            for (int i = before; i < after; i++) {
                target.f_19802_ = 0;
                target.m_6469_(player.m_269291_().m_269075_(player), Math.max(0.2F, atk * 0.04F));
                // A chakra point on their front, struck and lit.
                Vec3 point = toPlayer.m_82490_(0.32D).m_82549_(side.m_82490_((level.f_46441_.m_188500_() - 0.5D) * 0.55D))
                        .m_82520_(0.0D, 0.25D + level.f_46441_.m_188500_() * (target.m_20206_() - 0.45D), 0.0D);
                s.palmPoints.add(point);
                Vec3 at = target.m_20182_().m_82549_(point);
                Vec3 hand = player.m_20182_().m_82520_(0.0D, 1.35D, 0.0D);
                for (int k = 1; k <= 4; k++) {
                    Vec3 b = hand.m_82549_(at.m_82546_(hand).m_82490_(k / 4.0D));
                    level.m_8767_(PALM_BLUR, b.f_82479_, b.f_82480_, b.f_82481_, 1, 0.02D, 0.02D, 0.02D, 0.0D);
                }
                hitFx(level, ClashClient.HIT_LIGHT, at.f_82479_, at.f_82480_, at.f_82481_);
            }
            if (after > before) {
                animate(player, after % 2 == 0 ? "ninjatools:palm_strike_right" : "ninjatools:palm_strike_left", 1.0F + stage * 0.4F);
                sound(target, SoundEvents.f_12316_, 0.5F, 1.0F + after / 48.0F);
            }
            for (int call : PALM_CALLS) {
                if (before < call && after >= call) {
                    palmCall(player, target, call);
                }
            }
        } else if (strikeT == strikes + PALM_BEAT) {
            palmFinish(player, s, target);
        }
        glowPalmPoints(s);
    }

    /** "8 PALMS!": flashed on both screens, the shake growing with the count. */
    private static void palmCall(ServerPlayer player, LivingEntity target, int call) {
        Component text = Component.m_237113_(call + " PALMS!").m_130944_(call == PALMS ? ChatFormatting.RED : ChatFormatting.AQUA,
                ChatFormatting.BOLD);
        for (Entity e : new Entity[] {player, target}) {
            if (e instanceof ServerPlayer p) {
                p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, call == PALMS ? 20 : 6, call == PALMS ? 10 : 2));
                p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(text));
            }
        }
        NinjaNet.shake(player, 0.2F + call / 96.0F);
        NinjaNet.shake(target, 0.2F + call / 96.0F);
    }

    /** The last palm: an air palm blowing them away, every chakra point flaring, their chakra sealed. */
    private static void palmFinish(ServerPlayer player, State s, LivingEntity target) {
        s.palms = null;
        animate(player, "ninjatools:palm_strike_right", 0.6F);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(3.0F, (float) moveAttack(player) * 1.5F));
        HitSounds.heavy(target, 0.8F);
        Vec3 dir = flatDir(player, target);
        freeze(target, 2, new Vec3(dir.f_82479_ * 2.6D, 0.5D, dir.f_82481_ * 2.6D));
        SEALED.put(target, now(target) + PALM_SEAL);
        ServerLevel level = (ServerLevel) player.m_9236_();
        for (Vec3 point : s.palmPoints) {
            Vec3 at = target.m_20182_().m_82549_(point);
            level.m_8767_(CHAKRA_POINT, at.f_82479_, at.f_82480_, at.f_82481_, 3, 0.03D, 0.03D, 0.03D, 0.0D);
        }
        Vec3 c = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        hitFx(level, ClashClient.HIT_HEAVY, c.f_82479_, c.f_82480_, c.f_82481_);
        hitFx(level, ClashClient.HIT_MED, c.f_82479_, c.f_82480_, c.f_82481_);
        ring(target, ParticleTypes.f_123796_, 0.5D);
        sound(target, SoundEvents.f_12314_, 1.0F, 0.7F);
        shakeBoth(player, target, 1.6F);
        if (target instanceof ServerPlayer p) {
            p.m_5661_(Component.m_237113_("CHAKRA POINTS SEALED").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
        player.m_5661_(Component.m_237113_("EIGHT TRIGRAMS SIXTY-FOUR PALMS").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        trackLaunch(player, target);
        startPursuit(player, s, target, false);
    }

    /** The chakra points struck so far, lit on the target (they move with them) until palmGlowUntil. */
    private static void glowPalmPoints(State s) {
        LivingEntity target = s.palmGlow;
        if (target == null || !target.m_6084_() || now(target) > s.palmGlowUntil || now(target) % 2L != 0L) {
            return;
        }
        ServerLevel level = (ServerLevel) target.m_9236_();
        for (Vec3 point : s.palmPoints) {
            Vec3 at = target.m_20182_().m_82549_(point);
            level.m_8767_(CHAKRA_POINT, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private static void openWindow(ServerPlayer by, LivingEntity target) {
        WINDOWS.put(target, new JutsuWindow(by, now(target)));
    }

    /** Close windows once the target has been on the ground long enough (or died, or it's been too long). */
    private static void tickWindows() {
        Iterator<Map.Entry<LivingEntity, JutsuWindow>> it = WINDOWS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, JutsuWindow> e = it.next();
            LivingEntity target = e.getKey();
            JutsuWindow w = e.getValue();
            long now = now(target);
            if (!target.m_6084_() || now - w.opened > JUTSU_MAX_TICKS) {
                it.remove();
            } else if (target.m_20096_() && now - w.opened > 3L) {
                if (w.landed < 0L) {
                    w.landed = now;
                } else if (now - w.landed > JUTSU_LANDED_TICKS) {
                    it.remove();
                }
            } else {
                w.landed = -1L;
            }
        }
    }

    /** Mid-combo for instant casts: landed a hit just now, or someone they launched is in the follow-up window. */
    static boolean inCombo(Player player) {
        return enabled.get() && (now(player) - state(player).lastHit <= INSTANT_CAST_WINDOW || comboCasting(player));
    }

    /** Someone this player launched is still in the window: their jutsu charge faster (NinjaTools reads this). */
    static boolean comboCasting(Player player) {
        for (JutsuWindow w : WINDOWS.values()) {
            if (w.by == player) {
                return true;
            }
        }
        return false;
    }

    /** Damage from the player that isn't a plain punch or kick: a jutsu projectile, Rasengan, Chidori and so on. */
    private static boolean isJutsu(DamageSource source, ServerPlayer attacker) {
        return source.m_7640_() != attacker || !"player".equals(source.m_19385_());
    }

    private static void aerialJutsu(ServerPlayer attacker, LivingEntity target, LivingHurtEvent event) {
        event.setAmount(event.getAmount() * AERIAL_JUTSU_DAMAGE);
        if (!target.m_20096_()) {
            freeze(target, 1, new Vec3(0.0D, -2.2D, 0.0D));
            spike(attacker, target, Math.max(2.0F, event.getAmount() * 0.3F), 3.5D);
        } else {
            effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_11913_, 0.8F, 0.8F);
        }
        shakeBoth(attacker, target, 1.0F);
        attacker.m_5661_(Component.m_237113_("AERIAL JUTSU!").m_130940_(ChatFormatting.LIGHT_PURPLE), true);
        if (target instanceof ServerPlayer p) {
            p.m_5661_(Component.m_237113_("AERIAL JUTSU!").m_130940_(ChatFormatting.RED), true);
        }
    }

    /** 8th Gate air jump: the air itself explodes under you, blasting away anyone close. */
    private static void explosiveJump(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        double x = player.m_20185_();
        double y = player.m_20186_();
        double z = player.m_20189_();
        hitFx(level, ClashClient.BURST, x, y - 0.3D, z);
        // 8th Gate: a burst of red chakra steam at your feet, streaks blasting up.
        NinjaNet.airSlice(level, AirSliceClient.STEAM, new Vec3(x, y, z), new Vec3(2.2D, 0.0D, 0.0D), 18);
        for (int i = 0; i < 5; i++) {
            Vec3 b = new Vec3(x + (player.m_217043_().m_188500_() - 0.5D) * 1.4D, y, z + (player.m_217043_().m_188500_() - 0.5D) * 1.4D);
            speedLine(level, b, b.m_82520_(0.0D, 7.0D + player.m_217043_().m_188500_() * 4.0D, 0.0D), 7);
        }
        ring(player, ParticleTypes.f_123796_, 0.6D);
        level.m_6263_(null, x, y, z, SoundEvents.f_11913_, SoundSource.PLAYERS, 1.0F, 1.3F);
        NinjaNet.shake(player, 0.6F);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(3.0D))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player)) {
                continue;
            }
            Vec3 away = flatDir(player, e);
            e.f_19802_ = 0;
            e.m_6469_(player.m_269291_().m_269075_(player), 2.0F);
            freeze(e, 1, new Vec3(away.f_82479_ * 1.2D, -0.4D, away.f_82481_ * 1.2D));
            NinjaNet.shake(e, 0.6F);
        }
    }

    /** Runs after the moves' own multipliers (LOW priority), before player damage scaling (LOWEST). */
    private static void onComboScaling(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target.m_9236_().m_5776_() || !enabled.get() || !(event.getSource().m_7639_() instanceof ServerPlayer attacker)
                || attacker == target) {
            return;
        }
        long now = now(target);
        long[] taken = COMBO_TAKEN.computeIfAbsent(target, e -> new long[] {0L, -1000L});
        if (now - taken[1] > SCALING_RESET * assist(attacker)) {
            taken[0] = 0L;
        }
        // Several hits in the same tick (a shockwave, a jutsu's splash) count once.
        if (now != taken[1]) {
            taken[0]++;
            taken[1] = now;
        }
        State s = state(attacker);
        if (now <= s.exActiveUntil) {
            event.setAmount(event.getAmount() * EX_DAMAGE);
        }
        // The Ultimate is its own thing: combo scaling doesn't cut it down, and it builds no meter.
        if (s.superMode) {
            return;
        }
        if (taken[0] > SCALING_FREE_HITS) {
            float scale = Math.max(SCALING_FLOOR, 1.0F - SCALING_PER_HIT * (taken[0] - SCALING_FREE_HITS));
            event.setAmount(event.getAmount() * scale);
        }
        addMeter(attacker, s, Math.min(METER_DEAL_MAX, event.getAmount() * METER_DEAL));
        if (target instanceof ServerPlayer victim) {
            addMeter(victim, state(victim), Math.min(METER_TAKE_MAX, event.getAmount() * METER_TAKE));
        }
    }

    private static void addMeter(ServerPlayer player, State s, float amount) {
        s.meter = Math.min(100.0F, s.meter + amount);
        syncMeter(player, s);
        if (SixPathsSeal.role(player)) {
            s.seal = Math.min(100.0F, s.seal + amount * SEAL_RATE);
            syncSeal(player, s);
        }
    }

    /** Spends a full meter on a team Ultimate. */
    static void spendMeter(ServerPlayer player) {
        State s = state(player);
        s.meter = 0.0F;
        syncMeter(player, s);
        s.exReadyUntil = -1L;
    }

    /** The Six Paths Seal's gauge fills this much slower than the meter. */
    private static final float SEAL_RATE = 0.25F;

    static float sealCharge(ServerPlayer player) {
        return state(player).seal;
    }

    static void spendSeal(ServerPlayer player) {
        State s = state(player);
        s.seal = 0.0F;
        syncSeal(player, s);
    }

    private static void syncSeal(ServerPlayer player, State s) {
        int v = (int) s.seal;
        if (v != s.sealSent) {
            s.sealSent = v;
            NinjaNet.seal(player, v);
            if (v >= 100) {
                player.m_5661_(Component.m_237113_("SIX PATHS SEAL READY!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
                sound(player, SoundEvents.f_11736_, 1.0F, 1.2F);
            }
        }
    }

    /** The super meter (0 to 100), for team Ultimates. */
    static float meter(ServerPlayer player) {
        return state(player).meter;
    }

    /** /fillmeter. */
    static void fillMeter(ServerPlayer player) {
        State s = state(player);
        addMeter(player, s, 100.0F);
        s.seal = 100.0F;
        syncSeal(player, s);
    }

    private static void syncMeter(ServerPlayer player, State s) {
        int v = (int) s.meter;
        if (v != s.meterSent) {
            s.meterSent = v;
            NinjaNet.meter(player, v);
            if (v >= 100) {
                player.m_5661_(Component.m_237113_("ULTIMATE READY!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
                sound(player, SoundEvents.f_11739_, 0.8F, 1.6F);
            }
        }
    }

    /** Super key: full meter is the Ultimate on whoever is in front; half a meter readies an EX move. */
    private static void superKey(ServerPlayer player, State s, int pick) {
        long now = now(player);
        if (s.blitz != null || s.ult != null || !player.m_6084_() || HiraishinUltimate.active(player) || SixPathsSeal.busy(player)
                || RasenganChidori.busy(player) || ParentChild.busy(player) || BaryonUltimate.active(player) || ElementUlts.busy(player)
                || Shurikenjutsu.busy(player) || SharkForm.frenzying(player) || TailedBeastArrow.busy(player)
                || DoubleRasenshuriken.busy(player) || HeavenlyDrill.busy(player) || WoodDragon.busy(player)
                || KamuiRaikiri.busy(player) || Byakugo.footBusy(player) || YinYangEclipse.busy(player) || FireJutsu.migraineBusy(player)
                || WindJutsu.pressureBusy(player) || EarthJutsu.crusherBusy(player)) {
            return;
        }
        if (pick == Ultimates.INDRA || pick == Ultimates.AUTO && IndraArrow.available(player)) {
            IndraArrow.key(player);
            return;
        }
        if (pick == Ultimates.SEAL) {
            // The seal runs on its own, much slower gauge.
            if (s.seal < 100.0F) {
                player.m_5661_(Component.m_237113_("Six Paths Seal: " + (int) s.seal + "% charged").m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            LivingEntity target = findTarget(player, reach(player, SUPER_RANGE));
            if (target == null) {
                player.m_5661_(Component.m_237113_("Six Paths Seal: no one in front of you").m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            SixPathsSeal.request(player, target);
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.BOMB_ARROW) {
            // Aimed from far off, past your own Kurama or Susanoo.
            LivingEntity target = TailedBeastArrow.findTarget(player);
            if (target == null) {
                player.m_5661_(Component.m_237113_("Tailed Beast Bomb Arrow: no one in front of you").m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            TailedBeastArrow.request(player, target);
            return;
        }
        if (s.meter >= 100.0F && Ultimates.selected(player) == Ultimates.CREATION && pick != Ultimates.CREATION) {
            // Picked the Divine Tree but can't use it right now: say why (it used to fall back to the plain Ultimate,
            // whose "no one in front of you" made it look like the tree needed a target).
            String why = !Nunoboko.holding(player) ? "hold the Sword of Nunoboko in your main hand"
                    : "you have to be the Ten Tails jinchuriki or in Six Paths Mode";
            player.m_5661_(Component.m_237113_("Divine Tree: " + why).m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (s.meter >= 100.0F && (pick == Ultimates.CREATION || pick == Ultimates.AUTO && DivineTree.available(player))
                && DivineTree.cooldownLeft(player) > 0L) {
            // Its own cooldown: the meter stays full.
            player.m_5661_(Component.m_237113_("Divine Tree: " + DivineTree.cooldownLeft(player) + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (s.meter >= 100.0F && (pick == Ultimates.CREATION || pick == Ultimates.AUTO && DivineTree.available(player))) {
            // The Sword of Nunoboko's: the God Tree's roots for everyone round you, not one target.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            DivineTree.start(player);
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.GOEMON) {
            // Jiraiya's: aimed where you look, no target needed.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            Goemon.start(player);
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.YIN_YANG && !YinYangErasure.busy(player) && !YinYangEclipse.busy(player)) {
            // The user's own: the white sphere crushed to black, thrown at whoever is in front (or where you look).
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            YinYangErasure.start(player, findTarget(player, ElementUlts.RANGE));
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.ECLIPSE && !YinYangEclipse.busy(player) && !YinYangErasure.busy(player)) {
            // Mine (team autonomy): two suns over whoever is in front (or where you look), an eclipse, a pillar of light.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            YinYangEclipse.start(player, findTarget(player, ElementUlts.RANGE));
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.MOUNTAIN_CRUSHER && ElementUlts.earth(player)) {
            // Five Elements update: spikes launch them, a huge boulder falls on them.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            EarthJutsu.startCrusher(player, findTarget(player, ElementUlts.RANGE));
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.PRESSURE_DAMAGE && ElementUlts.wind(player)) {
            // Five Elements update: a ball of crushed air at whoever is in front (or where you look), a vortex.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            WindJutsu.startPressure(player, findTarget(player, ElementUlts.RANGE));
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.SEARING_MIGRAINE && ElementUlts.fire(player)) {
            // Five Elements update: a huge fireball at whoever is in front (or where you look), a firestorm.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            FireJutsu.startMigraine(player, findTarget(player, ElementUlts.RANGE));
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.PERFECT_SUSANOO && MadaraUlt.available(player) && !MadaraUlt.busy(player)) {
            // Madara's: on whoever is in front (far range), or ahead if no one.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            MadaraUlt.start(player, findTarget(player, ElementUlts.RANGE));
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.HEAVENLY_FOOT) {
            // Tsunade's: on someone in front if there is one, otherwise where you look (no target needed).
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            Byakugo.foot(player, findTarget(player, ElementUlts.RANGE));
            return;
        }
        if (s.meter >= 100.0F && pick == Ultimates.INFINITE_TSUKUYOMI) {
            // The whole world, not one target.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            InfiniteTsukuyomi.start(player);
            return;
        }
        if (s.meter >= 100.0F && (pick == Ultimates.HEART_STAB || pick == Ultimates.AUTO && Jashin.canHeartStab(player))) {
            // Hidan's Ultimate: on whoever the ritual links you to, wherever they are.
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            Jashin.heartStab(player);
            return;
        }
        if (s.meter >= 100.0F) {
            // Elemental Ultimates come to them: aimed from far off.
            // Thrown ones (elements, Rasenshuriken) are aimed from far off.
            boolean sageBall = pick == Ultimates.SAGE_BALL || pick == Ultimates.AUTO && SageBigBall.available(player);
            boolean sandFuneral = pick == Ultimates.SAND_FUNERAL || pick == Ultimates.AUTO && SandFuneral.available(player);
            boolean waterSpiral = pick == Ultimates.WATER_SPIRAL || pick == Ultimates.AUTO && WaterSpiral.available(player);
            boolean blueCat = pick == Ultimates.BLUE_CAT || pick == Ultimates.AUTO && BlueCatPounce.available(player);
            boolean volcano = pick == Ultimates.VOLCANO || pick == Ultimates.AUTO && Volcano.available(player);
            boolean gyuki = pick == Ultimates.TENTACLE_BOMB || pick == Ultimates.AUTO && Gyuki.available(player);
            boolean boilRam = pick == Ultimates.BOIL_RAM || pick == Ultimates.AUTO && BoilRam.available(player);
            boolean acidFlood = pick == Ultimates.ACID_FLOOD || pick == Ultimates.AUTO && AcidFlood.available(player);
            boolean scaleDive = pick == Ultimates.SCALE_DIVE || pick == Ultimates.AUTO && ScaleDive.available(player);
            boolean woodDragon = pick == Ultimates.WOOD_DRAGON || pick == Ultimates.AUTO && WoodDragon.available(player);
            boolean kamuiRaikiri = pick == Ultimates.KAMUI_RAIKIRI;
            boolean heavenlyFoot = pick == Ultimates.HEAVENLY_FOOT;
            boolean far = pick == Ultimates.PARENT_CHILD || woodDragon || kamuiRaikiri || heavenlyFoot || sageBall || sandFuneral || waterSpiral || blueCat || volcano || gyuki || acidFlood || scaleDive || pick == Ultimates.RASEN_FLASH || pick == Ultimates.HIRAISHIN || Ultimates.element(pick) >= 0 || pick == Ultimates.DOUBLE_RASENSHURIKEN
                    || pick == Ultimates.KOTOAMATSUKAMI || pick == Ultimates.AUTO && ShisuiMangekyo.wearing(player);
            LivingEntity target = findTarget(player, far ? ElementUlts.RANGE : reach(player, SUPER_RANGE));
            if (target == null && pick == Ultimates.DOUBLE_RASENSHURIKEN) {
                // They home in: whoever is nearest will do.
                target = nearestEnemy(player, ElementUlts.RANGE);
            }
            if (target == null) {
                player.m_5661_(Component.m_237113_("Ultimate: no one in front of you").m_130940_(ChatFormatting.GRAY), true);
                LivingEntity near = nearestEnemy(player, 80.0D);
                ARM_LOG.info("Ultimate {}: no target; nearest enemy {}", pick,
                        near == null ? "none within 80" : near.m_7755_().getString() + " at " + String.format("%.1f", player.m_20270_(near)));
                return;
            }
            if (pick == Ultimates.RASENGAN_CHIDORI) {
                RasenganChidori.request(player, target);
                return;
            }
            if (pick == Ultimates.PARENT_CHILD) {
                ParentChild.request(player, target);
                return;
            }
            if (Ultimates.element(pick) >= 0) {
                // An elemental Ultimate: ShinobiCraft's own jutsu at Ultimate scale.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                ElementUlts.start(player, target, Ultimates.element(pick));
                return;
            }
            if (pick == Ultimates.SHARK_FRENZY) {
                // Kisame's: only on someone in the Exploding Water Shockwave with you.
                if (!SharkForm.inShockwave(target)) {
                    player.m_5661_(Component.m_237113_("Shark Frenzy: they have to be in the Exploding Water Shockwave's water")
                            .m_130940_(ChatFormatting.GRAY), true);
                    return;
                }
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                SharkForm.frenzy(player, target);
                return;
            }
            if (kamuiRaikiri) {
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                KamuiRaikiri.start(player, target);
                return;
            }
            if (heavenlyFoot) {
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                Byakugo.foot(player, target);
                return;
            }
            if (woodDragon) {
                // Hashirama's: a wooden dragon coils round them, squeezes and crushes.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                WoodDragon.start(player, target);
                return;
            }
            if (waterSpiral) {
                // Isobu's: a spiral of water rises round them and they're stuck in it.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                WaterSpiral.start(player, target);
                return;
            }
            if (scaleDive) {
                // Chomei's: fly up, a cloud of scale powder over them, dive, the powder goes up.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                ScaleDive.start(player, target);
                return;
            }
            if (acidFlood) {
                // Saiken's: a wave of acid rolls out, melting everything, swallowing them.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                AcidFlood.start(player, target);
                return;
            }
            if (boilRam) {
                // Kokuo's: charge through them on its horns, toss them, the trail erupts in steam.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                BoilRam.start(player, target);
                return;
            }
            if (gyuki) {
                // Gyuki's: tentacles out of the ground grab them, lift and slam them, then a Tailed Beast Bomb.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                Gyuki.start(player, target);
                return;
            }
            if (volcano) {
                // Son Goku's: a volcano rises under them and erupts with them in it.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                Volcano.start(player, target);
                return;
            }
            if (blueCat) {
                // Matatabi's: a giant cat of blue flames claws the ground through them, then pounces.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                BlueCatPounce.start(player, target);
                return;
            }
            if (sandFuneral) {
                // Shukaku's: the ground turns to sand, then the coffin and the funeral.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                SandFuneral.start(player, target);
                return;
            }
            if (pick == Ultimates.TRUE_DRAGON) {
                // The true Dragon Rise: gut strike, the pause, the rising dragon (or the failsafe if they got away).
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                TrueDragon.start(player, target);
                return;
            }
            if (pick == Ultimates.RASEN_FLASH) {
                // Minato's: kunai, kick, the clone's dance, the Rasengan.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                RasenFlash.start(player, target);
                return;
            }
            if (sageBall) {
                // Sage Mode's Ultimate: two clones pin them, you leap and drive a big Rasengan down.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                SageBigBall.start(player, target);
                return;
            }
            if (pick == Ultimates.KIRIN && target != null) {
                // Sasuke's Ultimate: uppercut, Chibaku Tensei around them, a black-flame Kirin into it.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                SasukeKirin.start(player, target);
                return;
            }
            if (pick == Ultimates.HEAVENLY_DRILL) {
                // Baryon Mode's second Ultimate: kick, punch through boulders, kick up, Rasengan driven back down.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                HeavenlyDrill.start(player, target);
                return;
            }
            if (pick == Ultimates.DOUBLE_RASENSHURIKEN) {
                // Kurama's arms form a Rasenshuriken each and throw them.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                DoubleRasenshuriken.start(player, target);
                return;
            }
            if (pick == Ultimates.TWIN_DRAGONS) {
                // Tenten's Ultimate: the rain of weapons.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                Shurikenjutsu.twinRisingDragons(player, target);
                return;
            }
            if (pick == Ultimates.BARYON || pick == Ultimates.AUTO && Baryon.naruto(player)) {
                // Baryon Mode's Ultimate: gut punch, a Rasengan in Baryon's fire, sent far away.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                BaryonUltimate.start(player, target);
                return;
            }
            if (pick == Ultimates.HIRAISHIN || pick == Ultimates.AUTO && hasHiraishin(player)) {
                // Minato's Ultimate: the kunai, then three Flying Thunder God Rasengans chasing them through the air.
                s.meter = 0.0F;
                syncMeter(player, s);
                s.exReadyUntil = -1L;
                HiraishinUltimate.start(player, target);
                return;
            }
            if (pick == Ultimates.KOTOAMATSUKAMI || pick == Ultimates.AUTO && ShisuiMangekyo.wearing(player)) {
                // Shisui's Ultimate: a stare they can break, and the meter stays if they do.
                Shisui.stare(player, target);
                return;
            }
            if (pick == Ultimates.TSUKUYOMI || pick == Ultimates.AUTO && CrowClone.itachiMangekyo(player)) {
                // Itachi's Ultimate is Tsukuyomi; the meter stays if they don't meet your eyes.
                if (Tsukuyomi.cast(player, target)) {
                    s.meter = 0.0F;
                    syncMeter(player, s);
                    s.exReadyUntil = -1L;
                }
                return;
            }
            s.meter = 0.0F;
            syncMeter(player, s);
            s.exReadyUntil = -1L;
            startUltimate(player, s, target);
            Component title = Component.m_237113_("ULTIMATE").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
            for (ServerPlayer p : new ServerPlayer[] {player, target instanceof ServerPlayer tp ? tp : null}) {
                if (p != null) {
                    p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 20, 5));
                    p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
                    NinjaNet.shake(p, 1.5F);
                }
            }
            return;
        }
        if (s.meter >= 50.0F) {
            if (now <= s.exReadyUntil) {
                return;
            }
            s.meter -= 50.0F;
            syncMeter(player, s);
            s.exReadyUntil = now + EX_READY;
            effects(player, ParticleTypes.f_175830_, 15, SoundEvents.f_11739_, 0.8F, 1.2F);
            player.m_5661_(Component.m_237113_("EX READY - heavy, barrage or Blitz").m_130940_(ChatFormatting.AQUA), true);
            return;
        }
        player.m_5661_(Component.m_237113_("Meter " + (int) s.meter + "% (EX at 50%, Ultimate at 100%)").m_130940_(ChatFormatting.GRAY), true);
    }

    private static final int ULT_RISE = 0;
    private static final int ULT_STOP = 1;
    private static final int ULT_FLY = 2;
    private static final int ULT_FALL = 3;

    /** Ultimate, part 1: (flicker in if needed and) uppercut them sky high. */
    private static void startUltimate(ServerPlayer player, State s, LivingEntity target) {
        if (player.m_20270_(target) > 3.0F) {
            appearBeside(player, target, false);
        }
        s.ult = target;
        s.ultPhase = ULT_RISE;
        s.ultStart = now(player);
        s.ultLast = target.m_20182_();
        s.noFallUntil = now(player) + 200L;
        ultHit(player, s, target, ULT_UPPERCUT_DAMAGE);
        FREEZES.removeIf(f -> f.entity() == target);
        target.m_20256_(new Vec3(0.0D, ULT_LAUNCH, 0.0D));
        target.f_19864_ = true;
        animate(player, "ninjatools:ult_uppercut", 1.0F);
        ServerLevel level = (ServerLevel) player.m_9236_();
        hitFx(level, ClashClient.HIT_HEAVY, target.m_20185_(), target.m_20186_() + 0.5D, target.m_20189_());
        ring(target, ParticleTypes.f_123759_, 0.5D);
        sound(target, SoundEvents.f_12314_, 1.0F, 0.7F);
        sound(player, SoundEvents.f_215771_, 0.8F, 0.8F);
    }

    /** A hit dealt as an Ultimate's (no combo scaling, builds no meter), for Ultimates kept in their own class. */
    static void asUltimate(ServerPlayer player, Runnable hit) {
        State s = state(player);
        boolean was = s.superMode;
        s.superMode = true;
        try {
            hit.run();
        } finally {
            s.superMode = was;
        }
    }

    /** The Ultimate's hits: no combo scaling, no meter. */
    private static void ultHit(ServerPlayer player, State s, LivingEntity target, float baseHits) {
        float damage = Math.max(2.0F, (float) moveAttack(player) * 0.6F) * baseHits;
        s.superMode = true;
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), damage);
        s.superMode = false;
    }

    /** Rise, flicker up next to them, the punch where you look, the flight, and the explosion where they crash. */
    private static void tickUltimate(ServerPlayer player, State s) {
        LivingEntity target = s.ult;
        long t = now(player) - s.ultStart;
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (!player.m_6084_() || !target.m_6084_() || target.m_9236_() != level || !enabled.get()) {
            s.ult = null;
            return;
        }
        Vec3 pos = target.m_20182_();
        double moved = pos.m_82554_(s.ultLast);
        double rose = pos.f_82480_ - s.ultLast.f_82480_;
        s.ultLast = pos;
        if (s.ultPhase == ULT_RISE) {
            level.m_8767_(ParticleTypes.f_123759_, pos.f_82479_, pos.f_82480_, pos.f_82481_, 2, 0.2D, 0.2D, 0.2D, 0.0D);
            // Near the top of the launch: appear right behind them, facing where you're looking.
            if (t >= 4 && rose < 0.4D || t >= ULT_RISE_MAX) {
                Vec3 look = player.m_20154_();
                Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
                flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
                Vec3 from = player.m_20182_();
                Vec3 spot = pos.m_82546_(flat.m_82490_(1.5D));
                level.m_8767_(ParticleTypes.f_123759_, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_, 15, 0.3D, 0.6D, 0.3D, 0.03D);
                player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, player.m_146908_(), player.m_146909_());
                level.m_8767_(ParticleTypes.f_123759_, spot.f_82479_, spot.f_82480_ + 1.0D, spot.f_82481_, 15, 0.3D, 0.6D, 0.3D, 0.03D);
                freeze(player, ULT_HITSTOP, null);
                freeze(target, ULT_HITSTOP, null);
                NinjaNet.slowMo(player, ULT_HITSTOP);
                NinjaNet.slowMo(target instanceof ServerPlayer tp ? tp : null, ULT_HITSTOP);
                sound(player, SoundEvents.f_12317_, 1.0F, 0.6F);
                animate(player, "spinning_back_kick", 0.6F);
                s.ultPhase = ULT_STOP;
                s.ultStart = now(player);
            }
            return;
        }
        if (s.ultPhase == ULT_STOP) {
            level.m_8767_(ParticleTypes.f_175830_, player.m_20185_(), player.m_20186_() + 1.0D, player.m_20189_(), 3, 0.5D, 0.8D, 0.5D, 0.05D);
            if (t < ULT_HITSTOP) {
                return;
            }
            // The punch: they go wherever you're looking.
            s.ultDir = player.m_20154_().m_82541_();
            ultHit(player, s, target, ULT_PUNCH_DAMAGE);
            FREEZES.removeIf(f -> f.entity() == target);
            animate(player, "right_hook", 1.0F);
            NinjaNet.slowMo(player, 0);
            NinjaNet.slowMo(target instanceof ServerPlayer tp ? tp : null, 0);
            hitFx(level, ClashClient.BURST, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_);
            ring(target, ParticleTypes.f_123796_, 0.8D);
            sound(target, SoundEvents.f_12090_, 1.2F, 0.8F);
            sound(target, SoundEvents.f_12314_, 1.0F, 0.5F);
            shakeBoth(player, target, 2.0F);
            s.noFallUntil = now(player) + 200L;
            s.ultPhase = ULT_FLY;
            s.ultStart = now(player);
            s.ultStalled = 0;
            return;
        }
        // Stopped dead for two ticks in a row while being pushed (one could just be a laggy player), or hit a wall/the ground.
        s.ultStalled = s.ultPhase == ULT_FLY && moved < 1.0D ? s.ultStalled + 1 : 0;
        boolean crashed = t >= 3 && (s.ultStalled >= 2 || target.f_19862_ || target.m_20096_());
        if (s.ultPhase == ULT_FLY) {
            if (t >= ULT_FLY_TICKS) {
                s.ultPhase = ULT_FALL;
            } else if (!crashed) {
                // Flies straight like a cannonball until something stops it.
                target.m_20256_(s.ultDir.m_82490_(ULT_FLY_SPEED));
                target.f_19864_ = true;
                target.m_183634_();
            }
        }
        level.m_8767_(ParticleTypes.f_123744_, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_, 3, 0.2D, 0.2D, 0.2D, 0.02D);
        level.m_8767_(ParticleTypes.f_123759_, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_, 2, 0.2D, 0.2D, 0.2D, 0.0D);
        if (!crashed && t < ULT_FLY_TICKS + ULT_FALL_TICKS) {
            return;
        }
        // Crash: the explosion where they land.
        s.ult = null;
        s.superMode = true;
        level.m_254849_(player, pos.f_82479_, pos.f_82480_ + 0.5D, pos.f_82481_, ULT_EXPLOSION, Level.ExplosionInteraction.TNT);
        s.superMode = false;
        hitFx(level, ClashClient.BURST, pos.f_82479_, pos.f_82480_ + 1.0D, pos.f_82481_);
        Component msg = Component.m_237113_("ULTIMATE FINISH!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        player.m_5661_(msg, true);
        if (target instanceof ServerPlayer tp) {
            tp.m_5661_(msg, true);
        }
        shakeBoth(player, target, 2.0F);
    }

    /** Starting a move with EX ready: it's EX for its length (1.5x damage). */
    private static boolean useEx(ServerPlayer player, State s, long now, long length) {
        if (now > s.exReadyUntil) {
            return false;
        }
        s.exReadyUntil = -1L;
        s.exActiveUntil = now + length;
        effects(player, ParticleTypes.f_175830_, 20, SoundEvents.f_12090_, 0.4F, 1.8F);
        player.m_5661_(Component.m_237113_("EX!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        return true;
    }

    /** A big move that hit nothing: open to a punish for a moment. */
    private static void whiff(ServerPlayer player, State s) {
        s.whiffUntil = now(player) + WHIFF_WINDOW;
    }

    /** True if the target is in the middle of its own attack right now. */
    private static boolean attacking(LivingEntity target) {
        if (!(target instanceof ServerPlayer p)) {
            return target.f_20911_;
        }
        State v = STATES.get(p);
        if (v == null) {
            return false;
        }
        long now = now(p);
        return now - v.lastHit <= COUNTER_ATTACK_WINDOW || now - v.heavyChargeSince <= HEAVY_CHARGE_MAX
                || (now - v.barrageStart >= 0 && now - v.barrageStart <= BARRAGE_TICKS) || v.blitz != null
                || (now <= v.dashUntil && v.chakraDash);
    }

    private static void counterOrPunish(ServerPlayer attacker, LivingEntity target, LivingHurtEvent event) {
        State v = target instanceof ServerPlayer p ? STATES.get(p) : null;
        long now = now(target);
        if (v != null && now <= v.whiffUntil && Taijutsu.on(attacker, Taijutsu.PUNISH)) {
            v.whiffUntil = -1L;
            event.setAmount(event.getAmount() * PUNISH_DAMAGE);
            hitText(attacker, target, Component.m_237113_("PUNISH!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD));
            effects(target, ParticleTypes.f_123797_, 15, SoundEvents.f_12314_, 0.8F, 1.4F);
            return;
        }
        if (!attacking(target) || !Taijutsu.on(attacker, Taijutsu.COUNTER)) {
            return;
        }
        event.setAmount(event.getAmount() * COUNTER_HIT_DAMAGE);
        target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 15, 3, false, false));
        if (v != null) {
            // Knocked out of whatever they were doing.
            v.barrageStart = -1000L;
            v.blitz = null;
            v.superMode = false;
            v.heavyChargeSince = -1000L;
            v.dashUntil = -1L;
        }
        hitText(attacker, target, Component.m_237113_("COUNTER!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD));
        effects(target, ParticleTypes.f_175830_, 12, SoundEvents.f_12346_, 0.9F, 0.8F);
        HitSounds.crack(target);
        shakeBoth(attacker, target, 0.8F);
    }

    private static void hitText(ServerPlayer attacker, LivingEntity target, Component msg) {
        attacker.m_5661_(msg, true);
        if (target instanceof ServerPlayer p) {
            p.m_5661_(msg, true);
        }
    }

    /** Grab pressed while someone is holding you: break free, both pushed apart. */
    private static boolean throwTech(ServerPlayer player) {
        if (!Taijutsu.on(player, Taijutsu.THROW_TECH)) {
            return false;
        }
        for (Map.Entry<Player, State> e : STATES.entrySet()) {
            State a = e.getValue();
            if ((a.grabbed == player && now(player) <= a.grabUntil || a.grip == player) && e.getKey() instanceof ServerPlayer grabber) {
                a.grabbed = null;
                if (a.grip == player) {
                    endGrip(grabber, a);
                }
                Vec3 away = flatDir(grabber, player);
                freeze(player, 3, new Vec3(away.f_82479_ * 0.9D, 0.3D, away.f_82481_ * 0.9D));
                freeze(grabber, 3, new Vec3(-away.f_82479_ * 0.9D, 0.3D, -away.f_82481_ * 0.9D));
                ServerLevel level = (ServerLevel) player.m_9236_();
                Vec3 mid = player.m_20182_().m_82549_(grabber.m_20182_()).m_82490_(0.5D).m_82520_(0.0D, 1.1D, 0.0D);
                level.m_8767_(ParticleTypes.f_175830_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 20, 0.3D, 0.3D, 0.3D, 0.4D);
                level.m_8767_(ParticleTypes.f_123759_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 10, 0.3D, 0.3D, 0.3D, 0.05D);
                sound(player, SoundEvents.f_12346_, 1.0F, 1.3F);
                shakeBoth(player, grabber, 0.8F);
                Component msg = Component.m_237113_("THROW TECH!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD);
                player.m_5661_(msg, true);
                grabber.m_5661_(msg, true);
                return true;
            }
        }
        return false;
    }

    private static void countHit(ServerPlayer attacker) {
        State s = state(attacker);
        long now = now(attacker);
        if (now == s.lastCountedHit) {
            return;
        }
        s.hits = now - s.lastCountedHit > COUNT_WINDOW * assist(attacker) ? 1 : s.hits + 1;
        s.lastCountedHit = now;
        NinjaNet.combo(attacker, s.hits);
    }

    /** Blocks of air between the player's feet and the ground below (up to 48). */
    private static int heightAboveGround(Player player) {
        BlockPos pos = player.m_20183_();
        for (int i = 0; i < 48; i++) {
            pos = pos.m_7495_();
            if (!player.m_9236_().m_8055_(pos).m_60795_()) {
                return i;
            }
        }
        return 48;
    }

    /** One step of the earth-splitting punch: the crack moves a block further, launching whoever stands on it. */
    private static void crack(ServerPlayer player, State s, long step) {
        Vec3 p = s.crackOrigin.m_82549_(s.crackDir.m_82490_(step + 1.0D));
        ServerLevel level = (ServerLevel) player.m_9236_();
        level.m_8767_(ParticleTypes.f_123759_, p.f_82479_, p.f_82480_ + 0.1D, p.f_82481_, 8, 0.4D, 0.05D, 0.4D, 0.04D);
        if (step % 2 == 0) {
            hitFx(level, ClashClient.HIT_HEAVY, p.f_82479_, p.f_82480_ + 0.3D, p.f_82481_);
        }
        if (step % 3 == 0) {
            level.m_6263_(null, p.f_82479_, p.f_82480_, p.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 0.6F, 0.6F);
        }
        float damage = Math.max(4.0F, (float) moveAttack(player) * 2.0F);
        AABB box = new AABB(p.f_82479_ - 1.3D, p.f_82480_ - 0.5D, p.f_82481_ - 1.3D, p.f_82479_ + 1.3D, p.f_82480_ + 2.5D, p.f_82481_ + 1.3D);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, box)) {
            if (e == player || !e.m_6084_() || e.m_7307_(player) || !s.crackHits.add(e)) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            freeze(e, 2, new Vec3(s.crackDir.f_82479_ * 0.4D, 1.1D, s.crackDir.f_82481_ * 0.4D));
            effects(e, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.6F);
            NinjaNet.shake(e, 1.0F);
            trackLaunch(player, e);
            startPursuit(player, s, e, true);
        }
    }

    /** Substitution out of a combo: costs 30% chakra; you reappear away from whoever hit you last, briefly untouchable. */
    private static void comboBreaker(ServerPlayer player, State s) {
        long now = now(player);
        if (now - s.lastHurtAt > BREAKER_WINDOW || s.lastAttacker == null) {
            player.m_5661_(Component.m_237113_("Nothing to break out of").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (now < s.breakerReadyAt) {
            player.m_5661_(Component.m_237113_("Combo breaker ready in " + (s.breakerReadyAt - now + 19) / 20 + "s")
                    .m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        if (!chakra.consume(chakra.getMax() * BREAKER_CHAKRA)) {
            player.m_5661_(Component.m_237113_("Not enough chakra to break out").m_130940_(ChatFormatting.RED), true);
            return;
        }
        s.breakerReadyAt = now + BREAKER_COOLDOWN;
        Cooldowns.startFixed(player, "Combo Breaker", BREAKER_COOLDOWN);
        LivingEntity attacker = s.lastAttacker;
        breakFree(player);
        if (attacker instanceof ServerPlayer ap) {
            state(ap).combo = 0;
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 from = player.m_20182_();
        level.m_8767_(ParticleTypes.f_123759_, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_, 20, 0.3D, 0.6D, 0.3D, 0.03D);
        ItemEntity log = new ItemEntity(level, from.f_82479_, from.f_82480_ + 0.5D, from.f_82481_, new ItemStack(Items.f_41837_));
        log.m_32010_(32767);
        log.lifespan = 40;
        level.m_7967_(log);
        Vec3 away = flatDir(attacker, player);
        for (double d : new double[] {6.0D, 4.0D, 2.0D}) {
            Vec3 spot = from.m_82549_(away.m_82490_(d));
            if (level.m_45756_(player, player.m_20191_().m_82383_(spot.m_82546_(from)))) {
                float yaw = (float) Math.toDegrees(Math.atan2(-(attacker.m_20185_() - spot.f_82479_), attacker.m_20189_() - spot.f_82481_));
                player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, yaw, 0.0F);
                break;
            }
        }
        player.m_20334_(0.0D, 0.0D, 0.0D);
        player.f_19864_ = true;
        player.m_183634_();
        s.dodgeUntil = now + 10L;
        s.lastHurtAt = -1000L;
        sound(player, SoundEvents.f_12317_, 1.0F, 0.6F);
        Component msg = Component.m_237113_("COMBO BREAKER!").m_130940_(ChatFormatting.AQUA);
        player.m_5661_(msg, true);
        if (attacker instanceof ServerPlayer ap) {
            ap.m_5661_(msg, true);
        }
    }

    /** Pursuit axe kick: they crater where they land. */
    static void spikeDown(ServerPlayer by, LivingEntity target, float damage, double radius) {
        spike(by, target, damage, radius, false);
    }

    private static void spike(ServerPlayer by, LivingEntity target, float damage, double radius) {
        spike(by, target, damage, radius, false);
    }

    /** bounce: they ground bounce off the crater (Slam, Meteor Kick). */
    private static void spike(ServerPlayer by, LivingEntity target, float damage, double radius, boolean bounce) {
        SPIKES.removeIf(sp -> sp.entity() == target);
        SPIKES.add(new Spike(target, by, now(target) + 40L, damage, radius, bounce));
    }

    private static void tickSpikes() {
        // Landings are dealt with after the loop: their hits can start new spikes (or end others) on the way.
        List<Spike> landed = new ArrayList<>();
        Iterator<Spike> it = SPIKES.iterator();
        while (it.hasNext()) {
            Spike sp = it.next();
            LivingEntity e = sp.entity();
            if (!e.m_6084_() || now(e) > sp.until()) {
                it.remove();
            } else if (e.m_20096_()) {
                it.remove();
                landed.add(sp);
            }
        }
        for (Spike sp : landed) {
            if (!Sparring.tryTech(sp.entity())) {
                crater(sp);
                if (sp.bounce() && sp.entity().m_6084_() && Taijutsu.on(sp.by(), Taijutsu.GROUND_BOUNCE)) {
                    groundBounce(sp.by(), sp.entity());
                }
            }
        }
    }

    /** Off the crater and back up, floating a moment so you can keep hitting them. Not again for a while. */
    static void groundBounce(ServerPlayer by, LivingEntity e) {
        long now = now(e);
        Long last = GROUND_BOUNCED.get(e);
        if (last != null && now - last < GROUND_BOUNCE_EVERY) {
            return;
        }
        GROUND_BOUNCED.put(e, now);
        openWindow(by, e);
        e.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 25, 0));
        freeze(e, 3, new Vec3(0.0D, 0.85D, 0.0D));
        ring(e, ParticleTypes.f_123796_, 0.3D);
        sound(e, SoundEvents.f_12314_, 0.8F, 0.7F);
        Component msg = Component.m_237113_("GROUND BOUNCE!").m_130940_(ChatFormatting.RED);
        by.m_5661_(msg, true);
        if (e instanceof ServerPlayer p) {
            p.m_5661_(msg, true);
        }
        startPursuit(by, state(by), e, false);
    }

    /** The landing of a spike: big hit on the victim, a shockwave around it. */
    private static void crater(Spike sp) {
        LivingEntity e = sp.entity();
        ServerPlayer by = sp.by();
        e.f_19802_ = 0;
        e.m_6469_(by.m_269291_().m_269075_(by), sp.damage());
        e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 3));
        shockwave(by, e, sp.radius(), sp.damage() * 0.4F);
        ServerLevel level = (ServerLevel) e.m_9236_();
        hitFx(level, ClashClient.BURST, e.m_20185_(), e.m_20186_(), e.m_20189_());
        hitFx(level, ClashClient.DUST, new Vec3(e.m_20185_(), e.m_20186_() + 0.5D, e.m_20189_()), null);
        sound(e, SoundEvents.f_11913_, 1.0F, 0.6F);
        sound(e, SoundEvents.f_215778_, 1.0F, 0.5F);
        if (Kits.lightningMode(by)) {
            // A lightning-charged slam cracks the ground with lightning.
            level.m_8767_(ParticleTypes.f_175830_, e.m_20185_(), e.m_20186_() + 0.2D, e.m_20189_(), 60, sp.radius() * 0.5D, 0.2D, sp.radius() * 0.5D, 0.4D);
            sound(e, SoundEvents.f_12090_, 0.7F, 1.4F);
        }
        shakeBoth(by, e, 1.5F);
        Component msg = Component.m_237113_("IMPACT!").m_130940_(ChatFormatting.RED);
        by.m_5661_(msg, true);
        if (e instanceof ServerPlayer p) {
            p.m_5661_(msg, true);
        }
    }

    /**
     * Dynamic Entry, Guy's flying kick: no teleport. You fly at them feet first (the client flies you, NinjaToolsClient
     * tickEntry) holding the flying kick pose, and the kick lands when you reach them (tickEntry here), sending them far.
     * Miss (too long, a wall, they got away) and you just drop.
     */
    private static void dynamicEntry(ServerPlayer player, State s, LivingEntity target) {
        long now = now(player);
        double dist = player.m_20270_(target);
        if (now < s.entryReadyAt || target == player || !target.m_6084_() || dist > ENTRY_RANGE * assist(player) + 3.0D) {
            ENTRY_LOG.info("{} refused: cooldown {}t, dist {}", player.m_7755_().getString(), Math.max(0L, s.entryReadyAt - now),
                    String.format("%.1f", dist));
            return;
        }
        // One tick short of the client's 40 so a press right as it's back isn't refused by a tick of lag.
        s.entryReadyAt = now + ENTRY_COOLDOWN - 2L;
        s.entryClosest = dist;
        ENTRY_LOG.info("{} Dynamic Entry at {} ({} blocks)", player.m_7755_().getString(), target.m_7755_().getString(),
                String.format("%.1f", dist));
        s.entryTarget = target;
        s.entryUntil = now + ENTRY_FLIGHT;
        s.entryDive = false;
        holdPose(player, "ninjatools:flying_kick");
        scSound(player, "throwpunch", SoundEvents.f_12317_, 1.0F, 0.7F);
        Component shout = Component.m_237113_("DYNAMIC ENTRY!").m_130940_(ChatFormatting.GOLD);
        player.m_5661_(shout, true);
        if (target instanceof ServerPlayer tp) {
            tp.m_5661_(shout, true);
        }
    }

    /** Dynamic Entry in flight: a trail behind you; reaching them is the kick, running out of time is a miss. */
    private static void tickEntry(ServerPlayer player, State s) {
        LivingEntity target = s.entryTarget;
        if (target == null) {
            return;
        }
        long now = now(player);
        if (!target.m_6084_() || now > s.entryUntil || Hitstun.stunned(player)) {
            ENTRY_LOG.info("{} {} missed: closest {} blocks", player.m_7755_().getString(), s.entryDive ? "Wall Dive" : "Dynamic Entry",
                    String.format("%.1f", s.entryClosest));
            s.entryTarget = null;
            s.entryDive = false;
            try {
                CustomAnimations.stopAnimation(player);
            } catch (Throwable ignored) {
            }
            return;
        }
        ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123796_, player.m_20185_(), player.m_20186_() + 0.6D,
                player.m_20189_(), 2, 0.1D, 0.1D, 0.1D, 0.0D);
        double d = player.m_20270_(target);
        s.entryClosest = Math.min(s.entryClosest, d);
        // Leeway: you're drawn a few ticks behind on their screen and they behind on yours.
        if (d > ENTRY_HIT_DIST) {
            return;
        }
        ENTRY_LOG.info("{} kick landed at {} blocks", player.m_7755_().getString(), String.format("%.1f", d));
        s.entryTarget = null;
        entryKick(player, s, target);
    }

    /**
     * Rising Thunder Fist: out of a crouch dash (tap forward, let go, sneak + forward; the client dashes you), a rising
     * uppercut that launches them. Just-framed (the click on the very tick of sneak + forward) it's electric: more
     * damage, higher, the electric crackle and stun. A whiff leaves you stuck recovering.
     */
    private static void risingFist(ServerPlayer player, State s, LivingEntity target, boolean electric) {
        long now = now(player);
        if (now < s.risingFistReadyAt || Hitstun.stunned(player)) {
            return;
        }
        s.risingFistReadyAt = now + RISING_FIST_COOLDOWN;
        animate(player, "ninjatools:ult_uppercut", 1.3F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        scSound(player, "throwpunch", SoundEvents.f_12317_, 1.0F, 0.8F);
        if (target == null || target == player || !target.m_6084_() || player.m_20270_(target) > RISING_FIST_REACH) {
            freeze(player, RISING_FIST_WHIFF, null);
            player.m_5661_(Component.m_237113_("Rising Thunder Fist - whiffed").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        float atk = (float) moveAttack(player);
        Vec3 dir = flatDir(player, target);
        target.f_19802_ = 0;
        boolean blocked = blocks(target, player.m_269291_().m_269075_(player));
        if (electric) {
            electricImpact(player, target, 1, false);
            ThunderFx.start(player, target, blocked);
        }
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, atk * (electric ? 2.2F : 1.5F)));
        HitSounds.heavy(target, electric ? 0.8F : 0.6F);
        shakeBoth(player, target, electric ? 1.2F : 0.8F);
        freeze(player, 3, null);
        if (!blocked) {
            target.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
            freeze(target, 3, new Vec3(dir.f_82479_ * 0.15D, electric ? 1.45D : 1.2D, dir.f_82481_ * 0.15D));
            ring(target, ParticleTypes.f_123796_, 0.3D);
            assistLaunched(player, target);
        }
        Component msg = Component.m_237113_(electric ? "ELECTRIC! RISING THUNDER FIST" : "RISING THUNDER FIST")
                .m_130940_(electric ? ChatFormatting.AQUA : ChatFormatting.GOLD);
        player.m_5661_(msg, true);
        if (target instanceof ServerPlayer tp) {
            tp.m_5661_(msg, true);
        }
        ELECTRIC_LOG.info("{} Rising Thunder Fist on {}: {}{}", player.m_7755_().getString(), target.m_7755_().getString(),
                electric ? "ELECTRIC" : "normal", blocked ? " (blocked)" : "");
    }

    /**
     * Toad Sage Mode's idle: standing still with empty hands for IDLE_AFTER ticks, you cross your arms (Naruto's Sage
     * Mode stance). Moving, attacking, guarding or using anything ends it at once; another animation playing wins.
     */
    private static void tickSageIdle(ServerPlayer player, State s) {
        Vec3 pos = player.m_20182_();
        Vec3 last = s.idleLastPos;
        s.idleLastPos = pos;
        boolean still = last != null && pos.m_82546_(last).m_82556_() < 1.0E-4D;
        s.stillTicks = still ? s.stillTicks + 1 : 0;
        boolean idle = s.stillTicks >= IDLE_AFTER && enabled.get() && Kits.toadSage(player) && player.m_20096_()
                && player.m_21205_().m_41619_() && !player.f_20911_ && !player.m_6117_() && !player.m_6144_()
                && !Hitstun.stunned(player) && !KO.downed(player);
        CustomAnimations.Playback playing;
        CustomAnimations.Move crossed;
        try {
            playing = CustomAnimations.getPlayback(player);
            crossed = CustomAnimations.get("ninjatools:arms_crossed");
        } catch (Throwable ex) {
            return;
        }
        boolean ours = playing != null && crossed != null && playing.move == crossed;
        if (idle && playing == null) {
            holdPose(player, "ninjatools:arms_crossed");
            s.idlePose = true;
        } else if (!idle && s.idlePose) {
            s.idlePose = false;
            if (ours) {
                try {
                    CustomAnimations.stopAnimation(player);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * Dragon Rise (the shoryuken): sneak + the Rising key. You jump up fist first (the client launches you); the first
     * DRAGON_INVULN ticks nothing can hurt you, so it beats an attack in progress; whoever it meets on the way up is hit
     * and carried up with you. Coming down you're stuck for DRAGON_RECOVERY ticks when you land: whiffed, it's a free
     * punish. Works out of a guard (not out of hitstun).
     */
    private static void dragonRise(ServerPlayer player, State s) {
        long now = now(player);
        if (now < s.dragonReadyAt || Hitstun.stunned(player)) {
            return;
        }
        s.dragonReadyAt = now + DRAGON_COOLDOWN;
        s.dragonUntil = now + DRAGON_RISE_TICKS;
        s.dragonInvulnUntil = now + DRAGON_INVULN;
        s.dragonHits.clear();
        s.dragonLanding = true;
        s.noFallUntil = now + 80L;
        animate(player, "ninjatools:ult_uppercut", 1.0F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        scSound(player, "throwpunch", SoundEvents.f_12317_, 1.0F, 0.6F);
        sound(player, SoundEvents.f_12314_, 0.8F, 1.2F);
        player.m_5661_(Component.m_237113_("DRAGON RISE!").m_130940_(ChatFormatting.GOLD), true);
    }

    private static void tickDragon(ServerPlayer player, State s) {
        long now = now(player);
        if (s.dragonLanding && now > s.dragonUntil + 2L && player.m_20096_()) {
            // Landing recovery: the price of a reversal.
            s.dragonLanding = false;
            freeze(player, DRAGON_RECOVERY, null);
            return;
        }
        if (now > s.dragonUntil) {
            return;
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        // A blue chakra spiral round you as you rise.
        double a = (now - (s.dragonUntil - DRAGON_RISE_TICKS)) * 1.3D;
        for (int k = 0; k < 2; k++) {
            double ang = a + k * Math.PI;
            level.m_8767_(ParticleTypes.f_123745_, player.m_20185_() + Math.cos(ang) * 0.7D, player.m_20186_() + 0.4D + k * 0.6D,
                    player.m_20189_() + Math.sin(ang) * 0.7D, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        level.m_8767_(ParticleTypes.f_123796_, player.m_20185_(), player.m_20186_(), player.m_20189_(), 2, 0.2D, 0.1D, 0.2D, 0.02D);
        float atk = (float) moveAttack(player);
        Vec3 look = player.m_20154_();
        for (LivingEntity t : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82377_(1.4D, 1.0D, 1.4D))) {
            if (t == player || !t.m_6084_() || t.m_7307_(player) || t instanceof AnimatedClone || s.dragonHits.contains(t)) {
                continue;
            }
            Vec3 to = t.m_20182_().m_82546_(player.m_20182_());
            Vec3 flat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            if (flat.m_165925_() > 0.25D && flat.m_82541_().m_82526_(new Vec3(look.f_82479_, 0.0D, look.f_82481_).m_82541_()) < 0.0D) {
                continue;
            }
            s.dragonHits.add(t);
            t.f_19802_ = 0;
            boolean blocked = blocks(t, player.m_269291_().m_269075_(player));
            t.m_6469_(player.m_269291_().m_269075_(player), Math.max(5.0F, atk * 2.0F));
            HitSounds.heavy(t, 0.7F);
            shakeBoth(player, t, 1.2F);
            hitFx(level, ClashClient.HIT_HEAVY, t.m_20185_(), t.m_20186_() + 1.0D, t.m_20189_());
            level.m_8767_(ParticleTypes.f_123745_, t.m_20185_(), t.m_20186_() + 1.0D, t.m_20189_(), 20, 0.3D, 0.5D, 0.3D, 0.1D);
            if (!blocked) {
                Vec3 dir = flatDir(player, t);
                t.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0));
                freeze(t, 2, new Vec3(dir.f_82479_ * 0.25D, 1.15D, dir.f_82481_ * 0.25D));
                assistLaunched(player, t);
            }
            Component msg = Component.m_237113_("DRAGON RISE!").m_130940_(ChatFormatting.GOLD);
            if (t instanceof ServerPlayer tp) {
                tp.m_5661_(msg, true);
            }
        }
    }

    /** Travelling three-beat kick; LeafKicks owns contacts, interruption and wall splats. */
    private static void leafTornado(ServerPlayer player, State s) {
        long now = now(player);
        if (now < s.tornadoReadyAt || Hitstun.stunned(player) || LeafKicks.busy(player)) return;
        s.tornadoReadyAt = now + TORNADO_COOLDOWN;
        s.noFallUntil = now + 60L;
        LeafKicks.start(player, LeafKicks.TORNADO, (float) moveAttack(player));
        player.m_5661_(Component.m_237113_("LEAF TORNADO!").m_130940_(ChatFormatting.GREEN), true);
    }

    /** Carried into a wall by the Leaf Tornado: a big hit, and they bounce off it. */
    static void wallSplat(ServerPlayer player, LivingEntity t, Vec3 dir, float atk) {
        t.f_19802_ = 0;
        t.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, atk * 1.6F));
        HitSounds.heavy(t, 0.9F);
        effects(t, ParticleTypes.f_123813_, 1, SoundEvents.f_11913_, 0.8F, 0.9F);
        ring(t, ParticleTypes.f_123759_, 0.3D);
        shakeBoth(player, t, 1.4F);
        t.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 2));
        freeze(t, 6, new Vec3(-dir.f_82479_ * 0.6D, 0.45D, -dir.f_82481_ * 0.6D));
        Component msg = Component.m_237113_("WALL SPLAT!").m_130940_(ChatFormatting.RED);
        player.m_5661_(msg, true);
        if (t instanceof ServerPlayer tp) {
            tp.m_5661_(msg, true);
        }
        startPursuit(player, state(player), t, false);
    }

    /** Wall kick: the client pushed you off the wall; here the kick-off pose, dust off the wall and the thud. */
    private static void wallKick(ServerPlayer player, State s) {
        s.wallKickAt = now(player);
        player.m_183634_();
        animate(player, "ninjatools:wall_kick", 1.0F);
        ServerLevel level = (ServerLevel) player.m_9236_();
        level.m_8767_(ParticleTypes.f_123759_, player.m_20185_(), player.m_20186_() + 0.5D, player.m_20189_(), 10, 0.3D, 0.4D, 0.3D, 0.04D);
        level.m_8767_(ParticleTypes.f_123796_, player.m_20185_(), player.m_20186_() + 0.3D, player.m_20189_(), 6, 0.2D, 0.2D, 0.2D, 0.05D);
        sound(player, SoundEvents.f_12316_, 0.6F, 1.5F);
        sound(player, SoundEvents.f_11893_, 0.5F, 1.2F);
    }

    /** Wall Dive: right after a wall kick, fly feet first at them (same flight as Dynamic Entry, no cooldown). */
    private static void wallDive(ServerPlayer player, State s, LivingEntity target) {
        long now = now(player);
        if (now - s.wallKickAt > WALL_DIVE_WINDOW || target == player || !target.m_6084_()
                || player.m_20270_(target) > WALL_DIVE_RANGE + 3.0D || Hitstun.stunned(player)) {
            return;
        }
        s.wallKickAt = -1000L;
        s.entryTarget = target;
        s.entryUntil = now + ENTRY_FLIGHT;
        s.entryDive = true;
        s.entryClosest = player.m_20270_(target);
        holdPose(player, "ninjatools:flying_kick");
        scSound(player, "throwpunch", SoundEvents.f_12317_, 1.0F, 0.9F);
        player.m_5661_(Component.m_237113_("WALL DIVE!").m_130940_(ChatFormatting.GOLD), true);
    }

    /** The Wall Dive lands: down and away, driven into the ground if they're in the air. */
    private static void diveKick(ServerPlayer player, State s, LivingEntity target) {
        animate(player, "ninjatools:axe_kick", 2.0F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        float atk = (float) moveAttack(player);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, atk * 1.4F));
        HitSounds.heavy(target, 0.7F);
        Vec3 dir = flatDir(player, target);
        effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.8F);
        ring(target, ParticleTypes.f_123796_, 0.35D);
        shakeBoth(player, target, 1.0F);
        if (!target.m_20096_()) {
            freeze(target, 2, new Vec3(dir.f_82479_ * 0.5D, -2.2D, dir.f_82481_ * 0.5D));
            spike(player, target, Math.max(3.0F, atk * 0.8F), 3.5D, true);
        } else {
            target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, 2));
            freeze(target, 3, new Vec3(dir.f_82479_ * 1.6D, 0.35D, dir.f_82481_ * 1.6D));
            trackLaunch(player, target);
            startPursuit(player, s, target, false);
        }
        player.m_20256_(new Vec3(-dir.f_82479_ * 0.3D, 0.45D, -dir.f_82481_ * 0.3D));
        player.f_19864_ = true;
        player.m_183634_();
    }

    private static void entryKick(ServerPlayer player, State s, LivingEntity target) {
        if (s.entryDive) {
            s.entryDive = false;
            diveKick(player, s, target);
            return;
        }
        animate(player, "side_kick", 1.0F);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        target.f_19802_ = 0;
        s.breaking = true;
        target.m_6469_(player.m_269291_().m_269075_(player), Math.max(4.0F, (float) moveAttack(player) * 1.6F));
        HitSounds.heavy(target, 0.6F);
        s.breaking = false;
        Vec3 dir = flatDir(player, target);
        freeze(target, 3, new Vec3(dir.f_82479_ * 2.4D, 0.5D, dir.f_82481_ * 2.4D));
        effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.7F);
        ring(target, ParticleTypes.f_123796_, 0.4D);
        sound(target, SoundEvents.f_215778_, 1.0F, 0.8F);
        shakeBoth(player, target, 1.2F);
        trackLaunch(player, target);
        startPursuit(player, s, target, false);
        // You bounce off their face, back and up a little.
        player.m_20256_(new Vec3(-dir.f_82479_ * 0.35D, 0.4D, -dir.f_82481_ * 0.35D));
        player.f_19864_ = true;
        player.m_183634_();
    }

    /** Leaf Gale: the slide trips whoever it runs into: knocked down, slowed, and kept from jumping for a moment. */
    private static void slideHits(ServerPlayer player, State s) {
        for (LivingEntity target : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(0.8D))) {
            if (target == player || !target.m_6084_() || target.m_7307_(player) || !s.slideHits.add(target)) {
                continue;
            }
            target.f_19802_ = 0;
            target.m_6469_(player.m_269291_().m_269075_(player), Math.max(2.0F, (float) moveAttack(player) * 0.6F));
            target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 40, 3));
            // Jump boost at level -6 makes the jump power negative: no jumping, for mobs (server) and players (client) alike.
            target.m_7292_(new MobEffectInstance(MobEffects.f_19603_, 30, -6, false, false));
            freeze(target, 6, new Vec3(0.0D, 0.25D, 0.0D));
            effects(target, ParticleTypes.f_123797_, 10, SoundEvents.f_12316_, 1.0F, 0.7F);
            shakeBoth(player, target, 0.6F);
            Component msg = Component.m_237113_("LEAF GALE - tripped!").m_130940_(ChatFormatting.GREEN);
            player.m_5661_(msg, true);
            if (target instanceof ServerPlayer p) {
                p.m_5661_(msg, true);
            }
        }
    }

    /** Opens a fresh pursuit on this target (after the chase's smack-back). */
    static void pursuitAfter(ServerPlayer player, LivingEntity target) {
        startPursuit(player, state(player), target, false);
    }

    private static void startPursuit(ServerPlayer player, State s, LivingEntity target, boolean lion) {
        s.pursuit = target;
        s.pursuitUntil = now(player) + (long) (PURSUIT_WINDOW * assist(player));
        s.pursuitLion = lion;
        // Tell the client the window is open, so any attack (not just one at empty air) is the pursuit.
        NinjaNet.chase(player, target.m_19879_(), PursuitChase.OPEN, (int) Math.min(250L, s.pursuitUntil - now(player)));
    }

    /** An attack at nothing right after launching someone: blink after them and keep going. */
    private static void pursue(ServerPlayer player, State s) {
        LivingEntity target = s.pursuit;
        if (target == null || now(player) > s.pursuitUntil || !target.m_6084_() || player.m_20270_(target) > PURSUIT_RANGE * assist(player)) {
            return;
        }
        s.pursuit = null;
        if (PursuitChase.busy(player) || player.m_5833_()) return;
        // A real chase (PursuitChase flies you after them; the finish depends on how they were sent).
        s.blinkReadyAt = now(player) + BLINK_COOLDOWN;
        PursuitChase.start(player, target);
        player.m_5661_(Component.m_237113_("PURSUIT!").m_130940_(ChatFormatting.GOLD), true);
    }

    /**
     * Teleports the player right next to the target, facing it: behind it (seen from the player) if wanted, else in front.
     * Falls back to the other side, or one block up, if that spot is inside a wall. Leaves a puff of smoke where you were.
     */
    static boolean appearBeside(ServerPlayer player, LivingEntity target, boolean behind) {
        return appearBeside(player, target, behind, true);
    }

    /**
     * Shisui's Body Flicker onto someone: right in front of them on your side, your camera and your speed untouched
     * (relative teleport: the position given is absolute on the server; the relative flags make the client keep its
     * look and motion).
     */
    static boolean flickerKeep(ServerPlayer player, LivingEntity target) {
        Vec3 from = player.m_20182_();
        Vec3 toward = flatDir(player, target);
        double gap = target.m_20205_() * 0.5D + 1.1D;
        Vec3 first = target.m_20182_().m_82549_(toward.m_82490_(-gap));
        Vec3 spot = null;
        for (Vec3 c : new Vec3[] {first, first.m_82520_(0.0D, 1.0D, 0.0D), target.m_20182_().m_82549_(toward.m_82490_(gap))}) {
            if (player.m_9236_().m_45756_(player, player.m_20191_().m_82383_(c.m_82546_(from)))) {
                spot = c;
                break;
            }
        }
        if (spot == null) {
            return false;
        }
        NinjaNet.flickerVanish(player);
        player.f_8906_.m_9780_(spot.f_82479_, spot.f_82480_, spot.f_82481_, player.m_146908_(), player.m_146909_(),
                java.util.EnumSet.allOf(net.minecraft.world.entity.RelativeMovement.class));
        player.m_183634_();
        TeleportWatch.note(player, "Shisui flicker onto " + target.m_7755_().getString(), from, player.m_20182_());
        NinjaNet.flickerAppear(player);
        return true;
    }

    /** flickerFx: the Body Flicker's smear and streaks (off for Flying Thunder God, which has its own yellow flash). */
    static boolean appearBeside(ServerPlayer player, LivingEntity target, boolean behind, boolean flickerFx) {
        Vec3 from = player.m_20182_();
        Vec3 toward = flatDir(player, target);
        double gap = target.m_20205_() * 0.5D + 0.9D;
        Vec3 first = target.m_20182_().m_82549_(toward.m_82490_(behind ? gap : -gap));
        Vec3 second = target.m_20182_().m_82549_(toward.m_82490_(behind ? -gap : gap));
        Vec3 spot = null;
        for (Vec3 c : new Vec3[] {first, first.m_82520_(0.0D, 1.0D, 0.0D), second, second.m_82520_(0.0D, 1.0D, 0.0D)}) {
            if (player.m_9236_().m_45756_(player, player.m_20191_().m_82383_(c.m_82546_(from)))) {
                spot = c;
                break;
            }
        }
        if (spot == null) {
            return false;
        }
        if (flickerFx) {
            NinjaNet.flickerVanish(player);
        } else {
            ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_123759_, from.f_82479_, from.f_82480_ + 1.0D, from.f_82481_,
                    6, 0.2D, 0.5D, 0.2D, 0.02D);
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-(target.m_20185_() - spot.f_82479_), target.m_20189_() - spot.f_82481_));
        player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, yaw, player.m_146909_());
        player.m_183634_();
        TeleportWatch.note(player, "appearBeside " + target.m_7755_().getString() + (behind ? " behind" : " front"), from, player.m_20182_());
        if (flickerFx) {
            // The teleport packet has moved us on the server already: the streaks go where we land.
            NinjaNet.flickerAppear(player);
        }
        return true;
    }

    /** Rising cut: when the cut lands, how long you rise, how high, reach of the cut. */
    private static final int RISE_CUT = 2;
    private static final int RISE_TOP = 10;
    private static final double RISE_HEIGHT = 3.0D;
    private static final double RISE_REACH = 4.5D;
    static final String RISE_CLIP = "ninjatools:kenjutsu_rising_cut";

    /**
     * Kenjutsu mid-combo jump + attack (user plan step 5, redone 2026-11-14): a two-handed rising cut (Bleach Awaken
     * overhead_slash played upward, left hand on the hilt: tools/two_hand.py). It catches whoever is in front at their
     * height, you both rise about RISE_HEIGHT (your client flies you: HeavenlyClient MOVE; they're carried just in front),
     * and at the top they get a small pop up and the launcher follow-ups open (air combo, Lion, aerial jutsu, pursuit).
     * A miss is only a small hop.
     */
    private static void swordRise(ServerPlayer player, State s) {
        long now = now(player);
        if (now < s.hurricaneReadyAt || !player.m_6084_() || s.riseStart >= 0L || LeafKicks.busy(player)) {
            return;
        }
        s.hurricaneReadyAt = now + HURRICANE_COOLDOWN;
        s.noFallUntil = now + 60L;
        s.riseStart = now;
        s.riseOrigin = player.m_20182_();
        s.riseDir = flatLook(player);
        s.riseTargets.clear();
        s.combo = 0;
        s.pendingTick = -1L;
        animate(player, RISE_CLIP, 1.0F);
        sound(player, Kenjutsu.SWING[3], 1.0F, 1.1F);
        player.m_5661_(Component.m_237113_("RISING CUT!").m_130940_(ChatFormatting.GOLD), true);
        Kenjutsu.LOG.info("{} rising cut", player.m_7755_().getString());
    }

    private static void tickSwordRise(ServerPlayer player, State s) {
        if (s.riseStart < 0L) {
            return;
        }
        long t = now(player) - s.riseStart;
        if (!player.m_6084_() || t > RISE_TOP) {
            s.riseStart = -1000L;
            s.riseTargets.clear();
            return;
        }
        Vec3 top = s.riseOrigin.m_82549_(s.riseDir.m_82490_(0.6D)).m_82520_(0.0D, RISE_HEIGHT, 0.0D);
        boolean missed = t > RISE_CUT && s.riseTargets.isEmpty();
        if (!missed && t < RISE_TOP) {
            NinjaNet.heavenlySelf(player, HeavenlyClient.MOVE, top.f_82479_, top.f_82480_, top.f_82481_, 0.45F);
        }
        if (t == RISE_CUT) {
            ServerLevel level = (ServerLevel) player.m_9236_();
            float damage = moveAttack(player) * 0.9F;
            for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(RISE_REACH + 1.0D))) {
                if (e == player || !e.m_6084_() || e.m_7307_(player) || e.m_5833_()) {
                    continue;
                }
                Vec3 to = e.m_20182_().m_82546_(player.m_20182_());
                Vec3 toFlat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
                double dist = toFlat.m_82553_();
                if (dist > RISE_REACH + e.m_20205_() * 0.5D || Math.abs(to.f_82480_) > 3.0D
                        || dist > 0.8D && toFlat.m_82541_().m_82526_(s.riseDir) < 0.2D) {
                    continue;
                }
                e.f_19802_ = 0;
                if (!e.m_6469_(player.m_269291_().m_269075_(player), damage)) {
                    continue;
                }
                unfreeze(e);
                s.riseTargets.add(e);
                hitFx(level, ClashClient.HIT_MED, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.6D, e.m_20189_());
                level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.6D, e.m_20189_(), 10,
                        0.2D, 0.35D, 0.2D, 0.35D);
                sound(e, Kenjutsu.SLASH_HIT, 1.0F, 1.0F);
                sound(e, Kenjutsu.STRIKE_CUT, 0.9F, 1.05F);
            }
            Kenjutsu.LOG.info("{} rising cut caught {}", player.m_7755_().getString(), s.riseTargets.size());
            if (s.riseTargets.isEmpty()) {
                // A miss: only the hop you jumped, no flight.
                NinjaNet.heavenlySelf(player, HeavenlyClient.STOP, 0.0D, 0.0D, 0.0D, 0.0F);
                return;
            }
            shakeBoth(player, s.riseTargets.get(0), 0.45F);
        }
        if (t > RISE_CUT && t < RISE_TOP) {
            // Carried up just in front of you as you rise.
            Vec3 hold = player.m_20182_().m_82549_(s.riseDir.m_82490_(1.4D)).m_82520_(0.0D, 0.3D, 0.0D);
            for (LivingEntity e : s.riseTargets) {
                if (!e.m_6084_()) {
                    continue;
                }
                Vec3 v = hold.m_82546_(e.m_20182_()).m_82490_(0.6D);
                if (v.m_82553_() > 1.2D) {
                    v = v.m_82541_().m_82490_(1.2D);
                }
                e.m_20256_(v);
                e.f_19864_ = true;
                e.f_19789_ = 0.0F;
            }
        }
        if (t == RISE_TOP && !s.riseTargets.isEmpty()) {
            NinjaNet.heavenlySelf(player, HeavenlyClient.STOP, 0.0D, 0.0D, 0.0D, 0.0F);
            player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 12, 0, false, false));
            for (LivingEntity e : s.riseTargets) {
                if (!e.m_6084_()) {
                    continue;
                }
                e.m_20256_(new Vec3(s.riseDir.f_82479_ * 0.15D, 0.75D, s.riseDir.f_82481_ * 0.15D));
                e.f_19864_ = true;
                e.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
                assistLaunched(player, e);
            }
            Kenjutsu.LOG.info("{} rising cut pop: {}", player.m_7755_().getString(), s.riseTargets.size());
        }
    }

    /** Sword flurry: (tick, clip) to play and the ticks its slashes land; the cross cut's two strokes; when it ends. */
    private static final int[][] FLURRY_CLIPS = {{0, 1}, {3, 2}, {8, 1}, {11, 2}, {16, 1}, {19, 2}, {24, 1}, {27, 2}};
    private static final int[] FLURRY_HITS = {1, 7, 9, 15, 17, 23, 25, 31};
    private static final int FLURRY_CROSS = 32;
    private static final int[] FLURRY_CROSS_HITS = {35, 41};
    private static final int FLURRY_END = 48;
    /** Heavy cleave: wind-up held this long, then ryodan at CLEAVE_RATE; its cut lands at CLEAVE_HIT; ends at CLEAVE_END. */
    private static final int CLEAVE_WINDUP = 10;
    private static final float CLEAVE_RATE = 0.8F;
    private static final int CLEAVE_HIT = 21;
    private static final int CLEAVE_END = 30;
    private static final double CLEAVE_REACH = 5.0D;
    /** Cosine of half the cleave's arc (about 60 degrees each side). */
    private static final double CLEAVE_ARC = 0.5D;

    /**
     * Kenjutsu barrage (user plan step 4, picks 2026-11-14 "h2 + B"): normal swords do BleachCraft's sakanade slashes,
     * alternating fast (8 cuts, everyone in the arc held in front of you), then Bleach Awaken's jujiso cross cut
     * (two strokes, the second throws them); heavy swords (Kenjutsu.heavy) do one ryodan cleave: the sword raised for
     * a moment, then a huge chop through a wide arc that breaks guard and sends them flying.
     */
    private static void startSwordBarrage(ServerPlayer player, State s, boolean heavy) {
        s.swordBarrageStart = now(player);
        s.swordBarrageHeavy = heavy;
        s.swordBarrageHits.clear();
        s.combo = 0;
        s.pendingTick = -1L;
        if (heavy) {
            holdPose(player, "ninjatools:blade_ryodan_charge");
            player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, CLEAVE_HIT, 3, false, false));
            player.m_5661_(Component.m_237113_("GREAT CLEAVE!").m_130940_(ChatFormatting.GOLD), true);
        } else {
            player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, FLURRY_END, 1, false, false));
            player.m_5661_(Component.m_237113_("SWORD FLURRY!").m_130940_(ChatFormatting.GOLD), true);
        }
        Kenjutsu.LOG.info("{} sword barrage: {}", player.m_7755_().getString(), heavy ? "heavy cleave" : "flurry");
    }

    private static void tickSwordBarrage(ServerPlayer player, State s) {
        if (s.swordBarrageStart < 0L) {
            return;
        }
        long t = now(player) - s.swordBarrageStart;
        if (!player.m_6084_() || !enabled.get() || !Kenjutsu.holding(player) || t > (s.swordBarrageHeavy ? CLEAVE_END : FLURRY_END)) {
            s.swordBarrageStart = -1000L;
            s.swordBarrageHits.clear();
            return;
        }
        if (s.swordBarrageHeavy) {
            if (t == CLEAVE_WINDUP) {
                animate(player, "ninjatools:kenjutsu_ryodan", CLEAVE_RATE);
            }
            if (t == CLEAVE_HIT) {
                cleaveHit(player, s);
            }
            return;
        }
        for (int[] c : FLURRY_CLIPS) {
            if (t == c[0]) {
                animate(player, "ninjatools:kenjutsu_sakanade_" + c[1], 1.0F);
            }
        }
        if (t == FLURRY_CROSS) {
            animate(player, "ninjatools:kenjutsu_jujiso", 1.0F);
        }
        Vec3 flat = flatLook(player);
        // Push forward a little and keep everyone already cut right in front of you.
        if (t < FLURRY_CROSS_HITS[1] && player.m_20096_()) {
            player.m_20334_(flat.f_82479_ * 0.12D, player.m_20184_().f_82480_, flat.f_82481_ * 0.12D);
            player.f_19864_ = true;
        }
        for (int h : FLURRY_HITS) {
            if (t == h) {
                flurryCut(player, s, flat, 0.5F, false);
            }
        }
        if (t == FLURRY_CROSS_HITS[0]) {
            flurryCut(player, s, flat, 0.9F, false);
        } else if (t == FLURRY_CROSS_HITS[1]) {
            flurryCut(player, s, flat, 1.2F, true);
        }
    }

    /** One flurry cut: everyone in the sword's arc in front (Kenjutsu reach), held there; the last one throws them. */
    private static void flurryCut(ServerPlayer player, State s, Vec3 flat, float mult, boolean last) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        sound(player, last ? Kenjutsu.SWING[2] : Kenjutsu.SAKANADE, 0.9F, 0.95F + level.f_46441_.m_188501_() * 0.1F);
        float damage = Math.max(1.0F, moveAttack(player) * mult);
        int cut = 0;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(4.5D))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player) || e.m_5833_()) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82546_(player.m_20182_());
            Vec3 toFlat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            double dist = toFlat.m_82553_();
            if (dist > 4.5D + e.m_20205_() * 0.5D || Math.abs(to.f_82480_) > 2.5D || dist > 0.5D && toFlat.m_82541_().m_82526_(flat) < 0.35D) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            s.swordBarrageHits.add(e);
            cut++;
            level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.6D, e.m_20189_(), 5,
                    0.2D, 0.3D, 0.2D, 0.3D);
            sound(e, Kenjutsu.SLASH_HIT, last ? 1.0F : 0.6F, 1.0F);
            if (last) {
                sound(e, Kenjutsu.STRIKE_CUT, 0.9F, 1.0F);
            }
            if (last) {
                Vec3 dir = flatDir(player, e);
                freeze(e, 4, new Vec3(dir.f_82479_ * 1.3D, 0.4D, dir.f_82481_ * 1.3D));
                trackLaunch(player, e);
            } else {
                // Held right in front of you (2 blocks ahead), so the next cut reaches them too.
                Vec3 spot = player.m_20182_().m_82549_(flat.m_82490_(2.0D));
                Vec3 pull = new Vec3(spot.f_82479_ - e.m_20185_(), 0.0D, spot.f_82481_ - e.m_20189_()).m_82490_(0.35D);
                freeze(e, 4, pull);
            }
        }
        if (last && cut > 0) {
            shakeBoth(player, player, 0.6F);
        }
    }

    /** The heavy cleave's chop: a wide arc in front, guard break, big launch. */
    private static void cleaveHit(ServerPlayer player, State s) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        sound(player, Kenjutsu.GREATSWORD, 1.0F, 0.9F);
        Vec3 flat = flatLook(player);
        float damage = moveAttack(player) * 3.0F;
        LivingEntity main = null;
        int cut = 0;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(CLEAVE_REACH + 1.0D))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player) || e.m_5833_()) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82546_(player.m_20182_());
            Vec3 toFlat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            double dist = toFlat.m_82553_();
            if (dist > CLEAVE_REACH + e.m_20205_() * 0.5D || Math.abs(to.f_82480_) > 3.0D
                    || dist > 0.5D && toFlat.m_82541_().m_82526_(flat) < CLEAVE_ARC) {
                continue;
            }
            Vec3 dir = flatDir(player, e);
            e.f_19802_ = 0;
            s.breaking = true;
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            s.breaking = false;
            freeze(e, 6, new Vec3(dir.f_82479_ * 1.6D, 0.5D, dir.f_82481_ * 1.6D));
            trackLaunch(player, e);
            level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.6D, e.m_20189_(), 12,
                    0.3D, 0.4D, 0.3D, 0.4D);
            sound(e, Kenjutsu.SLASH_HIT, 1.0F, 0.9F);
            if (main == null || e.m_20280_(player) < main.m_20280_(player)) {
                main = e;
            }
            cut++;
        }
        ring(player, ParticleTypes.f_123796_, 0.5D);
        Kenjutsu.LOG.info("{} heavy cleave landed on {}", player.m_7755_().getString(), cut);
        if (main == null) {
            whiff(player, s);
            return;
        }
        sound(main, Kenjutsu.SLASH_HEAVY, 1.0F, 0.85F);
        sound(main, Kenjutsu.STRIKE_CUT, 1.0F, 0.85F);
        shakeBoth(player, main, 1.4F);
    }

    /** Flash cut: dash length (blocks, + per charge), flight speed (blocks/tick), path width, delay before the cut lands. */
    private static final double FLASH_DISTANCE = 6.0D;
    private static final double FLASH_DISTANCE_PER_CHARGE = 2.0D;
    private static final double FLASH_SPEED = 2.0D;
    private static final double FLASH_WIDTH = 1.3D;
    private static final long FLASH_DELAY = 7L;

    /**
     * Kenjutsu sprint heavy (user plan 2026-11-14, step 3): the flash cut. You dash 6-8 blocks straight ahead (stopping at
     * walls; your client flies you: HeavenlyClient MOVE), in Bleach Awaken's flash_cut iai stance, drawing the cut as you
     * arrive; everyone you passed through is cut FLASH_DELAY ticks later, behind you (tickFlashCut).
     */
    private static void flashCut(ServerPlayer player, State s, float charge) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 dir = flatLook(player);
        double want = FLASH_DISTANCE + FLASH_DISTANCE_PER_CHARGE * charge;
        Vec3 start = player.m_20182_();
        double got = 0.0D;
        for (double d = 0.25D; d <= want + 1.0E-6D; d += 0.25D) {
            if (!level.m_45756_(player, player.m_20191_().m_82383_(dir.m_82490_(d)))) {
                break;
            }
            got = d;
        }
        Vec3 end = start.m_82549_(dir.m_82490_(got));
        animate(player, "ninjatools:kenjutsu_flash_cut", 1.0F);
        sound(player, Kenjutsu.SLASH_DASH, 1.0F, 1.0F);
        NinjaNet.heavenlySelf(player, HeavenlyClient.MOVE, end.f_82479_, end.f_82480_, end.f_82481_, (float) FLASH_SPEED);
        Vec3 chest = new Vec3(0.0D, player.m_20206_() * 0.55D, 0.0D);
        NinjaNet.airSlice(level, AirSliceClient.WHITE_LINE, start.m_82549_(chest), end.m_82549_(chest), 5);
        s.flashTargets.clear();
        Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82369_(dir.m_82490_(got)).m_82400_(FLASH_WIDTH + 1.0D))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player) || e.m_5833_()) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82546_(start);
            double along = to.f_82479_ * dir.f_82479_ + to.f_82481_ * dir.f_82481_;
            double across = Math.abs(to.f_82479_ * side.f_82479_ + to.f_82481_ * side.f_82481_);
            if (along < -0.3D || along > got + 1.0D + e.m_20205_() * 0.5D || across > FLASH_WIDTH + e.m_20205_() * 0.5D
                    || Math.abs(to.f_82480_) > 2.5D) {
                continue;
            }
            s.flashTargets.add(e);
        }
        s.flashAt = now(player) + FLASH_DELAY;
        s.flashCharge = charge;
        s.combo = 0;
        s.pendingTick = -1L;
        s.lastBigHit = now(player);
        Kenjutsu.LOG.info("{} flash cut, charge {}: dash {} of {} blocks, {} in the path", player.m_7755_().getString(),
                String.format("%.2f", charge), String.format("%.1f", got), String.format("%.1f", want), s.flashTargets.size());
        player.m_5661_(Component.m_237113_("Flash cut").m_130940_(ChatFormatting.GOLD), true);
        if (s.flashTargets.isEmpty()) {
            whiff(player, s);
        }
    }

    /** The flash cut lands on everyone you passed through, once you're past them. */
    private static void tickFlashCut(ServerPlayer player, State s) {
        if (s.flashAt < 0L || now(player) < s.flashAt) {
            return;
        }
        s.flashAt = -1000L;
        if (s.flashTargets.isEmpty()) {
            return;
        }
        float damage = moveAttack(player) * (1.6F + 1.4F * s.flashCharge);
        ServerLevel level = (ServerLevel) player.m_9236_();
        LivingEntity first = null;
        for (LivingEntity e : s.flashTargets) {
            if (!e.m_6084_() || e.m_9236_() != player.m_9236_()) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            // Staggered where they stand (a small hop), so you can turn and follow up.
            freeze(e, 6, new Vec3(0.0D, 0.25D, 0.0D));
            level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.6D, e.m_20189_(), 10,
                    0.25D, 0.35D, 0.25D, 0.35D);
            sound(e, Kenjutsu.SLASH_HIT, 1.0F, 1.0F);
            sound(e, Kenjutsu.STRIKE_CUT, 0.8F, 1.0F);
            if (first == null) {
                first = e;
            }
        }
        if (first != null) {
            shakeBoth(player, first, 0.5F + 0.6F * s.flashCharge);
            Kenjutsu.LOG.info("{} flash cut landed on {} ({} each)", player.m_7755_().getString(), s.flashTargets.size(),
                    String.format("%.1f", damage));
        }
        s.flashTargets.clear();
    }

    static final String SWORD_CHARGE_POSE = "ninjatools:blade_overhead_charge";
    /** Flash cut charge pose: flash_cut's iai stance at tick 8, upper body only (tools/ref/flash_cut_iai_hold.json). */
    static final String SWORD_IAI_POSE = "ninjatools:blade_iai_charge";

    private static void stopSwordCharge(ServerPlayer player) {
        stopPose(player, SWORD_CHARGE_POSE);
        stopPose(player, SWORD_IAI_POSE);
    }
    /** Sword heavy: reach of the chop, and how much further a full charge cuts in a straight line; its width. */
    private static final double SWORD_HEAVY_REACH = 4.5D;
    private static final double SWORD_HEAVY_FULL_EXTRA = 3.5D;
    private static final double SWORD_HEAVY_WIDTH = 1.2D;

    /**
     * Kenjutsu heavy (user plan 2026-11-14, step 2): an overhead chop (Bleach Awaken overhead_slash, charged with the
     * sword raised). Cuts everyone in a narrow line in front (SWORD_HEAVY_REACH, a full charge SWORD_HEAVY_FULL_EXTRA
     * further, shown by a thin white line), breaks guard like the heavy punch, knocks them back less far than a
     * punch (the sword keeps its range). The nearest takes the full hit, the others 70%. A miss leaves you open.
     */
    private static void swordHeavy(ServerPlayer player, State s, float charge) {
        animate(player, "ninjatools:kenjutsu_overhead_slash", 1.0F);
        sound(player, Kenjutsu.heavy(player) ? Kenjutsu.GREATSWORD : Kenjutsu.SWING[3], 1.0F, 0.95F);
        boolean full = charge >= 1.0F;
        double reach = SWORD_HEAVY_REACH + (full ? SWORD_HEAVY_FULL_EXTRA : 0.0D);
        Vec3 flat = flatLook(player);
        Vec3 side = new Vec3(-flat.f_82481_, 0.0D, flat.f_82479_);
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (full) {
            Vec3 a = player.m_20182_().m_82520_(0.0D, player.m_20206_() * 0.6D, 0.0D).m_82549_(flat.m_82490_(0.8D));
            NinjaNet.airSlice(level, AirSliceClient.WHITE_LINE, a, a.m_82549_(flat.m_82490_(reach - 0.8D)), 4);
        }
        java.util.List<LivingEntity> cut = new java.util.ArrayList<>();
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(reach + 1.0D))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player) || e.m_5833_()) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82546_(player.m_20182_());
            double along = to.f_82479_ * flat.f_82479_ + to.f_82481_ * flat.f_82481_;
            double across = Math.abs(to.f_82479_ * side.f_82479_ + to.f_82481_ * side.f_82481_);
            if (along < -0.3D || along > reach + e.m_20205_() * 0.5D || across > SWORD_HEAVY_WIDTH + e.m_20205_() * 0.5D
                    || Math.abs(to.f_82480_) > 2.5D) {
                continue;
            }
            cut.add(e);
        }
        cut.sort(java.util.Comparator.comparingDouble(e -> e.m_20280_(player)));
        Kenjutsu.LOG.info("{} sword heavy, charge {}: reach {}, {} cut", player.m_7755_().getString(),
                String.format("%.2f", charge), String.format("%.1f", reach), cut.size());
        if (cut.isEmpty()) {
            effects(player, ParticleTypes.f_123796_, 6, SoundEvents.f_12317_, 1.0F, 0.7F);
            whiff(player, s);
            player.m_5661_(Component.m_237113_(full ? "Full power chop - missed" : "Overhead chop - missed").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        s.combo = 0;
        s.pendingTick = -1L;
        float damage = moveAttack(player) * (2.0F + 2.0F * charge);
        double power = 0.5D + 0.7D * charge;
        double lift = 0.25D + 0.2D * charge;
        LivingEntity main = cut.get(0);
        for (LivingEntity e : cut) {
            Vec3 dir = flatDir(player, e);
            e.f_19802_ = 0;
            s.breaking = true;
            e.m_6469_(player.m_269291_().m_269075_(player), e == main ? damage : damage * 0.7F);
            s.breaking = false;
            freeze(e, 3 + (int) (3 * charge), new Vec3(dir.f_82479_ * power, lift, dir.f_82481_ * power));
            level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.6D, e.m_20189_(), 8,
                    0.2D, 0.3D, 0.2D, 0.3D);
            sound(e, Kenjutsu.SLASH_HIT, 1.0F, 0.75F);
        }
        startPursuit(player, s, main, false);
        trackLaunch(player, main);
        sound(main, Kenjutsu.SLASH_HEAVY, 1.0F, 1.0F);
        sound(main, Kenjutsu.STRIKE_CUT, 0.9F, 0.9F);
        shakeBoth(player, main, 0.6F + 0.8F * charge);
        player.m_5661_(Component.m_237113_(full ? "FULL POWER CHOP!" : "Overhead chop").m_130940_(ChatFormatting.GOLD), true);
    }

    /**
     * Crumple Blow (4.306.0, Taijutsu tree, off by default): a short hook into the stomach. No launch: they slide back a
     * little, fold and drop to one knee, stunned 20-36 ticks (by charge). The next direct hit on them does +25%
     * ("CRUMPLE HIT!") and frees them; it doesn't stack with Counter/Punish. Only crumples on a hit that went through
     * (a parry, perfect guard, dodge or Flow cancels it). Logged as "[ninjatools/crumple]".
     */
    private static void crumpleBlow(ServerPlayer player, State s, float charge) {
        LivingEntity target = findTarget(player, 4.0D);
        if (target == null) {
            effects(player, ParticleTypes.f_123796_, 6, SoundEvents.f_12317_, 1.0F, 0.7F);
            whiff(player, s);
            return;
        }
        if (tryKickClash(player, target, charge)) {
            return;
        }
        s.combo = 0;
        s.pendingTick = -1L;
        animate(player, "ninjatools:crumple_blow", 1.0F);
        float damage = moveAttack(player) * (1.5F + 1.5F * charge);
        s.breaking = true;
        boolean hit = target.m_6469_(player.m_269291_().m_269075_(player), damage);
        s.breaking = false;
        // m_6469_ is still true when the hit put them down (KO) or into Flow (damage zeroed inside it): no crumple then.
        if (!hit || !target.m_6084_() || KO.downed(target) || inFlow(target)) {
            CRUMPLE_LOG.info("{} Crumple blow on {}: no crumple ({})", player.m_7755_().getString(), target.m_7755_().getString(),
                    !hit ? "the hit didn't go through" : !target.m_6084_() ? "dead" : KO.downed(target) ? "knocked down" : "Flow");
            return;
        }
        // No launch: drop the momentum push and any hit-stop hold, this move moves them itself.
        PUSHES.removeIf(p -> p.entity() == target);
        unfreeze(target);
        int ticks = CRUMPLE_TICKS + Math.round(CRUMPLE_EXTRA * charge);
        Vec3 dir = flatDir(player, target);
        CRUMPLES.put(target, new Crumple(now(target) + ticks, now(target), dir));
        Hitstun.stun(target, ticks);
        target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, ticks, 6, false, false));
        target.m_20334_(dir.f_82479_ * CRUMPLE_PUSH, Math.min(target.m_20184_().f_82480_, 0.0D), dir.f_82481_ * CRUMPLE_PUSH);
        target.f_19864_ = true;
        animate(target, "ninjatools:crumple", 1.0F);
        HitSounds.heavy(target, charge);
        ((ServerLevel) target.m_9236_()).m_8767_(ParticleTypes.f_123766_, target.m_20185_(), target.m_20186_() + target.m_20206_() * 0.45D,
                target.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
        ring(target, ParticleTypes.f_123796_, 0.15D);
        shakeBoth(player, target, 0.5F + 0.5F * charge);
        player.m_5661_(Component.m_237113_(charge >= 1.0F ? "FULL POWER CRUMPLE BLOW!" : "Crumple blow").m_130940_(ChatFormatting.GOLD), true);
        CRUMPLE_LOG.info("{} Crumple blow on {}: {} dmg, crumpled for {} ticks", player.m_7755_().getString(), target.m_7755_().getString(),
                String.format("%.1f", damage), ticks);
    }

    /** A direct hit on someone crumpled: +25%, "CRUMPLE HIT!", they're free. True when it used the crumple. */
    private static boolean crumpleHit(ServerPlayer attacker, LivingEntity target, LivingHurtEvent event) {
        Crumple c = CRUMPLES.get(target);
        if (c == null || now(target) >= c.until() || now(target) == c.start()) {
            return false;
        }
        CRUMPLES.remove(target);
        endCrumple(target, true);
        event.setAmount(event.getAmount() * CRUMPLE_HIT_DAMAGE);
        hitText(attacker, target, Component.m_237113_("CRUMPLE HIT!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD));
        HitSounds.crack(target);
        CRUMPLE_LOG.info("{} crumple hit on {} ({} ticks left)", attacker.m_7755_().getString(), target.m_7755_().getString(),
                c.until() - now(target));
        return true;
    }

    /** Lets them get up: the clip, our slowness and (when hit again) the stun go. */
    private static void endCrumple(LivingEntity t, boolean hitAgain) {
        try {
            // Only our clip: an escape (a red parry) may already be playing its own.
            if (CustomAnimations.isPlaying(t, "ninjatools:crumple")) {
                CustomAnimations.stopAnimation(t);
            }
        } catch (Throwable ignored) {
            // ShinobiCraft's animation code changed: the clip just runs out.
        }
        MobEffectInstance slow = t.m_21124_(MobEffects.f_19597_);
        if (slow != null && slow.m_19564_() == 6) {
            t.m_21195_(MobEffects.f_19597_);
        }
        if (hitAgain) {
            Hitstun.clear(t);
        }
    }

    /** Crumpled: slide back for CRUMPLE_SLIDE ticks, then held in place (falling still works) until it ends. */
    private static void tickCrumples() {
        if (CRUMPLES.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<LivingEntity, Crumple>> it = CRUMPLES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, Crumple> e = it.next();
            LivingEntity t = e.getKey();
            Crumple c = e.getValue();
            long now = now(t);
            if (!t.m_6084_() || t.m_213877_() || KO.downed(t)) {
                // Gone or knocked down: just forget it (stopping the clip would also stop the downed pose).
                it.remove();
                continue;
            }
            // Over, or they got out (Combo Breaker, a red parry or a Flow dodge clear the stun).
            if (now >= c.until() || inFlow(t) || !Hitstun.stunned(t)) {
                it.remove();
                endCrumple(t, false);
                CRUMPLE_LOG.info("{} got up{}", t.m_7755_().getString(), now >= c.until() ? "" : " early (escaped)");
                continue;
            }
            if (now - c.start() >= CRUMPLE_SLIDE) {
                t.m_20334_(0.0D, Math.min(t.m_20184_().f_82480_, 0.0D), 0.0D);
                t.f_19864_ = true;
            }
        }
    }

    private static void heavyPunch(ServerPlayer player, State s, float charge) {
        s.lastBigHit = now(player);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        // A heavy is a big lunging straight punch, not the combo's hook.
        animate(player, "ninjatools:rasengan_thrust", 1.0F);
        scSound(player, "throwpunch", SoundEvents.f_12317_, 0.8F, 1.0F);
        // Sharingan Copy Wheel: this heavy is the move you copied (kept if there's no one to use it on).
        int copied = s.copiedMove != 0 && now(player) <= s.copiedUntil && Kits.sharingan(player) ? s.copiedMove : 0;
        if (copied != 0 && copied != COPY_GIANT_FIST && useCopy(player, s, copied, charge)) {
            return;
        }
        // Wood Sage Mode, aimed at the ground: a wooden pillar bursts up there (under whoever stands near it).
        if (Kits.woodSage(player) && player.m_146909_() > 30.0F
                && player.m_19907_(PILLAR_RANGE, 1.0F, false) instanceof BlockHitResult ground && ground.m_6662_() == HitResult.Type.BLOCK) {
            woodPillar(player, ground.m_82425_(), charge);
            return;
        }
        // Full power, aimed at the ground at your feet: split the earth instead.
        if (charge >= 1.0F && player.m_146909_() > 45.0F && player.m_20096_() && Taijutsu.on(player, Taijutsu.EARTH_SPLIT)) {
            Vec3 look = player.m_20154_();
            Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
            s.crackDir = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
            s.crackOrigin = player.m_20182_();
            s.crackStart = now(player);
            s.crackHits.clear();
            sound(player, SoundEvents.f_11913_, 1.0F, 0.5F);
            shakeBoth(player, player, 1.2F);
            player.m_5661_(Component.m_237113_("EARTH-SPLITTING PUNCH!").m_130940_(ChatFormatting.RED), true);
            return;
        }
        // Lightning Chakra Mode: every heavy is a Lariat; Sage Mode: a full one is a Giant Fist that reaches far.
        // During a Frog Leap: the Frog Stomp, no target needed.
        if (s.frogLeap && !player.m_20096_() && Kits.toadSage(player)) {
            s.frogLeap = false;
            s.stompStart = now(player);
            s.stompCharge = charge;
            s.noFallUntil = now(player) + 60L;
            animate(player, "spinning_back_kick", 1.0F);
            sound(player, SoundEvents.f_12317_, 1.0F, 0.5F);
            player.m_5661_(Component.m_237113_("FROG STOMP!").m_130944_(ChatFormatting.GREEN, ChatFormatting.BOLD), true);
            return;
        }
        // In the air in Lightning Chakra Mode it's the Guillotine Drop instead.
        boolean copyGiant = copied == COPY_GIANT_FIST;
        boolean lightning = !copyGiant && Kits.lightningMode(player);
        boolean guillotine = lightning && !player.m_20096_();
        boolean lariat = lightning && !guillotine;
        boolean giant = copyGiant || !lightning && charge >= 1.0F && Kits.sage(player);
        // Kenjutsu sprinting on the ground: the flash cut (instead of Leaf Rising Wind).
        if (Kenjutsu.holding(player) && !lightning && !giant && player.m_20096_() && !player.m_6144_() && player.m_20142_()) {
            stopSwordCharge(player);
            flashCut(player, s, charge);
            return;
        }
        // Kenjutsu on the ground (not sneaking/sprinting: those stay the sky launcher and Leaf Rising Wind): the overhead chop.
        if (Kenjutsu.holding(player) && !lightning && !giant && player.m_20096_() && !player.m_6144_() && !player.m_20142_()) {
            swordHeavy(player, s, charge);
            return;
        }
        stopSwordCharge(player);
        // Taijutsu tab: Sky Launcher / Leaf Rising Wind off = a normal heavy punch; the heavy punch off = nothing.
        boolean skyOn = (!player.m_20096_() || player.m_6144_()) && Taijutsu.on(player, Taijutsu.SKY);
        boolean risingOn = !skyOn && player.m_20096_() && !player.m_6144_() && player.m_20142_() && Taijutsu.on(player, Taijutsu.RISING_WIND);
        // Crumple Blow (Taijutsu tree; takes the heavy punch's input, so only one of them is on): on the ground only.
        if (!lightning && !giant && !skyOn && !risingOn && player.m_20096_() && Taijutsu.on(player, Taijutsu.CRUMPLE)) {
            crumpleBlow(player, s, charge);
            return;
        }
        if (!lightning && !giant && !skyOn && !risingOn && !Taijutsu.on(player, Taijutsu.HEAVY)) {
            return;
        }
        LivingEntity target = findTarget(player, guillotine ? GUILLOTINE_REACH : lariat ? LARIAT_REACH : giant ? GIANT_FIST_REACH : 4.0D);
        if (target == null) {
            effects(player, ParticleTypes.f_123796_, 6, SoundEvents.f_12317_, 1.0F, 0.7F);
            whiff(player, s);
            return;
        }
        if (tryKickClash(player, target, charge)) {
            return;
        }
        s.combo = 0;
        s.pendingTick = -1L;
        if (copyGiant) {
            s.copiedMove = 0;
            copyUsed(player, COPY_GIANT_FIST);
        }
        if (guillotine) {
            guillotineDrop(player, s, target, charge);
            return;
        }
        if (lariat) {
            lariat(player, s, target, charge);
            return;
        }
        Vec3 dir = flatDir(player, target);
        float damage = (float) moveAttack(player) * (2.0F + 2.0F * charge);
        // Baryon Mode: a full heavy is a Rasengan strike, harder and further.
        boolean rasengan = charge >= 1.0F && Baryon.naruto(player);
        if (rasengan) {
            damage *= BARYON_RASENGAN;
            Baryon.formRasengan(player, 6);
            animate(player, "ninjatools:rasengan_thrust", 1.0F);
            Baryon.rasenganHit(player, target);
        }
        s.breaking = true;
        target.m_6469_(player.m_269291_().m_269075_(player), damage);
        s.breaking = false;
        // Released mid-jump or while sneaking it's a sky launcher: straight up instead of far away.
        boolean sky = skyOn;
        // Released while sprinting it's Leaf Rising Wind: a kick straight up, as high at any charge.
        boolean rising = risingOn;
        startPursuit(player, s, target, sky || rising);
        trackLaunch(player, target);
        SixPaths.launchBall(player, target);
        double power = (sky || rising ? 0.15D : 1.0D + 2.0D * charge) * (rasengan ? BARYON_RASENGAN : 1.0D);
        double lift = rising ? 1.4D : sky ? 1.0D + 0.9D * charge : 0.5D + 0.6D * charge;
        if (rising) {
            animate(player, "ninjatools:rising_kick", 1.0F);
        } else if (sky) {
            animate(player, "ninjatools:ult_uppercut", 1.0F);
        }
        if (sky || rising) {
            target.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
        }
        freeze(target, 3 + (int) (3 * charge), new Vec3(dir.f_82479_ * power, lift, dir.f_82481_ * power));
        effects(target, ParticleTypes.f_123813_, 1 + (int) (2 * charge), SoundEvents.f_12314_, 1.0F, 0.7F);
        sound(target, SoundEvents.f_215778_, 1.0F, 0.9F - 0.3F * charge);
        HitSounds.heavy(target, charge);
        if (charge >= 1.0F) {
            HitSounds.crack(target);
        }
        if (charge >= 0.7F) {
            ((ServerLevel) target.m_9236_()).m_8767_(ParticleTypes.f_235902_, target.m_20185_(),
                    target.m_20186_() + target.m_20206_() * 0.5D, target.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
            sound(target, SoundEvents.f_11913_, 0.6F, 1.2F);
        }
        ring(target, ParticleTypes.f_123796_, 0.3D + 0.3D * charge);
        shakeBoth(player, target, 0.8F + 1.2F * charge);
        if (giant) {
            // Natural energy carries the punch: a wave of force from your fist to them, and a shockwave there.
            ServerLevel level = (ServerLevel) player.m_9236_();
            Vec3 from = player.m_146892_();
            Vec3 to = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
            for (int i = 1; i <= 12; i++) {
                Vec3 p = from.m_82549_(to.m_82546_(from).m_82490_(i / 12.0D));
                level.m_8767_(ParticleTypes.f_123796_, p.f_82479_, p.f_82480_, p.f_82481_, 3, 0.25D, 0.25D, 0.25D, 0.02D);
            }
            shockwave(player, target, 3.5D, damage * 0.3F);
            sharinganCopy(target, COPY_GIANT_FIST);
        }
        String name = giant ? (Kits.toadSage(player) ? "FROG KATA: GIANT FIST!" : "SAGE ART: GIANT FIST!") : rising ? "LEAF RISING WIND!" : sky ? (charge >= 1.0F ? "FULL POWER SKY LAUNCHER!" : "Sky launcher") : (charge >= 1.0F ? "FULL POWER PUNCH!" : "Heavy punch");
        player.m_5661_(Component.m_237113_(name).m_130940_(ChatFormatting.GOLD), true);
    }

    /**
     * Air Chase: your chakra dash catches someone you just air-threw, mid-flight. Everything stops for a beat (slow-mo,
     * flash), your knees come up over them, then you stomp them straight down into a crater.
     */
    private static void airChase(ServerPlayer player, State s, LivingEntity target) {
        s.thrown = null;
        // The catch ends the dash: no ordinary dash strike on top (its side kick would replace the stomp).
        s.dashHits.add(target);
        s.dashUntil = now(player) - 1L;
        s.chaseDash = false;
        s.chase = target;
        s.chaseStart = now(player);
        animate(player, "ninjatools:stomp", 1.0F);
        holdPose(target, "ninjatools:gut_punched");
        freeze(player, AIR_CHASE_STOP, null);
        freeze(target, AIR_CHASE_STOP, null);
        NinjaNet.slowMo(player, AIR_CHASE_STOP);
        NinjaNet.slowMo(target instanceof ServerPlayer tp ? tp : null, AIR_CHASE_STOP);
        ServerLevel level = (ServerLevel) target.m_9236_();
        hitFx(level, ClashClient.HIT_HEAVY, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_());
        effects(target, ParticleTypes.f_123797_, 20, PUNCH_HEAVY, 1.0F, 0.9F);
        shakeBoth(player, target, 0.8F);
        Component msg = Component.m_237113_("AIR CHASE!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        player.m_5661_(msg, true);
        if (target instanceof ServerPlayer tp) {
            tp.m_5661_(msg, true);
        }
    }

    /** The stomp lands once the slow beat is over: they go straight down into a crater, you pop up. */
    private static void tickChase(ServerPlayer player, State s) {
        LivingEntity target = s.chase;
        if (!target.m_6084_() || now(player) - s.chaseStart < AIR_CHASE_STOP) {
            if (!target.m_6084_()) {
                s.chase = null;
            }
            return;
        }
        s.chase = null;
        try {
            CustomAnimations.stopAnimation(target);
        } catch (Throwable ignored) {
        }
        float damage = Math.max(6.0F, (float) moveAttack(player) * 1.8F);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), damage * 0.4F);
        freeze(target, 1, new Vec3(0.0D, -3.2D, 0.0D));
        spike(player, target, damage, 4.5D);
        player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0, false, false));
        freeze(player, 1, new Vec3(0.0D, 0.5D, 0.0D));
        effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.7F);
        HitSounds.heavy(target, 1.0F);
        ring(target, ParticleTypes.f_123796_, 0.6D);
        shakeBoth(player, target, 1.6F);
    }

    /**
     * Air Chase catch, checked here with room to spare: you see someone flying that fast a few ticks behind where they
     * really are, so your dash stops short of them. Close enough (AIR_CHASE_REACH) while the dash lasts is a catch, and
     * you're put right above them for the stomp.
     */
    private static void tickChaseDash(ServerPlayer player, State s) {
        LivingEntity target = s.thrown;
        long now = now(player);
        if (target == null || !target.m_6084_() || now > s.dashUntil || now > s.thrownUntil) {
            s.chaseDash = false;
            return;
        }
        if (target.m_20096_() || player.m_20270_(target) > AIR_CHASE_REACH) {
            return;
        }
        s.chaseDash = false;
        Vec3 dir = flatDir(player, target);
        Vec3 at = target.m_20182_().m_82546_(dir.m_82490_(0.8D)).m_82520_(0.0D, 1.2D, 0.0D);
        if (player.m_9236_().m_45756_(player, player.m_20191_().m_82383_(at.m_82546_(player.m_20182_())))) {
            float yaw = (float) Math.toDegrees(Math.atan2(-dir.f_82479_, dir.f_82481_));
            player.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, 40.0F);
        }
        CHASE_LOG.info("{} caught {} at {} blocks", player.m_7755_().getString(), target.m_7755_().getString(),
                String.format("%.1f", player.m_20270_(target)));
        airChase(player, s, target);
    }

    /** During a dash, hit whoever you run into (once each). */
    private static void dashStrike(ServerPlayer player, State s, LivingEntity target) {
        if (target == player || !target.m_6084_() || target.m_7307_(player) || !s.dashHits.add(target)) {
            return;
        }
        if (target == s.thrown && now(player) <= s.thrownUntil && !target.m_20096_()) {
            airChase(player, s, target);
            return;
        }
        Vec3 dir = flatDir(player, target);
        s.lastBigHit = now(player);
        if (s.chakraDash) {
            s.dashUntil = -1L;
            s.chakraDash = false;
            stopDashPose(player, s);
            Vec3 chest = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.6D, 0.0D);
            NinjaNet.airSlice((ServerLevel) player.m_9236_(), AirSliceClient.HIT, chest, new Vec3(2.2D, 1.0D, 0.0D), 6);
        }
        animate(player, "side_kick", 1.0F);
        // Caught in the air (after a launch): hold you both up there to keep comboing, like a blink strike,
        // instead of kicking them away from you.
        boolean air = !target.m_20096_();
        float damage = Math.max(3.0F, (float) moveAttack(player));
        target.m_6469_(player.m_269291_().m_269075_(player), damage);
        HitSounds.combo(target, 2);
        if (Kits.cloak(player)) {
            target.m_20254_(4);
            effects(target, ParticleTypes.f_123744_, 15, SoundEvents.f_11913_, 0.5F, 1.4F);
        }
        if (air) {
            freeze(target, 8, null);
            freeze(player, 8, null);
            target.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0));
            player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0));
        } else {
            // Ground Chakra Dash = combo starter: stagger them right in front of you instead of kicking them away.
            Hitstun.stun(target, 10);
            freeze(target, 3, new Vec3(dir.f_82479_ * 0.22D, 0.14D, dir.f_82481_ * 0.22D));
        }
        effects(target, ParticleTypes.f_123766_, 2, SoundEvents.f_12316_, 1.0F, 1.1F);
        shakeBoth(player, target, 0.6F);
        // A dash strike keeps your combo going.
        s.combo = Math.min(s.combo + 1, COMBO_DAMAGE.length - 1);
        s.lastHit = now(player);
        player.m_5661_(Component.m_237113_("Dash strike! Combo x" + s.combo).m_130940_(ChatFormatting.YELLOW), true);
    }

    /** One barrage tick: every 2 ticks punch everyone in front with alternating arms; the last tick knocks them back. */
    private static void barrage(ServerPlayer player, State s, long tick) {
        if (!barehanded(player) || !player.m_6084_()) {
            s.barrageStart = -1000L;
            return;
        }
        boolean last = tick == BARRAGE_TICKS;
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        // Started in the air: Rising Rush, the kicks carry you (and, through pullIn, them) upward.
        if (s.barrageAir) {
            player.m_20334_(0.0D, last ? 0.0D : RISING_SPEED, 0.0D);
            player.f_19864_ = true;
            player.m_183634_();
            if (last) {
                player.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 20, 0));
            }
        } else if (!last && player.m_20096_()) {
            // On the ground you push forward, driving them back.
            player.m_20334_(flat.f_82479_ * BARRAGE_WALK, player.m_20184_().f_82480_, flat.f_82481_ * BARRAGE_WALK);
            player.f_19864_ = true;
        }
        // Everyone already caught is held right in front of you, so they can't drift out of it.
        if (!last) {
            pullIn(player, s, flat);
        }
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 eye = player.m_146892_();
        float progress = (float) tick / BARRAGE_TICKS;
        // Afterimage fists all over the front, every tick, hit or miss: drawn punch streaks (ClashClient), not particles.
        for (int i = 0; i < 2; i++) {
            double side = (level.f_46441_.m_188500_() - 0.5D) * 1.4D;
            double up = (level.f_46441_.m_188500_() - 0.5D) * 0.9D;
            Vec3 at = eye.m_82549_(look.m_82490_(1.1D + level.f_46441_.m_188500_() * 0.6D))
                    .m_82520_(-flat.f_82481_ * side, up - 0.2D, flat.f_82479_ * side);
            NinjaNet.clashFx(level, ClashClient.PUNCH_STREAK, at, flat, 3, Float.NaN, 0.0F);
        }
        // Gates 1-3 (4.246): a faster, harder Barrage: a hit every tick instead of every other.
        int g13 = gates(player);
        boolean gateBarrage = g13 >= 1 && g13 < BLITZ_GATE;
        if (!gateBarrage && tick % 2 != 0 && !last) {
            return;
        }
        // Restart the jab/hook every 4 ticks so only the punch-out part shows, over and over. Normal speed and no
        // vanilla arm swing: sped-up playback or swings on top of it showed no animation in game.
        if (tick % 4 == 2 || last) {
            String hit = s.barrageAir ? (tick % 8 == 2 ? "side_kick" : "spinning_back_kick") : tick % 8 == 2 ? "right_jab" : "right_hook";
            animate(player, last ? "spinning_back_kick" : hit, 1.0F);
        }
        float damage = Math.max(1.0F, (float) moveAttack(player) * 0.35F) * (gateBarrage ? 0.85F : 1.0F);
        boolean hitAny = false;
        for (LivingEntity target : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(BARRAGE_REACH))) {
            if (target == player || !target.m_6084_() || target.m_7307_(player)) {
                continue;
            }
            Vec3 to = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D).m_82546_(eye);
            double dist = Math.sqrt(to.m_82526_(to));
            if (dist > BARRAGE_REACH + 0.5D || (dist > 1.0D && to.m_82541_().m_82526_(look) < 0.6D)) {
                continue;
            }
            hitAny = true;
            s.barrageHits.add(target);
            // Rapid hits would otherwise be ignored by the half-second damage cooldown.
            target.f_19802_ = 0;
            if (last) {
                barrageFinish(player, s, target, flat, damage * 4.0F);
            } else {
                PvpMelee.rapid = true;
                target.m_6469_(player.m_269291_().m_269075_(player), damage);
                PvpMelee.rapid = false;
                HitSounds.rapid(player, target);
                // No knockback between the punches (strong modes, like ShinobiCraft's Six Paths and cloaks, add a lot):
                // they stay in the flurry until the finisher launches them.
                target.m_20334_(0.0D, Math.min(0.0D, target.m_20184_().f_82480_), 0.0D);
                target.f_19864_ = true;
                effects(target, ParticleTypes.f_123797_, 3, tick % 4 == 0 ? SoundEvents.f_12316_ : SoundEvents.f_12318_,
                        0.7F, 0.9F + progress * 0.7F + level.f_46441_.m_188501_() * 0.3F);
                // The shaking builds up toward the finisher.
                shakeBoth(player, target, 0.2F + progress * 0.6F);
            }
        }
        if (!hitAny) {
            sound(player, SoundEvents.f_12317_, 0.4F, 1.4F + progress * 0.5F + level.f_46441_.m_188501_() * 0.3F);
        }
        if (last) {
            if (s.barrageHits.isEmpty()) {
                whiff(player, s);
            }
            player.m_5661_(Component.m_237113_(s.barrageHits.isEmpty() ? "Barrage missed"
                    : "BARRAGE x" + (BARRAGE_TICKS / 2 + 1) + "!").m_130940_(ChatFormatting.GOLD), true);
        }
    }

    private static void startBlitz(ServerPlayer player, State s, long now) {
        LivingEntity target = findTarget(player, reach(player, BLITZ_RANGE));
        if (target == null) {
            player.m_5661_(Component.m_237113_("Blitz: no one in front of you").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        int g = gates(player);
        s.barrageReadyAt = now + BARRAGE_COOLDOWN;
        Cooldowns.startFixed(player, "Barrage", BARRAGE_COOLDOWN);
        s.blitz = target;
        s.blitzStart = now;
        s.blitzSteps = BLITZ_BASE_STEPS + (g - BLITZ_GATE);
        s.blitzInterval = g >= 7 ? 2 : g >= 5 ? 3 : 4;
        s.superMode = false;
        if (useEx(player, s, now, s.blitzSteps * (long) s.blitzInterval + 3L * s.blitzInterval + 10L)) {
            s.blitzSteps += 3;
        }
        Vec3 back = flatDir(target, player);
        s.blitzYaw = (float) Math.toDegrees(Math.atan2(back.f_82481_, back.f_82479_));
        player.m_5661_(Component.m_237113_("BLITZ!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
    }

    /** One blitz tick: every few ticks vanish and hit from the next side; after the last, drop on them from above. */
    private static void tickBlitz(ServerPlayer player, State s) {
        LivingEntity target = s.blitz;
        long t = now(player) - s.blitzStart;
        if (!player.m_6084_() || !target.m_6084_() || target.m_9236_() != player.m_9236_() || player.m_20270_(target) > 24.0F
                || !enabled.get()) {
            s.blitz = null;
            if (target.m_6084_()) {
                whiff(player, s);
            }
            s.superMode = false;
            return;
        }
        // Both hang where they are between hits.
        player.m_20334_(0.0D, 0.0D, 0.0D);
        player.m_183634_();
        target.m_20334_(0.0D, 0.0D, 0.0D);
        target.m_183634_();
        if (t % s.blitzInterval != 0) {
            return;
        }
        int step = (int) (t / s.blitzInterval);
        ServerLevel level = (ServerLevel) player.m_9236_();
        // Where you just were: the speed line runs from here to where you strike next.
        Vec3 blinkFrom = player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
        int gate = gates(player);
        if (gate == 6) {
            // 6th Gate: a ghost of you left at every angle you strike from.
            NinjaNet.afterimage(player, 0);
        }
        float damage = Math.max(2.0F, (float) moveAttack(player) * 0.6F);
        if (step < s.blitzSteps) {
            double a = Math.toRadians(s.blitzYaw + step * BLITZ_TURN);
            Vec3 spot = target.m_20182_().m_82520_(Math.cos(a) * 1.6D, target.m_20096_() ? 0.0D : 0.2D, Math.sin(a) * 1.6D);
            if (!level.m_45756_(player, player.m_20191_().m_82383_(spot.m_82546_(player.m_20182_())))) {
                spot = target.m_20182_().m_82520_(0.0D, target.m_20206_() + 0.2D, 0.0D);
            }
            blitzTo(player, target, spot);
            speedLine(level, blinkFrom, player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D), 6);
            animate(player, step % 3 == 0 ? "right_jab" : step % 3 == 1 ? "right_hook" : "side_kick", 1.0F);
            target.f_19802_ = 0;
            PvpMelee.rapid = true;
            target.m_6469_(player.m_269291_().m_269075_(player), damage);
            PvpMelee.rapid = false;
            HitSounds.rapid(player, target);
            effects(target, ParticleTypes.f_123766_, 1, SoundEvents.f_12316_, 1.0F, 0.9F + step * 0.08F);
            sound(player, SoundEvents.f_12317_, 0.6F, 1.6F + step * 0.05F);
            hitFx(level, ClashClient.HIT_MED, target.m_20185_(), target.m_20186_() + target.m_20206_() * 0.6D, target.m_20189_());
            gateBlitzLook(level, player, target, gate);
            shakeBoth(player, target, 0.4F + step * 0.08F);
            return;
        }
        if (step == s.blitzSteps) {
            // Appear high above them...
            Vec3 above = target.m_20182_().m_82520_(0.0D, target.m_20206_() + 2.5D, 0.0D);
            if (level.m_45756_(player, player.m_20191_().m_82383_(above.m_82546_(player.m_20182_())))) {
                player.f_8906_.m_9774_(above.f_82479_, above.f_82480_, above.f_82481_, player.m_146908_(), 80.0F);
            }
            speedLine(level, blinkFrom, player.m_20182_().m_82520_(0.0D, 1.0D, 0.0D), 6);
            // The slam from above: a streak straight down through them.
            NinjaNet.airSlice(level, AirSliceClient.BLUE_LINE, above.m_82520_(0.0D, 1.0D, 0.0D), target.m_20182_().m_82520_(0.0D, -1.0D, 0.0D), 8);
            if (Baryon.naruto(player)) {
                // Baryon Mode: the last hit is a Rasengan driven down into them.
                Baryon.formRasengan(player, s.blitzInterval + 4);
                animate(player, "ninjatools:rasengan_thrust", 1.0F);
            } else {
                animate(player, "spinning_back_kick", 1.0F);
            }
            sound(player, SoundEvents.f_12317_, 0.9F, 0.7F);
            return;
        }
        // ...and slam them into the ground.
        s.blitz = null;
        if (Baryon.naruto(player)) {
            Baryon.rasenganHit(player, target);
        }
        int g = Math.max(gates(player), BLITZ_GATE);
        target.f_19802_ = 0;
        target.m_6469_(player.m_269291_().m_269075_(player), damage * 2.5F);
        HitSounds.heavy(target, 0.8F);
        if (target.m_20096_()) {
            spike(player, target, damage * (1.5F + 0.25F * (g - BLITZ_GATE)), 3.0D + 0.5D * (g - BLITZ_GATE));
            tickSpikes();
        } else {
            freeze(target, 2, new Vec3(0.0D, -2.5D, 0.0D));
            spike(player, target, damage * (1.5F + 0.25F * (g - BLITZ_GATE)), 3.0D + 0.5D * (g - BLITZ_GATE));
        }
        effects(target, ParticleTypes.f_123813_, 1, SoundEvents.f_12314_, 1.0F, 0.6F);
        s.noFallUntil = now(player) + 60L;
        shakeBoth(player, target, 1.5F);
    }

    /**
     * Blitz per Gate (4.246, user-approved): 7th a blue chakra aura round you and an air-pressure shockwave on each hit,
     * 8th red steam round you and the ground cracking under every hit (6th leaves afterimages, in tickBlitz).
     */
    private static void gateBlitzLook(ServerLevel level, ServerPlayer player, LivingEntity target, int gate) {
        if (gate == 7) {
            NinjaNet.airSlice(level, AirSliceClient.STEAM, player.m_20182_(), new Vec3(1.1D, 1.0D, 0.0D), 10);
            NinjaNet.clashFx(level, ClashClient.PUNCH, target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.6D, 0.0D),
                    flatDir(player, target), 10, Float.NaN, 0.0F);
        } else if (gate >= 8) {
            NinjaNet.airSlice(level, AirSliceClient.STEAM, player.m_20182_(), new Vec3(1.3D, 0.0D, 0.0D), 10);
            NinjaNet.airSlice(level, AirSliceClient.CRACK, new Vec3(target.m_20185_(), groundUnder(level, target.m_20182_().m_82520_(0.0D, 0.5D, 0.0D)), target.m_20189_()),
                    new Vec3(2.5D + player.m_217043_().m_188500_() * 1.5D, 0.0D, 0.0D), 40);
        }
    }

    /**
     * ShinobiCraft fires its Morning Peacock flames (EntityAsakujaku) on every M1 hit while the 6th Gate is open (the
     * Gates item's onLeftClickEntity); the user doesn't want that (2026-11-07). Its real Morning Peacock jutsu (used by
     * holding the Gates item) still works: flames from a player who isn't using an item are dropped.
     */
    static void noPeacockOnM1(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().f_46443_ || !(event.getEntity() instanceof net.narutomod.entity.EntityAsakujaku fire)) {
            return;
        }
        if (fire.m_19749_() instanceof Player p && !p.m_6117_()) {
            event.setCanceled(true);
        }
    }

    /** A thin white speed line a -> b for everyone near (Eight Gates moves, 4.244: replaces the vanilla puffs). */
    static void speedLine(ServerLevel level, Vec3 a, Vec3 b, int life) {
        NinjaNet.airSlice(level, AirSliceClient.WHITE_LINE, a, b, life);
    }

    /** Teleports next to the target at spot, facing it. */
    private static void blitzTo(ServerPlayer player, LivingEntity target, Vec3 spot) {
        Vec3 to = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D).m_82546_(spot.m_82520_(0.0D, player.m_20192_(), 0.0D));
        float yaw = (float) Math.toDegrees(Math.atan2(-to.f_82479_, to.f_82481_));
        float pitch = (float) -Math.toDegrees(Math.atan2(to.f_82480_, Math.sqrt(to.f_82479_ * to.f_82479_ + to.f_82481_ * to.f_82481_)));
        player.f_8906_.m_9774_(spot.f_82479_, spot.f_82480_, spot.f_82481_, yaw, pitch);
    }

    /** Holds everyone the barrage caught just in front of you. */
    private static void pullIn(ServerPlayer player, State s, Vec3 flat) {
        Vec3 spot = player.m_20182_().m_82549_(flat.m_82490_(BARRAGE_HOLD));
        for (LivingEntity target : s.barrageHits) {
            if (!target.m_6084_() || target.m_9236_() != player.m_9236_() || target.m_20280_(player) > 100.0D) {
                continue;
            }
            Vec3 pos = new Vec3(spot.f_82479_, s.barrageAir ? player.m_20186_() : target.m_20186_(), spot.f_82481_);
            target.m_20334_(0.0D, 0.0D, 0.0D);
            target.m_183634_();
            if (target instanceof ServerPlayer p) {
                p.f_8906_.m_9774_(pos.f_82479_, pos.f_82480_, pos.f_82481_, p.m_146908_(), p.m_146909_());
            } else if (target.m_9236_().m_45756_(target, target.m_20191_().m_82383_(pos.m_82546_(target.m_20182_())))) {
                target.m_6021_(pos.f_82479_, pos.f_82480_, pos.f_82481_);
            }
        }
    }

    /** The last hit: a big launch you can chase (pursuit), with a sonic boom out the front. */
    private static void barrageFinish(ServerPlayer player, State s, LivingEntity target, Vec3 flat, float damage) {
        int g = gates(player);
        target.m_6469_(player.m_269291_().m_269075_(player), damage);
        HitSounds.heavy(target, 0.9F);
        double power = BARRAGE_LAUNCH + 0.15D * g;
        if (s.barrageAir) {
            // Rising Rush: the last kick sends them straight up, higher still.
            freeze(target, 4, new Vec3(flat.f_82479_ * 0.2D, RISING_LAUNCH + 0.05D * g, flat.f_82481_ * 0.2D));
        } else {
            freeze(target, 4, new Vec3(flat.f_82479_ * power, 0.75D + 0.04D * g, flat.f_82481_ * power));
        }
        trackLaunch(player, target);
        startPursuit(player, s, target, false);
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 c = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        level.m_8767_(ParticleTypes.f_235902_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        hitFx(level, ClashClient.HIT_HEAVY, c.f_82479_, c.f_82480_, c.f_82481_);
        level.m_8767_(ParticleTypes.f_175830_, c.f_82479_, c.f_82480_, c.f_82481_, 25, 0.3D, 0.3D, 0.3D, 0.6D);
        ring(target, ParticleTypes.f_123796_, 0.45D);
        sound(target, SoundEvents.f_12314_, 1.0F, 0.7F);
        sound(target, SoundEvents.f_215771_, 0.6F, 1.5F);
        sound(target, SoundEvents.f_11913_, 0.7F, 1.3F);
        shakeBoth(player, target, 1.8F);
    }

    // ---- guard ---------------------------------------------------------------------------------

    /** A perfect guard cancels the hit completely, stuns the attacker and readies a counter. */
    private static void onLivingAttack(LivingAttackEvent event) {
        // Flow: nothing thrown at them lands.
        if (event.getEntity() instanceof ServerPlayer flowing && inFlow(flowing)
                && (event.getSource().m_7639_() != null || event.getSource().m_7640_() != null)) {
            event.setCanceled(true);
            flowDodge(flowing, event.getSource());
            return;
        }
        // Dragon Rise's startup: invincible, so it goes through their attack.
        if (event.getEntity() instanceof ServerPlayer riser && event.getSource().m_7639_() != null
                && now(riser) <= state(riser).dragonInvulnUntil) {
            event.setCanceled(true);
            hitFx(((ServerLevel) riser.m_9236_()), ClashClient.HIT_MED, riser.m_20185_(), riser.m_20186_() + 1.0D, riser.m_20189_());
            return;
        }
        if (event.getEntity() instanceof ServerPlayer dodger && event.getSource().m_7639_() != null
                && now(dodger) <= state(dodger).dodgeUntil && enabled.get()) {
            event.setCanceled(true);
            State ds = state(dodger);
            boolean stepEvade = !ds.chakraDash;
            if (stepEvade) {
                ds.stepPunishUntil = now(dodger) + 20L;
            }
            ((ServerLevel) dodger.m_9236_()).m_8767_(ParticleTypes.f_123759_, dodger.m_20185_(), dodger.m_20186_() + 1.0D,
                    dodger.m_20189_(), 8, 0.25D, 0.5D, 0.25D, 0.02D);
            sound(dodger, SoundEvents.f_12317_, 0.8F, 1.9F);
            Component msg = Component.m_237113_(stepEvade ? "SIDESTEP! Punish ready" : "AFTERIMAGE!").m_130940_(ChatFormatting.AQUA);
            dodger.m_5661_(msg, true);
            if (event.getSource().m_7639_() instanceof ServerPlayer attacker) {
                attacker.m_5661_(Component.m_237113_(stepEvade ? "SIDESTEPPED!" : "AFTERIMAGE!").m_130940_(ChatFormatting.AQUA), true);
            }
            // Baryon Mode: a dodge is a counter.
            if (Baryon.active(dodger) && event.getSource().m_7639_() instanceof LivingEntity attacker) {
                Baryon.blinkCounter(dodger, attacker);
            }
            return;
        }
        if (event.getEntity() instanceof ServerPlayer seer && sharinganEvade(seer, event.getSource())) {
            event.setCanceled(true);
            return;
        }
        if (event.getEntity() instanceof ServerPlayer parrier && parry(parrier, event.getSource())) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer guard) || !guarding(guard) || !inFront(guard, event.getSource())
                || !Taijutsu.on(guard, Taijutsu.PERFECT_GUARD)) {
            return;
        }
        State s = state(guard);
        long now = now(guard);
        double window = PERFECT_WINDOW * (Kits.sharingan(guard) ? Kits.PREDICTION_WINDOW_MULT : 1.0D);
        if (now - s.guardStart > window || s.guardStart - s.prevGuardStart < PERFECT_SPAM_GAP
                || s.perfectUsedPress == s.guardStart) {
            return;
        }
        s.perfectUsedPress = s.guardStart;
        event.setCanceled(true);
        s.counterUntil = now + COUNTER_WINDOW;
        effects(guard, ParticleTypes.f_175830_, 15, SoundEvents.f_12346_, 1.0F, 1.6F);
        effects(guard, ParticleTypes.f_123797_, 10, SoundEvents.f_11699_, 0.6F, 2.0F);
        NinjaNet.shake(guard, 0.8F);
        if (event.getSource().m_7639_() instanceof LivingEntity attacker && attacker.m_20270_(guard) < 6.0F) {
            attacker.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 3));
            attacker.m_7292_(new MobEffectInstance(MobEffects.f_19613_, 30, 1));
            // Baryon Mode: flash behind them and answer at once.
            if (Baryon.active(guard) && Baryon.blinkCounter(guard, attacker)) {
                return;
            }
            // Sharingan: catch them in a genjutsu instead.
            if (Kits.sharingan(guard)) {
                genjutsuCounter(guard, attacker);
                return;
            }
            // Substitution: poof away and reappear behind them, who stay stunned in place for your counter.
            if (Taijutsu.on(guard, Taijutsu.SUBSTITUTION) && appearBeside(guard, attacker, true)) {
                freeze(attacker, 6, null);
                sound(guard, SoundEvents.f_12317_, 0.8F, 0.6F);
                sound(guard, GUARD_PERFECT, 1.0F, 1.0F);
                guard.m_5661_(Component.m_237113_("SUBSTITUTION - counter!").m_130940_(ChatFormatting.AQUA), true);
                return;
            }
            Vec3 push = flatDir(guard, attacker);
            freeze(attacker, 6, new Vec3(push.f_82479_ * 0.6D, 0.2D, push.f_82481_ * 0.6D));
        }
        sound(guard, GUARD_PERFECT, 1.0F, 1.0F);
        guard.m_5661_(Component.m_237113_("PERFECT GUARD - counter!").m_130940_(ChatFormatting.AQUA), true);
    }

    /**
     * Parry, like Street Fighter III 3rd Strike: tap W toward a melee hit just before it lands. No damage at all, a
     * blue flash, both freeze, but the attacker stays stuck longer, so you act first. You stay where you are (no
     * Substitution). Each hit of a combo or barrage needs its own tap; a parry that worked lets you tap again at once.
     * Only melee: the attacker must hit you directly (no projectile or jutsu entity in between), close, from the front.
     */
    private static boolean parry(ServerPlayer p, DamageSource source) {
        if (!enabled.get() || !(source.m_7639_() instanceof LivingEntity attacker) || source.m_7640_() != attacker
                || attacker == p || attacker.m_20270_(p) > 6.0F || !inFront(p, source)) {
            return false;
        }
        State s = state(p);
        long t = now(p);
        double window = PARRY_WINDOW * (Kits.sharingan(p) ? Kits.PREDICTION_WINDOW_MULT : 1.0D);
        if (t - s.parryAt > window) {
            return false;
        }
        s.parryAt = -1000L;
        s.parryLockUntil = t;
        boolean red = Hitstun.stunned(p);
        Hitstun.clear(p);
        freeze(attacker, PARRIED_FREEZE, Vec3.f_82478_);
        freeze(p, PARRY_HITSTOP, null);
        animate(p, "ninjatools:parry", 1.0F);
        animate(attacker, "ninjatools:parried", 1.0F);
        Vec3 mid = p.m_20182_().m_82549_(attacker.m_20182_()).m_82490_(0.5D).m_82520_(0.0D, 1.2D, 0.0D);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(PARRY_BLUE, mid.f_82479_, mid.f_82480_, mid.f_82481_, 30, 0.25D, 0.35D, 0.25D, 0.0D);
        level.m_8767_(ParticleTypes.f_175830_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 15, 0.2D, 0.3D, 0.2D, 0.3D);
        sound(p, GUARD_PERFECT, 1.0F, 1.25F);
        sound(p, SoundEvents.f_12346_, 0.7F, 1.8F);
        shakeBoth(attacker, p, 0.6F);
        Component msg = red ? Component.m_237113_("RED PARRY!").m_130940_(ChatFormatting.RED)
                : Component.m_237113_("PARRY!").m_130940_(ChatFormatting.BLUE);
        p.m_5661_(msg, true);
        if (attacker instanceof ServerPlayer ap) {
            ap.m_5661_(msg, true);
        }
        PARRY_LOG.info("{} {}parried {}", p.m_7755_().getString(), red ? "red " : "", attacker.m_7755_().getString());
        return true;
    }

    private static void onKnockBack(LivingKnockBackEvent event) {
        LivingEntity e = event.getEntity();
        Long tightAt = TIGHT_KB.get(e);
        if (tightAt != null && tightAt == now(e)) {
            TIGHT_KB.remove(e);
            event.setStrength(event.getStrength() * 0.18F);
        }
        if (e instanceof ServerPlayer guard && guarding(guard)) {
            event.setStrength(event.getStrength() * 0.25F);
        }
    }

    /** True if the hit comes from within about 80 degrees of where the player looks, and could be blocked by a shield. */
    private static boolean inFront(Player player, DamageSource source) {
        Vec3 from = source.m_7270_();
        if (from == null || source.m_269533_(DamageTypeTags.f_276146_)) {
            return false;
        }
        Vec3 to = from.m_82546_(player.m_20182_());
        Vec3 look = player.m_20154_();
        Vec3 flatTo = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
        Vec3 flatLook = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        if (flatTo.m_165925_() < 1.0E-4D || flatLook.m_165925_() < 1.0E-4D) {
            return true;
        }
        return flatTo.m_82541_().m_82526_(flatLook.m_82541_()) > 0.17D;
    }

    // ---- helpers -------------------------------------------------------------------------------

    /**
     * Plays a ShinobiCraft animation (by short name, e.g. "right_jab") or one of ours ("ninjatools:ult_uppercut", from
     * res/assets/ninjatools/taijutsu, written by tools/anims.py) on the entity; does nothing if it's missing.
     */
    static void animate(LivingEntity entity, String name, float rate) {
        try {
            CustomAnimations.Move move = CustomAnimations.get(name);
            if (move == null) {
                move = CustomAnimations.get("narutomod:" + name);
            }
            if (move != null) {
                CustomAnimations.playAnimation(entity, new CustomAnimations.Playback(move, now(entity),
                        Math.max(1, Math.round(move.playbackDuration() / rate)), rate));
            }
        } catch (Throwable ignored) {
            // A ShinobiCraft update changed its animation code: fight without animations rather than crash.
        }
    }

    /** Our animations ShinobiCraft loaded, short names ("ult_uppercut"). */
    static java.util.List<String> animNames() {
        try {
            return CustomAnimations.all().keySet().stream().filter(id -> id.startsWith("ninjatools:"))
                    .map(id -> id.substring("ninjatools:".length())).sorted().toList();
        } catch (Throwable ex) {
            return java.util.List.of();
        }
    }

    /** /ninjaanim: which of our animations loaded. */
    static String animList() {
        java.util.List<String> names = animNames();
        int all;
        try {
            all = CustomAnimations.all().size();
        } catch (Throwable ex) {
            return "ShinobiCraft's animation system isn't reachable: " + ex;
        }
        return names.isEmpty() ? "None of Ninjatools' animations loaded (ShinobiCraft has " + all + " in all)."
                : "Loaded: " + String.join(", ", names) + ". /ninjaanim <name> plays one on you.";
    }

    /** /ninjaanim <name>: plays one of our animations on you at half speed, to look at in third person. */
    static String animTest(ServerPlayer player, String name) {
        try {
            CustomAnimations.Move move = CustomAnimations.get("ninjatools:" + name);
            if (move == null) {
                return "No animation ninjatools:" + name + ". " + animList();
            }
            boolean ok = CustomAnimations.playAnimation(player, new CustomAnimations.Playback(move, now(player),
                    Math.max(1, move.playbackDuration() * 2), 0.5F));
            return ok ? "Playing " + name + " (" + move.playbackDuration() + " ticks, at half speed)."
                    : "ShinobiCraft refused to play " + name + " on you.";
        } catch (Throwable ex) {
            return "Failed: " + ex;
        }
    }

    /** Speed for holdPose: a 10-tick clip stretched over about eight minutes, so it looks still. */
    private static final float HOLD_RATE = 0.001F;

    /** Holds one of our still poses (e.g. "ninjatools:rasengan_run") until stopped or replaced by another animation. */
    static void holdPose(LivingEntity entity, String name) {
        try {
            CustomAnimations.Move move = CustomAnimations.get(name);
            if (move != null) {
                // ShinobiCraft fades in over blendIn ticks of animation time, which at this speed would take minutes:
                // start already past the fade, so the pose shows at once.
                float into = Math.min(move.blendIn() + 1.0F, Math.max(0.0F, move.chainTick() - 1.0F));
                long start = now(entity) - (long) Math.ceil(into / HOLD_RATE);
                CustomAnimations.playAnimation(entity, new CustomAnimations.Playback(move, start,
                        Math.max(1, Math.round(move.playbackDuration() / HOLD_RATE)), HOLD_RATE));
            }
        } catch (Throwable ignored) {
            // A ShinobiCraft update changed its animation code: no pose then.
        }
    }

    /** Horizontal direction from one entity to another, or where `from` looks if they overlap. */
    static Vec3 flatDir(Entity from, Entity to) {
        Vec3 d = to.m_20182_().m_82546_(from.m_20182_());
        d = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
        if (d.m_165925_() < 1.0E-4D) {
            Vec3 look = from.m_20154_();
            d = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        }
        return d.m_165925_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : d.m_82541_();
    }

    /** The closest living entity within reach, roughly where the player is looking. */
    static LivingEntity nearestEnemy(Player player, double range) {
        LivingEntity best = null;
        for (LivingEntity e : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(range))) {
            if (e != player && !(e instanceof HolderBat) && e.m_6084_() && !e.m_7307_(player) && !(e instanceof net.minecraft.world.entity.ambient.Bat)
                    && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand)
                    && player.m_20270_(e) <= range && (best == null || player.m_20270_(e) < player.m_20270_(best))) {
                best = e;
            }
        }
        return best;
    }

    static LivingEntity findTarget(Player player, double reach) {
        Vec3 eye = player.m_146892_();
        Vec3 look = player.m_20154_();
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(reach))) {
            if (e == player || e instanceof HolderBat || !e.m_6084_() || e.m_7307_(player)) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D).m_82546_(eye);
            double dist = Math.sqrt(to.m_82526_(to));
            if (dist <= reach + 0.5D && dist < bestDist && (dist < 1.0D || to.m_82541_().m_82526_(look) > 0.75D)) {
                best = e;
                bestDist = dist;
            }
        }
        return best;
    }

    /** Lets go of everything holding this entity in place (so a push, like the Rasengan's, isn't cancelled). */
    static void unfreeze(Entity e) {
        FREEZES.removeIf(f -> f.entity() == e);
    }

    static void freeze(Entity e, int ticks, Vec3 launch) {
        FREEZES.add(new Freeze(e, now(e) + ticks, launch));
        if (e instanceof LivingEntity living && ticks > 2) {
            living.m_7292_(new MobEffectInstance(MobEffects.f_19597_, ticks, 6, false, false));
        }
    }

    /** True anime Flash Step (Shunshin): leaves a real player afterimage and snaps across 5.5-10 blocks safely. */
    private static void flashStep(ServerPlayer player, State s, double dirAngle, long now) {
        ServerLevel level = (ServerLevel) player.m_9236_();
        double dx = Math.sin(dirAngle);
        double dz = Math.cos(dirAngle);
        double fast = Math.max(1.0D, player.m_21133_(Attributes.f_22279_) / 0.1D * 0.55D);
        double maxDist = Math.min(10.0D, 5.5D * fast * (s.flashStep ? 1.35D : 1.0D));

        Vec3 from = player.m_20182_();
        NinjaNet.afterimage(player, s.flashStep ? NinjaNet.BLUE_GHOST : 0);
        scSound(player, "swoosh", SoundEvents.f_12317_, 0.9F, 1.45F);
        level.m_8767_(s.flashStep ? ParticleTypes.f_175830_ : ParticleTypes.f_123759_, from.f_82479_, from.f_82480_ + 0.9D,
                from.f_82481_, 8, 0.25D, 0.45D, 0.25D, 0.03D);

        Vec3 cur = from;
        boolean ground = player.m_20096_();
        AABB baseBox = player.m_20191_();
        for (double d = 0.4D; d <= maxDist + 1.0E-3D; d += 0.4D) {
            double stepD = Math.min(d, maxDist);
            Vec3 cand = new Vec3(from.f_82479_ + dx * stepD, cur.f_82480_, from.f_82481_ + dz * stepD);
            if (level.m_45756_(player, baseBox.m_82383_(cand.m_82546_(from)))) {
                if (ground) {
                    Vec3 down1 = cand.m_82520_(0.0D, -1.0D, 0.0D);
                    Vec3 down2 = cand.m_82520_(0.0D, -2.0D, 0.0D);
                    if (level.m_45756_(player, baseBox.m_82383_(down1.m_82546_(from)))
                            && !level.m_45756_(player, baseBox.m_82383_(down2.m_82546_(from)))) {
                        cand = down1;
                    }
                }
                cur = cand;
            } else {
                Vec3 up1 = cand.m_82520_(0.0D, 1.0D, 0.0D);
                if (level.m_45756_(player, baseBox.m_82383_(up1.m_82546_(from)))) {
                    cur = up1;
                } else {
                    break;
                }
            }
        }

        s.dodgeUntil = now + 6L + (s.flashStep ? FLASH_STEP_DODGE : 0L);
        s.dashUntil = -1L;
        s.chakraDash = false;
        s.chaseDash = false;
        stopDashPose(player, s);

        player.m_183634_();
        player.m_20334_(0.0D, Math.max(0.0D, player.m_20184_().f_82480_ * 0.2D), 0.0D);
        player.f_19864_ = true;
        player.f_8906_.m_9774_(cur.f_82479_, cur.f_82480_, cur.f_82481_, player.m_146908_(), player.m_146909_());
        level.m_8767_(s.flashStep ? ParticleTypes.f_175830_ : ParticleTypes.f_123796_, cur.f_82479_, cur.f_82480_ + 0.15D,
                cur.f_82481_, 5, 0.2D, 0.08D, 0.2D, 0.02D);
    }

    private static void stopDashPose(ServerPlayer player, State s) {
        if (!s.dashPose) {
            return;
        }
        s.dashPose = false;
        try {
            if (CustomAnimations.isPlaying(player, "ninjatools:chakra_dash")) {
                CustomAnimations.stopAnimation(player);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
    }

    /** Area hit around the target (slam): damages and pushes away everyone else nearby. */
    private static void shockwave(ServerPlayer player, LivingEntity center, double radius, float damage) {
        ring(center, ParticleTypes.f_123796_, 0.6D);
        ring(center, ParticleTypes.f_123759_, 0.4D);
        for (LivingEntity e : center.m_9236_().m_45976_(LivingEntity.class, center.m_20191_().m_82400_(radius))) {
            if (e == player || e == center || !e.m_6084_() || e.m_7307_(player)) {
                continue;
            }
            Vec3 dir = flatDir(center, e);
            e.m_6469_(player.m_269291_().m_269075_(player), damage);
            freeze(e, 1, new Vec3(dir.f_82479_ * 0.9D, 0.4D, dir.f_82481_ * 0.9D));
        }
    }

    /** Particles flying outward in a flat ring around the entity's feet. */
    static void ring(Entity at, ParticleOptions particle, double speed) {
        ServerLevel level = (ServerLevel) at.m_9236_();
        if (particle == ParticleTypes.f_123796_ || particle == ParticleTypes.f_123759_) {
            hitFx(level, ClashClient.DUST, at.m_20182_().m_82520_(0.0D, 0.5D, 0.0D), null);
            return;
        }
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2.0D * i / 24.0D;
            // count 0 makes the offset the particle's direction of travel.
            level.m_8767_(particle, at.m_20185_(), at.m_20186_() + 0.2D, at.m_20189_(), 0, Math.cos(a), 0.0D, Math.sin(a), speed);
        }
    }

    private static void effects(Entity at, ParticleOptions particle, int count, SoundEvent sound, float volume, float pitch) {
        ServerLevel level = (ServerLevel) at.m_9236_();
        double y = at.m_20186_() + at.m_20206_() * 0.6D;
        int kind = particle == ParticleTypes.f_123797_ ? ClashClient.HIT_MED
                : particle == ParticleTypes.f_123813_ || particle == ParticleTypes.f_123766_ || particle == ParticleTypes.f_123747_ ? ClashClient.HIT_HEAVY : -1;
        if (kind >= 0) {
            hitFx(level, kind, at.m_20185_(), y, at.m_20189_());
        } else {
            level.m_8767_(particle, at.m_20185_(), y, at.m_20189_(), count, 0.3D, 0.3D, 0.3D, 0.2D);
        }
        sound(at, sound, volume, pitch);
    }

    static void sound(Entity at, SoundEvent sound, float volume, float pitch) {
        // A sword hit: no punch thuds or booms under the slash.
        if (HitSounds.blade && (sound == SoundEvents.f_12316_ || sound == SoundEvents.f_12314_ || sound == SoundEvents.f_11913_
                || sound == SoundEvents.f_215778_ || sound == SoundEvents.f_11916_ || sound == SoundEvents.f_11908_)) {
            return;
        }
        at.m_9236_().m_6263_(null, at.m_20185_(), at.m_20186_() + at.m_20206_() * 0.6D, at.m_20189_(), punchy(sound), SoundSource.PLAYERS, volume, pitch);
    }

    static final SoundEvent PUNCH = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "punch"));
    static final SoundEvent PUNCH_HEAVY = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "punch_heavy"));
    static final SoundEvent GUARD_PERFECT = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "guard_perfect"));

    /**
     * Minecraft's attack sounds swapped for real punches (res/assets/ninjatools/sounds/punch: JujutsuCraft's and
     * BleachCraft's, which the user has in other instances): strong attack (f_12316_) -> punch, knockback attack
     * (f_12314_) -> a heavy punch. Every fist move plays its hits through here, so this upgrades them all.
     */
    static SoundEvent punchy(SoundEvent sound) {
        return sound == SoundEvents.f_12316_ ? PUNCH : sound == SoundEvents.f_12314_ ? PUNCH_HEAVY : sound;
    }

    static void shakeBoth(Entity attacker, Entity target, float amount) {
        NinjaNet.shake(attacker, amount);
        NinjaNet.shake(target, amount);
    }

    /** Tracks when the guard (sneak) was pressed, to time perfect guards; runs dash hits. */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        boolean now = guarding(player);
        State s = state(player);
        if (now && !s.wasGuarding) {
            s.prevGuardStart = s.guardStart;
            s.guardStart = now(player);
        }
        s.wasGuarding = now;
        Kenjutsu.tick(player, enabled.get());
        tickFlashCut(player, s);
        tickSwordBarrage(player, s);
        tickSwordRise(player, s);
        tickEntry(player, s);
        tickDragon(player, s);
        tickSageIdle(player, s);
        trackSpeed(player, s);
        if (now(player) <= s.dashUntil && s.chakraDash && enabled.get()) {
            dashClashCheck(player, s);
        }
        if (s.dashPose && (now(player) > s.dashUntil || now(player) - s.dashStart > 3L && s.speed < 0.25D)) {
            // Stopped (arrived, hit a wall) or the window ran out: out of the dash pose.
            stopDashPose(player, s);
        }
        if (now(player) <= s.dashUntil && s.flashStep && enabled.get()) {
            ((ServerLevel) player.m_9236_()).m_8767_(ParticleTypes.f_175830_, player.m_20185_(), player.m_20186_() + 1.0D, player.m_20189_(),
                    6, 0.2D, 0.5D, 0.2D, 0.05D);
        }
        if (s.chaseDash) {
            tickChaseDash(player, s);
        }
        if (now(player) <= s.dashUntil && s.chakraDash && enabled.get()) {
            // A chakra dash reaches a bit further: you arrive in hit range and the dash itself lands.
            for (LivingEntity target : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(1.5D))) {
                dashStrike(player, s, target);
            }
        }
        if (s.grabbed != null) {
            holdGrab(player, s);
        }
        if (s.grip != null) {
            tickGrip(player, s);
        }
        if (s.lion != null) {
            tickLion(player, s);
        }
        if (s.lotus != null) {
            tickLotus(player, s);
        }
        if (s.airThrow != null) {
            tickAirThrow(player, s);
        }
        if (s.thrown != null) {
            tickThrown(player, s);
        }
        if (s.chase != null) {
            tickChase(player, s);
        }
        if (s.hidden != null) {
            tickHidden(player, s);
        }
        if (s.liger != null) {
            tickLiger(player, s);
        }
        if (s.chopStart >= 0L) {
            tickChop(player, s);
        }
        if (s.frogLeap && player.m_20096_()) {
            s.frogLeap = false;
        }
        if (s.stompStart >= 0L) {
            tickStomp(player, s);
        }
        if (s.rooted != null) {
            tickRoots(player, s);
        }
        if (s.rushStart >= 0L) {
            tickRush(player, s);
        }
        if (s.ambush != null) {
            holdAmbush(player, s);
        }
        if (s.blitz != null) {
            tickBlitz(player, s);
        }
        if (s.ult != null) {
            tickUltimate(player, s);
        }
        Kits.tick(player);
        if (s.palms == null && s.palmGlow != null) {
            // The points stay lit a while after the last palm.
            glowPalmPoints(s);
        }
        if (s.palms != null) {
            tickPalms(player, s);
        }
        if (s.charging) {
            chargeChakra(player);
        }
        if (now(player) <= s.flowUntil) {
            flowTick(player, s);
        }
        if (now(player) <= s.awakenUntil) {
            awakenTick(player, s);
        }
        long crackStep = now(player) - s.crackStart;
        if (crackStep >= 0 && crackStep < CRACK_LENGTH && s.crackOrigin != null) {
            crack(player, s, crackStep);
        }
        if (s.hits > 0 && now(player) - s.lastCountedHit > COUNT_WINDOW * assist(player)) {
            s.hits = 0;
        }
        if (now(player) <= s.noFallUntil) {
            player.m_183634_();
        }
        if (now(player) <= s.slideUntil && enabled.get()) {
            slideHits(player, s);
        } else if (now(player) == s.slideUntil + 1L) {
            try {
                CustomAnimations.stopAnimation(player);
            } catch (Throwable ignored) {
            }
        }
        long barrageTick = now(player) - s.barrageStart;
        if (barrageTick >= 1 && barrageTick <= BARRAGE_TICKS && enabled.get()) {
            barrage(player, s, barrageTick);
        }
    }

    /** Holds frozen entities still, then launches them; runs after the attack so vanilla knockback can't override it. */
    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        HitSounds.blade = false;
        tickLaunches();
        tickWindows();
        tickSealed();
        tickSpikes();
        tickPillars();
        tickKickClashes();
        tickCrumples();
        List<Freeze> done = new ArrayList<>();
        for (Freeze f : FREEZES) {
            Entity e = f.entity();
            if (!e.m_6084_()) {
                done.add(f);
            } else if (now(e) < f.until()) {
                e.m_20334_(0.0D, 0.0D, 0.0D);
                e.f_19864_ = true;
            } else {
                if (f.launch() != null) {
                    e.m_20256_(f.launch());
                    e.f_19864_ = true;
                }
                done.add(f);
            }
        }
        FREEZES.removeAll(done);
        tickPushes();
    }

    /** Momentum knockback lands once any hit-stop on the target is over, on top of the hit's own launch. */
    private static void tickPushes() {
        Iterator<Freeze> it = PUSHES.iterator();
        while (it.hasNext()) {
            Freeze p = it.next();
            Entity e = p.entity();
            if (!e.m_6084_()) {
                it.remove();
            } else if (now(e) >= p.until() && FREEZES.stream().noneMatch(f -> f.entity() == e)) {
                e.m_20256_(e.m_20184_().m_82549_(p.launch()));
                e.f_19864_ = true;
                it.remove();
            }
        }
    }

    private static void trackSpeed(ServerPlayer player, State s) {
        Vec3 pos = player.m_20182_();
        double moved = 0.0D;
        if (s.prevPos != null) {
            double dx = pos.f_82479_ - s.prevPos.f_82479_;
            double dz = pos.f_82481_ - s.prevPos.f_82481_;
            moved = Math.sqrt(dx * dx + dz * dz);
        }
        s.prevPos = pos;
        s.speed = moved < TELEPORT_STEP ? Math.max(moved, s.speed * 0.6D) : 0.0D;
    }

    /** The pursuit's sky run is fast, but it isn't a momentum hit: forget the speed and any pending push on them. */
    static void clearMomentum(ServerPlayer player, LivingEntity target) {
        state(player).speed = 0.0D;
        PUSHES.removeIf(p -> p.entity() == target);
    }

    /** A melee hit thrown at speed: more damage and knockback in the direction you were going. */
    private static void momentum(ServerPlayer player, State s, LivingEntity target, LivingHurtEvent event) {
        if (s.speed < MOMENTUM_MIN_SPEED) {
            return;
        }
        float bonus = (float) Math.min(MOMENTUM_MAX_BONUS, (s.speed - MOMENTUM_MIN_SPEED) * 0.25D + 0.1D);
        event.setAmount(event.getAmount() * (1.0F + bonus));
        Vec3 dir = flatDir(player, target);
        double push = Math.min(MOMENTUM_MAX_PUSH, s.speed * 0.35D);
        PUSHES.removeIf(p -> p.entity() == target);
        PUSHES.add(new Freeze(target, now(target) + 1, new Vec3(dir.f_82479_ * push, 0.15D, dir.f_82481_ * push)));
        ServerLevel level = (ServerLevel) target.m_9236_();
        level.m_8767_(ParticleTypes.f_123796_, target.m_20185_(), target.m_20186_() + target.m_20206_() * 0.5D, target.m_20189_(),
                6, 0.2D, 0.3D, 0.2D, 0.15D);
        sound(target, SoundEvents.f_12314_, 0.6F, 1.2F);
        if (bonus >= 0.2F) {
            player.m_5661_(Component.m_237113_("MOMENTUM +" + Math.round(bonus * 100) + "%").m_130940_(ChatFormatting.AQUA), true);
        }
        // Spent: the next hit needs speed again.
        s.speed = 0.0D;
    }
}
