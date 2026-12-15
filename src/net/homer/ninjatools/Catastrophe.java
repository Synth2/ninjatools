package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * What the Rasengan and Indra's Arrow meeting does to the land round it (UltraRasengan's clash blast): a thunderstorm,
 * LIFE ticks of lightning coming down far and wide, earthquakes shaking everyone and flinging the ground up in chunks,
 * and tornadoes (GunbaiTornado's) that form out at the crater's edge. Logged as "[ninjatools/catastrophe]".
 *
 * SRG names: m_8606_ setWeatherParameters, m_20615_ create, m_20874_ setVisualOnly, m_6034_ setPos, m_201971_ fall,
 * m_20256_ setDeltaMovement, m_8055_ getBlockState, m_6924_ getHeight.
 */
final class Catastrophe {
    private static final Logger LOG = LogManager.getLogger("ninjatools/catastrophe");
    private static final int LIFE = 300;
    private static final int STORM_TICKS = 2400;
    private static final int BOLT_EVERY = 3;
    private static final int QUAKE_EVERY = 12;
    private static final int ROCK_EVERY = 2;
    private static final int MAX_ROCKS = 80;
    private static final int[] TORNADOES = {30, 70, 110, 150};
    private static final double NEAR = 40.0D;
    private static final double FAR = 220.0D;
    private static final double FELT = 320.0D;

    private static final List<Disaster> DISASTERS = new ArrayList<>();

    private Catastrophe() {
    }

    private static final class Disaster {
        final ServerLevel level;
        final ServerPlayer by;
        final Vec3 at;
        int age;
        int rocks;

        Disaster(ServerPlayer by, Vec3 at) {
            this.level = by.m_284548_();
            this.by = by;
            this.at = at;
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Catastrophe::onServerTick);
    }

    static void start(ServerPlayer by, Vec3 at) {
        by.m_284548_().m_8606_(0, STORM_TICKS, true, true);
        DISASTERS.add(new Disaster(by, at));
        LOG.info("catastrophe at {}", at);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            DISASTERS.removeIf(Catastrophe::tick);
        }
    }

    /** A loaded spot on the ground somewhere between NEAR and FAR from the blast, or null. */
    private static BlockPos spot(Disaster d) {
        double a = d.level.f_46441_.m_188500_() * Math.PI * 2.0D;
        double r = NEAR + d.level.f_46441_.m_188500_() * (FAR - NEAR);
        int x = (int) Math.floor(d.at.f_82479_ + Math.cos(a) * r);
        int z = (int) Math.floor(d.at.f_82481_ + Math.sin(a) * r);
        BlockPos probe = new BlockPos(x, 64, z);
        if (!d.level.m_46749_(probe)) {
            return null;
        }
        return new BlockPos(x, d.level.m_6924_(Heightmap.Types.WORLD_SURFACE, x, z), z);
    }

    private static boolean tick(Disaster d) {
        d.age++;
        if (d.age % BOLT_EVERY == 0) {
            BlockPos pos = spot(d);
            LightningBolt bolt = pos == null ? null : EntityType.f_20465_.m_20615_(d.level);
            if (bolt != null) {
                bolt.m_6034_(pos.m_123341_() + 0.5D, pos.m_123342_(), pos.m_123343_() + 0.5D);
                bolt.m_20874_(true);
                d.level.m_7967_(bolt);
            }
        }
        if (d.age % QUAKE_EVERY == 0) {
            for (ServerPlayer p : d.level.m_6907_()) {
                if (p.m_20182_().m_82554_(d.at) < FELT) {
                    NinjaNet.shake(p, 1.5F);
                }
            }
        }
        if (d.age % ROCK_EVERY == 0 && d.rocks < MAX_ROCKS) {
            fling(d);
        }
        for (int t : TORNADOES) {
            if (d.age == t && d.by.m_6084_()) {
                BlockPos pos = spot(d);
                if (pos != null) {
                    Vec3 to = d.at.m_82546_(Vec3.m_82539_(pos));
                    GunbaiTornado.spawn(d.by, Vec3.m_82539_(pos), new Vec3(to.f_82481_, 0.0D, -to.f_82479_).m_82541_());
                }
            }
        }
        return d.age >= LIFE;
    }

    /** The ground comes up in a chunk, and falls where it falls. */
    private static void fling(Disaster d) {
        BlockPos pos = spot(d);
        if (pos == null) {
            return;
        }
        BlockPos ground = pos.m_7495_();
        BlockState state = d.level.m_8055_(ground);
        if (!Planetoid.takeable(d.level, ground, state)) {
            return;
        }
        FallingBlockEntity rock = FallingBlockEntity.m_201971_(d.level, ground, state);
        rock.m_20334_((d.level.f_46441_.m_188500_() - 0.5D) * 0.6D, 0.9D + d.level.f_46441_.m_188500_() * 0.6D, (d.level.f_46441_.m_188500_() - 0.5D) * 0.6D);
        d.rocks++;
    }
}
