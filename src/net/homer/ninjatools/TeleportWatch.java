package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Finds out what teleports players far (the user: flickering to a dummy "RANDOMLY TELEPORTED ME, VERYYY FAR AWAY").
 * Our teleports call note(); every server tick a player's move of more than FAR blocks is logged with the last noted
 * teleport and the stack of nothing (it happened outside our code) or ours. Logged as "[ninjatools/teleport]".
 */
final class TeleportWatch {
    private static final Logger LOG = LogManager.getLogger("ninjatools/teleport");
    private static final double FAR = 24.0D;
    private static final Map<ServerPlayer, Vec3> LAST = new WeakHashMap<>();
    private static final Map<ServerPlayer, String> NOTE = new WeakHashMap<>();

    private TeleportWatch() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(TeleportWatch::onPlayerTick);
    }

    /** One of our teleports: what, from, to. */
    static void note(ServerPlayer p, String what, Vec3 from, Vec3 to) {
        String s = String.format("%s %.1f %.1f %.1f -> %.1f %.1f %.1f (%.1f blocks) at tick %d", what, from.f_82479_, from.f_82480_, from.f_82481_,
                to.f_82479_, to.f_82480_, to.f_82481_, from.m_82554_(to), p.m_9236_().m_46467_());
        NOTE.put(p, s);
        LOG.info("{}: {}", p.m_7755_().getString(), s);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) {
            return;
        }
        Vec3 now = p.m_20182_();
        Vec3 was = LAST.put(p, now);
        if (was != null && was.m_82554_(now) > FAR) {
            LOG.warn("{} moved {} blocks in one tick: {} -> {} (dimension {}); last ninjatools teleport: {}", p.m_7755_().getString(),
                    String.format("%.1f", was.m_82554_(now)), fmt(was), fmt(now), p.m_9236_().m_46472_().m_135782_(), NOTE.getOrDefault(p, "none"));
        }
    }

    private static String fmt(Vec3 v) {
        return String.format("%.1f %.1f %.1f", v.f_82479_, v.f_82480_, v.f_82481_);
    }
}
