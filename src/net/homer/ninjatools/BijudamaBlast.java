package net.homer.ninjatools;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.narutomod.entity.EntitySmallBijudama;
import net.narutomod.entity.EntityTailBeastBall;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * ShinobiCraft's Tailed Beast Bombs go off with one of our blast orbs (OrbClient.BIJUDAMA, the user's idea): when a
 * launched EntityTailBeastBall or EntitySmallBijudama is used up (discarded: it hit something or the ground; also the
 * loser of a BombClash), everyone within SEEN sees a dome sized to its crater (ShinobiCraft digs sqrt(scale) * 6).
 * Our own held one (TailedBeastArrow.HeldBomb) does its own blast and orb. Logged as "[ninjatools/bijudama]".
 *
 * SRG names: m_146911_ getRemovalReason, m_6907_ players, m_20182_ position, m_82554_ distanceTo, m_14116_ Mth.sqrt.
 */
final class BijudamaBlast {
    private static final Logger LOG = LogManager.getLogger("ninjatools/bijudama");
    private static final double SEEN = 400.0D;
    private static final int LIFE = 34;
    private static final float SMALL_RADIUS = 7.0F;

    private BijudamaBlast() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(BijudamaBlast::onLeave);
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        Entity e = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level) || e.m_146911_() != Entity.RemovalReason.DISCARDED) {
            return;
        }
        float radius;
        if (e instanceof EntityTailBeastBall ball) {
            if (ball instanceof TailedBeastArrow.HeldBomb || !ball.isLaunched() || ball.isBuildingUp()) {
                return;
            }
            radius = Mth.m_14036_(Mth.m_14116_(ball.getEntityScale()) * 6.0F * 1.4F, 8.0F, 70.0F);
        } else if (e instanceof EntitySmallBijudama small) {
            if (!small.isLaunched()) {
                return;
            }
            radius = SMALL_RADIUS;
        } else {
            return;
        }
        Vec3 at = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(at) < SEEN) {
                NinjaNet.orb(o, at, radius, LIFE, OrbClient.BIJUDAMA);
            }
        }
        LOG.info("{} went off at {} {} {}: orb radius {}", e.getClass().getSimpleName(), (int) at.f_82479_, (int) at.f_82480_, (int) at.f_82481_,
                String.format("%.1f", radius));
    }
}
