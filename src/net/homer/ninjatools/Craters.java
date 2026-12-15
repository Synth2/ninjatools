package net.homer.ninjatools;

import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.eventbus.api.Event;

/**
 * Our Ultimates' craters dig even in a world with mobGriefing off (the user's Shinobi World map has it off, and
 * ShinobiCraft's EventSphericalExplosion asks it in its constructor: none of our 17 craters dug there). Only ours: a
 * call site passes its level through on(level), which lets the very next griefing check through; anything else in the
 * world still follows the rule. Cleared each tick in case a check never came.
 */
final class Craters {
    private static int pending;

    private Craters() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Craters::onGriefing);
        MinecraftForge.EVENT_BUS.addListener(Craters::onServerTick);
    }

    /** Wrap the level argument of `new EventSphericalExplosion(...)`: that explosion may break blocks. */
    static Level on(Level level) {
        if (!level.f_46443_) {
            pending++;
        }
        return level;
    }

    private static void onGriefing(EntityMobGriefingEvent event) {
        if (pending > 0) {
            pending--;
            event.setResult(Event.Result.ALLOW);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            pending = 0;
        }
    }
}
