package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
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
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityChidori;
import net.narutomod.entity.EntityRasengan;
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
 * Team Ultimate, Rasengan x Chidori: one teammate with a Rasengan out, the other with a Chidori, both at full meter,
 * the enemy between them (on opposite sides of it, BETWEEN apart at least, both within REACH of it). Picked in the
 * Ultimates menu; one presses Super on the enemy, the other has WINDOW ticks to press Super too. The enemy is pinned
 * where it stands and you both rush in from where you are (RUSH blocks a tick, at most RUSH_MAX ticks) and strike it
 * at once from both sides. The two jutsus fuse in it for FUSE ticks: a dome growing around it, the Rasengan's half
 * blue chakra and the Chidori's half lightning, grinding (FUSE_SHARE of its max health in pulses), then it blows up:
 * a crater (EventSphericalExplosion, CRATER), the enemy blasted sky high, BLAST_SHARE more. Both jutsus are spent.
 *
 * The Rasengan is swapped for an UltRasengan (touching does nothing, and full size at once) so ShinobiCraft's own
 * contact hit can't fling the enemy out mid-rush; nothing else from the two of you hurts the enemy during the move but
 * the move's own hits (onAttacked), the pinned enemy can't hit you, and your own blast doesn't hurt you. Rasengan
 * thrusts and Chidori strikes (RasenganAssist, ChidoriAssist) stay off while it lasts.
 *
 * On a sparring dummy (and only on one) you can do it solo with either jutsu, to try it out: the other half fuses in
 * from the far side on its own. Logged as "[ninjatools/rasenchidori]".
 *
 * SRG names: m_7307_ isAlliedTo, m_20270_ distanceTo, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_
 * resetFallDistance, m_20242_ setNoGravity, m_9774_ teleport, m_146870_ discard, m_7967_ addFreshEntity, m_6469_ hurt,
 * f_19802_ invulnerableTime, m_255391_ explode, m_45547_ clip, m_8767_ sendParticles, m_6263_ playSound, f_175830_
 * ELECTRIC_SPARK, m_7639_ getEntity, m_7640_ getDirectEntity, m_45933_ getEntities.
 */
final class RasenganChidori {
    private static final double PARTNER_RANGE = 40.0D;
    private static final double REACH = 18.0D;
    /** The two of you must be at least this far apart around them (cosine: -0.5 is 120 degrees). */
    private static final double BETWEEN = -0.5D;
    private static final long WINDOW = 40L;
    private static final double SIDE = 1.1D;
    /** You're turned to face them at the start if you look more than about 10 degrees off, and on the strike if more than 45. */
    private static final double FACING_START = 0.985D;
    private static final double FACING_STRIKE = 0.7D;
    private static final double RUSH = 1.6D;
    private static final int RUSH_MAX = 16;
    private static final int FUSE = 40;
    private static final int PULSE = 5;
    private static final float FUSE_SHARE = 0.35F;
    private static final float BLAST_SHARE = 0.35F;
    private static final double DOME_START = 1.2D;
    private static final double DOME_END = 7.0D;
    private static final int CRATER = 16;
    private static final float BLAST_POWER = 8.0F;
    private static final long SAFE_AFTER = 30L;
    private static final String RASENGAN_RUN = "ninjatools:rasengan_run";
    private static final String CHIDORI_RUN = "ninjatools:chidori_run";
    /** Held while they fuse: lunging in, the striking arm straight out into them. */
    private static final String PUSH = "ninjatools:seal_palm_right";
    private static final ParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.35F, 0.65F, 1.0F), 1.6F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/rasenchidori");
    private static final Random RAND = new Random();

    private record Request(ServerPlayer from, ServerPlayer partner, LivingEntity target, long until) {
    }

    private static final class Combo {
        final ServerPlayer rasengan;
        final ServerPlayer chidori;
        final LivingEntity target;
        final Vec3 pin;
        /** Which way each one comes from (flat, from the target out to them). */
        final Vec3 rasenganSide;
        final Vec3 chidoriSide;
        UltRasengan ball;
        EntityChidori.EC lightning;
        boolean fusing;
        int t;
        boolean rasenganIn;
        boolean chidoriIn;

        Combo(ServerPlayer rasengan, ServerPlayer chidori, LivingEntity target) {
            this.rasengan = rasengan;
            this.chidori = chidori;
            this.target = target;
            pin = target.m_20182_();
            ServerPlayer any = rasengan != null ? rasengan : chidori;
            Vec3 anySide = NinjaCombat.flatDir(target, any);
            rasenganSide = rasengan != null ? NinjaCombat.flatDir(target, rasengan) : anySide.m_82490_(-1.0D);
            chidoriSide = chidori != null ? NinjaCombat.flatDir(target, chidori) : anySide.m_82490_(-1.0D);
        }

        ServerPlayer any() {
            return rasengan != null ? rasengan : chidori;
        }

        boolean has(Entity e) {
            return e != null && (e == rasengan || e == chidori);
        }
    }

    private static final List<Request> REQUESTS = new ArrayList<>();
    private static final List<Combo> COMBOS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();
    /** Set while the move itself is hurting the enemy, so onAttacked lets it through. */
    private static boolean dealing;

    private RasenganChidori() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(RasenganChidori::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, RasenganChidori::onAttacked);
    }

    static boolean busy(LivingEntity e) {
        for (Combo c : COMBOS) {
            if (c.has(e) || c.target == e) {
                return true;
            }
        }
        return false;
    }

    /** For the Ultimates menu: someone on your team is online (or a sparring dummy is near, to try it on). */
    static boolean available(ServerPlayer p) {
        if (dummyNear(p)) {
            return true;
        }
        for (ServerPlayer o : p.m_9236_().m_7654_().m_6846_().m_11314_()) {
            if (o != p && p.m_7307_(o)) {
                return true;
            }
        }
        return false;
    }

    /** A sparring dummy to try it on, solo. */
    static boolean dummyNear(ServerPlayer p) {
        return !p.m_9236_().m_6443_(LivingEntity.class, p.m_20191_().m_82400_(48.0D), Sparring::isDummy).isEmpty();
    }

    private static long now(Entity e) {
        return e.m_9236_().m_46467_();
    }

    private static boolean hasRasengan(ServerPlayer p) {
        return RasenganAssist.held(p) != null;
    }

    private static boolean hasChidori(ServerPlayer p) {
        return ChidoriAssist.held(p) != null;
    }

    /** Opposite sides of the target, both close enough. */
    private static boolean between(LivingEntity target, ServerPlayer a, ServerPlayer b) {
        if (target.m_20270_(a) > REACH || target.m_20270_(b) > REACH) {
            return false;
        }
        Vec3 da = NinjaCombat.flatDir(target, a);
        Vec3 db = NinjaCombat.flatDir(target, b);
        return da.m_82526_(db) <= BETWEEN;
    }

    private static void tell(ServerPlayer p, String text, ChatFormatting color) {
        if (p != null) {
            p.m_5661_(Component.m_237113_(text).m_130940_(color), true);
        }
    }

    /** The teammate with the other jutsu out and a full meter, if any (nearest first doesn't matter: there's one). */
    private static ServerPlayer partner(ServerPlayer p, boolean iRasengan) {
        for (ServerPlayer o : p.m_9236_().m_7654_().m_6846_().m_11314_()) {
            if (o == p || !o.m_6084_() || o.m_5833_() || o.m_9236_() != p.m_9236_() || !p.m_7307_(o)
                    || p.m_20270_(o) > PARTNER_RANGE || NinjaCombat.meter(o) < 100.0F || busy(o)) {
                continue;
            }
            if (iRasengan ? hasChidori(o) : hasRasengan(o)) {
                return o;
            }
        }
        return null;
    }

    /** Super at full meter on a target, with Rasengan x Chidori picked. Pressed again while waiting, it's called off. */
    static void request(ServerPlayer p, LivingEntity target) {
        boolean r = hasRasengan(p);
        boolean c = hasChidori(p);
        if (!r && !c) {
            tell(p, "Rasengan x Chidori: get your Rasengan or Chidori out first", ChatFormatting.GRAY);
            return;
        }
        if (busy(target)) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (q.from() == p) {
                it.remove();
                tell(q.partner(), "Rasengan x Chidori called off", ChatFormatting.GRAY);
                tell(p, "Rasengan x Chidori called off", ChatFormatting.GRAY);
                return;
            }
        }
        ServerPlayer partner = partner(p, r);
        if (partner == null) {
            if (Sparring.isDummy(target)) {
                NinjaCombat.spendMeter(p);
                start(r ? p : null, r ? null : p, target);
            } else {
                tell(p, "Rasengan x Chidori: a teammate needs the " + (r ? "Chidori" : "Rasengan") + " out and a full meter",
                        ChatFormatting.GRAY);
            }
            return;
        }
        if (!between(target, p, partner)) {
            String hint = "Rasengan x Chidori: get them between you (opposite sides)";
            tell(p, hint, ChatFormatting.YELLOW);
            tell(partner, hint, ChatFormatting.YELLOW);
            return;
        }
        REQUESTS.add(new Request(p, partner, target, now(p) + WINDOW));
        partner.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, (int) WINDOW, 5));
        partner.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("press Super with " + p.m_7755_().getString() + "!")
                .m_130940_(ChatFormatting.YELLOW)));
        partner.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("RASENGAN x CHIDORI")
                .m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD)));
        tell(p, "Rasengan x Chidori: waiting for " + partner.m_7755_().getString() + "... (Super again: call it off)", ChatFormatting.AQUA);
        LOG.info("Rasengan x Chidori: {} calls {} on {}", p.m_7755_().getString(), partner.m_7755_().getString(), target);
    }

    /** Super at full meter, whatever your pick: answers a teammate's call (true) and it starts. */
    static boolean answer(ServerPlayer p) {
        if (NinjaCombat.meter(p) < 100.0F) {
            return false;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (q.partner() != p) {
                continue;
            }
            it.remove();
            ServerPlayer from = q.from();
            LivingEntity target = q.target();
            if (now(p) > q.until() || !from.m_6084_() || !target.m_6084_() || target.m_213877_() || busy(target)
                    || NinjaCombat.meter(from) < 100.0F || target.m_9236_() != p.m_9236_()) {
                return false;
            }
            boolean fromRasengan = hasRasengan(from) && hasChidori(p);
            if (!fromRasengan && !(hasChidori(from) && hasRasengan(p))) {
                tell(p, "Rasengan x Chidori: one Rasengan and one Chidori", ChatFormatting.GRAY);
                return true;
            }
            if (!between(target, from, p)) {
                String hint = "Rasengan x Chidori: get them between you (opposite sides)";
                tell(p, hint, ChatFormatting.YELLOW);
                tell(from, hint, ChatFormatting.YELLOW);
                return true;
            }
            NinjaCombat.spendMeter(from);
            NinjaCombat.spendMeter(p);
            start(fromRasengan ? from : p, fromRasengan ? p : from, target);
            return true;
        }
        return false;
    }

    private static void start(ServerPlayer rasengan, ServerPlayer chidori, LivingEntity target) {
        Combo c = new Combo(rasengan, chidori, target);
        COMBOS.add(c);
        ServerLevel level = (ServerLevel) target.m_9236_();
        if (rasengan != null) {
            // Their own Rasengan would hit and fling them on contact: a harmless one, already formed, takes its place.
            EntityRasengan.EC real = RasenganAssist.held(rasengan);
            float scale = real != null ? Math.max(1.0F, real.getEntityScale()) : 1.0F;
            if (real != null) {
                real.m_146870_();
            }
            c.ball = new UltRasengan(rasengan, scale).grown();
            level.m_7967_(c.ball);
            NinjaCombat.holdPose(rasengan, RASENGAN_RUN);
            rasengan.m_20242_(true);
        }
        if (chidori != null) {
            c.lightning = ChidoriAssist.held(chidori);
            NinjaCombat.holdPose(chidori, CHIDORI_RUN);
            chidori.m_20242_(true);
        }
        if (target instanceof ServerPlayer tp) {
            tp.m_20242_(true);
        }
        Component title = Component.m_237113_("RASENGAN x CHIDORI").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD);
        for (ServerPlayer sp : viewers(c)) {
            sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 20, 5));
            sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237119_()));
            sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            NinjaNet.shake(sp, 0.8F);
        }
        face(rasengan, target, FACING_START);
        face(chidori, target, FACING_START);
        NinjaCombat.scSound(target, "rasengan_start", SoundEvents.f_11705_, 2.0F, 1.0F);
        LOG.info("Rasengan x Chidori: {} (Rasengan) and {} (Chidori) on {}", name(rasengan), name(chidori), target);
    }

    /** Turns you to them, only if you're looking further off than `min` (cosine), so the camera mostly stays yours. */
    private static void face(ServerPlayer p, LivingEntity target, double min) {
        if (p == null) {
            return;
        }
        Vec3 to = NinjaCombat.flatDir(p, target);
        Vec3 look = p.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        if (flat.m_82556_() > 1.0E-4D && flat.m_82541_().m_82526_(to) >= min) {
            return;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-to.f_82479_, to.f_82481_));
        p.f_8906_.m_9774_(p.m_20185_(), p.m_20186_(), p.m_20189_(), yaw, p.m_146909_());
    }

    private static String name(ServerPlayer p) {
        return p == null ? "-" : p.m_7755_().getString();
    }

    private static List<ServerPlayer> viewers(Combo c) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer sp : new ServerPlayer[] {c.rasengan, c.chidori, c.target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null && !out.contains(sp)) {
                out.add(sp);
            }
        }
        return out;
    }

    /** Only the move's own hits reach the enemy from the two of you; your own blast doesn't hurt you. */
    private static void onAttacked(LivingAttackEvent event) {
        LivingEntity hurt = event.getEntity();
        Entity by = event.getSource().m_7639_();
        for (Combo c : COMBOS) {
            if (hurt == c.target && !dealing && (c.has(by) || event.getSource().m_7640_() instanceof EntityRasengan.EC
                    || event.getSource().m_7640_() instanceof EntityChidori.EC)) {
                event.setCanceled(true);
                return;
            }
            // Pinned, the enemy can't hit back either (a hit, even dodged, would knock you out of place).
            if (c.has(hurt) && (c.has(by) || by == null || by == c.target)) {
                event.setCanceled(true);
                return;
            }
        }
        if (hurt instanceof ServerPlayer p && by == p) {
            Long until = SAFE_UNTIL.get(p);
            if (until != null && now(p) <= until) {
                event.setCanceled(true);
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (now(q.from()) > q.until()) {
                it.remove();
                tell(q.from(), q.partner().m_7755_().getString() + " didn't answer", ChatFormatting.GRAY);
            }
        }
        for (Iterator<Combo> it = COMBOS.iterator(); it.hasNext(); ) {
            Combo c = it.next();
            c.t++;
            ServerPlayer any = c.any();
            if (!c.target.m_6084_() || c.target.m_213877_() || !any.m_6084_() || c.target.m_9236_() != any.m_9236_() || tick(c)) {
                end(c);
                it.remove();
            }
        }
    }

    /** Where each one strikes from. */
    private static Vec3 spot(Combo c, Vec3 side) {
        return c.pin.m_82549_(side.m_82490_(SIDE));
    }

    private static void moveTo(ServerPlayer p, Vec3 goal, double speed) {
        Vec3 to = goal.m_82546_(p.m_20182_());
        p.m_20256_(to.m_82553_() <= speed ? to : to.m_82541_().m_82490_(speed));
        p.f_19864_ = true;
        p.m_183634_();
    }

    /** Stops them; the one still far off (late) is put in place, so both land together. */
    private static void arrive(ServerPlayer p, Vec3 at) {
        p.m_20256_(Vec3.f_82478_);
        p.f_19864_ = true;
        if (p.m_20182_().m_82554_(at) > 1.2D) {
            p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, p.m_146908_(), p.m_146909_());
        }
    }

    private static void hold(LivingEntity e, Vec3 at) {
        e.m_20256_(at.m_82546_(e.m_20182_()).m_82490_(0.5D));
        e.f_19864_ = true;
        e.m_183634_();
    }

    /** True when it's over. */
    private static boolean tick(Combo c) {
        ServerLevel level = (ServerLevel) c.target.m_9236_();
        Vec3 mid = c.pin.m_82520_(0.0D, c.target.m_20206_() * 0.5D + 0.4D, 0.0D);
        hold(c.target, c.pin.m_82520_(0.0D, c.fusing ? 0.4D : 0.0D, 0.0D));
        if (!c.fusing) {
            // Both rush in from where they stand.
            if (c.rasengan != null && !c.rasenganIn) {
                Vec3 goal = spot(c, c.rasenganSide);
                moveTo(c.rasengan, goal, RUSH);
                c.rasenganIn = c.rasengan.m_20182_().m_82554_(goal) < 0.8D;
                Vec3 at = c.rasengan.m_20182_();
                level.m_8767_(BLUE, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 4, 0.3D, 0.4D, 0.3D, 0.0D);
            }
            if (c.chidori != null && !c.chidoriIn) {
                Vec3 goal = spot(c, c.chidoriSide);
                moveTo(c.chidori, goal, RUSH);
                c.chidoriIn = c.chidori.m_20182_().m_82554_(goal) < 0.8D;
                Vec3 at = c.chidori.m_20182_();
                level.m_8767_(ParticleTypes.f_175830_, at.f_82479_, at.f_82480_ + 0.3D, at.f_82481_, 6, 0.4D, 0.1D, 0.4D, 0.2D);
            }
            boolean in = (c.rasengan == null || c.rasenganIn) && (c.chidori == null || c.chidoriIn);
            if (in || c.t >= RUSH_MAX) {
                strike(c, level, mid);
            }
            return false;
        }
        int f = c.t;
        // Both kept right at their spots, pressing in.
        if (c.rasengan != null) {
            hold(c.rasengan, spot(c, c.rasenganSide));
        }
        if (c.chidori != null) {
            hold(c.chidori, spot(c, c.chidoriSide));
        }
        dome(c, level, mid, f);
        if (f % PULSE == 0) {
            hurt(c, FUSE_SHARE * PULSE / FUSE);
            NinjaNet.shake(c.any(), 0.8F);
            if (c.target instanceof ServerPlayer tp) {
                NinjaNet.shake(tp, 1.2F);
            }
        }
        if (f >= FUSE) {
            blast(c, level, mid);
            return true;
        }
        return false;
    }

    /** Both hit at once: the jutsus meet in them. */
    private static void strike(Combo c, ServerLevel level, Vec3 mid) {
        if (c.rasengan != null) {
            arrive(c.rasengan, spot(c, c.rasenganSide));
            face(c.rasengan, c.target, FACING_STRIKE);
            NinjaCombat.animate(c.rasengan, "ninjatools:rasengan_thrust", 1.0F);
        }
        if (c.chidori != null) {
            arrive(c.chidori, spot(c, c.chidoriSide));
            face(c.chidori, c.target, FACING_STRIKE);
            NinjaCombat.animate(c.chidori, "ninjatools:chidori_impale", 1.0F);
        }
        level.m_8767_(ParticleTypes.f_123747_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_175830_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 50, 0.4D, 0.4D, 0.4D, 0.8D);
        level.m_8767_(BLUE, mid.f_82479_, mid.f_82480_, mid.f_82481_, 50, 0.5D, 0.5D, 0.5D, 0.0D);
        level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 2.0F, 0.8F);
        NinjaCombat.scSound(c.target, "chidori", SoundEvents.f_11739_, 2.0F, 0.9F);
        for (ServerPlayer sp : viewers(c)) {
            NinjaNet.shake(sp, 2.0F);
        }
        c.fusing = true;
        c.t = 0;
        // The fusion, drawn (RasenganChidoriClient): blue Rasengan half, lightning Chidori half, the seam.
        for (ServerPlayer sp : level.m_6907_()) {
            if (sp.m_20182_().m_82554_(mid) < 192.0D) {
                NinjaNet.rcFusion(sp, mid, c.rasenganSide, FUSE + 2, (float) DOME_START, (float) DOME_END);
            }
        }
        LOG.info("Rasengan x Chidori: strike on {}", c.target);
    }

    private static void hurt(Combo c, float share) {
        ServerPlayer by = c.any();
        DamageSource source = ItemJutsu.causeJutsuDamageBypassArmor(by, by);
        c.target.f_19802_ = 0;
        dealing = true;
        try {
            c.target.m_6469_(source, Math.max(4.0F, PvpMelee.share(c.target, share)));
        } finally {
            dealing = false;
        }
    }

    /**
     * The two jutsus fusing: a sphere around them, growing, the Rasengan's side blue chakra and the Chidori's side
     * lightning, both jutsus' sounds taking turns.
     */
    private static void dome(Combo c, ServerLevel level, Vec3 mid, int f) {
        double radius = DOME_START + (DOME_END - DOME_START) * Math.min(1.0D, f / (double) FUSE);
        // A few particles on top of the drawn fusion (the full shell of them was the whole look before the rework).
        for (int i = 0; i < 8; i++) {
            double theta = RAND.nextDouble() * Math.PI * 2.0D;
            double y = RAND.nextDouble() * 2.0D - 1.0D;
            double ring = Math.sqrt(1.0D - y * y);
            Vec3 off = new Vec3(Math.cos(theta) * ring, y, Math.sin(theta) * ring).m_82490_(radius);
            boolean rasenganSide = off.f_82479_ * c.rasenganSide.f_82479_ + off.f_82481_ * c.rasenganSide.f_82481_ > 0.0D;
            Vec3 p = mid.m_82549_(off);
            if (rasenganSide) {
                level.m_8767_(BLUE, p.f_82479_, p.f_82480_, p.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            } else {
                level.m_8767_(ParticleTypes.f_175830_, p.f_82479_, p.f_82480_, p.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
        // Where they meet, in the middle: a spinning seam of both.
        for (int i = 0; i < 8; i++) {
            double a = f * 0.6D + i * Math.PI / 4.0D;
            Vec3 o = new Vec3(Math.cos(a) * 0.8D, Math.sin(a * 0.5D) * 0.6D, Math.sin(a) * 0.8D);
            level.m_8767_(i % 2 == 0 ? BLUE : ParticleTypes.f_175830_, mid.f_82479_ + o.f_82479_, mid.f_82480_ + o.f_82480_,
                    mid.f_82481_ + o.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (f % 10 == 0) {
            level.m_8767_(ParticleTypes.f_123747_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (f % 20 == 10) {
            // One grinding hum (the Chidori's crackle is played once, on the strike, and its own loop carries on).
            NinjaCombat.scSound(c.target, "rasengan_during", SoundEvents.f_11739_, 2.0F, 0.8F + f * 0.01F);
        }
        if (f == 6) {
            for (ServerPlayer p : new ServerPlayer[] {c.rasengan, c.chidori}) {
                if (p != null) {
                    NinjaCombat.holdPose(p, PUSH);
                }
            }
        }
    }

    /** It blows up: crater, sky high. */
    private static void blast(Combo c, ServerLevel level, Vec3 mid) {
        LivingEntity target = c.target;
        hurt(c, BLAST_SHARE);
        ServerPlayer by = c.any();
        for (ServerPlayer p : new ServerPlayer[] {c.rasengan, c.chidori}) {
            if (p != null) {
                SAFE_UNTIL.put(p, now(p) + SAFE_AFTER);
            }
        }
        BlockHitResult hit = level.m_45547_(new ClipContext(c.pin.m_82520_(0.0D, 1.0D, 0.0D), c.pin.m_82520_(0.0D, -6.0D, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
        Vec3 ground = hit.m_6662_() == HitResult.Type.MISS ? c.pin : hit.m_82450_();
        level.m_255391_(by, mid.f_82479_, mid.f_82480_, mid.f_82481_, BLAST_POWER, false, Level.ExplosionInteraction.NONE);
        new EventSphericalExplosion(Craters.on(level), by, (int) ground.f_82479_, (int) ground.f_82480_, (int) ground.f_82481_, CRATER, 0L, 0.0F);
        level.m_8767_(ParticleTypes.f_123812_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 3, 1.5D, 1.0D, 1.5D, 0.0D);
        level.m_8767_(BLUE, mid.f_82479_, mid.f_82480_, mid.f_82481_, 150, DOME_END * 0.6D, DOME_END * 0.4D, DOME_END * 0.6D, 0.0D);
        level.m_8767_(ParticleTypes.f_175830_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 150, DOME_END * 0.6D, DOME_END * 0.4D,
                DOME_END * 0.6D, 1.0D);
        level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 6.0F, 0.6F);
        level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 3.0F, 0.7F);
        // The blast, drawn: a dome of both, lightning bursting out every way, the Rasengan's wind trailing them up.
        for (ServerPlayer sp : level.m_6907_()) {
            if (sp.m_20182_().m_82554_(mid) < 400.0D) {
                NinjaNet.orb(sp, mid, CRATER * 1.3F, 30, OrbClient.CLASH);
                NinjaNet.rasenganTrail(sp, target.m_19879_(), 30);
            }
        }
        for (int k = 0; k < 14; k++) {
            Vec3 d = new Vec3(RAND.nextGaussian(), RAND.nextGaussian() * 0.6D + 0.3D, RAND.nextGaussian()).m_82541_()
                    .m_82490_(6.0D + RAND.nextDouble() * 8.0D);
            ChidoriAssist.bolt(level, mid, mid.m_82549_(d), false, 10);
        }
        NinjaCombat.scSound(level, mid, "rasenshuriken_explode", SoundEvents.f_11913_, 6.0F, 0.8F);
        end(c);
        // Sky high; the two of you are thrown back a little.
        target.m_20256_(new Vec3(0.0D, 3.2D, 0.0D));
        target.f_19864_ = true;
        for (ServerPlayer p : new ServerPlayer[] {c.rasengan, c.chidori}) {
            if (p != null) {
                Vec3 away = NinjaCombat.flatDir(target, p);
                p.m_20256_(new Vec3(away.f_82479_ * 1.0D, 0.5D, away.f_82481_ * 1.0D));
                p.f_19864_ = true;
            }
        }
        for (Entity e : level.m_45933_(by, new AABB(mid, mid).m_82400_(CRATER))) {
            if (e instanceof LivingEntity && e != target && !c.has(e) && e.m_6084_() && !e.m_7307_(by)) {
                Vec3 away = e.m_20182_().m_82546_(mid).m_82541_();
                e.m_20256_(new Vec3(away.f_82479_ * 1.4D, 0.7D, away.f_82481_ * 1.4D));
                e.f_19864_ = true;
            }
        }
        Component finish = Component.m_237113_("ULTIMATE FINISH!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD);
        for (ServerPlayer sp : viewers(c)) {
            NinjaNet.shake(sp, 3.0F);
            sp.m_5661_(finish, true);
        }
        LOG.info("Rasengan x Chidori: blast at {}", ground);
    }

    /** Both jutsus are spent; everyone moves on their own again. */
    private static void end(Combo c) {
        if (c.ball != null && !c.ball.m_213877_()) {
            c.ball.m_146870_();
        }
        if (c.lightning != null && !c.lightning.m_213877_()) {
            c.lightning.m_146870_();
        }
        for (ServerPlayer p : new ServerPlayer[] {c.rasengan, c.chidori}) {
            if (p != null) {
                p.m_20242_(false);
                p.m_183634_();
                try {
                    if (CustomAnimations.isPlaying(p, RASENGAN_RUN) || CustomAnimations.isPlaying(p, CHIDORI_RUN)
                            || CustomAnimations.isPlaying(p, PUSH)) {
                        CustomAnimations.stopAnimation(p);
                    }
                } catch (RuntimeException ex) {
                    // ShinobiCraft's animation code changed.
                }
            }
        }
        if (c.target instanceof ServerPlayer tp) {
            tp.m_20242_(false);
        }
    }
}
