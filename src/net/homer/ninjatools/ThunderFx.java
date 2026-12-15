package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Rising Fist: sends client VFX, retaining the original audio and camera shake. */
final class ThunderFx {
    private static final int LENGTH = 6;

    private static final class Show {
        final LivingEntity t;
        int age;

        Show(LivingEntity t) {
            this.t = t;
        }
    }

    private static final List<Show> SHOWS = new ArrayList<>();

    private ThunderFx() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ThunderFx::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(ThunderFx::onStop);
    }

    static void start(ServerPlayer p, LivingEntity t, boolean blocked) {
        Show s = new Show(t);
        SHOWS.add(s);
        NinjaNet.risingFistFx(p, t, blocked);
        org.apache.logging.log4j.LogManager.getLogger("ninjatools/rising-fist").info(
                "4.247.0 electric sweep: caster={}, target={}, blocked={}", p.m_19879_(), t.m_19879_(), blocked);
        NinjaCombat.sound(t, SoundEvents.f_12090_, 2.0F, 0.9F);
        NinjaCombat.sound(t, SoundEvents.f_12089_, 1.0F, 1.2F);
        NinjaCombat.shakeBoth(p, t, 2.0F);
    }

    private static void onStop(net.minecraftforge.event.server.ServerStoppedEvent event) {
        SHOWS.clear();
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SHOWS.isEmpty()) {
            return;
        }
        for (Iterator<Show> it = SHOWS.iterator(); it.hasNext();) {
            Show s = it.next();
            if (++s.age > LENGTH || !s.t.m_6084_() || s.t.m_213877_()) {
                it.remove();
                continue;
            }
            tick(s);
        }
    }

    private static void tick(Show s) {
        if (s.age == 6) {
            NinjaCombat.scSound(s.t, "electricity", SoundEvents.f_12089_, 1.2F, 0.9F);
        }
    }
}
