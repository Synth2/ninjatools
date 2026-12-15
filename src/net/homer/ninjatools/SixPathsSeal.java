package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemRinnegan;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Team Ultimate, the Six Paths Seal: Naruto (Six Paths Mode) and Sasuke (Sasuke's Rinnegan), on the same team, both
 * with a full seal gauge (NinjaCombat: it fills with the super meter, SEAL_RATE as fast). One presses Super on a target, and the other has WINDOW ticks to press Super too (pressing it again
 * yourself instead calls it off and does your own Ultimate). Both flash in on either side of the target, which is held
 * still, and press into it together, Naruto's right palm with the sun mark and Sasuke's left with the moon mark
 * (IMPACT). Then Six Paths: Chibaku Tensei: the target is lifted RISE blocks and rock tears up from the ground around
 * it into a shell, closed at SEAL. The seal is for good: the target is no longer the Ten-Tails' jinchuriki, loses every
 * Rinnegan with the Rinne Sharingan awakened and the Six Paths robe (ShinobiCraft awakens the Rinne Sharingan on the
 * Ten-Tails' jinchuriki's Rinnegan), then dies. The planetoid hangs there until CRUMBLE.
 *
 * The rock is block displays (vanilla Display.BlockDisplay), never real blocks, so nothing in the world is broken or
 * placed: each spawns at its place in the shell, drawn back down at the ground it comes from (its transformation's
 * translation), and the next tick is sent flying up into place (interpolated by the client over its travel time).
 *
 * On a sparring dummy (and only on one), either of them can do it solo, to try it out.
 * Logged as "[ninjatools/seal]".
 *
 * SRG names: m_7307_ isAlliedTo, m_20270_ distanceTo, m_9774_ teleport, m_20256_ setDeltaMovement, f_19864_
 * hurtMarked, m_183634_ resetFallDistance, m_20242_ setNoGravity, f_268573_ BLOCK_DISPLAY, m_20615_ create, m_20240_
 * saveWithoutId, m_20258_ load, m_129202_ writeBlockState, m_128566_ FloatTag.valueOf, m_7967_ addFreshEntity,
 * m_146870_ discard, m_150109_ getInventory, m_6643_ getContainerSize, m_8020_ getItem, m_6836_ setItem, f_41583_
 * EMPTY, m_21153_ setHealth, m_6667_ die, m_240416_ broadcastSystemMessage, m_8055_ getBlockState, m_60838_
 * isCollisionShapeFullBlock, m_274561_ BlockPos.containing, m_45547_ clip, m_8767_ sendParticles, m_6263_ playSound.
 */
final class SixPathsSeal {
    private static final double PARTNER_RANGE = 40.0D;
    private static final long WINDOW = 40L;
    private static final double SIDE = 1.3D;
    private static final int IMPACT = 30;
    private static final double RISE = 30.0D;
    private static final int RISE_TICKS = 60;
    private static final int ROCKS_FROM = IMPACT + 20;
    private static final int ROCKS_SPREAD = 80;
    private static final int TRAVEL_MIN = 25;
    private static final int TRAVEL_SPREAD = 20;
    private static final int SEAL = ROCKS_FROM + ROCKS_SPREAD + TRAVEL_MIN + TRAVEL_SPREAD + 4;
    private static final int CRUMBLE = SEAL + 100;
    private static final double SHELL = 7.0D;
    private static final float ROCK_SCALE = 1.5F;
    private static final float CHUNK_SCALE = 0.7F;
    private static final double GATHER = 22.0D;
    private static final ParticleOptions SUN = new DustParticleOptions(new Vector3f(1.0F, 0.8F, 0.2F), 1.6F);
    private static final ParticleOptions MOON = new DustParticleOptions(new Vector3f(0.35F, 0.1F, 0.55F), 1.6F);
    private static final BlockState[] FALLBACK = {Blocks.f_50069_.m_49966_(), Blocks.f_50652_.m_49966_(),
            Blocks.f_50334_.m_49966_(), Blocks.f_152550_.m_49966_(), Blocks.f_152496_.m_49966_()};
    private static final String SUN_POSE = "ninjatools:seal_palm_right";
    private static final String MOON_POSE = "ninjatools:seal_palm_left";
    private static final Logger LOG = LogManager.getLogger("ninjatools/seal");
    private static final Random RAND = new Random();

    private record Request(ServerPlayer from, ServerPlayer partner, LivingEntity target, long until) {
    }

    private static final class Rock {
        final Vec3 place;
        final Vec3 from;
        final BlockState state;
        final Quaternionf turn;
        final int spawnAt;
        final int travel;
        Display.BlockDisplay e;

        Rock(Vec3 place, Vec3 from, BlockState state, int spawnAt, int travel) {
            this.place = place;
            this.from = from;
            this.state = state;
            turn = new Quaternionf().rotateXYZ(RAND.nextFloat() * 6.28F, RAND.nextFloat() * 6.28F, RAND.nextFloat() * 6.28F);
            this.spawnAt = spawnAt;
            this.travel = travel;
        }
    }

    private static final class Seal {
        final ServerPlayer naruto;
        final ServerPlayer sasuke;
        final LivingEntity target;
        final Vec3 start;
        final List<Rock> rocks = new ArrayList<>();
        Vec3 center;
        int t;
        boolean sealed;

        Seal(ServerPlayer naruto, ServerPlayer sasuke, LivingEntity target) {
            this.naruto = naruto;
            this.sasuke = sasuke;
            this.target = target;
            start = target.m_20182_();
        }

        ServerPlayer any() {
            return naruto != null ? naruto : sasuke;
        }
    }

    private static final List<Request> REQUESTS = new ArrayList<>();
    private static final List<Seal> SEALS = new ArrayList<>();

    private SixPathsSeal() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SixPathsSeal::onServerTick);
    }

    /** Naruto or Sasuke: the seal gauge fills for them. */
    static boolean role(ServerPlayer p) {
        return naruto(p) || sasuke(p);
    }

    private static boolean naruto(ServerPlayer p) {
        return SixPaths.cloak(p);
    }

    private static boolean sasuke(ServerPlayer p) {
        return SasukeRinnegan.wearing(p);
    }

    /** Sealing or being sealed. */
    static boolean busy(LivingEntity e) {
        for (Seal s : SEALS) {
            if (s.t < IMPACT + 6 && (s.naruto == e || s.sasuke == e) || s.target == e && !s.sealed) {
                return true;
            }
        }
        return false;
    }

    private static long now(Entity e) {
        return e.m_9236_().m_46467_();
    }

    /** The teammate who can do the other half, nearby with a full meter. */
    private static ServerPlayer partner(ServerPlayer p) {
        boolean n = naruto(p);
        boolean s = sasuke(p);
        for (ServerPlayer o : p.m_9236_().m_7654_().m_6846_().m_11314_()) {
            if (o == p || !o.m_6084_() || o.m_5833_() || o.m_9236_() != p.m_9236_() || !p.m_7307_(o)
                    || p.m_20270_(o) > PARTNER_RANGE || NinjaCombat.sealCharge(o) < 100.0F || busy(o)) {
                continue;
            }
            if (n && sasuke(o) || s && naruto(o)) {
                return o;
            }
        }
        return null;
    }

    /** For the Ultimates menu: Naruto or Sasuke, with the other one on your team nearby with a full meter (or a sparring dummy near, to try it on). */
    static boolean available(ServerPlayer p) {
        return (naruto(p) || sasuke(p)) && (partner(p) != null || RasenganChidori.dummyNear(p));
    }

    /**
     * Super at full meter on a target, with the seal picked in the Ultimates menu: calls the partner in (or, on a
     * sparring dummy, starts it solo). Pressed again while waiting, it's called off.
     */
    static void request(ServerPlayer p, LivingEntity target) {
        boolean n = naruto(p);
        boolean s = sasuke(p);
        if (!n && !s || busy(target)) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request r = it.next();
            if (r.from() == p) {
                it.remove();
                Component off = Component.m_237113_("Six Paths Seal called off").m_130940_(ChatFormatting.GRAY);
                r.partner().m_5661_(off, true);
                p.m_5661_(off, true);
                return;
            }
        }
        ServerPlayer partner = partner(p);
        if (partner == null) {
            if (!Sparring.isDummy(target)) {
                p.m_5661_(Component.m_237113_("Six Paths Seal: your partner needs to be close, on your team, with a full seal gauge")
                        .m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            NinjaCombat.spendSeal(p);
            start(n ? p : null, n ? null : p, target);
            return;
        }
        REQUESTS.add(new Request(p, partner, target, now(p) + WINDOW));
        partner.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, (int) WINDOW, 5));
        partner.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("press Super with " + p.m_7755_().getString() + "!")
                .m_130940_(ChatFormatting.YELLOW)));
        partner.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("SIX PATHS SEAL")
                .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        NinjaCombat.scSound(partner, "rinnegan", SoundEvents.f_11736_, 1.0F, 1.4F);
        p.m_5661_(Component.m_237113_("Six Paths Seal: waiting for " + partner.m_7755_().getString() + "... (Super again: call it off)")
                .m_130940_(ChatFormatting.GOLD), true);
        LOG.info("Six Paths Seal: {} calls {} on {}", p.m_7755_().getString(), partner.m_7755_().getString(), target);
    }

    /** Super at full meter, whatever your pick: answers a teammate's call (true) and the seal starts. */
    static boolean answer(ServerPlayer p) {
        if (NinjaCombat.sealCharge(p) < 100.0F) {
            return false;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request r = it.next();
            if (r.partner() != p) {
                continue;
            }
            it.remove();
            ServerPlayer from = r.from();
            LivingEntity target = r.target();
            if (now(p) > r.until() || !from.m_6084_() || !target.m_6084_() || target.m_213877_() || busy(target)
                    || NinjaCombat.sealCharge(from) < 100.0F || target.m_9236_() != p.m_9236_()) {
                return false;
            }
            boolean fromNaruto = naruto(from) && sasuke(p);
            if (!fromNaruto && !(sasuke(from) && naruto(p))) {
                return false;
            }
            NinjaCombat.spendSeal(from);
            NinjaCombat.spendSeal(p);
            start(fromNaruto ? from : p, fromNaruto ? p : from, target);
            return true;
        }
        return false;
    }

    /** Both flash in on either side of them, facing them, palms out. */
    private static void start(ServerPlayer naruto, ServerPlayer sasuke, LivingEntity target) {
        Seal s = new Seal(naruto, sasuke, target);
        SEALS.add(s);
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 dir = NinjaCombat.flatDir(s.any(), target);
        Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        place(level, naruto, s.start.m_82549_(side.m_82490_(SIDE)), target, SUN_POSE);
        place(level, sasuke, s.start.m_82546_(side.m_82490_(SIDE)), target, MOON_POSE);
        if (target instanceof ServerPlayer tp) {
            tp.m_20242_(true);
        }
        Component title = Component.m_237113_("SIX PATHS SEAL").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer sp : viewers(s)) {
            sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 20, 5));
            sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237119_()));
            sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            NinjaNet.shake(sp, 1.0F);
        }
        level.m_6263_(null, s.start.f_82479_, s.start.f_82480_, s.start.f_82481_, SoundEvents.f_11736_, SoundSource.PLAYERS, 3.0F, 0.6F);
        LOG.info("Six Paths Seal: {} and {} on {}", name(naruto), name(sasuke), target);
    }

    private static String name(ServerPlayer p) {
        return p == null ? "-" : p.m_7755_().getString();
    }

    private static void place(ServerLevel level, ServerPlayer p, Vec3 at, LivingEntity target, String pose) {
        if (p == null) {
            return;
        }
        Vec3 look = target.m_20182_().m_82546_(at);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.f_82479_, look.f_82481_));
        level.m_8767_(ParticleTypes.f_123747_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
        p.m_20242_(true);
        p.m_20256_(Vec3.f_82478_);
        p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, 10.0F);
        level.m_8767_(ParticleTypes.f_123747_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        NinjaCombat.holdPose(p, pose);
    }

    private static List<ServerPlayer> viewers(Seal s) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer sp : new ServerPlayer[] {s.naruto, s.sasuke, s.target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null && !out.contains(sp)) {
                out.add(sp);
            }
        }
        return out;
    }

    private static void stopPose(ServerPlayer p) {
        if (p == null) {
            return;
        }
        try {
            if (CustomAnimations.isPlaying(p, SUN_POSE) || CustomAnimations.isPlaying(p, MOON_POSE)) {
                CustomAnimations.stopAnimation(p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Request> it = REQUESTS.iterator(); it.hasNext(); ) {
            Request r = it.next();
            if (now(r.from()) > r.until()) {
                it.remove();
                r.from().m_5661_(Component.m_237113_(r.partner().m_7755_().getString() + " didn't answer the seal")
                        .m_130940_(ChatFormatting.GRAY), true);
            }
        }
        for (Iterator<Seal> it = SEALS.iterator(); it.hasNext(); ) {
            Seal s = it.next();
            s.t++;
            boolean gone = s.target.m_213877_() && !s.sealed || s.target.m_9236_() != s.any().m_9236_();
            if (gone || s.t >= CRUMBLE || tick(s)) {
                crumble(s);
                it.remove();
            }
        }
    }

    /** Moves them to `goal` at their own speed (no teleport). */
    private static void hold(LivingEntity e, Vec3 goal) {
        e.m_20256_(goal.m_82546_(e.m_20182_()).m_82490_(0.5D));
        e.f_19864_ = true;
        e.m_183634_();
    }

    private static Vec3 hand(ServerPlayer p, LivingEntity target) {
        Vec3 chest = p.m_20182_().m_82520_(0.0D, 1.3D, 0.0D);
        Vec3 to = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.6D, 0.0D).m_82546_(chest);
        return chest.m_82549_(to.m_82541_().m_82490_(Math.min(0.9D, to.m_82553_())));
    }

    /** True when it's over early. */
    private static boolean tick(Seal s) {
        ServerLevel level = (ServerLevel) s.target.m_9236_();
        LivingEntity target = s.target;
        boolean alive = target.m_6084_();
        if (s.t < IMPACT) {
            // Held still, the marks on their palms flaring up.
            hold(target, s.start);
            for (ServerPlayer p : new ServerPlayer[] {s.naruto, s.sasuke}) {
                if (p == null) {
                    continue;
                }
                p.m_20256_(Vec3.f_82478_);
                p.f_19864_ = true;
                Vec3 h = hand(p, target);
                double r = 0.1D + 0.03D * s.t;
                level.m_8767_(p == s.naruto ? SUN : MOON, h.f_82479_, h.f_82480_, h.f_82481_, 3 + s.t / 2, r, r, r, 0.0D);
            }
            if (s.t % 5 == 0) {
                level.m_6263_(null, s.start.f_82479_, s.start.f_82480_, s.start.f_82481_, SoundEvents.f_11736_, SoundSource.PLAYERS,
                        1.5F, 0.8F + s.t * 0.05F);
            }
            return false;
        }
        if (s.t == IMPACT) {
            impact(s, level);
        }
        if (s.t == IMPACT + 10) {
            stopPose(s.naruto);
            stopPose(s.sasuke);
        }
        int up = s.t - IMPACT;
        if (alive) {
            double f = Math.min(1.0D, up / (double) RISE_TICKS);
            f = f * f * (3.0D - 2.0D * f);
            hold(target, s.start.m_82520_(0.0D, RISE * f, 0.0D));
        }
        Vec3 c = s.center;
        if (up < 40) {
            // The sun and moon marks turning on them.
            Vec3 mid = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
            for (int i = 0; i < 24; i++) {
                double a = s.t * 0.3D + i * Math.PI / 12.0D;
                level.m_8767_(i < 12 ? SUN : MOON, mid.f_82479_ + Math.cos(a) * 1.1D, mid.f_82480_ + Math.sin(a * 2.0D) * 0.15D,
                        mid.f_82481_ + Math.sin(a) * 1.1D, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
        if (!s.sealed) {
            // Gravity pulling everything in.
            for (int i = 0; i < 6; i++) {
                double a = RAND.nextDouble() * Math.PI * 2.0D;
                double b = RAND.nextDouble() * Math.PI - Math.PI / 2.0D;
                Vec3 o = new Vec3(Math.cos(a) * Math.cos(b), Math.sin(b), Math.sin(a) * Math.cos(b)).m_82490_(SHELL + 3.0D);
                level.m_8767_(ParticleTypes.f_123789_, c.f_82479_ + o.f_82479_, c.f_82480_ + o.f_82480_, c.f_82481_ + o.f_82481_, 0,
                        -o.f_82479_, -o.f_82480_, -o.f_82481_, 0.08D);
            }
        }
        for (Rock r : s.rocks) {
            if (s.t == r.spawnAt) {
                r.e = spawnRock(level, r);
                BlockParticleOption bits = new BlockParticleOption(ParticleTypes.f_123794_, r.state);
                level.m_8767_(bits, r.from.f_82479_, r.from.f_82480_, r.from.f_82481_, 8, 0.4D, 0.3D, 0.4D, 0.1D);
            } else if (s.t == r.spawnAt + 1 && r.e != null) {
                launch(r);
            }
        }
        if (s.t >= ROCKS_FROM && s.t < SEAL && s.t % 6 == 0) {
            level.m_6263_(null, c.f_82479_, c.f_82480_ - RISE, c.f_82481_, SoundEvents.f_12442_, SoundSource.PLAYERS, 3.0F, 0.5F);
            level.m_6263_(null, c.f_82479_, c.f_82480_ - RISE, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 1.0F, 0.4F);
            for (ServerPlayer sp : viewers(s)) {
                NinjaNet.shake(sp, 0.6F);
            }
        }
        if (s.t == SEAL) {
            seal(s, level);
        }
        return false;
    }

    /** Both palms land: a flash of sun and moon, and Chibaku Tensei begins. */
    private static void impact(Seal s, ServerLevel level) {
        LivingEntity target = s.target;
        Vec3 mid = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        level.m_8767_(ParticleTypes.f_123747_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 2, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(SUN, mid.f_82479_, mid.f_82480_, mid.f_82481_, 80, 1.2D, 1.2D, 1.2D, 0.0D);
        level.m_8767_(MOON, mid.f_82479_, mid.f_82480_, mid.f_82481_, 80, 1.2D, 1.2D, 1.2D, 0.0D);
        level.m_8767_(ParticleTypes.f_123810_, mid.f_82479_, mid.f_82480_, mid.f_82481_, 40, 0.2D, 0.2D, 0.2D, 0.4D);
        NinjaCombat.ring(target, ParticleTypes.f_123796_, 1.0D);
        level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_215771_, SoundSource.PLAYERS, 3.0F, 0.6F);
        level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_11860_, SoundSource.PLAYERS, 2.0F, 1.2F);
        Component title = Component.m_237113_("SIX PATHS: CHIBAKU TENSEI").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer sp : viewers(s)) {
            sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
            sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            NinjaNet.shake(sp, 2.5F);
        }
        // They spring back and watch it rise.
        for (ServerPlayer p : new ServerPlayer[] {s.naruto, s.sasuke}) {
            if (p != null) {
                p.m_20242_(false);
                Vec3 away = NinjaCombat.flatDir(target, p);
                p.m_20256_(new Vec3(away.f_82479_ * 0.9D, 0.45D, away.f_82481_ * 0.9D));
                p.f_19864_ = true;
                p.m_183634_();
            }
        }
        s.center = s.start.m_82520_(0.0D, RISE + target.m_20206_() * 0.5D, 0.0D);
        planRocks(s, level);
    }

    /** The shell around the centre, each piece torn from the ground somewhere around under it. */
    private static void planRocks(Seal s, ServerLevel level) {
        Vec3 ground = ground(level, s.start.m_82520_(0.0D, 1.0D, 0.0D), s.target);
        List<Vec3> places = new ArrayList<>();
        int r = (int) Math.ceil(SHELL + 0.5D);
        for (int x = -r; x <= r; x++) {
            for (int y = -r; y <= r; y++) {
                for (int z = -r; z <= r; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d >= SHELL - 0.5D && d < SHELL + 0.5D) {
                        places.add(s.center.m_82520_(x, y, z));
                    }
                }
            }
        }
        // Bottom first (roughly), so it closes in over them. Each gets its jittered height once: a comparator that
        // rolls dice on every comparison breaks the sort ("Comparison method violates its general contract").
        Map<Vec3, Double> order = new HashMap<>();
        for (Vec3 v : places) {
            order.put(v, v.f_82480_ + RAND.nextDouble() * 3.0D);
        }
        places.sort(Comparator.comparingDouble(order::get));
        for (int i = 0; i < places.size(); i++) {
            double a = RAND.nextDouble() * Math.PI * 2.0D;
            double dist = 2.0D + RAND.nextDouble() * (GATHER - 2.0D);
            Vec3 from = ground(level, ground.m_82520_(Math.cos(a) * dist, 3.0D, Math.sin(a) * dist), s.target);
            BlockState state = level.m_8055_(BlockPos.m_274561_(from.f_82479_, from.f_82480_ - 0.5D, from.f_82481_));
            if (state.m_60795_() || !state.m_60838_(level, BlockPos.m_274561_(from.f_82479_, from.f_82480_ - 0.5D, from.f_82481_))) {
                state = FALLBACK[RAND.nextInt(FALLBACK.length)];
            }
            int spawnAt = ROCKS_FROM + i * ROCKS_SPREAD / places.size();
            s.rocks.add(new Rock(places.get(i), from, state, spawnAt, TRAVEL_MIN + RAND.nextInt(TRAVEL_SPREAD + 1)));
        }
        LOG.info("Six Paths Seal: {} rocks around {}", s.rocks.size(), s.center);
    }

    /** The ground (blocks only) under a point, up to 30 blocks down, or the point itself. */
    private static Vec3 ground(ServerLevel level, Vec3 from, Entity by) {
        BlockHitResult hit = level.m_45547_(new ClipContext(from, from.m_82520_(0.0D, -30.0D, 0.0D), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, by));
        return hit.m_6662_() == HitResult.Type.MISS ? from : hit.m_82450_();
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) {
            list.add(FloatTag.m_128566_(v));
        }
        return list;
    }

    /** The rock drawn `offset` away from the display, `scale` big, turned its own way, centred. */
    private static CompoundTag transform(Rock r, Vec3 offset, float scale) {
        // A block display draws the block from its corner: move it back by the turned half-block.
        Vector3f half = new Vector3f(scale * 0.5F, scale * 0.5F, scale * 0.5F).rotate(r.turn);
        CompoundTag t = new CompoundTag();
        t.m_128365_("translation", floats((float) offset.f_82479_ - half.x, (float) offset.f_82480_ - half.y, (float) offset.f_82481_ - half.z));
        t.m_128365_("left_rotation", floats(r.turn.x, r.turn.y, r.turn.z, r.turn.w));
        t.m_128365_("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        t.m_128365_("scale", floats(scale, scale, scale));
        return t;
    }

    /** At its place in the shell, but drawn down at the ground it comes from, small. */
    private static Display.BlockDisplay spawnRock(ServerLevel level, Rock r) {
        Display.BlockDisplay d = EntityType.f_268573_.m_20615_(level);
        if (d == null) {
            return null;
        }
        d.m_6034_(r.place.f_82479_, r.place.f_82480_, r.place.f_82481_);
        CompoundTag tag = d.m_20240_(new CompoundTag());
        tag.m_128365_("block_state", NbtUtils.m_129202_(r.state));
        tag.m_128365_("transformation", transform(r, r.from.m_82546_(r.place), CHUNK_SCALE));
        tag.m_128405_("interpolation_duration", 0);
        tag.m_128405_("start_interpolation", -1);
        d.m_20258_(tag);
        level.m_7967_(d);
        return d;
    }

    /** Flies up into place over its travel time (the client interpolates it). */
    private static void launch(Rock r) {
        CompoundTag tag = r.e.m_20240_(new CompoundTag());
        tag.m_128365_("transformation", transform(r, Vec3.f_82478_, ROCK_SCALE));
        tag.m_128405_("interpolation_duration", r.travel);
        tag.m_128405_("start_interpolation", 0);
        r.e.m_20258_(tag);
    }

    /** Closed: sealed for good. */
    private static void seal(Seal s, ServerLevel level) {
        s.sealed = true;
        LivingEntity target = s.target;
        Vec3 c = s.center;
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 6.0F, 0.5F);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11738_, SoundSource.PLAYERS, 4.0F, 0.5F);
        level.m_8767_(ParticleTypes.f_123796_, c.f_82479_, c.f_82480_, c.f_82481_, 80, SHELL, SHELL, SHELL, 0.1D);
        for (ServerPlayer sp : viewers(s)) {
            NinjaNet.shake(sp, 3.0F);
            sp.m_5661_(Component.m_237113_("SEALED").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        }
        if (!target.m_6084_()) {
            return;
        }
        strip(target);
        if (EdoTensei.isEdo(target)) {
            // An Edo Tensei body sealed: the reanimation ends, and the soul goes back to the player.
            EdoTensei.release((ServerPlayer) target, "Sealed - Edo Tensei ended");
            LOG.info("Six Paths Seal: sealed Edo Tensei body {}", target);
            return;
        }
        ServerPlayer by = s.any();
        DamageSource source = ItemJutsu.causeSenjutsuDamage(by, by);
        // A real death, not a K.O.
        KO.bypass = true;
        try {
            target.f_19802_ = 0;
            target.m_6469_(source, Float.MAX_VALUE);
            if (target instanceof ServerPlayer tp && tp.m_6084_()) {
                // Nothing saves you from this one.
                tp.m_21153_(0.0F);
                tp.m_6667_(source);
            }
        } finally {
            KO.bypass = false;
        }
        if (target instanceof ServerPlayer tp) {
            tp.m_20242_(false);
            Component msg = Component.m_237113_(tp.m_7755_().getString() + " was sealed away for good by "
                    + (s.naruto != null && s.sasuke != null ? name(s.naruto) + " and " + name(s.sasuke) : name(by)))
                    .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
            level.m_7654_().m_6846_().m_240416_(msg, false);
        }
        LOG.info("Six Paths Seal: sealed {} (alive after: {})", target, target.m_6084_());
    }

    /**
     * The seal takes their Ten-Tails (they're no longer its jinchuriki) and their Rinne Sharingan: every Rinnegan with
     * it awakened, and the Six Paths robe that comes with it. Before they die, so none of it drops.
     */
    private static void strip(LivingEntity target) {
        if (!(target instanceof ServerPlayer p)) {
            return;
        }
        try {
            if (EntityBijuManager.getTails(p) == 10) {
                EntityBijuManager.unsetPlayerAsJinchuriki(p);
                LOG.info("Six Paths Seal: {} is no longer the Ten-Tails' jinchuriki", p.m_7755_().getString());
            }
        } catch (RuntimeException ex) {
            LOG.warn("Six Paths Seal: couldn't take the Ten-Tails from {}", p.m_7755_().getString(), ex);
        }
        Inventory inv = p.m_150109_();
        int removed = 0;
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack stack = inv.m_8020_(i);
            Item item = stack.m_41720_();
            boolean rinne = item instanceof ItemRinnegan.Base && ItemRinnegan.isRinnesharinganActivated(stack);
            if (rinne || item == ItemRinnegan.body() || item == ItemRinnegan.legs()) {
                inv.m_6836_(i, ItemStack.f_41583_);
                removed++;
            }
        }
        if (removed > 0) {
            LOG.info("Six Paths Seal: took {} Rinne Sharingan item(s) from {}", removed, p.m_7755_().getString());
        }
    }

    /** The planetoid breaks up and goes; anyone still held is let go. */
    private static void crumble(Seal s) {
        if (s.target.m_9236_() instanceof ServerLevel level) {
            for (Rock r : s.rocks) {
                if (r.e != null && !r.e.m_213877_()) {
                    if (RAND.nextInt(4) == 0) {
                        BlockParticleOption bits = new BlockParticleOption(ParticleTypes.f_123794_, r.state);
                        level.m_8767_(bits, r.place.f_82479_, r.place.f_82480_, r.place.f_82481_, 6, 0.5D, 0.5D, 0.5D, 0.1D);
                    }
                    r.e.m_146870_();
                }
            }
            if (s.center != null && !s.rocks.isEmpty()) {
                level.m_6263_(null, s.center.f_82479_, s.center.f_82480_, s.center.f_82481_, SoundEvents.f_12442_, SoundSource.PLAYERS, 4.0F, 0.6F);
            }
        }
        for (ServerPlayer p : new ServerPlayer[] {s.naruto, s.sasuke}) {
            if (p != null) {
                p.m_20242_(false);
                stopPose(p);
            }
        }
        if (s.target instanceof ServerPlayer tp) {
            tp.m_20242_(false);
        }
    }
}
