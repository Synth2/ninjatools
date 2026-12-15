package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/**
 * The impact of a dash clash (NinjaCombat.dashClash), held for its hit-stop like the fists meeting in Naruto vs Sasuke:
 * drawn by ClashClient (DASH while held, BURST and a second boom when they fly apart).
 *
 * SRG names: m_8767_ sendParticles, f_123810_ END_ROD, f_123812_ EXPLOSION_EMITTER, f_123796_ CLOUD, f_123797_ CRIT.
 */
final class DashClash {
    private static final List<Impact> IMPACTS = new ArrayList<>();

    private DashClash() {
    }

    private static final class Impact {
        final ServerLevel level;
        final Vec3 at;
        final Vec3 side;
        final int life;
        int age;

        Impact(ServerLevel level, Vec3 at, Vec3 dir, int life) {
            this.level = level;
            this.at = at;
            this.side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
            this.life = life;
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(DashClash::onServerTick);
    }

    static void start(ServerLevel level, Vec3 at, Vec3 dir, int life) {
        IMPACTS.add(new Impact(level, at, dir, life));
        NinjaNet.clashFx(level, ClashClient.DASH, at, dir, life, NinjaCombat.clashGround(level, at), 0.0F);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            IMPACTS.removeIf(DashClash::tick);
        }
    }

    private static boolean tick(Impact i) {
        i.age++;
        if (i.age < i.life) {
            return false;
        }
        Vec3 c = i.at;
        NinjaNet.clashFx(i.level, ClashClient.BURST, c, new Vec3(i.side.f_82481_, 0.0D, -i.side.f_82479_), 12, NinjaCombat.clashGround(i.level, c), 0.0F);
        i.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 0.9F);
        return true;
    }
}
