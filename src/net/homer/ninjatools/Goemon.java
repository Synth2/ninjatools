package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Jiraiya's Ultimate (Ultimates.GOEMON, Toad Sage Mode): SAGE ART: GOEMON (not in ShinobiCraft, which has the toad
 * summons and the Frog Song). He spits oil out ahead, the toads' fire and wind catch it: a wall of fire rolls out over
 * a widening cone, and where it passed the oil stays a burning swamp (slow, on fire, hurting) for a while.
 * Logged as "[ninjatools/goemon]".
 */
final class Goemon {
    private static final Logger LOG = LogManager.getLogger("ninjatools/goemon");
    /** Shared with GoemonClient (the drawn wave). */
    static final int SPIT = 12;
    static final int ROLL = 32;
    static final double START = 2.5D;
    static final double LENGTH = 50.0D;
    static final double HALF_ANGLE = Math.toRadians(45.0D);
    static final int SWAMP = 100;
    private static final int SWAMP_EVERY = 10;
    private static final float WAVE_RAW = 45.0F;
    private static final float SWAMP_RAW = 6.0F;
    private static final ParticleOptions OIL = new DustParticleOptions(new Vector3f(0.55F, 0.42F, 0.12F), 1.8F);

    private static final class Ult {
        final ServerPlayer p;
        final ServerLevel level;
        final Vec3 origin;
        final Vec3 dir;
        final double angle;
        final Set<LivingEntity> hitByWave = new HashSet<>();
        int age;

        Ult(ServerPlayer p) {
            this.p = p;
            this.level = (ServerLevel) p.m_9236_();
            this.origin = p.m_20182_();
            this.dir = NinjaCombat.flatLook(p);
            this.angle = Math.atan2(dir.f_82481_, dir.f_82479_);
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();

    private Goemon() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Goemon::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return Kits.toadSage(p);
    }

    static void start(ServerPlayer p) {
        Ult u = new Ult(p);
        ULTS.add(u);
        NinjaCombat.holdPose(p, "ninjatools:seal_palm_right");
        NinjaCombat.freeze(p, SPIT, null);
        Component title = Component.m_237113_("SAGE ART: GOEMON").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(u.level, p.m_20182_(), "toadchant", SoundEvents.f_12090_, 2.0F, 1.0F);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 160.0D) {
                NinjaNet.goemon(o, u.origin.f_82479_, u.origin.f_82480_, u.origin.f_82481_, (float) u.angle);
            }
        }
        LOG.info("{} at {}", p.m_7755_().getString(), p.m_20182_());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            boolean done;
            try {
                done = tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Goemon failed", ex);
                done = true;
            }
            if (done) {
                it.remove();
            }
        }
    }

    /** A point in the cone: d ahead, side -1..1 across its width there, on the ground. */
    private static Vec3 at(Ult u, double d, double side) {
        Vec3 right = new Vec3(-u.dir.f_82481_, 0.0D, u.dir.f_82479_);
        double half = 2.0D + Math.tan(HALF_ANGLE) * d;
        Vec3 p = u.origin.m_82549_(u.dir.m_82490_(d)).m_82549_(right.m_82490_(side * half));
        int y = u.level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(p.f_82479_), (int) Math.floor(p.f_82481_));
        return new Vec3(p.f_82479_, Math.abs(y - u.origin.f_82480_) < 8 ? y : u.origin.f_82480_, p.f_82481_);
    }

    /** Inside the cone (the drawn wave's arc), up to radius reach? */
    private static boolean inside(Ult u, LivingEntity e, double reach) {
        Vec3 to = e.m_20182_().m_82546_(u.origin);
        double d = Math.hypot(to.f_82479_, to.f_82481_);
        if (d < 1.0D || d > reach + 1.0D || Math.abs(to.f_82480_) > 9.0D) {
            return false;
        }
        double off = Math.atan2(to.f_82481_, to.f_82479_) - u.angle;
        off = Math.atan2(Math.sin(off), Math.cos(off));
        return Math.abs(off) <= HALF_ANGLE + Math.atan2(e.m_20205_() * 0.5D, d);
    }

    private static boolean tick(Ult u) {
        u.age++;
        if (!u.p.m_6084_() || u.p.m_9236_() != u.level) {
            return true;
        }
        if (u.age <= SPIT) {
            // The oil: a thick stream out of his mouth, splashing ahead.
            Vec3 mouth = u.p.m_20182_().m_82520_(0.0D, 1.5D, 0.0D).m_82549_(u.dir.m_82490_(0.6D));
            for (int i = 0; i < 6; i++) {
                double d = u.level.f_46441_.m_188500_() * Math.min(LENGTH * 0.4D, u.age * 1.2D);
                Vec3 p = mouth.m_82549_(u.dir.m_82490_(d)).m_82520_(0.0D, -d * 0.08D, 0.0D);
                u.level.m_8767_(OIL, p.f_82479_, p.f_82480_, p.f_82481_, 2, 0.3D, 0.2D, 0.3D, 0.0D);
            }
            if (u.age % 4 == 0) {
                u.level.m_6263_(null, mouth.f_82479_, mouth.f_82480_, mouth.f_82481_, SoundEvents.f_11968_, SoundSource.PLAYERS, 1.2F, 0.6F);
            }
            if (u.age == SPIT) {
                NinjaCombat.animate(u.p, "ninjatools:lava_slam", 1.0F);
                NinjaCombat.scSound(u.level, u.origin, "katon_gokamekeku", SoundEvents.f_11705_, 4.0F, 0.8F);
                NinjaCombat.scSound(u.level, u.origin, "windblast", SoundEvents.f_11705_, 3.0F, 0.8F);
            }
            return false;
        }
        int roll = u.age - SPIT;
        if (roll <= ROLL) {
            // The wall of fire rolling out over the oil.
            double front = START + (LENGTH - START) * roll / ROLL;
            // The wave itself is drawn (GoemonClient); just a little smoke off its crest.
            if (roll % 2 == 0) {
                for (int i = 0; i < 4; i++) {
                    double a = u.angle + (u.level.f_46441_.m_188500_() * 2.0D - 1.0D) * HALF_ANGLE * 0.8D;
                    u.level.m_8767_(ParticleTypes.f_123755_, u.origin.f_82479_ + Math.cos(a) * front, u.origin.f_82480_ + 8.5D,
                            u.origin.f_82481_ + Math.sin(a) * front, 1, 0.4D, 0.3D, 0.4D, 0.02D);
                }
            }
            if (roll % 4 == 0) {
                Vec3 mid = at(u, front, 0.0D);
                u.level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_11705_, SoundSource.PLAYERS, 2.5F, 0.6F);
            }
            for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(u.origin, u.origin).m_82400_(LENGTH + 4.0D))) {
                if (e == u.p || !e.m_6084_() || e.m_7307_(u.p) || u.hitByWave.contains(e) || !inside(u, e, front)) {
                    continue;
                }
                u.hitByWave.add(e);
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, WAVE_RAW));
                e.m_20254_(8);
                Vec3 push = u.dir.m_82490_(0.9D);
                NinjaCombat.freeze(e, 1, new Vec3(push.f_82479_, 0.35D, push.f_82481_));
            }
            if (roll % 3 == 0) {
                for (ServerPlayer o : u.level.m_6907_()) {
                    double d = o.m_20182_().m_82554_(u.origin);
                    if (d < 96.0D) {
                        NinjaNet.shake(o, (float) (1.4D * (1.0D - d / 96.0D * 0.6D)));
                    }
                }
            }
            if (roll == ROLL) {
                LOG.info("wave hit {}", u.hitByWave.size());
            }
            return false;
        }
        int swamp = roll - ROLL;
        // The burning swamp is drawn (GoemonClient): a wisp of smoke now and then.
        if (swamp % 4 == 0) {
            double a = u.angle + (u.level.f_46441_.m_188500_() * 2.0D - 1.0D) * HALF_ANGLE;
            double d = START + u.level.f_46441_.m_188500_() * (LENGTH - START);
            u.level.m_8767_(ParticleTypes.f_123755_, u.origin.f_82479_ + Math.cos(a) * d, u.origin.f_82480_ + 1.5D, u.origin.f_82481_ + Math.sin(a) * d,
                    1, 0.3D, 0.3D, 0.3D, 0.01D);
        }
        if (swamp % SWAMP_EVERY == 0) {
            for (LivingEntity e : u.level.m_45976_(LivingEntity.class, new AABB(u.origin, u.origin).m_82400_(LENGTH + 4.0D))) {
                if (e == u.p || !e.m_6084_() || e.m_7307_(u.p) || !inside(u, e, LENGTH)) {
                    continue;
                }
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(e, SWAMP_RAW));
                e.m_20254_(4);
                e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, SWAMP_EVERY + 6, 2, false, false));
            }
        }
        return swamp >= SWAMP;
    }
}
