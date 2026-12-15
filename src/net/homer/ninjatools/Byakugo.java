package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.Chakra;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import net.narutomod.procedure.ProcedureUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tsunade (needs ShinobiCraft's Medical Ninjutsu, narutomod:iryo; ShinobiCraft already has her strength, Chakra
 * Enhanced Strength, and a healing mode, Cellular Activation, so this is the part it lacks):
 * - BYAKUGO, the Strength of a Hundred Seal (Modes menu): the seal on your forehead released for DURATION. A hit that
 *   would kill you leaves you at 1 health instead and the seal heals you right back up (Creation Rebirth), once per
 *   release; you heal a little all the time; it drinks chakra while it's on.
 * - HEAVENLY FOOT OF PAIN (Ultimates.HEAVENLY_FOOT, with Byakugo on): up high above them (or, with no one in front,
 *   above where she looks) and a falling axe kick that drives them into the ground, the ground cracking open. The
 *   higher she falls from (leap from up high to fall further), the bigger the crater, fissures and chasm.
 * Logged as "[ninjatools/byakugo]".
 */
final class Byakugo {
    private static final Logger LOG = LogManager.getLogger("ninjatools/byakugo");
    private static final long DURATION = 1800L;
    private static final double START_CHAKRA = 0.3D;
    private static final double DRAIN_PER_SECOND = 0.005D;
    private static final float REGEN_PER_SECOND = 0.015F;
    private static final int REBIRTH = 40;
    private static final ParticleOptions SEAL = new DustParticleOptions(new Vector3f(0.6F, 0.2F, 0.85F), 0.8F);
    private static final ParticleOptions LINES = new DustParticleOptions(new Vector3f(0.15F, 0.1F, 0.2F), 1.0F);

    private static final Map<Player, Long> UNTIL = new WeakHashMap<>();
    private static final Map<Player, Boolean> REBORN = new WeakHashMap<>();
    private static final Map<Player, Integer> HEALING = new WeakHashMap<>();

    // Heavenly Foot of Pain
    /** Up high and hanging there (slow motion, screens dim), then the drop. */
    private static final int HANG = 12;
    /** The chasm splits outward over CHASM ticks after the impact (times sqrt of the fall's scale). */
    private static final int CHASM = 8;
    private static final double CHASM_HALF = 22.0D;
    /** She leaps this high above where she is (or above them); the fall from there to the ground sets how much breaks. */
    private static final double LEAP = 22.0D;
    /** No ceiling on the fall (4.218.6 capped it at 100 and took her down to 100 above the ground: the user went
     *  super high and it teleported her lower); the destruction stops growing at 4x (88 blocks). */
    /** Fastest she comes down, blocks per tick, sent to her own side (NinjaNet.selfMotion: a motion packet can't
     *  carry more than 3.9); under the server's 10 a tick. The impact waits for her to land; `impact` is the latest. */
    private static final double DROP_SPEED = 9.0D;
    /** Hopping out of the crater: a plain motion packet, so under 3.9. */
    private static final double POP_SPEED = 3.6D;
    private static final float FOOT_RAW = 150.0F;
    private static final float CRACK_RAW = 25.0F;
    private static final double CRACK_R = 7.0D;
    /** After landing: this many ticks in the crater, then she hops back out onto the rim (POP ticks in the air). */
    private static final int POP_AT = 4;
    private static final int POP = 12;
    /** With no one in front: where you look, this far at most. */
    private static final double AIM = 48.0D;

    private static final class Foot {
        final ServerPlayer p;
        /** Whoever was in front, or null: then she comes down on `land`. */
        final LivingEntity t;
        final ServerLevel level;
        final Vec3 dir;
        final Vec3 land;
        /** How far she falls, and that over LEAP (1 from the ground, up to 4): how much of everything. */
        final double fall;
        final double k;
        final int impact;
        final int chasmTicks;
        final double chasmHalf;
        final java.util.Random rnd = new java.util.Random();
        Vec3 centre;
        int age;
        /** The tick she really landed (0 until then). */
        int landedAt;
        /** Where she hops out to (the rim, beside the chasm), once she has. */
        Vec3 rim;
        int chasmDug;

        Foot(ServerPlayer p, LivingEntity t, ServerLevel level, Vec3 dir, Vec3 land, double fall) {
            this.p = p;
            this.t = t;
            this.level = level;
            this.dir = dir;
            this.land = land;
            this.fall = fall;
            this.k = Math.max(1.0D, Math.min(4.0D, fall / LEAP));
            this.impact = HANG + Math.max(6, Math.min(80, (int) Math.ceil(fall / DROP_SPEED) + 4));
            this.chasmTicks = (int) Math.round(CHASM * Math.sqrt(k));
            this.chasmHalf = CHASM_HALF * Math.pow(k, 0.6D);
        }

        /** Grows with the fall: sqrt by default. */
        double grow(double base) {
            return base * Math.sqrt(k);
        }
    }

    /**
     * The first ground at or below `from`, however far down (4.218.5 only looked 64 down and, flying 80 up, took her
     * own height for the ground: she landed on nothing and nothing broke). Null only over the void.
     */
    private static Vec3 groundBelow(ServerLevel level, Vec3 from) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos((int) Math.floor(from.f_82479_), (int) Math.floor(from.f_82480_),
                (int) Math.floor(from.f_82481_));
        while (pos.m_123342_() > level.m_141937_()) {
            if (level.m_8055_(pos).m_280555_()) {
                return new Vec3(from.f_82479_, pos.m_123342_() + 1.0D, from.f_82481_);
            }
            pos.m_122173_(net.minecraft.core.Direction.DOWN);
        }
        return null;
    }

    /** No one in front: the ground where she looks (up to AIM away), or a little ahead of her. */
    private static Vec3 aimed(ServerPlayer p, ServerLevel level) {
        Vec3 eye = p.m_146892_();
        Vec3 end = eye.m_82549_(p.m_20154_().m_82490_(AIM * 3.0D));
        net.minecraft.world.phys.BlockHitResult hit = level.m_45547_(new net.minecraft.world.level.ClipContext(eye, end,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
        Vec3 at = hit.m_6662_() == net.minecraft.world.phys.HitResult.Type.MISS
                ? p.m_20182_().m_82549_(NinjaCombat.flatLook(p).m_82490_(14.0D)).m_82520_(0.0D, 2.0D, 0.0D)
                : hit.m_82450_().m_82520_(0.0D, 0.5D, 0.0D);
        Vec3 g = groundBelow(level, at);
        if (g == null) {
            g = groundBelow(level, p.m_20182_());
        }
        return g != null ? g : new Vec3(at.f_82479_, p.m_20186_(), at.f_82481_);
    }

    private static final List<Foot> FEET = new ArrayList<>();

    private Byakugo() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Byakugo::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(Byakugo::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, Byakugo::onDamage);
    }

    static boolean active(Player p) {
        Long until = UNTIL.get(p);
        return until != null && p.m_9236_().m_46467_() < until;
    }

    static boolean has(ServerPlayer p) {
        Item iryo = ForgeRegistries.ITEMS.getValue(new ResourceLocation("narutomod", "iryo"));
        if (iryo == null) {
            return false;
        }
        var stack = ProcedureUtils.getMatchingItemStack(p, iryo);
        return stack != null && !stack.m_41619_();
    }

    /** Modes menu: release the seal, or close it. */
    static void toggle(ServerPlayer p) {
        if (active(p)) {
            end(p, "Byakugo sealed again");
            return;
        }
        if (!has(p)) {
            p.m_5661_(Component.m_237113_("Byakugo needs Medical Ninjutsu").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (!chakra.consume(chakra.getMax() * START_CHAKRA)) {
            p.m_5661_(Component.m_237113_("Byakugo: not enough chakra (30%)").m_130940_(ChatFormatting.RED), true);
            return;
        }
        UNTIL.put(p, p.m_9236_().m_46467_() + DURATION);
        REBORN.remove(p);
        NinjaNet.byakugoSeal(p, true);
        ServerLevel level = (ServerLevel) p.m_9236_();
        // The seal opens: the marks run out over the body from the forehead.
        for (int i = 0; i < 40; i++) {
            double a = i * Math.PI * 2.0D / 40.0D;
            double y = 1.0D + (i % 8) * 0.12D;
            level.m_8767_(LINES, p.m_20185_() + Math.cos(a) * 0.4D, p.m_20186_() + y, p.m_20189_() + Math.sin(a) * 0.4D, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        level.m_8767_(SEAL, p.m_20185_(), p.m_20188_() + 0.2D, p.m_20189_(), 20, 0.1D, 0.1D, 0.1D, 0.0D);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_144243_, SoundSource.PLAYERS, 1.5F, 0.6F);
        p.m_5661_(Component.m_237113_("BYAKUGO: STRENGTH OF A HUNDRED SEAL").m_130944_(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), true);
        LOG.info("{} releases the Byakugo seal", p.m_7755_().getString());
    }

    private static void end(Player p, String why) {
        UNTIL.remove(p);
        HEALING.remove(p);
        if (p instanceof ServerPlayer sp) {
            NinjaNet.byakugoSeal(sp, false);
        }
        p.m_5661_(Component.m_237113_(why).m_130940_(ChatFormatting.GRAY), true);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        Player p = event.player;
        if (event.phase != TickEvent.Phase.END || p.m_9236_().f_46443_ || !UNTIL.containsKey(p)) {
            return;
        }
        if (!active(p) || !p.m_6084_()) {
            end(p, "Byakugo's seal closes");
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        Integer heal = HEALING.get(p);
        if (heal != null) {
            // Creation Rebirth: back up to full over REBIRTH ticks.
            p.m_5634_(p.m_21233_() / REBIRTH);
            level.m_8767_(SEAL, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 3, 0.3D, 0.6D, 0.3D, 0.0D);
            if (heal <= 1) {
                HEALING.remove(p);
            } else {
                HEALING.put(p, heal - 1);
            }
        }
        if (p.f_19797_ % 20 == 0) {
            p.m_5634_(p.m_21233_() * REGEN_PER_SECOND);
            if (p instanceof ServerPlayer sp) {
                Chakra.PathwayPlayer chakra = Chakra.pathway(sp);
                if (!chakra.consume(chakra.getMax() * DRAIN_PER_SECOND)) {
                    end(p, "Byakugo: out of chakra");
                    return;
                }
            }
        }
        if (p.f_19797_ % 40 == 0 && p instanceof ServerPlayer sp) {
            // The diamond on the forehead (drawn by ByakugoClient), kept up for anyone who comes into view.
            NinjaNet.byakugoSeal(sp, true);
        }
    }

    /** A killing blow with the seal released: left at 1 health, and the seal heals you back up. */
    private static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !active(p) || REBORN.containsKey(p)) {
            return;
        }
        if (event.getAmount() < p.m_21223_()) {
            return;
        }
        event.setAmount(Math.max(0.0F, p.m_21223_() - 1.0F));
        REBORN.put(p, true);
        HEALING.put(p, REBIRTH);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(SEAL, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 60, 0.5D, 0.9D, 0.5D, 0.0D);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_144243_, SoundSource.PLAYERS, 2.0F, 0.4F);
        p.m_5661_(Component.m_237113_("CREATION REBIRTH!").m_130944_(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), true);
        LOG.info("{}: Creation Rebirth", p.m_7755_().getString());
    }

    // ---- Heavenly Foot of Pain ----------------------------------------------------------------------------------

    static boolean footAvailable(ServerPlayer p) {
        return active(p);
    }

    /** On `t` if someone was in front, otherwise null: where she looks. */
    static void foot(ServerPlayer p, LivingEntity t) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 dir;
        Vec3 land;
        double topY;
        if (t != null) {
            Vec3 d = t.m_20182_().m_82546_(p.m_20182_());
            d = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
            dir = d.m_82556_() < 1.0E-4D ? NinjaCombat.flatLook(p) : d.m_82541_();
            Vec3 g = groundBelow(level, t.m_20182_().m_82520_(0.0D, 0.5D, 0.0D));
            land = g != null ? g : t.m_20182_();
            topY = Math.max(p.m_20186_(), t.m_20186_() + t.m_20206_());
        } else {
            dir = NinjaCombat.flatLook(p);
            land = aimed(p, level);
            topY = p.m_20186_();
        }
        double apexY = Math.max(topY, land.f_82480_) + LEAP;
        double fall = apexY - land.f_82480_;
        Vec3 centre = t != null ? t.m_20182_() : land;
        Vec3 above = new Vec3(centre.f_82479_ - dir.f_82479_ * 1.2D, apexY, centre.f_82481_ - dir.f_82481_ * 1.2D);
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.f_82479_, dir.f_82481_));
        level.m_8767_(ParticleTypes.f_123759_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 10, 0.3D, 0.5D, 0.3D, 0.02D);
        if (p.m_150110_().f_35935_) {
            // A dive, not a hover: flying (creative, or a mode's flight) would hold her up.
            p.m_150110_().f_35935_ = false;
            p.m_6885_();
        }
        p.f_8906_.m_9774_(above.f_82479_, above.f_82480_, above.f_82481_, yaw, 60.0F);
        p.m_183634_();
        Foot f = new Foot(p, t, level, dir, land, fall);
        NinjaCombat.holdPose(p, "ninjatools:axe_kick");
        NinjaCombat.freeze(p, HANG, null);
        if (t != null) {
            NinjaCombat.freeze(t, f.impact + 1, null);
        }
        // Hanging up there: held in slow motion, screens dimmed.
        NinjaNet.superFx(p, 0, HANG);
        NinjaNet.slowMo(p, HANG + 4);
        if (t instanceof ServerPlayer tp) {
            NinjaNet.superFx(tp, 0, HANG);
            NinjaNet.slowMo(tp, HANG + 4);
        }
        NinjaNet.byakugoSeal(p, true);
        Component title = Component.m_237113_("HEAVENLY FOOT OF PAIN").m_130944_(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D + fall) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 25, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        level.m_6263_(null, above.f_82479_, above.f_82480_, above.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 2.0F, 0.6F);
        FEET.add(f);
        LOG.info("{} Heavenly Foot of Pain on {}: fall {} (x{})", p.m_7755_().getString(), t == null ? "the ground" : t.m_7755_().getString(),
                String.format("%.1f", fall), String.format("%.2f", f.k));
    }

    static boolean footBusy(ServerPlayer p) {
        for (Foot f : FEET) {
            if (f.p == p) {
                return true;
            }
        }
        return false;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FEET.isEmpty()) {
            return;
        }
        for (Iterator<Foot> it = FEET.iterator(); it.hasNext(); ) {
            Foot f = it.next();
            int age = ++f.age;
            boolean done = !f.p.m_6084_() || f.p.m_9236_() != f.level;
            try {
                if (!done && (f.landedAt == 0 || age <= f.landedAt + POP_AT + POP + 10)) {
                    // Her own fall never hurts her.
                    f.p.m_183634_();
                }
                Vec3 aim = f.t != null && f.t.m_6084_() ? f.t.m_20182_().m_82520_(0.0D, f.t.m_20206_(), 0.0D) : f.land;
                if (!done && f.landedAt == 0 && age > HANG + 1 && (f.p.m_20182_().m_82554_(aim) < 2.0D || f.p.m_20096_() || age >= f.impact)) {
                    // She is down (or out of time: then put her down on the spot).
                    if (f.p.m_20182_().m_82554_(aim) > 3.0D) {
                        f.p.f_8906_.m_9774_(aim.f_82479_, aim.f_82480_, aim.f_82481_, f.p.m_146908_(), f.p.m_146909_());
                    }
                    f.landedAt = age;
                    impact(f);
                    LOG.info("landed {} ticks into the drop ({} at most)", age - HANG, f.impact - HANG);
                }
                if (!done && f.landedAt == 0 && age >= HANG) {
                    // The drop, steered onto them (or the spot) every tick, never faster than a motion packet carries.
                    Vec3 to = aim.m_82546_(f.p.m_20182_());
                    Vec3 v = to.m_82490_(1.0D / Math.max(1, f.impact - age - 2));
                    if (v.m_82553_() > DROP_SPEED) {
                        v = v.m_82541_().m_82490_(DROP_SPEED);
                    }
                    if (age == HANG) {
                        // Once the hang's hold lets go.
                        NinjaCombat.freeze(f.p, 1, v);
                    } else if (age > HANG + 1) {
                        // Her side moves her (no 3.9 cap); the server's copy keeps its movement check happy.
                        f.p.m_20256_(v);
                        NinjaNet.selfMotion(f.p, v);
                    }
                    if (age == HANG) {
                        f.level.m_6263_(null, f.p.m_20185_(), f.p.m_20186_(), f.p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 2.0F, 0.4F);
                    }
                }
                if (!done && age > HANG && f.landedAt == 0) {
                    // A streak of chakra behind her as she comes down, longer the faster she falls.
                    Vec3 at = f.p.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
                    double len = Math.max(4.5D, DROP_SPEED * 1.6D);
                    NinjaNet.airSlice(f.level, AirSliceClient.BLUE_LINE, at.m_82520_(0.0D, len, 0.0D), at, 12);
                }
                if (!done && f.landedAt > 0 && age > f.landedAt && age <= f.landedAt + f.chasmTicks && f.centre != null) {
                    chasm(f, age - f.landedAt);
                }
                if (!done && f.landedAt > 0 && f.centre != null && age == f.landedAt + POP_AT) {
                    popOut(f);
                }
                if (!done && f.rim != null && age == f.landedAt + POP_AT + POP + 2 && f.p.m_20182_().m_82554_(f.rim) > 3.0D) {
                    // Didn't make it out (caught on the rubble): put her up there.
                    f.p.f_8906_.m_9774_(f.rim.f_82479_, f.rim.f_82480_, f.rim.f_82481_, f.p.m_146908_(), f.p.m_146909_());
                }
                if (f.landedAt > 0 && age > Math.max(f.landedAt + f.chasmTicks, f.landedAt + POP_AT + POP + 2)) {
                    done = true;
                }
            } catch (RuntimeException ex) {
                LOG.error("Heavenly Foot of Pain failed", ex);
                done = true;
            }
            if (done) {
                f.p.m_183634_();
                it.remove();
            }
        }
    }

    /**
     * The ground really breaks (the user: these looked nothing like ultimates): jagged fissures split out through the
     * ground in every direction, and slabs of it are thrown up into the air, coming down as rubble (real falling blocks).
     */
    private static void shatter(Foot f, Vec3 c) {
        java.util.Random rnd = new java.util.Random();
        int fissures = (int) Math.round(9 + 3 * (f.k - 1.0D));
        int maxThrown = (int) f.grow(60.0D);
        double reachK = Math.pow(f.k, 0.6D);
        int thrown = 0;
        for (int i = 0; i < fissures; i++) {
            double a = i * Math.PI * 2.0D / fissures + rnd.nextDouble() * 0.5D;
            double len = (12.0D + rnd.nextDouble() * 8.0D) * reachK;
            for (double d = 5.0D; d < len; d += 1.0D) {
                a += (rnd.nextDouble() - 0.5D) * 0.35D;
                int x = (int) Math.floor(c.f_82479_ + Math.cos(a) * d);
                int z = (int) Math.floor(c.f_82481_ + Math.sin(a) * d);
                int top = f.level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                if (Math.abs(top - c.f_82480_) > 6) {
                    continue;
                }
                // Deeper and wider near her, a crack at the far end.
                int depth = (int) Math.round((d < len * 0.5D ? 3 : d < len * 0.8D ? 2 : 1) * Math.sqrt(f.k));
                for (int dy = 0; dy < depth; dy++) {
                    breakable(f, new BlockPos(x, top - dy, z), rnd.nextInt(6) == 0 && thrown < maxThrown, rnd);
                }
                if (d < len * 0.5D) {
                    BlockPos side = new BlockPos(x + (int) Math.round(-Math.sin(a)), top, z + (int) Math.round(Math.cos(a)));
                    if (breakable(f, side, rnd.nextInt(4) == 0 && thrown < maxThrown, rnd)) {
                        thrown++;
                    }
                }
            }
        }
        // Slabs of ground round the crater thrown up.
        for (int i = 0; i < (int) f.grow(40.0D); i++) {
            double a = rnd.nextDouble() * Math.PI * 2.0D;
            double d = f.grow(6.0D) + rnd.nextDouble() * f.grow(4.0D);
            int x = (int) Math.floor(c.f_82479_ + Math.cos(a) * d);
            int z = (int) Math.floor(c.f_82481_ + Math.sin(a) * d);
            int top = f.level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            if (Math.abs(top - c.f_82480_) <= 6) {
                breakable(f, new BlockPos(x, top, z), true, rnd);
            }
        }
    }

    /**
     * The crater, dug here (ShinobiCraft's spherical explosion does nothing when the world has mobGriefing off): a bowl
     * radius R, deepest in the middle (R * 0.6), its rim chunks thrown up. Returns how many blocks went.
     */
    private static int crater(Foot f, Vec3 c, double radius) {
        int n = 0;
        int cx = (int) Math.floor(c.f_82479_);
        int cz = (int) Math.floor(c.f_82481_);
        int ground = (int) Math.floor(c.f_82480_) - 1;
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz) + f.rnd.nextDouble() * 0.8D;
                if (d > radius) {
                    continue;
                }
                int x = cx + dx;
                int z = cz + dz;
                int top = f.level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                if (top > ground + radius || top < ground - radius) {
                    continue;
                }
                int bottom = ground - (int) Math.round(radius * 0.6D * Math.sqrt(1.0D - (d / radius) * (d / radius)));
                for (int y = top; y >= bottom; y--) {
                    boolean toss = y == top && d > radius * 0.6D && f.rnd.nextInt(4) == 0;
                    if (breakable(f, new BlockPos(x, y, z), toss, f.rnd)) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    /** Breaks a ground block (not bedrock and the like): thrown up as a falling block, or just gone. */
    private static boolean breakable(Foot f, BlockPos pos, boolean throwIt, java.util.Random rnd) {
        net.minecraft.world.level.block.state.BlockState st = f.level.m_8055_(pos);
        if (st.m_60795_() || st.m_60800_(f.level, pos) < 0.0F || st.m_60800_(f.level, pos) > 50.0F || f.level.m_7702_(pos) != null) {
            return false;
        }
        if (throwIt) {
            net.minecraft.world.entity.item.FallingBlockEntity fb = net.minecraft.world.entity.item.FallingBlockEntity.m_201971_(f.level, pos, st);
            Vec3 out = Vec3.m_82512_(pos).m_82546_(f.centre != null ? f.centre : f.land);
            out = new Vec3(out.f_82479_, 0.0D, out.f_82481_);
            out = out.m_82556_() < 1.0E-4D ? Vec3.f_82478_ : out.m_82541_();
            fb.m_20334_(out.f_82479_ * (0.2D + rnd.nextDouble() * 0.3D), 0.6D + rnd.nextDouble() * 0.6D, out.f_82481_ * (0.2D + rnd.nextDouble() * 0.3D));
            fb.f_19864_ = true;
        } else {
            f.level.m_7731_(pos, net.minecraft.world.level.block.Blocks.f_50016_.m_49966_(), 3);
        }
        return true;
    }

    /**
     * The earth splits: a chasm racing out both ways along her kick, wide and deep near her, narrowing to a crack; its
     * edges heaved up into jagged ridges; chunks of it thrown up into the air (real falling blocks, they land as rubble).
     */
    private static void chasm(Foot f, int step) {
        double d0 = f.chasmHalf * (step - 1) / f.chasmTicks;
        double d1 = f.chasmHalf * step / f.chasmTicks;
        double wide = Math.pow(f.k, 0.35D);
        double deepK = Math.pow(f.k, 0.45D);
        int maxThrown = (int) f.grow(30.0D);
        int reach = (int) Math.round(f.grow(8.0D));
        Vec3 side = new Vec3(-f.dir.f_82481_, 0.0D, f.dir.f_82479_);
        int thrown = 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            for (double d = d0; d < d1; d += 0.5D) {
                double k = d / f.chasmHalf;
                double half = (4.0D * (1.0D - k) + 0.8D) * wide;
                int depth = (int) Math.round((9.0D * (1.0D - k) + 1.0D) * deepK);
                double wiggle = Math.sin(d * 0.7D + sign) * 1.2D;
                Vec3 mid = f.centre.m_82549_(f.dir.m_82490_(sign * d)).m_82549_(side.m_82490_(wiggle));
                for (double w = -half; w <= half; w += 0.7D) {
                    Vec3 at = mid.m_82549_(side.m_82490_(w));
                    int x = (int) Math.floor(at.f_82479_);
                    int z = (int) Math.floor(at.f_82481_);
                    int top = f.level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                    if (Math.abs(top - f.centre.f_82480_) > reach) {
                        continue;
                    }
                    int deep = (int) Math.round(depth * (1.0D - Math.abs(w) / (half + 0.5D)) + 1);
                    for (int dy = 0; dy < deep; dy++) {
                        boolean toss = dy == 0 && thrown < maxThrown && f.rnd.nextInt(5) == 0;
                        if (breakable(f, new BlockPos(x, top - dy, z), toss, f.rnd)) {
                            f.chasmDug++;
                            if (toss) {
                                thrown++;
                            }
                        }
                    }
                }
                // The edges heaved up: ridges of the ground's own blocks.
                for (int e = -1; e <= 1; e += 2) {
                    Vec3 at = mid.m_82549_(side.m_82490_(e * (half + 1.0D)));
                    int x = (int) Math.floor(at.f_82479_);
                    int z = (int) Math.floor(at.f_82481_);
                    int top = f.level.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                    BlockPos ground = new BlockPos(x, top, z);
                    net.minecraft.world.level.block.state.BlockState st = f.level.m_8055_(ground);
                    if (st.m_60795_() || f.level.m_7702_(ground) != null || st.m_60800_(f.level, ground) < 0.0F) {
                        continue;
                    }
                    int lift = 1 + (int) Math.round((1.0D - k) * 2.0D * deepK * f.rnd.nextDouble());
                    for (int up = 1; up <= lift; up++) {
                        BlockPos p = ground.m_6630_(up);
                        if (f.level.m_8055_(p).m_60795_()) {
                            f.level.m_7731_(p, st, 3);
                        }
                    }
                }
            }
            // Dust bursting out of the split as it runs.
            Vec3 tip = f.centre.m_82549_(f.dir.m_82490_(sign * d1));
            f.level.m_8767_(ParticleTypes.f_123796_, tip.f_82479_, tip.f_82480_ + 0.5D, tip.f_82481_, 12, 1.5D, 0.6D, 1.5D, 0.05D);
        }
        f.level.m_6263_(null, f.centre.f_82479_, f.centre.f_82480_, f.centre.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F,
                0.4F + step * 0.03F);
        if (step == f.chasmTicks) {
            LOG.info("chasm done: {} blocks", f.chasmDug);
        }
        double far = f.grow(80.0D);
        for (ServerPlayer o : f.level.m_6907_()) {
            double dd = o.m_20182_().m_82554_(f.centre);
            if (dd < far) {
                NinjaNet.shake(o, (float) (2.0D * Math.sqrt(f.k) * (1.0D - dd / far * 0.7D)));
            }
        }
    }

    /**
     * Out of the hole she made: a hop up and over onto the ground beside it, across the chasm's run (the side she is
     * on), clear of the crater.
     */
    private static void popOut(Foot f) {
        Vec3 side = new Vec3(-f.dir.f_82481_, 0.0D, f.dir.f_82479_);
        Vec3 off = f.p.m_20182_().m_82546_(f.centre);
        double sign = off.f_82479_ * side.f_82479_ + off.f_82481_ * side.f_82481_ >= 0.0D ? 1.0D : -1.0D;
        double out = Math.min(12.0D, f.grow(6.0D)) + 4.0D * Math.pow(f.k, 0.35D) + 2.5D;
        Vec3 spot = f.centre.m_82549_(side.m_82490_(sign * out));
        Vec3 g = groundBelow(f.level, spot.m_82520_(0.0D, 16.0D, 0.0D));
        f.rim = g != null ? g : spot;
        // Ballistic, gravity 0.08 a tick: there in POP ticks.
        Vec3 to = f.rim.m_82546_(f.p.m_20182_());
        double vy = (to.f_82480_ + 0.5D * 0.08D * POP * POP) / POP;
        Vec3 v = new Vec3(to.f_82479_ / POP, vy, to.f_82481_ / POP);
        if (v.m_82553_() > POP_SPEED) {
            v = v.m_82541_().m_82490_(POP_SPEED);
        }
        NinjaCombat.unfreeze(f.p);
        f.p.m_20256_(v);
        f.p.f_19864_ = true;
        f.level.m_8767_(ParticleTypes.f_123796_, f.p.m_20185_(), f.p.m_20186_() + 0.3D, f.p.m_20189_(), 12, 0.5D, 0.2D, 0.5D, 0.05D);
        f.level.m_6263_(null, f.p.m_20185_(), f.p.m_20186_(), f.p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 1.0F, 1.4F);
        LOG.info("pops out to the rim {} blocks off", String.format("%.1f", out));
    }

    private static void impact(Foot f) {
        LivingEntity t = f.t;
        // The ground under them (or the spot), where it all breaks.
        Vec3 c = f.land;
        if (t != null && t.m_6084_()) {
            Vec3 g = groundBelow(f.level, t.m_20182_().m_82520_(0.0D, 0.5D, 0.0D));
            c = g != null ? g : t.m_20182_();
        }
        f.centre = c;
        double crackR = f.grow(CRACK_R);
        float more = (float) (0.85D + 0.15D * f.k);
        for (ServerPlayer o : f.level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < 72.0D) {
                NinjaNet.superFx(o, 2, 10);
            }
        }
        // The kick itself: them, or whoever she lands on.
        java.util.Set<LivingEntity> kicked = new java.util.HashSet<>();
        if (t != null && t.m_6084_()) {
            kicked.add(t);
        }
        for (LivingEntity e : f.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82400_(2.5D))) {
            if (e != f.p && e.m_6084_() && !e.m_7307_(f.p)) {
                kicked.add(e);
            }
        }
        for (LivingEntity e : kicked) {
            // Their hold lasts to the latest landing; she may be down sooner.
            NinjaCombat.unfreeze(e);
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamage(f.p, f.p), PvpMelee.jutsuShare(e, FOOT_RAW * more));
            NinjaCombat.freeze(e, 2, new Vec3(0.0D, -1.6D, 0.0D));
        }
        int dug = crater(f, c, Math.min(12.0D, f.grow(6.0D)));
        shatter(f, c);
        // The ground cracking open: rubble thrown up in a ring.
        BlockPos below = BlockPos.m_274446_(c).m_7495_();
        BlockParticleOption rubble = new BlockParticleOption(ParticleTypes.f_123794_, f.level.m_8055_(below));
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI * 2.0D / 24.0D;
            for (double r = 1.0D; r <= crackR; r += 1.5D) {
                f.level.m_8767_(rubble, c.f_82479_ + Math.cos(a) * r, c.f_82480_ + 0.2D, c.f_82481_ + Math.sin(a) * r, 4, 0.2D, 0.3D, 0.2D, 0.3D);
            }
        }
        f.level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_ + 0.5D, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        f.level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 4.0F, 0.6F);
        for (LivingEntity e : f.level.m_45976_(LivingEntity.class, new AABB(c, c).m_82400_(crackR))) {
            if (e == f.p || kicked.contains(e) || !e.m_6084_() || e.m_7307_(f.p) || e.m_20182_().m_82554_(c) > crackR) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamage(f.p, f.p), PvpMelee.jutsuShare(e, CRACK_RAW * more));
            NinjaCombat.freeze(e, 1, new Vec3(0.0D, 0.9D, 0.0D));
        }
        double far = f.grow(64.0D);
        for (ServerPlayer o : f.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(c);
            if (d < far) {
                NinjaNet.shake(o, (float) (3.0D * Math.sqrt(f.k) * (1.0D - d / far * 0.7D)));
            }
        }
        try {
            if (net.narutomod.CustomAnimations.isPlaying(f.p, "ninjatools:axe_kick")) {
                net.narutomod.CustomAnimations.stopAnimation(f.p);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
        LOG.info("Heavenly Foot of Pain lands at {}: fall {}, x{}, kicked {}, crater {} blocks, chasm {} long", c, String.format("%.1f", f.fall),
                String.format("%.2f", f.k), kicked.size(), dug, String.format("%.0f", f.chasmHalf * 2.0D));
    }
}
