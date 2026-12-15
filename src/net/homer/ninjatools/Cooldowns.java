package net.homer.ninjatools;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Tells a player's cooldown HUD (CooldownHud) what just started. The cooldowns themselves stay in each move's class;
 * these calls sit next to them. Anything under MIN_TICKS recharges too fast to be worth a row.
 */
final class Cooldowns {
    private static final long MIN_TICKS = 60L;
    /** Players with resettable rows showing, so /nocd's every-tick reset sends nothing most of the time. */
    private static final Set<UUID> SHOWING = new HashSet<>();

    private Cooldowns() {
    }

    static void start(Entity e, String name, long ticks) {
        if (e instanceof ServerPlayer p && ticks >= MIN_TICKS) {
            SHOWING.add(p.m_20148_());
            NinjaNet.cooldown(p, name, (int) ticks, false);
        }
    }

    /** For cooldowns /resetcd doesn't touch: the row stays until the time is really up. */
    static void startFixed(Entity e, String name, long ticks) {
        if (e instanceof ServerPlayer p && ticks >= MIN_TICKS) {
            NinjaNet.cooldown(p, name, (int) ticks, true);
        }
    }

    static void clear(ServerPlayer p) {
        if (SHOWING.remove(p.m_20148_())) {
            NinjaNet.cooldown(p, "", 0, false);
        }
    }
}
