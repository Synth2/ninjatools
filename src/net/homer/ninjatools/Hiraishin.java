package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.entity.EntityScalableProjectile;
import net.narutomod.item.ItemBijuCloak;
import net.narutomod.item.ItemKunaiHiraishin;
import net.narutomod.item.ItemSenjutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Minato's Flying Thunder God extras. All of them need Hiraishin kunai in your inventory (NinjaCombat.hasHiraishin).
 *
 * - Space-Time Barrier (tap the warp key as a jutsu or projectile is about to hit you): it's warped to your
 *   Flying Thunder God destination instead (NinjaCombat.warpDestination); onto a marked enemy it comes at them from
 *   your side, onto a kunai or seal it drops straight down there. Your own warp on that key press is skipped.
 * - Teleport (warp while grabbing someone, NinjaCombat.warp): they come along and are dropped in front of you, dazed
 *   and marked.
 * - Thunder God Rasengan (warp with a Rasengan out, NinjaCombat.warp): the strike at the other end is the Rasengan's
 *   own hit, from behind, its formation timer skipped.
 * - Kunai rain (hold the warp key): RAIN_KUNAI kunai lobbed up around you that stick in the ground as warp points.
 * - Contract Seal (sneak + grab key on someone): for SEAL_TICKS they can't keep a tailed beast cloak, Sage Mode or Six
 *   Paths up; whatever they activate is shut off again.
 * The game log gets a "[ninjatools/hiraishin]" line for each.
 *
 * SRG names: m_9236_ level, m_45976_ getEntitiesOfClass, m_20191_ getBoundingBox, m_82400_ inflate, m_20182_
 * position, m_20184_ getDeltaMovement, m_19749_ getOwner, m_5602_ setOwner, m_6021_ teleportTo, m_6686_ shoot,
 * m_20206_ getBbHeight, m_20205_ getBbWidth, m_146908_ getYRot, m_146909_ getXRot, f_8906_ connection, m_9774_ teleport,
 * m_46467_ getGameTime, m_7967_ addFreshEntity, f_36705_ pickup, m_6084_ isAlive, m_213877_ isRemoved, m_8767_
 * sendParticles, m_6263_ playSound, m_5661_ displayClientMessage, f_19802_ invulnerableTime, m_183634_
 * resetFallDistance, m_20154_ getLookAngle.
 */
final class Hiraishin {
    private static final double BARRIER_RANGE = 12.0D;
    /** How soon it has to be about to hit you, in ticks. */
    private static final double BARRIER_TICKS = 25.0D;
    private static final long BARRIER_COOLDOWN = 100L;
    private static final int RAIN_KUNAI = 10;
    private static final long RAIN_COOLDOWN = 200L;
    private static final long SEAL_TICKS = 600L;
    private static final long SEAL_COOLDOWN = 400L;
    private static final int RASENGAN_READY = 31;
    private static final Logger LOG = LogManager.getLogger("ninjatools/hiraishin");

    private static final Map<ServerPlayer, Long> BARRIER_AT = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> RAIN_READY = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> SEAL_READY = new WeakHashMap<>();
    /** Contract Seal: who's sealed, until when. */
    private static final Map<LivingEntity, Long> SEALED = new WeakHashMap<>();

    private Hiraishin() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        BARRIER_AT.remove(p);
        RAIN_READY.remove(p);
        SEAL_READY.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Hiraishin::onServerTick);
    }

    // ---- Space-Time Barrier --------------------------------------------------------------------------------------

    /** The warp key went down: redirect whatever is about to hit you, if anything. True if it did. */
    static boolean barrier(ServerPlayer player) {
        long now = player.m_9236_().m_46467_();
        Long last = BARRIER_AT.get(player);
        if (!NinjaCombat.hasHiraishin(player) || last != null && now - last < BARRIER_COOLDOWN && now >= last) {
            return false;
        }
        Projectile incoming = incoming(player);
        if (incoming == null) {
            return false;
        }
        Entity dest = NinjaCombat.warpDestination(player, null);
        if (dest == null) {
            return false;
        }
        BARRIER_AT.put(player, now);
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 was = incoming.m_20182_();
        double speed = Math.max(0.6D, incoming.m_20184_().m_82553_());
        Vec3 pos;
        Vec3 dir;
        if (dest instanceof LivingEntity t) {
            Vec3 tc = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.5D, 0.0D);
            Vec3 u = new Vec3(player.m_20185_() - t.m_20185_(), 0.0D, player.m_20189_() - t.m_20189_());
            u = u.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : u.m_82541_();
            pos = tc.m_82549_(u.m_82490_(4.0D + t.m_20205_())).m_82520_(0.0D, 0.5D, 0.0D);
            dir = tc.m_82546_(pos).m_82541_();
        } else {
            pos = dest.m_20182_().m_82520_(0.0D, 2.5D, 0.0D);
            dir = new Vec3(0.0D, -1.0D, 0.0D);
        }
        incoming.m_6021_(pos.f_82479_, pos.f_82480_, pos.f_82481_);
        // Yours now, so it can hit whoever threw it.
        incoming.m_5602_(player);
        if (incoming instanceof EntityScalableProjectile.Base b) {
            b.shootingEntity = player;
            b.shootPrecise(dir.f_82479_, dir.f_82480_, dir.f_82481_, (float) speed);
        } else {
            incoming.m_6686_(dir.f_82479_, dir.f_82480_, dir.f_82481_, (float) speed, 0.0F);
        }
        incoming.f_19864_ = true;
        level.m_8767_(ParticleTypes.f_123747_, was.f_82479_, was.f_82480_, was.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123747_, pos.f_82479_, pos.f_82480_, pos.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123810_, was.f_82479_, was.f_82480_, was.f_82481_, 30, 0.6D, 0.6D, 0.6D, 0.1D);
        NinjaCombat.scSound(player, "swoosh", SoundEvents.f_12317_, 1.0F, 1.2F);
        NinjaNet.shake(player, 0.6F);
        player.m_5661_(Component.m_237113_("SPACE-TIME BARRIER!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
        LOG.info("Barrier: {} sent {} to {}", player.m_7755_().getString(), incoming, dest);
        return true;
    }

    /** Pressed the warp key within this many ticks of a barrier: that press was the barrier, not a warp. */
    static boolean justRedirected(ServerPlayer player) {
        Long last = BARRIER_AT.get(player);
        long now = player.m_9236_().m_46467_();
        return last != null && now - last <= 20L && now >= last;
    }

    /** The projectile (someone else's) that will hit you soonest, if within BARRIER_TICKS. */
    private static Projectile incoming(ServerPlayer player) {
        Vec3 me = player.m_20182_().m_82520_(0.0D, player.m_20206_() * 0.5D, 0.0D);
        Projectile best = null;
        double bestTicks = BARRIER_TICKS;
        for (Projectile e : player.m_9236_().m_45976_(Projectile.class, player.m_20191_().m_82400_(BARRIER_RANGE))) {
            if (!e.m_6084_() || e.m_19749_() == player || e instanceof ItemKunaiHiraishin.EntityCustom
                    || e instanceof EntityScalableProjectile.Base b && (b.shootingEntity == player || !b.isLaunched())) {
                continue;
            }
            Vec3 v = e.m_20184_();
            double speed = v.m_82553_();
            Vec3 to = me.m_82546_(e.m_20182_());
            double dist = to.m_82553_();
            if (speed < 0.1D || dist > BARRIER_RANGE) {
                continue;
            }
            // Big ones (a Tailed Beast Bomb) count from further off their line.
            double reach = 1.5D + e.m_20205_() * 0.5D;
            double along = v.m_82526_(to) / speed;
            double off = Math.sqrt(Math.max(0.0D, dist * dist - along * along));
            if (along <= 0.0D || off > reach) {
                continue;
            }
            double ticks = along / speed;
            if (ticks < bestTicks) {
                bestTicks = ticks;
                best = e;
            }
        }
        return best;
    }

    // ---- The flash (FtgClient draws it) ---------------------------------------------------------------------------

    /** The Flying Thunder God flash at someone's feet: where they vanish or appear (for everyone near). */
    static void flash(ServerLevel level, Vec3 feet) {
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(feet) < 128.0D) {
                NinjaNet.ftg(o, FtgClient.FLASH, feet, feet, 8);
            }
        }
    }

    /** A thrown Flying Thunder God kunai shooting from one point to another over `ticks`. */
    static void streak(ServerLevel level, Vec3 from, Vec3 to, int ticks) {
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(from) < 160.0D) {
                NinjaNet.ftg(o, FtgClient.STREAK, from, to, ticks);
            }
        }
    }

    // ---- Teleport and Thunder God Rasengan (called from NinjaCombat.warp) ----------------------------------------

    /** Warping while grabbing them: both of you arrive, they're dropped in front of you, dazed and marked. */
    static void carry(ServerPlayer player, LivingEntity carried, Entity dest) {
        Vec3 at = dest.m_20182_();
        if (dest instanceof LivingEntity t) {
            NinjaCombat.appearBeside(player, t, false, false);
        } else {
            player.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, player.m_146908_(), player.m_146909_());
        }
        player.m_183634_();
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        Vec3 drop = player.m_20182_().m_82549_(flat.m_82490_(1.3D + carried.m_20205_() * 0.5D));
        if (carried instanceof ServerPlayer cp) {
            cp.f_8906_.m_9774_(drop.f_82479_, drop.f_82480_, drop.f_82481_, cp.m_146908_(), cp.m_146909_());
        } else {
            carried.m_6021_(drop.f_82479_, drop.f_82480_, drop.f_82481_);
        }
        carried.m_183634_();
        NinjaCombat.freeze(carried, 8, Vec3.f_82478_);
        NinjaCombat.markTarget(carried, player);
        ServerLevel level = (ServerLevel) player.m_9236_();
        level.m_8767_(ParticleTypes.f_123747_, drop.f_82479_, drop.f_82480_ + 1.0D, drop.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123810_, drop.f_82479_, drop.f_82480_ + 1.0D, drop.f_82481_, 20, 0.4D, 0.6D, 0.4D, 0.05D);
        player.m_5661_(Component.m_237113_("FLYING THUNDER GOD: TELEPORT!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
        LOG.info("Teleport: {} took {} to {}", player.m_7755_().getString(), carried, dest);
    }

    /** Targets of a Thunder God Rasengan this instant (game time): RasenganImpact gives that hit the FTG impact. */
    private static final Map<LivingEntity, Long> FTG_STRIKES = new WeakHashMap<>();
    /** The "behind you" beat: slow motion for both, ticks. */
    private static final int BEHIND_YOU = 10;

    /** True (once) if this Rasengan hit on t is a Thunder God Rasengan's, struck this tick or just before. */
    static boolean takeFtgStrike(LivingEntity t, long now) {
        Long at = FTG_STRIKES.remove(t);
        return at != null && now - at <= 3L && now >= at;
    }

    /** Marks t: the Rasengan hit about to land on it is the FTG Rasengan's (FtgRasengan owns its impact). */
    static void markFtgStrike(LivingEntity t, long now) {
        FTG_STRIKES.put(t, now);
    }

    /**
     * Arriving at them with a Rasengan out: the Flying Thunder God Rasengan (FtgRasengan, after the user's gif: above
     * and behind them, slammed face-down into the ground, the Rasengan grinding them in).
     */
    static void rasenganStrike(ServerPlayer player, EntityRasengan.EC rasengan, LivingEntity target) {
        NinjaCombat.unfreeze(target);
        try {
            java.lang.reflect.Field alive = EntityScalableProjectile.Base.class.getDeclaredField("ticksAlive");
            alive.setAccessible(true);
            alive.setInt(rasengan, Math.max(alive.getInt(rasengan), RASENGAN_READY));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.error("Couldn't ready the Rasengan", ex);
        }
        FtgRasengan.start(player, rasengan, target);
        player.m_5661_(Component.m_237113_("FLYING THUNDER GOD: RASENGAN!").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        LOG.info("Thunder God Rasengan into {}", target);
    }

    // ---- Kunai rain ----------------------------------------------------------------------------------------------

    /** Held the warp key: a fistful of kunai lobbed up all around you, landing as warp points. */
    static void rain(ServerPlayer player) {
        long now = player.m_9236_().m_46467_();
        Long ready = RAIN_READY.get(player);
        if (!NinjaCombat.hasHiraishin(player)) {
            player.m_5661_(Component.m_237113_("You need Hiraishin kunai").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (ready != null && now < ready && ready - now <= RAIN_COOLDOWN) {
            player.m_5661_(Component.m_237113_("Kunai rain ready in " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("narutomod", "kunai_hiraishin"));
        if (item == null) {
            return;
        }
        RAIN_READY.put(player, now + RAIN_COOLDOWN);
        Cooldowns.start(player, "Kunai Rain", RAIN_COOLDOWN);
        ServerLevel level = (ServerLevel) player.m_9236_();
        java.util.Random rand = new java.util.Random();
        for (int i = 0; i < RAIN_KUNAI; i++) {
            ItemKunaiHiraishin.EntityCustom k = new ItemKunaiHiraishin.EntityCustom(player, new ItemStack(item));
            k.f_36705_ = AbstractArrow.Pickup.CREATIVE_ONLY;
            double a = Math.PI * 2.0D * (i + rand.nextDouble() * 0.6D) / RAIN_KUNAI;
            double out = 0.25D + rand.nextDouble() * 0.45D;
            k.m_6686_(Math.cos(a) * out, 0.9D + rand.nextDouble() * 0.3D, Math.sin(a) * out, 1.0F + (float) out, 0.0F);
            level.m_7967_(k);
        }
        NinjaCombat.animate(player, "ninjatools:kunai_fan_throw", 1.0F);
        NinjaCombat.scSound(player, "swoosh", SoundEvents.f_12317_, 1.0F, 1.0F);
        player.m_5661_(Component.m_237113_("KUNAI RAIN!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
        LOG.info("Kunai rain by {}", player.m_7755_().getString());
    }

    // ---- Contract Seal -------------------------------------------------------------------------------------------

    /** Sneak + grab on them: palm strike that seals their transformations for SEAL_TICKS. */
    static void contractSeal(ServerPlayer player, LivingEntity target) {
        long now = player.m_9236_().m_46467_();
        Long ready = SEAL_READY.get(player);
        if (!NinjaCombat.hasHiraishin(player)) {
            player.m_5661_(Component.m_237113_("You need Hiraishin kunai").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (ready != null && now < ready && ready - now <= SEAL_COOLDOWN) {
            player.m_5661_(Component.m_237113_("Contract Seal ready in " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        SEAL_READY.put(player, now + SEAL_COOLDOWN);
        Cooldowns.start(player, "Contract Seal", SEAL_COOLDOWN);
        SEALED.put(target, now + SEAL_TICKS);
        NinjaCombat.animate(player, "right_jab", 1.0F);
        NinjaCombat.freeze(target, 6, Vec3.f_82478_);
        unseal(target);
        ServerLevel level = (ServerLevel) target.m_9236_();
        Vec3 c = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.55D, 0.0D);
        level.m_8767_(ParticleTypes.f_123809_, c.f_82479_, c.f_82480_, c.f_82481_, 80, 0.5D, 0.7D, 0.5D, 1.0D);
        level.m_8767_(ParticleTypes.f_123747_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 0.8F, 1.4F);
        NinjaCombat.shakeBoth(player, target, 1.0F);
        player.m_5661_(Component.m_237113_("CONTRACT SEAL!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
        if (target instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("Contract Seal: your transformations are sealed for " + SEAL_TICKS / 20 + "s")
                    .m_130940_(ChatFormatting.RED), true);
        }
        LOG.info("Contract Seal: {} sealed {}", player.m_7755_().getString(), target);
    }

    /** Shuts off whatever transformation they have up. */
    private static void unseal(LivingEntity target) {
        try {
            if (target instanceof Player p && !ItemBijuCloak.getCloakStack(p).m_41619_()) {
                ItemBijuCloak.deactivate(p);
            }
            if (ItemSenjutsu.isSageModeActivated(target)) {
                ItemSenjutsu.deactivateSageMode(target);
            }
            if (target instanceof ServerPlayer sp && SixPaths.active(sp)) {
                SixPaths.deactivate(sp);
            }
        } catch (RuntimeException ex) {
            LOG.error("Contract Seal couldn't shut a mode off", ex);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SEALED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<LivingEntity, Long>> it = SEALED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, Long> e = it.next();
            LivingEntity t = e.getKey();
            long now = t.m_9236_().m_46467_();
            if (!t.m_6084_() || t.m_213877_() || now >= e.getValue() || now < e.getValue() - SEAL_TICKS) {
                it.remove();
                continue;
            }
            if (now % 5L == 0L) {
                unseal(t);
            }
            if (now % 10L == 0L) {
                ((ServerLevel) t.m_9236_()).m_8767_(ParticleTypes.f_123809_, t.m_20185_(), t.m_20186_() + t.m_20206_() * 0.5D,
                        t.m_20189_(), 6, 0.3D, 0.4D, 0.3D, 0.3D);
            }
        }
    }
}
