package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import net.narutomod.entity.EntityScalableProjectile;
import net.narutomod.entity.EntityTailBeastBall;
import net.narutomod.entity.EntityTruthSeekerBall;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Bomb clash: two big balls from different casters meeting in mid-air (a Tailed Beast Bomb, or a big Truth-Seeking Ball
 * like Kaguya's Expansive one) lock together and grind. Both casters mash M1 (the client's struggle mode, as in
 * JutsuClash; a mob caster mashes on its own), and the meeting point is pushed toward whoever is losing. At the end the
 * winner's ball breaks through and flies on at the loser; a close result blows both up in the middle.
 *
 * SRG names: m_142646_ getEntities, m_142273_ getAll, m_6084_ isAlive, m_20191_ getBoundingBox, m_82400_ inflate,
 * m_82381_ intersects, m_19749_ getOwner, m_6034_ setPos, m_20182_ position, m_146870_ discard, m_146892_ getEyePosition,
 * m_8767_ sendParticles, m_46467_ getGameTime, m_254849_ explode, m_5661_ displayClientMessage, m_237113_ literal,
 * m_130944_ withStyle.
 */
final class BombClash {
    private static final int CLASH_TICKS = 80;
    /** Mashes ahead (of all the mashing) to push the meeting point all the way to the loser's side. */
    private static final double PUSH_DISTANCE = 5.0D;
    private static final double TIE = 0.15D;
    private static final float MIN_TSB_SCALE = 2.0F;
    private static final float RELEASE_SPEED = 1.5F;
    private static final int MOB_MASH_EVERY = 4;

    private static final class Clash {
        final EntityScalableProjectile.Base a;
        final EntityScalableProjectile.Base b;
        final Entity ownerA;
        final Entity ownerB;
        final Vec3 center;
        final Vec3 axis;
        final long start;
        int mashA;
        int mashB;
        long lastMashA = -1L;
        long lastMashB = -1L;

        Clash(EntityScalableProjectile.Base a, EntityScalableProjectile.Base b, long start) {
            this.a = a;
            this.b = b;
            this.ownerA = owner(a);
            this.ownerB = owner(b);
            this.center = a.m_20182_().m_82549_(b.m_20182_()).m_82490_(0.5D);
            Vec3 ab = b.m_20182_().m_82546_(a.m_20182_());
            this.axis = ab.m_82553_() < 1.0E-3D ? new Vec3(1.0D, 0.0D, 0.0D) : ab.m_82541_();
            this.start = start;
        }

        /** How far toward b (positive) or a (negative) the meeting point is pushed, -1 to 1. */
        double push() {
            int total = mashA + mashB;
            return total == 0 ? 0.0D : (double) (mashA - mashB) / total;
        }
    }

    private static final List<Clash> CLASHES = new ArrayList<>();

    private BombClash() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(BombClash::onLevelTick);
    }

    /** A Tailed Beast Bomb, or a big (Kaguya-sized) Truth-Seeking Ball, in flight. */
    private static boolean bomb(Entity e) {
        if (e instanceof EntityTailBeastBall t) {
            return t.isLaunched() && !t.isBuildingUp();
        }
        return e instanceof EntityTruthSeekerBall.EC t && t.isLaunched() && t.getEntityScale() >= MIN_TSB_SCALE;
    }

    private static Entity owner(EntityScalableProjectile.Base p) {
        return p.shootingEntity != null ? p.shootingEntity : p.m_19749_();
    }

    private static boolean inClash(Entity e) {
        for (Clash c : CLASHES) {
            if (c.a == e || c.b == e) {
                return true;
            }
        }
        return false;
    }

    private static Clash clashOf(ServerPlayer p) {
        for (Clash c : CLASHES) {
            if (c.ownerA == p || c.ownerB == p) {
                return c;
            }
        }
        return null;
    }

    /** M1 from a caster in a bomb clash (JutsuClash.onMash passes on the ones that aren't its own). */
    static void onMash(ServerPlayer player) {
        if (GiantTsb.onMash(player)) {
            return;   // mashing against Kaguya's giant ball
        }
        Clash c = clashOf(player);
        if (c == null) {
            // Not a bomb clash: maybe a kick clash.
            NinjaCombat.kickMash(player);
            return;
        }
        long now = player.m_9236_().m_46467_();
        if (player == c.ownerA && now != c.lastMashA) {
            c.lastMashA = now;
            c.mashA++;
        } else if (player == c.ownerB && now != c.lastMashB) {
            c.lastMashB = now;
            c.mashB++;
        }
    }

    private static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.level instanceof ServerLevel level)
                || !NinjaCombat.enabled.get()) {
            return;
        }
        List<EntityScalableProjectile.Base> bombs = new ArrayList<>();
        for (Entity e : level.m_142646_().m_142273_()) {
            if (e.m_6084_() && bomb(e) && !inClash(e)) {
                bombs.add((EntityScalableProjectile.Base) e);
            }
        }
        for (int i = 0; i < bombs.size(); i++) {
            for (int j = i + 1; j < bombs.size(); j++) {
                EntityScalableProjectile.Base a = bombs.get(i);
                EntityScalableProjectile.Base b = bombs.get(j);
                // Caught a tick early (widened by both speeds), before ShinobiCraft's own hit check can blow them up on contact.
                double reach = 1.0D + a.m_20184_().m_82553_() + b.m_20184_().m_82553_();
                if (!inClash(a) && !inClash(b) && owner(a) != owner(b) && a.m_20191_().m_82400_(reach).m_82381_(b.m_20191_())) {
                    begin(level, new Clash(a, b, level.m_46467_()));
                }
            }
        }
        Iterator<Clash> it = CLASHES.iterator();
        while (it.hasNext()) {
            Clash c = it.next();
            if (c.a.m_9236_() == level && tick(level, c)) {
                it.remove();
            }
        }
    }

    private static void begin(ServerLevel level, Clash c) {
        CLASHES.add(c);
        for (Entity o : new Entity[] {c.ownerA, c.ownerB}) {
            if (o instanceof ServerPlayer p) {
                NinjaNet.struggle(p, CLASH_TICKS);
                p.m_5661_(Component.m_237113_("BOMB CLASH! MASH M1!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
            }
        }
        level.m_8767_(ParticleTypes.f_123747_, c.center.f_82479_, c.center.f_82480_, c.center.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        NinjaCombat.scSound(c.a, "bijudama", SoundEvents.f_11913_, 3.0F, 0.8F);
    }

    /** One tick of a clash: hold both balls against each other at the pushed meeting point; true when it's over. */
    private static boolean tick(ServerLevel level, Clash c) {
        boolean aAlive = c.a.m_6084_();
        boolean bAlive = c.b.m_6084_();
        if (!aAlive || !bAlive) {
            // One of them went away on its own: the other flies on.
            release(aAlive ? c.a : bAlive ? c.b : null, aAlive ? c.ownerB : c.ownerA);
            endStruggle(c);
            return true;
        }
        long t = level.m_46467_() - c.start;
        // Mobs mash on their own.
        if (!(c.ownerA instanceof ServerPlayer) && t % MOB_MASH_EVERY == 0) {
            c.mashA++;
        }
        if (!(c.ownerB instanceof ServerPlayer) && t % MOB_MASH_EVERY == 0) {
            c.mashB++;
        }
        Vec3 mid = c.center.m_82549_(c.axis.m_82490_(c.push() * PUSH_DISTANCE));
        double ra = c.a.m_20191_().m_82309_() * 0.5D;
        double rb = c.b.m_20191_().m_82309_() * 0.5D;
        hold(c.a, mid.m_82546_(c.axis.m_82490_(ra)));
        hold(c.b, mid.m_82549_(c.axis.m_82490_(rb)));
        level.m_8767_(ParticleTypes.f_175830_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 20, 0.6D, 0.6D, 0.6D, 0.6D);
        if (t % 5 == 0) {
            level.m_8767_(ParticleTypes.f_123813_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 2, 0.8D, 0.8D, 0.8D, 0.0D);
            NinjaCombat.scSound(c.a, "blast_charge", SoundEvents.f_11913_, 2.0F, 1.0F);
        }
        if (t % 2 == 0) {
            for (Entity o : new Entity[] {c.ownerA, c.ownerB}) {
                if (o instanceof ServerPlayer p) {
                    boolean isA = o == c.ownerA;
                    p.m_5661_(JutsuClash.bar(isA ? c.mashA : c.mashB, isA ? c.mashB : c.mashA), true);
                    NinjaNet.shake(p, 0.6F);
                }
            }
        }
        if (t < CLASH_TICKS) {
            return false;
        }
        endStruggle(c);
        double push = c.push();
        if (Math.abs(push) < TIE) {
            // Too close to call: both blow up where they meet.
            c.a.m_146870_();
            c.b.m_146870_();
            level.m_254849_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, 6.0F, Level.ExplosionInteraction.NONE);
            level.m_8767_(ParticleTypes.f_123812_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 4, 1.5D, 1.5D, 1.5D, 0.0D);
            tell(c, Component.m_237113_("BOTH BOMBS BLOW UP!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD));
            return true;
        }
        boolean aWins = push > 0.0D;
        EntityScalableProjectile.Base loserBall = aWins ? c.b : c.a;
        level.m_8767_(ParticleTypes.f_123812_, loserBall.m_20185_(), loserBall.m_20186_(), loserBall.m_20189_(), 2, 1.0D, 1.0D, 1.0D, 0.0D);
        loserBall.m_146870_();
        release(aWins ? c.a : c.b, aWins ? c.ownerB : c.ownerA);
        Entity winner = aWins ? c.ownerA : c.ownerB;
        Entity loser = aWins ? c.ownerB : c.ownerA;
        if (winner instanceof ServerPlayer p) {
            p.m_5661_(Component.m_237113_("YOUR BOMB BREAKS THROUGH!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        }
        if (loser instanceof ServerPlayer p) {
            p.m_5661_(Component.m_237113_("OVERPOWERED!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
        return true;
    }

    private static void hold(EntityScalableProjectile.Base ball, Vec3 at) {
        ball.haltMotion();
        ball.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
    }

    /** Send the surviving ball on at the other caster. */
    private static void release(EntityScalableProjectile.Base ball, Entity at) {
        if (ball == null || at == null || !at.m_6084_()) {
            return;
        }
        Vec3 to = at.m_146892_().m_82546_(ball.m_20182_());
        ball.shootPrecise(to.f_82479_, to.f_82480_, to.f_82481_, RELEASE_SPEED);
    }

    private static void endStruggle(Clash c) {
        for (Entity o : new Entity[] {c.ownerA, c.ownerB}) {
            if (o instanceof ServerPlayer p) {
                NinjaNet.struggle(p, 0);
            }
        }
    }

    private static void tell(Clash c, Component msg) {
        for (Entity o : new Entity[] {c.ownerA, c.ownerB}) {
            if (o instanceof ServerPlayer p) {
                p.m_5661_(msg, true);
            }
        }
    }
}
