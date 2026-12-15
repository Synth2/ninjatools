package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.narutomod.entity.EntityRasenshuriken;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;

/**
 * The plain Rasenshuriken (a player's own, ShinobiCraft's default colour; Lava/Magnet/Truth-Seeking-Ball variants and the
 * Double Rasenshuriken's bat-held ones are told apart by colour / owner) drawn in the look of the Six Paths Ultra-Big Ball
 * Rasenshuriken (RasenshurikenClient) instead of ShinobiCraft's textured model. Client only: the entity, its flight, its
 * damage and its impact stay ShinobiCraft's own, this only decides what is drawn for it.
 *   in the hand: white-blue Rasengan core with the four wind blades unfolding over the 30-tick charge;
 *   flying: the spinning shuriken facing its way with a wind trail;
 *   impact: the dome of wind needles swelling to ShinobiCraft's real blast radius over its 20 growth ticks and holding
 *           until the blast (200 ticks) is over. ShinobiCraft's own model is not drawn at all.
 * Logs "[ninjatools/regular-shuriken]".
 *
 * SRG names: m_19749_ getOwner, m_19879_ getId, m_20185_/m_20186_/m_20189_ x/y/z, f_19790_/f_19791_/f_19792_ xo/yo/zo,
 * m_20206_ getBbHeight, m_20184_ getDeltaMovement, m_20252_ getViewVector.
 */
final class RegularShurikenLook {
    private static final int DEFAULT_COLOUR = 1084874495;
    private static final boolean LAVA_NEW_LOOK = false;
    private static final float BURST_PER_SCALE = 0.41F;
    private static final int CHARGE = 30;
    private static final int BLAST_TICKS = 200;
    private static final int FADE = 20;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/regular-shuriken");
    private static final Set<Integer> BURST_DONE = new HashSet<>();
    private static final Set<Integer> LOGGED = new HashSet<>();

    private RegularShurikenLook() {
    }

    /** A buffer source whose vertices go nowhere. */
    private static final VertexConsumer NOWHERE = new VertexConsumer() {
        @Override
        public VertexConsumer m_5483_(double x, double y, double z) {
            return this;
        }

        @Override
        public VertexConsumer m_6122_(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer m_7421_(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer m_7122_(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer m_7120_(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer m_5601_(float x, float y, float z) {
            return this;
        }

        @Override
        public void m_5752_() {
        }

        @Override
        public void m_7404_(int r, int g, int b, int a) {
        }

        @Override
        public void m_141991_() {
        }
    };

    static final MultiBufferSource VOID = type -> NOWHERE;

    private static Field angles;

    /**
     * ShinobiCraft's own impact also spawns four nested translucent "expanding sphere" shells (server particle packets,
     * EntityRasenshuriken$EC$1.onRIncrement): the second explosion seen inside ours. Its provider is wrapped here to
     * drop those near a plain Rasenshuriken's blast and still make every other jutsu's spheres as before.
     */
    static void registerParticles(net.minecraftforge.client.event.RegisterParticleProvidersEvent event) {
        net.minecraft.client.particle.ParticleProvider<net.narutomod.particle.ModParticleOption> original =
                new net.narutomod.particle.ExpandingSphere.Provider(null);
        // ShinobiCraft's smoke around the ball (a huge white fog for the whole 10 s blast, and a puff trail while held and thrown).
        event.registerSpriteSet(net.narutomod.particle.ModParticles.SMOKE.get(), sprites -> {
            net.minecraft.client.particle.ParticleProvider<net.narutomod.particle.ModParticleOption> smoke =
                    new net.narutomod.particle.Smoke.Provider(sprites);
            return (options, level, x, y, z, mx, my, mz) -> smokeAroundBall(x, y, z)
                    ? null : smoke.m_6966_(options, level, x, y, z, mx, my, mz);
        });
        event.registerSpecial(net.narutomod.particle.ModParticles.EXPANDING_SPHERE.get(),
                (options, level, x, y, z, mx, my, mz) -> nearPlainBlast(level, x, y, z)
                        ? null : original.m_6966_(options, level, x, y, z, mx, my, mz));
    }

    private static int dropped;
    private static int droppedSmoke;
    /** Where each ball we draw was last seen (x, y, z, game time): ShinobiCraft's smoke around it is dropped. */
    private static final java.util.Map<Integer, double[]> TRACK = new java.util.HashMap<>();
    private static final double SMOKE_RADIUS_SQ = 25.0D;

    private static void track(int id, Vec3 at) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        TRACK.put(id, new double[] {at.f_82479_, at.f_82480_, at.f_82481_, mc.f_91073_.m_46467_()});
    }

    private static boolean smokeAroundBall(double x, double y, double z) {
        if (TRACK.isEmpty()) {
            return false;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            TRACK.clear();
            return false;
        }
        long now = mc.f_91073_.m_46467_();
        boolean hit = false;
        for (java.util.Iterator<double[]> it = TRACK.values().iterator(); it.hasNext(); ) {
            double[] t = it.next();
            if (now - t[3] > 8L || now < t[3]) {
                it.remove();
                continue;
            }
            double dx = x - t[0];
            double dy = y - t[1];
            double dz = z - t[2];
            if (dx * dx + dy * dy + dz * dz < SMOKE_RADIUS_SQ) {
                hit = true;
            }
        }
        if (hit && droppedSmoke++ % 512 == 0) {
            LOG.info("dropped ShinobiCraft's own smoke around a drawn Rasenshuriken ({} so far)", droppedSmoke);
        }
        return hit;
    }

    private static boolean nearPlainBlast(net.minecraft.client.multiplayer.ClientLevel level, double x, double y, double z) {
        for (EntityRasenshuriken.EC e : level.m_45976_(EntityRasenshuriken.EC.class, new net.minecraft.world.phys.AABB(x - 4, y - 4, z - 4, x + 4, y + 4, z + 4))) {
            if (eligible(e) && e.isLaunched()) {
                if (dropped++ % 16 == 0) {
                    LOG.info("dropped ShinobiCraft's own expanding sphere near a plain Rasenshuriken blast ({} so far)", dropped);
                }
                return true;
            }
        }
        return false;
    }

    /** The Lava and Magnet Release Rasenshurikens' accents (orange, electric blue); the plain and Double ones use null. */
    private static final float[] LAVA_ACCENT = RasenshurikenClient.LAVA_ACCENT;
    private static final float[] MAGNET_ACCENT = {0.3F, 0.65F, 1.0F};

    /** The Double Rasenshuriken's balls are held by an invisible no-AI bat (see DoubleRasenshuriken). */
    private static boolean holderBat(Entity owner) {
        return owner instanceof net.minecraft.world.entity.ambient.Bat bat && bat.m_20145_() && bat.m_21525_();
    }

    static boolean eligible(EntityRasenshuriken.EC e) {
        int colour = e.getBallColor();
        // Lava is left to ShinobiCraft's own model in its orange texture (the user rejected every redo of it, 2026-11-10); flip to
        // true to bring back the molten pinwheel and blade burst (RasenshurikenClient.lavaBurst, LAVA_ACCENT).
        boolean ours = colour == DEFAULT_COLOUR || colour == MagnetShuriken.BALL_COLOUR || LAVA_NEW_LOOK && colour == LavaShuriken.BALL_COLOUR;
        Entity owner = e.m_19749_();
        return ours && (owner instanceof Player || holderBat(owner));
    }

    private static float[] accent(EntityRasenshuriken.EC e) {
        int colour = e.getBallColor();
        return colour == LavaShuriken.BALL_COLOUR ? LAVA_ACCENT : colour == MagnetShuriken.BALL_COLOUR ? MAGNET_ACCENT : null;
    }

    /** Radius we draw for a ball of ShinobiCraft's scale: 0.72 a scale up to 2, then barely more (the 4-scale ones stay ~2). */
    private static float sizeFor(float scale) {
        float rad = 0.72F * Math.min(scale, 2.0F) + 0.3F * Math.max(0.0F, scale - 2.0F);
        return Math.max(0.12F, rad / 1.8F);
    }

    /** Where ShinobiCraft's renderer just measured the hand for this ball (the owner's own client only), or null. */
    private static Vec3 hand(EntityRasenshuriken.EC e) {
        if (e.m_19749_() != Minecraft.m_91087_().f_91074_) {
            return null;
        }
        try {
            if (angles == null) {
                angles = net.narutomod.entity.EntityRasengan.EC.class.getDeclaredField("angles");
                angles.setAccessible(true);
            }
            Vec3 a = (Vec3) angles.get(e);
            return a == null ? null : a.m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    static void draw(EntityRasenshuriken.EC e, float partial) {
        int id = 0x40000000 | e.m_19879_();
        int impact = e.getImpactTicks();
        double x = e.f_19790_ + (e.m_20185_() - e.f_19790_) * partial;
        double y = e.f_19791_ + (e.m_20186_() - e.f_19791_) * partial;
        double z = e.f_19792_ + (e.m_20189_() - e.f_19792_) * partial;
        Vec3 centre = new Vec3(x, y + e.m_20206_() * 0.5D, z);
        if (impact == 0 && !e.isLaunched() && !(e.m_19749_() instanceof Player)) {
            centre = new Vec3(x, y + 0.175D * e.getEntityScale(), z);
        }
        if (impact == 0 && !e.isLaunched()) {
            Vec3 h = hand(e);
            if (h != null) {
                centre = h;
            }
        }
        float scale = e.getEntityScale();
        track(id, centre);
        if (impact > 0) {
            RasenshurikenClient.drop(id);
            if (BURST_DONE.add(id)) {
                if (BURST_DONE.size() > 256) {
                    BURST_DONE.clear();
                    BURST_DONE.add(id);
                }
                float start = (float) (scale / Math.pow(1.15D, Math.min(impact, 20)) / Math.pow(1.001D, Math.max(0, impact - 20)));
                boolean lava = e.getBallColor() == LavaShuriken.BALL_COLOUR;
                // Lava's blast is drawn to its magma ring (about 7 blocks) and lasts as long as the ring, not SC's 16-block, 10 s blast.
                RasenshurikenClient.burstAt(centre, lava ? 0.7F : Math.max(0.2F, start * BURST_PER_SCALE),
                        lava ? 100 : BLAST_TICKS - FADE, accent(e), lava, lava ? 0.0F : impact + partial);
            }
            return;
        }
        Vec3 motion = e.m_20184_();
        boolean flying = e.isLaunched() && motion.m_82556_() > 1.0E-3D;
        Vec3 dir;
        if (flying) {
            dir = motion.m_82541_();
        } else if (e.m_19749_() instanceof Player) {
            dir = e.m_19749_().m_20252_(1.0F);
        } else {
            Player near = e.m_9236_().m_45930_(e, 16.0D);
            dir = near != null ? near.m_20252_(1.0F) : new Vec3(0.0D, 0.0D, 1.0D);
        }
        float size = sizeFor(scale);
        float formed = flying ? 1.0F : Math.max(0.0F, Math.min(1.0F, (e.getTicksAlive() + partial) / CHARGE));
        // Your own, seen through your own eyes, sits right in front of them: thinned so you can still aim.
        Minecraft mc = Minecraft.m_91087_();
        boolean ownEyes = !flying && e.m_19749_() == mc.f_91074_ && mc.f_91066_.m_92176_().m_90612_();
        float dim = ownEyes ? 0.35F : 1.0F;
        if (LOGGED.add(id)) {
            if (LOGGED.size() > 256) {
                LOGGED.clear();
                LOGGED.add(id);
            }
            LOG.info("plain Rasenshuriken drawn (id {}, scale {})", e.m_19879_(), String.format("%.2f", scale));
        }
        RasenshurikenClient.updatePlain(id, flying ? RasenshurikenClient.FLY : RasenshurikenClient.HELD, centre.f_82479_, centre.f_82480_,
                centre.f_82481_, (float) dir.f_82479_, (float) dir.f_82480_, (float) dir.f_82481_, formed, size, accent(e), dim);
    }

}
