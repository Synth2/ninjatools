package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemShuriken;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

/**
 * Shuriken clash, Sasuke vs Itachi: two people who throw shuriken at each other within WINDOW ticks start running round
 * each other on the ground, throwing without stopping, and every shuriken meets another between them in a burst of
 * sparks and drops to the ground. Mash M1 (JutsuClash.onMash sends it here) to throw faster; the winner's last shuriken
 * gets through. A sparring dummy answers your throw half the time, so it can be practised alone.
 * Logged as "[ninjatools/shurikenclash]".
 *
 * SRG names: m_19749_ getOwner, m_6686_ shoot, m_6034_ setPos, m_146870_ discard, m_20334_ setDeltaMovement,
 * m_6021_ teleportTo, m_20154_ getLookAngle, m_20275_ distanceToSqr, f_36705_ pickup, f_19864_ hurtMarked.
 */
final class ShurikenClash {
    private static final Logger LOG = LogManager.getLogger("ninjatools/shurikenclash");
    private static final long WINDOW = 10L;
    private static final double RANGE = 30.0D;
    private static final double FACING = 0.7D;
    private static final double DUMMY_CHANCE = 0.5D;
    private static final int TICKS = 50;
    private static final int THROW_EVERY = 2;
    private static final double RUN_SPEED = 0.32D;
    private static final double MEET = 1.6D;
    private static final float SHOT_SPEED = 2.4F;
    private static final float WIN_DAMAGE = 60.0F;
    private static final int FALLEN_LIFE = 100;
    private static final ParticleOptions SPARK = new DustParticleOptions(new Vector3f(1.0F, 0.9F, 0.2F), 1.4F);

    private static final Map<ServerPlayer, Long> LAST_THROW = new WeakHashMap<>();
    private static final List<Duel> DUELS = new ArrayList<>();
    private static boolean firing;

    private ShurikenClash() {
    }

    private record Fallen(AbstractArrow e, int until) {
    }

    private static final class Duel {
        final ServerLevel level;
        final ServerPlayer a;
        final LivingEntity b;
        final Vec3 mid;
        final List<AbstractArrow> flying = new ArrayList<>();
        final List<Fallen> fallen = new ArrayList<>();
        int age;
        int mashA;
        int mashB;
        long lastA;
        long lastB;

        Duel(ServerPlayer a, LivingEntity b) {
            this.level = a.m_284548_();
            this.a = a;
            this.b = b;
            this.mid = a.m_20182_().m_82549_(b.m_20182_()).m_82490_(0.5D);
        }
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ShurikenClash::onJoin);
        MinecraftForge.EVENT_BUS.addListener(ShurikenClash::onServerTick);
    }

    private static boolean busy(Entity e) {
        for (Duel d : DUELS) {
            if (d.a == e || d.b == e) {
                return true;
            }
        }
        return JutsuClash.busy(e);
    }

    private static boolean facing(LivingEntity from, LivingEntity to, double min) {
        Vec3 look = from.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        Vec3 dir = to.m_20182_().m_82546_(from.m_20182_());
        dir = new Vec3(dir.f_82479_, 0.0D, dir.f_82481_);
        return flat.m_82556_() > 1.0E-4D && dir.m_82556_() > 1.0E-4D && flat.m_82541_().m_82526_(dir.m_82541_()) >= min;
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (firing || event.getLevel().m_5776_() || !(event.getEntity() instanceof ItemShuriken.EntityArrowCustom arrow)
                || !(arrow.m_19749_() instanceof ServerPlayer p) || busy(p)) {
            return;
        }
        long now = p.m_9236_().m_46467_();
        LAST_THROW.put(p, now);
        AABB box = p.m_20191_().m_82400_(RANGE);
        for (ServerPlayer q : p.m_9236_().m_45976_(ServerPlayer.class, box)) {
            Long last = LAST_THROW.get(q);
            if (q != p && last != null && now - last <= WINDOW && !busy(q) && facing(p, q, FACING) && facing(q, p, FACING)) {
                start(p, q);
                return;
            }
        }
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, box)) {
            if (Sparring.isDummy(e) && e.m_6084_() && !busy(e) && facing(p, e, FACING)) {
                if (p.m_217043_().m_188500_() < DUMMY_CHANCE) {
                    start(p, e);
                }
                return;
            }
        }
    }

    private static void start(ServerPlayer a, LivingEntity b) {
        DUELS.add(new Duel(a, b));
        NinjaNet.struggle(a, TICKS);
        Component msg = Component.m_237113_("SHURIKEN CLASH! MASH M1!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        a.m_5661_(msg, true);
        if (b instanceof ServerPlayer pb) {
            NinjaNet.struggle(pb, TICKS);
            pb.m_5661_(msg, true);
        }
        LOG.info("shuriken clash: {} vs {}", a.m_7755_().getString(), b.m_7755_().getString());
    }

    /** True if this M1 belongs to a shuriken clash. */
    static boolean onMash(ServerPlayer player) {
        long now = player.m_9236_().m_46467_();
        for (Duel d : DUELS) {
            if (d.a == player) {
                if (now != d.lastA) {
                    d.lastA = now;
                    d.mashA++;
                }
                return true;
            }
            if (d.b == player) {
                if (now != d.lastB) {
                    d.lastB = now;
                    d.mashB++;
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
        for (Iterator<Duel> it = DUELS.iterator(); it.hasNext();) {
            Duel d = it.next();
            if (tick(d)) {
                it.remove();
            }
        }
    }

    private static boolean tick(Duel d) {
        d.age++;
        if (d.age <= TICKS && (!d.a.m_6084_() || !d.b.m_6084_())) {
            // Someone fell: no winner, the shuriken left are just cleared up.
            d.age = TICKS + 1;
        }
        if (d.age <= TICKS) {
            run(d.a, d);
            run(d.b, d);
            if (d.b instanceof net.minecraft.world.entity.Mob && d.age % 6 == 0) {
                d.mashB++;
            }
            if (d.age % THROW_EVERY == 0) {
                fire(d, d.a, d.mashA);
                fire(d, d.b, d.mashB);
            }
            if (d.age % 5 == 0) {
                d.a.m_5661_(JutsuClash.bar(d.mashA, d.mashB), true);
                if (d.b instanceof ServerPlayer pb) {
                    pb.m_5661_(JutsuClash.bar(d.mashB, d.mashA), true);
                }
            }
        }
        collide(d);
        if (d.age == TICKS) {
            finish(d);
        }
        if (d.age > TICKS) {
            for (AbstractArrow s : d.flying) {
                d.fallen.add(new Fallen(s, d.age + FALLEN_LIFE));
            }
            d.flying.clear();
        }
        d.fallen.removeIf(f -> {
            if (d.age >= f.until()) {
                f.e().m_146870_();
                return true;
            }
            return false;
        });
        return d.age > TICKS && d.flying.isEmpty() && d.fallen.isEmpty();
    }

    /** Running round the middle, side on, keeping the distance. */
    private static void run(LivingEntity e, Duel d) {
        Vec3 from = e.m_20182_().m_82546_(d.mid);
        Vec3 flat = new Vec3(from.f_82479_, 0.0D, from.f_82481_);
        if (flat.m_82556_() < 1.0E-4D) {
            return;
        }
        Vec3 out = flat.m_82541_();
        Vec3 side = new Vec3(-out.f_82481_, 0.0D, out.f_82479_).m_82490_(RUN_SPEED);
        if (e instanceof ServerPlayer) {
            e.m_20334_(side.f_82479_, e.m_20184_().f_82480_, side.f_82481_);
            e.f_19864_ = true;
        } else {
            e.m_6021_(e.m_20185_() + side.f_82479_, e.m_20186_(), e.m_20189_() + side.f_82481_);
        }
    }

    private static void fire(Duel d, LivingEntity from, int mashes) {
        int count = 1 + Math.min(2, mashes / 6);
        Vec3 hand = from.m_146892_().m_82520_(0.0D, -0.4D, 0.0D);
        firing = true;
        for (int i = 0; i < count; i++) {
            Vec3 aim = d.mid.m_82520_(d.level.f_46441_.m_188500_() * 2.0D - 1.0D, 0.9D + d.level.f_46441_.m_188500_(),
                    d.level.f_46441_.m_188500_() * 2.0D - 1.0D).m_82546_(hand).m_82541_();
            ItemShuriken.EntityArrowCustom s = new ItemShuriken.EntityArrowCustom(d.level, from);
            s.m_6034_(hand.f_82479_, hand.f_82480_, hand.f_82481_);
            s.m_6686_(aim.f_82479_, aim.f_82480_, aim.f_82481_, SHOT_SPEED, 0.0F);
            s.f_36705_ = AbstractArrow.Pickup.DISALLOWED;
            d.level.m_7967_(s);
            d.flying.add(s);
        }
        firing = false;
    }

    /** At the middle they strike each other: sparks, a clink, and they drop. */
    private static void collide(Duel d) {
        boolean rang = false;
        for (Iterator<AbstractArrow> it = d.flying.iterator(); it.hasNext();) {
            AbstractArrow s = it.next();
            if (!s.m_6084_()) {
                it.remove();
                continue;
            }
            double dx = s.m_20185_() - d.mid.f_82479_;
            double dz = s.m_20189_() - d.mid.f_82481_;
            if (dx * dx + dz * dz > MEET * MEET) {
                continue;
            }
            it.remove();
            d.level.m_8767_(SPARK, s.m_20185_(), s.m_20186_(), s.m_20189_(), 4, 0.15D, 0.15D, 0.15D, 0.0D);
            d.level.m_8767_(ParticleTypes.f_123797_, s.m_20185_(), s.m_20186_(), s.m_20189_(), 3, 0.1D, 0.1D, 0.1D, 0.4D);
            double a = d.level.f_46441_.m_188500_() * Math.PI * 2.0D;
            s.m_20334_(Math.cos(a) * 0.3D, 0.15D, Math.sin(a) * 0.3D);
            d.fallen.add(new Fallen(s, d.age + FALLEN_LIFE));
            rang = true;
        }
        if (rang && d.age % 3 == 0) {
            d.level.m_6263_(null, d.mid.f_82479_, d.mid.f_82480_ + 1.0D, d.mid.f_82481_, SoundEvents.f_11668_, SoundSource.PLAYERS, 0.25F, 1.9F);
        }
    }

    private static void finish(Duel d) {
        if (d.mashA == d.mashB) {
            return;
        }
        LivingEntity winner = d.mashA > d.mashB ? d.a : d.b;
        LivingEntity loser = winner == d.a ? d.b : d.a;
        loser.f_19802_ = 0;
        loser.m_6469_(ItemJutsu.causeJutsuDamage(winner, winner), PvpMelee.jutsuShare(loser, WIN_DAMAGE));
        d.level.m_8767_(SPARK, loser.m_20185_(), loser.m_20188_(), loser.m_20189_(), 20, 0.3D, 0.4D, 0.3D, 0.0D);
        if (winner instanceof ServerPlayer p) {
            p.m_5661_(Component.m_237113_("YOU WIN THE CLASH!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        }
        LOG.info("shuriken clash won by {} ({} to {})", winner.m_7755_().getString(), d.mashA, d.mashB);
    }
}
