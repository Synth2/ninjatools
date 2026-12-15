package net.homer.ninjatools;

import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.AbstractFadeModifier;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Ease;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;

import java.util.HashMap;
import java.util.Map;

/**
 * Movement animations: NYDO's second jump, falling and landing clips (assets/ninjatools/player_animation/nt_*.json,
 * copied from NYDO's movement/nydo set; the user: its falling and double jump are really good), played with KosmX's
 * Player Animator (playeranimator, the library NYDO uses) on a layer of our own, on the client, for every player seen:
 * - the second jump when anyone double jumps (yours from NinjaToolsClient; others when they shoot up in mid-air);
 * - falling (open, or fast when dropping hard) once a drop gets long;
 * - landing after a long drop: soft, hard after a big one, a roll if moving fast.
 * Does nothing without the library installed (ModList check before any of its classes load).
 *
 * SRG names: f_91073_ level, m_6907_ players, m_20096_ onGround, m_20184_ getDeltaMovement, m_20186_ getY, m_19879_ getId.
 */
final class NydoMoves {
    private static final ResourceLocation LAYER = new ResourceLocation("ninjatools", "moves");
    private static final double FALL_AFTER = 4.0D;
    private static final double HARD_LANDING = 12.0D;
    private static boolean on;

    private static final class Track {
        boolean wasGround = true;
        double peak;
        double lastVy;
        String playing = "";
    }

    private static final Map<Integer, Track> TRACK = new HashMap<>();

    private NydoMoves() {
    }

    static void init() {
        if (!ModList.get().isLoaded("playeranimator")) {
            return;
        }
        Hooks.init();
        on = true;
        MinecraftForge.EVENT_BUS.addListener(NydoMoves::onClientTick);
    }

    /** Your own double jump (NinjaToolsClient). */
    static void airJump(AbstractClientPlayer p) {
        if (on) {
            Hooks.play(p, "nt_jump_second", 2);
            track(p).playing = "nt_jump_second";
        }
    }

    private static Track track(AbstractClientPlayer p) {
        return TRACK.computeIfAbsent(p.m_19879_(), k -> new Track());
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.m_91087_();
        if (event.phase != TickEvent.Phase.END || mc.f_91073_ == null) {
            return;
        }
        for (AbstractClientPlayer p : mc.f_91073_.m_6907_()) {
            Track t = track(p);
            boolean ground = p.m_20096_();
            double vy = p.m_20184_().f_82480_;
            if (p != mc.f_91074_ && vy - t.lastVy > 0.5D && !ground && !t.wasGround) {
                // Someone else's air jump: a sudden kick up in mid-air.
                Hooks.play(p, "nt_jump_second", 2);
                t.playing = "nt_jump_second";
            }
            if (ground) {
                double fell = t.peak - p.m_20186_();
                if (!t.wasGround && fell >= FALL_AFTER) {
                    double speed = Math.hypot(p.m_20184_().f_82479_, p.m_20184_().f_82481_);
                    String land = fell >= HARD_LANDING ? (speed > 0.2D ? "nt_land_roll" : "nt_land_hard") : "nt_land_soft";
                    Hooks.play(p, land, 2);
                } else if (!t.wasGround && t.playing.startsWith("nt_fall")) {
                    Hooks.stop(p);
                }
                t.playing = "";
                t.peak = p.m_20186_();
            } else {
                t.peak = Math.max(t.peak, p.m_20186_());
                if (vy < -0.2D && t.peak - p.m_20186_() >= FALL_AFTER && !t.playing.equals("nt_jump_second") || vy < -0.2D && t.playing.isEmpty()
                        && t.peak - p.m_20186_() >= FALL_AFTER) {
                    String fall = vy < -1.2D ? "nt_fall_fast" : "nt_fall_open";
                    if (!fall.equals(t.playing)) {
                        Hooks.play(p, fall, 4);
                        t.playing = fall;
                    }
                }
                if (t.playing.equals("nt_jump_second") && vy < -0.6D) {
                    // The flip's done: into the fall.
                    t.playing = "";
                }
            }
            t.wasGround = ground;
            t.lastVy = vy;
        }
    }

    /** Everything touching the library, loaded only once it's known to be there. */
    private static final class Hooks {
        private static boolean warned;

        static void init() {
            PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 1000, player -> new ModifierLayer<>());
        }

        @SuppressWarnings("unchecked")
        static void play(AbstractClientPlayer p, String name, int fade) {
            try {
                ModifierLayer<IAnimation> layer = (ModifierLayer<IAnimation>) PlayerAnimationAccess.getPlayerAssociatedData(p).get(LAYER);
                KeyframeAnimation anim = PlayerAnimationRegistry.getAnimation(new ResourceLocation("ninjatools", name));
                if (anim == null && !warned) {
                    warned = true;
                    org.apache.logging.log4j.LogManager.getLogger("ninjatools/moves").warn("no animation {}; ours: {}", name,
                            PlayerAnimationRegistry.getModAnimations("ninjatools").keySet());
                }
                if (layer != null && anim != null) {
                    layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(fade, Ease.INOUTSINE), new KeyframeAnimationPlayer(anim));
                }
            } catch (RuntimeException ignored) {
                // The library changed: no animation then.
            }
        }

        @SuppressWarnings("unchecked")
        static void stop(AbstractClientPlayer p) {
            try {
                ModifierLayer<IAnimation> layer = (ModifierLayer<IAnimation>) PlayerAnimationAccess.getPlayerAssociatedData(p).get(LAYER);
                if (layer != null) {
                    layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(3, Ease.INOUTSINE), null);
                }
            } catch (RuntimeException ignored) {
                // The library changed.
            }
        }
    }
}
