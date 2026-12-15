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
import net.minecraft.world.entity.Mob;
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
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.entity.EntityNineTails;
import net.narutomod.entity.EntitySusanooBase;
import net.narutomod.entity.EntityTailBeastBall;
import net.narutomod.entity.EntityTailedBeast;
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
 * Team Ultimate, Tailed Beast Bomb Arrow: Naruto riding Kurama (Tailed Beast Mode) and Sasuke in his winged Susanoo
 * with Sasuke's Rinnegan, same team, both at full meter. Picked in the Ultimates menu; one presses Super on someone in
 * front (RANGE), the other has WINDOW ticks to press Super too.
 *   Charge (CHARGE ticks): Kurama forms ShinobiCraft's own Tailed Beast Bomb in its mouth while the Susanoo draws its
 *   bow of lightning (as Indra's Arrow) at them.
 *   Load (LOAD ticks): the bomb flies from Kurama's mouth onto the bow and shrinks into the arrowhead.
 *   Flight: the arrow, the bomb at its head and a spear of the Susanoo's lightning behind, SPEED blocks a tick at
 *   them (it follows them), until it reaches them or a block.
 *   Impact (IMPACT ticks): flash and shake for everyone near, a black dome, Indra's pillar of lightning, a crater
 *   (EventSphericalExplosion, CRATER). They lose TARGET_SHARE of their max health; everyone else in the blast but your
 *   team takes lightning damage falling off from the middle.
 * The bomb is held by the move (HeldBomb: never launches on its own, touching does nothing). Your own blast doesn't
 * hurt the two of you or your mounts. On a sparring dummy (and only on one) you can do it solo, as either half: alone
 * on Kurama the bomb flies from its mouth wrapped in lightning; alone in the Susanoo it forms on the bow. Logged as
 * "[ninjatools/bombarrow]".
 *
 * SRG names: m_20202_ getVehicle, m_20201_ getRootVehicle, m_20197_ getPassengers, m_7307_ isAlliedTo, m_146884_
 * setPos, m_21525_ isNoAi, m_21557_ setNoAi, m_146892_ getEyePosition, m_45976_ getEntitiesOfClass, m_45547_ clip,
 * m_255391_ explode, m_8624_ sendParticles(player, force), m_6263_ playSound, m_6469_ hurt, f_19802_ invulnerableTime.
 */
final class TailedBeastArrow {
    static final double RANGE = 100.0D;
    private static final double PARTNER_RANGE = 150.0D;
    private static final long WINDOW = 60L;
    private static final int CHARGE = 60;
    private static final int LOAD = 25;
    private static final float BOMB_SIZE = 20.0F;
    private static final float ARROW_SIZE = 12.0F;
    private static final double SPEED = 3.5D;
    private static final int FLIGHT = 60;
    private static final double HIT_RADIUS = 3.0D;
    private static final int IMPACT = 50;
    private static final int CRATER = 50;
    private static final float TARGET_SHARE = 0.7F;
    private static final float CENTER_DAMAGE = 250.0F;
    private static final float EDGE_DAMAGE = 50.0F;
    private static final float CENTER_BLAST = 16.0F;
    private static final double PILLAR_HEIGHT = 300.0D;
    private static final double FELT = 250.0D;
    private static final long SAFE_AFTER = 40L;
    private static final int WHITE = 0xFFFFFF;
    private static final ParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.12F, 0.04F, 0.2F), 4.0F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/bombarrow");
    private static final Random RAND = new Random();

    /** ShinobiCraft's Tailed Beast Bomb, held where the move puts it: it never launches, times out or hits on its own. */
    static final class HeldBomb extends EntityTailBeastBall {
        Vec3 pin;
        float size = 0.5F;

        HeldBomb(LivingEntity shooter) {
            super(shooter, BOMB_SIZE, 0.0F);
        }

        @Override
        public void m_8119_() {
            // Its own build-up lasts 100 ticks, then it shoots itself: kept short of that.
            if (ticksAlive >= 98) {
                ticksAlive = 97;
            }
            super.m_8119_();
            if (pin != null) {
                m_146884_(pin);
            }
            setEntityScale(size);
        }

        @Override
        protected void onImpact(HitResult result) {
        }

        @Override
        protected void checkOnGround() {
        }
    }

    private record Request(ServerPlayer from, ServerPlayer partner, LivingEntity target, long until) {
    }

    private static final int CHARGING = 0;
    private static final int LOADING = 1;
    private static final int FLYING = 2;
    private static final int LANDED = 3;

    private static final class Combo {
        final ServerPlayer naruto;
        final ServerPlayer sasuke;
        final LivingEntity target;
        final Entity kurama;
        Entity susanoo;
        final int colour;
        final ParticleOptions dust;
        final boolean kuramaNoAi;
        HeldBomb bomb;
        int phase = CHARGING;
        int t;
        Vec3 aim;
        Vec3 dir;
        Vec3 at;
        int flight;
        Vec3 impact;

        Combo(ServerPlayer naruto, ServerPlayer sasuke, LivingEntity target) {
            this.naruto = naruto;
            this.sasuke = sasuke;
            this.target = target;
            kurama = naruto != null ? naruto.m_20202_() : null;
            susanoo = sasuke != null ? sasuke.m_20202_() : null;
            int rgb = susanoo instanceof EntitySusanooBase s && (s.getFlameColor() & 0xFFFFFF) != 0
                    ? s.getFlameColor() & 0xFFFFFF : IndraArrow.PURPLE;
            colour = IndraArrow.brighten(rgb);
            dust = new DustParticleOptions(new Vector3f((colour >> 16 & 255) / 255.0F, (colour >> 8 & 255) / 255.0F,
                    (colour & 255) / 255.0F), 4.0F);
            kuramaNoAi = kurama instanceof Mob m && m.m_21525_();
            aim = chestOf(target);
        }

        ServerPlayer any() {
            return naruto != null ? naruto : sasuke;
        }

        boolean has(Entity e) {
            return e != null && (e == naruto || e == sasuke || e == kurama || e == susanoo);
        }
    }

    private static final List<Request> REQUESTS = new ArrayList<>();
    private static final List<Combo> COMBOS = new ArrayList<>();
    private static final Map<Entity, Long> SAFE_UNTIL = new WeakHashMap<>();
    private static final Map<Entity, ServerPlayer[]> SAFE_FROM = new WeakHashMap<>();

    private TailedBeastArrow() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(TailedBeastArrow::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, TailedBeastArrow::onAttacked);
    }

    static boolean busy(LivingEntity e) {
        for (Combo c : COMBOS) {
            if (e == c.naruto || e == c.sasuke || e == c.target) {
                return true;
            }
        }
        return false;
    }

    private static boolean kurama(ServerPlayer p) {
        return p.m_20202_() instanceof EntityNineTails.EC;
    }

    private static boolean susanoo(ServerPlayer p) {
        return IndraArrow.available(p);
    }

    /** For the Ultimates menu: on Kurama or in the winged Susanoo, with a teammate online (or a sparring dummy near). */
    static boolean available(ServerPlayer p) {
        return (kurama(p) || susanoo(p)) && RasenganChidori.available(p);
    }

    /** Whoever is in front, out to RANGE: not your own mount, nor your team's. */
    static LivingEntity findTarget(ServerPlayer p) {
        Vec3 eye = p.m_146892_();
        Vec3 look = p.m_20154_();
        Entity mine = p.m_20201_();
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82400_(RANGE))) {
            if (e == p || !e.m_6084_() || e.m_7307_(p) || e.m_20201_() == mine || ridden(e, p)) {
                continue;
            }
            Vec3 to = chestOf(e).m_82546_(eye);
            double dist = to.m_82553_();
            if (dist <= RANGE && dist < bestDist && to.m_82541_().m_82526_(look) > 0.85D) {
                best = e;
                bestDist = dist;
            }
        }
        return best;
    }

    /** Someone on your team rides it. */
    private static boolean ridden(Entity e, ServerPlayer p) {
        for (Entity rider : e.m_20197_()) {
            if (rider == p || rider.m_7307_(p)) {
                return true;
            }
        }
        return false;
    }

    private static Vec3 chestOf(Entity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    private static long now(Entity e) {
        return e.m_9236_().m_46467_();
    }

    private static void tell(ServerPlayer p, String text, ChatFormatting color) {
        if (p != null) {
            p.m_5661_(Component.m_237113_(text).m_130940_(color), true);
        }
    }

    private static String name(ServerPlayer p) {
        return p == null ? "-" : p.m_7755_().getString();
    }

    /** The teammate with the other half (Kurama for the Susanoo, the Susanoo for Kurama) and a full meter. */
    private static ServerPlayer partner(ServerPlayer p, boolean iKurama) {
        for (ServerPlayer o : p.m_9236_().m_7654_().m_6846_().m_11314_()) {
            if (o == p || !o.m_6084_() || o.m_5833_() || o.m_9236_() != p.m_9236_() || !p.m_7307_(o)
                    || p.m_20270_(o) > PARTNER_RANGE || NinjaCombat.meter(o) < 100.0F || busy(o)) {
                continue;
            }
            if (iKurama ? susanoo(o) : kurama(o)) {
                return o;
            }
        }
        return null;
    }

    /** Super at full meter on a target, with the Tailed Beast Bomb Arrow picked. Pressed again while waiting, it's called off. */
    static void request(ServerPlayer p, LivingEntity target) {
        boolean k = kurama(p);
        if (!k && !susanoo(p)) {
            tell(p, "Tailed Beast Bomb Arrow: ride Kurama, or your winged Susanoo with Sasuke's Rinnegan", ChatFormatting.GRAY);
            return;
        }
        if (busy(target)) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (q.from() == p) {
                it.remove();
                tell(q.partner(), "Tailed Beast Bomb Arrow called off", ChatFormatting.GRAY);
                tell(p, "Tailed Beast Bomb Arrow called off", ChatFormatting.GRAY);
                return;
            }
        }
        ServerPlayer partner = partner(p, k);
        if (partner == null) {
            if (Sparring.isDummy(target)) {
                NinjaCombat.spendMeter(p);
                start(k ? p : null, k ? null : p, target);
            } else {
                tell(p, "Tailed Beast Bomb Arrow: a teammate needs " + (k ? "their winged Susanoo" : "Kurama") + " and a full meter",
                        ChatFormatting.GRAY);
            }
            return;
        }
        REQUESTS.add(new Request(p, partner, target, now(p) + WINDOW));
        partner.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, (int) WINDOW, 5));
        partner.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("press Super with " + name(p) + "!")
                .m_130940_(ChatFormatting.YELLOW)));
        partner.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("TAILED BEAST BOMB ARROW")
                .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        tell(p, "Tailed Beast Bomb Arrow: waiting for " + name(partner) + "... (Super again: call it off)", ChatFormatting.GOLD);
        LOG.info("Bomb Arrow: {} calls {} on {}", name(p), name(partner), target);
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
            boolean fromKurama = kurama(from) && susanoo(p);
            if (!fromKurama && !(susanoo(from) && kurama(p))) {
                tell(p, "Tailed Beast Bomb Arrow: one on Kurama, one in the winged Susanoo", ChatFormatting.GRAY);
                return true;
            }
            NinjaCombat.spendMeter(from);
            NinjaCombat.spendMeter(p);
            start(fromKurama ? from : p, fromKurama ? p : from, target);
            return true;
        }
        return false;
    }

    private static List<ServerPlayer> viewers(Combo c) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer sp : new ServerPlayer[] {c.naruto, c.sasuke, c.target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null && !out.contains(sp)) {
                out.add(sp);
            }
        }
        return out;
    }

    private static void start(ServerPlayer naruto, ServerPlayer sasuke, LivingEntity target) {
        Combo c = new Combo(naruto, sasuke, target);
        LivingEntity shooter = c.kurama instanceof LivingEntity k ? k : sasuke;
        c.bomb = new HeldBomb(shooter);
        c.bomb.pin = c.kurama != null ? mouth(c) : tip(c);
        c.bomb.m_146884_(c.bomb.pin);
        target.m_9236_().m_7967_(c.bomb);
        COMBOS.add(c);
        Component title = Component.m_237113_("TAILED BEAST BOMB ARROW").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer sp : viewers(c)) {
            sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
            sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237119_()));
            sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            NinjaNet.shake(sp, 0.8F);
        }
        LOG.info("Bomb Arrow: {} (Kurama) and {} (Susanoo) on {}", name(naruto), name(sasuke), target);
    }

    // ---- where things are ------------------------------------------------------------------------------------------

    private static Vec3 mouth(Combo c) {
        return c.kurama instanceof EntityTailedBeast.Base b ? b.getPositionMouth4Bijudama() : chestOf(c.kurama);
    }

    private static Vec3 chest(Combo c) {
        return c.susanoo.m_20182_().m_82520_(0.0D, c.susanoo.m_20206_() * 0.6D, 0.0D);
    }

    private static double bowSize(Combo c) {
        return c.susanoo.m_20206_() * 0.35D;
    }

    /** From the Susanoo's chest to them. */
    private static Vec3 bowLook(Combo c) {
        Vec3 to = c.aim.m_82546_(chest(c));
        return to.m_82556_() < 1.0E-4D ? c.sasuke.m_20154_() : to.m_82541_();
    }

    /** The arrowhead, on the drawn bow (or Kurama's mouth with no Susanoo). */
    private static Vec3 tip(Combo c) {
        if (c.susanoo == null) {
            return mouth(c);
        }
        return chest(c).m_82549_(bowLook(c).m_82490_(bowSize(c) * 1.7D));
    }

    // ---- ticking ---------------------------------------------------------------------------------------------------

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request q = it.next();
            if (now(q.from()) > q.until()) {
                it.remove();
                tell(q.from(), name(q.partner()) + " didn't answer", ChatFormatting.GRAY);
            }
        }
        for (Iterator<Combo> it = COMBOS.iterator(); it.hasNext(); ) {
            Combo c = it.next();
            c.t++;
            boolean done;
            try {
                done = tick(c);
            } catch (RuntimeException ex) {
                LOG.error("Bomb Arrow: tick failed", ex);
                done = true;
            }
            if (done) {
                end(c);
                it.remove();
            }
        }
    }

    /** True when it's over. */
    private static boolean tick(Combo c) {
        ServerLevel level = (ServerLevel) c.any().m_9236_();
        if (c.phase == LANDED) {
            return impactTick(c, level);
        }
        if (c.target.m_6084_() && !c.target.m_213877_() && c.target.m_9236_() == level) {
            c.aim = chestOf(c.target);
        }
        if (c.phase == FLYING) {
            fly(c, level);
            return false;
        }
        // Charging or loading: both have to stay on their mounts.
        if (c.susanoo != null && (c.sasuke.m_20202_() != c.susanoo || !c.sasuke.m_6084_())) {
            LOG.info("Bomb Arrow: Susanoo left, Kurama fires alone");
            c.susanoo = null;
        }
        if (c.kurama != null && (c.naruto.m_20202_() != c.kurama || !c.kurama.m_6084_()) && c.phase == CHARGING) {
            LOG.info("Bomb Arrow: Kurama gone, broken off");
            return true;
        }
        if (c.kurama == null && c.susanoo == null) {
            return true;
        }
        if (c.susanoo != null) {
            double pull = Math.min(1.0D, (c.phase == CHARGING ? c.t : CHARGE + c.t) / (double) (CHARGE + LOAD - 10));
            drawBow(c, level, pull);
        }
        if (c.phase == CHARGING) {
            c.bomb.size = 0.5F + (BOMB_SIZE - 0.5F) * Math.min(1.0F, c.t / (float) CHARGE);
            c.bomb.pin = c.kurama != null ? mouth(c) : tip(c);
            if (c.t % 10 == 0) {
                NinjaCombat.scSound(level, c.bomb.pin, "bijudama", SoundEvents.f_11736_, 4.0F, 0.6F + c.t * 0.01F);
                for (ServerPlayer sp : viewers(c)) {
                    NinjaNet.shake(sp, 0.4F + c.t * 0.015F);
                }
            }
            if (c.t >= CHARGE) {
                c.t = 0;
                if (c.kurama != null && c.susanoo != null) {
                    c.phase = LOADING;
                    LOG.info("Bomb Arrow: loading onto the bow");
                } else {
                    fire(c, level);
                }
            }
            return false;
        }
        // Loading: from Kurama's mouth onto the bow, shrinking into the arrowhead.
        double f = Math.min(1.0D, c.t / (double) LOAD);
        double ease = f * f * (3.0D - 2.0D * f);
        Vec3 from = c.kurama.m_6084_() ? mouth(c) : c.bomb.pin;
        c.bomb.pin = from.m_82549_(tip(c).m_82546_(from).m_82490_(ease));
        c.bomb.size = BOMB_SIZE + (ARROW_SIZE - BOMB_SIZE) * (float) ease;
        if (c.t % 3 == 0) {
            Vec3 b = c.bomb.pin;
            IndraArrow.arc(level, b, b.m_82520_((RAND.nextDouble() - 0.5D) * 6.0D, (RAND.nextDouble() - 0.5D) * 6.0D,
                    (RAND.nextDouble() - 0.5D) * 6.0D), c.colour, 3, 0.5F, 0.6F);
        }
        if (c.t >= LOAD) {
            c.t = 0;
            fire(c, level);
        }
        return false;
    }

    /** The bow (an arc in the plane of the aim and up), the string pulled back, the arrow on it: as Indra's Arrow. */
    private static void drawBow(Combo c, ServerLevel level, double pull) {
        if (c.t % 2 != 0) {
            return;
        }
        Vec3 look = bowLook(c);
        Vec3 up = look.m_82537_(new Vec3(0.0D, 1.0D, 0.0D)).m_82537_(look);
        up = up.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 1.0D, 0.0D) : up.m_82541_();
        Vec3 chest = chest(c);
        double size = bowSize(c);
        Vec3 last = null;
        Vec3 top = null;
        for (int i = -8; i <= 8; i++) {
            double a = Math.toRadians(i * 9.0D);
            Vec3 p = chest.m_82549_(look.m_82490_(size * (0.5D + 0.6D * Math.cos(a)))).m_82549_(up.m_82490_(size * 1.5D * Math.sin(a)));
            if (last != null) {
                IndraArrow.arc(level, last, p, c.colour, 3, 0.15F, 0.9F);
            } else {
                top = p;
            }
            last = p;
        }
        Vec3 nock = chest.m_82549_(look.m_82490_(size * (0.5D - 1.0D * pull)));
        IndraArrow.arc(level, top, nock, WHITE, 3, 0.05F, 0.25F);
        IndraArrow.arc(level, nock, last, WHITE, 3, 0.05F, 0.25F);
        Vec3 tip = tip(c);
        IndraArrow.arc(level, nock, tip, WHITE, 3, 0.1F, 0.6F + 0.8F * (float) pull);
        IndraArrow.arc(level, nock, tip, c.colour, 3, 0.6F, 1.2F + 1.6F * (float) pull);
        if (c.t % 10 == 0) {
            NinjaCombat.scSound(c.sasuke, "chidori", SoundEvents.f_12089_, 3.0F, 0.5F + 0.5F * (float) pull);
        }
    }

    private static void fire(Combo c, ServerLevel level) {
        c.phase = FLYING;
        c.at = c.bomb.pin;
        c.dir = c.aim.m_82546_(c.at).m_82541_();
        c.bomb.size = c.susanoo != null ? ARROW_SIZE : BOMB_SIZE * 0.8F;
        NinjaCombat.scSound(level, c.at, "nagiharai", SoundEvents.f_12090_, 8.0F, 0.8F);
        NinjaCombat.scSound(level, c.at, "lightning_shoot", SoundEvents.f_12090_, 6.0F, 0.5F);
        for (ServerPlayer sp : viewers(c)) {
            NinjaNet.shake(sp, 3.0F);
        }
        LOG.info("Bomb Arrow: fired");
    }

    /** One tick of flight, following them: the bomb at the head, a spear of lightning behind. */
    private static void fly(Combo c, ServerLevel level) {
        c.flight++;
        Vec3 want = c.aim.m_82546_(c.at);
        if (want.m_82556_() > 1.0E-4D) {
            // Turns toward them, not instantly (it can still be seen coming).
            c.dir = c.dir.m_82490_(0.6D).m_82549_(want.m_82541_().m_82490_(0.4D)).m_82541_();
        }
        Vec3 next = c.at.m_82549_(c.dir.m_82490_(SPEED));
        BlockHitResult wall = level.m_45547_(new ClipContext(c.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.any()));
        Vec3 end = wall.m_6662_() == HitResult.Type.MISS ? next : wall.m_82450_();
        boolean hit = wall.m_6662_() != HitResult.Type.MISS;
        if (c.target.m_6084_() && c.target.m_20191_().m_82400_(HIT_RADIUS).m_82335_(c.at, end)) {
            end = chestOf(c.target);
            hit = true;
        } else if (c.at.m_82554_(c.aim) <= SPEED + HIT_RADIUS) {
            end = c.aim;
            hit = true;
        }
        Vec3 tail = end.m_82546_(c.dir.m_82490_(c.susanoo != null ? 18.0D : 8.0D));
        IndraArrow.arc(level, tail, end, c.colour, 3, 0.8F, c.susanoo != null ? 4.0F : 1.5F);
        IndraArrow.arc(level, end.m_82546_(c.dir.m_82490_(10.0D)), end, WHITE, 3, 0.2F, 1.2F);
        for (ServerPlayer viewer : level.m_6907_()) {
            level.m_8624_(viewer, ParticleTypes.f_175830_, true, end.f_82479_, end.f_82480_, end.f_82481_, 20, 2.0D, 2.0D, 2.0D, 0.3D);
        }
        c.at = end;
        c.bomb.pin = end;
        if (hit || c.flight >= FLIGHT) {
            c.phase = LANDED;
            c.impact = end;
            c.t = 0;
            LOG.info("Bomb Arrow: landed after {} ticks ({})", c.flight, hit ? "hit" : "out of reach");
        }
    }

    /** The impact, over IMPACT ticks; true when it's over. */
    private static boolean impactTick(Combo c, ServerLevel level) {
        Vec3 at = c.impact;
        int t = c.t - 1;
        if (t == 0) {
            c.bomb.m_146870_();
            for (Entity e : new Entity[] {c.naruto, c.sasuke, c.kurama, c.susanoo}) {
                if (e != null) {
                    SAFE_UNTIL.put(e, now(e) + IMPACT + SAFE_AFTER);
                    SAFE_FROM.put(e, new ServerPlayer[] {c.naruto, c.sasuke});
                }
            }
            for (ServerPlayer viewer : level.m_6907_()) {
                if (viewer.m_20182_().m_82554_(at) < FELT) {
                    NinjaNet.slowMo(viewer, 0);
                    NinjaNet.shake(viewer, 5.0F);
                }
            }
            NinjaCombat.scSound(level, at, "bijudama", SoundEvents.f_11913_, 30.0F, 0.5F);
            level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 30.0F, 0.4F);
            level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 30.0F, 0.5F);
            ServerPlayer by = c.any();
            level.m_255391_(by, at.f_82479_, at.f_82480_, at.f_82481_, CENTER_BLAST, false, Level.ExplosionInteraction.NONE);
            new EventSphericalExplosion(Craters.on(level), by, (int) at.f_82479_, (int) at.f_82480_, (int) at.f_82481_, CRATER, 0L, 0.0F);
            for (ServerPlayer viewer : level.m_6907_()) {
                if (viewer.m_20182_().m_82554_(at) < 400.0D) {
                    NinjaNet.orb(viewer, at, CRATER * 1.1F, 40, OrbClient.BIJUDAMA);
                }
            }
            damage(c, level, at);
        }
        // Indra's pillar of lightning, striking again and again.
        if (t % 6 == 0 && t <= 30) {
            Vec3 sky = at.m_82520_(0.0D, PILLAR_HEIGHT, 0.0D);
            IndraArrow.arc(level, sky, at, c.colour, 10, 0.0F, 30.0F);
            IndraArrow.arc(level, sky, at, WHITE, 10, 0.0F, 12.0F);
            for (int i = 0; i < 6; i++) {
                double a = RAND.nextDouble() * Math.PI * 2.0D;
                double d = 10.0D + RAND.nextDouble() * CRATER * 0.7D;
                Vec3 ground = at.m_82520_(Math.cos(a) * d, 0.0D, Math.sin(a) * d);
                IndraArrow.arc(level, ground.m_82520_(0.0D, PILLAR_HEIGHT, 0.0D), ground, c.colour, 8, 3.0F, 8.0F);
            }
            level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 30.0F,
                    0.5F + RAND.nextFloat() * 0.3F);
        }
        // The Tailed Beast Bomb's black dome swelling out, lightning running through it.
        if (t % 3 == 0 && t <= 30) {
            double r = 6.0D + t * 1.6D;
            for (ServerPlayer viewer : level.m_6907_()) {
                if (viewer.m_20182_().m_82554_(at) < FELT) {
                    level.m_8624_(viewer, BLACK, true, at.f_82479_, at.f_82480_ + r * 0.4D, at.f_82481_, 250, r * 0.6D, r * 0.45D, r * 0.6D, 0.0D);
                    level.m_8624_(viewer, c.dust, true, at.f_82479_, at.f_82480_ + r * 0.4D, at.f_82481_, 80, r * 0.6D, r * 0.45D, r * 0.6D, 0.0D);
                    level.m_8624_(viewer, ParticleTypes.f_123812_, true, at.f_82479_, at.f_82480_ + r * 0.3D, at.f_82481_, 3, r * 0.4D, r * 0.3D, r * 0.4D, 0.0D);
                }
            }
            for (int i = 0; i < 10; i++) {
                double a = Math.PI * 2.0D * (i + RAND.nextDouble()) / 10.0D;
                IndraArrow.arc(level, at, at.m_82520_(Math.cos(a) * r, RAND.nextDouble() * r * 0.6D, Math.sin(a) * r), c.colour, 6, 3.0F, 3.0F);
            }
        }
        if (t == 2) {
            Component finish = Component.m_237113_("ULTIMATE FINISH!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
            for (ServerPlayer sp : viewers(c)) {
                sp.m_5661_(finish, true);
            }
        }
        return t >= IMPACT;
    }

    /** Them: TARGET_SHARE of their max health. Everyone else in the blast but your team: lightning, falling off. */
    private static void damage(Combo c, ServerLevel level, Vec3 at) {
        ServerPlayer by = c.any();
        int struck = 0;
        for (Entity e : level.m_45933_(by, new AABB(at, at).m_82400_(CRATER))) {
            double d = e.m_20182_().m_82554_(at);
            if (!(e instanceof LivingEntity living) || c.has(e) || !e.m_6084_() || d > CRATER || e.m_7307_(by)
                    || ridden(e, by)) {
                continue;
            }
            if (e == c.target && d <= HIT_RADIUS + SPEED + e.m_20206_()) {
                DamageSource source = ItemJutsu.causeJutsuDamageBypassArmor(by, by);
                living.f_19802_ = 0;
                living.m_6469_(source, Math.max(20.0F, PvpMelee.share(living, TARGET_SHARE)));
            } else {
                float dmg = (float) (CENTER_DAMAGE - (CENTER_DAMAGE - EDGE_DAMAGE) * d / CRATER);
                EntityLightningArc.onStruck(e, ItemJutsu.causeJutsuDamage(by, by), dmg);
            }
            Vec3 away = e.m_20182_().m_82546_(at);
            away = away.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 1.0D, 0.0D) : away.m_82541_();
            e.m_20256_(new Vec3(away.f_82479_ * 3.0D, 1.5D, away.f_82481_ * 3.0D));
            e.f_19864_ = true;
            struck++;
        }
        LOG.info("Bomb Arrow: blast struck {}", struck);
    }

    /** Your own blast doesn't hurt the two of you or your mounts. */
    private static void onAttacked(LivingAttackEvent event) {
        LivingEntity hurt = event.getEntity();
        if (hurt.m_9236_().m_5776_()) {
            return;
        }
        Long until = SAFE_UNTIL.get(hurt);
        if (until == null || now(hurt) > until) {
            return;
        }
        Entity by = event.getSource().m_7639_();
        for (ServerPlayer p : SAFE_FROM.getOrDefault(hurt, new ServerPlayer[0])) {
            if (p != null && p == by) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static void end(Combo c) {
        if (c.bomb != null && !c.bomb.m_213877_()) {
            c.bomb.m_146870_();
        }
        if (c.kurama instanceof Mob m && m.m_6084_()) {
            m.m_21557_(c.kuramaNoAi);
        }
    }
}
