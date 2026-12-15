package net.homer.ninjatools;

/** Client side of Kenjutsu (kept out of Kenjutsu so a dedicated server never loads client classes). */
final class KenjutsuClient {
    private KenjutsuClient() {
    }

    /**
     * Client: vanilla's sword-sweep crescent (Player.sweepAttack, which ShinobiCraft's Taijutsu swing also calls) is
     * dropped near anyone swinging a sword with ninjatools on; everywhere else it shows as before. Registered for
     * ParticleTypes.SWEEP_ATTACK (f_123766_) in NinjaToolsClient; AttackSweepParticle.Provider m_6966_ createParticle.
     */
    static void registerParticles(net.minecraftforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(net.minecraft.core.particles.ParticleTypes.f_123766_, sprites -> {
            net.minecraft.client.particle.AttackSweepParticle.Provider sweep =
                    new net.minecraft.client.particle.AttackSweepParticle.Provider(sprites);
            return (options, level, x, y, z, mx, my, mz) -> swordUserNear(level, x, y, z)
                    ? null : sweep.m_6966_(options, level, x, y, z, mx, my, mz);
        });
    }

    private static int droppedSweeps;

    private static boolean swordUserNear(net.minecraft.client.multiplayer.ClientLevel level, double x, double y, double z) {
        if (!NinjaCombat.enabled.get()) {
            return false;
        }
        for (net.minecraft.world.entity.player.Player p : level.m_6907_()) {
            if (p.m_20275_(x, y, z) < 9.0D && Kenjutsu.holding(p)) {
                if (droppedSweeps++ % 64 == 0) {
                    Kenjutsu.LOG.info("dropped a sweep crescent next to {}'s sword ({} so far)", p.m_7755_().getString(), droppedSweeps);
                }
                return true;
            }
        }
        return false;
    }

}
