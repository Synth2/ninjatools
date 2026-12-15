package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.event.EventSphericalExplosion;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * The Ten Tails host's three forms (user 2026-11-16, preview tools/preview/ten_tails_forms.py OK'd): stage 1 = Obito's
 * first form, 2 = Obito's second form, 3 = Madara. ShinobiCraft gives a Ten Tails host no cloak (its toggleBijuCloak
 * stops at tails < 10), so these are the host's "cloak levels" on the same Mode key as every jinchuriki's Tailed Beast
 * mode (Modes.slotKey): press = on / next stage, sneak = off. Going on = the transformation ORB (forms, seals, shatters;
 * stage 1 when it seals, + the Sword of Nunoboko). In base the host's Rinnegan stays plain (keepPlainRinnegan); with a
 * stage on, ShinobiCraft's Rinne Sharingan works as usual (flight, buffs, its items), drawn as our forms. While a stage is on, the look (TenTailsLook) replaces
 * ShinobiCraft's Rinne Sharingan robe / spikes; with no stage on, ShinobiCraft's look is untouched.
 *
 * Stage 2 -> 3 is the PILLAR (user ref: DBFZ Galaxy Breaker; picked white core + black edges, knockback only, ~40-block
 * crater; preview tools/preview/stage3_pillar_preview.py): charge CHARGE ticks (you rise 2 blocks), then a pillar of
 * light to the sky, a crater (ShinobiCraft's EventSphericalExplosion, sphere centred above the ground so it's a bowl),
 * blocks flung out, everyone near knocked away (no damage), you float in it until HOLD_END, invulnerable throughout.
 * The stage is 3 from the eruption on. Logged as "[ninjatools/tentails]".
 *
 * SRG names: m_20194_ getServer, m_9236_ level, m_20185_/m_20186_/m_20189_ x/y/z, m_20242_ setNoGravity, m_20334_
 * setDeltaMovement, f_19864_ hurtMarked, f_8906_ connection, m_9774_ teleport, m_5661_ displayClientMessage, m_45976_
 * getEntitiesOfClass, m_6907_ players, m_6924_ getHeight, m_8055_ getBlockState, m_201971_ FallingBlockEntity.fall,
 * m_6144_ isShiftKeyDown, m_146908_ yRot, m_146909_ xRot, m_20182_ position, m_82554_ distanceTo.
 */
final class TenTailsForms {
    static final String STAGE_KEY = "ninjatools_tt_stage";
    static final int CHARGE = 12, HOLD_END = 62, END = 80;
    /** The transformation orb (user clip, preview tools/preview/tt_orb_preview.py "perfection"): forms ORB_SEAL, sealed to
     *  ORB_SHATTER, shatters to ORB_END; the stage becomes 1 when it seals (the change happens out of sight). */
    static final int ORB_SEAL = 12, ORB_SHATTER = 20, ORB_END = 44;
    /** EventSphericalExplosion radius, centred CRATER_UP above the ground: a bowl ~36 across and ~7 deep. */
    private static final int CRATER_R = 27, CRATER_UP = 20;
    private static final double PUSH_RANGE = 32.0D;
    private static final int THROWN = 70;
    private static final int SYNC_EVERY = 40;
    private static final Logger LOG = LogManager.getLogger("ninjatools/tentails");
    private static final String[] NAMES = {"", "Ten Tails: first form", "Ten Tails: second form", "Ten Tails: third stage"};

    /** A stage 2 -> 3 pillar in progress. */
    private static final class Pillar {
        final ServerPlayer p;
        final Vec3 ground;
        int t;
        /** For an orb: the stage it seals you into (1, or 2: user 2026-11-18 "give stage 2 the same as stage 1"). */
        int to = 1;

        Pillar(ServerPlayer p, Vec3 ground) {
            this.p = p;
            this.ground = ground;
        }
    }

    private static final Map<UUID, Pillar> PILLARS = new HashMap<>();
    /** Transformation orbs in progress (the same holder: ground = where you stand). */
    private static final Map<UUID, Pillar> ORBS = new HashMap<>();

    private TenTailsForms() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(TenTailsForms::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(TenTailsForms::onDeath);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, TenTailsForms::onAttacked);
    }

    static boolean host(ServerPlayer p) {
        try {
            return EntityBijuManager.getTails(p) == 10;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static int stage(ServerPlayer p) {
        return p.getPersistentData().m_128451_(STAGE_KEY);
    }

    static boolean active(ServerPlayer p) {
        return stage(p) > 0;
    }

    /** The Mode key with the Tailed Beast mode, for a Ten Tails host: on -> next stage; sneak = off. */
    static void key(ServerPlayer p, boolean sneak) {
        int s = stage(p);
        if (PILLARS.containsKey(p.m_20148_()) || ORBS.containsKey(p.m_20148_())) {
            return;
        }
        if (sneak) {
            if (s > 0) {
                set(p, 0);
                p.m_5661_(Component.m_237113_("Ten Tails form off").m_130940_(ChatFormatting.GRAY), true);
            }
            return;
        }
        if (s == 0) {
            startOrb(p, 1);
        } else if (s == 1) {
            startOrb(p, 2);   // the same orb transformation as stage 1
        } else if (s == 2) {
            startPillar(p);
        } else {
            p.m_5661_(Component.m_237113_("Already at the third stage (sneak to turn it off)").m_130940_(ChatFormatting.GRAY), true);
        }
    }

    static void set(ServerPlayer p, int s) {
        if (s <= 0) {
            p.getPersistentData().m_128473_(STAGE_KEY);
        } else {
            p.getPersistentData().m_128405_(STAGE_KEY, s);
        }
        sync(p);
        LOG.info("{} Ten Tails stage -> {}", p.m_7755_().getString(), s);
    }

    /** Everyone within 160 learns this player's stage (TenTailsLook draws it). */
    static void sync(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        int s = stage(p);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 160.0D) {
                NinjaNet.tenTailsStage(o, p.m_19879_(), s);
            }
        }
    }

    // ---- the transformation orb ----------------------------------------------------------------------

    private static void startOrb(ServerPlayer p, int to) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 at = p.m_20182_();
        Pillar orb = new Pillar(p, at);
        orb.to = to;
        ORBS.put(p.m_20148_(), orb);
        p.m_20242_(true);
        p.m_20334_(0.0D, 0.0D, 0.0D);
        p.f_19864_ = true;
        pillarFx(level, p, at, 2);
        NinjaCombat.scSound(level, at, "tenseiblastcharge", SoundEvents.f_11913_, 2.0F, 0.8F);
        LOG.info("{} Ten Tails: transformation orb forming", p.m_7755_().getString());
    }

    private static void tickOrb(Pillar u) {
        ServerPlayer p = u.p;
        ServerLevel level = (ServerLevel) p.m_9236_();
        u.t++;
        if (p.m_20182_().m_82554_(u.ground) > 0.25D) {
            p.f_8906_.m_9774_(u.ground.f_82479_, u.ground.f_82480_, u.ground.f_82481_, p.m_146908_(), p.m_146909_());
        }
        p.m_20334_(0.0D, 0.0D, 0.0D);
        p.f_19789_ = 0.0F;
        if (u.t == ORB_SEAL) {
            set(p, u.to);
            giveSword(p);
            NinjaCombat.scSound(level, u.ground, "roar", SoundEvents.f_11913_, 1.5F, 0.6F + 0.15F * (u.to - 1));
            p.m_5661_(Component.m_237113_(NAMES[u.to]).m_130940_(ChatFormatting.WHITE), true);
        } else if (u.t == ORB_SHATTER) {
            level.m_6263_(null, u.ground.f_82479_, u.ground.f_82480_, u.ground.f_82481_, SoundEvents.f_11983_,
                    net.minecraft.sounds.SoundSource.PLAYERS, 2.0F, 0.7F);
        }
    }

    /** The Sword of Nunoboko comes with the transformation (user), unless you already carry one. */
    private static void giveSword(ServerPlayer p) {
        net.minecraft.world.item.Item sword = Nunoboko.SWORD.get();
        net.minecraft.world.entity.player.Inventory inv = p.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            if (inv.m_8020_(i).m_41720_() == sword) {
                return;
            }
        }
        net.minecraftforge.items.ItemHandlerHelper.giveItemToPlayer(p, new net.minecraft.world.item.ItemStack(sword));
        LOG.info("{} got the Sword of Nunoboko", p.m_7755_().getString());
    }

    /**
     * With no Ten Tails form on, a Rinnegan stays a plain Rinnegan (user): ShinobiCraft sets its Rinne Sharingan flag on
     * the helmet every tick for the host (ItemRinnegan.helmetTick) and NEVER takes it off again (it treats the Rinne
     * Sharingan as permanent - so after losing the Ten Tails, flight / buffs / its items stayed: user clip 2026-11-16).
     * The flag comes off at the end of every tick for anyone without a form, so ShinobiCraft never switches it on.
     * When it was on, the Six Path Senjutsu (the orbs) it handed out is put away ShinobiCraft's own way (persistent
     * "6pSenjutsuItem", which its helmetTick gives back next time); the Sage Staff then goes by itself (ShinobiCraft
     * drops it without the Six Path Senjutsu), the Six Path armor too.
     */
    /**
     * No flight from a Rinnegan without a Ten Tails form (user 2026-11-18: "JUST REMOVE THE FLIGHT"). ShinobiCraft's
     * ItemRinnegan.helmetTick gives Flight II (10 s, every second) while persistent "chibakutensei_active" is set, and
     * EntityChibakuTenseiBall only clears it on removal if it still knows its caster - after a relog / dimension change it
     * stays on forever. Only ItemRinnegan reads the flag, so clearing it here costs nothing else.
     */
    private static void noRinneganFlight(ServerPlayer p) {
        if (p.getPersistentData().m_128471_("chibakutensei_active")) {
            p.getPersistentData().m_128473_("chibakutensei_active");
            LOG.info("{}: no Ten Tails form - Chibaku Tensei flight flag cleared", p.m_7755_().getString());
        }
        if (p.m_21023_(net.narutomod.registry.ModEffects.FLIGHT.get())) {
            p.m_21195_(net.narutomod.registry.ModEffects.FLIGHT.get());
            LOG.info("{}: no Ten Tails form - Flight removed (Rinnegan)", p.m_7755_().getString());
        }
    }

    private static void keepPlainRinnegan(ServerPlayer p) {
        net.minecraft.world.item.ItemStack head = p.m_6844_(net.minecraft.world.entity.EquipmentSlot.HEAD);
        if (head.m_41720_() instanceof net.narutomod.item.ItemRinnegan.Base) {
            noRinneganFlight(p);
        }
        String key = net.narutomod.NarutomodModVariables.RINNESHARINGAN_ACTIVATED;
        if (!(head.m_41720_() instanceof net.narutomod.item.ItemRinnegan.Base) || !head.m_41782_() || !head.m_41783_().m_128471_(key)) {
            return;
        }
        head.m_41783_().m_128473_(key);
        net.minecraft.world.item.Item senjutsu = net.narutomod.item.ItemSixPathSenjutsu.block();
        net.minecraft.world.entity.player.Inventory inv = p.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            net.minecraft.world.item.ItemStack st = inv.m_8020_(i);
            if (st.m_41720_() == senjutsu) {
                p.getPersistentData().m_128365_("6pSenjutsuItem", st.m_41739_(new net.minecraft.nbt.CompoundTag()));
                inv.m_6836_(i, net.minecraft.world.item.ItemStack.f_41583_);
                LOG.info("{}: no Ten Tails form - Rinne Sharingan off, Six Path Senjutsu put away", p.m_7755_().getString());
            }
        }
    }

    // ---- the pillar ----------------------------------------------------------------------------------

    private static void startPillar(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        int gy = level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(p.m_20185_()), (int) Math.floor(p.m_20189_()));
        Vec3 ground = new Vec3(p.m_20185_(), Math.min(gy, p.m_20186_()), p.m_20189_());
        PILLARS.put(p.m_20148_(), new Pillar(p, ground));
        p.m_20242_(true);
        p.m_20334_(0.0D, 0.0D, 0.0D);
        p.f_19864_ = true;
        pillarFx(level, p, ground, 0);
        NinjaCombat.scSound(level, ground, "ground_charge", SoundEvents.f_11913_, 3.0F, 0.6F);
        LOG.info("{} Ten Tails stage 3: pillar charging at {}", p.m_7755_().getString(), ground);
    }

    private static void pillarFx(ServerLevel level, ServerPlayer caster, Vec3 ground, int phase) {
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(ground) < 256.0D) {
                NinjaNet.tenTailsPillar(o, caster.m_19879_(), ground, phase);
            }
        }
    }

    private static void tickPillar(Pillar u) {
        ServerPlayer p = u.p;
        ServerLevel level = (ServerLevel) p.m_9236_();
        u.t++;
        // Rise 2 blocks while it charges, then float there.
        double lift = Math.min(2.0D, u.t * 2.0D / CHARGE);
        Vec3 hold = u.ground.m_82520_(0.0D, lift, 0.0D);
        if (p.m_20182_().m_82554_(hold) > 0.25D) {
            p.f_8906_.m_9774_(hold.f_82479_, hold.f_82480_, hold.f_82481_, p.m_146908_(), p.m_146909_());
        }
        p.m_20334_(0.0D, 0.0D, 0.0D);
        p.f_19789_ = 0.0F;
        if (u.t == CHARGE) {
            erupt(u, level);
        }
        if (u.t > CHARGE && u.t < HOLD_END && u.t % 10 == 0) {
            NinjaCombat.scSound(level, u.ground, "tenseiblastcharge", SoundEvents.f_11913_, 2.5F, 0.5F);
        }
    }

    private static void erupt(Pillar u, ServerLevel level) {
        ServerPlayer p = u.p;
        Vec3 g = u.ground;
        set(p, 3);
        pillarFx(level, p, g, 1);
        NinjaCombat.scSound(level, g, "explosion", SoundEvents.f_11913_, 8.0F, 0.5F);
        NinjaCombat.scSound(level, g, "bijudama", SoundEvents.f_11913_, 6.0F, 0.6F);
        // Blocks flung out of the crater-to-be (FallingBlockEntity.fall lifts the block out of the world).
        Random rnd = new Random();
        int thrown = 0;
        for (int i = 0; i < THROWN * 3 && thrown < THROWN; i++) {
            double a = rnd.nextDouble() * Math.PI * 2.0D, r = 3.0D + rnd.nextDouble() * (CRATER_R - 10);
            int x = (int) Math.floor(g.f_82479_ + Math.cos(a) * r), z = (int) Math.floor(g.f_82481_ + Math.sin(a) * r);
            int y = level.m_6924_(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            BlockPos pos = new BlockPos(x, y, z);
            BlockState st = level.m_8055_(pos);
            if (st.m_60795_() || !st.m_60819_().m_76178_() || st.m_155947_() || st.m_60800_(level, pos) < 0.0F) {
                continue;
            }
            FallingBlockEntity fb = FallingBlockEntity.m_201971_(level, pos, st);
            double out = 0.9D + rnd.nextDouble() * 1.1D;
            fb.m_20334_(Math.cos(a) * out, 0.9D + rnd.nextDouble() * 1.0D, Math.sin(a) * out);
            fb.f_19864_ = true;
            thrown++;
        }
        new EventSphericalExplosion(Craters.on(level), p, (int) Math.floor(g.f_82479_), (int) Math.floor(g.f_82480_) + CRATER_UP,
                (int) Math.floor(g.f_82481_), CRATER_R, 0L, 0.0F);
        // Everyone near knocked away; no damage (user).
        int pushed = 0;
        AABB box = new AABB(g, g).m_82400_(PUSH_RANGE);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, box)) {
            if (e == p || !e.m_6084_()) {
                continue;
            }
            Vec3 d = e.m_20182_().m_82546_(g);
            double dist = Math.sqrt(d.f_82479_ * d.f_82479_ + d.f_82481_ * d.f_82481_);
            if (dist > PUSH_RANGE) {
                continue;
            }
            double k = 1.2D + 2.4D * (1.0D - dist / PUSH_RANGE);
            Vec3 dir = dist < 0.01D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(d.f_82479_ / dist, 0.0D, d.f_82481_ / dist);
            e.m_20334_(dir.f_82479_ * k, 0.7D + 0.6D * (1.0D - dist / PUSH_RANGE), dir.f_82481_ * k);
            e.f_19864_ = true;
            NinjaCombat.untrackLaunch(e);
            pushed++;
        }
        for (ServerPlayer o : level.m_6907_()) {
            double dd = o.m_20182_().m_82554_(g);
            if (dd < 96.0D) {
                NinjaNet.shake(o, (float) (4.0D * (1.0D - dd / 96.0D)) + 0.5F);
            }
        }
        LOG.info("{} Ten Tails stage 3 ERUPTION at {}: {} blocks thrown, crater r{} up {}, {} knocked away", p.m_7755_().getString(), g,
                thrown, CRATER_R, CRATER_UP, pushed);
    }

    private static void endPillar(Pillar u) {
        u.p.m_20242_(false);
        u.p.f_19789_ = 0.0F;
        LOG.info("{} Ten Tails pillar over", u.p.m_7755_().getString());
    }

    // ---- ticks / events ------------------------------------------------------------------------------

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Pillar> it = PILLARS.values().iterator(); it.hasNext(); ) {
            Pillar u = it.next();
            if (u.p.m_213877_() || !u.p.m_6084_() || u.t >= END) {
                endPillar(u);
                it.remove();
                continue;
            }
            tickPillar(u);
        }
        for (Iterator<Pillar> it = ORBS.values().iterator(); it.hasNext(); ) {
            Pillar u = it.next();
            if (u.p.m_213877_() || !u.p.m_6084_() || u.t >= ORB_END) {
                endPillar(u);
                it.remove();
                continue;
            }
            tickOrb(u);
        }
        boolean resend = event.getServer().m_129921_() % SYNC_EVERY == 0;
        for (ServerPlayer p : new ArrayList<>(event.getServer().m_6846_().m_11314_())) {
            if (!active(p)) {
                if (!ORBS.containsKey(p.m_20148_())) {
                    keepPlainRinnegan(p);   // anyone: a Rinne Sharingan only with a form on
                }
                continue;
            }
            if (!host(p)) {
                set(p, 0);   // the Ten Tails left them
                continue;
            }
            if (resend) {
                sync(p);
            }
        }
    }

    private static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && active(p)) {
            set(p, 0);
        }
    }

    private static void onAttacked(LivingAttackEvent event) {
        if (PILLARS.containsKey(event.getEntity().m_20148_()) || ORBS.containsKey(event.getEntity().m_20148_())) {
            event.setCanceled(true);
        }
    }
}
