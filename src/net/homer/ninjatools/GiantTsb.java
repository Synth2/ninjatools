package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.entity.EntityTailBeastBall;
import net.narutomod.entity.EntityTruthSeekerBall;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemKekkeiMora;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kaguya's giant Expansive Truth-Seeking Ball (user plan 2026-11-16, storyboard tools/preview/kaguya_tsb_preview.py):
 * in Kaguya's 5th dimension (Kaguya.TSB, "a new space"), when whoever OPENED the dimension casts ShinobiCraft's
 * Expansive Truth-Seeking Ball (Kekkei Mora BIGBALL), ShinobiCraft's ball is swapped for a GIANT one (RADIUS 100 = 200
 * blocks across) that forms over them for FORM ticks, then sinks so its bottom reaches the ground in FALL_TICKS (60 s).
 * - Every hit drains its health bar (a boss bar for everyone near) by the damage done and lifts it a little
 *   (PUSH_PER_DAMAGE); the bar is HP_MAX, so only big attacks matter. Hits land on CORE, an invisible 200x200 living
 *   hitbox around the ball (jutsu, projectiles and ultimates all target / collide with it normally).
 * - A launched Tailed Beast Bomb touching it starts a CLASH: the bomb is held against it, its thrower and the caster
 *   mash M1 for CLASH_TICKS (BombClash.onMash passes the mashes here); the thrower winning = it bursts; else the bomb
 *   is swallowed. The ball doesn't sink during a clash.
 * - Bar empty or clash won: it BURSTS in the sky. Bottom reaches the ground: it LANDS - everyone there except the caster
 *   dies - and the dimension ends LAND_END ticks later.
 * Drawn by GiantTsbClient (NinjaNet.giantTsb every tick to everyone within SEND_RANGE). Logged as "[ninjatools/gianttsb]".
 *
 * SRG names: m_6469_ hurt, m_6074_ kill, m_147240_ knockback, m_6094_ isPushable, m_6087_ isPickable, m_5829_
 * canBeCollidedWith, m_142391_ shouldBeSaved, m_6785_ removeWhenFarAway, m_21557_ setNoAi, m_20242_ setNoGravity,
 * m_6034_ setPos, m_20334_ setDeltaMovement, m_146870_ discard, m_7967_ addFreshEntity, m_20191_ getBoundingBox,
 * m_82400_ inflate, m_82381_ intersects, m_6543_ addPlayer, m_7706_ removeAllPlayers, m_142711_ setProgress,
 * m_142646_ getEntities, m_142273_ getAll, m_45976_ getEntitiesOfClass, m_6907_ players, m_20194_ getServer.
 */
final class GiantTsb {
    static final float RADIUS = 100.0F;
    static final int FORM = 100, FALL_TICKS = 1200, CLASH_TICKS = 80;
    /** The landing EXPLOSION (user 2026-11-18, manga panel: a huge white-yellow-orange dome, smoke streaks, dust): this
     *  long, the last FADE_OUT ticks going black, then home. The caster watches from VIEW_DIST away. */
    static final int LAND_END = 130, FADE_OUT = 25;
    private static final double VIEW_DIST = 330.0D, VIEW_UP = 12.0D;
    /** Bottom of the ball this far above the ground when it starts to sink. */
    static final double START_ABOVE = 120.0D;
    private static final float HP_MAX = 6000.0F;
    private static final double PUSH_PER_DAMAGE = 0.012D, MAX_LIFT = 60.0D;
    private static final double SEND_RANGE = 700.0D, RANGE = 450.0D;
    private static final double TIE = 0.15D;
    private static final Logger LOG = LogManager.getLogger("ninjatools/gianttsb");

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "ninjatools");
    static final RegistryObject<EntityType<Core>> CORE = ENTITIES.register("giant_tsb_core",
            () -> EntityType.Builder.<Core>m_20704_(Core::new, MobCategory.MISC).m_20699_(RADIUS * 2.0F, RADIUS * 2.0F).m_20702_(32)
                    .m_20717_(1).m_20716_().m_20719_().m_20712_("giant_tsb_core"));

    enum Phase { FORMING, FALLING, BURST, LANDED }

    private static final class Ball {
        final ServerPlayer caster;
        final ServerLevel level;
        final double x, z, ground;
        double bottom;          // the ball's lowest point
        double lift;            // pushed back up so far (capped)
        float hp = HP_MAX;
        Phase phase = Phase.FORMING;
        int t, phaseT;
        Core core;
        final ServerBossEvent bar = new ServerBossEvent(Component.m_237113_("Expansive Truth-Seeking Ball").m_130940_(ChatFormatting.DARK_PURPLE),
                BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
        // the clash
        EntityTailBeastBall bomb;
        Entity bomber;
        Vec3 contact;
        int clashT, mashBomber, mashCaster;
        /** Where the caster watches the explosion from. */
        Vec3 view;
        float viewYaw;
        long lastMashBomber = -1L, lastMashCaster = -1L;

        Ball(ServerPlayer caster, double x, double ground, double z) {
            this.caster = caster;
            this.level = (ServerLevel) caster.m_9236_();
            this.x = x;
            this.z = z;
            this.ground = ground;
            this.bottom = ground + START_ABOVE;
        }

        Vec3 center() {
            return new Vec3(x, bottom + RADIUS, z);
        }

        float radiusNow() {
            return phase == Phase.FORMING ? RADIUS * Math.min(1.0F, (float) t / FORM) : RADIUS;
        }
    }

    private static final Map<UUID, Ball> BALLS = new HashMap<>();

    private GiantTsb() {
    }

    static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(CORE.get(), Core.attributes().m_22265_()));
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(GiantTsb::onCast);
        MinecraftForge.EVENT_BUS.addListener(GiantTsb::onServerTick);
        // Single player keeps this class between worlds: no ball from the closed one (4.306.1).
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStoppingEvent e) -> {
            for (Ball b : BALLS.values()) {
                finish(b, "server stopping");
            }
            BALLS.clear();
        });
    }

    static boolean active(ServerPlayer caster) {
        return BALLS.containsKey(caster.m_20148_());
    }

    // ---- the hitbox ----------------------------------------------------------------------------------

    /** The giant ball's invisible hitbox: takes no damage itself, every hit goes to the ball's bar. */
    static final class Core extends Mob {
        Ball ball;

        Core(EntityType<? extends Core> type, Level level) {
            super(type, level);
            m_21557_(true);
            m_20242_(true);
            this.f_19794_ = true;
        }

        static AttributeSupplier.Builder attributes() {
            // 1024 = the most max health allows: moves that hit for a share of max health hit it properly.
            return Mob.m_21552_().m_22268_(Attributes.f_22276_, 1024.0D).m_22268_(Attributes.f_22278_, 1.0D);
        }

        @Override
        public boolean m_6469_(DamageSource source, float amount) {
            if (!m_9236_().f_46443_ && ball != null && amount > 0.0F) {
                hit(ball, source, amount);
            }
            return amount > 0.0F;
        }

        @Override
        public void m_147240_(double strength, double x, double z) {
        }

        @Override
        public boolean m_6094_() {
            return false;
        }

        @Override
        public boolean m_5829_() {
            return false;
        }

        @Override
        public boolean m_6087_() {
            return true;
        }

        @Override
        public boolean m_142391_() {
            return false;
        }

        @Override
        public boolean m_6785_(double distance) {
            return false;
        }

        /**
         * Vanilla checks every block inside an entity's box for water/lava each tick (Entity.updateFluidHeightAndDoFluidPushing):
         * for this 200x200x200 box that is millions of lookups per tick on the server AND the client (the FPS drop, worse as the
         * ball sinks into the 128-high world). The hitbox never swims: skip it.
         */
        @Override
        protected boolean m_20073_() {
            return false;
        }

        /** Nothing to push: skip the per-tick entity query over the whole 200-block box. */
        @Override
        protected void m_6138_() {
        }

        @Override
        public void m_8119_() {
            super.m_8119_();
            m_20334_(0.0D, 0.0D, 0.0D);
            if (!m_9236_().f_46443_ && (ball == null || !BALLS.containsValue(ball))) {
                m_146870_();
            }
        }
    }

    // ---- start ---------------------------------------------------------------------------------------

    /** The dimension's opener casts ShinobiCraft's Expansive Truth-Seeking Ball there: theirs is swapped for the giant one. */
    private static void onCast(ItemJutsu.LivingCastJutsuEvent event) {
        if (event.jutsuenum != ItemKekkeiMora.BIGBALL || !(event.getEntity() instanceof ServerPlayer p) || !Kaguya.openerInTsb(p)
                || active(p)) {
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        int removed = 0;
        // Collected first: discarding while going through the level's live entity list can skip or break it (4.306.1).
        List<Entity> fresh = new ArrayList<>();
        for (Entity e : level.m_142646_().m_142273_()) {
            if (e instanceof EntityTruthSeekerBall.EC b && b.getShooter() == p && b.f_19797_ <= 2) {
                fresh.add(e);
            }
        }
        for (Entity e : fresh) {
            e.m_146870_();
            removed++;
        }
        Ball b = new Ball(p, p.m_20185_(), Kaguya.STAND_Y_PUBLIC, p.m_20189_());
        BALLS.put(p.m_20148_(), b);
        NinjaCombat.scSound(level, b.center(), "bigtruthseekerball", SoundEvents.f_11913_, 10.0F, 0.5F);
        for (ServerPlayer o : near(b)) {
            o.m_5661_(Component.m_237113_("A new space begins... you will be its sacrifice.").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC), true);
        }
        LOG.info("{} cast the GIANT Expansive Truth-Seeking Ball at {} {} (ShinobiCraft's ball removed: {})", p.m_7755_().getString(),
                (int) b.x, (int) b.z, removed);
    }

    private static List<ServerPlayer> near(Ball b) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer o : b.level.m_6907_()) {
            double dx = o.m_20185_() - b.x, dz = o.m_20189_() - b.z;
            if (dx * dx + dz * dz < RANGE * RANGE) {
                out.add(o);
            }
        }
        return out;
    }

    // ---- hits and the clash --------------------------------------------------------------------------

    private static void hit(Ball b, DamageSource source, float amount) {
        if (b.phase != Phase.FALLING && b.phase != Phase.FORMING) {
            return;
        }
        b.hp -= amount;
        double up = Math.min(amount * PUSH_PER_DAMAGE, MAX_LIFT - b.lift);
        if (up > 0.0D) {
            b.lift += up;
            b.bottom += up;
        }
        Entity by = source.m_7639_();
        LOG.info("ball hit by {} ({}): {} -> hp {} / {}, lifted {}", by == null ? "?" : by.m_7755_().getString(), source.m_19385_(),
                String.format("%.1f", amount), String.format("%.0f", Math.max(0.0F, b.hp)), (int) HP_MAX, String.format("%.2f", up));
        if (b.hp <= 0.0F) {
            burst(b, "bar empty");
        }
    }

    /** M1 from someone in a giant-ball clash (BombClash.onMash asks here first). */
    static boolean onMash(ServerPlayer p) {
        for (Ball b : BALLS.values()) {
            if (b.bomb == null) {
                continue;
            }
            long now = p.m_9236_().m_46467_();
            if (p == b.bomber && now != b.lastMashBomber) {
                b.lastMashBomber = now;
                b.mashBomber++;
                return true;
            }
            if (p == b.caster && now != b.lastMashCaster) {
                b.lastMashCaster = now;
                b.mashCaster++;
                return true;
            }
            if (p == b.bomber || p == b.caster) {
                return true;
            }
        }
        return false;
    }

    private static void findBomb(Ball b) {
        if (b.core == null || b.bomb != null) {
            return;
        }
        AABB box = b.core.m_20191_();
        for (EntityTailBeastBall t : b.level.m_45976_(EntityTailBeastBall.class, box.m_82400_(8.0D))) {
            if (!t.m_6084_() || !t.isLaunched() || t.isBuildingUp()) {
                continue;
            }
            double reach = 1.0D + t.m_20184_().m_82553_();
            Vec3 c = b.center();
            Vec3 p = t.m_20182_();
            if (p.m_82554_(c) > RADIUS + t.m_20191_().m_82309_() * 0.5D + reach) {
                continue;
            }
            Entity owner = t.shootingEntity != null ? t.shootingEntity : t.m_19749_();
            if (owner == b.caster) {
                continue;
            }
            b.bomb = t;
            b.bomber = owner;
            Vec3 dir = p.m_82546_(c);
            b.contact = c.m_82549_(dir.m_82553_() < 1.0E-3D ? new Vec3(0, -1, 0) : dir.m_82541_().m_82490_(RADIUS + t.m_20191_().m_82309_() * 0.5D));
            b.clashT = 0;
            b.mashBomber = 0;
            b.mashCaster = 0;
            for (Entity o : new Entity[] {b.bomber, b.caster}) {
                if (o instanceof ServerPlayer sp) {
                    NinjaNet.struggle(sp, CLASH_TICKS);
                    sp.m_5661_(Component.m_237113_("CLASH WITH THE TRUTH-SEEKING BALL! MASH M1!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
                }
            }
            NinjaCombat.scSound(b.level, b.contact, "bijudama", SoundEvents.f_11913_, 8.0F, 0.7F);
            LOG.info("CLASH: {}'s Tailed Beast Bomb against the ball", owner == null ? "?" : owner.m_7755_().getString());
            return;
        }
    }

    private static void tickClash(Ball b) {
        if (!b.bomb.m_6084_()) {
            endClash(b);
            return;
        }
        b.clashT++;
        b.bomb.haltMotion();
        b.bomb.m_6034_(b.contact.f_82479_, b.contact.f_82480_, b.contact.f_82481_);
        if (!(b.bomber instanceof ServerPlayer) && b.clashT % 4 == 0) {
            b.mashBomber++;
        }
        if (b.clashT % 2 == 0) {
            if (b.bomber instanceof ServerPlayer sp) {
                sp.m_5661_(JutsuClash.bar(b.mashBomber, b.mashCaster), true);
                NinjaNet.shake(sp, 0.6F);
            }
            b.caster.m_5661_(JutsuClash.bar(b.mashCaster, b.mashBomber), true);
            NinjaNet.shake(b.caster, 0.6F);
        }
        if (b.clashT % 5 == 0) {
            NinjaCombat.scSound(b.level, b.contact, "blast_charge", SoundEvents.f_11913_, 4.0F, 0.9F);
        }
        if (b.clashT < CLASH_TICKS) {
            return;
        }
        int total = b.mashBomber + b.mashCaster;
        double push = total == 0 ? 0.0D : (double) (b.mashBomber - b.mashCaster) / total;
        LOG.info("clash over: bomber {} vs caster {} (push {})", b.mashBomber, b.mashCaster, String.format("%.2f", push));
        b.bomb.m_146870_();
        Entity bomber = b.bomber;
        endClash(b);
        if (push > TIE) {
            if (bomber instanceof ServerPlayer sp) {
                sp.m_5661_(Component.m_237113_("YOUR BOMB BREAKS IT!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
            }
            burst(b, "clash won");
        } else if (bomber instanceof ServerPlayer sp) {
            sp.m_5661_(Component.m_237113_("SWALLOWED!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
    }

    private static void endClash(Ball b) {
        for (Entity o : new Entity[] {b.bomber, b.caster}) {
            if (o instanceof ServerPlayer sp) {
                NinjaNet.struggle(sp, 0);
            }
        }
        b.bomb = null;
        b.bomber = null;
        b.contact = null;
    }

    // ---- the end -------------------------------------------------------------------------------------

    private static void burst(Ball b, String why) {
        if (b.phase == Phase.BURST || b.phase == Phase.LANDED) {
            return;
        }
        if (b.bomb != null) {
            endClash(b);
        }
        b.phase = Phase.BURST;
        b.phaseT = 0;
        NinjaCombat.scSound(b.level, b.center(), "explosion", SoundEvents.f_11913_, 12.0F, 0.6F);
        for (ServerPlayer o : near(b)) {
            NinjaNet.shake(o, 3.0F);
            o.m_5661_(Component.m_237113_("The Truth-Seeking Ball bursts!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        }
        LOG.info("BURST ({}) at bottom {}", why, (int) b.bottom);
    }

    private static void land(Ball b) {
        b.phase = Phase.LANDED;
        b.phaseT = 0;
        int killed = 0;
        AABB box = new AABB(b.x - RANGE, b.ground - 10.0D, b.z - RANGE, b.x + RANGE, b.ground + 400.0D, b.z + RANGE);
        for (LivingEntity e : b.level.m_45976_(LivingEntity.class, box)) {
            if (e == b.caster || e instanceof Core || !e.m_6084_() || e instanceof Player pl && (pl.m_5833_() || pl.m_7500_())) {
                continue;
            }
            e.m_6074_();
            killed++;
        }
        b.bar.m_7706_();
        // The caster watches from far back, facing the blast (the panel's wide view).
        Vec3 look = b.caster.m_20154_();
        Vec3 dir = new Vec3(-look.f_82479_, 0.0D, -look.f_82481_);
        dir = dir.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.m_82541_();
        b.view = new Vec3(b.x + dir.f_82479_ * VIEW_DIST, b.ground + VIEW_UP, b.z + dir.f_82481_ * VIEW_DIST);
        b.viewYaw = (float) (Math.toDegrees(Math.atan2(b.z - b.view.f_82481_, b.x - b.view.f_82479_)) - 90.0D);
        b.caster.f_8906_.m_9774_(b.view.f_82479_, b.view.f_82480_, b.view.f_82481_, b.viewYaw, -12.0F);
        boom(b, 16.0F, 0.4F);
        LOG.info("LANDED: {} killed, explosion watched from {} {} {}", killed, (int) b.view.f_82479_, (int) b.view.f_82480_,
                (int) b.view.f_82481_);
    }

    /** The explosion's boom, played at every nearby player (they are far from the blast) + a shake. */
    private static void boom(Ball b, float shake, float pitch) {
        for (ServerPlayer o : b.level.m_6907_()) {
            double dx = o.m_20185_() - b.x, dz = o.m_20189_() - b.z;
            if (dx * dx + dz * dz < SEND_RANGE * SEND_RANGE) {
                NinjaCombat.scSound(b.level, o.m_20182_(), "explosion", SoundEvents.f_11913_, 4.0F, pitch);
                NinjaNet.shake(o, Math.min(5.0F, shake));
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BALLS.isEmpty()) {
            return;
        }
        for (Iterator<Ball> it = BALLS.values().iterator(); it.hasNext(); ) {
            Ball b = it.next();
            if (b.caster.m_213877_() || b.caster.m_9236_() != b.level && b.phase != Phase.LANDED) {
                finish(b, "caster left");
                it.remove();
                continue;
            }
            b.t++;
            b.phaseT++;
            switch (b.phase) {
                case FORMING -> {
                    if (b.t >= FORM) {
                        b.phase = Phase.FALLING;
                        b.phaseT = 0;
                        spawnCore(b);
                        LOG.info("ball formed, sinking ({} s to land)", FALL_TICKS / 20);
                    }
                }
                case FALLING -> {
                    if (b.core == null || !b.core.m_6084_()) {
                        spawnCore(b);
                    }
                    findBomb(b);
                    if (b.bomb != null) {
                        tickClash(b);
                    } else {
                        b.bottom -= START_ABOVE / FALL_TICKS;
                    }
                    b.core.m_6034_(b.x, b.bottom, b.z);
                    if (b.phase == Phase.FALLING && b.bottom <= b.ground) {
                        land(b);
                    }
                }
                case BURST -> {
                    if (b.phaseT > 40) {
                        finish(b, "burst");
                        it.remove();
                        continue;
                    }
                }
                case LANDED -> {
                    // Held at the viewpoint while it blows (no falling, no wandering off).
                    if (b.view != null && b.caster.m_20182_().m_82554_(b.view) > 0.75D) {
                        b.caster.f_8906_.m_9774_(b.view.f_82479_, b.view.f_82480_, b.view.f_82481_, b.caster.m_146908_(), b.caster.m_146909_());
                    }
                    b.caster.m_20334_(0.0D, 0.0D, 0.0D);
                    b.caster.f_19789_ = 0.0F;
                    if (b.phaseT == 6 || b.phaseT == 16 || b.phaseT == 30) {
                        boom(b, 5.0F - b.phaseT / 10.0F, 0.5F + b.phaseT * 0.01F);
                    } else if (b.phaseT < 60 && b.phaseT % 5 == 0) {
                        boom(b, 2.0F, 0.3F);
                    }
                    if (b.phaseT > LAND_END) {
                        it.remove();   // first: ending the dimension asks cancel() too
                        finish(b, "landed");
                        Kaguya.endFor(b.caster, "the Truth-Seeking Ball landed");
                        continue;
                    }
                }
            }
            b.bar.m_142711_(Math.max(0.0F, b.hp / HP_MAX));
            List<ServerPlayer> near = near(b);
            // The bar is for the fight: land() takes it away for the explosion, it must not come straight back; and
            // whoever is no longer near loses it (4.306.1).
            boolean fight = b.phase == Phase.FORMING || b.phase == Phase.FALLING;
            for (ServerPlayer o : new ArrayList<>(b.bar.m_8324_())) {
                if (!fight || !near.contains(o)) {
                    b.bar.m_6539_(o);
                }
            }
            if (fight) {
                for (ServerPlayer o : near) {
                    b.bar.m_6543_(o);
                }
            }
            Vec3 c = b.center();
            Vec3 extra = b.contact != null ? b.contact : b.caster.m_20182_();
            for (ServerPlayer o : b.level.m_6907_()) {
                double dx = o.m_20185_() - b.x, dz = o.m_20189_() - b.z;
                if (dx * dx + dz * dz < SEND_RANGE * SEND_RANGE) {
                    NinjaNet.giantTsb(o, b.caster.m_19879_(), c, b.radiusNow(), b.phase.ordinal(), b.phaseT, extra, b.contact != null);
                }
            }
        }
    }

    private static void spawnCore(Ball b) {
        Core core = CORE.get().m_20615_(b.level);
        if (core == null) {
            return;
        }
        core.ball = b;
        core.m_6034_(b.x, b.bottom, b.z);
        b.level.m_7967_(core);
        b.core = core;
    }

    private static void finish(Ball b, String why) {
        b.bar.m_7706_();
        if (b.bomb != null) {
            endClash(b);
        }
        if (b.core != null) {
            b.core.m_146870_();
        }
        LOG.info("giant ball over ({})", why);
    }

    /** Kaguya's dimension ended or was left: the ball goes with it. */
    static void cancel(ServerPlayer caster) {
        Ball b = BALLS.remove(caster.m_20148_());
        if (b != null) {
            finish(b, "dimension ended");
        }
    }
}
