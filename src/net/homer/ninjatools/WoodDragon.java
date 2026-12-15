package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Hashirama's Ultimate (Ultimates.WOOD_DRAGON, Wood Sage Mode): WOOD DRAGON, after the user's clip (Hashirama's dragon
 * wrapping round Kurama). Drawn, moving (WoodDragonClient: ShinobiCraft's dragon model in dark wood, yellow eyes); the
 * first version, a block statue (old/WoodDragon.java.4207), was "ugly as fuck".
 * - RISE: it bursts out of the ground on your side, arcs over and coils round them (held from COIL_FROM: pinned,
 *   Paralysis);
 * - squeezes every SQUEEZE_EVERY (SQUEEZE_RAW) and drinks their chakra (DRAIN_CHAKRA, into you), like the anime's;
 * - BITE_AT: its jaws close on them; FLY_AT it flies up with them in its mouth (WoodDragonPath), over the top at
 *   APEX_AT and dives head first; CRUSH_AT they hit the ground in its jaws (crater, shockwave, CRUSH_RAW); then the
 *   whole dragon carries on down into the ground (SINK_AT .. END).
 * Logged as "[ninjatools/wooddragon]".
 */
final class WoodDragon {
    private static final Logger LOG = LogManager.getLogger("ninjatools/wooddragon");
    /** The cinematic start (the user's pick): hand seal, screens dim, slow-mo bars, the ground rumbling. */
    static final int BURST = 20;
    static final int RISE = BURST + 30;
    static final int COIL_FROM = BURST + 14;
    static final float SQUEEZE_EVERY = 8.0F;
    private static final int SQUEEZES = 4;
    /** The finish (the user: "it grabs the opponent with its MOUTH, then flys up, and slams it head first"). */
    static final int BITE_AT = RISE + (int) SQUEEZE_EVERY * SQUEEZES;
    static final int FLY_AT = BITE_AT + 6;
    static final int APEX_AT = FLY_AT + 22;
    static final int CRUSH_AT = APEX_AT + 9;
    static final int SINK_AT = CRUSH_AT + 10;
    static final int END = SINK_AT + 34;
    private static final float SQUEEZE_RAW = 8.0F;
    private static final float CRUSH_RAW = 100.0F;
    private static final double SHOCK_R = 9.0D;
    private static final float SHOCK_RAW = 30.0F;
    private static final int CRATER = 6;
    private static final double DRAIN_CHAKRA = 0.04D;
    private static final double SEEN = 128.0D;

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final Vec3 pin;
        final Vec3 toCaster;
        int age;
        boolean done;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
            this.pin = t.m_20182_();
            Vec3 d = new Vec3(p.m_20185_() - t.m_20185_(), 0.0D, p.m_20189_() - t.m_20189_());
            this.toCaster = d.m_82556_() < 1.0E-4D ? new Vec3(0, 0, 1) : d.m_82541_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();

    private WoodDragon() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(WoodDragon::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return Kits.woodSage(p);
    }

    static boolean busy(ServerPlayer p) {
        for (Ult u : ULTS) {
            if (u.p == p && u.age < SINK_AT) {
                return true;
            }
        }
        return false;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        ULTS.add(u);
        double dx = p.m_20185_() - t.m_20185_();
        double dz = p.m_20189_() - t.m_20189_();
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(t.m_20182_()) < SEEN) {
                NinjaNet.woodDragon(o, t.m_19879_(), dx, dz);
            }
        }
        Component title = Component.m_237113_("WOOD DRAGON").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        // Hashirama's seal; both held, both screens dim, slow-mo bars.
        NinjaCombat.holdPose(p, "ninjatools:seal_palm_right");
        NinjaCombat.freeze(p, BURST, null);
        NinjaCombat.freeze(t, BURST, null);
        NinjaNet.superFx(p, 0, BURST);
        NinjaNet.slowMo(p, BURST + 10);
        if (t instanceof ServerPlayer tp) {
            NinjaNet.superFx(tp, 0, BURST);
            NinjaNet.slowMo(tp, BURST + 10);
        }
        NinjaCombat.scSound(u.level, p.m_20182_(), "jutsu", SoundEvents.f_11728_, 3.0F, 1.0F);
        LOG.info("{} -> {} ({} tall)", p.m_7755_().getString(), t.m_7755_().getString(), String.format("%.1f", t.m_20206_()));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            try {
                tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Wood Dragon failed", ex);
                u.done = true;
            }
            if (u.done) {
                it.remove();
            }
        }
    }

    private static void tick(Ult u) {
        u.age++;
        if (u.age > END || !u.p.m_6084_() || u.p.m_9236_() != u.level || !u.t.m_6084_()) {
            u.done = true;
            return;
        }
        LivingEntity t = u.t;
        if (u.age < SINK_AT) {
            t.m_7292_(new MobEffectInstance((MobEffect) ModEffects.PARALYSIS.get(), 4, 0, false, false));
            if (u.age >= COIL_FROM && u.age <= CRUSH_AT) {
                // Held in the coil; from the bite, in its mouth.
                Vec3 at = u.pin;
                if (u.age >= FLY_AT - 1 && u.age < CRUSH_AT) {
                    WoodDragonPath path = WoodDragonPath.build(u.pin, t.m_20206_(), t.m_20205_(), u.toCaster, 0.0F);
                    at = path.mouth(u.age + 1).m_82520_(0.0D, -t.m_20206_() * 0.5D, 0.0D);
                }
                t.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
                t.m_20334_(0.0D, 0.0D, 0.0D);
                t.f_19864_ = true;
                t.f_19789_ = 0.0F;
            }
        }
        if (u.age < BURST && u.age % 4 == 0) {
            // The ground rumbles where it will come up.
            Vec3 hole = hole(u);
            u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, u.level.m_8055_(net.minecraft.core.BlockPos.m_274446_(hole).m_7495_())),
                    hole.f_82479_, hole.f_82480_ + 0.3D, hole.f_82481_, 10 + u.age * 2, 2.5D, 0.2D, 2.5D, 0.05D);
            quake(u, 0.4F + u.age * 0.03F);
        }
        if (u.age == BURST) {
            NinjaCombat.animate(u.p, "ninjatools:lava_slam", 1.0F);
            NinjaCombat.scSound(u.level, u.p.m_20182_(), "woodspawn", SoundEvents.f_11728_, 6.0F, 0.6F);
            NinjaCombat.scSound(u.level, u.pin, "dragon_roar", SoundEvents.f_11913_, 6.0F, 0.6F);
        }
        if (u.age == BURST + 2) {
            // The ground breaks where it comes up, on your side of them.
            Vec3 hole = hole(u);
            u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, u.level.m_8055_(net.minecraft.core.BlockPos.m_274446_(hole).m_7495_())),
                    hole.f_82479_, hole.f_82480_ + 0.5D, hole.f_82481_, 200, 4.0D, 1.5D, 4.0D, 0.4D);
            u.level.m_8767_(ParticleTypes.f_123812_, hole.f_82479_, hole.f_82480_ + 1.0D, hole.f_82481_, 3, 2.0D, 1.0D, 2.0D, 0.0D);
            quake(u, 2.5F);
        }
        if (u.age % 6 == 0 && u.age > BURST && u.age < RISE) {
            NinjaCombat.scSound(u.level, u.pin, "woodgrow", SoundEvents.f_11728_, 3.0F, 0.7F);
        }
        if (u.age == RISE - 4) {
            NinjaCombat.scSound(u.level, u.pin, "dragon_roar", SoundEvents.f_11913_, 5.0F, 0.8F);
        }
        if (u.age == BITE_AT) {
            NinjaCombat.scSound(u.level, u.pin, "dragon_roar", SoundEvents.f_11913_, 6.0F, 0.9F);
        }
        if (u.age == FLY_AT - 1) {
            // The jaws shut on them.
            hurt(u, SQUEEZE_RAW);
            u.level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 1.4F);
            NinjaNet.shake(t, 2.0F);
        }
        if (u.age == FLY_AT || u.age == FLY_AT + 10) {
            u.level.m_6263_(null, t.m_20185_(), t.m_20186_(), t.m_20189_(), SoundEvents.f_11893_, SoundSource.PLAYERS, 5.0F, 0.5F);
        }
        if (u.age == APEX_AT) {
            NinjaCombat.scSound(u.level, t.m_20182_(), "dragon_roar", SoundEvents.f_11913_, 6.0F, 0.7F);
        }
        if (u.age > RISE && u.age < BITE_AT && (u.age - RISE) % (int) SQUEEZE_EVERY == (int) (SQUEEZE_EVERY / 2)) {
            squeeze(u);
        }
        if (u.age == CRUSH_AT) {
            t.m_6021_(u.pin.f_82479_, u.pin.f_82480_, u.pin.f_82481_);
            impact(u);
            hurt(u, CRUSH_RAW);
            Vec3 at = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.5D, 0.0D);
            u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_50043_.m_49966_()), at.f_82479_, at.f_82480_, at.f_82481_,
                    50, 0.6D, 0.8D, 0.6D, 0.3D);
            u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 0.5F);
            NinjaCombat.scSound(u.level, u.pin, "dragon_roar", SoundEvents.f_11913_, 5.0F, 0.6F);
            NinjaNet.shake(t, 3.0F);
            quake(u, 2.0F);
            LOG.info("crush on {}", t.m_7755_().getString());
        }
        if (u.age == SINK_AT) {
            NinjaCombat.scSound(u.level, u.pin, "woodspawn", SoundEvents.f_11728_, 3.0F, 0.5F);
        }
    }

    /** (Shared with WoodDragonClient; kept here so a dedicated server never loads client code.) Body thickness from their size: way bigger (the user's pick), anime scale even round a player. */
    static double thickness(double h) {
        return Math.max(3.2D, Math.min(8.0D, h * 0.6D));
    }

    /** How far out it comes from, scaled with its size. */
    static double reach(double h) {
        return thickness(h) / 2.0D;
    }

    /** Where it bursts out of the ground: off to one side, on your side of them. */
    private static Vec3 hole(Ult u) {
        Vec3 d = u.p.m_20182_().m_82546_(u.pin);
        Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
        flat = flat.m_82556_() < 1.0E-4D ? new Vec3(0, 0, 1) : flat.m_82541_();
        Vec3 r = new Vec3(-flat.f_82481_, 0.0D, flat.f_82479_);
        double g = reach(u.t.m_20206_());
        return u.pin.m_82549_(flat.m_82490_(13.0D * g)).m_82549_(r.m_82490_(8.0D * g));
    }

    /** The slam: a crater where they land, a shockwave throwing everyone else near away. */
    private static void impact(Ult u) {
        Vec3 c = u.pin;
        u.level.m_255391_(u.p, c.f_82479_, c.f_82480_, c.f_82481_, 4.0F, false, net.minecraft.world.level.Level.ExplosionInteraction.NONE);
        try {
            new net.narutomod.event.EventSphericalExplosion(u.level, u.p, (int) Math.floor(c.f_82479_), (int) Math.floor(c.f_82480_) - 1,
                    (int) Math.floor(c.f_82481_), CRATER, 0L, 0.0F);
        } catch (RuntimeException ex) {
            LOG.warn("no crater: {}", ex.toString());
        }
        u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, u.level.m_8055_(net.minecraft.core.BlockPos.m_274446_(c).m_7495_())),
                c.f_82479_, c.f_82480_ + 0.5D, c.f_82481_, 400, 6.0D, 1.0D, 6.0D, 0.5D);
        u.level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_ + 1.0D, c.f_82481_, 6, 4.0D, 1.0D, 4.0D, 0.0D);
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI * 2.0D / 48.0D;
            u.level.m_8767_(ParticleTypes.f_123796_, c.f_82479_ + Math.cos(a) * 3.0D, c.f_82480_ + 0.3D, c.f_82481_ + Math.sin(a) * 3.0D, 0,
                    Math.cos(a), 0.05D, Math.sin(a), 1.2D);
        }
        u.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 6.0F, 0.4F);
        for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new net.minecraft.world.phys.AABB(c, c).m_82400_(SHOCK_R))) {
            if (e == u.p || e == u.t || !e.m_6084_() || e.m_7307_(u.p) || e.m_20182_().m_82554_(c) > SHOCK_R) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, SHOCK_RAW));
            Vec3 away = e.m_20182_().m_82546_(c);
            away = new Vec3(away.f_82479_, 0.0D, away.f_82481_);
            away = away.m_82556_() < 1.0E-4D ? new Vec3(1, 0, 0) : away.m_82541_();
            NinjaCombat.freeze(e, 1, new Vec3(away.f_82479_ * 1.6D, 0.7D, away.f_82481_ * 1.6D));
        }
        quake(u, 3.5F);
    }

    /** A squeeze: their life, and their chakra into you. */
    private static void squeeze(Ult u) {
        hurt(u, SQUEEZE_RAW);
        if (u.t instanceof ServerPlayer tp) {
            try {
                Chakra.PathwayPlayer theirs = Chakra.pathway(tp);
                Chakra.PathwayPlayer mine = Chakra.pathway(u.p);
                double take = Math.min(theirs.getAmount(), theirs.getMax() * DRAIN_CHAKRA);
                theirs.set(theirs.getAmount() - take);
                mine.set(Math.min(mine.getMax(), mine.getAmount() + take));
            } catch (RuntimeException ignored) {
                // ShinobiCraft's chakra changed: just the life then.
            }
        }
        Vec3 at = u.t.m_20182_().m_82520_(0.0D, u.t.m_20206_() * 0.5D, 0.0D);
        u.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_50043_.m_49966_()), at.f_82479_, at.f_82480_, at.f_82481_,
                10, 0.5D, 0.6D, 0.5D, 0.1D);
        u.level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11728_, SoundSource.PLAYERS, 1.5F, 0.5F);
        NinjaNet.shake(u.t, 1.0F);
    }

    private static void hurt(Ult u, float raw) {
        u.t.f_19802_ = 0;
        u.t.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(u.t, raw));
    }

    private static void quake(Ult u, float amount) {
        for (ServerPlayer o : u.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(u.pin);
            if (d < 96.0D) {
                NinjaNet.shake(o, (float) (amount * (1.0D - d / 96.0D * 0.7D)));
            }
        }
    }
}
