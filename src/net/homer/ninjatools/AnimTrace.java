package net.homer.ninjatools;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.client.CustomAnimationClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Client only, debug: writes to the game log ("[ninjatools/anim]") when one of our animations starts playing on you
 * and whether your player model was actually drawn while it played (it isn't in first person).
 *
 * SRG names: m_91087_ getInstance, f_91074_ player, f_91066_ options, m_92176_ getCameraType, m_90612_ isFirstPerson.
 */
final class AnimTrace {
    private static final Logger LOG = LogManager.getLogger("ninjatools/anim");
    private static String lastPlaying;
    private static int drawn;

    private AnimTrace() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(AnimTrace::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLivingEvent.Post.class, AnimTrace::onRender);
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.m_91087_();
        if (event.phase != TickEvent.Phase.END || mc.f_91074_ == null) {
            return;
        }
        String now = null;
        try {
            CustomAnimations.Move m = CustomAnimationClient.getPlayingAnimation(mc.f_91074_);
            now = m == null ? null : m.id();
        } catch (Throwable ignored) {
            // nothing to trace
        }
        if (now != null && !now.equals(lastPlaying)) {
            LOG.info("client plays {} on you (first person: {})", now, mc.f_91066_.m_92176_().m_90612_());
            drawn = 0;
        } else if (now == null && lastPlaying != null && lastPlaying.startsWith("ninjatools:")) {
            LOG.info("client finished {}: your model was drawn {} times while it played", lastPlaying, drawn);
        }
        lastPlaying = now;
    }

    private static void onRender(RenderLivingEvent.Post<?, ?> event) {
        if (lastPlaying != null && event.getEntity() instanceof Player p && p == Minecraft.m_91087_().f_91074_) {
            drawn++;
        }
    }
}
