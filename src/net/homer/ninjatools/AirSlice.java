package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.item.ItemKunaiHiraishin;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Celestial Air Slice: Type-Zero (Minato; sneak + Flying Thunder God key, carrying Hiraishin kunai). Reworked 4.284 from
 * the user's Storm 4 reference clip (the 4.45-4.283 version ended in a Rasengan: old/AirSlice.java.4283.4).
 *
 * 1. Scatter: KUNAI Hiraishin kunai (ShinobiCraft's own, so Flying Thunder God can warp to them afterwards) fly out in a
 *    fan and stick into the ground on a circle around the enemy you face (or a spot ahead of you). Everyone inside the
 *    circle is locked in place, and nothing can hurt you until the final strike.
 * 2. Passes (4.285 fly-through, the user's pick after 4.284's kunai-to-kunai teleports "looked literally the same as
 *    the first one"): each pass you warp onto a kunai (up in the air for the dives), then FLY a curve through the main
 *    target's chest and OVERSHOOT past them in FLY ticks (AirSliceClient.FLY: your own client steers you, smooth on your
 *    screen), the trail (AirSliceClient.ARC) following you. Flat passes, dives from above, rising ones (PASS). Anyone
 *    within LINE_REACH of the curve is cut as you go through (gold spikes) and jerked a little along the pass. A golden
 *    afterimage stays where each warp left from. Your normal camera (no cinematic: the user disliked it).
 * 3. Final strike: you appear in front of them and dash straight through in DASH ticks (blue-white streak, blue spikes, the star lit
 *    on the ground), ending past them with your back turned. They stagger STAGGER ticks, then drop face-down
 *    (FtgClient LIE) for DOWN_TICKS. The kunai stay as marks.
 *
 * SRG names: m_9236_ level, m_45976_ getEntitiesOfClass, m_20182_ position, m_20154_ getLookAngle, m_146892_
 * getEyePosition, m_6084_ isAlive, m_213877_ isRemoved, m_7307_ isAlliedTo, m_5833_ isSpectator, m_46467_ getGameTime,
 * m_7967_ addFreshEntity, m_6686_ shoot, f_36705_ pickup, m_46859_ isEmptyBlock, m_274561_ BlockPos.containing,
 * f_8906_ connection, m_9774_ teleport, m_183634_ resetFallDistance, m_6469_ hurt, m_269291_ damageSources,
 * m_269075_ playerAttack, f_19802_ invulnerableTime, m_8767_ sendParticles, m_5661_ displayClientMessage,
 * m_146908_ getYRot, m_146909_ getXRot, m_6021_ teleportTo, m_20206_ getBbHeight, m_20205_ getBbWidth.
 */
final class AirSlice {
    /** Katana slash sounds (BleachCraft's, res/assets/ninjatools/sounds/slash) for each kunai cut and the finish. */
    private static final net.minecraft.sounds.SoundEvent KUNAI_SLASH =
            net.minecraft.sounds.SoundEvent.m_262824_(new net.minecraft.resources.ResourceLocation("ninjatools", "kunai_slash"));
    private static final net.minecraft.sounds.SoundEvent KUNAI_CUT =
            net.minecraft.sounds.SoundEvent.m_262824_(new net.minecraft.resources.ResourceLocation("ninjatools", "kunai_cut"));
    private static final int KUNAI = 8;
    private static final double RADIUS = 4.5D;
    private static final double TARGET_RANGE = 20.0D;
    private static final int THROW_TICKS = 10;
    private static final int WARP_EVERY = 3;
    private static final double LINE_REACH = 1.4D;
    private static final long COOLDOWN = 300L;
    /**
     * The passes (4.285, user picked the fly-through preview tools/preview/air_slice_fly.py): {start kunai, start chest
     * height above it, end chest height above the middle, sideways bend in degrees}. You warp onto the kunai (up in the
     * air for the dives), then fly through them and OVERSHOOT past: flat, dives from above, rising.
     */
    private static final double[][] PASS = {{0, 1.0, 1.2, 20}, {3, 4.5, 1.0, -25}, {6, 1.0, 3.8, 25}, {1, 1.2, 1.0, -20},
            {4, 5.5, 1.0, 30}, {7, 1.0, 1.4, -25}, {2, 1.0, 4.2, 20}, {5, 4.8, 1.0, -30}, {0, 1.1, 1.1, 25}};
    private static final int PASSES = PASS.length;
    /** Ticks flying each pass (= WARP_EVERY: the next warp comes as one ends); the cut lands at FLY_HIT (just through them). */
    private static final int FLY = WARP_EVERY;
    private static final int FLY_HIT = 2;
    private static final double OVERSHOOT = 6.0D;
    /** The trail: head moves with you (FLY ticks), then fades. */
    private static final int ARC_LIFE = FLY + 6;
    /** How far a cut jerks them along the pass (from where they were locked). */
    private static final double JERK = 0.15D;
    /** Ticks after the lock: appear in front, dash through (DASH ticks, cut at STRIKE_AT), the knockdown. */
    private static final int APPEAR_AT = PASSES * WARP_EVERY + 3;
    private static final int DASH_AT = APPEAR_AT + 1;
    private static final int DASH = 2;
    private static final int STRIKE_AT = DASH_AT + 1;
    private static final int STAGGER = 12;
    private static final int DOWN_AT = STRIKE_AT + STAGGER;
    private static final int DOWN_TICKS = 30;
    /** Where you appear before them and end past them on the final strike. */
    private static final double STRIKE_FROM = 2.5D;
    private static final double STRIKE_TO = 2.6D;
    private static final ParticleOptions YELLOW = new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.2F), 1.3F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/airslice");

    private static final class Slice {
        final ServerPlayer player;
        final Vec3 center;
        final List<Entity> kunai = new ArrayList<>();
        final List<Vec3> spots = new ArrayList<>();
        final Set<LivingEntity> locked = new HashSet<>();
        /** Where each locked one stood (the jerks are around it). */
        final Map<LivingEntity, Vec3> homes = new HashMap<>();
        int ticks;
        Vec3 at;
        boolean struck;
        Vec3 strikeDir = new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 strikeFrom;
        /** The pass being flown: start, end, the point it passes through (chest heights). */
        Vec3 passA;
        Vec3 passB;
        Vec3 passC;
        /** 4.302: hidden during the passes (only the light lines show); whether they were invisible before. */
        boolean hidden;
        boolean wasInvisible;

        Slice(ServerPlayer player, Vec3 center) {
            this.player = player;
            this.center = center;
            this.at = player.m_20182_();
        }
    }

    private static final List<Slice> SLICES = new ArrayList<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();

    private AirSlice() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(AirSlice::onServerTick);
        // Logging out (or the server stopping) mid-slice: visible again BEFORE the player is saved, or they'd load
        // invisible (Forge fires this at the start of PlayerList.remove, before the save; 4.305.1).
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            for (Iterator<Slice> it = SLICES.iterator(); it.hasNext(); ) {
                Slice s = it.next();
                if (s.player == e.getEntity()) {
                    show(s);
                    it.remove();
                }
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, AirSlice::onAttacked);
    }

    /** Doing the move (until the final strike: the knockdown after it doesn't hold you). */
    static boolean active(Entity e) {
        for (Slice s : SLICES) {
            if (s.player == e && !s.struck) {
                return true;
            }
        }
        return false;
    }

    /** Untouchable until the final strike. */
    private static void onAttacked(LivingAttackEvent event) {
        if (active(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    static void start(ServerPlayer player, boolean hasKunai) {
        long now = player.m_9236_().m_46467_();
        Long ready = READY_AT.get(player);
        for (Slice s : SLICES) {
            if (s.player == player) {
                return;
            }
        }
        if (!hasKunai) {
            player.m_5661_(Component.m_237113_("You need Hiraishin kunai").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            player.m_5661_(Component.m_237113_("Celestial Air Slice ready in " + (ready - now + 19) / 20 + "s")
                    .m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("narutomod", "kunai_hiraishin"));
        if (item == null) {
            return;
        }
        READY_AT.put(player, now + COOLDOWN);
        Cooldowns.start(player, "Air Slice", COOLDOWN);
        LivingEntity target = aimed(player);
        Vec3 center;
        if (target != null) {
            center = target.m_20182_();
        } else {
            Vec3 look = player.m_20154_();
            Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
            flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
            center = player.m_20182_().m_82549_(flat.m_82490_(6.0D));
        }
        Slice s = new Slice(player, center);
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 from = player.m_146892_();
        for (int i = 0; i < KUNAI; i++) {
            double a = Math.PI * 2.0D * i / KUNAI;
            Vec3 spot = ground(level, center.m_82520_(Math.cos(a) * RADIUS, 0.0D, Math.sin(a) * RADIUS));
            ItemKunaiHiraishin.EntityCustom k = new ItemKunaiHiraishin.EntityCustom(player, new ItemStack(item));
            k.f_36705_ = AbstractArrow.Pickup.CREATIVE_ONLY;
            // Lob it to land on the spot in about THROW_TICKS - 2 ticks (arrow gravity 0.05 per tick).
            double t = THROW_TICKS - 2.0D;
            Vec3 d = spot.m_82546_(from);
            Vec3 v = new Vec3(d.f_82479_ / t, (d.f_82480_ + 0.5D * 0.05D * t * t) / t, d.f_82481_ / t);
            k.m_6686_(v.f_82479_, v.f_82480_, v.f_82481_, (float) v.m_82553_(), 0.0F);
            level.m_7967_(k);
            s.kunai.add(k);
            s.spots.add(spot);
        }
        SLICES.add(s);
        NinjaCombat.animate(player, "ninjatools:kunai_fan_throw", 1.0F);
        NinjaCombat.scSound(player, "swoosh", SoundEvents.f_12317_, 1.0F, 1.4F);
        player.m_5661_(Component.m_237113_("CELESTIAL AIR SLICE: TYPE-ZERO").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
        LOG.info("{} starts Celestial Air Slice at {} (target {})", player.m_7755_().getString(), center, target);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SLICES.isEmpty()) {
            return;
        }
        Iterator<Slice> it = SLICES.iterator();
        while (it.hasNext()) {
            Slice s = it.next();
            s.ticks++;
            if (!s.player.m_6084_() || s.player.m_213877_()) {
                show(s);
                it.remove();
                continue;
            }
            int t = s.ticks - THROW_TICKS;
            if (t < 0) {
                continue;
            }
            if (!s.struck) {
                s.player.m_183634_();
            }
            if (t == 0) {
                lock(s);
            }
            if (t == 0) {
                hide(s);
            }
            if (t < PASSES * WARP_EVERY && t % WARP_EVERY == 0) {
                pass(s, t / WARP_EVERY + 1);
            } else if (t < PASSES * WARP_EVERY && t % WARP_EVERY == FLY_HIT) {
                cut(s, t / WARP_EVERY + 1);
            } else if (t == APPEAR_AT) {
                appear(s);
            } else if (t == DASH_AT) {
                dash(s);
            } else if (t == STRIKE_AT) {
                strike(s);
            } else if (t == STRIKE_AT + DASH) {
                s.struck = true;
            } else if (t >= DOWN_AT) {
                show(s);
                knockdown(s);
                it.remove();
            }
        }
    }

    /** Seal life: through the passes and the strike. */
    private static final int MARK_LIFE = STRIKE_AT + 30;
    private static final double MARK_SIZE = 0.9D;

    /** Everyone inside the circle is held where they are until the knockdown. */
    private static void lock(Slice s) {
        // The seals light up under the kunai.
        ServerLevel lvl = (ServerLevel) s.player.m_9236_();
        for (Entity k : s.kunai) {
            if (!k.m_213877_()) {
                NinjaNet.airSlice(lvl, AirSliceClient.MARK, groundUnder(lvl, k.m_20182_()), new Vec3(MARK_SIZE, 0.0D, 0.0D), MARK_LIFE);
            }
        }
        AABB box = new AABB(s.center, s.center).m_82377_(RADIUS + 1.0D, 3.0D, RADIUS + 1.0D);
        for (LivingEntity e : s.player.m_9236_().m_45976_(LivingEntity.class, box)) {
            if (enemy(s.player, e)) {
                s.locked.add(e);
                s.homes.put(e, e.m_20182_());
                NinjaCombat.freeze(e, STRIKE_AT + STAGGER + 2, Vec3.f_82478_);
            }
        }
    }

    /** The kunai's spot (where it stuck, or where it was aimed if it's gone). */
    private static Vec3 kunaiPos(Slice s, int i) {
        Entity k = s.kunai.get(i);
        return k.m_213877_() ? s.spots.get(i) : k.m_20182_();
    }

    /** The locked one nearest the middle (the passes curve through them), or null. */
    private static LivingEntity main(Slice s) {
        LivingEntity main = null;
        for (LivingEntity e : s.locked) {
            if (e.m_6084_() && !e.m_213877_() && (main == null || e.m_20238_(s.center) < main.m_20238_(s.center))) {
                main = e;
            }
        }
        return main;
    }

    private static Vec3 chest(Slice s) {
        LivingEntity main = main(s);
        return main != null ? main.m_20182_().m_82520_(0.0D, main.m_20206_() * 0.6D, 0.0D) : s.center.m_82520_(0.0D, 1.15D, 0.0D);
    }

    /** You at `to`, looking at `look` (normal camera: in first person you face them). */
    private static void place(Slice s, Vec3 to, Vec3 look) {
        Vec3 d = look.m_82546_(to.m_82520_(0.0D, 1.62D, 0.0D));
        float yaw = (float) Math.toDegrees(Math.atan2(-d.f_82479_, d.f_82481_));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.f_82480_, Math.hypot(d.f_82479_, d.f_82481_)));
        s.player.f_8906_.m_9774_(to.f_82479_, to.f_82480_, to.f_82481_, yaw, pitch);
        s.player.m_20334_(0.0D, 0.0D, 0.0D);
        s.player.m_183634_();
        s.at = to;
    }

    /** Pass n (1..PASSES): warp onto its kunai, then fly a curve through the main target and past them. */
    private static void pass(Slice s, int n) {
        ServerLevel level = (ServerLevel) s.player.m_9236_();
        double[] def = PASS[n - 1];
        Vec3 kunai = kunaiPos(s, (int) def[0]);
        Vec3 c = chest(s);
        Vec3 a = kunai.m_82520_(0.0D, def[1], 0.0D);
        Vec3 d = new Vec3(c.f_82479_ - a.f_82479_, 0.0D, c.f_82481_ - a.f_82481_);
        d = d.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : d.m_82541_();
        double r = Math.toRadians(def[3]);
        Vec3 e = new Vec3(d.f_82479_ * Math.cos(r) - d.f_82481_ * Math.sin(r), 0.0D, d.f_82479_ * Math.sin(r) + d.f_82481_ * Math.cos(r));
        Vec3 ground = groundUnder(level, s.center);
        Vec3 b = new Vec3(c.f_82479_ + e.f_82479_ * OVERSHOOT, ground.f_82480_ + def[2], c.f_82481_ + e.f_82481_ * OVERSHOOT);
        s.passA = a;
        s.passB = b;
        s.passC = c;
        // You appear on the kunai, facing them (hidden since 4.302: no golden copy left behind either).
        NinjaNet.airSlice(level, AirSliceClient.MARK, groundUnder(level, kunai), new Vec3(1.3D, 1.0D, 0.0D), 8);
        place(s, a.m_82520_(0.0D, -AirSliceClient.FLY_CHEST, 0.0D), c);
        NinjaNet.airSliceTo(s.player, AirSliceClient.FLY, a, b, c, FLY);
        NinjaNet.airSlice(level, AirSliceClient.ARC, a, b, c, ARC_LIFE);
        NinjaCombat.animate(s.player, n % 2 == 0 ? "ninjatools:kunai_slash_left" : "ninjatools:kunai_slash_right", 1.0F);
        NinjaCombat.scSound(s.player, "swoosh", SoundEvents.f_12317_, 0.6F, 1.6F + n * 0.05F);
    }

    /** FLY_HIT ticks into pass n (you've just gone through them): everyone near the curve is cut. */
    private static void cut(Slice s, int n) {
        if (s.passA == null) {
            return;
        }
        ServerLevel level = (ServerLevel) s.player.m_9236_();
        Vec3 a = s.passA;
        Vec3 b = s.passB;
        Vec3 c = s.passC;
        NinjaCombat.sound(s.player, KUNAI_SLASH, 1.0F, 1.1F + n * 0.03F);
        // The curve (control point 2c - (a+b)/2, as AirSliceClient draws and flies it), in short segments.
        Vec3 p = c.m_82490_(2.0D).m_82546_(a.m_82549_(b).m_82490_(0.5D));
        List<Vec3> pts = new ArrayList<>();
        for (int i = 0; i <= 16; i++) {
            double t = i / 16.0D;
            double u = 1.0D - t;
            pts.add(a.m_82490_(u * u).m_82549_(p.m_82490_(2.0D * u * t)).m_82549_(b.m_82490_(t * t)));
        }
        Vec3 along = new Vec3(b.f_82479_ - a.f_82479_, 0.0D, b.f_82481_ - a.f_82481_);
        along = along.m_165925_() < 1.0E-4D ? Vec3.f_82478_ : along.m_82541_();
        float damage = Math.max(3.0F, NinjaCombat.moveAttack(s.player));
        AABB box = new AABB(a, b).m_82367_(new AABB(p, p)).m_82377_(LINE_REACH + 1.0D, 2.5D, LINE_REACH + 1.0D);
        int hit = 0;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, box)) {
            if (!enemy(s.player, e)) {
                continue;
            }
            Vec3 mid = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
            double best = Double.MAX_VALUE;
            for (int i = 0; i + 1 < pts.size(); i++) {
                best = Math.min(best, distanceToSegment(mid, pts.get(i), pts.get(i + 1)));
            }
            if (best > LINE_REACH + e.m_20205_() * 0.5D) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(s.player.m_269291_().m_269075_(s.player), damage);
            NinjaNet.airSlice(level, AirSliceClient.HIT, e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.6D, 0.0D), new Vec3(0.9D, 0.0D, 0.0D), 5);
            Vec3 home = s.homes.get(e);
            if (home != null) {
                moveTo(e, home.m_82549_(along.m_82490_(n % 2 == 0 ? JERK : -JERK)));
            }
            hit++;
        }
        LOG.info("Celestial Air Slice pass {}: from kunai {} ({} up) to {} ({} up), you at {}, {} hit", n, (int) PASS[n - 1][0],
                PASS[n - 1][1], b, PASS[n - 1][2], s.player.m_20182_(), hit);
    }

    private static void moveTo(LivingEntity e, Vec3 to) {
        if (e instanceof ServerPlayer sp) {
            sp.f_8906_.m_9774_(to.f_82479_, to.f_82480_, to.f_82481_, sp.m_146908_(), sp.m_146909_());
        } else {
            e.m_6021_(to.f_82479_, to.f_82480_, to.f_82481_);
        }
    }

    /** Hidden until appear(): body etc. on every client near (AirSliceClient.HIDE), the shadow via the invisible flag. */
    private static void hide(Slice s) {
        if (s.hidden) {
            return;
        }
        s.hidden = true;
        s.wasInvisible = s.player.m_20145_();
        s.player.m_6842_(true);
        int ticks = APPEAR_AT + 2;
        NinjaNet.airSliceHide(s.player, ticks);
        LOG.info("Celestial Air Slice: {} hidden for up to {} ticks", s.player.m_7755_().getString(), ticks);
    }

    private static void show(Slice s) {
        if (!s.hidden) {
            return;
        }
        s.hidden = false;
        s.player.m_6842_(s.wasInvisible || s.player.m_21023_(net.minecraft.world.effect.MobEffects.f_19609_));
        NinjaNet.airSliceHide(s.player, 0);
        LOG.info("Celestial Air Slice: {} shown again", s.player.m_7755_().getString());
    }

    /** Before the strike: you appear in front of them (on the side you were), facing them. */
    private static void appear(Slice s) {
        LivingEntity main = main(s);
        Vec3 base = main != null ? main.m_20182_() : s.center;
        // From where the last pass took you (you flew past them).
        Vec3 now = s.player.m_20182_();
        Vec3 dir = new Vec3(base.f_82479_ - now.f_82479_, 0.0D, base.f_82481_ - now.f_82481_);
        if (dir.m_165925_() < 1.0E-4D) {
            Vec3 look = s.player.m_20154_();
            dir = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        }
        dir = dir.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.m_82541_();
        s.strikeDir = dir;
        Vec3 to = base.m_82549_(dir.m_82490_(-STRIKE_FROM));
        s.strikeFrom = to;
        place(s, to, chest(s));
        show(s);
        NinjaCombat.animate(s.player, "ninjatools:kunai_slash_right", 1.0F);
        NinjaCombat.scSound(s.player, "swoosh", SoundEvents.f_12317_, 0.8F, 1.2F);
    }

    /** You dash straight through them (DASH ticks, flown by your client like a pass) and end past them, back turned. */
    private static void dash(Slice s) {
        ServerLevel level = (ServerLevel) s.player.m_9236_();
        LivingEntity main = main(s);
        Vec3 base = main != null ? main.m_20182_() : s.center;
        Vec3 from = (s.strikeFrom != null ? s.strikeFrom : s.at).m_82520_(0.0D, AirSliceClient.FLY_CHEST, 0.0D);
        Vec3 to = base.m_82549_(s.strikeDir.m_82490_(STRIKE_TO)).m_82520_(0.0D, AirSliceClient.FLY_CHEST, 0.0D);
        NinjaNet.airSliceTo(s.player, AirSliceClient.FLY, from, to, from.m_82549_(to).m_82490_(0.5D), DASH);
        NinjaNet.airSlice(level, AirSliceClient.BLUE_LINE, from.m_82520_(0.0D, 0.1D, 0.0D), to.m_82520_(0.0D, 0.1D, 0.0D), 14);
        NinjaCombat.animate(s.player, "ninjatools:air_slice_finish", 1.0F);
        NinjaCombat.scSound(s.player, "swoosh", SoundEvents.f_12317_, 1.0F, 0.9F);
    }

    /** As you go through: one big cut to everyone locked. */
    private static void strike(Slice s) {
        ServerLevel level = (ServerLevel) s.player.m_9236_();
        LivingEntity main = main(s);
        Vec3 base = main != null ? main.m_20182_() : s.center;
        Vec3 c = chest(s);
        NinjaNet.airSlice(level, AirSliceClient.HIT, c, new Vec3(1.6D, 1.0D, 0.0D), 8);
        NinjaNet.airSlice(level, AirSliceClient.STAR, groundUnder(level, s.center), new Vec3(RADIUS, 0.0D, 0.0D), 40);
        float damage = Math.max(6.0F, NinjaCombat.moveAttack(s.player) * 2.5F);
        int hit = 0;
        for (LivingEntity e : s.locked) {
            if (!e.m_6084_() || e.m_213877_()) {
                continue;
            }
            Vec3 home = s.homes.get(e);
            if (home != null) {
                moveTo(e, home);
            }
            e.f_19802_ = 0;
            e.m_6469_(s.player.m_269291_().m_269075_(s.player), damage);
            NinjaCombat.freeze(e, STAGGER + 1, Vec3.f_82478_);
            hit++;
        }
        Vec3 mid = base.m_82520_(0.0D, 1.0D, 0.0D);
        level.m_8767_(YELLOW, mid.f_82479_, mid.f_82480_, mid.f_82481_, 40, RADIUS * 0.5D, 0.8D, RADIUS * 0.5D, 0.0D);
        NinjaCombat.sound(s.player, KUNAI_CUT, 1.4F, 0.9F);
        level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_12089_, net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1.6F);
        NinjaNet.shake(s.player, 1.2F);
        LOG.info("Celestial Air Slice final strike: {} locked, {} hit, you at {}", s.locked.size(), hit, s.player.m_20182_());
    }

    /** They drop face-down (head towards where you ended up) and stay down a moment. */
    private static void knockdown(Slice s) {
        ServerLevel level = (ServerLevel) s.player.m_9236_();
        int down = 0;
        for (LivingEntity e : s.locked) {
            if (!e.m_6084_() || e.m_213877_()) {
                continue;
            }
            FtgRasengan.fx(level, FtgClient.LIE, e, s.strikeDir, DOWN_TICKS);
            NinjaCombat.freeze(e, DOWN_TICKS, Vec3.f_82478_);
            NinjaCombat.ring(e, ParticleTypes.f_123796_, 0.3D);
            NinjaCombat.sound(e, SoundEvents.f_12314_, 0.8F, 0.7F);
            down++;
        }
        if (down > 0) {
            NinjaNet.shake(s.player, 0.5F);
        }
        LOG.info("Celestial Air Slice knockdown: {} down", down);
    }

    private static boolean enemy(ServerPlayer p, LivingEntity e) {
        return e != p && e.m_6084_() && !e.m_7307_(p) && !(e instanceof ServerPlayer sp && sp.m_5833_());
    }

    /** The enemy nearest the middle of your view, within range. */
    private static LivingEntity aimed(ServerPlayer p) {
        Vec3 eye = p.m_146892_();
        Vec3 look = p.m_20154_();
        LivingEntity best = null;
        double bestDot = 0.85D;
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82400_(TARGET_RANGE))) {
            if (!enemy(p, e)) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D).m_82546_(eye);
            double dist = to.m_82553_();
            if (dist > TARGET_RANGE || dist < 1.0E-3D) {
                continue;
            }
            double dot = to.m_82490_(1.0D / dist).m_82526_(look);
            if (dot > bestDot) {
                bestDot = dot;
                best = e;
            }
        }
        return best;
    }

    /** The top of the ground at this spot (looking a few blocks up and down). */
    private static Vec3 ground(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.m_274561_(at.f_82479_, at.f_82480_ + 3.0D, at.f_82481_);
        for (int i = 0; i < 10 && level.m_46859_(pos.m_7495_()); i++) {
            pos = pos.m_7495_();
        }
        return new Vec3(at.f_82479_, pos.m_123342_(), at.f_82481_);
    }

    /** The top of the block under p (where a seal is drawn). */
    private static Vec3 groundUnder(ServerLevel level, Vec3 p) {
        BlockPos pos = BlockPos.m_274561_(p.f_82479_, p.f_82480_ + 0.5D, p.f_82481_);
        for (int i = 0; i < 6 && level.m_46859_(pos.m_7495_()); i++) {
            pos = pos.m_7495_();
        }
        return new Vec3(p.f_82479_, pos.m_123342_(), p.f_82481_);
    }

    private static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.m_82546_(a);
        double len2 = ab.m_82556_();
        double t = len2 < 1.0E-6D ? 0.0D : Math.max(0.0D, Math.min(1.0D, p.m_82546_(a).m_82526_(ab) / len2));
        return p.m_82554_(a.m_82549_(ab.m_82490_(t)));
    }
}
