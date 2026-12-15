package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntitySusanooBase;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Susanoo clash: two Susanoos within RANGE swinging within WINDOW ticks lock blades. Both are held facing each other,
 * swords grinding in a spray of both colours and the ground shaking, and their pilots mash M1 (JutsuClash.onMash sends it
 * here); the loser's Susanoo is thrown back and takes LOSS_SHARE of its health, a draw throws both back.
 * Logged as "[ninjatools/susanooclash]".
 *
 * SRG names: f_20911_ swinging, f_20913_ swingTime, m_20202_ getVehicle, m_6021_ teleportTo, m_146922_ setYRot,
 * m_5616_ setYHeadRot, m_20206_ getBbHeight, m_21233_ getMaxHealth.
 */
final class SusanooClash {
    private static final Logger LOG = LogManager.getLogger("ninjatools/susanooclash");
    private static final double RANGE = 22.0D;
    private static final long WINDOW = 12L;
    private static final long AGAIN = 200L;
    private static final int TICKS = 60;
    private static final double GAP = 9.0D;
    private static final float LOSS_SHARE = 0.25F;

    private static final Map<UUID, Long> LAST_SWING = new HashMap<>();
    private static final Map<UUID, Long> READY_AT = new HashMap<>();
    private static final List<Lock> LOCKS = new ArrayList<>();

    private SusanooClash() {
    }

    private static final class Lock {
        final ServerLevel level;
        final ServerPlayer a;
        final ServerPlayer b;
        final EntitySusanooBase sa;
        final EntitySusanooBase sb;
        final Vec3 posA;
        final Vec3 posB;
        final Vec3 dir;
        final float yaw;
        int age;
        int mashA;
        int mashB;
        long lastA;
        long lastB;

        Lock(ServerPlayer a, EntitySusanooBase sa, ServerPlayer b, EntitySusanooBase sb) {
            this.level = a.m_284548_();
            this.a = a;
            this.b = b;
            this.sa = sa;
            this.sb = sb;
            Vec3 mid = sa.m_20182_().m_82549_(sb.m_20182_()).m_82490_(0.5D);
            Vec3 d = sb.m_20182_().m_82546_(sa.m_20182_());
            Vec3 flat = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
            this.dir = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
            this.posA = mid.m_82546_(dir.m_82490_(GAP * 0.5D));
            this.posB = mid.m_82549_(dir.m_82490_(GAP * 0.5D));
            this.yaw = (float) Math.toDegrees(Math.atan2(-dir.f_82479_, dir.f_82481_));
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SusanooClash::onServerTick);
    }

    private static boolean busy(ServerPlayer p) {
        for (Lock l : LOCKS) {
            if (l.a == p || l.b == p) {
                return true;
            }
        }
        return JutsuClash.busy(p);
    }

    /** True if this M1 belongs to a Susanoo clash. */
    static boolean onMash(ServerPlayer player) {
        long now = player.m_9236_().m_46467_();
        for (Lock l : LOCKS) {
            if (l.a == player) {
                if (now != l.lastA) {
                    l.lastA = now;
                    l.mashA++;
                }
                return true;
            }
            if (l.b == player) {
                if (now != l.lastB) {
                    l.lastB = now;
                    l.mashB++;
                }
                return true;
            }
        }
        return false;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (ServerPlayer p : event.getServer().m_6846_().m_11314_()) {
            if (p.m_20202_() instanceof EntitySusanooBase sus && p.f_20911_ && p.f_20913_ <= 1 && !busy(p)) {
                swung(p, sus);
            }
        }
        for (Iterator<Lock> it = LOCKS.iterator(); it.hasNext();) {
            if (tick(it.next())) {
                it.remove();
            }
        }
    }

    private static void swung(ServerPlayer p, EntitySusanooBase sus) {
        long now = p.m_9236_().m_46467_();
        LAST_SWING.put(p.m_20148_(), now);
        if (now < READY_AT.getOrDefault(p.m_20148_(), 0L)) {
            return;
        }
        for (ServerPlayer q : p.m_284548_().m_6907_()) {
            Long last = LAST_SWING.get(q.m_20148_());
            if (q != p && q.m_20202_() instanceof EntitySusanooBase other && last != null && now - last <= WINDOW && !busy(q)
                    && !p.m_7307_(q) && sus.m_20270_(other) <= RANGE) {
                Lock l = new Lock(p, sus, q, other);
                LOCKS.add(l);
                READY_AT.put(p.m_20148_(), now + TICKS + AGAIN);
                READY_AT.put(q.m_20148_(), now + TICKS + AGAIN);
                NinjaNet.struggle(p, TICKS);
                NinjaNet.struggle(q, TICKS);
                NinjaCombat.holdPose(sus, "ninjatools:susanoo_slice");
                NinjaCombat.holdPose(other, "ninjatools:susanoo_slice");
                Component msg = Component.m_237113_("SUSANOO CLASH! MASH M1!").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD);
                p.m_5661_(msg, true);
                q.m_5661_(msg, true);
                LOG.info("Susanoo clash: {} vs {}", p.m_7755_().getString(), q.m_7755_().getString());
                return;
            }
        }
    }

    private static void hold(EntitySusanooBase s, Vec3 at, float yaw) {
        s.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
        s.m_20256_(Vec3.f_82478_);
        s.m_146922_(yaw);
        s.m_5616_(yaw);
    }

    private static boolean tick(Lock l) {
        l.age++;
        if (!l.sa.m_6084_() || !l.sb.m_6084_() || !l.a.m_6084_() || !l.b.m_6084_()) {
            return true;
        }
        hold(l.sa, l.posA, l.yaw);
        hold(l.sb, l.posB, l.yaw + 180.0F);
        Vec3 mid = l.posA.m_82549_(l.posB).m_82490_(0.5D);
        double y = mid.f_82480_ + Math.min(l.sa.m_20206_(), l.sb.m_20206_()) * 0.7D;
        Vec3 side = new Vec3(-l.dir.f_82481_, 0.0D, l.dir.f_82479_);
        l.level.m_8767_(MadaraSusanoo.dust(MadaraSusanoo.colour(l.sa), 2.0F), mid.f_82479_, y, mid.f_82481_, 10, 0.4D, 0.8D, 0.4D, 0.0D);
        l.level.m_8767_(MadaraSusanoo.dust(MadaraSusanoo.colour(l.sb), 2.0F), mid.f_82479_, y, mid.f_82481_, 10, 0.4D, 0.8D, 0.4D, 0.0D);
        for (int i = 0; i < 6; i++) {
            double a = l.level.f_46441_.m_188500_() * Math.PI * 2.0D;
            Vec3 ray = side.m_82490_(Math.cos(a)).m_82520_(0.0D, Math.sin(a), 0.0D);
            l.level.m_8767_(ParticleTypes.f_123810_, mid.f_82479_, y, mid.f_82481_, 0, ray.f_82479_, ray.f_82480_, ray.f_82481_, 1.2D);
        }
        if (l.age % 10 == 1) {
            double r = 4.0D + l.age * 0.12D;
            for (int i = 0; i < 40; i++) {
                double a = i * Math.PI / 20.0D;
                l.level.m_8767_(ParticleTypes.f_123796_, mid.f_82479_ + Math.cos(a) * r, mid.f_82480_ + 0.2D, mid.f_82481_ + Math.sin(a) * r, 1, 0.0D, 0.1D, 0.0D, 0.05D);
            }
            l.level.m_6263_(null, mid.f_82479_, y, mid.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 0.6F);
            NinjaNet.shake(l.a, 1.5F);
            NinjaNet.shake(l.b, 1.5F);
        }
        if (l.age % 5 == 0) {
            l.a.m_5661_(JutsuClash.bar(l.mashA, l.mashB), true);
            l.b.m_5661_(JutsuClash.bar(l.mashB, l.mashA), true);
        }
        if (l.age < TICKS) {
            return false;
        }
        boolean aLost = l.mashA <= l.mashB;
        boolean bLost = l.mashB <= l.mashA;
        if (aLost) {
            thrown(l, l.sa, l.dir.m_82490_(-1.0D), l.b);
        }
        if (bLost) {
            thrown(l, l.sb, l.dir, l.a);
        }
        l.level.m_8767_(ParticleTypes.f_123812_, mid.f_82479_, y, mid.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        l.level.m_6263_(null, mid.f_82479_, y, mid.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 4.0F, 0.5F);
        LOG.info("Susanoo clash ended {} to {}", l.mashA, l.mashB);
        return true;
    }

    private static void thrown(Lock l, EntitySusanooBase s, Vec3 away, ServerPlayer by) {
        s.m_20334_(away.f_82479_ * 2.5D, 0.5D, away.f_82481_ * 2.5D);
        s.f_19864_ = true;
        s.f_19802_ = 0;
        s.m_6469_(ItemJutsu.causeJutsuDamage(by, by), PvpMelee.share(s, LOSS_SHARE));
    }
}
