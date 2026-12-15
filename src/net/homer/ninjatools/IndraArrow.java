package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.entity.EntitySusanooBase;
import net.narutomod.entity.EntitySusanooWinged;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * Indra's Arrow, Sasuke's strongest jutsu: the Super key while riding a full (winged) Susanoo and wearing Sasuke's
 * Rinnegan. Since 4.223 everything is drawn by IndraClient (NinjaNet.IndraFx every tick), after the user's anime
 * reference: white-hot arrow, cyan glow, jagged chevron head, storm clouds. The old notes below describe the timing:
 *   Draw (DRAW ticks): a bow of lightning in front of the Susanoo, its string pulled back, the arrow on it crackling.
 *   Flight: a thick spear of lightning where you look, SPEED blocks a tick, until it hits someone or the ground.
 *   Impact (IMPACT ticks): a white flash and shake for everyone near, a pillar of lightning PILLAR_HEIGHT tall (twice
 *   Kirin's height, PILLAR_THICKNESS against its 12) striking again every PILLAR_EVERY ticks with more around it,
 *   ShinobiCraft's own spherical explosion (as its Tengai Shinsei meteorite, radius 60; this is CRATER) carving the
 *   crater (blocks follow the mob griefing rule), lightning running out along the ground, and ShinobiCraft's
 *   lightning damage falling off over CRATER.
 * Costs CHAKRA_COST of your max chakra; COOLDOWN after each arrow. Logged as "[ninjatools/indra]".
 *
 * SRG names: m_20202_ getVehicle, m_20154_ getLookAngle, m_82537_ cross, m_82541_ normalize, m_45547_ clip, m_6662_
 * getType, m_82450_ getLocation, m_45933_ getEntities, m_82400_ inflate, m_255391_ explode, m_8767_ sendParticles,
 * m_8624_ sendParticles(player, force), m_6907_ players, m_6263_ playSound, m_7967_ addFreshEntity, m_20206_
 * getBbHeight, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_82554_ distanceTo.
 */
final class IndraArrow {
    private static final int DRAW = 60;
    private static final double SPEED = 5.0D;
    private static final int FLIGHT = 40;
    private static final double HIT_RADIUS = 3.0D;
    private static final int IMPACT = 40;
    private static final int CRATER = 80;
    private static final float ORB_RADIUS = 86.0F;
    private static final int ORB_LIFE = 70;
    private static final float CENTER_DAMAGE = 200.0F;
    private static final float EDGE_DAMAGE = 40.0F;
    /** A vanilla blast at the middle for its boom and push (it breaks nothing: the spherical explosion does that). */
    private static final float CENTER_BLAST = 14.0F;
    private static final double PILLAR_HEIGHT = 300.0D;
    private static final float PILLAR_THICKNESS = 30.0F;
    private static final int PILLAR_EVERY = 6;
    private static final int PILLAR_UNTIL = 24;
    private static final double CHAKRA_COST = 0.4D;
    private static final long COOLDOWN = 1200L;
    /** Everyone this close to the impact sees the flash and feels it. */
    private static final double FELT = 250.0D;
    /** Sasuke's purple, if the Susanoo has no colour of its own. */
    static final int PURPLE = 0x8A4FE0;
    private static final int WHITE = 0xFFFFFF;
    private static final Logger LOG = LogManager.getLogger("ninjatools/indra");

    static final class Shot {
        final ServerPlayer p;
        final Entity susanoo;
        final int colour;
        final ParticleOptions dust;
        int age;
        Vec3 dir;
        Vec3 at;
        int flight;
        Vec3 impact;
        int impactAge;
        /** Stopped mid-flight by a clash (UltraRasengan). */
        boolean held;
        /** A /valleytest arrow: no archer to mash, so it mashes on its own. */
        boolean test;
        /** IndraClient's handle for it. */
        final int id = NEXT_ID++;

        Shot(ServerPlayer p, Entity susanoo, int colour) {
            this.p = p;
            this.susanoo = susanoo;
            this.colour = colour;
            dust = new DustParticleOptions(new Vector3f((colour >> 16 & 255) / 255.0F, (colour >> 8 & 255) / 255.0F,
                    (colour & 255) / 255.0F), 4.0F);
        }
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int NEXT_ID = 1;
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    private static final Random RANDOM = new Random();

    private IndraArrow() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(IndraArrow::onServerTick);
    }

    /** In a full Susanoo with Sasuke's eyes: the Super key is Indra's Arrow. */
    static boolean available(ServerPlayer p) {
        return SasukeRinnegan.wearing(p) && p.m_20202_() instanceof EntitySusanooWinged.EntityCustom;
    }

    static void key(ServerPlayer p) {
        for (Shot s : SHOTS) {
            if (s.p == p && s.at == null) {
                return;
            }
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Indra's Arrow: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * CHAKRA_COST;
        if (chakra.getAmount() < cost) {
            p.m_5661_(Component.m_237113_("Indra's Arrow: not enough chakra").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        chakra.set(chakra.getAmount() - cost);
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Indra's Arrow", COOLDOWN);
        Entity susanoo = p.m_20202_();
        int rgb = susanoo instanceof EntitySusanooBase s && (s.getFlameColor() & 0xFFFFFF) != 0 ? s.getFlameColor() & 0xFFFFFF : PURPLE;
        SHOTS.add(new Shot(p, susanoo, brighten(rgb)));
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 50, 10));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("INDRA'S ARROW")
                .m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD)));
        LOG.info("Indra's Arrow: {} draws (colour {})", p.m_7755_().getString(), Integer.toHexString(rgb));
    }

    // ---- for the Valley of the End clash (UltraRasengan) -----------------------------------------------------------

    /** Arrows in flight (not held, not landed). */
    static List<Shot> inFlight() {
        List<Shot> out = new ArrayList<>();
        for (Shot s : SHOTS) {
            if (s.at != null && s.impact == null && !s.held) {
                out.add(s);
            }
        }
        return out;
    }

    /** Where it is; null once it has landed or is gone. */
    static Vec3 head(Shot s) {
        return SHOTS.contains(s) && s.impact == null ? s.at : null;
    }

    static void hold(Shot s, boolean held) {
        s.held = held;
    }

    /** Lost the clash (or both went up in it). */
    static void cancel(Shot s) {
        if (SHOTS.remove(s)) {
            Vec3 at = s.at != null ? s.at : chest(s);
            NinjaNet.indraFx((ServerLevel) s.p.m_9236_(), s.id, IndraClient.GONE, at, Vec3.f_82478_, 0.0F, size(s), FELT);
        }
    }

    /** The drawn arrow's scale: the Susanoo's height (at least 8, so a /valleytest arrow isn't tiny). */
    static float size(Shot s) {
        return Math.max(8.0F, s.susanoo.m_20206_());
    }

    /** /valleytest: an arrow with no Susanoo behind it, flying from `from` along `dir`, owned by the tester. */
    static Shot fireTest(ServerPlayer p, Vec3 from, Vec3 dir) {
        Shot s = new Shot(p, p, brighten(PURPLE));
        s.test = true;
        s.dir = dir;
        s.at = from;
        SHOTS.add(s);
        LOG.info("Indra's Arrow: test arrow for {}", p.m_7755_().getString());
        return s;
    }

    /** Lightning reads as light: a dark Susanoo colour is lifted a third of the way to white. */
    static int brighten(int rgb) {
        int r = rgb >> 16 & 255;
        int g = rgb >> 8 & 255;
        int b = rgb & 255;
        return (r + (255 - r) / 3) << 16 | (g + (255 - g) / 3) << 8 | (b + (255 - b) / 3);
    }

    static void arc(ServerLevel level, Vec3 from, Vec3 to, int colour, int life, float wobble, float thickness) {
        level.m_7967_(new EntityLightningArc.Base(level, from, to, colour, life, wobble, thickness));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SHOTS.isEmpty()) {
            return;
        }
        Iterator<Shot> it = SHOTS.iterator();
        while (it.hasNext()) {
            Shot s = it.next();
            s.age++;
            boolean done;
            if (s.impact != null) {
                done = impactTick(s);
            } else if (s.at != null) {
                done = false;
                if (!s.held) {
                    fly(s);
                } else {
                    NinjaNet.indraFx((ServerLevel) s.p.m_9236_(), s.id, IndraClient.FLY, s.at, s.dir, 1.0F, size(s), FELT);
                }
            } else if (!s.p.m_6084_() || s.p.m_213877_() || s.p.m_20202_() != s.susanoo) {
                LOG.info("Indra's Arrow: draw broken off");
                NinjaNet.indraFx((ServerLevel) s.p.m_9236_(), s.id, IndraClient.GONE, s.p.m_20182_(), Vec3.f_82478_, 0.0F, 8.0F, FELT);
                done = true;
            } else {
                done = false;
                drawBow(s);
                if (s.age >= DRAW) {
                    fire(s);
                }
            }
            if (done) {
                it.remove();
            }
        }
    }

    private static Vec3 chest(Shot s) {
        return s.susanoo.m_20182_().m_82520_(0.0D, s.susanoo.m_20206_() * 0.6D, 0.0D);
    }

    /** The bow (an arc in the plane of your look and up), the string pulled back further each tick, the arrow on it. */
    private static void drawBow(Shot s) {
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        double pull = Math.min(1.0D, s.age / (double) (DRAW - 15));
        // Drawn by IndraClient: bow, string, arrow, crackle, the storm clouds gathering.
        NinjaNet.indraFx(level, s.id, IndraClient.DRAW, chest(s), s.p.m_20154_(), (float) pull, size(s), FELT);
        if (s.age % 10 == 0) {
            NinjaCombat.scSound(s.p, "chidori", SoundEvents.f_12089_, 3.0F, 0.5F + 0.5F * (float) pull);
            NinjaNet.shake(s.p, 0.5F + 1.5F * (float) pull);
        }
    }

    private static void fire(Shot s) {
        s.dir = s.p.m_20154_();
        s.at = chest(s).m_82549_(s.dir.m_82490_(s.susanoo.m_20206_() * 0.6D));
        NinjaCombat.scSound(s.p, "lightning_shoot", SoundEvents.f_12090_, 6.0F, 0.5F);
        NinjaNet.shake(s.p, 3.0F);
        LOG.info("Indra's Arrow: fired by {}", s.p.m_7755_().getString());
    }

    /** One tick of flight: a spear of lightning trailing behind the head. Lands on a block or the first one it meets. */
    private static void fly(Shot s) {
        s.flight++;
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        Vec3 next = s.at.m_82549_(s.dir.m_82490_(SPEED));
        BlockHitResult wall = level.m_45547_(new ClipContext(s.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, s.p));
        Vec3 end = wall.m_6662_() == HitResult.Type.MISS ? next : wall.m_82450_();
        boolean hit = wall.m_6662_() != HitResult.Type.MISS;
        for (Entity e : level.m_45933_(s.p, new AABB(s.at, end).m_82400_(HIT_RADIUS))) {
            if (e instanceof LivingEntity && e != s.susanoo && e.m_20202_() != s.p && e.m_6084_()) {
                end = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
                hit = true;
                break;
            }
        }
        NinjaNet.indraFx(level, s.id, IndraClient.FLY, end, s.dir, 1.0F, size(s), FELT);
        s.at = end;
        if (hit || s.flight >= FLIGHT) {
            s.impact = end;
            LOG.info("Indra's Arrow: landed after {} ticks", s.flight);
        }
    }

    /** The impact, over IMPACT ticks; true when it's over. */
    private static boolean impactTick(Shot s) {
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        Vec3 c = s.impact;
        int t = s.impactAge++;
        if (t == 0) {
            for (ServerPlayer viewer : level.m_6907_()) {
                if (viewer.m_20182_().m_82554_(c) < FELT) {
                    NinjaNet.slowMo(viewer, 0);
                    NinjaNet.shake(viewer, 4.0F);
                    NinjaNet.orb(viewer, c, ORB_RADIUS, ORB_LIFE, OrbClient.INDRA);
                }
            }
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 30.0F, 0.5F);
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 30.0F, 0.4F);
            level.m_255391_(s.p, c.f_82479_, c.f_82480_, c.f_82481_, CENTER_BLAST, false, Level.ExplosionInteraction.NONE);
            new EventSphericalExplosion(Craters.on(level), s.p, (int) c.f_82479_, (int) c.f_82480_, (int) c.f_82481_, CRATER, 0L, 0.0F);
            strike(s, level, c);
            // Flash, sky bolts, ground bolts, ring: IndraClient.
            NinjaNet.indraFx(level, s.id, IndraClient.IMPACT, c, s.dir, 1.0F, size(s), FELT);
        }
        // The pillar's thunder (the bolts themselves are drawn by IndraClient).
        if (t % PILLAR_EVERY == 0 && t <= PILLAR_UNTIL) {
            level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 30.0F, 0.5F + RANDOM.nextFloat() * 0.3F);
        }
        return t >= IMPACT;
    }

    /** ShinobiCraft's lightning damage on everyone in the blast, falling off from the middle. */
    private static void strike(Shot s, ServerLevel level, Vec3 c) {
        int struck = 0;
        for (Entity e : level.m_45933_(s.p, new AABB(c, c).m_82400_(CRATER))) {
            double d = e.m_20182_().m_82554_(c);
            if (!(e instanceof LivingEntity) || e == s.susanoo || e.m_20202_() == s.p || !e.m_6084_() || d > CRATER) {
                continue;
            }
            float damage = (float) (CENTER_DAMAGE - (CENTER_DAMAGE - EDGE_DAMAGE) * d / CRATER);
            EntityLightningArc.onStruck(e, ItemJutsu.causeJutsuDamage(s.p, s.p), damage);
            Vec3 away = e.m_20182_().m_82546_(c).m_82541_();
            e.m_20256_(new Vec3(away.f_82479_ * 2.5D, 1.2D, away.f_82481_ * 2.5D));
            e.f_19864_ = true;
            struck++;
        }
        LOG.info("Indra's Arrow: blast struck {}", struck);
    }
}
