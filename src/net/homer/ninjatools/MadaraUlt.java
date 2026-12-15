package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntitySusanooBase;
import net.narutomod.entity.EntitySusanooWinged;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Madara's Ultimate "Perfect Susanoo" (Ultimates.PERFECT_SUSANOO, Madara's EMS, full meter), rebuilt from the user's
 * Storm 4 clip read beat by beat (and the beat list the user approved), out of parts already proven in game, on the
 * player's own camera (no camera tricks, no grey filter, no model scaling). STAGE 1 (this build):
 *   FLARE..PUNCH: blue chakra flares round him; the Susanoo hand-grab arm (SusanooHandClient) smashes the target
 *   (impact flash), knocking them back; they're held there.
 *   EYE: a glow at his eyes. SEED: the pink seed in its blue chakra curtain (drawn by MadaraUltClient, small).
 *   RISE: a white flash and ShinobiCraft's real Perfect Susanoo forms round him (or the one he's in), blue.
 *   DRAW: it shows its sword. SWING: the horizontal swing (susanoo_slice).
 * STAGE 2 (user's tweak: the target is sent flying by the slash): CUT: the slash hits them where the uppercut left them
 *   (CUT_DAMAGE) and flings them far; RING: a full circle of the Mountain Cleaver crescent (MadaraUltClient) spreads to
 *   RING_MAX, cleaving every column round him above CUT_ABOVE (to MAX_H, tops flung outward) and cutting everyone it
 *   passes (RING_SHARE, through armor); a flash at full size.
 * A Perfect Susanoo summoned for it goes away at END. Logged as "[ninjatools/madarault]".
 *
 * SRG names: m_20182_ position, m_146908_ getYRot, m_6021_ teleportTo, m_20256_ setDeltaMovement, f_19864_ hurtMarked,
 * m_6469_ hurt, m_7998_ startRiding, m_8127_ stopRiding, m_7967_ addFreshEntity, m_146870_ discard, m_6027_ setPos,
 * m_20188_ getEyeY.
 */
final class MadaraUlt {
    private static final Logger LOG = LogManager.getLogger("ninjatools/madarault");
    static final int PUNCH = 8;
    static final int EYE = 18;
    static final int SEED = 32;
    static final int RISE = 34;
    static final int DRAW = 44;
    static final int SWING = 54;
    /** STAGE 2: the cut (target sent flying), then the ring of the cleaver crescent spreading out to RING_MAX. */
    static final int CUT = SWING + 4;
    static final int RING_END = CUT + 34;
    static final int END = RING_END + 16;
    static final double RING_MAX = 300.0D;
    static final int CUT_ABOVE = 3;
    /** No cap (was 60: anything taller was left floating above the cut, user clip 2026-11-06). */
    private static final int MAX_H = 512;
    private static final int BUDGET = 30000;
    private static final int THROWN_PER_TICK = 30;
    private static final float CUT_DAMAGE = 180.0F;
    private static final float RING_SHARE = 0.35F;
    private static final double SEEN = 260.0D;
    /** The uppercut (user's idea): they're sent this high, rising over LIFT ticks, and held up there. */
    private static final double UPPER_HEIGHT = 12.0D;
    private static final int LIFT = 8;

    private static final class Cast {
        final ServerPlayer p;
        final LivingEntity target;
        final Vec3 at;
        Vec3 targetAt;
        /** Where the uppercut caught them; they rise from here to targetAt over LIFT ticks. */
        Vec3 liftFrom;
        final float yaw;
        final int id = NEXT_ID++;
        EntitySusanooBase sus;
        boolean spawned;
        boolean targetCut;
        int t;
        final int yCut;
        double ring;
        int[] colX;
        int[] colZ;
        float[] colD;
        int next;
        final java.util.Set<LivingEntity> hit = new java.util.HashSet<>();
        Vec3 traceLast;

        Cast(ServerPlayer p, LivingEntity target, float yaw) {
            this.p = p;
            this.target = target;
            this.at = p.m_20182_();
            this.targetAt = target != null ? target.m_20182_() : null;
            this.yaw = yaw;
            this.yCut = (int) Math.floor(p.m_20186_()) + CUT_ABOVE;
        }
    }

    private static final List<Cast> CASTS = new ArrayList<>();
    private static int NEXT_ID = 1;

    private MadaraUlt() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(MadaraUlt::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return p.m_6844_(net.minecraft.world.entity.EquipmentSlot.HEAD).m_41720_() instanceof MadaraEMS;
    }

    static boolean busy(ServerPlayer p) {
        for (Cast c : CASTS) {
            if (c.p == p) {
                return true;
            }
        }
        return false;
    }

    static void start(ServerPlayer p, LivingEntity target) {
        if (busy(p)) {
            return;
        }
        float yaw = p.m_146908_();
        if (target != null) {
            Vec3 d = target.m_20182_().m_82546_(p.m_20182_());
            yaw = (float) Math.toDegrees(Math.atan2(-d.f_82479_, d.f_82481_));
        }
        CASTS.add(new Cast(p, target, yaw));
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 50, 10));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("PERFECT SUSANOO").m_130944_(ChatFormatting.BLUE, ChatFormatting.BOLD)));
        LOG.info("{} casts Perfect Susanoo{}", p.m_7755_().getString(), target != null ? " on " + target.m_7755_().getString() : "");
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && !CASTS.isEmpty()) {
            CASTS.removeIf(MadaraUlt::tick);
        }
    }

    private static Vec3 fwd(Cast c) {
        double yaw = Math.toRadians(c.yaw);
        return new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
    }

    private static boolean tick(Cast c) {
        ServerLevel level = (ServerLevel) c.p.m_9236_();
        if (!c.p.m_6084_() || c.p.m_9236_() != level) {
            finish(c);
            send(c, -1);
            return true;
        }
        c.t++;
        int t = c.t;
        hold(c);
        if (t == 1) {
            NinjaSounds.at(c.p, NinjaSounds.SUSANOO_RIB, 3.0F, 0.8F);
        }
        if (t <= PUNCH) {
            punch(c, level, t);
        }
        if (t == PUNCH + 2) {
            NinjaSounds.at(c.p, NinjaSounds.RINNEGAN_OPEN, 3.0F, 0.8F);
        }
        if (t == EYE) {
            NinjaCombat.scSound(level, c.at.m_82520_(0.0D, 2.0D, 0.0D), "susanoo", SoundEvents.f_12090_, 4.0F, 0.6F);
        }
        if (t == RISE - 2) {
            summon(c, level);
        }
        if (t == RISE) {
            for (ServerPlayer o : viewers(c)) {
                NinjaNet.superFx(o, 2, 8);
                NinjaNet.shake(o, 3.0F);
            }
            NinjaSounds.at(c.p, NinjaSounds.SUSANOO_PERFECT, 6.0F, 0.9F);
        }
        if (t >= DRAW && c.sus != null && !c.sus.m_213877_() && !c.sus.shouldShowSword()) {
            c.sus.setShowSword(true);
            NinjaSounds.at(c.sus, NinjaSounds.SUSANOO_ATTACK, 4.0F, 0.9F);
        }
        if (t == SWING && c.sus != null && !c.sus.m_213877_()) {
            NinjaCombat.animate(c.sus, "ninjatools:susanoo_slice", 0.8F);
            NinjaSounds.at(c.sus, NinjaSounds.SUSANOO_ATTACK2, 6.0F, 0.7F);
            level.m_6263_(null, c.at.f_82479_, c.at.f_82480_ + 6.0D, c.at.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 8.0F, 0.5F);
            LOG.info("swing");
            prepareRing(c);
        }
        // STAGE 2. The slash goes through them where they hang, and sends them flying.
        if (t == CUT) {
            if (c.target != null && c.target.m_6084_()) {
                c.targetCut = true;
                c.hit.add(c.target);
                c.target.f_19802_ = 0;
                c.target.m_6469_(ItemJutsu.causeJutsuDamage(c.p, c.p), CUT_DAMAGE);
                Vec3 away = c.target.m_20182_().m_82546_(c.at);
                away = new Vec3(away.f_82479_, 0.0D, away.f_82481_);
                away = away.m_82556_() < 1.0E-4D ? fwd(c) : away.m_82541_();
                c.target.m_20256_(away.m_82490_(4.5D).m_82520_(0.0D, 1.0D, 0.0D));
                c.target.f_19864_ = true;
                NinjaCombat.trackLaunch(c.p, c.target);
                NinjaCombat.hitFx(level, ClashClient.BURST, c.target.m_20182_().m_82520_(0.0D, c.target.m_20206_() * 0.5D, 0.0D), away);
                NinjaSounds.at(c.target, NinjaSounds.SUSANOO_IMPACT, 6.0F, 0.7F);
                LOG.info("cut {} and sent them flying", c.target.m_7755_().getString());
            }
            for (ServerPlayer o : viewers(c)) {
                NinjaNet.superFx(o, 2, 6);
                NinjaNet.shake(o, 4.0F);
            }
            c.ring = 6.0D;
        }
        // The ring of the cleaver crescent spreading out, cleaving everything above his feet and cutting everyone it passes.
        if (t > CUT && t <= RING_END) {
            double prev = c.ring;
            double k = (t - CUT) / (double) (RING_END - CUT);
            c.ring = 6.0D + (RING_MAX - 6.0D) * (1.0D - (1.0D - k) * (1.0D - k));
            ringHits(c, level, prev, c.ring);
            if (t % 3 == 0) {
                level.m_6263_(null, c.at.f_82479_, c.at.f_82480_ + 4.0D, c.at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 12.0F, 0.45F);
                for (ServerPlayer o : viewers(c)) {
                    NinjaNet.shake(o, 2.5F);
                }
            }
        }
        if (t == RING_END) {
            for (ServerPlayer o : viewers(c)) {
                NinjaNet.superFx(o, 2, 8);
            }
            level.m_6263_(null, c.at.f_82479_, c.at.f_82480_ + 4.0D, c.at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 16.0F, 0.35F);
        }
        if (c.colX != null && c.next < c.colX.length && t > CUT) {
            shear(c, level, t <= RING_END ? c.ring : RING_MAX + 1.0D);
        }
        send(c, t);
        if (t == END) {
            finish(c);
        }
        if (t >= END && (c.colX == null || c.next >= c.colX.length) || t > END + 400) {
            finish(c);
            send(c, -1);
            LOG.info("done");
            return true;
        }
        return false;
    }

    private static String fmt(Vec3 v) {
        return String.format("%.1f %.1f %.1f", v.f_82479_, v.f_82480_, v.f_82481_);
    }

    /** Every column round him out to RING_MAX (outside his own spot), sorted by distance. */
    private static void prepareRing(Cast c) {
        int r = (int) RING_MAX;
        List<long[]> cols = new ArrayList<>();
        int cx = (int) Math.floor(c.at.f_82479_);
        int cz = (int) Math.floor(c.at.f_82481_);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d2 = dx * dx + dz * dz;
                if (d2 > RING_MAX * RING_MAX || d2 < 36.0D) {
                    continue;
                }
                cols.add(new long[] {cx + dx, cz + dz, Float.floatToIntBits((float) Math.sqrt(d2))});
            }
        }
        cols.sort((a, b) -> Float.compare(Float.intBitsToFloat((int) a[2]), Float.intBitsToFloat((int) b[2])));
        c.colX = new int[cols.size()];
        c.colZ = new int[cols.size()];
        c.colD = new float[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            c.colX[i] = (int) cols.get(i)[0];
            c.colZ[i] = (int) cols.get(i)[1];
            c.colD[i] = Float.intBitsToFloat((int) cols.get(i)[2]);
        }
        LOG.info("ring: {} columns round him", cols.size());
    }

    /** Shear the columns out to radius upTo: everything from the cut up gone, some tops flung outward. */
    private static void shear(Cast c, ServerLevel level, double upTo) {
        int budget = BUDGET;
        int thrown = 0;
        int removed = 0;
        java.util.Random rnd = new java.util.Random(c.t * 31L + c.id);
        while (c.next < c.colX.length && c.colD[c.next] <= upTo && budget > 0) {
            int x = c.colX[c.next];
            int z = c.colZ[c.next];
            c.next++;
            int top = level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            if (top < c.yCut) {
                continue;
            }
            int to = Math.min(top, c.yCut + MAX_H);
            for (int y = to; y >= c.yCut; y--) {
                net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(x, y, z);
                net.minecraft.world.level.block.state.BlockState st = level.m_8055_(pos);
                if (st.m_60795_() || st.m_155947_() || !st.m_60819_().m_76178_()) {
                    continue;
                }
                float hard = st.m_60800_(level, pos);
                if (hard < 0.0F || hard > 50.0F) {
                    continue;
                }
                if (y == to && thrown < THROWN_PER_TICK && rnd.nextInt(6) == 0) {
                    net.minecraft.world.entity.item.FallingBlockEntity fb = net.minecraft.world.entity.item.FallingBlockEntity.m_201971_(level, pos, st);
                    Vec3 out = new Vec3(x - c.at.f_82479_, 0.0D, z - c.at.f_82481_).m_82541_();
                    fb.m_20334_(out.f_82479_ * (1.0D + rnd.nextDouble()), 0.7D + rnd.nextDouble() * 0.8D, out.f_82481_ * (1.0D + rnd.nextDouble()));
                    fb.f_19864_ = true;
                    thrown++;
                } else {
                    level.m_7731_(pos, net.minecraft.world.level.block.Blocks.f_50016_.m_49966_(), 2 | 16);
                }
                removed++;
                budget--;
            }
        }
        if (removed > 0 && c.t % 4 == 0) {
            LOG.info("ring at {}: {} blocks cleaved this tick, {} columns left", (int) upTo, removed, c.colX.length - c.next);
        }
    }

    /** Everyone the ring passes between r0 and r1 is cut once and thrown outward. */
    private static void ringHits(Cast c, ServerLevel level, double r0, double r1) {
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new net.minecraft.world.phys.AABB(c.at, c.at).m_82377_(r1 + 1.0D, 70.0D, r1 + 1.0D))) {
            if (e == c.p || e == c.sus || !e.m_6084_() || c.hit.contains(e) || e.m_7307_(c.p) || e.m_20202_() == c.p) {
                continue;
            }
            Vec3 off = e.m_20182_().m_82546_(c.at);
            double d = Math.sqrt(off.f_82479_ * off.f_82479_ + off.f_82481_ * off.f_82481_);
            if (d < r0 - 1.0D || d > r1 + 1.0D) {
                continue;
            }
            c.hit.add(e);
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(c.p, c.p), Math.max(8.0F, PvpMelee.share(e, RING_SHARE)));
            Vec3 out = new Vec3(off.f_82479_, 0.0D, off.f_82481_).m_82541_();
            e.m_20256_(out.m_82490_(3.0D).m_82520_(0.0D, 0.9D, 0.0D));
            e.f_19864_ = true;
            NinjaCombat.trackLaunch(c.p, e);
            NinjaSounds.at(e, NinjaSounds.SUSANOO_IMPACT, 3.0F, 0.8F);
        }
    }

    /** Him in place (unless riding a Susanoo), the target where the punch threw them. */
    private static void hold(Cast c) {
        if (c.t > RING_END) {
            return;
        }
        if (c.p.m_20202_() == null) {
            c.p.m_6021_(c.at.f_82479_, c.at.f_82480_, c.at.f_82481_);
            c.p.m_20256_(Vec3.f_82478_);
            c.p.f_19864_ = true;
        }
        if (c.target != null && c.target.m_6084_() && c.targetAt != null && c.t > 4 && !c.targetCut) {
            Vec3 to = c.targetAt;
            if (c.liftFrom != null && c.t < 4 + LIFT) {
                // Rising after the uppercut, fast then slowing at the top.
                double k = (c.t - 4) / (double) LIFT;
                to = c.liftFrom.m_82549_(c.targetAt.m_82546_(c.liftFrom).m_82490_(1.0D - (1.0D - k) * (1.0D - k)));
            }
            c.target.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
            c.target.m_20256_(Vec3.f_82478_);
            c.target.f_19864_ = true;
        }
    }

    /**
     * The uppercut: the Susanoo arm's fist comes up from low in front of them and drives up through them (by tick 4),
     * then follows them up a little as it fades; they fly UPPER_HEIGHT up (hold() lifts them).
     */
    private static void punch(Cast c, ServerLevel level, int t) {
        Vec3 f = fwd(c);
        Vec3 side = new Vec3(-f.f_82481_, 0.0D, f.f_82479_);
        Vec3 shoulder = c.at.m_82520_(0.0D, 0.8D, 0.0D).m_82549_(side.m_82490_(-0.9D));
        Vec3 feet = c.target != null ? c.target.m_20182_() : c.at.m_82549_(f.m_82490_(6.0D));
        double tall = c.target != null ? c.target.m_20206_() : 1.8D;
        Vec3 low = feet.m_82546_(f.m_82490_(1.5D)).m_82520_(0.0D, -0.5D, 0.0D);
        Vec3 aim = feet.m_82520_(0.0D, tall * 0.5D, 0.0D);
        float k = Math.min(1.0F, t / 4.0F);
        // From low in front of them, rising to their middle on the hit, then on up after them.
        Vec3 hand = t <= 4 ? low.m_82549_(aim.m_82546_(low).m_82490_(k)) : aim.m_82520_(0.0D, (t - 4) * 1.2D, 0.0D);
        NinjaNet.susanooHand(level, 200000 + c.id, t < 6 ? SusanooHandClient.REACH : SusanooHandClient.THROW, shoulder, hand, k, 2.6F, 0x2E5BFF);
        if (t == 4) {
            NinjaCombat.hitFx(level, ClashClient.HIT_HEAVY, aim, new Vec3(0.0D, 1.0D, 0.0D));
            for (ServerPlayer o : viewers(c)) {
                NinjaNet.shake(o, 2.5F);
            }
            if (c.target != null && c.target.m_6084_()) {
                c.target.f_19802_ = 0;
                c.target.m_6469_(ItemJutsu.causeJutsuDamage(c.p, c.p), 12.0F);
                c.liftFrom = c.target.m_20182_();
                Vec3 to = c.target.m_20182_().m_82549_(f.m_82490_(3.0D));
                c.targetAt = new Vec3(to.f_82479_, c.target.m_20186_() + UPPER_HEIGHT, to.f_82481_);
                NinjaSounds.at(c.target, NinjaSounds.SUSANOO_IMPACT, 4.0F, 0.9F);
            }
        }
    }

    /** ShinobiCraft's Perfect Susanoo round him, or the one he's already in. */
    private static void summon(Cast c, ServerLevel level) {
        if (c.p.m_20202_() instanceof EntitySusanooWinged.EntityCustom own) {
            c.sus = own;
            return;
        }
        if (c.p.m_20202_() != null) {
            c.p.m_8127_();
        }
        try {
            EntitySusanooWinged.EntityCustom sus = new EntitySusanooWinged.EntityCustom(c.p);
            sus.m_6027_(c.at.f_82479_, c.at.f_82480_, c.at.f_82481_);
            sus.m_146922_(c.yaw);
            sus.f_20883_ = c.yaw;
            sus.f_20885_ = c.yaw;
            level.m_7967_(sus);
            c.p.m_7998_(sus, true);
            c.sus = sus;
            c.spawned = true;
            LOG.info("summoned a Perfect Susanoo ({} tall)", String.format("%.1f", sus.m_20206_()));
        } catch (RuntimeException ex) {
            LOG.warn("couldn't summon the Perfect Susanoo: {}", ex.toString());
        }
    }

    private static void finish(Cast c) {
        if (c.spawned && c.sus != null && !c.sus.m_213877_()) {
            c.p.m_8127_();
            c.sus.m_146870_();
        }
    }

    private static List<ServerPlayer> viewers(Cast c) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer o : ((ServerLevel) c.p.m_9236_()).m_6907_()) {
            if (o.m_20182_().m_82554_(c.at) < SEEN) {
                out.add(o);
            }
        }
        return out;
    }

    /** MadaraUltClient: the time, where he stands, his eye height (t -1 = gone). */
    private static void send(Cast c, int t) {
        for (ServerPlayer o : viewers(c)) {
            NinjaNet.madaraUlt(o, c.id, t, c.at, (float) (c.p.m_20188_() - c.at.f_82480_), c.yaw, (float) c.ring, c.yCut);
        }
    }
}
