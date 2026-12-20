package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.narutomod.network.C2STaijutsuAttackPacket;
import net.narutomod.network.ModNetwork;
import net.narutomod.taijutsu.TaijutsuCombat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.narutomod.entity.EntityChidori;
import net.narutomod.entity.EntityRasengan;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Client only: a key (default N) opens a menu whose buttons run the ninjatools commands (and a Moves page listing every
 * combat move with your current key bindings),
 * and a dash key (default Left Alt) dashes in the direction you're walking (forward = Storm chakra dash homing on the enemy you face, back/sideways = ninja step), part of NinjaCombat.
 * The barrage key (default G) starts a barrage on the server.
 * The blink key (default B) toggles blink strikes: attacking an enemy you aim at, out of reach, teleports you in front of it and punches.
 * Pressing jump again in the air double jumps (once per jump, while fist combat is on); attacking after that is a Leaf Hurricane.
 * Sprint-jump attack at an enemy is a Dynamic Entry; sneaking while sprinting is a Leaf Gale slide.
 * The awakening key (default K) awakens below 25% health; holding the charge key (default U) charges chakra.
 * Jumping right before landing after getting hit is a tech recovery (the server checks you were launched).
 * The combo breaker key (default X) asks the server to substitution you out of a combo.
 * A combo counter (hits you deal in a row) is drawn on the right of the screen, with a rating when the combo ends.
 * Kits: in Sage Mode living things nearby glow (sensing); with a tailed beast cloak the dash is longer and grab reaches far.
 * The grab key (default Z) grabs the enemy in front of you; the server throws them where you look.
 * The body flicker key (default H) teleports you behind the enemy you aim at, when ShinobiCraft's Eight Gates are open
 * or Shisui's Mangekyo is on.
 * Any barehanded attack at nothing is also sent to the server, which blinks after a target you just launched (pursuit).
 * Holding attack barehanded (not at a block) charges a heavy punch, sent to the server on release.
 * The server asks for screen shake on big hits.
 *
 * SRG names: m_90859_ consumeClick, m_91087_ Minecraft.getInstance, m_91152_ setScreen, f_91074_ player,
 * f_108617_ connection, m_246623_ sendCommand, m_7856_ init, m_142416_ addRenderableWidget, m_88315_ render,
 * m_280273_ renderBackground, m_280137_ drawCenteredString, m_7043_ isPauseScreen, m_253074_ Button.builder,
 * m_252987_ bounds, m_253136_ build, f_96543_ width, f_96544_ height, f_96547_ font, f_96541_ minecraft,
 * f_91066_ options, f_92085_/f_92087_/f_92086_/f_92088_ keyUp/Down/Left/Right, m_90857_ isDown, m_146908_ getYRot,
 * m_20096_ onGround, m_20159_ isPassenger, m_150110_ getAbilities, f_35935_ flying, m_21255_ isFallFlying,
 * m_20184_/m_20334_ get/setDeltaMovement, f_82480_ Vec3.y, m_5496_ playSound, m_7106_ addParticle,
 * f_123796_ CLOUD, f_12317_ PLAYER_ATTACK_SWEEP, m_5833_ isSpectator, m_21205_ getMainHandItem,
 * f_92096_ keyAttack, f_91080_ screen, f_91077_ hitResult, m_6662_ getType, f_91065_ gui, m_93063_ setOverlayMessage,
 * f_20916_ hurtTime, m_45756_ noCollision, m_82386_ AABB.move, m_20115_ setSharedFlag (6 = glowing), m_142038_ isCurrentlyGlowing, f_91073_ level, f_123797_ CRIT, m_20154_ getLookAngle, m_6084_ isAlive, m_19879_ getId, m_45976_ getEntitiesOfClass,
 * m_280056_ drawString, m_280168_ pose, m_85836_/m_85849_ push/popPose, m_85841_ scale, m_252880_ translate,
 * m_90863_ getTranslatedKeyMessage, m_6050_ mouseScrolled, m_7379_ onClose, f_92091_ keySprint, f_91062_ font, m_92895_ width, m_91268_ getWindow, m_85445_/m_85446_ getGuiScaledWidth/Height, f_92089_ keyJump, f_92090_ keyShift, m_20142_ isSprinting, m_20069_ isInWater, m_20077_ isInLava, m_6147_ onClimbable, m_20191_ getBoundingBox, m_82400_ inflate, m_146892_ getEyePosition, m_20299_ getEyePosition(partial).
 */
public final class NinjaToolsClient {
    private static final int GLFW_KEY_N = 78;
    /** Left Alt: R is ShinobiCraft's first jutsu key by default. */
    private static final int GLFW_KEY_LEFT_ALT = 342;
    private static final KeyMapping OPEN_MENU = new KeyMapping("key.ninjatools.menu", GLFW_KEY_N, "key.categories.ninjatools");
    private static final KeyMapping DASH = new KeyMapping("key.ninjatools.dash", GLFW_KEY_LEFT_ALT, "key.categories.ninjatools");
    private static final int GLFW_KEY_G = 71;
    private static final KeyMapping BARRAGE = new KeyMapping("key.ninjatools.barrage", GLFW_KEY_G, "key.categories.ninjatools");
    private static final int GLFW_KEY_J = 74;
    private static final KeyMapping SIX_PATHS = new KeyMapping("key.ninjatools.sixpaths", GLFW_KEY_J, "key.categories.ninjatools");
    private static final int GLFW_KEY_V = 86;
    private static final KeyMapping SHOOT_BALL = new KeyMapping("key.ninjatools.shootball", GLFW_KEY_V, "key.categories.ninjatools");
    private static final int GLFW_KEY_B = 66;
    private static final KeyMapping BLINK = new KeyMapping("key.ninjatools.blink", GLFW_KEY_B, "key.categories.ninjatools");
    /** Blink strikes, switched on and off in the Modes menu now (was its own key). */
    static boolean blinkOn;
    private static int wheelHeld;
    /** Ticks the Dojutsu Wheel key must be held to open the wheel; a shorter tap is your eye's power. */
    private static final int WHEEL_HOLD = 6;
    /** Grab this soon after being hit is the Combo Breaker. */
    private static final int BREAKER_AFTER_HIT = 10;
    private static final int GLFW_KEY_Z = 90;
    private static final KeyMapping GRAB = new KeyMapping("key.ninjatools.grab", GLFW_KEY_Z, "key.categories.ninjatools");
    private static final int GLFW_KEY_H = 72;
    private static final KeyMapping FLICKER = new KeyMapping("key.ninjatools.flicker", GLFW_KEY_H, "key.categories.ninjatools");
    /** Off until the attack key is released, so holding attack (heavy punch charge) doesn't blink again. */
    private static boolean blinkArmed = true;
    /** Client copy of KuramaSweep's cooldown (sneak + M1 punches normally until then). */
    private static long armSweepReady;
    /** The attack key was let go since the last whoosh (HitSounds.swing). */
    private static boolean swingArmed = true;
    private static final int DASH_COOLDOWN = 14;
    private static final int STEP_COOLDOWN = 5;
    private static int dashCooldown;
    private static int stepCooldown;
    /** One air chakra dash and one air ninja step until you land again. */
    private static boolean airDashUsed;
    private static boolean airStepUsed;
    /**
     * Storm-style dash. Forward: a chakra dash that homes in on the enemy in front of you (into the air too) and stops
     * right in front of them, or flies straight where you look if nobody's there. Back or sideways: a quick ninja step.
     * Speeds scale with your real movement speed, so it always outruns your running (Gates, Speed, cloak).
     */
    private static int dashTicksLeft;
    /** Dynamic Entry in flight: who you're flying at, and ticks left before you give up. */
    private static LivingEntity entryTarget;
    private static int entryTicks;
    /** Wall kicks this time in the air, and when the last one was (client ticks). */
    private static int wallKicks;
    /** Client tick the fist became fully recharged, -1 while it isn't. */
    private static int fistFullSince = -1;
    /**
     * Rising Thunder Fist: its own key. Press it: a quick lunge at whoever you face, then the rising uppercut. Click at
     * the same moment as the key (a tick either way) and it's electric.
     */
    private static final KeyMapping RISING = new KeyMapping("key.ninjatools.rising", com.mojang.blaze3d.platform.InputConstants.Type.MOUSE,
            3, "key.categories.ninjatools");
    private static int crouchDashUntil = -1000;
    private static int crouchDashStart = -1000;
    private static boolean fistElectric;
    private static LivingEntity fistTarget;
    private static int lastAttackClick = -1000;
    private static final int CROUCH_DASH_TICKS = 3;
    private static final double CROUCH_DASH_SPEED = 0.9D;
    private static final double FIST_AIM_RANGE = 7.0D;

    /** Dragon Rise and Leaf Tornado on the client: cooldowns as the server's, the tornado's flight (until, height). */
    private static int dragonReadyTick;
    private static int tornadoReadyTick;
    private static int tornadoUntil = -1000;
    private static double tornadoY;
    private static final double DRAGON_UP = 1.0D;
    private static final double DRAGON_FORWARD = 0.25D;
    private static LivingEntity tornadoTarget;

    private static int leafMotionKind = -1;
    private static int leafMotionStart;
    private static int leafMotionUntil = -1000;

    /** Movement starts only after the server accepts the move; STOP also handles interruption. */
    static void leafKickMotion(int kind, int ticks) {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        leafMotionKind = kind;
        leafMotionStart = clientTicks;
        leafMotionUntil = kind < 0 ? -1000 : clientTicks + ticks;
        tornadoUntil = kind == LeafKicks.TORNADO ? leafMotionUntil : -1000;
        tornadoTarget = null;
        if (player != null && kind == LeafKicks.RISE) {
            LivingEntity t = aimedTarget(player, 4.0D, 0.5D);
            Vec3 dir = t != null ? t.m_20182_().m_82546_(player.m_20182_()) : player.m_20154_();
            tornadoDir = new Vec3(dir.f_82479_, 0.0D, dir.f_82481_);
            tornadoDir = tornadoDir.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : tornadoDir.m_82541_();
        }
        if (player != null && kind == LeafKicks.TORNADO) {
            tornadoY = player.m_20186_() + (player.m_20096_() ? 0.5D : 0.0D);
            tornadoTarget = aimedTarget(player, 10.0D, 0.8D);
            // Travel in one straight line (tatsumaki): toward the aimed target if any, else where you look.
            Vec3 dir = tornadoTarget != null ? tornadoTarget.m_20182_().m_82546_(player.m_20182_()) : player.m_20154_();
            tornadoDir = new Vec3(dir.f_82479_, 0.0D, dir.f_82481_);
            tornadoDir = tornadoDir.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : tornadoDir.m_82541_();
        }
    }

    private static Vec3 tornadoDir = Vec3.f_82478_;

    // Pursuit sky run (PursuitChase): 1-3 strides of PursuitChase.STEP ticks, each a hop toward where they'll be.
    private static LivingEntity chaseTarget;
    /** A pursuit is open on this target (you just launched them) until pursuitOpenUntil: any attack is the pursuit. */
    private static LivingEntity pursuitOpen;
    private static int pursuitOpenUntil = -1000;
    private static int chaseSteps, chaseUntil = -1000, chaseStart;

    static void chase(int target, int steps, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        LocalPlayer player = mc.f_91074_;
        if (steps == PursuitChase.OPEN) {
            pursuitOpen = mc.f_91073_ != null && mc.f_91073_.m_6815_(target) instanceof LivingEntity l ? l : null;
            pursuitOpenUntil = clientTicks + ticks;
            return;
        }
        if (steps == PursuitChase.STOP || player == null || mc.f_91073_ == null) {
            if (player != null && chaseTarget != null && clientTicks <= chaseUntil + 3) {
                // Arrived (or ran out): match their motion so the hold and the next punch line up.
                Vec3 tv = chaseTarget.m_20184_();
                player.m_20334_(tv.f_82479_, Math.max(-0.1D, tv.f_82480_), tv.f_82481_);
                player.m_183634_();
            }
            chaseTarget = null; chaseUntil = -1000;
            return;
        }
        chaseTarget = mc.f_91073_.m_6815_(target) instanceof LivingEntity l ? l : null;
        chaseSteps = Math.max(1, steps); chaseStart = clientTicks; chaseUntil = clientTicks + ticks + 2;
    }

    private static void tickChase(LocalPlayer player) {
        LivingEntity t = chaseTarget;
        if (t == null) return;
        if (clientTicks > chaseUntil || !t.m_6084_() || stunTicks > 0) { chaseTarget = null; return; }
        int age = clientTicks - chaseStart;
        int step = age / PursuitChase.STEP, inStep = age % PursuitChase.STEP;
        if (step >= chaseSteps) {
            // Past the last stride: hang where you are until the server's strike.
            Vec3 v = player.m_20184_();
            player.m_20334_(v.f_82479_ * 0.3D, Math.max(-0.05D, v.f_82480_ * 0.3D), v.f_82481_ * 0.3D);
            player.m_183634_();
            return;
        }
        // Re-aimed EVERY tick so the run always ends on them: where they'll be when it ends, from how they've been
        // moving on screen (position change, not the velocity field, which is unreliable for other entities), plus
        // ~2 ticks because what you see of them lags the server a little.
        int left = chaseSteps * PursuitChase.STEP - age;
        Vec3 tv = new Vec3(t.m_20185_() - t.f_19790_, t.m_20186_() - t.f_19791_, t.m_20189_() - t.f_19792_);
        double n = left + 2;
        Vec3 tp = t.m_20182_().m_82549_(tv.m_82490_(n));
        if (!t.m_20096_()) tp = tp.m_82520_(0.0D, -0.04D * n * n * 0.5D, 0.0D);
        tp = new Vec3(tp.f_82479_, Math.max(tp.f_82480_, t.m_20186_() - 3.0D), tp.f_82481_);
        Vec3 side = new Vec3(player.m_20185_() - tp.f_82479_, 0.0D, player.m_20189_() - tp.f_82481_);
        side = side.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : side.m_82541_();
        Vec3 aim = tp.m_82520_(side.f_82479_ * 1.3D, t.m_20206_() * 0.15D, side.f_82481_ * 1.3D);
        Vec3 per = aim.m_82546_(player.m_20182_()).m_82490_(1.0D / Math.max(1, left));
        // A hop per stride: up at the push-off, level, then down onto the next foothold (adds up to zero).
        double hop = inStep == 0 ? 0.18D : inStep == PursuitChase.STEP - 1 ? -0.18D : 0.0D;
        player.m_20334_(per.f_82479_, per.f_82480_ + hop, per.f_82481_);
        player.m_183634_();
    }

    private static void tickTornado(LocalPlayer player) {
        if (clientTicks > leafMotionUntil || leafMotionKind < 0) return;
        if (stunTicks > 0) { leafKickMotion(-1, 0); return; }
        int age = clientTicks - leafMotionStart;
        if (leafMotionKind == LeafKicks.RISE) {
            // Rising kick: shoot up ~3.5 blocks spinning, drifting toward who you were punching, then hang a moment.
            Vec3 v = player.m_20184_();
            if (age < 8) {
                double up = 0.62D - age * 0.06D;
                Vec3 flat = tornadoDir.m_82490_(age < 4 ? 0.12D : 0.04D);
                player.m_20334_(flat.f_82479_, up, flat.f_82481_);
            } else if (age < 12) {
                player.m_20334_(v.f_82479_ * 0.5D, Math.max(-0.02D, Math.min(0.05D, v.f_82480_)), v.f_82481_ * 0.5D);
            }
            player.m_183634_();
            return;
        }
        if (leafMotionKind == LeafKicks.HURRICANE) {
            // Hang in the air in place for both spins and the roundhouse.
            if (age < 13) {
                Vec3 v = player.m_20184_();
                player.m_20334_(v.f_82479_ * 0.5D, Math.max(-0.02D, Math.min(0.1D, v.f_82480_)), v.f_82481_ * 0.5D);
                player.m_183634_();
            }
            return;
        }
        // Straight line at a steady speed (~6 blocks); caught targets are carried in front by the server.
        double speed = age < 2 ? 0.2D : age >= 16 ? 0.1D : 0.42D;
        Vec3 flat = tornadoDir.m_82490_(speed);
        double dy = Math.max(-0.25D, Math.min(0.25D, (tornadoY - player.m_20186_()) * 0.5D));
        player.m_20334_(flat.f_82479_, dy, flat.f_82481_);
        player.m_183634_();
        // The server sends STOP when the player collides with a wall.
    }

    private static void tickCrouchDash(Minecraft mc, LocalPlayer player) {
        tickTornado(player);
        while (RISING.m_90859_()) {
            boolean free = !LeafKickClient.busy(player) && clientTicks > crouchDashUntil && clientTicks > tornadoUntil && stunTicks <= 0 && mc.f_91080_ == null
                    && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player) && !player.m_5833_();
            if (free && mc.f_91066_.f_92090_.m_90857_()) {
                // Sneak (guard) + key: Dragon Rise, straight up out of the guard.
                if (clientTicks >= dragonReadyTick && Taijutsu.on(player, Taijutsu.DRAGON_RISE)) {
                    dragonReadyTick = clientTicks + 30;
                    Vec3 look = player.m_20154_();
                    Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
                    flat = flat.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : flat.m_82541_().m_82490_(DRAGON_FORWARD);
                    player.m_20334_(flat.f_82479_, DRAGON_UP, flat.f_82481_);
                    NinjaNet.sendAction(NinjaNet.DRAGON_RISE, 0.0F);
                }
                continue;
            }
            if (free && (player.m_20142_() || !player.m_20096_())) {
                // Sprinting or in the air + key: Leaf Tornado.
                if (clientTicks >= tornadoReadyTick && Taijutsu.on(player, Taijutsu.TORNADO)) {
                    tornadoReadyTick = clientTicks + 40;
                    NinjaNet.sendAction(NinjaNet.LEAF_TORNADO, 0.0F);
                }
                continue;
            }
            if (free && Taijutsu.on(player, Taijutsu.RISING_FIST)) {
                crouchDashStart = clientTicks;
                crouchDashUntil = clientTicks + CROUCH_DASH_TICKS;
                fistElectric = clientTicks - lastAttackClick <= 1;
                fistTarget = aimedTarget(player, FIST_AIM_RANGE, 0.7D);
            }
        }
        if (clientTicks > crouchDashUntil) {
            return;
        }
        // Lunge low at them (or where you face), then throw it on arrival or when the lunge ends.
        Vec3 to = fistTarget != null && fistTarget.m_6084_() ? fistTarget.m_20182_().m_82546_(player.m_20182_()) : player.m_20154_();
        Vec3 flat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
        double dist = fistTarget != null ? flat.m_82553_() : 99.0D;
        if (dist > 1.8D && flat.m_165925_() > 1.0E-4D) {
            flat = flat.m_82541_().m_82490_(Math.min(CROUCH_DASH_SPEED, dist - 1.5D));
            player.m_20334_(flat.f_82479_, player.m_20184_().f_82480_, flat.f_82481_);
        }
        if (dist <= 2.2D || clientTicks >= crouchDashUntil) {
            crouchDashUntil = -1000;
            player.m_20334_(player.m_20184_().f_82479_ * 0.2D, player.m_20184_().f_82480_, player.m_20184_().f_82481_ * 0.2D);
            LivingEntity t = fistTarget != null && fistTarget.m_6084_() ? fistTarget : aimedTarget(player, NinjaCombat.RISING_FIST_REACH, 0.7D);
            NinjaNet.sendAction(fistElectric ? NinjaNet.RISING_FIST_ELECTRIC : NinjaNet.RISING_FIST,
                    Float.intBitsToFloat(t == null ? -1 : t.m_19879_()));
            BEAT_LOG.info("Rising Thunder Fist thrown: {}", fistElectric ? "ELECTRIC (click with the key)" : "normal");
        }
    }

    /** Client tick of the last punch thrown at someone; the beat chime plays within BEAT_CUE_AFTER of it. */
    private static int lastPunchClick = -1000;
    /** Last punch thrown at someone from the ground: jump + attack within COMBO_HURRICANE_WINDOW = Leaf Hurricane. */
    private static int lastGroundPunch = -1000;
    private static final int COMBO_HURRICANE_WINDOW = 20;
    /** When the jump key last went down: the combo Leaf Hurricane needs a jump pressed after the ground punch. */
    private static int lastJumpPress = -1000;
    private static boolean jumpWasDown;
    private static final int BEAT_CUE_AFTER = 20;
    /** Ticks left of the blue beat flash under the crosshair spot (the electric window). */
    private static int beatFlash;
    /** A super's screen (NinjaNet.SuperFx): which, and ticks left. */
    private static int superFxKind;
    private static int superFxTicks;
    private static final java.util.Random SUPER_RANDOM = new java.util.Random();

    private static int superFxTotal = 1;

    static void superFx(int kind, int ticks) {
        superFxKind = kind;
        superFxTicks = ticks;
        superFxTotal = Math.max(1, ticks);
    }

    /**
     * 0: the power-up freeze, the screen dimmed. 1: the super's backdrop, a see-through green wash with light streaks
     * racing up (see-through enough to keep the fight in view).
     */
    private static void drawSuperFx(GuiGraphics g) {
        if (superFxTicks <= 0) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        if (superFxKind == 0) {
            g.m_280509_(0, 0, w, h, 0x70000010);
            return;
        }
        if (superFxKind == 2) {
            // A blinding white flash fading out (a huge blast going off).
            int a = (int) (0xD0 * Math.min(1.0F, superFxTicks / (float) superFxTotal));
            g.m_280509_(0, 0, w, h, (a << 24) | 0xF4FAFF);
            return;
        }
        g.m_280509_(0, 0, w, h, 0x4A1FA040);
        long t = clientTicks;
        for (int i = 0; i < 40; i++) {
            SUPER_RANDOM.setSeed(i * 7919L);
            int x = SUPER_RANDOM.nextInt(Math.max(1, w));
            int len = 20 + SUPER_RANDOM.nextInt(Math.max(1, h / 3));
            int speed = 8 + SUPER_RANDOM.nextInt(10);
            int y = h - (int) ((t * speed + SUPER_RANDOM.nextInt(h + len)) % (h + len));
            int alpha = 0x30 + SUPER_RANDOM.nextInt(0x40);
            g.m_280509_(x, y, x + 1 + SUPER_RANDOM.nextInt(2), y + len, (alpha << 24) | 0xDDFFDD);
        }
    }
    /** A too-early click whiffed since the last punch: the next one can't be an electric. */
    private static boolean whiffedSincePunch;

    /** A barehanded click that would punch someone (crosshair on them, or the bigger M1 hitbox finds them). */
    private static boolean punchTarget(Minecraft mc, LocalPlayer player) {
        return NinjaCombat.enabled.get() && NinjaCombat.barehanded(player) && chargeTicks <= 0
                && (mc.f_91077_ != null && mc.f_91077_.m_6662_() == HitResult.Type.ENTITY
                    || aimedTarget(player, player.getEntityReach() + NinjaCombat.reach(player, M1_EXTRA_REACH),
                            M1_ASSIST_DOT - 0.02D * NinjaCombat.gates(player)) != null);
    }

    /**
     * No mashing: a punch before the fist is back (the attack indicator) whiffs and starts its recharge over, and
     * spoils the next electric. true = whiffed (the click is cancelled).
     */
    /** A sword/punch click made slightly before ready (clientTicks), -1 = none. */
    private static int swordQueuedAt = -1;
    private static int punchQueuedAt = -1;
    /** A queued sword click lasts this long (the recharge is ~9 ticks, so a fresh one always comes out). */
    private static final int SWORD_QUEUE_TICKS = 12;
    /** Barehanded M1 input buffer window: early clicks fire cleanly the instant your punch cadence is ready. */
    private static final int PUNCH_QUEUE_TICKS = 6;

    /** Every client tick: a buffered sword or barehanded click swings the instant recharge is ready. */
    private static void tickSwordQueue(Minecraft mc, LocalPlayer player) {
        if (swordQueuedAt >= 0) {
            if (player == null || mc.f_91080_ != null || !Kenjutsu.holding(player) || clientTicks - swordQueuedAt > SWORD_QUEUE_TICKS) {
                swordQueuedAt = -1;
            } else if (player.m_36403_(0.5F) >= NinjaCombat.CLIENT_MASH_MIN_STRENGTH) {
                BEAT_LOG.info("sword queued click swings: {}t after the click", clientTicks - swordQueuedAt);
                swordQueuedAt = -1;
                KeyMapping.m_90835_(mc.f_91066_.f_92096_.getKey());
            }
        }
        if (punchQueuedAt >= 0) {
            if (player == null || mc.f_91080_ != null || !NinjaCombat.barehanded(player) || Kenjutsu.holding(player)
                    || chargeTicks > 0 || stunTicks > 0 || clientTicks - punchQueuedAt > PUNCH_QUEUE_TICKS) {
                punchQueuedAt = -1;
            } else if (player.m_36403_(0.5F) >= NinjaCombat.BAREHAND_MIN_STRENGTH) {
                punchQueuedAt = -1;
                if (punchTarget(mc, player)) {
                    KeyMapping.m_90835_(mc.f_91066_.f_92096_.getKey());
                }
            }
        }
    }

    private static boolean mashGate(Minecraft mc, LocalPlayer player, InputEvent.InteractionKeyMappingTriggered event) {
        if (!punchTarget(mc, player)) {
            return false;
        }
        boolean sword = Kenjutsu.holding(player);
        float minStr = sword ? NinjaCombat.CLIENT_MASH_MIN_STRENGTH : NinjaCombat.BAREHAND_MIN_STRENGTH;
        if (player.m_36403_(0.5F) >= minStr) {
            return false;
        }
        // Buffer early clicks cleanly instead of punishing with a whiff reset.
        if (sword) {
            if (swordQueuedAt < 0) {
                BEAT_LOG.info("sword click queued: {}t after the last swing, fist {}", clientTicks - lastPunchClick,
                        String.format("%.2f", player.m_36403_(0.0F)));
            }
            swordQueuedAt = clientTicks;
        } else {
            punchQueuedAt = clientTicks;
        }
        event.setSwingHand(false);
        event.setCanceled(true);
        return true;
    }
    private static final org.apache.logging.log4j.Logger BEAT_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/beat");

    /** The electric beat, seen in any camera view: a blue bar under the middle of the screen while the window is open. */
    private static void drawBeat(GuiGraphics g) {
        Minecraft mc = Minecraft.m_91087_();
        int cx = mc.m_91268_().m_85445_() / 2;
        int y = mc.m_91268_().m_85446_() / 2 + 14;
        if (beatFlash <= 0) {
            return;
        }
        int half = 6 + beatFlash * 2;
        int alpha = Math.min(255, 90 + beatFlash * 30);
        g.m_280509_(cx - half - 1, y - 1, cx + half + 1, y + 4, (alpha << 24) | 0xFFFFFF);
        g.m_280509_(cx - half, y, cx + half, y + 3, (alpha << 24) | 0x40B8FF);
    }
    private static long wallKickTick = -1000L;
    private static final int MAX_WALL_KICKS = 3;
    private static final double WALL_KICK_PUSH = 0.6D;
    private static final double WALL_KICK_UP = 0.62D;
    private static final int ENTRY_MAX_TICKS = 20;
    /** Dynamic Entry: slowest horizontal speed (blocks/tick) that still counts as running, the aim cone, the
     * cooldown (as the server's, so you don't fly off for nothing), ticks against a wall before giving up. */
    private static final double ENTRY_MIN_SPEED = 0.17D;
    private static final double ENTRY_AIM_DOT = 0.85D;
    private static final int ENTRY_COOLDOWN_TICKS = 40;
    private static int entryReadyTick;
    private static int entryStuck;
    private static final org.apache.logging.log4j.Logger ENTRY_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/entry");
    private static final double ENTRY_SPEED = 1.4D;
    private static LivingEntity dashTarget;
    private static double dashX;
    private static double dashY;
    private static double dashZ;
    private static double dashSpeed;
    private static final int CHAKRA_DASH_TICKS = 18;
    /** The no-target chakra dash: steered by where you look, your speed carried out of it. */
    private static final int STRAIGHT_DASH_TICKS = 10;
    private static boolean chakraStraight;
    private static boolean stepMode;
    private static boolean sidewalking;
    private static int sidewalkTicks;
    private static float dashCurve;
    private static double dashStartDist;
    private static double stepStrafe;
    private static double stepOrbitDist;
    private static int dashElapsed;
    private static int dashHops;
    /** Arrived next to them: next tick you stop (or move with them, in the air) instead of flying on past. */
    private static LivingEntity dashBrake;
    private static final int STEP_TICKS = 4;
    private static final int SIDEWALK_MAX_TICKS = 18;
    private static final double CHAKRA_DASH_SPEED = 1.65D;
    private static final double CHASE_DASH_SPEED = 3.4D;
    private static final double STEP_SPEED = 0.82D;
    private static final double SIDEWALK_SPEED = 0.44D;
    private static final double MAX_DASH_SPEED = 5.5D;
    /** Flash Step (Lightning Chakra Mode): dash speed multiplier, and how far past the normal top speed it may go. */
    private static final double FLASH_STEP_SPEED = 1.55D;
    private static final double FLASH_STEP_MAX = 1.5D;
    private static final double DASH_HOMING_RANGE = 24.0D;
    /** Stop this far from the target's center, ready to punch right into a combo. */
    private static final double DASH_STOP = 1.35D;
    /** Jutsu rush: with a Rasengan or Chidori in hand, M1 at an enemy rushes you into them so the jutsu connects. */
    private static boolean jutsuRush;
    /** Flying Thunder God key: held this many ticks for a kunai rain. */
    private static final int WARP_HOLD = 10;
    private static boolean warpWasDown;
    private static boolean warpUsed;
    private static int warpHeld;
    private static final double JUTSU_RUSH_RANGE = 16.0D;
    /** Closer than this the Rasengan just hits normally (RasenganAssist). */
    private static final double ARM_RASENGAN_MIN = 3.0D;
    private static final org.apache.logging.log4j.Logger ARM_LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/armrasengan");
    /** Bigger M1 hitbox: extra reach past your normal reach, the cone (about 37 degrees), and the step in. */
    private static final double M1_EXTRA_REACH = 1.5D;
    private static final double M1_ASSIST_DOT = 0.8D;
    private static final double M1_STEP_FROM = 2.5D;
    private static final double M1_STEP = 0.45D;
    private static final double JUTSU_RUSH_SPEED = 1.6D;
    private static final double JUTSU_RUSH_STOP = 0.5D;
    /** Air jumps used since leaving the ground. */
    private static int airJumps;
    /** Normally one air jump; at the 8th Gate a whole string of them, higher. */
    private static final int AIR_JUMPS = 1;
    /** Chomei's Insect Wings (seven-tails jinchuriki): more air jumps, and gliding while jump is held. */
    private static final int WING_AIR_JUMPS = 3;
    private static final int WING_AIR_JUMPS_CLOAK = 5;
    private static final double GLIDE_FALL = -0.15D;
    private static final double GLIDE_FALL_CLOAK = -0.08D;
    private static final double GLIDE_PUSH = 0.04D;
    private static int beastTails;
    private static boolean beastCloak;
    private static final int EIGHTH_GATE_AIR_JUMPS = 8;
    /** A ninja's air jump: ~5 blocks up and a push where you look (0.55, ~2 blocks, "BARELY sends you higher"). */
    private static final double AIR_JUMP_POWER = 1.0D;
    private static final double AIR_JUMP_PUSH = 0.45D;
    private static final double EIGHTH_GATE_AIR_JUMP_POWER = 1.4D;
    /** Frog Leap (Toad Sage Mode air jump): up, and forward where you look. */
    private static final double FROG_LEAP_POWER = 1.3D;
    private static final double FROG_LEAP_PUSH = 1.3D;
    /** 8th Gate air jumps also launch you the way you're looking. */
    private static final double EIGHTH_GATE_AIR_JUMP_PUSH = 0.7D;
    /** Set once jump is released while airborne, so the press that started the jump can never count as the second one. */
    private static boolean doubleJumpArmed;
    private static boolean hurricaneUsed;
    private static boolean wasSneakDown;
    private static boolean wasForwardDown;
    /** Hitstun left (ticks), from the server: no dash, slide or clicks. */
    private static int stunTicks;
    /** Sprinting as of last tick: vanilla already stops sprinting on the tick you crouch. */
    private static boolean wasSprinting;
    private static int slideCooldown;
    private static final int SLIDE_COOLDOWN = 30;
    /** Holding attack this long starts a heavy punch; it's fully charged CHARGE_FULL ticks later. */
    private static final int CHARGE_START = 10;
    private static final int CHARGE_FULL = 20;
    private static int chargeTicks;
    private static final int GLFW_KEY_K = 75;
    private static final KeyMapping AWAKEN = new KeyMapping("key.ninjatools.awaken", GLFW_KEY_K, "key.categories.ninjatools");
    private static final int GLFW_KEY_U = 85;
    private static final KeyMapping CHARGE = new KeyMapping("key.ninjatools.charge", GLFW_KEY_U, "key.categories.ninjatools");
    private static boolean wasCharging;
    private static final int GLFW_KEY_M = 77;
    /** Chakra healing (ChakraHeal), for everyone: hold to turn chakra into health. */
    private static final KeyMapping HEAL = new KeyMapping("key.ninjatools.heal", GLFW_KEY_M, "key.categories.ninjatools");
    private static boolean wasHealing;
    /** Client ticks, and the tick you last got hit: tech recovery only makes sense right after being hit. */
    private static int clientTicks;
    private static int lastHurtTick = -1000;
    private static final int TECH_AFTER_HIT = 60;
    private static final int GLFW_KEY_X = 88;
    private static final KeyMapping BREAKER = new KeyMapping("key.ninjatools.breaker", GLFW_KEY_X, "key.categories.ninjatools");
    private static final int GLFW_KEY_Y = 89;
    /** Super: full meter = Ultimate on the enemy in front, half = the next heavy/barrage/Blitz is EX. */
    private static final KeyMapping SUPER = new KeyMapping("key.ninjatools.super", GLFW_KEY_Y, "key.categories.ninjatools");
    private static final int GLFW_KEY_I = 73;
    /** Flying Thunder God: one press, no aiming at the kunai. */
    private static final KeyMapping WARP = new KeyMapping("key.ninjatools.warp", GLFW_KEY_I, "key.categories.ninjatools");
    private static final int GLFW_KEY_SEMICOLON = 59;
    private static final int GLFW_KEY_APOSTROPHE = 39;
    private static final KeyMapping CURSE_MARK = new KeyMapping("key.ninjatools.cursemark", GLFW_KEY_APOSTROPHE, "key.categories.ninjatools");
    private static final int GLFW_KEY_LEFT_BRACKET = 91;
    /** Mode slot 1 (was the Karma key: same binding; with slot 1 empty it still does Karma). */
    private static final KeyMapping KARMA = new KeyMapping("key.ninjatools.karma", GLFW_KEY_LEFT_BRACKET, "key.categories.ninjatools");
    private static final KeyMapping MODE2 = new KeyMapping("key.ninjatools.mode2", 323, "key.categories.ninjatools");
    /** Mode slot 2. Keypad 3 (next to the user's keypad 1 / 2). */
    /** Izanagi; sneak + it = Izanami (any Sharingan worn). GLFW comma. */
    private static final KeyMapping EYE = new KeyMapping("key.ninjatools.eye", 44, "key.categories.ninjatools");
    /** Shadow Clone assist (key right of the Karma one); sneak + it = the clone holds them. */
    private static final KeyMapping CLONE = new KeyMapping("key.ninjatools.clone", 93, "key.categories.ninjatools");
    /** Dojutsu wheel: hold, point, let go (DojutsuWheelScreen). */
    private static final KeyMapping WHEEL = new KeyMapping("key.ninjatools.wheel", GLFW_KEY_SEMICOLON, "key.categories.ninjatools");
    private static final int GLFW_KEY_O = 79;
    /** Kaguya's dimensions (Rinnegan). */
    private static final KeyMapping DIMENSION = new KeyMapping("key.ninjatools.dimension", GLFW_KEY_O, "key.categories.ninjatools");
    private static final KeyMapping LOCK_ON = new KeyMapping("key.ninjatools.lock_on", GLFW_KEY_H, "key.categories.ninjatools");
    private static int meter;
    /** Ultimate hit-stop: tinted screen with cinema bars, then a white flash when the punch lands. */
    private static int slowMoTicks;
    private static int flashTicks;
    /** Caught in a genjutsu (Sharingan counter): red screen with ShinobiCraft's Sharingan spinning in the middle. */
    private static int genjutsuTicks;
    private static final net.minecraft.resources.ResourceLocation SHARINGAN_TEXTURE =
            new net.minecraft.resources.ResourceLocation("narutomod", "textures/item/sharingan.png");
    private static final int FLASH = 6;
    /** Combo counter: hits, client ticks since the last one, and the rating shown once it ends. */
    private static int comboHits;
    private static int comboAge = 1000;
    private static final int COMBO_SHOW = 50;
    private static final int RATING_SHOW = 40;
    private static float shake;

    private NinjaToolsClient() {
    }

    static void init(IEventBus modBus) {
        // Invisible NoAI bats hold our jutsu entities (Rasengan, Rasenshuriken): never drawn, even glowing or to teammates.
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
                net.minecraftforge.client.event.RenderLivingEvent.Pre.class, NinjaToolsClient::hideHolders);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                net.minecraftforge.client.event.RenderLivingEvent.Pre.class, NinjaToolsClient::itachiGear);
        modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.AddLayers.class, NinjaToolsClient::addEdoLayer);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, net.minecraftforge.client.event.RenderPlayerEvent.Pre.class,
                event -> {
                    liftScSage(event.getEntity());
                    TenTailsLook.hideSc(event.getEntity());
                    sharkSkin(event.getEntity());
                    hideLostArm(event.getEntity(), event.getRenderer().m_7200_());
                });
        // A lost arm (LostArm): not drawn in first person either, nor what that hand holds.
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, net.minecraftforge.client.event.RenderArmEvent.class, event -> {
            if (LOST_ARMS.contains(event.getPlayer().m_20148_()) && event.getArm() == event.getPlayer().m_5737_()) {
                event.setCanceled(true);
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, net.minecraftforge.client.event.RenderHandEvent.class, event -> {
            net.minecraft.client.player.LocalPlayer me = Minecraft.m_91087_().f_91074_;
            if (me != null && LOST_ARMS.contains(me.m_20148_()) && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {
                event.setCanceled(true);
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, net.minecraftforge.client.event.RenderPlayerEvent.Post.class,
                event -> {
                    restoreScSage();
                    TenTailsLook.restoreSc();
                    restoreSkin();
                });
        modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.RegisterRenderers.class,
                event -> {
                    event.registerEntityRenderer(EdoTensei.REANIMATED.get(), ReanimatedRenderer::new);
                    event.registerEntityRenderer(FallsOfTruth.DARK_SELF.get(), DarkSelfRenderer::new);
                    event.registerEntityRenderer(GiantTsb.CORE.get(), GiantTsbClient.NoRender::new);
                    event.registerEntityRenderer(EdoTensei.COFFIN.get(), EdoCoffinRenderer::new);
                    rasenshurikenRenderer(event);
                    kirinRenderer(event);
                });
        modBus.addListener(EventPriority.LOWEST, false, net.minecraftforge.client.event.RegisterParticleProvidersEvent.class,
                RegularShurikenLook::registerParticles);
        modBus.addListener(EventPriority.LOWEST, false, net.minecraftforge.client.event.RegisterParticleProvidersEvent.class,
                KenjutsuClient::registerParticles);
        modBus.addListener(EventPriority.NORMAL, false, RegisterKeyMappingsEvent.class, event -> {
            event.register(OPEN_MENU);
            event.register(WHEEL);
            event.register(CURSE_MARK);
            event.register(KARMA);
            event.register(MODE2);
            event.register(EYE);
            event.register(DASH);
            event.register(BARRAGE);
            event.register(SIX_PATHS);
            event.register(SHOOT_BALL);
            event.register(BLINK);
            event.register(FLICKER);
            event.register(GRAB);
            event.register(BREAKER);
            event.register(CLONE);
            event.register(RISING);
            event.register(SUPER);
            event.register(WARP);
            event.register(DIMENSION);
            event.register(AWAKEN);
            event.register(CHARGE);
            event.register(HEAL);
            event.register(LOCK_ON);
        });
        Afterimages.init();
        OrbClient.init();
        AnimTrace.init();
        TsukuyomiClient.init();
        KotoClient.init();
        ChakraArmsClient.init();
        BaryonClient.init(modBus);
        FlowClient.init();
        WaterSpiralClient.init();
        BlueCatClient.init();
        VolcanoClient.init();
        GyukiClient.init();
        BoilRamClient.init();
        AcidFloodClient.init();
        ScaleDiveClient.init();
        RasenganTrailClient.init();
        ChidoriLook.init();
        TenTailsLook.init();
        GiantTsbClient.init();
        ThunderFistClient.init();
        LeafKickClient.init();
        RasenganChidoriClient.init();
        ParentChildClient.init();
        FtgClient.init();
        // NydoMoves.init(); // animations removed 4.204.1 (user hated them)
        NunobokoClient.init();
        DivineTreeClient.init();
        WoodDragonClient.init();
        AirSliceClient.init();
        KuramaSweepClient.init();
        FlickerClient.init();
        ClashClient.init();
        IndraClient.init();
        RasenshurikenClient.init();
        HeavenlyClient.init();
        UltraBallClient.init();
        SusanooHandClient.init();
        MountainCleaverClient.init();
        TwinBladeSpinClient.init();
        MadaraUltClient.init();
        FlipClient.init();
        TornadoClient.init();
        BorutoClient.init(modBus);
        // Jutsu bar / pouch / dial / wheels / right-click cast REMOVED 2026-11-12 (user: "remove all this shit back to how
        // it was"): JutsuBarClient is no longer initialised; releases are held in hand as before (ShinobiCraft's keys).
        ByakugoClient.init(modBus);
        GoemonClient.init();
        YinYangClient.init();
        YinYangEclipseClient.init();
        ElementPackClient.init();
        EyeSlotsClient.init(modBus);
        KamuiClient.init();
        WaterWalkClient.init();
        ModesWheel.init();
        DimensionWheel.init();
        LockOnClient.init();
        JutsuHud.init();
        InfiniteTsukuyomiClient.init();
        MoonClient.init(modBus);
        MinecraftForge.EVENT_BUS.addListener(NinjaToolsClient::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(NinjaToolsClient::onClickInput);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, NinjaToolsClient::onRenderGui);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ViewportEvent.ComputeCameraAngles.class,
                NinjaToolsClient::onCameraAngles);
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        LockOnClient.tick(mc, LOCK_ON);
        // Tap the menu key: the menu; hold it: the Modes wheel (ModesWheel).
        ModesWheel.tick(mc, OPEN_MENU, () -> mc.m_91152_(TabScreen.open(TabScreen.lastTab)), 0);
        // Mode keys: tap = transform (on / next stage, sneak = off), hold = the modes wheel to SELECT that slot's mode.
        ModesWheel.tick(mc, KARMA, () -> {
            if (mc.f_91074_ != null) {
                NinjaNet.sendAction(NinjaNet.MODE_KEY, mc.f_91074_.m_6144_() ? 2.0F : 0.0F);
            }
        }, 0);
        ModesWheel.tick(mc, MODE2, () -> {
            if (mc.f_91074_ != null) {
                NinjaNet.sendAction(NinjaNet.MODE_KEY, mc.f_91074_.m_6144_() ? 3.0F : 1.0F);
            }
        }, 1);
        while (CURSE_MARK.m_90859_()) {
            if (mc.f_91074_ != null) {
                NinjaNet.sendAction(NinjaNet.CURSEMARK, 0.0F);
            }
        }
        while (EYE.m_90859_()) {
            if (mc.f_91074_ != null) {
                NinjaNet.sendAction(NinjaNet.EYE, 0.0F);
            }
        }
        CooldownHud.tick(mc);
        while (WHEEL.m_90859_()) {
            if (mc.f_91074_ != null && mc.f_91080_ == null) {
                mc.m_91152_(new DojutsuWheelScreen(WHEEL));
            }
        }
        if (struggleTicks > 0) {
            struggleTicks--;
            if (struggleTicks == 0) {
                afterStruggleTicks = AFTER_STRUGGLE;
            }
        }
        if (afterStruggleTicks > 0) {
            afterStruggleTicks--;
        }
        tickCurseFade();
        if (!DOWNED.isEmpty() && mc.f_91073_ != null) {
            for (java.util.Iterator<java.util.Map.Entry<Integer, Integer>> it = DOWNED.entrySet().iterator(); it.hasNext(); ) {
                java.util.Map.Entry<Integer, Integer> e = it.next();
                net.minecraft.world.entity.Entity ent = mc.f_91073_.m_6815_(e.getKey());
                boolean over = e.getValue() <= 1;
                e.setValue(e.getValue() - 1);
                if (ent instanceof net.minecraft.world.entity.player.Player p) {
                    p.setForcedPose(over ? null : net.minecraft.world.entity.Pose.SWIMMING);
                }
                if (over) {
                    it.remove();
                }
            }
        }
        if (slowMoTicks > 0) {
            slowMoTicks--;
        }
        if (flashTicks > 0) {
            flashTicks--;
        }
        if (genjutsuTicks > 0) {
            genjutsuTicks--;
        }
        if (dashCooldown > 0) {
            dashCooldown--;
        }
        if (stepCooldown > 0) {
            stepCooldown--;
        }
        LocalPlayer player = mc.f_91074_;
        // A real press of the jump key (not just being off the ground: hit-stop and knocks lift you too).
        boolean jumpDown = mc.f_91066_.f_92089_.m_90857_();
        boolean jumpJustPressed = jumpDown && !jumpWasDown && mc.f_91080_ == null;
        if (jumpJustPressed) {
            lastJumpPress = clientTicks;
            if (player != null && dashTicksLeft > 0 && !stepMode && !jutsuRush && dashElapsed >= 2) {
                cancelDash(player, true);
            } else if (player != null && (stepMode || sidewalking)) {
                stopStep(player, false);
            }
        }
        jumpWasDown = jumpDown;
        // (Karma Stage 3 float removed 2026-11-12, user: "the flight mode of karma ... just remove it"; karmaFloat unused.)
        if (player != null && player.m_20096_()) {
            airDashUsed = false;
            airStepUsed = false;
            airJumps = 0;
            wallKicks = 0;
            doubleJumpArmed = false;
            hurricaneUsed = false;
        }
        if (player != null && player.m_6144_()) {
            if (dashTicksLeft > 0 && !stepMode && !jutsuRush && dashElapsed >= 2) {
                cancelDash(player, false);
            } else if (stepMode || sidewalking) {
                // Tekken SS-Block / Backdash-cancel-block: instant grounded stop straight into Guard.
                stopStep(player, true);
            }
        }
        if (player != null) {
            tickDash(player);
            tickSidewalk(mc, player);
            tickEntry(player);
            doubleJump(mc, player);
            tickChase(player);
            glide(mc, player);
            if (stunTicks > 0) {
                stunTicks--;
            }
            tickCrouchDash(mc, player);
            slide(mc, player);
            parryTap(mc, player);
        }
        while (DASH.m_90859_()) {
            if (player != null) {
                dash(mc, player);
            }
        }
        while (BARRAGE.m_90859_()) {
            if (player != null && NinjaCombat.enabled.get()) {
                NinjaNet.sendAction(NinjaNet.BARRAGE, 0.0F);
            }
        }
        while (SIX_PATHS.m_90859_()) {
            if (player != null) {
                NinjaNet.sendAction(NinjaNet.SIXPATHS, player.m_6144_() ? 1.0F : 0.0F);
            }
        }
        while (BLINK.m_90859_()) {
            if (player != null) {
                blinkOn = !blinkOn;
                mc.f_91065_.m_93063_(Component.m_237113_(blinkOn ? "Blink strikes ON" : "Blink strikes OFF")
                        .m_130940_(blinkOn ? ChatFormatting.GOLD : ChatFormatting.GRAY), false);
            }
        }
        if (!mc.f_91066_.f_92096_.m_90857_()) {
            blinkArmed = true;
            swingArmed = true;
        }
        comboAge++;
        if (beatFlash > 0) {
            beatFlash--;
        }
        if (superFxTicks > 0) {
            superFxTicks--;
        }
        // When the attack indicator filled up (the electric beat starts there).
        if (player != null) {
            if (player.m_36403_(0.0F) >= 1.0F) {
                if (fistFullSince < 0) {
                    fistFullSince = clientTicks;
                }
            } else {
                fistFullSince = -1;
            }
        }
        if (mc.f_91073_ != null) {
            tickSensing(player);
        }
        clientTicks++;
        tickSwordQueue(mc, player);
        if (player != null && player.f_20916_ >= 9) {
            lastHurtTick = clientTicks;
        }
        while (AWAKEN.m_90859_()) {
            if (player != null && NinjaCombat.enabled.get()) {
                NinjaNet.sendAction(NinjaNet.AWAKEN, player.m_6144_() ? 1.0F : 0.0F);
            }
        }
        boolean charging = player != null && CHARGE.m_90857_() && mc.f_91080_ == null && NinjaCombat.enabled.get();
        if (charging != wasCharging) {
            wasCharging = charging;
            NinjaNet.sendAction(NinjaNet.CHARGE, charging ? 1.0F : 0.0F);
        }
        boolean healing = player != null && HEAL.m_90857_() && mc.f_91080_ == null;
        if (healing != wasHealing) {
            wasHealing = healing;
            NinjaNet.sendAction(NinjaNet.HEAL, healing ? 1.0F : 0.0F);
        }
        tickWarpKey(mc, player);
        while (SUPER.m_90859_()) {
            if (player != null && NinjaCombat.enabled.get()) {
                NinjaNet.sendAction(NinjaNet.SUPER, player.m_6144_() ? 1.0F : 0.0F);
            }
        }
        // Tap = as always; in Ten Tails stage 3, hold = Kaguya's Dimension wheel.
        DimensionWheel.tick(mc, DIMENSION);
        while (CLONE.m_90859_()) {
            if (player != null && NinjaCombat.enabled.get() && stunTicks <= 0) {
                LivingEntity t = aimedTarget(player, 16.0D);
                NinjaNet.sendAction(NinjaNet.CLONE_ASSIST, Float.intBitsToFloat(t == null ? -1 : t.m_19879_()));
            }
        }
        while (BREAKER.m_90859_()) {
            if (player != null && NinjaCombat.enabled.get()) {
                NinjaNet.sendAction(NinjaNet.BREAKER, 0.0F);
            }
        }
        while (GRAB.m_90859_()) {
            if (player != null && NinjaCombat.enabled.get()) {
                double reach = NinjaCombat.reach(player, NinjaCombat.GRAB_RANGE);
                // The cloak's chakra arm and Hashirama's roots reach further.
                double far = Kits.cloak(player) ? Kits.CHAKRA_ARM_RANGE : Kits.woodSage(player) ? Kits.ROOT_RANGE : 0.0D;
                LivingEntity target = aimedTarget(player, Math.max(reach, far));
                // Sent with no target too: pressed while being grabbed, it's a throw tech.
                NinjaNet.sendAction(NinjaNet.GRAB, Float.intBitsToFloat(target != null ? target.m_19879_() : -1));
                // A grab in the air (an Air Throw) gives your air dash back, to chase them with.
                if (target != null && !player.m_20096_()) {
                    airDashUsed = false;
                }
            }
        }
        while (FLICKER.m_90859_()) {
            if (player != null) {
                // Sent even with nothing aimed at: during an air ambush the server turns it into a meteor kick.
                LivingEntity target = aimedTarget(player, NinjaCombat.reach(player, NinjaCombat.FLICKER_RANGE));
                NinjaNet.sendAction(NinjaNet.FLICKER, Float.intBitsToFloat(target != null ? target.m_19879_() : Integer.MIN_VALUE));
            }
        }
        while (SHOOT_BALL.m_90859_()) {
            if (player != null) {
                NinjaNet.sendAction(NinjaNet.SHOOT, player.m_6144_() ? 1.0F : 0.0F);
            }
        }
        shake = shake < 0.02F ? 0.0F : shake * 0.75F;
        if (player != null) {
            chargeHeavy(mc, player);
        }
    }

    /** With blink strikes on, an attack aimed at an enemy out of reach blinks to it instead of swinging at air. */
    private static void onClickInput(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.m_91087_();
        LocalPlayer player = mc.f_91074_;
        // Hitstun: no attacking or using items (jutsu) until it wears off; mashing a struggle still works.
        if (player != null && stunTicks > 0 && struggleTicks <= 0 && (event.isAttack() || event.isUseItem())) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        if (player != null && afterStruggleTicks > 0 && struggleTicks <= 0 && (event.isAttack() || event.isUseItem())) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        if (!event.isAttack() || player == null || player.m_5833_()) {
            return;
        }
        if (LeafKickClient.busy(player)) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        // One whoosh per press: holding attack (charging a heavy, or over a block) fires this every tick.
        if (swingArmed && chargeTicks <= 0 && struggleTicks <= 0 && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player)) {
            swingArmed = false;
            NinjaNet.sendAction(NinjaNet.SWING, 0.0F);
        }
        if (struggleTicks > 0) {
            player.m_6674_(InteractionHand.MAIN_HAND);
            NinjaNet.sendAction(NinjaNet.MASH, 0.0F);
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        // Rising Thunder Fist: a click with its key (a tick either way) makes it electric; clicks during it don't punch.
        lastAttackClick = clientTicks;
        if (dashTicksLeft > 0 && !stepMode && !jutsuRush && dashElapsed >= 1) {
            cancelDash(player, false);
        } else if (stepMode || sidewalking) {
            // Tekken SS-Attack / SS-Punish: cancel step/sidewalk cleanly right into your strike.
            stopStep(player, true);
        }
        if (clientTicks <= crouchDashUntil) {
            if (clientTicks - crouchDashStart <= 1) {
                fistElectric = true;
            }
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        // Charging a heavy punch: don't start mining a block the camera happens to pass over.
        if (chargeTicks > 0 && mc.f_91077_ != null && mc.f_91077_.m_6662_() == HitResult.Type.BLOCK) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        boolean ras = heldRasengan(player);
        if (ras || Kits.cloak(player)) {
            LivingEntity t = aimedTarget(player, RasenganAssist.ARM_RANGE, 0.75D);
            ARM_LOG.info("click: armed {}, rasengan {}, cloak {}, using item {}, dash {}, target {} at {}", blinkArmed, ras,
                    Kits.cloak(player), player.m_6117_(), dashTicksLeft, t == null ? "none" : t.m_7755_().getString(),
                    t == null ? "-" : String.format("%.1f", player.m_20270_(t)));
        }
        if (!blinkArmed) {
            // Still counted as held from the last punch: the no-mashing rule applies all the same.
            mashGate(mc, player, event);
            return;
        }
        // Complete Kurama mode (KCM2): sneak + M1 at someone within reach = Chakra Arm Sweep (KuramaSweep); on its
        // cooldown, or with a jutsu in hand, or with nobody there, it's a normal punch.
        // Shift read from the key itself: the player's sneaking flag only updates in its tick, AFTER clicks are handled,
        // so Shift pressed together with the click used to count as not sneaking (4.305, user: "input really inconsistent").
        boolean shiftDown = player.m_6144_() || mc.f_91066_.f_92090_.m_90857_();
        if (shiftDown && Kits.cloak(player)) {
            LivingEntity seen = aimedTarget(player, KuramaSweep.REACH, 0.75D);
            ARM_LOG.info("sneak click: kcm2 {}, cooldown {}t, dash {}, jutsu {}, barehanded {}, target {}", Kits.kcm2(player),
                    Math.max(0L, armSweepReady - clientTicks), dashTicksLeft, heldRasengan(player) || heldJutsu(player),
                    NinjaCombat.barehanded(player), seen == null ? "none within 6" : String.format("%.1f", player.m_20270_(seen)));
        }
        if (shiftDown && clientTicks >= armSweepReady && dashTicksLeft <= 0 && Kits.kcm2(player)
                && !heldRasengan(player) && !heldJutsu(player) && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player)) {
            LivingEntity target = aimedTarget(player, KuramaSweep.REACH, 0.75D);
            if (target != null) {
                blinkArmed = false;
                armSweepReady = clientTicks + KuramaSweep.COOLDOWN;
                NinjaNet.sendAction(NinjaNet.ARM_SWEEP, Float.intBitsToFloat(target.m_19879_()));
                ARM_LOG.info("click: arm sweep at {}", target.m_7755_().getString());
                // No swing: ShinobiCraft keys things off a swing (its cloak lunge, before it was patched out).
                event.setSwingHand(false);
                event.setCanceled(true);
                return;
            }
        }
        // Holding a Rasengan or Chidori: rush the enemy you aim at so the jutsu in your hand hits them (a Chidori
        // homes in only with a Sharingan on).
        // In a tailed beast cloak a Rasengan goes out on a chakra arm instead, to anyone within arm's reach.
        if (heldRasengan(player) && Kits.cloak(player) && dashTicksLeft <= 0) {
            LivingEntity target = aimedTarget(player, RasenganAssist.ARM_RANGE, 0.75D);
            if (target != null && player.m_20270_(target) > ARM_RASENGAN_MIN) {
                blinkArmed = false;
                NinjaNet.sendAction(NinjaNet.ARM_RASENGAN, Float.intBitsToFloat(target.m_19879_()));
                event.setCanceled(true);
                return;
            }
        }
        if (heldJutsu(player) && dashTicksLeft <= 0) {
            LivingEntity target = aimedTarget(player, JUTSU_RUSH_RANGE, 0.8D);
            if (target != null) {
                blinkArmed = false;
                double fast = Math.max(1.0D, player.m_21133_(Attributes.f_22279_) / 0.1D * 0.6D);
                dashSpeed = Math.min(MAX_DASH_SPEED, JUTSU_RUSH_SPEED * fast);
                if (heldChidori(player) && !Kits.sharingan(player)) {
                    // Chidori without a Sharingan: a straight line at where they stand now; a sidestep makes it miss.
                    Vec3 to = target.m_20182_().m_82546_(player.m_20182_());
                    double dist = Math.max(0.01D, Math.hypot(to.f_82479_, to.f_82481_));
                    dashX = to.f_82479_ / dist;
                    dashY = 0.0D;
                    dashZ = to.f_82481_ / dist;
                    dashTarget = null;
                    jutsuRush = false;
                    dashTicksLeft = Math.min(CHAKRA_DASH_TICKS, (int) Math.ceil((dist + 1.0D) / dashSpeed) + 1);
                } else {
                    dashTarget = target;
                    dashTicksLeft = CHAKRA_DASH_TICKS;
                    jutsuRush = true;
                }
                player.m_5496_(SoundEvents.f_12317_, 0.9F, 0.9F);
                event.setCanceled(true);
                tickDash(player);
                return;
            }
        }
        // Mid-combo: jump, then attack (within 1 s of a punch thrown from the ground) = Leaf Hurricane, no double jump needed.
        if (airJumps == 0 && !hurricaneUsed && !player.m_20096_() && clientTicks - lastGroundPunch <= COMBO_HURRICANE_WINDOW
                && lastJumpPress >= lastGroundPunch && Taijutsu.on(player, Taijutsu.HURRICANE)
                && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player) && !LeafKickClient.busy(player)) {
            hurricaneUsed = true;
            blinkArmed = false;
            lastGroundPunch = -1000;
            BEAT_LOG.info("combo Leaf Hurricane rising (jump + attack {}t after a punch)", clientTicks - lastPunchClick);
            NinjaNet.sendAction(NinjaNet.HURRICANE, 1.0F);
            event.setCanceled(true);
            return;
        }
        // Right after a wall kick, attacking an enemy (even well below you) is a Wall Dive at them.
        if (clientTicks - wallKickTick <= NinjaCombat.WALL_DIVE_WINDOW && !player.m_20096_() && NinjaCombat.enabled.get()
                && NinjaCombat.barehanded(player) && Taijutsu.on(player, Taijutsu.WALL_KICK)) {
            LivingEntity target = aimedTarget(player, NinjaCombat.WALL_DIVE_RANGE, 0.85D);
            if (target != null) {
                wallKickTick = -1000L;
                entryStuck = 0;
                blinkArmed = false;
                entryTarget = target;
                entryTicks = ENTRY_MAX_TICKS;
                NinjaNet.sendAction(NinjaNet.WALL_DIVE, Float.intBitsToFloat(target.m_19879_()));
                event.setCanceled(true);
                tickEntry(player);
                return;
            }
        }
        // Sprint-jump attack (no double jump) at an enemy a few blocks away: Dynamic Entry. Running counts even if
        // Minecraft dropped the sprint mid-air; aim only roughly at them.
        Vec3 runV = player.m_20184_();
        boolean running = player.m_20142_() || runV.f_82479_ * runV.f_82479_ + runV.f_82481_ * runV.f_82481_ > ENTRY_MIN_SPEED * ENTRY_MIN_SPEED;
        if (airJumps == 0 && !player.m_20096_() && running && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player)
                && Taijutsu.on(player, Taijutsu.ENTRY)) {
            LivingEntity target = aimedTarget(player, NinjaCombat.reach(player, NinjaCombat.ENTRY_RANGE), ENTRY_AIM_DOT);
            LivingEntity near = target != null ? null : aimedTarget(player, 40.0D, 0.5D);
            ENTRY_LOG.info("try: target {}, sprint {}, speed {}, ready in {}t", target == null ? "none in aim"
                    + (near == null ? "" : String.format(" (nearest ahead %.1f blocks)", player.m_20270_(near))) : target.m_7755_().getString()
                    + String.format(" at %.1f", player.m_20270_(target)), player.m_20142_(),
                    String.format("%.2f", Math.sqrt(runV.f_82479_ * runV.f_82479_ + runV.f_82481_ * runV.f_82481_)), Math.max(0, entryReadyTick - clientTicks));
            if (target != null && clientTicks < entryReadyTick) {
                player.m_5661_(Component.m_237113_("Dynamic Entry ready in " + ((entryReadyTick - clientTicks) / 20 + 1) + "s")
                        .m_130940_(ChatFormatting.GRAY), true);
                target = null;
            }
            if (target != null) {
                entryReadyTick = clientTicks + ENTRY_COOLDOWN_TICKS;
                entryStuck = 0;
                blinkArmed = false;
                // A real flying kick: you fly at them feet first (tickEntry); the server lands the kick on contact.
                entryTarget = target;
                entryTicks = ENTRY_MAX_TICKS;
                NinjaNet.sendAction(NinjaNet.ENTRY, Float.intBitsToFloat(target.m_19879_()));
                event.setCanceled(true);
                tickEntry(player);
                return;
            }
        }
        // After a double jump, the next barehanded attack is a Leaf Hurricane instead of a normal punch.
        if (airJumps > 0 && !hurricaneUsed && !player.m_20096_() && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player)
                && Taijutsu.on(player, Taijutsu.HURRICANE)) {
            hurricaneUsed = true;
            blinkArmed = false;
            NinjaNet.sendAction(NinjaNet.HURRICANE, 0.0F);
            event.setCanceled(true);
            return;
        }
        boolean punch = punchTarget(mc, player);
        if (mashGate(mc, player, event)) {
            return;
        }
        // (Electric "on the beat" combo punches were removed in 4.299.0.)
        if (punch) {
            lastPunchClick = clientTicks;
            if (player.m_20096_()) lastGroundPunch = clientTicks;
            whiffedSincePunch = false;
            boolean holdingBack = mc.f_91066_.f_92087_.m_90857_() && !mc.f_91066_.f_92085_.m_90857_();
            if (holdingBack && !Kenjutsu.holding(player)) {
                NinjaNet.sendAction(NinjaNet.WHIFF, 1.0F);
            }
        }
        // Right after a launch: any attack is the pursuit (unless they're still within a normal punch, or a sword's
        // longer reach: the sword pushes them back, and its normal swings kept turning into pursuits at 3.5 blocks).
        if (pursuitOpen != null && clientTicks <= pursuitOpenUntil && pursuitOpen.m_6084_() && chaseTarget == null
                && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player) && Taijutsu.on(player, Taijutsu.PURSUIT)
                && player.m_20270_(pursuitOpen) > 3.2F + (Kenjutsu.holding(player) ? (float) Kenjutsu.EXTRA_REACH : 0.0F)) {
            BEAT_LOG.info("pursuit click: {} blocks, {}t left in the window", String.format("%.1f", player.m_20270_(pursuitOpen)),
                    pursuitOpenUntil - clientTicks);
            pursuitOpen = null;
            pursue(player);
            event.setCanceled(true);
            return;
        }
        boolean holdingBack = mc.f_91066_.f_92087_.m_90857_() && !mc.f_91066_.f_92085_.m_90857_();
        if (mc.f_91077_ != null && mc.f_91077_.m_6662_() == HitResult.Type.ENTITY) {
            // Smooth forward combo step-in even when crosshair is directly on the target (e.g. while Locked On).
            if (!holdingBack && NinjaCombat.enabled.get() && NinjaCombat.barehanded(player) && !Kenjutsu.holding(player)
                    && mc.f_91077_ instanceof net.minecraft.world.phys.EntityHitResult ehr
                    && ehr.m_82443_() instanceof LivingEntity hitTarget) {
                Vec3 to = hitTarget.m_20182_().m_82546_(player.m_20182_());
                double flat = Math.sqrt(to.f_82479_ * to.f_82479_ + to.f_82481_ * to.f_82481_);
                if (flat > 1.65D) {
                    double step = flat > M1_STEP_FROM ? M1_STEP : 0.28D;
                    Vec3 v = player.m_20184_();
                    player.m_20334_(v.f_82479_ * 0.5D + to.f_82479_ / flat * step, v.f_82480_, v.f_82481_ * 0.5D + to.f_82481_ / flat * step);
                }
            }
            return;
        }
        // Bigger M1 hitbox: a barehanded attack that misses still hits an enemy roughly in front of you, a bit past
        // normal reach, and steps you in so the fight stays up close.
        if (NinjaCombat.enabled.get() && NinjaCombat.barehanded(player)) {
            double range = player.getEntityReach() + NinjaCombat.reach(player, M1_EXTRA_REACH);
            LivingEntity target = aimedTarget(player, range, M1_ASSIST_DOT - 0.02D * NinjaCombat.gates(player));
            if (target != null) {
                blinkArmed = false;
                Vec3 to = target.m_20182_().m_82546_(player.m_20182_());
                double flat = Math.sqrt(to.f_82479_ * to.f_82479_ + to.f_82481_ * to.f_82481_);
                if (!holdingBack && flat > 1.65D) {
                    double step = flat > M1_STEP_FROM ? M1_STEP : 0.28D;
                    Vec3 v = player.m_20184_();
                    player.m_20334_(v.f_82479_ * 0.5D + to.f_82479_ / flat * step, v.f_82480_, v.f_82481_ * 0.5D + to.f_82481_ / flat * step);
                }
                mc.f_91072_.m_105223_(player, target);
                player.m_6674_(InteractionHand.MAIN_HAND);
                taijutsuAnimation(player);
                event.setSwingHand(false);
                event.setCanceled(true);
                return;
            }
        }
        if (!blinkOn) {
            pursue(player);
            return;
        }
        LivingEntity best = aimedTarget(player, NinjaCombat.blinkRange(player));
        if (best == null) {
            pursue(player);
            return;
        }
        blinkArmed = false;
        NinjaNet.sendAction(NinjaNet.BLINK, Float.intBitsToFloat(best.m_19879_()));
        taijutsuAnimation(player);
        event.setCanceled(true);
    }

    /**
     * ShinobiCraft plays its taijutsu attack animation from the attack click (TaijutsuCombat.ClientInput); a click we
     * cancel never reaches it, so ask for the animation the same way it does.
     */
    private static void taijutsuAnimation(LocalPlayer player) {
        try {
            if (TaijutsuCombat.eligible(player) && !player.m_6117_()) {
                ModNetwork.CHANNEL.sendToServer(new C2STaijutsuAttackPacket());
            }
        } catch (RuntimeException ignored) {
            // A ShinobiCraft update changed this: hits still land, just without its animation.
        }
    }

    /** The living entity closest to where you aim (within about 18 degrees), up to range blocks away. */
    private static LivingEntity aimedTarget(LocalPlayer player, double range) {
        return aimedTarget(player, range, 0.95D - 0.02D * NinjaCombat.gates(player));
    }

    /** The living entity closest to where you aim, within the cone given by minDot, up to range blocks away. */
    private static LivingEntity aimedTarget(LocalPlayer player, double range, double minDot) {
        LivingEntity locked = LockOnClient.targetWithin(player, range);
        if (locked != null) {
            return locked;
        }
        Vec3 eye = player.m_20299_(1.0F);
        Vec3 look = player.m_20154_();
        double bestDot = minDot;
        LivingEntity best = null;
        for (LivingEntity e : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(range))) {
            if (holder(e) || e instanceof AnimatedClone) {
                continue;
            }
            if (e == player || !e.m_6084_() || e.m_5833_()) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D).m_82546_(eye);
            double dist = to.m_82553_();
            if (dist > range || dist < 1.0E-3D) {
                continue;
            }
            double dot = to.m_82490_(1.0D / dist).m_82526_(look);
            if (dot > bestDot) {
                bestDot = dot;
                best = e;
            }
        }
        return best;
    }

    /** Barehanded attack at nothing: the server blinks after a target you just launched, if any. */
    private static void pursue(LocalPlayer player) {
        if (NinjaCombat.enabled.get() && NinjaCombat.barehanded(player)) {
            blinkArmed = false;
            NinjaNet.sendAction(NinjaNet.PURSUE, 0.0F);
        }
    }

    static void combo(int hits) {
        comboHits = hits;
        // Landing a hit in the air gives the air dash back: launch, dash, hit, dash, hit.
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player != null && !player.m_20096_()) {
            airDashUsed = false;
        }
        comboAge = 0;
    }

    /** Super meter: a bar right of the hotbar (ShinobiCraft's chakra bar is on the left), two halves (EX), flashing when full (Ultimate). */
    private static void drawMeter(GuiGraphics g) {
        Minecraft mc = Minecraft.m_91087_();
        if (meter <= 0 || mc.f_91074_ == null || !NinjaCombat.enabled.get() || mc.f_91066_.f_92062_) {
            return;
        }
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        int width = 60;
        int x = w / 2 + 91 + 8;
        int y = h - 12;
        g.m_280509_(x - 1, y - 1, x + width + 1, y + 5, 0xC0000000);
        boolean full = meter >= 100;
        boolean flash = full && (mc.f_91074_.f_19797_ / 4) % 2 == 0;
        int color = full ? (flash ? 0xFFFFFF55 : 0xFFFFAA00) : meter >= 50 ? 0xFF55FFFF : 0xFF3399CC;
        g.m_280509_(x, y, x + width * Math.min(meter, 100) / 100, y + 4, color);
        g.m_280509_(x + width / 2, y - 1, x + width / 2 + 1, y + 5, 0xFF000000);
        String label = full ? "ULTIMATE [" + SUPER.m_90863_().getString() + "]" : meter >= 50 ? "EX [" + SUPER.m_90863_().getString() + "]" : "SUPER";
        g.m_280056_(mc.f_91062_, label, x, y - 10, full ? 0xFFAA00 : 0xAAAAAA, true);
    }

    /** The Six Paths Seal gauge: a thin gold and purple bar under the meter, flashing when full. */
    private static void drawSealMeter(GuiGraphics g) {
        Minecraft mc = Minecraft.m_91087_();
        if (sealMeter <= 0 || mc.f_91074_ == null || !NinjaCombat.enabled.get() || mc.f_91066_.f_92062_) {
            return;
        }
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        int width = 60;
        int x = w / 2 + 91 + 8;
        int y = h - 5;
        g.m_280509_(x - 1, y - 1, x + width + 1, y + 3, 0xC0000000);
        boolean full = sealMeter >= 100;
        boolean flash = full && (mc.f_91074_.f_19797_ / 4) % 2 == 0;
        int filled = width * Math.min(sealMeter, 100) / 100;
        g.m_280509_(x, y, x + Math.min(filled, width / 2), y + 2, flash ? 0xFFFFFFFF : 0xFFFFCC33);
        if (filled > width / 2) {
            g.m_280509_(x + width / 2, y, x + filled, y + 2, flash ? 0xFFFFFFFF : 0xFF7733AA);
        }
        g.m_280056_(mc.f_91062_, "SEAL", x + width + 4, y - 3, full ? 0xFFAA00 : 0x888888, true);
    }

    private static String rating(int hits) {
        return hits >= 30 ? "MAX COMBO!!" : hits >= 20 ? "BRUTAL!" : hits >= 12 ? "AMAZING!" : hits >= 8 ? "GREAT!" : hits >= 5 ? "NICE!" : null;
    }

    static void slowMo(int ticks) {
        if (ticks <= 0) {
            flashTicks = FLASH;
        }
        slowMoTicks = Math.max(0, ticks);
    }

    static void genjutsu(int ticks) {
        genjutsuTicks = ticks;
    }

    private static void drawGenjutsu(GuiGraphics g, float partial) {
        if (genjutsuTicks <= 0) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        g.m_280509_(0, 0, w, h, 0xB0400000);
        int size = (int) (h * 0.6F);
        com.mojang.blaze3d.vertex.PoseStack pose = g.m_280168_();
        pose.m_85836_();
        pose.m_252880_(w / 2.0F, h / 2.0F, 0.0F);
        pose.m_252781_(com.mojang.math.Axis.f_252403_.m_252977_((genjutsuTicks - partial) * -15.0F));
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 0.9F);
        g.m_280163_(SHARINGAN_TEXTURE, -size / 2, -size / 2, 0.0F, 0.0F, size, size, size, size);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        pose.m_85849_();
    }

    private static void drawSlowMo(GuiGraphics g) {
        Minecraft mc = Minecraft.m_91087_();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        if (slowMoTicks > 0) {
            g.m_280509_(0, 0, w, h, 0x50102040);
            g.m_280509_(0, 0, w, h / 10, 0xFF000000);
            g.m_280509_(0, h - h / 10, w, h, 0xFF000000);
        }
        if (flashTicks > 0) {
            int alpha = 0xD0 * flashTicks / FLASH;
            g.m_280509_(0, 0, w, h, alpha << 24 | 0xFFFFFF);
        }
    }

    /** "12 HITS" on the right while a combo goes on; when it ends, the rating for a moment. */
    static void meter(int value) {
        meter = value;
    }

    /**
     * Downed players (KO), by entity id, with ticks left: held in the crawl pose with Forge's forced pose, which
     * Minecraft's own pose update leaves alone (setting the pose by hand flickered: it was put back every tick).
     */
    private static final java.util.Map<Integer, Integer> DOWNED = new java.util.HashMap<>();

    static void downed(int entity, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (ticks > 0) {
            DOWNED.put(entity, ticks);
        } else if (DOWNED.remove(entity) != null && mc.f_91073_ != null
                && mc.f_91073_.m_6815_(entity) instanceof net.minecraft.world.entity.player.Player p) {
            p.setForcedPose(null);
        }
    }

    /**
     * Players who are Edo Tensei bodies right now: drawn with the Naruto Expansion addon's Edo Tensei look, its cracks
     * over the skin (EdoCracks' ModelResurrectionCracks, models/imported/edo_cracks.json, edo_cracks_expansion.png) and
     * its Edo Tensei outfit on the body and arms (ItemArmorEdoTensei's ModelEdoTensei, models/imported/edo_outfit.json,
     * edo_outfit.png), every time they're raised or rebuilt.
     */
    private static final java.util.Set<java.util.UUID> EDO = new java.util.HashSet<>();
    private static final net.minecraft.resources.ResourceLocation EDO_CRACKS =
            new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/edo_cracks_expansion.png");
    private static final net.minecraft.resources.ResourceLocation EDO_OUTFIT =
            new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/edo_outfit.png");
    private static ImportedModel edoCracks, edoOutfit;
    private static boolean edoTried;

    /** Curse Mark looks by player entity id, and the last tick each was heard of (the server repeats them). */
    private static final java.util.Map<Integer, int[]> MARKS = new java.util.HashMap<>();
    private static final java.util.Map<String, ImportedModel> MARK_MODELS = new java.util.HashMap<>();
    private static final int MARK_TIMEOUT = 100;

    static void cursemark(int entity, int look) {
        if (look == 0) {
            MARKS.remove(entity);
        } else {
            MARKS.put(entity, new int[] {look, clientTicks});
        }
    }

    /** The mark's model, over the player's own skin, posed with them; its texture holds Form 1 or Form 2. */
    private static void cursemarkLook(net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> parent,
                                      com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, int look) {
        String mark = Cursemark.MARKS[(look - 1) / 2];
        int form = (look - 1) % 2 + 1;
        ImportedModel model = MARK_MODELS.computeIfAbsent(mark, m -> ImportedModel.load("cursemark_" + m));
        if (model == null) {
            return;
        }
        com.mojang.blaze3d.vertex.VertexConsumer out = buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110473_(
                new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/cursemark/" + mark + form + ".png")));
        model.draw("field_78116_c", parent.f_102808_, pose, out, light);
        model.draw("field_178720_f", parent.f_102809_, pose, out, light);
        model.draw("field_78115_e", parent.f_102810_, pose, out, light);
        model.draw("field_178723_h", parent.f_102811_, pose, out, light);
        model.draw("field_178724_i", parent.f_102812_, pose, out, light);
        model.draw("field_178721_j", parent.f_102813_, pose, out, light);
        model.draw("field_178722_k", parent.f_102814_, pose, out, light);
    }

    private static final net.minecraft.resources.ResourceLocation SAGE_ROBE =
            new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/sage_robe.png");
    private static ImportedModel sageRobe;
    private static boolean sageRobeTried;

    /** The Sage Robe (SageRobe) on whoever wears it. */
    private static void sageRobeLook(net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> parent,
                                     com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        if (!sageRobeTried) {
            sageRobeTried = true;
            sageRobe = ImportedModel.load("sage_robe");
        }
        if (sageRobe != null) {
            com.mojang.blaze3d.vertex.VertexConsumer out = buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110473_(SAGE_ROBE));
            sageRobe.draw("field_78115_e", parent.f_102810_, pose, out, light);
            sageRobe.draw("field_178723_h", parent.f_102811_, pose, out, light);
            sageRobe.draw("field_178724_i", parent.f_102812_, pose, out, light);
        }
    }

    private static void edoLook(net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> parent,
                                com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        if (!edoTried) {
            edoTried = true;
            edoCracks = ImportedModel.load("edo_cracks");
            edoOutfit = ImportedModel.load("edo_outfit");
        }
        if (edoCracks != null) {
            com.mojang.blaze3d.vertex.VertexConsumer out = buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110473_(EDO_CRACKS));
            edoCracks.draw("field_78116_c", parent.f_102808_, pose, out, light);
            edoCracks.draw("field_78115_e", parent.f_102810_, pose, out, light);
            edoCracks.draw("field_178723_h", parent.f_102811_, pose, out, light);
            edoCracks.draw("field_178724_i", parent.f_102812_, pose, out, light);
            edoCracks.draw("field_178721_j", parent.f_102813_, pose, out, light);
            edoCracks.draw("field_178722_k", parent.f_102814_, pose, out, light);
        }
        if (edoOutfit != null) {
            com.mojang.blaze3d.vertex.VertexConsumer out = buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110473_(EDO_OUTFIT));
            edoOutfit.draw("field_78115_e", parent.f_102810_, pose, out, light);
            edoOutfit.draw("field_178723_h", parent.f_102811_, pose, out, light);
            edoOutfit.draw("field_178724_i", parent.f_102812_, pose, out, light);
        }
    }

    /**
     * Players in a Jashin ritual, and how far Hidan's curse form has faded in on each (0 to 1; it fades in over about
     * a second and a half, and back out when the ritual ends).
     */
    private static final java.util.Set<java.util.UUID> JASHIN = new java.util.HashSet<>();
    private static final java.util.Map<java.util.UUID, Float> CURSE_FADE = new java.util.HashMap<>();
    private static final net.minecraft.resources.ResourceLocation JASHIN_CURSE =
            new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/jashin_curse.png");

    static void jashinPlayers(java.util.List<java.util.UUID> ids) {
        JASHIN.clear();
        JASHIN.addAll(ids);
        for (java.util.UUID id : ids) {
            CURSE_FADE.putIfAbsent(id, 0.0F);
        }
    }

    private static void tickCurseFade() {
        for (java.util.Iterator<java.util.Map.Entry<java.util.UUID, Float>> it = CURSE_FADE.entrySet().iterator(); it.hasNext(); ) {
            java.util.Map.Entry<java.util.UUID, Float> e = it.next();
            float v = e.getValue() + (JASHIN.contains(e.getKey()) ? 1.0F : -1.0F) / 30.0F;
            if (v <= 0.0F && !JASHIN.contains(e.getKey())) {
                it.remove();
            } else {
                e.setValue(Math.max(0.0F, Math.min(1.0F, v)));
            }
        }
    }

    /** Players who lost an arm (LostArm, from the server): their main arm (and its sleeve) isn't drawn. */
    private static final java.util.Set<java.util.UUID> LOST_ARMS = new java.util.HashSet<>();

    /** Players whose arm grew back from Hashirama Cells: drawn bandaged (bandaged_arm.png on the main arm's sleeve). */
    private static final java.util.Set<java.util.UUID> BANDAGED_ARMS = new java.util.HashSet<>();
    private static final net.minecraft.resources.ResourceLocation BANDAGE =
            new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/bandaged_arm.png");

    static void bandagedArms(java.util.List<java.util.UUID> ids) {
        BANDAGED_ARMS.clear();
        BANDAGED_ARMS.addAll(ids);
    }

    /** The bandages: the main arm's sleeve part (its skin UVs) drawn again in the bandage texture. */
    private static void bandageLook(net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> model,
                                    com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light,
                                    net.minecraft.world.entity.player.Player player) {
        boolean right = player.m_5737_() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        net.minecraft.client.model.geom.ModelPart sleeve = right ? model.f_103375_ : model.f_103374_;
        boolean was = sleeve.f_104207_;
        sleeve.f_104207_ = true;
        sleeve.m_104301_(pose, buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110458_(BANDAGE)), light,
                net.minecraft.client.renderer.texture.OverlayTexture.f_118083_);
        sleeve.f_104207_ = was;
    }

    static void lostArms(java.util.List<java.util.UUID> ids) {
        LOST_ARMS.clear();
        LOST_ARMS.addAll(ids);
    }

    /** f_102811_ rightArm, f_102812_ leftArm, f_103375_ rightSleeve, f_103374_ leftSleeve (visibility is reset every frame). */
    private static void hideLostArm(net.minecraft.world.entity.player.Player player, net.minecraft.client.model.PlayerModel<?> model) {
        if (!LOST_ARMS.contains(player.m_20148_())) {
            return;
        }
        boolean right = player.m_5737_() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        (right ? model.f_102811_ : model.f_102812_).f_104207_ = false;
        (right ? model.f_103375_ : model.f_103374_).f_104207_ = false;
    }

    /** Players in Six Paths Sage Mode: drawn with the Six Paths eyes, and the Six Paths cloak while in Kurama's cloak. */
    private static final java.util.Set<java.util.UUID> SAGE = new java.util.HashSet<>();
    /**
     * Six Paths Sage Mode's look, from the 1.12 Naruto Expansion addon (ItemSixPathsSageMode): its helmet's eyes
     * (sixpaths_eyes.png, a 64x16 head texture on a head and a hat box) in both stages, and in the Kurama cloak stage its
     * golden cloak with the nine magatama (ModelRikudoArmor, models/imported/sixpaths_cloak.json, sixpaths_cloak.png)
     * in place of ShinobiCraft's Kurama cloak (hidden by liftScSage). Both drawn full bright.
     */
    private static final net.minecraft.resources.ResourceLocation SIXPATHS_EYES =
            new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/sixpaths_eyes.png");
    private static final net.minecraft.resources.ResourceLocation SIXPATHS_CLOAK =
            new net.minecraft.resources.ResourceLocation("ninjatools", "textures/entity/sixpaths_cloak.png");
    private static final int FULL_BRIGHT = 0xF000F0;
    private static net.minecraft.client.model.geom.ModelPart sixPathsHead, sixPathsHat;
    private static ImportedModel sixPathsCloak;
    private static boolean sixPathsTried;
    /** Players in Six Paths Sage Mode with the cloak on (stage 2, from the server): only they get the Six Paths cloak. */
    private static final java.util.Set<java.util.UUID> SIXPATHS_CLOAKED = new java.util.HashSet<>();

    /** The player model's pose onto ShinobiCraft's (its generics are for any living entity). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void copyPose(net.minecraft.client.model.HumanoidModel from, net.minecraft.client.model.HumanoidModel to) {
        from.m_102872_(to);
    }

    private static void sixPathsLook(net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> parent,
                                     com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers,
                                     net.minecraft.client.player.AbstractClientPlayer player) {
        if (!sixPathsTried) {
            sixPathsTried = true;
            sixPathsHead = ImportedModel.box(0, 0, -4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, 0.52F, 64.0F, 16.0F);
            sixPathsHat = ImportedModel.box(32, 0, -4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, 0.55F, 64.0F, 16.0F);
            sixPathsCloak = ImportedModel.load("sixpaths_cloak");
        }
        if (sixPathsCloak != null && SIXPATHS_CLOAKED.contains(player.m_20148_())) {
            com.mojang.blaze3d.vertex.VertexConsumer out = buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110473_(SIXPATHS_CLOAK));
            sixPathsCloak.draw("field_78115_e", parent.f_102810_, pose, out, FULL_BRIGHT);
            sixPathsCloak.draw("field_178723_h", parent.f_102811_, pose, out, FULL_BRIGHT);
            sixPathsCloak.draw("field_178724_i", parent.f_102812_, pose, out, FULL_BRIGHT);
            sixPathsCloak.draw("field_178721_j", parent.f_102813_, pose, out, FULL_BRIGHT);
            sixPathsCloak.draw("field_178722_k", parent.f_102814_, pose, out, FULL_BRIGHT);
        }
        com.mojang.blaze3d.vertex.VertexConsumer eyes = buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110473_(SIXPATHS_EYES));
        for (net.minecraft.client.model.geom.ModelPart part : new net.minecraft.client.model.geom.ModelPart[] {sixPathsHead, sixPathsHat}) {
            part.m_104315_(parent.f_102808_);
            part.m_104301_(pose, eyes, FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.f_118083_);
        }
    }

    /** ShinobiCraft's Rasenshuriken drawn by RasenshurikenColours (our mod's renderers register after ShinobiCraft's). */
    @SuppressWarnings("unchecked")
    private static void rasenshurikenRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HolderBat.TYPE.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(AnimatedClone.TYPE.get(), net.narutomod.client.renderer.RenderClone::new);
        event.registerEntityRenderer((net.minecraft.world.entity.EntityType<net.narutomod.entity.EntityRasengan.EC>)
                net.narutomod.registry.ModEntities.RASENGAN.get(), MagnetRasenganRenderer::new);
        event.registerEntityRenderer((net.minecraft.world.entity.EntityType<net.narutomod.entity.EntityChidori.EC>)
                net.narutomod.registry.ModEntities.CHIDORI.get(), ChidoriLook.Renderer::new);
        event.registerEntityRenderer((net.minecraft.world.entity.EntityType<net.narutomod.entity.EntityRasenshuriken.EC>)
                net.narutomod.registry.ModEntities.RASENSHURIKEN.get(), RasenshurikenColours::new);
        // Tailed Beast Bombs in the look of the Ultra-Big Ball Rasengan's orbiting bombs (user, 2026-11-06).
        event.registerEntityRenderer((net.minecraft.world.entity.EntityType<net.minecraft.world.entity.Entity>)
                net.narutomod.registry.ModEntities.TAIL_BEAST_BALL.get(), BijudamaLook::new);
        event.registerEntityRenderer((net.minecraft.world.entity.EntityType<net.minecraft.world.entity.Entity>)
                net.narutomod.registry.ModEntities.SMALL_BIJUDAMA.get(), BijudamaLook::new);
    }

    /**
     * Itachi's Susanoo holds the Totsuka Sword and the Yata Mirror on screen whatever ShinobiCraft did with its hands
     * (its Perfect Susanoo empties both every tick unless you hold its own Totsuka): put in this client's copy right
     * before it's drawn, so every Susanoo of his, the Perfect one too, shows them. ItachiSusanoo keeps them on the
     * server side too. m_8061_ setItemSlot, m_20197_ getPassengers.
     */
    private static void itachiGear(net.minecraftforge.client.event.RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof net.narutomod.entity.EntitySusanooBase sus)) {
            return;
        }
        for (net.minecraft.world.entity.Entity rider : sus.m_20197_()) {
            if (rider instanceof net.minecraft.world.entity.player.Player p && ShisuiMangekyo.wearing(p)) {
                for (net.minecraft.world.entity.EquipmentSlot slot : new net.minecraft.world.entity.EquipmentSlot[] {
                        net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.entity.EquipmentSlot.OFFHAND}) {
                    if (sus.m_6844_(slot).m_41720_() != Shisui.BLADE.get()) {
                        sus.m_8061_(slot, new net.minecraft.world.item.ItemStack(Shisui.BLADE.get()));
                    }
                }
                return;
            }
            if (rider instanceof net.minecraft.world.entity.player.Player p && ItachiSusanoo.wearing(p)) {
                net.minecraft.world.entity.EquipmentSlot main = net.minecraft.world.entity.EquipmentSlot.MAINHAND;
                net.minecraft.world.entity.EquipmentSlot off = net.minecraft.world.entity.EquipmentSlot.OFFHAND;
                if (sus.m_6844_(main).m_41720_() != ItachiSusanoo.TOTSUKA.get()) {
                    sus.m_8061_(main, new net.minecraft.world.item.ItemStack(ItachiSusanoo.TOTSUKA.get()));
                }
                if (sus.m_6844_(off).m_41720_() != ItachiSusanoo.YATA.get()) {
                    sus.m_8061_(off, new net.minecraft.world.item.ItemStack(ItachiSusanoo.YATA.get()));
                }
                return;
            }
        }
    }

    /** ShinobiCraft's Kirin drawn by RenderBlackKirin (black fire for Sasuke's Ultimate, its own look otherwise). */
    @SuppressWarnings("unchecked")
    private static void kirinRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer((net.minecraft.world.entity.EntityType<net.narutomod.entity.EntityKirin.EC>)
                net.narutomod.registry.ModEntities.KIRIN.get(), RenderBlackKirin::new);
    }

    static void sagePlayers(java.util.List<java.util.UUID> ids, java.util.List<java.util.UUID> cloaked) {
        SAGE.clear();
        SAGE.addAll(ids);
        SIXPATHS_CLOAKED.clear();
        SIXPATHS_CLOAKED.addAll(cloaked);
    }

    static void edoPlayers(java.util.List<java.util.UUID> ids) {
        EDO.clear();
        EDO.addAll(ids);
    }

    /**
     * ShinobiCraft draws its own sage eyes from the Sage Mode flag on your Senjutsu scroll (its armor model for the
     * scroll, drawn by one of its player layers). Six Paths Sage Mode sets that flag (so the scroll's jutsus work) but
     * has its own eyes: so while a player in Six Paths Sage Mode is drawn, the flag is lifted off their scrolls (this
     * client's copy), and put back as soon as they're drawn. Nothing but drawing ever sees it missing.
     */
    private static final java.util.Map<net.minecraft.world.item.ItemStack, net.minecraft.nbt.Tag> LIFTED = new java.util.IdentityHashMap<>();
    /** ShinobiCraft Kurama cloaks taken out of a Six Paths player's inventory (this client's copy) while they're drawn. */
    private static final java.util.Map<Integer, net.minecraft.world.item.ItemStack> HIDDEN_CLOAKS = new java.util.HashMap<>();
    private static net.minecraft.world.entity.player.Inventory hiddenFrom;

    private static void liftScSage(net.minecraft.world.entity.player.Player player) {
        restoreScSage();
        if (!SAGE.contains(player.m_20148_())) {
            return;
        }
        net.minecraft.world.entity.player.Inventory inv = player.m_150109_();
        for (int s = 0; s < inv.m_6643_(); s++) {
            net.minecraft.world.item.ItemStack stack = inv.m_8020_(s);
            if (stack.m_41720_() instanceof net.narutomod.item.ItemBijuCloak) {
                // Its cloak is drawn from the inventory (LayerInventoryItem): the Six Paths cloak goes on instead.
                HIDDEN_CLOAKS.put(s, stack);
                hiddenFrom = inv;
                inv.m_6836_(s, net.minecraft.world.item.ItemStack.f_41583_);
                continue;
            }
            if (stack.m_41720_() instanceof net.narutomod.item.ItemSenjutsu.RangedItem && stack.m_41782_()
                    && stack.m_41783_().m_128441_(SC_SAGE_FLAG)) {
                LIFTED.put(stack, stack.m_41783_().m_128423_(SC_SAGE_FLAG));
                stack.m_41783_().m_128473_(SC_SAGE_FLAG);
            }
        }
    }

    private static void restoreScSage() {
        LIFTED.forEach((stack, tag) -> stack.m_41784_().m_128365_(SC_SAGE_FLAG, tag));
        LIFTED.clear();
        if (hiddenFrom != null) {
            HIDDEN_CLOAKS.forEach((slot, stack) -> hiddenFrom.m_6836_(slot, stack));
            HIDDEN_CLOAKS.clear();
            hiddenFrom = null;
        }
    }

    /**
     * Samehada Fusion (SharkForm): a fused player is drawn as ShinobiCraft's fused Kisame. While they're drawn their
     * skin is swapped for its fused texture (laid out like a skin) and put back right after; the fins, which a player
     * model hasn't got, are drawn by the layer from ShinobiCraft's own Kisame model (sharkFins).
     */
    private static final java.util.Set<java.util.UUID> SHARK = new java.util.HashSet<>();
    private static final net.minecraft.resources.ResourceLocation SHARK_SKIN =
            new net.minecraft.resources.ResourceLocation("narutomod", "textures/kisamefinal.png");
    private static java.util.Map<Object, net.minecraft.resources.ResourceLocation> swappedSkins;
    private static net.minecraft.resources.ResourceLocation swappedFrom;

    /** In Samehada Fusion (swims like a shark: no water walking for them). */
    static boolean isShark(java.util.UUID id) {
        return SHARK.contains(id);
    }

    static void sharkPlayers(java.util.List<java.util.UUID> ids) {
        SHARK.clear();
        SHARK.addAll(ids);
    }

    @SuppressWarnings("unchecked")
    private static void sharkSkin(net.minecraft.world.entity.player.Player player) {
        restoreSkin();
        if (!SHARK.contains(player.m_20148_()) || !(player instanceof net.minecraft.client.player.AbstractClientPlayer cp)) {
            return;
        }
        try {
            java.lang.reflect.Method info = net.minecraft.client.player.AbstractClientPlayer.class.getDeclaredMethod("m_108558_");
            info.setAccessible(true);
            Object pi = info.invoke(cp);
            if (pi == null) {
                return;
            }
            java.lang.reflect.Field field = net.minecraft.client.multiplayer.PlayerInfo.class.getDeclaredField("f_105299_");
            field.setAccessible(true);
            java.util.Map<Object, net.minecraft.resources.ResourceLocation> textures =
                    (java.util.Map<Object, net.minecraft.resources.ResourceLocation>) field.get(pi);
            swappedFrom = textures.put(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN, SHARK_SKIN);
            swappedSkins = textures;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            swappedSkins = null;
        }
    }

    private static void restoreSkin() {
        if (swappedSkins == null) {
            return;
        }
        if (swappedFrom != null) {
            swappedSkins.put(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN, swappedFrom);
        } else {
            swappedSkins.remove(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN);
        }
        swappedSkins = null;
        swappedFrom = null;
    }

    private static net.narutomod.client.model.ModelKisameHoshigaki<?> sharkModel;

    /** The fused Kisame's fins (ShinobiCraft's model, only the fins drawn: the rest of the body is the skin swap). */
    private static void sharkFins(net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> parent,
                                  com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers,
                                  int light) {
        try {
            if (sharkModel == null) {
                sharkModel = new net.narutomod.client.model.ModelKisameHoshigaki<>(
                        net.narutomod.client.model.ModelKisameHoshigaki.createBodyLayer().m_171564_());
                for (String part : new String[] {"hair", "fin", "rightFin", "leftFin"}) {
                    java.lang.reflect.Field f = net.narutomod.client.model.ModelKisameHoshigaki.class.getDeclaredField(part);
                    f.setAccessible(true);
                    ((net.minecraft.client.model.geom.ModelPart) f.get(sharkModel)).f_104207_ = !part.equals("hair");
                }
                // Only the fins: the body parts don't draw their own cubes, but still carry the fins on them.
                for (net.minecraft.client.model.geom.ModelPart part : new net.minecraft.client.model.geom.ModelPart[] {
                        sharkModel.f_102808_, sharkModel.f_102809_, sharkModel.f_102810_, sharkModel.f_102811_,
                        sharkModel.f_102812_, sharkModel.f_102813_, sharkModel.f_102814_}) {
                    part.f_233556_ = true;
                }
            }
            copyPose(parent, sharkModel);
            sharkModel.m_7695_(pose, buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110458_(SHARK_SKIN)), light,
                    net.minecraft.client.renderer.texture.OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 1.0F);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            // ShinobiCraft's Kisame model changed: no fins then.
        }
    }

    /** ShinobiCraft's Sage Mode flag on a Senjutsu scroll (see SixPaths). */
    private static final String SC_SAGE_FLAG = "SageChakraDepletionAmount";

    /** Edo Tensei's cracks over a player's skin (the same overlay as on a Reanimated), on both player models. */
    private static void addEdoLayer(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (!(event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer)) {
                continue;
            }
            renderer.m_115326_(new net.minecraft.client.renderer.entity.layers.RenderLayer<net.minecraft.client.player.AbstractClientPlayer,
                    net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer>>(renderer) {
                @Override
                public void m_6494_(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers,
                                    int light, net.minecraft.client.player.AbstractClientPlayer player, float limbSwing,
                                    float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
                    if (EDO.contains(player.m_20148_()) && !player.m_20145_()) {
                        edoLook(m_117386_(), pose, buffers, light);
                    }
                    if (BANDAGED_ARMS.contains(player.m_20148_()) && !player.m_20145_()) {
                        bandageLook(m_117386_(), pose, buffers, light, player);
                    }
                    int[] mark = MARKS.get(player.m_19879_());
                    if (mark != null && clientTicks - mark[1] <= MARK_TIMEOUT && !player.m_20145_()) {
                        cursemarkLook(m_117386_(), pose, buffers, light, mark[0]);
                    }
                    if (SageRobe.wearing(player) && !player.m_20145_()) {
                        sageRobeLook(m_117386_(), pose, buffers, light);
                    }
                    net.minecraft.world.item.ItemStack beastCloak = BeastCloakLook.cloak(player);
                    if (beastCloak != null && !player.m_20145_()) {
                        BeastCloakLook.draw(m_117386_(), pose, buffers, beastCloak, age);
                    }
                    if (SAGE.contains(player.m_20148_()) && !player.m_20145_()) {
                        sixPathsLook(m_117386_(), pose, buffers, player);
                    }
                    if (!player.m_20145_()) {
                        TenTailsLook.draw(m_117386_(), pose, buffers, light, player, age);
                    }
                    if (SHARK.contains(player.m_20148_()) && !player.m_20145_()) {
                        sharkFins(m_117386_(), pose, buffers, light);
                    }
                    Float curse = CURSE_FADE.get(player.m_20148_());
                    if (curse != null && curse > 0.0F && !player.m_20145_()) {
                        // Hidan's curse form over the skin (head, body, arms; the legs keep their trousers).
                        net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> m = m_117386_();
                        com.mojang.blaze3d.vertex.VertexConsumer vc =
                                buffers.m_6299_(net.minecraft.client.renderer.RenderType.m_110473_(JASHIN_CURSE));
                        int overlay = net.minecraft.client.renderer.texture.OverlayTexture.f_118083_;
                        for (net.minecraft.client.model.geom.ModelPart part : new net.minecraft.client.model.geom.ModelPart[] {
                                m.f_102808_, m.f_102810_, m.f_102811_, m.f_102812_}) {
                            part.m_104306_(pose, vc, light, overlay, 1.0F, 1.0F, 1.0F, curse);
                        }
                    }
                }
            });
        }
    }

    /** The Teams menu's state from the server: every team, and yours ("" for none); null until it arrives. */
    private static java.util.List<Teams.Entry> teamList;
    private static String myTeam = "";

    static void teams(java.util.List<Teams.Entry> teams, String mine) {
        teamList = teams;
        myTeam = mine;
        if (Minecraft.m_91087_().f_91080_ instanceof TeamsScreen screen) {
            screen.refresh();
        }
    }

    /** The Six Paths Seal gauge (Naruto and Sasuke only), drawn under the meter. */
    private static int sealMeter;

    static void sealMeter(int value) {
        sealMeter = value;
    }

    /** The Ultimates menu's state from the server: your pick (-1 Auto) and what you can pick (bit per id). */
    private static int ultSelected = -1;
    private static long ultAvailable = -1L;

    static void ultimates(int selected, long available) {
        ultSelected = selected;
        ultAvailable = available;
        if (Minecraft.m_91087_().f_91080_ instanceof UltimatesScreen screen) {
            screen.refresh();
        }
    }

    private static void onRenderGui(RenderGuiEvent.Post event) {
        drawSlowMo(event.getGuiGraphics());
        drawBeat(event.getGuiGraphics());
        drawSuperFx(event.getGuiGraphics());
        drawGenjutsu(event.getGuiGraphics(), event.getPartialTick());
        drawMeter(event.getGuiGraphics());
        drawSealMeter(event.getGuiGraphics());
        CooldownHud.draw(event.getGuiGraphics(), Minecraft.m_91087_());
        JutsuHud.draw(event.getGuiGraphics(), Minecraft.m_91087_());
        LockOnClient.drawHud(event.getGuiGraphics(), Minecraft.m_91087_());
        if (comboHits < 2 || comboAge > COMBO_SHOW + RATING_SHOW) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        String rating = rating(comboHits);
        if (comboAge > COMBO_SHOW && rating == null) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        String count = comboHits + " HITS";
        float scale = comboAge > COMBO_SHOW ? 1.6F : 2.0F + Math.max(0.0F, 0.6F - comboAge * 0.15F);
        g.m_280168_().m_85836_();
        g.m_280168_().m_252880_(w - 12.0F, h * 0.4F, 0.0F);
        g.m_280168_().m_85841_(scale, scale, 1.0F);
        if (comboAge <= COMBO_SHOW) {
            g.m_280056_(mc.f_91062_, count, -mc.f_91062_.m_92895_(count), 0, 0xFFAA00, true);
        } else {
            g.m_280056_(mc.f_91062_, rating, -mc.f_91062_.m_92895_(rating), 0, 0xFF5555, true);
            g.m_280168_().m_85841_(0.6F, 0.6F, 1.0F);
            g.m_280056_(mc.f_91062_, count, -mc.f_91062_.m_92895_(count), 16, 0xFFAA00, true);
        }
        g.m_280168_().m_85849_();
    }

    // ---- client: Sage Mode sensing -------------------------------------------------------------

    private static final Set<Entity> SENSED = Collections.newSetFromMap(new WeakHashMap<>());
    private static Method setSharedFlag;

    /** Client, every tick: in Sage Mode, living things within range glow (only on your screen). */
    private static void tickSensing(LocalPlayer player) {
        boolean on = player != null && NinjaCombat.enabled.get() && Kits.sage(player);
        Set<Entity> now = Collections.newSetFromMap(new WeakHashMap<>());
        if (on) {
            for (LivingEntity e : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(Kits.SENSING_RANGE))) {
                if (e != player && e.m_6084_() && !holder(e)) {
                    now.add(e);
                }
            }
        }
        for (Entity e : SENSED) {
            if (!now.contains(e)) {
                glow(e, false);
            }
        }
        SENSED.clear();
        for (Entity e : now) {
            if (!e.m_142038_()) {
                glow(e, true);
            }
            SENSED.add(e);
        }
    }

    private static void glow(Entity e, boolean on) {
        try {
            if (setSharedFlag == null) {
                setSharedFlag = ObfuscationReflectionHelper.findMethod(Entity.class, "m_20115_", int.class, boolean.class);
            }
            setSharedFlag.invoke(e, 6, on);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            // Sensing is cosmetic; if the flag can't be set, just don't glow.
        }
    }

    /** Jutsu clash struggle: ticks left; while on, M1 mashes instead of attacking. */
    private static int struggleTicks;
    /**
     * Right after a clash: clicks and the dash do nothing for this long, so mashing that carries on past the end doesn't
     * fire a move (the user: "frame 1 after the clash ... my character immediately does a dynamic entry").
     */
    private static final int AFTER_STRUGGLE = 12;
    private static int afterStruggleTicks;

    static void struggle(int ticks) {
        if (ticks <= 0 && struggleTicks > 0) {
            afterStruggleTicks = AFTER_STRUGGLE;
        }
        struggleTicks = ticks;
        if (ticks > 0) {
            stopDash();
            // A heavy you were charging went into the clash.
            chargeTicks = 0;
        }
    }

    /** Dash clash: the server froze us, so stop flying the dash. */
    static void stopDash() {
        dashTicksLeft = 0;
        dashTarget = null;
        jutsuRush = false;
        chakraStraight = false;
        stepMode = false;
        sidewalking = false;
        sidewalkTicks = 0;
        dashCurve = 0.0F;
    }

    /** Instant Tekken cancel out of a Sidestep or Sidewalk (into Guard, Attack, or Jump). */
    private static void stopStep(LocalPlayer player, boolean brake) {
        if (stepMode) {
            dashTicksLeft = 0;
            stepMode = false;
        }
        sidewalking = false;
        sidewalkTicks = 0;
        if (brake) {
            Vec3 v = player.m_20184_();
            player.m_20334_(v.f_82479_ * 0.15D, v.f_82480_, v.f_82481_ * 0.15D);
        }
    }

    /** Clean early cancel out of a Chakra Dash (jump, guard, attack, or step-cancel); drops server dash pose at once. */
    private static void cancelDash(LocalPlayer player, boolean keepMomentum) {
        stopDash();
        dashBrake = null;
        Vec3 v = player.m_20184_();
        if (!keepMomentum) {
            player.m_20334_(v.f_82479_ * 0.3D, v.f_82480_, v.f_82481_ * 0.3D);
        } else {
            player.m_20334_(v.f_82479_ * 0.55D, Math.max(v.f_82480_, 0.42D), v.f_82481_ * 0.55D);
        }
        NinjaNet.sendAction(NinjaNet.DASH, -1.0F);
    }

    /** From the server: your tailed beast and its cloak (BeastPassives). */
    static void beast(int tails, boolean cloak) {
        beastTails = tails;
        beastCloak = cloak;
    }

    /** Chomei's wings: holding jump while falling, you glide down slowly, drifting where you look. */
    private static void glide(Minecraft mc, LocalPlayer player) {
        if (beastTails != 7 || !NinjaCombat.enabled.get() || player.m_20096_() || !mc.f_91066_.f_92089_.m_90857_()
                || player.m_150110_().f_35935_ || player.m_21255_() || player.m_20069_() || player.m_20159_()) {
            return;
        }
        Vec3 v = player.m_20184_();
        double floor = beastCloak ? GLIDE_FALL_CLOAK : GLIDE_FALL;
        if (v.f_82480_ >= floor) {
            return;
        }
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : flat.m_82541_().m_82490_(GLIDE_PUSH);
        double hx = v.f_82479_ + flat.f_82479_;
        double hz = v.f_82481_ + flat.f_82481_;
        double speed = Math.hypot(hx, hz);
        double cap = beastCloak ? 0.7D : 0.5D;
        if (speed > cap) {
            hx *= cap / speed;
            hz *= cap / speed;
        }
        player.m_20334_(hx, floor, hz);
        player.f_19789_ = 0.0F;
    }

    static void shake(float amount) {
        shake = Math.max(shake, amount);
    }

    private static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (shake > 0.0F) {
            event.setYaw(event.getYaw() + (float) (Math.random() - 0.5D) * shake * 3.0F);
            event.setPitch(event.getPitch() + (float) (Math.random() - 0.5D) * shake * 3.0F);
            event.setRoll(event.getRoll() + (float) (Math.random() - 0.5D) * shake * 2.0F);
        }
    }

    /**
     * Hold attack barehanded to charge; release to lunge and send the heavy punch. Starting at a block mines instead,
     * but once a charge has started, sweeping the camera over blocks keeps charging (onClickInput stops the mining).
     */
    private static void chargeHeavy(Minecraft mc, LocalPlayer player) {
        if (LeafKickClient.busy(player)) { chargeTicks = 0; return; }
        boolean holding = mc.f_91066_.f_92096_.m_90857_() && mc.f_91080_ == null && NinjaCombat.enabled.get()
                && NinjaCombat.barehanded(player) && player.m_6084_() && !player.m_5833_()
                && (chargeTicks > 0 || mc.f_91077_ == null || mc.f_91077_.m_6662_() != HitResult.Type.BLOCK);
        if (holding) {
            chargeTicks++;
            if (chargeTicks == CHARGE_START) {
                NinjaNet.sendAction(NinjaNet.HEAVY_CHARGE, 0.0F);
            }
            if (chargeTicks >= CHARGE_START) {
                float charge = Math.min(1.0F, (chargeTicks - CHARGE_START) / (float) CHARGE_FULL);
                int bars = Math.round(charge * 10);
                String bar = "|".repeat(bars) + ".".repeat(10 - bars);
                mc.f_91065_.m_93063_(Component.m_237113_(charge >= 1.0F ? "FULL POWER - release!" : "Charging [" + bar + "]")
                        .m_130940_(charge >= 1.0F ? ChatFormatting.RED : ChatFormatting.GOLD), false);
                if (chargeTicks % 3 == 0) {
                    player.m_9236_().m_7106_(charge >= 1.0F ? ParticleTypes.f_175830_ : ParticleTypes.f_123797_,
                            player.m_20185_() + (Math.random() - 0.5D), player.m_20186_() + Math.random() * 1.8D,
                            player.m_20189_() + (Math.random() - 0.5D), 0.0D, 0.05D, 0.0D);
                }
            }
            return;
        }
        if (chargeTicks >= CHARGE_START && player.m_6084_()) {
            float charge = Math.min(1.0F, (chargeTicks - CHARGE_START) / (float) CHARGE_FULL);
            Vec3 look = player.m_20154_();
            double lunge = 0.5D + 0.6D * charge;
            Vec3 v = player.m_20184_();
            player.m_20334_(v.f_82479_ + look.f_82479_ * lunge, v.f_82480_, v.f_82481_ + look.f_82481_ * lunge);
            NinjaNet.sendAction(NinjaNet.HEAVY, charge);
        }
        chargeTicks = 0;
    }

    /** Jump released and pressed again while airborne: jump again, a bit higher than a normal jump, once until you land. */
    private static void doubleJump(Minecraft mc, LocalPlayer player) {
        if (LeafKickClient.busy(player)) return;
        boolean down = mc.f_91066_.f_92089_.m_90857_();
        if (!down) {
            doubleJumpArmed = !player.m_20096_();
            return;
        }
        // Falling right above the ground shortly after being hit: tech recovery instead of an air jump.
        if (doubleJumpArmed && clientTicks - lastHurtTick < TECH_AFTER_HIT && player.m_20184_().f_82480_ < 0.0D
                && Taijutsu.on(player, Taijutsu.TECH)
                && !player.m_20096_() && nearGround(player)) {
            doubleJumpArmed = false;
            NinjaNet.sendAction(NinjaNet.TECH, 0.0F);
            return;
        }
        // Next to a wall: kick off it instead (doesn't use up your air jump).
        if (doubleJumpArmed && wallKick(mc, player)) {
            doubleJumpArmed = false;
            return;
        }
        boolean eighth = NinjaCombat.gates(player) >= 8;
        int maxJumps = eighth ? EIGHTH_GATE_AIR_JUMPS : beastTails == 7 ? (beastCloak ? WING_AIR_JUMPS_CLOAK : WING_AIR_JUMPS) : AIR_JUMPS;
        if (!doubleJumpArmed || airJumps >= maxJumps || mc.f_91080_ != null
                || !NinjaCombat.enabled.get() || player.m_20096_()
                || player.m_20159_() || player.m_5833_() || player.m_150110_().f_35935_ || player.m_21255_()
                || player.m_20069_() || player.m_20077_() || player.m_6147_()) {
            return;
        }
        // Taijutsu tab: Air jump off (a Toad Sage's Frog Leap stays: it's the kit's).
        if (!Taijutsu.on(player, Taijutsu.AIR_JUMP) && (eighth || !Kits.toadSage(player))) {
            return;
        }
        airJumps++;
        // Each air jump needs its own press: release jump again before the next one.
        doubleJumpArmed = false;
        Vec3 v = player.m_20184_();
        boolean frog = !eighth && Kits.toadSage(player);
        if (frog) {
            // Frog Leap: a toad sage's air jump is a huge leap, high and far where you look.
            Vec3 look = player.m_20154_();
            Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
            flat = flat.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : flat.m_82541_().m_82490_(FROG_LEAP_PUSH);
            player.m_20334_(flat.f_82479_, FROG_LEAP_POWER, flat.f_82481_);
        } else if (eighth) {
            Vec3 look = player.m_20154_();
            Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
            flat = flat.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : flat.m_82541_().m_82490_(EIGHTH_GATE_AIR_JUMP_PUSH);
            player.m_20334_(v.f_82479_ * 0.5D + flat.f_82479_, EIGHTH_GATE_AIR_JUMP_POWER, v.f_82481_ * 0.5D + flat.f_82481_);
        } else {
            Vec3 look = player.m_20154_();
            Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
            flat = flat.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : flat.m_82541_().m_82490_(AIR_JUMP_PUSH);
            player.m_20334_(v.f_82479_ * 0.6D + flat.f_82479_, AIR_JUMP_POWER, v.f_82481_ * 0.6D + flat.f_82481_);
        }
        // NydoMoves.airJump(player);
        NinjaNet.sendAction(NinjaNet.DOUBLE_JUMP, frog ? 1.0F : 0.0F);
    }

    /**
     * Wall kick: in the air touching a wall, jump pushes you off it, away and up, aimed a little where you look. Up to
     * MAX_WALL_KICKS before landing. Then attack someone for a Wall Dive.
     */
    private static boolean wallKick(Minecraft mc, LocalPlayer player) {
        if (wallKicks >= MAX_WALL_KICKS || mc.f_91080_ != null || !NinjaCombat.enabled.get() || player.m_20096_()
                || !Taijutsu.on(player, Taijutsu.WALL_KICK)
                || player.m_20159_() || player.m_5833_() || player.m_150110_().f_35935_ || player.m_21255_()
                || player.m_20069_() || player.m_20077_() || player.m_6147_() || stunTicks > 0) {
            return false;
        }
        Vec3 away = Vec3.f_82478_;
        double[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (double[] d : dirs) {
            if (!player.m_9236_().m_45756_(player, player.m_20191_().m_82386_(d[0] * 0.3D, 0.0D, d[1] * 0.3D))) {
                away = away.m_82520_(-d[0], 0.0D, -d[1]);
            }
        }
        if (away.m_165925_() < 1.0E-4D) {
            return false;
        }
        away = away.m_82541_();
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        // Steer along the wall where you look, never back into it.
        if (flat.m_82526_(away) < 0.0D) {
            flat = flat.m_82546_(away.m_82490_(flat.m_82526_(away)));
        }
        Vec3 push = away.m_82490_(WALL_KICK_PUSH).m_82549_(flat.m_82490_(0.3D));
        player.m_20334_(push.f_82479_, WALL_KICK_UP, push.f_82481_);
        player.f_19812_ = true;
        wallKicks++;
        wallKickTick = clientTicks;
        NinjaNet.sendAction(NinjaNet.WALL_KICK, 0.0F);
        return true;
    }

    /** A Rasengan or Chidori of yours is out (they sit at your hand). */
    private static boolean heldJutsu(LocalPlayer player) {
        for (Entity e : player.m_9236_().m_45976_(Entity.class, player.m_20191_().m_82400_(4.0D))) {
            if (e instanceof EntityRasengan.EC r && r.getRasenganOwner() == player) {
                return true;
            }
            if (e instanceof EntityChidori.EC c && c.getOwner() == player) {
                return true;
            }
        }
        return false;
    }

    /**
     * The Flying Thunder God key: sneaking, Celestial Air Slice on press; otherwise the press itself is a Space-Time
     * Barrier check, a tap (released before WARP_HOLD ticks) warps, and holding it that long throws a kunai rain.
     */
    private static void tickWarpKey(Minecraft mc, LocalPlayer player) {
        while (WARP.m_90859_()) {
            // Clicks are read from the held state below.
        }
        boolean down = player != null && mc.f_91080_ == null && WARP.m_90857_() && NinjaCombat.enabled.get();
        if (down && !warpWasDown) {
            warpHeld = 0;
            warpUsed = player.m_6144_();
            NinjaNet.sendAction(NinjaNet.WARP, warpUsed ? 1.0F : 3.0F);
        } else if (down && !warpUsed && ++warpHeld >= WARP_HOLD) {
            warpUsed = true;
            NinjaNet.sendAction(NinjaNet.WARP, 2.0F);
        } else if (!down && warpWasDown && !warpUsed && player != null) {
            NinjaNet.sendAction(NinjaNet.WARP, 0.0F);
        }
        warpWasDown = down;
    }

    /** The invisible bats that carry balls for moves: nothing to see or sense. */
    private static boolean holder(Entity e) {
        return e instanceof HolderBat || e instanceof net.minecraft.world.entity.ambient.Bat bat && bat.m_20145_() && bat.m_21525_();
    }

    private static void hideHolders(net.minecraftforge.client.event.RenderLivingEvent.Pre<?, ?> event) {
        if (holder(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static boolean heldRasengan(LocalPlayer player) {
        for (EntityRasengan.EC r : player.m_9236_().m_45976_(EntityRasengan.EC.class, player.m_20191_().m_82400_(4.0D))) {
            if (r.getRasenganOwner() == player) {
                return true;
            }
        }
        return false;
    }

    private static boolean heldChidori(LocalPlayer player) {
        for (EntityChidori.EC c : player.m_9236_().m_45976_(EntityChidori.EC.class, player.m_20191_().m_82400_(4.0D))) {
            if (c.getOwner() == player) {
                return true;
            }
        }
        return false;
    }

    /** Within two blocks of solid ground below. */
    private static boolean nearGround(LocalPlayer player) {
        return !player.m_9236_().m_45756_(player, player.m_20191_().m_82386_(0.0D, -2.0D, 0.0D));
    }

    /** Leaf Gale: pressing sneak while sprinting on the ground slides you forward, low. */
    private static void slide(Minecraft mc, LocalPlayer player) {
        if (LeafKickClient.busy(player)) return;
        if (slideCooldown > 0) {
            slideCooldown--;
        }
        boolean down = mc.f_91066_.f_92090_.m_90857_();
        boolean pressed = down && !wasSneakDown && stunTicks <= 0;
        wasSneakDown = down;
        boolean sprinting = wasSprinting || player.m_20142_();
        wasSprinting = player.m_20142_();
        if (!pressed || slideCooldown > 0 || mc.f_91080_ != null || !NinjaCombat.enabled.get() || !sprinting
                || !Taijutsu.on(player, Taijutsu.GALE)
                || !player.m_20096_() || !NinjaCombat.barehanded(player) || player.m_20159_() || player.m_20069_()) {
            return;
        }
        slideCooldown = SLIDE_COOLDOWN;
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_).m_82541_();
        player.m_20334_(flat.f_82479_ * 1.5D, 0.05D, flat.f_82481_ * 1.5D);
        NinjaNet.sendAction(NinjaNet.SLIDE, 0.0F);
    }

    static void stun(int ticks) {
        stunTicks = ticks;
    }

    /** Parry: a fresh press of forward (W), not holding it, tells the server you tried to parry this tick. */
    private static void parryTap(Minecraft mc, LocalPlayer player) {
        boolean down = mc.f_91066_.f_92085_.m_90857_();
        boolean pressed = down && !wasForwardDown;
        wasForwardDown = down;
        if (pressed && mc.f_91080_ == null && NinjaCombat.enabled.get() && Taijutsu.on(player, Taijutsu.PARRY)) {
            NinjaNet.sendAction(NinjaNet.PARRY, 0.0F);
        }
    }

    /** Keep the dash going at full speed (an air dash stays level), then let it ease off instead of stopping dead. */
    /**
     * Dynamic Entry: fly feet first at their chest, homing a little; stop once you're on them (the server kicks then)
     * or bump into a wall. The kick's bounce back comes from the server.
     */
    private static void tickEntry(LocalPlayer player) {
        if (entryTicks <= 0) {
            return;
        }
        entryTicks--;
        // Brushing a block edge doesn't end it; stuck against a wall for a few ticks does.
        entryStuck = player.f_19862_ ? entryStuck + 1 : 0;
        if (entryTarget == null || !entryTarget.m_6084_() || entryStuck >= 3) {
            ENTRY_LOG.info("flight ended: {}", entryTarget == null || !entryTarget.m_6084_() ? "target gone" : "stuck on a wall");
            entryTicks = 0;
            return;
        }
        Vec3 to = entryTarget.m_20182_().m_82520_(0.0D, entryTarget.m_20206_() * 0.55D, 0.0D)
                .m_82546_(player.m_20182_().m_82520_(0.0D, player.m_20206_() * 0.35D, 0.0D));
        double dist = to.m_82553_();
        if (dist <= 1.3D) {
            entryTicks = 0;
            player.m_20334_(0.0D, 0.0D, 0.0D);
            return;
        }
        Vec3 v = to.m_82541_().m_82490_(Math.min(ENTRY_SPEED, dist - 1.0D));
        player.m_20334_(v.f_82479_, v.f_82480_, v.f_82481_);
        player.m_183634_();
    }

    /** A chakra dash started while floating in Karma Stage 3 (karmaFloat): aimed in 3D. */
    private static boolean karmaDash;
    private static final double FLOAT_RISE = 0.42D;
    private static final double FLOAT_SINK = -0.06D;
    private static final double FLOAT_DROP = -0.9D;

    /**
     * Karma Stage 3 (user 2026-11-12: the creative flight "kinda sucks in combat": too slow, clunky, melee off):
     * an Ōtsutsuki float instead. Off the ground you hang in the air (a slow sink, so normal punches and combos work
     * up there), hold jump to rise, sneak to drop fast; the chakra dash works again and again in the air (cooldown
     * only) and goes where you look, up and down too. The server keeps fall damage off (Karma).
     */
    private static void karmaFloat(Minecraft mc, LocalPlayer player, boolean jumpDown) {
        if (player.m_20096_() || BorutoClient.karmaStage(player) < 3 || player.m_20159_() || player.m_5833_()
                || player.m_150110_().f_35935_ || player.m_20069_() || player.m_20077_()) {
            if (player.m_20096_()) {
                karmaDash = false;
            }
            return;
        }
        if (dashTicksLeft > 0) {
            return;
        }
        Vec3 v = player.m_20184_();
        double vy;
        if (mc.f_91080_ == null && player.m_6144_()) {
            vy = Math.max(FLOAT_DROP, v.f_82480_ - 0.12D);
        } else if (mc.f_91080_ == null && jumpDown) {
            vy = Math.min(FLOAT_RISE, Math.max(v.f_82480_, 0.0D) + 0.12D);
        } else {
            // Hang: rising momentum bleeds off fast, falling is capped to a slow sink.
            vy = v.f_82480_ > 0.0D ? v.f_82480_ * 0.6D : Math.max(FLOAT_SINK, v.f_82480_);
        }
        player.m_20334_(v.f_82479_, vy, v.f_82481_);
        player.f_19789_ = 0.0F;
    }

    private static void tickDash(LocalPlayer player) {
        if (dashBrake != null) {
            // The user: chakra dashing to someone in the air "my body always goes past them so i cant combo".
            LivingEntity t = dashBrake;
            dashBrake = null;
            Vec3 tv = t.m_20184_();
            player.m_20334_(tv.f_82479_, t.m_20096_() ? player.m_20184_().f_82480_ * 0.2D : tv.f_82480_, tv.f_82481_);
            player.m_183634_();
        }
        if (dashTicksLeft <= 0) {
            return;
        }
        dashTicksLeft--;
        dashElapsed++;
        if (stepMode) {
            // Tekken-style grounded Sidestep / Backdash: tight, crisp 4-tick flank pivot (no hop, zero ice-slide).
            Minecraft mc = Minecraft.m_91087_();
            LivingEntity locked = stepStrafe != 0.0D ? LockOnClient.target(mc) : null;
            if (locked != null) {
                double tx = locked.m_20185_() - player.m_20185_();
                double tz = locked.m_20189_() - player.m_20189_();
                double hdist = Math.hypot(tx, tz);
                if (hdist > 0.35D) {
                    double ux = tx / hdist, uz = tz / hdist;
                    double sign = Math.signum(stepStrafe);
                    double ox = uz * sign, oz = -ux * sign;
                    // Hold tight fighting distance around the opponent's flank.
                    double radial = Math.max(-0.25D, Math.min(0.45D, (hdist - stepOrbitDist) * 0.38D));
                    double dx = ox + ux * radial;
                    double dz = oz + uz * radial;
                    double dl = Math.hypot(dx, dz);
                    if (dl > 1.0E-4D) {
                        dashX = dx / dl;
                        dashZ = dz / dl;
                    }
                }
            }
            double[] curve = {1.22D, 1.02D, 0.72D, 0.35D};
            double mult = curve[Math.min(curve.length - 1, Math.max(0, dashElapsed - 1))];
            double vy = player.m_20096_() ? player.m_20184_().f_82480_ : Math.max(player.m_20184_().f_82480_, -0.04D);
            player.m_20334_(dashX * dashSpeed * mult, vy, dashZ * dashSpeed * mult);
            if (dashTicksLeft == 0) {
                stepMode = false;
                // Holding Dash + same strafe key on ground while Locked On transitions seamlessly into Tekken Sidewalk.
                double curStrafe = (mc.f_91066_.f_92086_.m_90857_() ? 1 : 0) - (mc.f_91066_.f_92088_.m_90857_() ? 1 : 0);
                if (DASH.m_90857_() && stepStrafe != 0.0D && curStrafe * stepStrafe > 0.0D && player.m_20096_()
                        && !player.m_6144_() && LockOnClient.target(mc) != null) {
                    sidewalking = true;
                    sidewalkTicks = 0;
                }
            }
            return;
        }
        // A snappy 2-tick ramp up to full Chakra Dash speed.
        double ramp = Math.min(1.0D, 0.72D + 0.20D * dashElapsed);
        if (dashTarget != null) {
            // Homing: aim at the target's chest every tick, through the air too; stop right in punch range.
            if (!dashTarget.m_6084_()) {
                dashTicksLeft = 0;
                dashTarget = null;
                NinjaNet.sendAction(NinjaNet.DASH, -1.0F);
                return;
            }
            Vec3 to = dashTarget.m_20182_().m_82520_(0.0D, dashTarget.m_20206_() * 0.5D, 0.0D)
                    .m_82546_(player.m_20182_().m_82520_(0.0D, player.m_20206_() * 0.5D, 0.0D));
            double dist = to.m_82553_();
            double stop = jutsuRush ? JUTSU_RUSH_STOP : DASH_STOP;
            if (dist <= stop + dashSpeed) {
                Vec3 arrive = to.m_82541_().m_82490_(Math.max(0.0D, dist - stop));
                player.m_20334_(arrive.f_82479_, arrive.f_82480_, arrive.f_82481_);
                dashTicksLeft = 0;
                dashCurve = 0.0F;
                dashBrake = dashTarget;
                if (jutsuRush) {
                    // Slam it in: also a real attack, for jutsu that hit through your punch.
                    jutsuRush = false;
                    Minecraft.m_91087_().f_91072_.m_105223_(player, dashTarget);
                    player.m_6674_(InteractionHand.MAIN_HAND);
                }
                return;
            }
            double ux = to.f_82479_ / dist, uy = to.f_82480_ / dist, uz = to.f_82481_ / dist;
            // Curved Storm Chakra Dash when holding W+A or W+D: arcs around the side and converges cleanly on target.
            if (dashCurve != 0.0F && dist > 2.2D) {
                double h = Math.hypot(ux, uz);
                if (h > 1.0E-3D) {
                    double frac = Math.max(0.0D, Math.min(1.0D, dist / Math.max(4.0D, dashStartDist)));
                    double bend = Math.sin(frac * Math.PI) * 0.55D * dashCurve;
                    double lx = (uz / h) * bend, lz = (-ux / h) * bend;
                    double nx = ux + lx, ny = uy, nz = uz + lz;
                    double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
                    ux = nx / nl;
                    uy = ny / nl;
                    uz = nz / nl;
                }
            }
            dashX = ux;
            dashY = uy;
            dashZ = uz;
            player.m_20334_(dashX * dashSpeed * ramp, dashY * dashSpeed * ramp, dashZ * dashSpeed * ramp);
            if (dashTicksLeft == 0) {
                dashCurve = 0.0F;
                NinjaNet.sendAction(NinjaNet.DASH, -1.0F);
            }
        } else {
            if (chakraStraight && karmaDash) {
                // Karma Stage 3 floating: the dash goes exactly where you look, up and down too.
                Vec3 look = player.m_20154_();
                dashX = look.f_82479_;
                dashY = look.f_82480_;
                dashZ = look.f_82481_;
            } else if (chakraStraight) {
                // Steer smoothly with your camera (with subtle side bank if W+A/D).
                Vec3 look = player.m_20154_();
                Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
                if (flat.m_165925_() > 1.0E-4D) {
                    flat = flat.m_82541_();
                    double bx = flat.f_82479_ + flat.f_82481_ * dashCurve * 0.28D;
                    double bz = flat.f_82481_ - flat.f_82479_ * dashCurve * 0.28D;
                    double bl = Math.hypot(bx, bz);
                    dashX = bx / bl;
                    dashZ = bz / bl;
                }
            }
            // The last tick carries clean speed out of it and immediately drops the server dash pose.
            double ease = dashTicksLeft == 0 ? 0.55D : ramp;
            double y = player.m_20096_() ? player.m_20184_().f_82480_ : Math.max(player.m_20184_().f_82480_, 0.0D);
            player.m_20334_(dashX * dashSpeed * ease, y, dashZ * dashSpeed * ease);
            if (dashTicksLeft == 0) {
                chakraStraight = false;
                dashCurve = 0.0F;
                NinjaNet.sendAction(NinjaNet.DASH, -1.0F);
            }
        }
        if (player.f_19862_) {
            // Hop over a bump instead of dying on it (twice per dash); a real wall still stops you.
            if ((chakraStraight || dashTarget != null) && dashHops < 2) {
                dashHops++;
                Vec3 v = player.m_20184_();
                player.m_20334_(v.f_82479_, Math.max(v.f_82480_, 0.55D), v.f_82481_);
            } else {
                dashTicksLeft = 0;
            }
        }
    }

    /** Tekken Sidewalk: continue circling smoothly around your locked opponent while holding Dash + A/D. */
    private static void tickSidewalk(Minecraft mc, LocalPlayer player) {
        if (!sidewalking) {
            return;
        }
        double curStrafe = (mc.f_91066_.f_92086_.m_90857_() ? 1 : 0) - (mc.f_91066_.f_92088_.m_90857_() ? 1 : 0);
        LivingEntity locked = LockOnClient.target(mc);
        if (!DASH.m_90857_() || curStrafe * stepStrafe <= 0.0D || !player.m_20096_() || player.m_6144_()
                || stunTicks > 0 || locked == null || sidewalkTicks >= SIDEWALK_MAX_TICKS || mc.f_91080_ != null) {
            stopStep(player, true);
            return;
        }
        sidewalkTicks++;
        double tx = locked.m_20185_() - player.m_20185_();
        double tz = locked.m_20189_() - player.m_20189_();
        double hdist = Math.hypot(tx, tz);
        if (hdist < 0.35D) {
            stopStep(player, true);
            return;
        }
        double ux = tx / hdist, uz = tz / hdist;
        double sign = Math.signum(stepStrafe);
        double ox = uz * sign, oz = -ux * sign;
        double radial = Math.max(-0.25D, Math.min(0.45D, (hdist - stepOrbitDist) * 0.38D));
        double dx = ox + ux * radial;
        double dz = oz + uz * radial;
        double dl = Math.hypot(dx, dz);
        if (dl > 1.0E-4D) {
            double fast = Math.max(1.0D, player.m_21133_(Attributes.f_22279_) / 0.1D * 0.55D);
            double spd = Math.min(1.1D, SIDEWALK_SPEED * fast);
            player.m_20334_((dx / dl) * spd, player.m_20184_().f_82480_, (dz / dl) * spd);
        }
    }

    private static void dash(Minecraft mc, LocalPlayer player) {
        if (LeafKickClient.busy(player)) return;
        if (struggleTicks > 0 || afterStruggleTicks > 0 || stunTicks > 0 || !NinjaCombat.enabled.get() || player.m_20159_() || player.m_5833_()
                || player.m_150110_().f_35935_ || player.m_21255_()) {
            return;
        }
        // Same math as vanilla walking input: W / W+A / W+D / neutral = Chakra Dash; pure A / D / S = Ninja Step.
        double forward = (mc.f_91066_.f_92085_.m_90857_() ? 1 : 0) - (mc.f_91066_.f_92087_.m_90857_() ? 1 : 0);
        double strafe = (mc.f_91066_.f_92086_.m_90857_() ? 1 : 0) - (mc.f_91066_.f_92088_.m_90857_() ? 1 : 0);
        if (forward == 0 && strafe == 0) {
            forward = 1;
        }
        boolean chakra = forward > 0;
        if (!Taijutsu.on(player, chakra ? Taijutsu.DASH : Taijutsu.STEP)) {
            return;
        }
        boolean ground = player.m_20096_();
        boolean floating = false;   // Karma Stage 3 float removed
        if (chakra) {
            if (dashCooldown > 0 || (!ground && airDashUsed && !floating)) {
                return;
            }
        } else {
            if (stepCooldown > 0 || (!ground && airStepUsed && !floating)) {
                return;
            }
        }
        // Feint/cancel out of a Heavy charge straight into a Chakra Dash or Ninja Step.
        if (chargeTicks > 0) {
            chargeTicks = 0;
        }
        // Your real speed (Gates, Speed effects, cloak) vs. normal walking speed 0.1.
        double fast = Math.max(1.0D, player.m_21133_(Attributes.f_22279_) / 0.1D * 0.6D);
        dashTarget = null;
        jutsuRush = false;
        chakraStraight = false;
        stepMode = !chakra;
        sidewalking = false;
        sidewalkTicks = 0;
        dashCurve = 0.0F;
        dashStartDist = 0.0D;
        stepStrafe = 0.0D;
        dashElapsed = 0;
        dashHops = 0;
        if (chakra) {
            if (!ground) {
                airDashUsed = true;
            }
            dashCooldown = DASH_COOLDOWN;
            stepCooldown = Math.max(stepCooldown, 4);
            boolean dashCancel = clientTicks - lastAttackClick <= 12 || (comboHits > 0 && comboAge <= 12);
            NinjaNet.sendAction(NinjaNet.DASH, dashCancel ? 2.0F : 1.0F);
            if (NinjaCombat.barehanded(player)) {
                // Your own chakra dash trail starts here and now (the server's packet starts it for everyone else).
                AirSliceClient.trail(player.m_19879_(), 22);
            }
            dashCurve = (float) strafe;
            dashSpeed = Math.min(MAX_DASH_SPEED, CHAKRA_DASH_SPEED * fast);
            if (Kits.lightningMode(player)) {
                // Flash Step: Lightning Chakra Mode's dash is much faster.
                dashSpeed = Math.min(MAX_DASH_SPEED * FLASH_STEP_MAX, dashSpeed * FLASH_STEP_SPEED);
            }
            dashTarget = aimedTarget(player, DASH_HOMING_RANGE, 0.7D);
            if (dashTarget != null) {
                dashTicksLeft = CHAKRA_DASH_TICKS;
                dashStartDist = player.m_20270_(dashTarget);
                // Chasing someone flying through the air (an Air Throw, a launch): a faster dash, so you catch them.
                if (!dashTarget.m_20096_() && dashStartDist > 5.0D) {
                    dashSpeed = Math.min(MAX_DASH_SPEED, Math.max(dashSpeed, CHASE_DASH_SPEED));
                }
            } else {
                Vec3 look = player.m_20154_();
                Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
                flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
                dashX = flat.f_82479_;
                dashY = 0.0D;
                dashZ = flat.f_82481_;
                dashTicksLeft = STRAIGHT_DASH_TICKS;
                chakraStraight = true;
                karmaDash = floating;
            }
            player.m_5496_(SoundEvents.f_12317_, 0.8F, dashCancel ? 1.45F : 1.2F);
        } else {
            if (!ground) {
                airStepUsed = true;
            }
            stepCooldown = STEP_COOLDOWN;
            NinjaNet.sendAction(NinjaNet.DASH, 0.0F);
            stepStrafe = strafe;
            LivingEntity locked = LockOnClient.target(mc);
            if (locked != null) {
                double tx = locked.m_20185_() - player.m_20185_();
                double tz = locked.m_20189_() - player.m_20189_();
                double hdist = Math.hypot(tx, tz);
                stepOrbitDist = Math.max(2.1D, Math.min(8.0D, hdist));
                if (hdist > 0.25D) {
                    double ux = tx / hdist, uz = tz / hdist;
                    if (strafe != 0.0D) {
                        double sign = Math.signum(strafe);
                        double dx = uz * sign + ux * (forward * 0.45D);
                        double dz = -ux * sign + uz * (forward * 0.45D);
                        double dl = Math.hypot(dx, dz);
                        dashX = dx / dl;
                        dashZ = dz / dl;
                    } else {
                        // Pure backstep while locked on: straight back from the opponent.
                        dashX = -ux;
                        dashZ = -uz;
                    }
                } else {
                    double yaw = Math.toRadians(player.m_146908_());
                    dashX = Math.sin(yaw);
                    dashZ = -Math.cos(yaw);
                }
            } else {
                // Unlocked Ninja Step: direction you hold, turned by your yaw.
                double yaw = Math.toRadians(player.m_146908_());
                double sin = Math.sin(yaw);
                double cos = Math.cos(yaw);
                double len = Math.sqrt(forward * forward + strafe * strafe);
                dashX = (strafe * cos - forward * sin) / len;
                dashZ = (forward * cos + strafe * sin) / len;
            }
            dashY = 0.0D;
            dashSpeed = Math.min(MAX_DASH_SPEED, STEP_SPEED * fast);
            if (Kits.lightningMode(player)) {
                dashSpeed = Math.min(MAX_DASH_SPEED, dashSpeed * 1.25D);
            }
            dashTicksLeft = STEP_TICKS;
            player.m_5496_(SoundEvents.f_12317_, 0.65F, 1.75F);
        }
        tickDash(player);
    }

    /**
     * The menu: a sidebar of tabs on the left, the open tab on the right, all in the Ninja Tools colours. Tabs lay out
     * around cx() and draw their buttons through render() below, so they only say what goes where.
     *
     * SRG names: m_280024_ fillGradient, m_280509_ fill, m_6702_ children, m_252754_ getX, m_252907_ getY,
     * m_5711_ getWidth, m_93694_ getHeight, m_6035_ getMessage, f_93623_ active.
     */
    private abstract static class TabScreen extends Screen {
        private static final int SIDE = 88;
        private static final int TAB_H = 20;
        private static final String[] TABS = {"Moves", "Taijutsu", "Ultimates", "Modes", "Clans", "Eyes", "Teams", "Travel", "Cheats", "What's New"};
        /** The tab N opens: the one you were last on. */
        private static int lastTab;
        private final java.util.List<Button> tabs = new java.util.ArrayList<>();

        TabScreen(Component title) {
            super(title);
        }

        static Screen open(int tab) {
            return switch (tab) {
                case 1 -> new TaijutsuScreen();
                case 2 -> new UltimatesScreen();
                case 3 -> new ModesScreen();
                case 4 -> new ClansScreen();
                case 5 -> new EyesScreen();
                case 6 -> new TeamsScreen();
                case 7 -> new TravelScreen();
                case 8 -> new CheatsScreen();
                case 9 -> new MovesScreen(true);
                default -> new MovesScreen(false);
            };
        }

        int cx() {
            return SIDE + (this.f_96543_ - SIDE) / 2;
        }

        abstract void content();

        @Override
        protected final void m_7856_() {
            tabs.clear();
            for (int i = 0; i < TABS.length; i++) {
                int tab = i;
                if (TABS[i].equals(this.f_96539_.getString())) {
                    lastTab = i;
                }
                tabs.add(m_142416_(Button.m_253074_(Component.m_237113_(TABS[i]), b -> {
                    if (lastTab != tab) {
                        this.f_96541_.m_91152_(open(tab));
                    }
                }).m_252987_(0, 30 + i * TAB_H, SIDE - 1, TAB_H).m_253136_()));
            }
            content();
        }

        @Override
        public void m_280273_(GuiGraphics g) {
            g.m_280024_(0, 0, this.f_96543_, this.f_96544_, 0xF012121A, 0xF0240C10);
            g.m_280509_(0, 0, SIDE - 1, this.f_96544_, 0xF80A0A10);
            g.m_280509_(SIDE - 1, 0, SIDE, this.f_96544_, 0xFFB02020);
            g.m_280137_(this.f_96547_, "NINJA TOOLS", SIDE / 2, 11, 0xFF5533);
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            for (var child : m_6702_()) {
                if (child instanceof Button b && !drawsOwn(b)) {
                    int x = b.m_252754_();
                    int y = b.m_252907_();
                    int w = b.m_5711_();
                    int h = b.m_93694_();
                    boolean hot = b.f_93623_ && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
                    String label = b.m_6035_().getString();
                    int tab = tabs.indexOf(b);
                    if (tab >= 0) {
                        boolean open = tab == lastTab;
                        if (open || hot) {
                            g.m_280509_(x, y, x + w, y + h, open ? 0xFF2E1216 : 0x28FFFFFF);
                        }
                        if (open) {
                            g.m_280509_(x, y, x + 3, y + h, 0xFFFF5533);
                        }
                        g.m_280056_(this.f_96547_, label, x + 10, y + (h - 8) / 2, open ? 0xFFFFFF : hot ? 0xEEEEEE : 0x9A9AA6, false);
                    } else {
                        g.m_280509_(x, y, x + w, y + h, !b.f_93623_ ? 0xA0202026 : hot ? 0xFF7A1C1C : 0xFF26262E);
                        g.m_280509_(x, y + h - 1, x + w, y + h, hot ? 0xFFFF5533 : 0xFF40404C);
                        g.m_280137_(this.f_96547_, label, x + w / 2, y + (h - 8) / 2, labelColor(b));
                    }
                }
            }
        }

        int labelColor(Button b) {
            return b.f_93623_ ? 0xFFFFFF : 0x777777;
        }

        /** Buttons this screen draws itself (the Modes cards). */
        boolean drawsOwn(Button b) {
            return false;
        }

        void runCommand(String command) {
            Minecraft mc = this.f_96541_;
            if (mc.f_91074_ != null) {
                mc.f_91074_.f_108617_.m_246623_(command);
            }
        }

        void section(GuiGraphics g, String name, int x, int y) {
            g.m_280056_(this.f_96547_, name, x, y, 0xFFAA00, false);
        }

        @Override
        public boolean m_7043_() {
            return false;
        }
    }

    /** The cheats, by what they touch. */
    private static final class CheatsScreen extends TabScreen {
        private static final int BUTTON_W = 90;
        private static final int BUTTON_H = 18;
        private static final int GAP = 3;
        private static final int COLS = 4;
        private static final int HEADER = 13;
        private static final Object[][] SECTIONS = {
                {"Stats", new String[][] {
                        {"Ninja Max", "ninjamax"}, {"Max Level", "maxlevel"}, {"Heal", "healme"}, {"Fill Chakra", "fillchakra"}, {"Inf. Chakra", "infchakra"},
                        {"Fill Meter", "fillmeter"}, {"Max Jutsus", "maxjutsu"}, {"Unlock All", "unlockall"}}},
                {"Rules", new String[][] {
                        {"Reset CDs", "resetcd"}, {"No Cooldowns", "nocd"}, {"No Fall Dmg", "nofall"}, {"Fast Charge", "fastcharge"},
                        {"Fist Combat", "ninjacombat"}, {"Jutsu Drops", "jutsudrops"}, {"Clear Items", "clearitems"}}},
                {"Forms", new String[][] {
                        {"Toad Sage", "sagemode toad"}, {"Snake Sage", "sagemode snake"}, {"Slug Sage", "sagemode slug"},
                        {"Biju Mastery", "bijumastery"}}},
        };
        private final java.util.List<int[]> headers = new java.util.ArrayList<>();

        private final java.util.Map<Button, Boolean> toggled = new java.util.HashMap<>();

        CheatsScreen() {
            super(Component.m_237113_("Cheats"));
            cheatToggles = -1;
            NinjaNet.sendAction(NinjaNet.TOGGLES, 0.0F);
        }

        void refresh() {
            m_232761_();
        }

        /** Its bit in cheatToggles, or -1 if this command isn't a toggle. */
        private static int bit(String command) {
            return java.util.Arrays.asList("infchakra", "nocd", "nofall", "fastcharge", "ninjacombat", "jutsudrops").indexOf(command);
        }

        @Override
        int labelColor(Button b) {
            Boolean on = toggled.get(b);
            return on == null ? super.labelColor(b) : on ? 0x55FF55 : 0xFF7777;
        }

        private int left() {
            return cx() - (COLS * BUTTON_W + (COLS - 1) * GAP) / 2;
        }

        @Override
        void content() {
            headers.clear();
            toggled.clear();
            int y = 28;
            for (Object[] s : SECTIONS) {
                headers.add(new int[] {y});
                y += HEADER;
                String[][] buttons = (String[][]) s[1];
                for (int i = 0; i < buttons.length; i++) {
                    addCommand(buttons[i][0], buttons[i][1], left() + i % COLS * (BUTTON_W + GAP), y + i / COLS * (BUTTON_H + GAP), BUTTON_W);
                }
                y += (buttons.length + COLS - 1) / COLS * (BUTTON_H + GAP) + 4;
            }
            headers.add(new int[] {y});
            y += HEADER;
            int total = COLS * BUTTON_W + (COLS - 1) * GAP;
            int small = (total - 10 * GAP) / 11;
            for (int tails = 1; tails <= 11; tails++) {
                addCommand(tails == 11 ? "X" : String.valueOf(tails), tails == 11 ? "tailedbeast remove" : "tailedbeast " + tails,
                        left() + (tails - 1) * (small + GAP), y, small);
            }
        }

        private void addCommand(String label, String command, int x, int y, int w) {
            int bit = bit(command);
            boolean known = bit >= 0 && cheatToggles >= 0;
            boolean on = known && (cheatToggles & 1 << bit) != 0;
            Button button = m_142416_(Button.m_253074_(Component.m_237113_(known ? label + (on ? " ON" : " OFF") : label), b -> {
                runCommand(command);
                if (bit >= 0) {
                    NinjaNet.sendAction(NinjaNet.TOGGLES, 0.0F);
                }
            }).m_252987_(x, y, w, BUTTON_H).m_253136_());
            if (known) {
                toggled.put(button, on);
            }
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, "Cheats", cx(), 12, 0xFFFFFF);
            for (int i = 0; i < headers.size(); i++) {
                section(g, i < SECTIONS.length ? (String) SECTIONS[i][0] : "Tailed Beast", left(), headers.get(i)[0]);
            }
            g.m_280137_(this.f_96547_, "/element, /givejutsu, /ryo, /ninjalevel, /maxchakra for the rest",
                    cx(), this.f_96544_ - 12, 0x77777F);
            super.m_88315_(g, mouseX, mouseY, partialTick);
        }
    }

    /** Every eye /eye gives, as icons by family: click one to get it, then switch with the Dojutsu wheel. */
    private static final class EyesScreen extends TabScreen {
        private static final int CELL = 22;
        private static final int HEADER = 13;
        private static final String[] FAMILIES = {"Sharingan", "Mangekyo", "Rinnegan", "Byakugan", "Other"};

        private record Cell(net.minecraft.world.item.ItemStack stack, Button button) {
        }

        private final java.util.List<Cell> cells = new java.util.ArrayList<>();
        private final java.util.List<Object[]> headers = new java.util.ArrayList<>();

        /** The dojutsu slots row (EyeSlots): Left / Right slot cells, then the eyes in your inventory with L / R buttons. */
        private record SlotCell(int side, net.minecraft.world.item.ItemStack stack, boolean active, boolean missing, Button button) {
        }

        private record OwnEye(net.minecraft.world.item.ItemStack stack, int x, int y) {
        }

        private static final int SLOTS_Y = 52;
        /** Your inventory's eyes get their own row under the slots (side by side the headers overlapped: user screenshot). */
        private static final int OWN_Y = 98;
        private static final int LIST_Y = 148;
        private final java.util.List<SlotCell> slotCells = new java.util.ArrayList<>();
        private final java.util.List<OwnEye> ownEyes = new java.util.ArrayList<>();

        EyesScreen() {
            super(Component.m_237113_("Eyes"));
        }

        void refresh() {
            m_232761_();
        }

        private void slotsRow(int left) {
            slotCells.clear();
            ownEyes.clear();
            LocalPlayer p = this.f_96541_.f_91074_;
            if (p == null) {
                return;
            }
            EyeSlotsClient.Eyes e = EyeSlotsClient.mine();
            net.minecraft.world.item.ItemStack head = p.m_6844_(net.minecraft.world.entity.EquipmentSlot.HEAD);
            for (int i = 0; i < 2; i++) {
                int side = i == 0 ? EyeSlots.LEFT : EyeSlots.RIGHT;
                boolean active = e != null && e.active() == side;
                net.minecraft.world.item.ItemStack st = e == null ? net.minecraft.world.item.ItemStack.f_41583_
                        : active ? head : side == EyeSlots.LEFT ? e.left() : e.right();
                boolean missing = e != null && (side == EyeSlots.LEFT ? e.missLeft() : e.missRight());
                Button b = Button.m_253074_(Component.m_237119_(), btn -> {
                    if (!st.m_41619_()) {
                        NinjaNet.sendAction(NinjaNet.EYE_SLOT, 3000.0F + side);
                    }
                }).m_252987_(left + i * 84, SLOTS_Y, 24, 24).m_253136_();
                m_142416_(b);
                slotCells.add(new SlotCell(side, st, active, missing, b));
            }
            int x = left;
            java.util.List<net.minecraft.world.item.ItemStack> inv = p.m_150109_().f_35974_;
            for (int idx = 0; idx < inv.size() && x < this.f_96543_ - 30; idx++) {
                net.minecraft.world.item.ItemStack st = inv.get(idx);
                if (!DojutsuWheel.isEye(st)) {
                    continue;
                }
                int index = idx;
                m_142416_(Button.m_253074_(Component.m_237113_("L"), btn -> NinjaNet.sendAction(NinjaNet.EYE_SLOT, (float) (EyeSlots.LEFT * 1000 + index)))
                        .m_252987_(x, OWN_Y + 20, 12, 11).m_253136_());
                m_142416_(Button.m_253074_(Component.m_237113_("R"), btn -> NinjaNet.sendAction(NinjaNet.EYE_SLOT, (float) (EyeSlots.RIGHT * 1000 + index)))
                        .m_252987_(x + 13, OWN_Y + 20, 12, 11).m_253136_());
                ownEyes.add(new OwnEye(st, x + 4, OWN_Y));
                x += 30;
            }
        }

        private static String family(String name) {
            if (name.contains("rinne") || name.contains("tenseigan")) {
                return "Rinnegan";
            }
            if (name.contains("mangekyo") || name.contains("ems")) {
                return "Mangekyo";
            }
            if (name.contains("sharingan")) {
                return "Sharingan";
            }
            return name.contains("byakugan") ? "Byakugan" : "Other";
        }

        private static net.minecraft.world.item.ItemStack icon(String name) {
            net.minecraft.world.item.ItemStack own = new net.minecraft.world.item.ItemStack(
                    net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("ninjatools", name)));
            return !own.m_41619_() ? own : new net.minecraft.world.item.ItemStack(
                    net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("narutomod", name + "helmet")));
        }

        @Override
        void content() {
            cells.clear();
            headers.clear();
            int left = TabScreen.SIDE + 16;
            slotsRow(left);
            int cols = Math.max(1, (this.f_96543_ - left - 12) / CELL);
            int y = LIST_Y;
            for (String f : FAMILIES) {
                int n = 0;
                int top = y + HEADER;
                for (String name : NinjaTools.eyeNames()) {
                    net.minecraft.world.item.ItemStack stack = icon(name);
                    if (!family(name).equals(f) || stack.m_41619_()) {
                        continue;
                    }
                    Button b = Button.m_253074_(Component.m_237119_(), btn -> runCommand("eye " + name))
                            .m_252987_(left + n % cols * CELL, top + n / cols * CELL, CELL - 2, CELL - 2).m_253136_();
                    m_142416_(b);
                    cells.add(new Cell(stack, b));
                    n++;
                }
                if (n > 0) {
                    headers.add(new Object[] {f, left, y});
                    y = top + (n + cols - 1) / cols * CELL + 3;
                }
            }
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, "Eyes", cx(), 12, 0xFFFFFF);
            g.m_280137_(this.f_96547_, "Hold " + WHEEL.m_90863_().getString() + " to pick your active eye.", cx(), 25, 0xAAAAAA);
            int left = TabScreen.SIDE + 16;
            section(g, "Eye slots (click to take out)", left, SLOTS_Y - 12);
            section(g, ownEyes.isEmpty() ? "Your eyes: none in your inventory" : "Your eyes (L / R = put in slot)", left, OWN_Y - 12);
            section(g, "Get one (cheat):", left, LIST_Y - 12);
            for (Object[] h : headers) {
                section(g, (String) h[0], (int) h[1], (int) h[2]);
            }
            super.m_88315_(g, mouseX, mouseY, partialTick);
            for (SlotCell s : slotCells) {
                int x = s.button().m_252754_();
                int y = s.button().m_252907_();
                g.m_280056_(this.f_96547_, s.side() == EyeSlots.LEFT ? "Left" : "Right", x + 28, y + 3, 0xFFFFFF, false);
                String state = s.active() ? "active" : !s.stack().m_41619_() ? "in slot" : s.missing() ? "plucked" : "empty";
                g.m_280056_(this.f_96547_, state, x + 28, y + 13, s.active() ? 0x55FF55 : s.missing() ? 0xFF5555 : 0x999999, false);
                if (!s.stack().m_41619_()) {
                    g.m_280203_(s.stack(), x + 4, y + 4);
                    if (mouseX >= x && mouseX < x + 24 && mouseY >= y && mouseY < y + 24) {
                        g.m_280653_(this.f_96547_, s.stack().m_41786_(), cx(), this.f_96544_ - 12, 0xFFFFFF);
                    }
                }
            }
            for (OwnEye o : ownEyes) {
                g.m_280203_(o.stack(), o.x(), o.y());
                if (mouseX >= o.x() && mouseX < o.x() + 16 && mouseY >= o.y() && mouseY < o.y() + 16) {
                    g.m_280653_(this.f_96547_, o.stack().m_41786_(), cx(), this.f_96544_ - 12, 0xFFFFFF);
                }
            }
            for (Cell c : cells) {
                int x = c.button().m_252754_();
                int y = c.button().m_252907_();
                g.m_280203_(c.stack(), x + 2, y + 2);
                if (mouseX >= x && mouseX < x + CELL - 2 && mouseY >= y && mouseY < y + CELL - 2) {
                    g.m_280653_(this.f_96547_, c.stack().m_41786_(), cx(), this.f_96544_ - 12, 0xFFFFFF);
                }
            }
        }
    }

    /** The Cheats tab's ON/OFF bits from the server (NinjaTools.toggleBits); -1 until they arrive. */
    private static int cheatToggles = -1;

    static void toggles(int bits) {
        cheatToggles = bits;
        if (Minecraft.m_91087_().f_91080_ instanceof CheatsScreen screen) {
            screen.refresh();
        }
    }

    /** The Modes menu's state from the server: modes you can switch (bit per id) and those on; -1 until it arrives. */
    static int modesAvailable = -1;
    static int modesActive;

    /** NinjaNet.SelfMotion: set your own motion (faster than a motion packet carries). */
    static void selfMotion(double x, double y, double z) {
        LocalPlayer p = Minecraft.m_91087_().f_91074_;
        if (p != null) {
            p.m_20334_(x, y, z);
        }
    }

    static void modes(int available, int active) {
        modesAvailable = available;
        modesActive = active;
        if (Minecraft.m_91087_().f_91080_ instanceof ModesScreen screen) {
            screen.refresh();
        }
    }

    /** Travel (Travel): one button per place, with what it is; Home takes you back to where you left from. */
    /** From NinjaNet.EyeSlotsFx: the Eyes tab redraws if it's open. */
    static void eyesChanged() {
        if (Minecraft.m_91087_().f_91080_ instanceof EyesScreen s) {
            s.refresh();
        }
    }

    /** From NinjaNet.TaijutsuSync: your taijutsu moves turned off (the Taijutsu tab draws from it every frame). */
    static void taijutsuSynced(long off) {
        Minecraft mc = Minecraft.m_91087_();
        Taijutsu.clientOff = off;
        Taijutsu.clientSelf = mc.f_91074_ != null ? mc.f_91074_.m_20148_() : null;
    }

    /**
     * The taijutsu skill tree (Taijutsu.java): two rows of four branches, each a column of move boxes joined by a
     * line; green = on, grey = off; click one to flip it; hover for what it does. Scrolls if the window is short.
     */
    private static final class TaijutsuScreen extends TabScreen {
        private static final int TOP = 44;
        private static final int HEAD = 13;
        private static final int BOX_H = 14;
        private static final int STEP = 19;
        private static final int ROW_GAP = 8;
        private static final int[] ACCENT = {0xFFFF8844, 0xFFFF5555, 0xFFFFCC44, 0xFF55CCFF, 0xFFFF77CC, 0xFFAA88FF, 0xFFFFFF77};
        private int scroll;
        /** The red "same input" message and until when it shows (client ticks). */
        private String error;
        private int errorUntil;

        TaijutsuScreen() {
            super(Component.m_237113_("Taijutsu"));
            NinjaNet.sendAction(NinjaNet.TAIJUTSU, -1.0F);
        }

        @Override
        void content() {
        }

        private int colW() {
            return Math.min(118, (this.f_96543_ - TabScreen.SIDE - 16) / 4);
        }

        private int left() {
            return cx() - colW() * 2;
        }

        private int rowH() {
            int most = 0;
            for (int[] b : Taijutsu.BRANCHES) {
                most = Math.max(most, b.length);
            }
            return HEAD + most * STEP;
        }

        /** {x, y, w} of branch b's i-th box, scrolled. */
        private int[] box(int b, int i) {
            int x = left() + (b % 4) * colW() + 4;
            int y = TOP + (b / 4) * (rowH() + ROW_GAP) + HEAD + i * STEP - scroll;
            return new int[] {x, y, colW() - 8};
        }

        private int maxScroll() {
            return Math.max(0, TOP + 2 * rowH() + ROW_GAP + 6 - this.f_96544_);
        }

        @Override
        public boolean m_6050_(double mouseX, double mouseY, double delta) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.round(delta * 14)));
            return true;
        }

        @Override
        public boolean m_6375_(double mouseX, double mouseY, int button) {
            if (button == 0) {
                for (int b = 0; b < Taijutsu.BRANCHES.length; b++) {
                    for (int i = 0; i < Taijutsu.BRANCHES[b].length; i++) {
                        int[] r = box(b, i);
                        if (mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + BOX_H && r[1] >= TOP - 4) {
                            int id = Taijutsu.BRANCHES[b][i];
                            int other = (Taijutsu.clientOff & 1L << id) != 0L ? Taijutsu.clash(Taijutsu.clientOff, id) : -1;
                            if (other >= 0) {
                                // Same input as a move that's on: refused, with why.
                                error = Taijutsu.NAMES[other] + " already uses " + Taijutsu.INPUT[id] + ". Turn it off first.";
                                errorUntil = clientTicks + 80;
                                Minecraft.m_91087_().f_91074_.m_5496_(SoundEvents.f_12490_.m_203334_(), 0.5F, 0.5F);
                                return true;
                            }
                            error = null;
                            NinjaNet.sendAction(NinjaNet.TAIJUTSU, (float) id);
                            Minecraft.m_91087_().f_91074_.m_5496_(SoundEvents.f_12490_.m_203334_(), 0.4F, Taijutsu.on(Minecraft.m_91087_().f_91074_, Taijutsu.BRANCHES[b][i]) ? 0.8F : 1.4F);
                            return true;
                        }
                    }
                }
            }
            return super.m_6375_(mouseX, mouseY, button);
        }

        private void label(GuiGraphics g, String text, int x, int y, int w, int colour) {
            int tw = this.f_96547_.m_92895_(text);
            if (tw <= w - 6) {
                g.m_280056_(this.f_96547_, text, x + (w - tw) / 2, y, colour, false);
                return;
            }
            float k = (w - 6) / (float) tw;
            g.m_280168_().m_85836_();
            g.m_280168_().m_252880_(x + 3, y + (1.0F - k) * 4.0F, 0.0F);
            g.m_280168_().m_85841_(k, k, 1.0F);
            g.m_280056_(this.f_96547_, text, 0, 0, colour, false);
            g.m_280168_().m_85849_();
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            int hover = -1;
            for (int b = 0; b < Taijutsu.BRANCHES.length; b++) {
                int[] first = box(b, 0);
                int accent = ACCENT[b];
                int hy = first[1] - HEAD;
                if (hy >= TOP - 4) {
                    label(g, Taijutsu.BRANCH_NAMES[b].toUpperCase(), first[0], hy + 1, first[2], accent & 0xFFFFFF);
                }
                int[] moves = Taijutsu.BRANCHES[b];
                for (int i = 0; i < moves.length; i++) {
                    int[] r = box(b, i);
                    if (r[1] < TOP - 4) {
                        continue;
                    }
                    boolean on = Taijutsu.on(this.f_96541_.f_91074_, moves[i]);
                    boolean hot = mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + BOX_H;
                    if (hot) {
                        hover = moves[i];
                    }
                    if (i + 1 < moves.length) {
                        int lx = r[0] + r[2] / 2;
                        g.m_280509_(lx, r[1] + BOX_H, lx + 1, r[1] + STEP, on ? (accent & 0x00FFFFFF) | 0x90000000 : 0x60808080);
                    }
                    int border = on ? accent : 0xFF4A4A52;
                    g.m_280509_(r[0], r[1], r[0] + r[2], r[1] + BOX_H, border);
                    g.m_280509_(r[0] + 1, r[1] + 1, r[0] + r[2] - 1, r[1] + BOX_H - 1, on ? (hot ? 0xFF2C3A2C : 0xFF1C261C) : (hot ? 0xFF303036 : 0xFF202024));
                    label(g, Taijutsu.NAMES[moves[i]], r[0], r[1] + 3, r[2], on ? 0xFFFFFF : 0x6A6A72);
                }
            }
            // Title over the scrolled tree.
            g.m_280509_(TabScreen.SIDE, 0, this.f_96543_, TOP - 4, 0xFF15101A);
            g.m_280137_(this.f_96547_, "Taijutsu", cx(), 12, 0xFFFFFF);
            if (error != null && clientTicks < errorUntil) {
                g.m_280137_(this.f_96547_, error, cx(), 26, 0xFF5555);
            } else {
                g.m_280137_(this.f_96547_, "Click a move to turn it on or off. Combo punches and guard are always on.", cx(), 26, 0xAAAAAA);
            }
            super.m_88315_(g, mouseX, mouseY, partialTick);
            if (hover >= 0) {
                boolean on = Taijutsu.on(this.f_96541_.f_91074_, hover);
                java.util.List<net.minecraft.util.FormattedCharSequence> tip = new java.util.ArrayList<>();
                tip.add(Component.m_237113_(Taijutsu.NAMES[hover]).m_130940_(on ? ChatFormatting.GREEN : ChatFormatting.GRAY).m_7532_());
                tip.addAll(this.f_96547_.m_92923_(Component.m_237113_(Taijutsu.INFO[hover]), 200));
                tip.addAll(this.f_96547_.m_92923_(Component.m_237113_("Input: " + Taijutsu.INPUT[hover]).m_130940_(ChatFormatting.YELLOW), 200));
                tip.add(Component.m_237113_(on ? "ON - click to turn off" : "OFF - click to turn on").m_130940_(ChatFormatting.DARK_GRAY).m_7532_());
                g.m_280245_(this.f_96547_, tip, mouseX, mouseY);
            }
        }
    }

    /** From NinjaNet.ClanSync: your clan; the Clans tab redraws if it's open. */
    static void clanSynced(int clan) {
        Minecraft mc = Minecraft.m_91087_();
        Clans.clientClan = clan;
        Clans.clientSelf = mc.f_91074_ != null ? mc.f_91074_.m_20148_() : null;
        if (mc.f_91080_ instanceof ClansScreen s) {
            s.refresh();
        }
    }

    /**
     * Clans (Clans.java): a card per clan with its passives and clan-only locks, Join / Leave; switch any time.
     * 4.308.0 (6 clans): two columns when the screen is wide enough, row heights fit the taller card.
     */
    private static final class ClansScreen extends TabScreen {
        private static final int CARD_W = 330;
        private static final int GAP = 8;
        private static final int LINE = 11;
        private static final int TOP = 56;
        /** Scrolled down this far when the cards don't fit (one column, big GUI scale). */
        private static int scroll;

        ClansScreen() {
            super(Component.m_237113_("Clans"));
            NinjaNet.sendAction(NinjaNet.CLAN, -1.0F);
        }

        void refresh() {
            m_232761_();
        }

        private int cardH(int id) {
            int locks = Clans.LOCKS[id].length;
            return 22 + (Clans.PASSIVES[id].length + 1 + (locks > 0 ? locks + 1 : 0)) * LINE + 6;
        }

        /** 88 = TabScreen.SIDE (the tab list on the left). */
        private int cols() {
            return this.f_96543_ - 88 >= CARD_W * 2 + GAP + 20 ? 2 : 1;
        }

        /** Top-left corner of a card: {x, y}. */
        private int[] at(int id) {
            int cols = cols();
            int i = id - 1;
            int col = i % cols;
            int row = i / cols;
            int left = cx() - (cols * CARD_W + (cols - 1) * GAP) / 2;
            int y = TOP - scroll;
            for (int r = 0; r < row; r++) {
                y += rowH(r, cols) + GAP;
            }
            return new int[] {left + col * (CARD_W + GAP), y};
        }

        private int maxScroll() {
            int cols = cols();
            int h = 0;
            for (int r = 0; r * cols + 1 < Clans.NAMES.length; r++) {
                h += rowH(r, cols) + GAP;
            }
            return Math.max(0, TOP + h - this.f_96544_);
        }

        @Override
        public boolean m_6050_(double mouseX, double mouseY, double delta) {
            int was = scroll;
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.round(delta * 14)));
            if (scroll != was) {
                m_232761_();
            }
            return true;
        }

        private int rowH(int row, int cols) {
            int h = 0;
            for (int c = 0; c < cols; c++) {
                int id = 1 + row * cols + c;
                if (id < Clans.NAMES.length) {
                    h = Math.max(h, cardH(id));
                }
            }
            return h;
        }

        @Override
        void content() {
            scroll = Math.max(0, Math.min(maxScroll(), scroll));
            for (int id = 1; id < Clans.NAMES.length; id++) {
                int clan = id;
                boolean mine = Clans.clientClan == id;
                int[] xy = at(id);
                if (xy[1] + 6 < TOP) {
                    continue;   // scrolled up under the header
                }
                m_142416_(Button.m_253074_(Component.m_237113_(mine ? "Leave" : "Join"), b -> NinjaNet.sendAction(NinjaNet.CLAN, (float) clan))
                        .m_252987_(xy[0] + CARD_W - 64, xy[1] + 6, 56, 16).m_253136_());
            }
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, "Clans", cx(), 12, 0xFFFFFF);
            g.m_280137_(this.f_96547_, "Pick a clan: its passives, plus clan-only things. Switch any time.", cx(), 26, 0xAAAAAA);
            int own = Clans.clientClan;
            g.m_280137_(this.f_96547_, "Your clan: " + Clans.NAMES[own], cx(), 40, Clans.COLOURS[own]);
            int cols = cols();
            g.m_280588_(0, TOP - 2, this.f_96543_, this.f_96544_);
            for (int id = 1; id < Clans.NAMES.length; id++) {
                int[] xy = at(id);
                int x = xy[0];
                int y = xy[1];
                int h = rowH((id - 1) / cols, cols);
                boolean mine = own == id;
                g.m_280509_(x, y, x + CARD_W, y + h, mine ? 0xC0142414 : 0xC01A1A22);
                g.m_280509_(x, y, x + 3, y + h, 0xFF000000 | Clans.COLOURS[id]);
                g.m_280056_(this.f_96547_, Clans.NAMES[id] + (mine ? "  (your clan)" : ""), x + 10, y + 10, Clans.COLOURS[id], false);
                int ly = y + 28;
                g.m_280056_(this.f_96547_, "Passives", x + 10, ly, 0xFFAA00, false);
                ly += LINE;
                for (String s : Clans.PASSIVES[id]) {
                    g.m_280056_(this.f_96547_, (s.startsWith(" ") ? "  " : "+ ") + s.trim(), x + 14, ly, 0xCCEECC, false);
                    ly += LINE;
                }
                if (Clans.LOCKS[id].length > 0) {
                    g.m_280056_(this.f_96547_, "Only for this clan", x + 10, ly, 0xFFAA00, false);
                    ly += LINE;
                    for (String s : Clans.LOCKS[id]) {
                        g.m_280056_(this.f_96547_, "- " + s, x + 14, ly, 0xEECCAA, false);
                        ly += LINE;
                    }
                }
            }
            g.m_280618_();
            super.m_88315_(g, mouseX, mouseY, partialTick);
        }
    }

    private static final class TravelScreen extends TabScreen {
        private static final int ROW = 26;

        TravelScreen() {
            super(Component.m_237113_("Travel"));
        }

        @Override
        void content() {
            int x = cx() - 190;
            for (int id = 0; id < Travel.PLACES.length; id++) {
                int place = id;
                m_142416_(Button.m_253074_(Component.m_237113_(Travel.PLACES[id]), b -> {
                    NinjaNet.sendAction(NinjaNet.TRAVEL, (float) place);
                    this.f_96541_.m_91152_(null);
                }).m_252987_(x, 46 + id * ROW, 130, 20).m_253136_());
            }
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, "Travel", cx(), 12, 0xFFFFFF);
            g.m_280137_(this.f_96547_, "Where to? Home brings you back to where you were before you left.", cx(), 26, 0xAAAAAA);
            for (int id = 0; id < Travel.PLACES.length; id++) {
                g.m_280056_(this.f_96547_, Travel.INFO[id], cx() - 50, 46 + id * ROW + 6, 0xAAAAAA, false);
            }
            super.m_88315_(g, mouseX, mouseY, partialTick);
        }
    }

    /** Modes: a card per mode, grouped by character; click one to switch it (ON / READY / LOCKED and what it needs). */
    private static final class ModesScreen extends TabScreen {
        private static final int CARD_H = 40;
        private static final int GAP = 6;
        private static final int COLS = 3;
        private static final int HEADER = 13;
        private final java.util.Map<Button, Integer> cards = new java.util.LinkedHashMap<>();
        private final java.util.Map<Button, Integer> slotButtons = new java.util.LinkedHashMap<>();
        private final java.util.List<Object[]> headers = new java.util.ArrayList<>();

        ModesScreen() {
            super(Component.m_237113_("Modes"));
            modesAvailable = -1;
            NinjaNet.sendAction(NinjaNet.MODES, -1.0F);
        }

        void refresh() {
            m_232761_();
        }

        private int cardW() {
            return Math.min(132, (this.f_96543_ - TabScreen.SIDE - 24 - (COLS - 1) * GAP) / COLS);
        }

        private int left() {
            return cx() - (COLS * cardW() + (COLS - 1) * GAP) / 2;
        }

        @Override
        boolean drawsOwn(Button b) {
            return cards.containsKey(b) || slotButtons.containsKey(b);
        }

        @Override
        void content() {
            cards.clear();
            slotButtons.clear();
            headers.clear();
            if (modesAvailable < 0) {
                return;
            }
            int w = cardW();
            int y = 42;
            for (Object[] group : Modes.GROUPS) {
                headers.add(new Object[] {group[0], y});
                y += HEADER;
                int[] ids = (int[]) group[1];
                for (int i = 0; i < ids.length; i++) {
                    int mode = ids[i];
                    Button b = Button.m_253074_(Component.m_237113_(Modes.SHORT[mode]), btn -> NinjaNet.sendAction(NinjaNet.MODE_SLOT, (float) (1000 + mode)))
                            .m_252987_(left() + i % COLS * (w + GAP), y + i / COLS * (CARD_H + GAP), w, CARD_H).m_253136_();
                    b.f_93623_ = (modesAvailable & 1 << mode) != 0;
                    // Slot buttons: put this mode in Mode 1 / Mode 2 (again: take it out). Added BEFORE the card so a
                    // click on "2" reaches it (the card under it used to take every click = always Mode 1).
                    for (int sl = 0; sl < 2; sl++) {
                        int which = sl;
                        Button sb = Button.m_253074_(Component.m_237113_(String.valueOf(sl + 1)),
                                        btn -> NinjaNet.sendAction(NinjaNet.MODE_SLOT, (float) (which * 100 + mode)))
                                .m_252987_(b.m_252754_() + w - 30 + sl * 14, b.m_252907_() + CARD_H - 15, 12, 12).m_253136_();
                        m_142416_(sb);
                        slotButtons.put(sb, which * 100 + mode);
                    }
                    m_142416_(b);
                    cards.put(b, mode);
                }
                y += (ids.length + COLS - 1) / COLS * (CARD_H + GAP) + 4;
            }
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, "Modes", cx(), 12, 0xFFFFFF);
            g.m_280137_(this.f_96547_, "Click a card (or its 1) = Mode 1, its 2 = Mode 2. Transform with Mode 1 "
                    + KARMA.m_90863_().getString() + " / Mode 2 " + MODE2.m_90863_().getString() + " (sneak = off).", cx(), 26, 0xAAAAAA);
            if (modesAvailable < 0) {
                g.m_280137_(this.f_96547_, "...", cx(), 52, 0xAAAAAA);
            }
            for (Object[] h : headers) {
                section(g, ((String) h[0]).toUpperCase(java.util.Locale.ROOT), left(), (int) h[1]);
            }
            super.m_88315_(g, mouseX, mouseY, partialTick);
            String hoverNeed = null;
            for (java.util.Map.Entry<Button, Integer> e : cards.entrySet()) {
                Button b = e.getKey();
                int id = e.getValue();
                int x = b.m_252754_();
                int y = b.m_252907_();
                boolean hot = mouseX >= x && mouseX < x + b.m_5711_() && mouseY >= y && mouseY < y + b.m_93694_();
                boolean on = (modesActive & 0xFFFF & 1 << id) != 0;
                boolean can = (modesAvailable & 1 << id) != 0;
                ModesWheel.card(g, this.f_96547_, x, y, b.m_5711_(), b.m_93694_(), id, on, can, false, hot, true);
                for (int sl = 0; sl < 2; sl++) {
                    int bx = x + b.m_5711_() - 30 + sl * 14;
                    int by = y + CARD_H - 15;
                    boolean in = (modesActive >>> (16 + sl * 5) & 31) == id + 1;
                    g.m_280509_(bx, by, bx + 12, by + 12, in ? 0xFFFFD040 : 0xFF2A2A34);
                    g.m_280056_(this.f_96547_, String.valueOf(sl + 1), bx + 3, by + 2, in ? 0x000000 : 0xCCCCCC, false);
                }
                if (hot && !can) {
                    hoverNeed = "Needs " + Modes.INFO[id][1];
                }
            }
            if (hoverNeed != null) {
                g.m_280137_(this.f_96547_, hoverNeed, cx(), this.f_96544_ - 12, 0xFF7777);
            }
        }
    }

    /** Teams (Teams): every team with its members; create one, join one, leave yours. No op needed. */
    private static final class TeamsScreen extends TabScreen {
        private static final int ROW = 24;

        TeamsScreen() {
            super(Component.m_237113_("Teams"));
            teamList = null;
            NinjaNet.teamAction(Teams.LIST, "");
        }

        void refresh() {
            m_232761_();
        }

        @Override
        void content() {
            if (teamList == null) {
                return;
            }
            int cx = cx();
            m_142416_(Button.m_253074_(Component.m_237113_("Create team"), b -> NinjaNet.teamAction(Teams.CREATE, ""))
                    .m_252987_(cx - 154, 34, 100, 20).m_253136_());
            Button leave = Button.m_253074_(Component.m_237113_("Leave team"), b -> NinjaNet.teamAction(Teams.LEAVE, ""))
                    .m_252987_(cx + 54, 34, 100, 20).m_253136_();
            leave.f_93623_ = !myTeam.isEmpty();
            m_142416_(leave);
            int y = 66;
            for (Teams.Entry e : teamList) {
                String name = e.name();
                Button join = Button.m_253074_(Component.m_237113_(name.equals(myTeam) ? "Yours" : "Join"),
                        b -> NinjaNet.teamAction(Teams.JOIN, name)).m_252987_(cx - 210, y, 50, 20).m_253136_();
                join.f_93623_ = !name.equals(myTeam);
                m_142416_(join);
                y += ROW;
            }
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, "Teams", cx(), 12, 0xFFFFFF);
            g.m_280137_(this.f_96547_, "Teammates can't hurt each other. Team Ultimates need a teammate.", cx(), 22, 0xAAAAAA);
            if (teamList == null) {
                g.m_280137_(this.f_96547_, "...", cx(), 72, 0xAAAAAA);
            } else if (teamList.isEmpty()) {
                g.m_280137_(this.f_96547_, "No teams yet: create one.", cx(), 72, 0xAAAAAA);
            } else {
                int x = cx() - 150;
                int y = 66;
                for (Teams.Entry e : teamList) {
                    g.m_280056_(this.f_96547_, e.display(), x, y + 6, 0xFF000000 | e.color(), true);
                    String members = e.members().isEmpty() ? "(empty)" : String.join(", ", e.members());
                    int w = this.f_96547_.m_92895_(e.display()) + 10;
                    g.m_280056_(this.f_96547_, this.f_96547_.m_92834_(members, 360 - w), x + w, y + 6, 0xDDDDDD, false);
                    y += ROW;
                }
            }
            super.m_88315_(g, mouseX, mouseY, partialTick);
        }
    }

    /**
     * Pick the Ultimate the Super key does (Ultimates): only ones you meet the conditions for can be picked (the rest
     * are greyed out, with what they need); Auto is the old behaviour.
     */
    private static final class UltimatesScreen extends TabScreen {
        private static final int ROW = 24;

        UltimatesScreen() {
            super(Component.m_237113_("Ultimates"));
            ultAvailable = -1L;
            NinjaNet.sendAction(NinjaNet.ULTIMATES, -1.0F);
        }

        /** The open tab (Ultimates.CATEGORIES), kept while the game runs. */
        private static String tab = Ultimates.CATEGORIES[0];

        private int top() {
            return 66;
        }

        void refresh() {
            m_232761_();
        }

        /** The Ultimates on the open tab, in menu order (Ultimates.ORDER). */
        private static java.util.List<Integer> shown() {
            java.util.List<Integer> ids = new java.util.ArrayList<>();
            for (int id : Ultimates.ORDER) {
                if (Ultimates.INFO[id][2].equals(tab)) {
                    ids.add(id);
                }
            }
            for (int id = 0; id < Ultimates.INFO.length; id++) {
                if (Ultimates.INFO[id][2].equals(tab) && !ids.contains(id)) {
                    ids.add(id);
                }
            }
            return ids;
        }

        /** Left edge of the list; the names column is NAME_W wide, the condition text follows. */
        private static final int NAME_W = 190;

        private int listX() {
            return Math.max(TabScreen.SIDE + 8, cx() - 200);
        }

        @Override
        void content() {
            // The tabs; the one holding your pick is marked.
            int n = Ultimates.CATEGORIES.length;
            int tabW = Math.min(58, (this.f_96543_ - TabScreen.SIDE - 16) / n - 2);
            int tx = cx() - (n * (tabW + 2)) / 2;
            if (!java.util.Arrays.asList(Ultimates.CATEGORIES).contains(tab)) {
                tab = Ultimates.CATEGORIES[0];
            }
            for (String c : Ultimates.CATEGORIES) {
                boolean picked = ultSelected >= 0 && ultSelected < Ultimates.INFO.length && Ultimates.INFO[ultSelected][2].equals(c);
                Button b = Button.m_253074_(Component.m_237113_((picked ? "* " : "") + c), btn -> {
                    tab = c;
                    refresh();
                }).m_252987_(tx, 38, tabW, 20).m_253136_();
                b.f_93623_ = !c.equals(tab);
                m_142416_(b);
                tx += tabW + 2;
            }
            if (ultAvailable < 0) {
                return;
            }
            int x = listX();
            addPick(-2, ultSelected == -1 ? "> Auto <" : "Auto", true, x, top(), "Super picks for you: the best one your gear and form allow");
            int row = 1;
            for (int id : shown()) {
                String name = Ultimates.INFO[id][0];
                boolean can = (ultAvailable & 1L << id) != 0;
                addPick(id, ultSelected == id ? "> " + name + " <" : name, can, x, top() + row * ROW,
                        (can ? "Ready. " : "Needs: ") + Ultimates.INFO[id][1]);
                row++;
            }
        }

        private void addPick(int id, String label, boolean can, int x, int y, String tip) {
            Button b = Button.m_253074_(Component.m_237113_(label), btn -> NinjaNet.sendAction(NinjaNet.ULTIMATES, (float) id))
                    .m_252987_(x, y, NAME_W, 20)
                    .m_253136_();
            b.f_93623_ = can;
            b.m_257544_(net.minecraft.client.gui.components.Tooltip.m_257550_(Component.m_237113_(tip)));
            m_142416_(b);
        }

        /** Cut to fit the width, with "..." (hover the name for the whole line). */
        private String fit(String text, int width) {
            if (width <= 0 || this.f_96547_.m_92895_(text) <= width) {
                return text;
            }
            return this.f_96547_.m_92834_(text, Math.max(0, width - this.f_96547_.m_92895_("..."))) + "...";
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, "Ultimates", cx(), 12, 0xFFFFFF);
            g.m_280137_(this.f_96547_, "What " + SUPER.m_90863_().getString() + " does at full meter. Hover one to see what it needs.",
                    cx(), 26, 0xAAAAAA);
            if (ultAvailable < 0) {
                g.m_280137_(this.f_96547_, "...", cx(), top() + 6, 0xAAAAAA);
            } else {
                int x = listX() + NAME_W + 8;
                int room = this.f_96543_ - x - 8;
                g.m_280056_(this.f_96547_, fit("best one your gear and form allow", room), x, top() + 6, 0xAAAAAA, false);
                int row = 1;
                for (int id : shown()) {
                    boolean can = (ultAvailable & 1L << id) != 0;
                    g.m_280056_(this.f_96547_, fit(can ? "ready" : "needs " + Ultimates.INFO[id][1], room), x, top() + row * ROW + 6,
                            can ? 0x55FF55 : 0xFF7777, false);
                    row++;
                }
            }
            super.m_88315_(g, mouseX, mouseY, partialTick);
        }
    }

    /** Every combat move and its input (or, `news`, what's new), with your current key bindings; scroll to read. */
    private static final class MovesScreen extends TabScreen {
        private static final int LINE = 11;
        private static final int TOP = 32;
        private final boolean news;
        private String[][] lines = new String[0][];
        private int scroll;

        MovesScreen(boolean news) {
            super(Component.m_237113_(news ? "What's New" : "Moves"));
            this.news = news;
        }

        private static String k(KeyMapping key) {
            return key.m_90863_().getString();
        }

        @Override
        void content() {
            Minecraft mc = this.f_96541_;
            String atk = k(mc.f_91066_.f_92096_);
            String jump = k(mc.f_91066_.f_92089_);
            String sneak = k(mc.f_91066_.f_92090_);
            String sprint = "Sprint";
            if (news) {
                lines = whatsNew(atk, sneak);
                return;
            }
            lines = new String[][] {
                    {"Combos", null},
                    {"Combo", atk + " x4, the 4th hit is a finisher that sends them flying; no mashing: a punch before your fist recharges whiffs and resets it"},
                    {"Uppercut", sprint + " or " + sneak + " + 4th hit, you both go up"},
                    {"Slam", "4th hit in the air, harder the higher you are"},
                    {"Heavy punches (hold " + atk + ", release)", null},
                    {"Heavy punch", "release on the ground, sends them far, breaks guard"},
                    {"Sky Launcher", "release in the air or holding " + sneak + ", straight up"},
                    {"Leaf Rising Wind", "release while sprinting, rising kick, any charge"},
                    {"Earth-Splitting Punch", "full charge, look at the ground, release"},
                    {"Follow-ups", null},
                    {"Pursuit", atk + " at the air after a finisher, heavy, throw or wall bounce: sky run, 1-3 quick strides through the air to them, then a punch that holds you both in the air"},
                    {"Lion Combo", k(BARRAGE) + " right after Leaf Rising Wind, an uppercut, Sky Launcher or bounce: kicks that send them higher, a punch down and a heel drop"},
                    {"Wall bounce", "automatic when someone you launched hits a wall"},
                    {"Ground bounce", "automatic: the air Slam or a Meteor Kick bounces them back up off the crater, floating, so you keep hitting (once every 4s)"},
                    {"Aerial jutsu", "jutsu on someone you launched (in the air or just landed): +50% and a crater"},
                    {"Combo cast", "jutsu charge 3x faster while someone you launched is in that window"},
                    {"Movement", null},
                    {"Chakra dash", k(DASH) + " (forward): rocket at the enemy in front of you, stop in front of them"},
                    {"Ninja step", "back or sideways + " + k(DASH) + ": quick dodge step"},
                    {"Target Lock-On", k(LOCK_ON) + " toggles camera & move lock onto the enemy you face (tap again to unlock)"},
                    {"Jutsu rush", atk + " at an enemy (16 blocks) with a Rasengan/Chidori out: rush in and hit them"},
                    {"Chidori", "makes you fast; running charges it (sparks trail behind). The hit impales them on your "
                            + "arm, carries them, then they drop paralysed and bleeding. The rush only homes in with a Sharingan"},
                    {"Chidori vs Rasengan", "meeting face to face: Valley of the End clash, mash " + atk + " to win"},
                    {"Air jump", jump + " again in the air (8 at the 8th Gate)"},
                    {"Leaf Hurricane", "mid-combo: jump, then " + atk + " (within 1 s of a ground punch) = a spinning rising kick that carries them up and pops them higher. Double jump, then " + atk + ": hang in the air and spin twice, hitting everyone around you and pulling them in, then a roundhouse flings them away. Into a wall = WALL SPLAT"},
                    {"Dynamic Entry", sprint + " + " + jump + " + " + atk + " at someone up to 12 blocks away (aim roughly at them): you fly at them feet first and kick them far"},
                    {"Leaf Gale", sneak + " while sprinting, slide kick that trips"},
                    {"Barrage", k(BARRAGE) + " on the ground"},
                    {"Gunbai Tornado", k(BARRAGE) + " with Madara's gunbai: a tornado hunts the nearest enemy and throws them out the top; any fire jutsu that touches it makes it a fire tornado"},
                    {"Rising Rush", k(BARRAGE) + " in the air: kicks that carry you both up, the last one launches them higher"},
                    {"Super meter", "fills as you deal and take damage (bar left of the hotbar)"},
                    {"EX move", k(SUPER) + " with half a bar, then heavy/barrage/Blitz: 1.5x damage"},
                    {"Ultimate", k(SUPER) + " with a full bar at someone in front"},
                    {"Element clash", "jutsu meeting mid-air: Fire > Wind > Lightning > Earth > Water > Fire, same element blows both up"},
                    {"Element combos", "Wind feeds Fire (firestorm), Water soaks so Lightning chains, Earth beating Water leaves mud"},
                    {"Instant cast", "tap a jutsu mid-combo: it fires at once at half power (hold to charge more)"},
                    {"Counter hit", "hit someone while they attack, charge, dash or barrage"},
                    {"Punish", "hit someone right after their heavy/barrage/Blitz missed"},
                    {"Throw tech", k(GRAB) + " right as you get grabbed (or grab them at the same time)"},
                    {"Blitz (4th Gate+)", k(BARRAGE) + " at someone in front: hits from every side, then a slam from above; 6th Gate leaves afterimages, 7th a blue aura and shockwaves, 8th red steam and cracked ground. Gates 1-3: a faster, harder Barrage"},
                    {"Blink strikes", k(BLINK) + " toggles, then " + atk + " at a far enemy (big range in the Gates)"},
                    {"Body Flicker", k(FLICKER) + " (Gates or Shisui's Mangekyo), behind them; on someone in the air: Air Ambush"},
                    {"Dancing Leaf Shadow", k(FLICKER) + " again after a flicker on the ground, kick them up"},
                    {"Meteor Kick", k(FLICKER) + " again during an Air Ambush"},
                    {"Grabs", null},
                    {"Grab & throw", k(GRAB) + " on someone on the ground, throws where you look"},
                    {"Leaf Iron Grip", "Taijutsu tab, instead of Grab & throw: " + k(GRAB) + " on someone standing: your left hand on their throat, 10 fast punches to the gut, the last sends them flying (no pursuit)"},
                    {"Crumple Blow", "Taijutsu tab, instead of Heavy punch: charged punch on the ground: a hook to the stomach, they drop to one knee 1-1.8 s; your next hit does +25% and frees them (no launch)"},
                    {"Air Throw", k(GRAB) + " on someone in the air (no Gates open): hurl them far where you look"},
                    {"Air Chase", k(DASH) + " at someone flying from your Air Throw: catch them and stomp them down into the ground"},
                    {"Front Lotus", k(GRAB) + " on someone in the air with a Gate open (or sprint + " + k(GRAB) + " on someone standing: kicked up first): you appear under them, wrap them in bandages at the top and pile-drive them; the higher you are, the harder and bigger the crater"},
                    {"Sharingan Evasion", "Sharingan on: a hit sidesteps you with an afterimage (every 8s)"},
                    {"Giant Fist", "Sage Mode: full-power heavy punch reaches 8 blocks with a shockwave"},
                    {"Tailed Beast Roar", k(BREAKER) + " in the cloak: blast everyone away and break free (every 30s)"},
                    {"Lariat", "Lightning Chakra Mode: heavy punch rushes in and clotheslines"},
                    {"Lightning armor", "Lightning Chakra Mode: punches on you do 20% less and shock the attacker"},
                    {"Flash Step", "Lightning Chakra Mode: " + k(DASH) + " is much faster, with a longer dodge"},
                    {"Guillotine Drop", "Lightning Chakra Mode: heavy punch in the air heel-drops them into the ground"},
                    {"Lightning Fists", "Lightning Chakra Mode: combo punches crackle and lock them up"},
                    {"Lightning Oppression Horizontal", "Lightning Chakra Mode: " + k(BARRAGE) + " on the ground, three heavy chops hitting a wide arc"},
                    {"Lightning Straight Rush", "Lightning Chakra Mode: sprint + " + k(BARRAGE) + ", zip through enemies, last one fired forward"},
                    {"Frog Leap", "Toad Sage Mode: double jump is a huge leap"},
                    {"Frog Stomp", "Toad Sage Mode: heavy punch during a Frog Leap, ground pound hitting all around"},
                    {"Snake Strikes", "Snake Sage Mode: punches reach 3 blocks further and reel them in"},
                    {"Snake Shedding", "Snake Sage Mode: " + k(BREAKER) + " sheds your skin and puts you behind them, ready to counter"},
                    {"Wood Pillar", "Wood Sage Mode: heavy punch aimed at the ground, a pillar bursts up under them"},
                    {"Root Bind", "Wood Sage Mode: " + k(GRAB) + " from up to 10 blocks, roots hold them for 2s"},
                    {"Regeneration", "Wood Sage Mode: you heal on your own"},
                    {"Copy Wheel", "Sharingan: a Lariat, Guillotine Drop, Giant Fist, Liger Bomb or Wood Pillar used on you becomes your next heavy punch (15s)"},
                    {"Genjutsu Counter", "Sharingan: a perfect guard traps them in a genjutsu for 1.5s"},
                    {"Flying Thunder God", k(WARP) + ": warp to the kunai or marked enemy you face, else your newest kunai or nearest seal"},
                    {"Space-Time Barrier", k(WARP) + " just as a jutsu is about to hit you (Hiraishin kunai): it's warped to your kunai/mark"},
                    {"Flying Thunder God: Teleport", k(WARP) + " while grabbing someone: they come with you"},
                    {"Flying Thunder God: Rasengan", k(WARP) + " with a Rasengan out: a yellow flash, you arrive behind them and hit, and your seal is on them"},
                    {"Kunai Rain", "hold " + k(WARP) + ": 10 Hiraishin kunai land all around you as warp points (10s cooldown)"},
                    {"Contract Seal", "sneak + " + k(GRAB) + " on someone: their cloak, Sage Mode and Six Paths are sealed for 30s"},
                    {"Crow Clone", "wearing Itachi's Mangekyo: a hit lands on a crow clone, you reappear behind them "
                            + "and crows blind them (15% chakra, 15s cooldown)"},
                    {"Kaguya's Dimensions", "Ten Tails stage 3 only: hold " + k(DIMENSION) + " for the wheel: lava, ice, desert, gravity or a new space, "
                            + "everyone within 15 blocks comes; inside, the wheel switches or RETURNs (sneak + " + k(DIMENSION) + " too); "
                            + "no time limit, leaving stage 3 ends it (30% chakra)"},
                    {"Edo Tensei", "kill a player to take their soul; in Snake Sage Mode, " + k(DIMENSION) + " raises them in their own skin "
                            + "and armor to fight for you (2 min, up to 3, 30% chakra); sneak + " + k(DIMENSION) + " releases them"},
                    {"Baryon Mode", "Nine-Tails jinchuriki, sneak + " + k(AWAKEN) + " (again to stop): much faster and stronger, every hit "
                            + "burns -3 max health off them; but every hit also burns Kurama's life bar, and at 0 Kurama dies (no more Nine-Tails)"},
                    {"Ultra-Big Ball Rasengan", "Six Paths Mode, " + k(SUPER) + ": Kurama's arms hold up a giant Rasengan, then throw it "
                            + "(radius-80 crater, 60s cooldown)"},
                    {"Six Paths: Ultra-Big Ball Rasenshuriken", "Ultimates > Naruto, Six Paths Mode, " + k(SUPER) + ": Kurama's arms hold a Rasengan and a "
                            + "Truth-Seeking Ball, they merge into a giant Rasenshuriken, thrown where you look (radius-80 burst); meets an "
                            + "Indra's Arrow = Valley of the End clash: mash M1, radius-120 blast, the winner takes a quarter of it (60s "
                            + "cooldown; /valleytest to try it alone)"},
                    {"Magnet Release Rasengan", "Six Paths Mode, sneak + " + k(SUPER) + ": a sand Rasengan with Shukaku's seal, pulls people in; smash it into someone and the markings spread and immobilise them"},
                    {"Kurama Chakra Arms", "Nine-Tails cloak or Six Paths Mode, " + k(GRAB) + ": a golden arm grabs who you look at (20 blocks), lifts and "
                            + "slams them; sneak + " + k(GRAB) + " just yanks them in front of you (6s)"},
                    {"Lava Release Rasenshuriken", "Six Paths Mode, sneak + " + k(SHOOT_BALL) + ": a molten shuriken that becomes a "
                            + "ring of magma trapping and burning who's inside for 5s (12s)"},
                    {"Yang Healing", "Six Paths Mode, sneak + right click someone: full heal, harmful effects gone, half chakra back (30s)"},
                    {"Six Paths Chidori", "Chidori wearing Sasuke's Rinnegan: black lightning; M1 flickers you to them (12 blocks) and "
                            + "cuts straight through (double damage, Six Paths), out the other side"},
                    {"Indra's Arrow", k(SUPER) + " in a full (winged) Susanoo wearing Sasuke's Rinnegan: a lightning bow in your Susanoo's "
                            + "colour, then a giant arrow where you look (40% chakra, 60s cooldown)"},
                    {"Sasuke's Deva Path", "ShinobiCraft's Switch Jutsu key with Sasuke's Rinnegan: Jutsu 1 Shinra Tensei, "
                            + "Jutsu 2 Chibaku Tensei (sneak: Tengai Shinsei), Jutsu 3 Bansho Ten'in; press again for Amaterasu/Susanoo/Kamui"},
                    {"Amenotejikara", k(DIMENSION) + " wearing Sasuke's Rinnegan: swap places with who/what you look at (30 blocks); "
                            + "sneak + " + k(DIMENSION) + " marks one, sneak + " + k(DIMENSION) + " on another swaps those two"},
                    {"Tsukuyomi", k(SUPER) + " at full meter wearing Itachi's Mangekyo, on someone looking at you: 72 hours "
                            + "of stabbing in 3s, then drained and dizzy (a Sharingan halves it)"},
                    {"Jashin Ritual", "Hidan's scythe: hit them for blood, crouch still to draw the circle; in it, damage you "
                            + "take they take, sneak + " + atk + " at air stabs yourself, you can't die (30s)"},
                    {"Celestial Air Slice: Type-Zero", "sneak + " + k(WARP) + " (Hiraishin kunai): 8 kunai around the enemy, "
                            + "then you warp between them slashing everything inside; untouchable while it lasts (15s cooldown)"},
                    {"Thunder God strike", "warp next to an enemy: you hit them from behind; your punches mark them until they die"},
                    {"Liger Bomb", "Lightning Chakra Mode: " + k(GRAB) + " on the ground lifts and slams them"},
                    {"Hidden Lotus", k(GRAB) + " on someone in the air, 3rd Gate or higher (or sprint + " + k(GRAB) + " on someone standing): costs 10% of your health; pinball them around the sky, " + atk + " once per strike (any time between strikes) for a BEAT hit; the bandage whips them back into a punch and kick that drives them into the ground (beat hits make it harder)"},
                    {"Chakra arm", k(GRAB) + " from up to 10 blocks with a tailed beast cloak"},
                    {"Chakra Arm Rasengan", atk + " at an enemy 3-16 blocks away with a Rasengan out, in a tailed beast cloak: an arm drives it into them"},
                    {"Chakra Tail Sweep", sneak + " + " + atk + " at someone within 6 blocks, complete Kurama mode (KCM2) only: your chakra tails sweep them up into the air, a chakra claw rakes them twice, then pursue (6s)"},
                    {"Defense", null},
                    {"Guard", "hold " + sneak + ", less damage from the front"},
                    {"Perfect guard", sneak + " right before a hit (bigger window with the Sharingan)"},
                    {"Parry", "tap " + k(mc.f_91066_.f_92085_) + " toward a punch or kick right before it lands: no damage, they freeze, you act first"},
                    {"Hitstun", "melee moves (barrage, blitz, heavy...) stop you acting for 0.4s per hit (till you land if launched); a parry then is a Red Parry and frees you"},
                    {"Substitution", "perfect guard against someone close, you appear behind them"},
                    {"Clash", "automatic when you both punch at the same moment"},
                    {"Tech recovery", jump + " right before landing after being launched"},
                    {"Combo breaker", k(BREAKER) + " while being hit, costs 30% chakra"},
                    {"Shadow Clone assist", k(CLONE) + ": a clone pops out by them; on the ground it kicks them up, in the air it axe-kicks them down (ground bounce); " + sneak + " + it: the clone holds them still 2s (15% chakra, 8s)"},
                    {"Rising Thunder Fist", k(RISING) + ": lunge in and throw a rising uppercut that launches; " + atk + " at the same moment as " + k(RISING) + " = ELECTRIC (more damage, higher, stun, a lightning show). Whiffs are punishable"},
                    {"Dragon Rise", sneak + " + " + k(RISING) + ": a rising uppercut, invincible at the start (beats their attack, works out of guard); you go up with them. Long landing recovery: whiffed, you get punished"},
                    {"Leaf Tornado", "sprinting or in the air + " + k(RISING) + ": spin forward ~6 blocks; anyone you touch is caught, carried along and hit over and over, then kicked away. Into a wall = WALL SPLAT. A blocker bounces you off"},
                    {"Wall kick", jump + " in the air next to a wall: kick off it (3 before landing); then " + atk + " at someone within 12 blocks for a Wall Dive"},
                    {"Power", null},
                    {"Awakening", k(AWAKEN) + " below 25% health, once per life"},
                    {"Chakra charge", "hold " + k(CHARGE) + ", can't move, a hit interrupts it"},
                    {"Chakra healing", "hold " + k(HEAL) + ", chakra turns into health (everyone)"},
                    {"Six Paths Mode", k(SIX_PATHS) + " (9 tails + Six Path Senjutsu), " + k(SHOOT_BALL) + " shoots a ball"},
                    {"Kits (automatic)", null},
                    {"Eight Gates", "longer range, easier aim, longer combo windows; Gates item counts as fists"},
                    {"Byakugan", "punches drain chakra, 4th hit seals chakra points"},
                    {"64 Palms", atk + " someone inside your Eight Trigrams field (Byakugan): stance, 64 strikes lighting their chakra "
                            + "points, then an air palm; their chakra is sealed 10s"},
                    {"Sharingan", "bigger perfect guard window"},
                    {"Sage Mode", "sensing (all sages); Toad Sage also gets Frog Kata (stronger, longer punches)"},
                    {"Tailed beast cloak", "longer burning dash, chakra arm grab"},
                    {"80%+ chakra", "a bit more damage and speed"},
                    {"Swords and kunai", "every move works with them, with slashes"},
                    {"Practice", null},
                    {"Sparring dummy", "/sparring easy|normal|hard (blocks, dodges, techs), immortal (punching bag), remove; a ShinobiCraft ninja with your stats (health, PvP damage like on you), so damage numbers are real"},
            };
        }

        /** Everything Ninjatools added lately, by who it belongs to. */
        private static String[][] whatsNew(String atk, String sneak) {
            String warp = k(WARP);
            String dim = k(DIMENSION);
            String sup = k(SUPER);
            String grab = k(GRAB);
            String shoot = k(SHOOT_BALL);
            String awaken = k(AWAKEN);
            return new String[][] {
                    {"Five Elements update", null},
                    {"New element jutsu", "in each release's own jutsu list (cycle as usual): unlocked on any release you carry"},
                    {"Water Wall", "Water Release: water bursts up and spins round you a few seconds: shoves everyone out, washes away "
                            + "arrows and thrown things, blocks shots and jutsu at you (not punches)"},
                    {"Great Waterfall", "Water Release: a torrent pours down onto whoever you face, pinning them, then a ring wave throws everyone back"},
                    {"Water Fang Bullet", "Water Release: four water drills burst out of the ground round them and stab in"},
                    {"Headhunter", "Earth Release: you sink into the ground, race under it to them, drag them down to the neck and burst out with an uppercut"},
                    {"Earth Flow River", "Earth Release: the ground ahead turns into an 18-block river of mud that carries everyone off and dumps them"},
                    {"Added Weight Rock", "Earth Release: a rock seal sticks to them: 6s of triple gravity, half speed, slammed down if in the air"},
                    {"Earth Release: Mountain Crusher", "Ultimates > Elements (Earth Release, full meter, " + sup + "): the ground cracks, rock spikes launch them, "
                            + "a huge boulder forms high above and falls on them"},
                    {"Chidori Senbon", "Lightning Release: eight needles of lightning flicked out in a fan; each one that lands numbs them for a moment"},
                    {"Chidori Sharp Spear", "Lightning Release: a blade of lightning shoots 13 blocks out of your hand, piercing everyone in line"},
                    {"Four Pillar Bind", "Lightning Release: four stone pillars rise round whoever you face, a lightning cage holds and shocks them for 3s"},
                    {"Cutting Whirlwind", "Wind Release: three blades of wind sweep across in front of you, cutting and shoving everyone sideways"},
                    {"Gale Palm", "Wind Release: a palm thrust fires an air cannon straight ahead; the first one it meets is blown far back"},
                    {"Wind Release: Pressure Damage", "Ultimates > Elements (Wind Release, full meter, " + sup + "): a ball of crushed air over your hands, "
                            + "thrown; it bursts into a sphere of wind, a shredding vortex spins them round and up, a last blast throws them out"},
                    {"Phoenix Flower", "six fireballs fan out and curve onto whoever you face; small bursts, sets them on fire"},
                    {"Running Fire", "a line of fire races along the ground to them and erupts in a pillar under them; the line keeps burning a few seconds"},
                    {"Fire Dragon Flame Bullet", "a fire dragon flies out weaving, bends toward them and explodes"},
                    {"Fire Release: Searing Migraine", "Ultimates > Elements (Fire Release, full meter, " + sup + "): a huge fireball grows at your mouth, "
                            + "you throw it and it bursts into a firestorm dome that keeps burning everyone inside"},
                    {"Clans update", null},
                    {"5 new clans", "Clans tab: Uchiha, Hyuga, Uzumaki, Nara, Akimichi (and Senju). Join one, switch any time"},
                    {"Uchiha", "born with the Sharingan; Fire Release 25% cheaper; +10% damage with a Sharingan on"},
                    {"Hyuga", "born with the Byakugan; Gentle Fist: bare-handed hits drain 4% of their chakra, half to you; bare hands +10%"},
                    {"Uzumaki", "+25% max health; chakra recovers in battle; born with the Sealing Chains scroll, which costs half"},
                    {"Nara", "born with the Shadow Imitation scroll, which costs half; standing still recovers chakra fast"},
                    {"Akimichi", "born with the Multi-Size scroll, which costs half; +20% max health, hard to knock back; food restores chakra"},
                    {"Clan gifts", "the item you're born with only works in your clan: leave and it's taken back"},
                    {"Yin-Yang Release: Eclipse", "Ultimates > Elements (Yin + Yang Release, full meter, " + sup + "): two suns over whoever you face, "
                            + "the sky goes dark, they pull everyone in and merge into an eclipse that pours down as a pillar of light"},
                    {"Crumple Blow", "Taijutsu tab, under Heavy (turn Heavy punch off): a charged gut punch on the ground, they slide back "
                            + "and drop to a knee; your next hit does +25%"},
                    {"Team Ultimate", null},
                    {"Parent and Child Rasengan", "Ultimates > Team. You and a teammate side by side, both with a Rasengan out and full meter: one presses " + sup
                            + " on an enemy, the other presses " + sup + " within 2s. Your Rasengans merge into one giant ball, Flying Thunder God puts you both above them and you drive it down together. Solo: on a training dummy, a shadow clone joins you"},
                    {"Water walking", null},
                    {"Walk on water", "you stand ON the surface now and move like on land: run, sprint, jump, dash; land on it from any height (no fall damage); ripples where you walk, a splash where you land. Sneak to dive"},
                    {"Modes", null},
                    {"Modes wheel", "hold " + k(OPEN_MENU) + " (tap still opens the menu): point the mouse at a mode and let go to switch it; you keep moving and the camera holds still"},
                    {"Modes tab", "cards by character: ON, READY, or LOCKED with what it needs"},
                    {"Heavenly Foot of Pain", "no target needed: with no one in front she comes down where you look. The higher you are when you start it, the further she falls and the more breaks: crater, fissures, chasm, shake (up to 4x)"},
                    {"Baryon Mode", null},
                    {"Life Burn Mark", "Naruto's punches burn a mark on them; with 3 on them your next punch erupts: big damage, fire, a launch"},
                    {"Blink Counter", "dodge or perfect guard in Baryon Mode: you flash behind them and hit hard (3s cooldown)"},
                    {"Curse Mark", null},
                    {"Curse Mark item", "in the Ninja Tools tab: " + k(CURSE_MARK) + " or use it: Form 1, again Form 2, again off; " + sneak + " + use changes the mark. Form 2 unlocks after 10 minutes carried, and it hurts until then"},
                    {"Heaven mark", "your Chidori runs with black lightning while the mark is on"},
                    {"Karma", null},
                    {"Karma mode", "Modes tab (Boruto's or Kawaki's) or " + k(KARMA) + ": on = Stage 1, the seal; jutsus from the front are absorbed. Drains chakra"},
                    {"Karma stages", k(KARMA) + " again: Stage 2 (marks, stats up), again: Stage 3 (the horn, the eye, more stats). " + sneak + " + " + k(KARMA) + " releases Karma"},
                    {"Takeover", "below 25% health with Karma on, once a life: Momoshiki / Isshiki takes over for 30s - Stage 3, healed to half, every jutsu absorbed from any side; then no chakra and Karma sealed 60s"},
                    {"Karma Discharge", sneak + " + " + k(BARRAGE) + " with Karma on: fires everything you absorbed"},
                    {"Minato", null},
                    {"Rasen-Flash Super-Circle Dance Howl", "pick it in Ultimates, " + sup + " with a Flying Thunder God kunai: one kunai touches them and you flash in and kick them after the others; your clone hits them from every kunai and kicks them back into your Rasengan, then a huge explosion"},
                    {"Sage Mode", null},
                    {"Sage Art: Big Ball Rasengan", sup + " at full meter in Sage Mode: two clones pin them, you leap and drive a big Rasengan down, a real crater"},
                    {"New clashes", null},
                    {"Shuriken Clash", "throw shuriken at each other within half a second: you run round each other throwing, they collide between you; mash " + atk + ", the winner's last one gets through. Dummies answer half the time"},
                    {"Susanoo Clash", "two Susanoos swing together: blades lock and the ground shakes; mash " + atk + ", the loser's Susanoo is thrown back and hurt"},
                    {"Dash Clash", null},
                    {"Chakra dashes meeting", "two forward dashes head on: you lock fists in mid-air, the air shakes, then you fly apart; first hit after is a finisher. Sparring dummies do it half the time"},
                    {"Shisui rework", null},
                    {"Shisui", "Flicker Charges, Flicker Strike, Whisper, a stare for Kotoamatsukami, and two Susanoo blades; see Moves"},
                    {"Isobu", null},
                    {"Great Water Spiral", sup + " in Isobu's cloak, full meter, aimed: a giant spiral of real water rises round them; they're stuck in it, whirled round and carried up (anyone close is sucked in), then it collapses and slams them down"},
                    {"Desert Imperial Funeral", sup + " in Shukaku's cloak, full meter, aimed: the ground turns to sand for 40 blocks, a mountain of sand buries them, you clench, it bursts into a crater"},
                    {"Blue Flame Cat Pounce", sup + " in Matatabi's cloak, full meter, aimed: a giant cat of blue flames rakes three burning claw marks through them, then pounces from the sky into a crater of blue fire"},
                    {"Great Volcano", sup + " in Son Goku's cloak, full meter, aimed: a real volcano rises under them and carries them up to its crater, then erupts: a column of lava throws them up, Scorching Rocks rain all round, lava runs down the slopes, the column slams them back down"},
                    {"Boil Ram", sup + " in Kokuo's cloak, full meter, aimed: Kokuo charges with you through them and everything in the way, catches them on its horns and tosses them; the trail behind you erupts in steam geysers"},
                    {"Acid Flood", sup + " in Saiken's cloak, full meter, aimed: a huge wave of acid slime rolls out toward them, melting everything in its path down to a flat channel; anyone it reaches is swallowed and carried, corroding, till it crashes down on them"},
                    {"Scale Dive", sup + " in Chomei's cloak, full meter, aimed: you fly up high inside Chomei while a cloud of glowing scale powder blinds everyone round them, then dive straight down onto them and the powder goes up in a chain of explosions"},
                    {"Divine Tree", sup + " with the Sword of Nunoboko (Ten Tails jinchuriki or Six Paths), full meter: you plant the sword, the God Tree rises behind you and its roots burst up round everyone within 40 blocks, wrap them in cocoons and drain their life and chakra into you, then crush them as the tree blooms"},
                    {"Sword of Nunoboko", "only for a Ten Tails jinchuriki or Six Paths Mode: swings erase enemy jutsu in front of you, hits go through armor; hold use to charge and release a world-cutting black crescent that carves a trench"},
                    {"Tentacle Bomb", sup + " in Gyuki's cloak, full meter, aimed: Gyuki's tentacles burst out of the ground round them, grab them, lift them up and slam them into the ground, then you throw a Tailed Beast Bomb into them"},
                    {"Form Rasengans", null},
                    {"Toad Sage", "a Rasengan in each hand; when the first lands, so does the second"},
                    {"Bijuu cloak", "your Rasengan gets bigger in a red-orange aura, carries who it hits, then bursts"},
                    {"Six Paths", "blue in a gold aura and much bigger: its hit sends out a ring that throws everyone, and pops the target up for a combo"},
                    {"Madara's Gunbai", null},
                    {"Gunbai Tornado", k(BARRAGE) + " with the gunbai: rips up blocks, hunts the nearest enemy; hit it with a fire jutsu for a fire tornado"},
                    {"Cooldown display", null},
                    {"Recharging moves", "bottom right of the screen: what's on cooldown and how long is left"},
                    {"Cheats tab", "toggles now say ON or OFF"},
                    {"New menu", null},
                    {"Tabs", "everything is in the sidebar now; new Eyes tab, cheats sorted into Stats, Rules and Forms"},
                    {"Dojutsu Wheel", null},
                    {"Switch modes", k(OPEN_MENU) + ": hold, point at a mode, let go (you keep moving); tap for the menu"},
                    {"Switch eyes", k(WHEEL) + ": hold, point at an eye from your inventory, let go (or tap and click); Close Eyes takes them off"},
                    {"Sasuke (Sasuke's Rinnegan: /eye sasuke_rinnegan)", null},
                    {"Sasuke's eyes", "Eternal Mangekyo + six-tomoe Rinnegan: Amaterasu, Susanoo, Kamui all work"},
                    {"Amenotejikara", dim + ": swap places with who/what you look at (30 blocks); " + sneak + " + " + dim
                            + " marks one, again on another swaps those two"},
                    {"Deva Path", "ShinobiCraft's Switch Jutsu key toggles it: Jutsu 1 Shinra Tensei, Jutsu 2 Chibaku Tensei ("
                            + sneak + ": Tengai Shinsei), Jutsu 3 Bansho Ten'in"},
                    {"Indra's Arrow", sup + " in the winged Susanoo: a lightning bow, then a giant arrow; radius-80 crater"},
                    {"Six Paths Chidori", "Chidori with these eyes: black lightning, " + atk
                            + " flickers you to them (12 blocks) and cuts through, double damage"},
                    {"Six Paths Naruto (Six Paths Mode)", null},
                    {"Ultra-Big Ball Rasengan", sup + ": Kurama's arms hold up a giant Rasengan, the nine Tailed Beast Bombs circling it, and throw it; radius-80 crater"},
                    {"Ultra-Big Ball Rasenshuriken", "pick it in Ultimates > Naruto, " + sup + ": Rasengan + Truth-Seeking Ball merge into a giant Rasenshuriken; clashes with Indra's Arrow"},
                    {"Magnet Release Rasengan", sneak + " + " + sup + ": a sand Rasengan with Shukaku's seal, pulls people in; smash it into someone and the markings spread and immobilise them"},
                    {"Kurama Chakra Arms", "(also in the Nine-Tails cloak) " + grab + ": grab who you look at (20 blocks), lift and slam; " + sneak + " = yank"},
                    {"Lava Rasenshuriken", sneak + " + " + shoot + " (empty hand): ShinobiCraft's Rasenshuriken in lava, then a magma ring"},
                    {"Yang Healing", sneak + " + right click someone: full heal, effects gone, half chakra back"},
                    {"Valley of the End", "Ultra-Big Ball Rasenshuriken meets Indra's Arrow: mash " + atk
                            + ", radius-120 blast, the winner takes a quarter; /valleytest to try it alone"},
                    {"Naruto (Nine-Tails jinchuriki)", null},
                    {"Baryon Mode", sneak + " + " + awaken + ": red flame tails, much stronger, hits burn their max health; every hit "
                            + "costs Kurama's life bar, and at 0 Kurama dies"},
                    {"Kaguya (Ten Tails stage 3)", null},
                    {"Kaguya's Dimensions", "Ten Tails stage 3: hold " + dim + " for the wheel (lava, ice, desert, gravity, a new space, "
                            + "return); everyone within 15 blocks comes; " + sneak + " + " + dim + " back"},
                    {"Itachi (Itachi's Mangekyo: /eye itachi_mangekyo)", null},
                    {"Crow Clone", "a hit on you lands on a crow clone; you reappear behind them, crows blind them"},
                    {"Tsukuyomi", sup + " at full meter on someone looking at you: 72 hours in 3s, red and black world"},
                    {"Jutsu bar", null},
                    {"Forbidden eye jutsus (any Sharingan worn; the eye is LOST after)", null},
                    {"Izanagi", k(EYE) + ": for 60s every death is undone - you reappear behind your killer at full health; then the Sharingan is gone for good"},
                    {"Izanami", sneak + " + " + k(EYE) + ", then hit someone to record the moment and hit them again 2s later: every 3s for 30s they are put back in that moment (place, view, health). A player gets out by not attacking for 5s. Costs the Sharingan when the loop closes"},
                    {"Shisui (Shisui's Mangekyo: /eye shisui_mangekyo)", null},
                    {"Flicker Charges", k(FLICKER) + " with Shisui's Mangekyo: 3 charges; behind who you aim at, or up to 40 blocks where you look (camera and speed kept); you dodge and mobs lose you"},
                    {"Flicker Strike", "Jutsu 1: vanish and hit from behind, up to 3 presses; the third launches them"},
                    {"Whisper", sneak + " + Jutsu 1 with eye contact: they walk where you're looking for 3s and can't attack"},
                    {"Kotoamatsukami", k(SUPER) + ": a 2s stare; they break it by looking away or hitting you, and the meter stays"},
                    {"His Susanoo", "green blade in each hand, swings like Madara's"},
                    {"Kotoamatsukami", sup + " at full meter on someone looking at you: a mob is yours for good, a player is yours "
                            + "for 30s without knowing (can't hurt you or your team, turns on whoever is nearest)"},
                    {"Madara (Madara's EMS: /eye madara_ems)", null},
                    {"Mountain Cleaver", "Jutsu 1 in your Susanoo: it gathers chakra into its sword and swings; a giant crescent of chakra (60 wide) flies 250 blocks ahead and cleaves every hill and mountain in its path, shearing off everything above your feet, and cuts everyone it passes"},
                    {"Twin Blade Spin", "Jutsu 3 in your Susanoo: it spins twice, two chakra blades sweeping round it: everyone within reach is hit each turn and blown out on the last, and everything round you above your feet is sheared off into a ring"},
                    {"Susanoo Grab", k(GRAB) + " in your Susanoo: its hand crushes them, then hurls them where you look"},
                    {"Rinnegan", "Jutsu 3 outside a Susanoo: swap to Madara's Rinnegan; Sneak + Switch Jutsu swaps back"},
                    {"Perfect Susanoo", "Ultimates > Uchiha, " + sup + " at full meter (Madara's EMS): a Susanoo arm uppercuts them high into the air, your eyes glow, the seed forms, ShinobiCraft's Perfect Susanoo rises round you, draws its sword and swings: the slash sends them flying and a ring of chakra spreads 300 blocks round you, cleaving every hill and mountain above your feet and cutting everyone it passes"},
                    {"Minato (needs a Flying Thunder God kunai)", null},
                    {"Flying Thunder God: Rasengan", sup + " at full meter, aimed: a Flying Thunder God kunai shoots at them; you're there the moment it lands, Rasengan in hand, and three teleport Rasengans chase them through the air, the last one into the ground"},
                    {"Celestial Air Slice", sneak + " + " + warp + ": kunai ring, star of slashes, Rasengan finish"},
                    {"Team: Naruto (Six Paths Mode) + Sasuke (Sasuke's Rinnegan), same team", null},
                    {"Six Paths Mode, two layers", "J: Six Paths Sage Mode (eyes, flight, infinite chakra, Sage Mode for senjutsu "
                            + "jutsus and the Sage kit); sneak + J on top: Kurama's cloak, truth-seeking balls, chakra arms, Ultra-Big Ball"},
                    {"Shurikenjutsu", "shuriken in hand: sneak + use Shadow Shuriken, " + k(BARRAGE) + " Shuriken Shadow Clone, heavy "
                            + "attack Windmill Shuriken, " + k(GRAB) + " Manipulated Shuriken (wires, Fire Release: dragon flame); "
                            + "Ultimates: Twin Rising Dragons"},
                    {"Modes menu", "Ninja Tools menu > Modes: switch Six Paths Sage Mode, Kurama's cloak, Baryon Mode, Samehada Fusion"},
                    {"Shark Frenzy", "Samehada Fusion, inside an Exploding Water Shockwave with them: lunge through them from every side, "
                            + "then a final bite (Ultimates)"},
                    {"Infinite Tsukuyomi", "Ultimates > Characters, in Ten Tails stage 3 at night: the moon becomes the Rinne Sharingan, "
                            + "everyone within 300 blocks (not your team, Rinnegan or Susanoo users) is cocooned in a dream for up to 60s"},
                    {"Samehada Fusion", "sneak + " + k(AWAKEN) + " holding Samehada: Kisame's shark form (ShinobiCraft's fused "
                            + "Kisame look), +15 damage, +100 health, knockback resistance, shark swimming"},
                    {"Hidan: Jashin", "the ritual circle is the real Jashin symbol, you take Hidan's curse form in it; "
                            + sup + " at full meter in your circle: Heart Stab (the spike into your own heart, they take it)"},
                    {"Baryon Mode: Rasengan", sup + " at full meter in Baryon Mode: flash in, gut punch, a Rasengan in Baryon's fire "
                            + "grinds into them and sends them about 250 blocks away"},
                    {"Baryon taijutsu", "Baryon Mode fights like the 7th Gate: Blitz, wide lock-on, long blinks; Blitz's last hit and "
                            + "a full heavy are Rasengans (every hit still burns Kurama's life)"},
                    {"K.O. (PvP)", "at 0 health from a player you're downed, not dead: crawl for 20s; a teammate sneaking next to you "
                            + "revives you (3s); an enemy's hit finishes you. /kotest to try"},
                    {"Flow", "rare (10%, once per life): instead of a K.O. you slip into a flow state - blue aura, and for 1 minute "
                            + "every attack and grab thrown at you misses (you slip aside). No extra damage. /flowtest to try"},
                    {"Edo Tensei", "Snake Sage Mode: Grab someone downed to take their soul (they spectate); " + k(DIMENSION)
                            + " brings them back as themselves on your side: infinite chakra, rebuild when killed; sneak + "
                            + k(DIMENSION) + " releases"},
                    {"Teams menu", "Ninja Tools menu > Teams: create, join or leave a team (no op needed); teammates can't hurt each other"},
                    {"Ultimates menu", "Ninja Tools menu > Ultimates: pick what " + sup + " does (only ones you meet the conditions for)"},
                    {"Rasengan x Chidori (team)", "picked in Ultimates: Rasengan and Chidori out, the enemy between you two, "
                            + sup + " then your partner's " + sup + " within 2s: rush in from both sides, fuse, crater"},
                    {"Six Paths Seal", "picked in Ultimates, " + sup + " at full meter on someone, your partner presses " + sup + " within 2s: sun and moon palms, "
                            + "Chibaku Tensei, sealed for good (loses the Ten-Tails and Rinne Sharingan)"},
                    {"Space-Time Barrier", warp + " as something is about to hit you: it's sent away"},
                    {"Kunai Rain", "hold " + warp + ": 10 kunai land around you as warp points"},
                    {"Thunder God Rasengan", warp + " with a Rasengan out: you arrive behind them and hit"},
                    {"Contract Seal", sneak + " + " + grab + " on someone: cloak, Sage Mode, Six Paths sealed 30s"},
                    {"Others", null},
                    {"Chidori rework", "run with it to charge (faster, dizzy without a Sharingan), " + atk + " impales and makes them bleed"},
                    {"Chidori vs Rasengan", "both colliding: a clash, mash " + atk},
                    {"Edo Tensei", "Snake Sage Mode: kill a player, " + dim + " raises them in their skin to fight for you; /edotest"},
                    {"Jashin Ritual", "Hidan's scythe: blood, crouch to draw the circle, your damage hits them too"},
                    {"64 Palms", "Byakugan field: stance, 64 strikes lighting chakra points, air palm, chakra sealed 10s"},
                    {"Fixes", null},
                    {"/maxhealth", "/maxhealth <amount> [players] sets normal max health exactly (kept on death); /maxhealth reset"},
                    {"Barrage", "no more knockback between punches in strong modes (Six Paths, cloaks)"},
                    {"/resetcd, /nocd", "now also cover every Ninjatools move above"},
            };
        }

        /** One drawn row: text, x, color, shadow. Long descriptions move to their own row under the name. */
        private record Row(String text, int x, int color, boolean shadow) {
        }

        private java.util.List<Row> rows() {
            java.util.List<Row> rows = new java.util.ArrayList<>();
            int nameX = TabScreen.SIDE + 12;
            int descX = nameX + 130;
            for (String[] l : lines) {
                if (l[1] == null) {
                    rows.add(new Row(l[0], nameX, 0xFFAA00, true));
                } else if (descX + this.f_96547_.m_92895_(l[1]) <= this.f_96543_ - 10) {
                    rows.add(new Row(l[0], nameX + 6, 0xFFFFFF, false));
                    rows.add(new Row(l[1], -descX, 0xAAAAAA, false));
                } else {
                    rows.add(new Row(l[0], nameX + 6, 0xFFFFFF, false));
                    // Too long for one line: wrapped, word by word.
                    int width = this.f_96543_ - nameX - 26;
                    StringBuilder line = new StringBuilder();
                    for (String word : l[1].split(" ")) {
                        String next = line.length() == 0 ? word : line + " " + word;
                        if (line.length() > 0 && this.f_96547_.m_92895_(next) > width) {
                            rows.add(new Row(line.toString(), nameX + 16, 0xAAAAAA, false));
                            line = new StringBuilder(word);
                        } else {
                            line = new StringBuilder(next);
                        }
                    }
                    rows.add(new Row(line.toString(), nameX + 16, 0xAAAAAA, false));
                }
            }
            return rows;
        }

        private int maxScroll() {
            int visible = (this.f_96544_ - TOP - 20) / LINE;
            long lineCount = rows().stream().filter(row -> row.x() >= 0).count();
            return (int) Math.max(0, lineCount - visible);
        }

        @Override
        public boolean m_6050_(double mouseX, double mouseY, double delta) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(delta) * 3));
            return true;
        }

        @Override
        public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            m_280273_(g);
            g.m_280137_(this.f_96547_, (news ? "What's New" : "Moves") + " (scroll)", cx(), 12, 0xFFFFFF);
            int bottom = this.f_96544_ - 20;
            // A negative x means "same line as the previous row" (a description that fits next to its name).
            int line = -1;
            for (Row row : rows()) {
                if (row.x() >= 0) {
                    line++;
                }
                int y = TOP + (line - scroll) * LINE;
                if (line < scroll) {
                    continue;
                }
                if (y > bottom) {
                    break;
                }
                g.m_280056_(this.f_96547_, row.text(), Math.abs(row.x()), y, row.color(), row.shadow());
            }
            super.m_88315_(g, mouseX, mouseY, partialTick);
        }
    }
}
