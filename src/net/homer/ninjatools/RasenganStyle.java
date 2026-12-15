package net.homer.ninjatools;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * Which look a Rasengan gets (RasenganLook): the server tags the ball with a custom name (synced to everyone, never shown
 * on a ball), the client reads it back. Untagged balls are the plain blue one; the Toad Sage's left ball (named by
 * RasenganForms.TWIN_NAME) is SAGE; the Magnet one keeps its own name and look. Tagged where the variants are made:
 * RasenganForms (cloak, Six Paths, Toad Sage), UltraRasengan (Six Paths), Baryon / BaryonUltimate / HeavenlyDrill
 * (Baryon), SageBigBall (Sage), ArmRasengan (cloak, or Six Paths in Six Paths Mode).
 *
 * SRG names: m_7770_ getCustomName, m_6593_ setCustomName.
 */
final class RasenganStyle {
    static final int BLUE = 0;
    static final int CLOAK = 1;
    static final int SIX_PATHS = 2;
    static final int SAGE = 3;
    static final int BARYON = 4;
    private static final String PREFIX = "ninjatools:rasengan_style:";

    private RasenganStyle() {
    }

    /** Server: tag a ball (only if nothing else has named it). */
    static void tag(Entity ball, int style) {
        if (ball != null && ball.m_7770_() == null) {
            ball.m_6593_(Component.m_237113_(PREFIX + style));
        }
    }

    /** Client: the look a ball was tagged with. */
    static int of(Entity ball) {
        Component name = ball.m_7770_();
        if (name == null) {
            return BLUE;
        }
        String s = name.getString();
        if (s.startsWith(PREFIX)) {
            try {
                return Integer.parseInt(s.substring(PREFIX.length()));
            } catch (NumberFormatException ex) {
                return BLUE;
            }
        }
        return s.startsWith(RasenganForms.TWIN_NAME) ? SAGE : BLUE;
    }
}
