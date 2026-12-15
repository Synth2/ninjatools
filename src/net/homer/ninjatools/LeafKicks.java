package net.homer.ninjatools;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.narutomod.CustomAnimations;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Leaf Tornado (4.255): a travelling spin kick. Anyone the caster touches while spinning is CAUGHT and carried
 * along in front of them, hit every few ticks, then kicked away at the end (wall splat if they hit a wall).
 * Contact is checked every tick, so once it touches someone it cannot whiff. A blocking target bounces you off.
 *
 * Leaf Hurricane (4.255): an airborne spin in place. Two full spins hit everyone around you (all directions)
 * and pull them in so the next spin connects, then a roundhouse sends them flying sideways (wall splat).
 */
final class LeafKicks {
    static final int STOP = -1, TORNADO = 0, HURRICANE = 1, RISE = 2;
    static final int TORNADO_LENGTH = 18, HURRICANE_LENGTH = 14, RISE_LENGTH = 12;
    // Leaf Hurricane (rising) (combo jump + attack): catch window, hits, and the pop at the top.
    private static final int R_FROM = 1, R_TO = 8, R_FINAL = 9;
    private static final double R_CATCH = 2.2D;
    // Tornado timings (ticks from the start).
    private static final int T_FROM = 2, T_TO = 15, T_EVERY = 3, T_FINAL = 16;
    private static final double T_CATCH = 1.3D, T_CARRY = 1.3D;
    // Hurricane timings.
    private static final int H_SPIN1_FROM = 2, H_SPIN1_TO = 4, H_SPIN2_FROM = 6, H_SPIN2_TO = 8, H_FINAL = 11;
    private static final double H_RADIUS = 3.5D, H_FINAL_RADIUS = 3.8D;
    private static final int SPLAT_WATCH = 14;

    private static final Logger LOG = LogManager.getLogger("ninjatools/leaf-kicks");
    private static final Map<ServerPlayer, Cast> CASTS = new HashMap<>();
    private static final List<Watch> WATCHES = new ArrayList<>();

    private static final class Cast {
        final ServerLevel level;
        final int kind;
        final long start;
        final float attack;
        final Set<LivingEntity> caught = new LinkedHashSet<>();
        final Map<LivingEntity, Long> caughtAt = new HashMap<>();
        final Set<LivingEntity> spin1 = new HashSet<>(), spin2 = new HashSet<>();
        Vec3 dir, lastPos;
        int hits, splats;
        Cast(ServerPlayer p, int kind, float attack) {
            level = (ServerLevel) p.m_9236_(); this.kind = kind; this.attack = attack;
            start = level.m_46467_();
            double yaw = Math.toRadians(p.m_146908_());
            dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
            lastPos = p.m_20182_();
        }
    }
    /** A target kicked away at the end: wall splat if it slams into a wall within a short window. */
    private record Watch(ServerPlayer by, LivingEntity target, ServerLevel level, long until, Vec3 dir) {}

    private LeafKicks() {}
    static void init() {
        MinecraftForge.EVENT_BUS.addListener(LeafKicks::tick);
        MinecraftForge.EVENT_BUS.addListener(LeafKicks::stopped);
    }
    static boolean busy(LivingEntity p) { return CASTS.containsKey(p); }
    static int length(int kind) { return kind == TORNADO ? TORNADO_LENGTH : kind == RISE ? RISE_LENGTH : HURRICANE_LENGTH; }
    static String animation(int kind) { return kind == TORNADO ? "ninjatools:leaf_tornado_v2" : "ninjatools:leaf_hurricane_v2"; }
    private static String name(int kind) { return kind == TORNADO ? "tornado" : kind == RISE ? "hurricane-rise" : "hurricane"; }

    /** Whole-body spin in degrees (client render). Tornado spins steadily; Hurricane = 2 spins, wind-up, roundhouse. */
    static float turn(int kind, float age) {
        if (kind == TORNADO) {
            if (age <= T_FROM) return Math.max(0, age) * 45;
            return age <= T_FINAL ? 90 + (age - T_FROM) * 80 : 90 + (T_FINAL - T_FROM) * 80;
        }
        if (kind == RISE) return Math.min(R_FINAL, Math.max(0, age)) * 120;
        if (age <= 8) return Math.max(0, age) * 90;
        if (age <= 10) return 720 + (age - 8) * 20;
        return age <= 12 ? 760 + (age - 10) * 160 : 1080;
    }

    static void start(ServerPlayer p, int kind, float attack) {
        if (busy(p)) return;
        CASTS.put(p, new Cast(p, kind, attack));
        // The Hurricane clip is 12 ticks long; stretch it over the 14-tick move.
        NinjaCombat.animate(p, animation(kind), kind == HURRICANE ? 12F / HURRICANE_LENGTH : 1F);
        if (kind == HURRICANE) p.m_7292_(new MobEffectInstance(MobEffects.f_19591_, HURRICANE_LENGTH + 4, 0));
        NinjaNet.leafKick(p, kind, length(kind));
        NinjaCombat.sound(p, SoundEvents.f_12317_, .7F, kind == TORNADO ? 1.3F : 1.1F);
        LOG.info("start {} caster={} attack={}", name(kind), p.m_19879_(), attack);
    }
    static void cancel(ServerPlayer p) {
        Cast c = CASTS.remove(p);
        if (c != null) finish(p, c, "cancelled");
    }
    private static void stopped(ServerStoppedEvent event) { CASTS.clear(); WATCHES.clear(); }

    private static void finish(ServerPlayer p, Cast c, String reason) {
        NinjaNet.leafKick(p, STOP, 0);
        try {
            CustomAnimations.Playback playback = CustomAnimations.getPlayback(p);
            if (playback != null && playback.move == CustomAnimations.get(animation(c.kind))) CustomAnimations.stopAnimation(p);
        } catch (RuntimeException ignored) { }
        LOG.info("end {} caster={} reason={} caught={} hits={} wallSplats={}",
                name(c.kind), p.m_19879_(), reason, c.caughtAt.size(), c.hits, c.splats);
    }

    private static boolean alive(LivingEntity t, ServerLevel level) {
        return t.m_6084_() && !t.m_213877_() && t.m_9236_() == level;
    }
    private static boolean valid(ServerPlayer p, LivingEntity t) {
        return t != p && !(t instanceof AnimatedClone) && t.m_6084_() && !t.m_7307_(p) && p.m_142582_(t);
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tickWatches();
        for (Iterator<Map.Entry<ServerPlayer, Cast>> it = CASTS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<ServerPlayer, Cast> entry = it.next(); ServerPlayer p = entry.getKey(); Cast c = entry.getValue();
            long age = c.level.m_46467_() - c.start;
            boolean invalid = !p.m_6084_() || p.m_213877_() || p.m_9236_() != c.level || !NinjaCombat.enabled.get()
                    || !NinjaCombat.barehanded(p) || Hitstun.stunned(p) || KO.downed(p);
            if (invalid || age >= length(c.kind)) {
                it.remove(); finish(p, c, invalid ? "interrupted" : "complete"); continue;
            }
            String stop = c.kind == TORNADO ? tornado(p, c, age) : c.kind == RISE ? rise(p, c, age) : hurricane(p, c, age);
            if (stop != null) { it.remove(); finish(p, c, stop); }
        }
    }

    // ---------------------------------------------------------------- Leaf Tornado

    /** Returns a stop reason, or null to keep going. */
    private static String tornado(ServerPlayer p, Cast c, long age) {
        // Travel direction = where the caster actually moved (the client drives the motion), else facing.
        Vec3 pos = p.m_20182_(), moved = new Vec3(pos.f_82479_ - c.lastPos.f_82479_, 0, pos.f_82481_ - c.lastPos.f_82481_);
        if (moved.m_165925_() > .01D) c.dir = moved.m_82541_();
        c.lastPos = pos;

        if (age >= T_FROM && age <= T_TO) {
            for (LivingEntity t : c.level.m_45976_(LivingEntity.class, p.m_20191_().m_82377_(T_CATCH, .8D, T_CATCH))) {
                if (c.caught.contains(t) || c.caughtAt.containsKey(t) || !valid(p, t)) continue;
                Vec3 away = NinjaCombat.flatDir(p, t);
                if (away.m_82526_(c.dir) < -.3D && p.m_20270_(t) > 1.2F) continue; // behind you: not caught
                if (NinjaCombat.blocks(t, p.m_269291_().m_269075_(p))) {
                    hit(p, c, t, .3F, 1F, false);
                    p.m_20256_(new Vec3(-c.dir.f_82479_ * .6D, .35D, -c.dir.f_82481_ * .6D)); p.f_19864_ = true;
                    NinjaCombat.sound(p, SoundEvents.f_12346_, .8F, 1.4F);
                    LOG.info("tornado blocked caster={} target={}", p.m_19879_(), t.m_19879_());
                    releaseAll(p, c, false);
                    return "blocked";
                }
                c.caught.add(t); c.caughtAt.put(t, age);
                NinjaCombat.unfreeze(t);
                hit(p, c, t, .45F, 1F, false);
                LOG.info("tornado caught caster={} target={} age={}", p.m_19879_(), t.m_19879_(), age);
            }
            // Steady hits on everything being carried.
            if ((age - T_FROM) % T_EVERY == 0) {
                for (LivingEntity t : c.caught) if (c.caughtAt.get(t) != age && alive(t, c.level)) hit(p, c, t, .4F, 1F, false);
            }
        }
        if (age == T_FINAL) {
            releaseAll(p, c, true);
            return null;
        }
        // Carry: keep everything caught just in front of the caster, at the caster's height.
        for (Iterator<LivingEntity> it = c.caught.iterator(); it.hasNext(); ) {
            LivingEntity t = it.next();
            if (!alive(t, c.level)) { it.remove(); continue; }
            if (t.f_19862_ && age > T_FROM + 1 && c.caughtAt.get(t) < age - 1) {
                it.remove(); c.splats++;
                NinjaCombat.wallSplat(p, t, c.dir, c.attack);
                LOG.info("tornado wall splat (carried) caster={} target={}", p.m_19879_(), t.m_19879_());
                continue;
            }
            carry(t, pos.m_82549_(c.dir.m_82490_(T_CARRY)), .55D, 1.1D);
        }
        if (p.f_19862_ && age > 2) {
            releaseAll(p, c, true);
            return "wall";
        }
        return null;
    }

    /** End of the Tornado: the final kick sends everything caught flying the way you were going. */
    private static void releaseAll(ServerPlayer p, Cast c, boolean kick) {
        if (kick && !c.caught.isEmpty()) {
            NinjaCombat.sound(p, SoundEvents.f_12317_, 1F, .8F);
            boolean first = true;
            for (LivingEntity t : c.caught) {
                if (!alive(t, c.level)) continue;
                if (!hit(p, c, t, 1.25F, 3F, true)) continue;
                launch(p, c, t, c.dir, 1.0D, .55D, first);
                first = false;
            }
            LOG.info("tornado final caster={} targets={}", p.m_19879_(), c.caught.size());
        }
        c.caught.clear();
    }

    // ---------------------------------------------------------------- Leaf Hurricane (rising)

    /** Combo rising kick: whoever is in front gets kicked up and carried up beside you, then popped higher. */
    private static String rise(ServerPlayer p, Cast c, long age) {
        Vec3 pos = p.m_20182_();
        if (age >= R_FROM && age <= R_TO) {
            for (LivingEntity t : around(p, R_CATCH)) {
                if (c.caughtAt.containsKey(t)) continue;
                if (NinjaCombat.flatDir(p, t).m_82526_(c.dir) < -.2D && p.m_20270_(t) > 1.2F) continue; // behind you
                if (NinjaCombat.blocks(t, p.m_269291_().m_269075_(p))) {
                    c.caughtAt.put(t, age);
                    hit(p, c, t, .3F, 1F, false);
                    continue;
                }
                c.caught.add(t); c.caughtAt.put(t, age);
                NinjaCombat.unfreeze(t);
                hit(p, c, t, .45F, 1.5F, false);
                LOG.info("hurricane-rise caught caster={} target={} age={}", p.m_19879_(), t.m_19879_(), age);
            }
            if (age == 4 || age == 7) {
                for (LivingEntity t : c.caught) if (c.caughtAt.get(t) != age && alive(t, c.level)) hit(p, c, t, .4F, 1F, false);
            }
        }
        if (age == R_FINAL) {
            NinjaCombat.sound(p, SoundEvents.f_12317_, 1F, .9F);
            boolean first = true;
            for (LivingEntity t : c.caught) {
                if (!alive(t, c.level) || !hit(p, c, t, 1.1F, 3F, true)) continue;
                NinjaCombat.unfreeze(t);
                t.m_20256_(new Vec3(c.dir.f_82479_ * .15D, .75D, c.dir.f_82481_ * .15D)); t.f_19864_ = true;
                t.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 40, 0));
                NinjaCombat.assistLaunched(p, t);
                if (first) NinjaCombat.shakeBoth(p, t, .6F);
                first = false;
            }
            LOG.info("hurricane-rise pop caster={} targets={}", p.m_19879_(), c.caught.size());
            c.caught.clear();
            return null;
        }
        // Carry them up just in front of you, a little above your feet, as you rise.
        for (Iterator<LivingEntity> it = c.caught.iterator(); it.hasNext(); ) {
            LivingEntity t = it.next();
            if (!alive(t, c.level)) { it.remove(); continue; }
            carry(t, pos.m_82549_(c.dir.m_82490_(1.2D)).m_82520_(0, .3D, 0), .6D, 1.2D);
        }
        return null;
    }

    // ---------------------------------------------------------------- Leaf Hurricane

    private static String hurricane(ServerPlayer p, Cast c, long age) {
        Set<LivingEntity> spin = age >= H_SPIN1_FROM && age <= H_SPIN1_TO ? c.spin1
                : age >= H_SPIN2_FROM && age <= H_SPIN2_TO ? c.spin2 : null;
        if (spin != null) {
            int landed = 0;
            for (LivingEntity t : around(p, H_RADIUS)) {
                if (spin.contains(t)) continue;
                spin.add(t);
                if (NinjaCombat.blocks(t, p.m_269291_().m_269075_(p))) {
                    hit(p, c, t, .3F, 1F, false);
                    Vec3 away = NinjaCombat.flatDir(p, t);
                    NinjaCombat.unfreeze(t);
                    t.m_20256_(new Vec3(away.f_82479_ * .5D, .1D, away.f_82481_ * .5D)); t.f_19864_ = true;
                    c.caught.remove(t);
                    continue;
                }
                if (!hit(p, c, t, .5F, 1.5F, false)) continue;
                landed++;
                if (c.caught.add(t)) { c.caughtAt.put(t, age); NinjaCombat.unfreeze(t); }
            }
            if (landed > 0) LOG.info("hurricane spin={} caster={} hits={}", spin == c.spin1 ? 1 : 2, p.m_19879_(), landed);
        }
        if (age == H_FINAL) {
            // Roundhouse: everything caught plus anyone else in reach, flung straight out from you.
            Set<LivingEntity> targets = new LinkedHashSet<>(c.caught);
            targets.addAll(around(p, H_FINAL_RADIUS));
            c.caught.clear();
            NinjaCombat.sound(p, SoundEvents.f_12317_, 1F, .8F);
            boolean first = true; int landed = 0;
            for (LivingEntity t : targets) {
                if (!alive(t, c.level)) continue;
                boolean blocked = NinjaCombat.blocks(t, p.m_269291_().m_269075_(p));
                if (!hit(p, c, t, 1.3F, 3.5F, true)) continue;
                landed++;
                Vec3 away = NinjaCombat.flatDir(p, t);
                if (blocked) {
                    NinjaCombat.unfreeze(t);
                    t.m_20256_(new Vec3(away.f_82479_ * .6D, .15D, away.f_82481_ * .6D)); t.f_19864_ = true;
                } else {
                    launch(p, c, t, away, 1.25D, .35D, first);
                    first = false;
                }
            }
            LOG.info("hurricane roundhouse caster={} hits={}", p.m_19879_(), landed);
            return null;
        }
        // Hold: caught targets hang in the air around you, drawn in to arm's reach for the next spin.
        Vec3 pos = p.m_20182_();
        for (Iterator<LivingEntity> it = c.caught.iterator(); it.hasNext(); ) {
            LivingEntity t = it.next();
            if (!alive(t, c.level)) { it.remove(); continue; }
            Vec3 away = NinjaCombat.flatDir(p, t);
            double dist = Math.min(2.0D, Math.hypot(t.m_20185_() - pos.f_82479_, t.m_20189_() - pos.f_82481_));
            carry(t, pos.m_82549_(away.m_82490_(Math.max(1.3D, dist))).m_82520_(0, -.2D, 0), .35D, .6D);
        }
        return null;
    }

    private static List<LivingEntity> around(ServerPlayer p, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity t : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82377_(radius, 1.6D, radius))) {
            if (!valid(p, t)) continue;
            if (!LeafKickContact.hurricaneRange(t.m_20185_() - p.m_20185_(), t.m_20189_() - p.m_20189_(),
                    p.m_20191_().f_82289_, p.m_20191_().f_82292_, t.m_20191_().f_82289_, t.m_20191_().f_82292_, radius)) continue;
            out.add(t);
        }
        return out;
    }

    // ---------------------------------------------------------------- shared

    /** Moves the target toward a point by velocity (no teleport), so it follows smoothly on every client. */
    private static void carry(LivingEntity t, Vec3 dest, double pull, double max) {
        Vec3 v = dest.m_82546_(t.m_20182_()).m_82490_(pull);
        if (v.m_82553_() > max) v = v.m_82541_().m_82490_(max);
        t.m_20256_(v); t.f_19864_ = true; t.f_19789_ = 0;
    }

    private static boolean hit(ServerPlayer p, Cast c, LivingEntity t, float scale, float min, boolean heavy) {
        t.f_19802_ = 0;
        boolean hurt, prior = PvpMelee.rapid;
        try { PvpMelee.rapid = true; hurt = t.m_6469_(p.m_269291_().m_269075_(p), Math.max(min, c.attack * scale)); }
        finally { PvpMelee.rapid = prior; }
        if (!hurt) return false;
        c.hits++;
        HitSounds.combo(t, heavy ? 3 : 1);
        NinjaCombat.hitFx(c.level, heavy ? ClashClient.HIT_HEAVY : ClashClient.HIT_LIGHT,
                t.m_20182_().m_82520_(0, t.m_20206_() * .55, 0), heavy ? c.dir : NinjaCombat.flatDir(p, t));
        return true;
    }

    private static void launch(ServerPlayer p, Cast c, LivingEntity t, Vec3 dir, double push, double lift, boolean shake) {
        NinjaCombat.unfreeze(t);
        t.m_20256_(new Vec3(dir.f_82479_ * push, lift, dir.f_82481_ * push)); t.f_19864_ = true;
        t.m_7292_(new MobEffectInstance(MobEffects.f_19591_, 30, 0));
        NinjaCombat.assistLaunched(p, t);
        if (shake) NinjaCombat.shakeBoth(p, t, .7F);
        WATCHES.add(new Watch(p, t, c.level, c.level.m_46467_() + SPLAT_WATCH, dir));
    }

    private static void tickWatches() {
        for (Iterator<Watch> it = WATCHES.iterator(); it.hasNext(); ) {
            Watch w = it.next();
            if (!alive(w.target(), w.level()) || !w.by().m_6084_() || w.level().m_46467_() > w.until()) { it.remove(); continue; }
            if (w.target().f_19862_) {
                it.remove();
                NinjaCombat.wallSplat(w.by(), w.target(), w.dir(), (float) NinjaCombat.moveAttack(w.by()));
                LOG.info("wall splat (kicked) caster={} target={}", w.by().m_19879_(), w.target().m_19879_());
            }
        }
    }
}
