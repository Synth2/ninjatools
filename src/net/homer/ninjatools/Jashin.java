package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemScytheHidan;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hidan's Jashin ritual, with ShinobiCraft's Hidan scythe in hand.
 *
 * 1. Blood: hitting someone with the scythe (swung or thrown) takes their blood, good for BLOOD_TICKS.
 * 2. Ritual: crouch still for DRAW_TICKS with their blood and the blood circle is drawn at your feet; you're linked.
 * 3. While you stand in the circle (RADIUS) for up to RITUAL_TICKS, all damage you take is dealt to them as well
 *    (LivingDamageEvent, the final amount); sneak + swing at nothing stabs yourself for STAB_DAMAGE. And like Hidan
 *    you can't die from it: damage stops at half a heart left.
 * 4. Heart stab (Hidan's Ultimate, Super at full meter, Ultimates): standing in the circle, linked, you drive the spike
 *    into your own heart (HEART_WINDUP ticks of heartbeats first): they take HEART_SHARE of their max health; you,
 *    being immortal, are left at LAST_HEALTH; the ritual is done.
 * Leaving the circle, their death or the time running out ends it; COOLDOWN before the next. Poses:
 * ninjatools:jashin_ritual (held while standing in the circle) and ninjatools:jashin_stab.
 *
 * The circle is ShinobiCraft's own Jashin symbol (EntityHidan.EntityJashinSymbol, 4 blocks across, fading in and out),
 * Hidan's voice greets the ritual, and in the circle you take on his curse form (black skin, white skeleton, skull
 * face: NinjaToolsClient draws ShinobiCraft's own, from JASHIN_PLAYERS). A thrown Hidan scythe rattles its chain
 * (ShinobiCraft's sound, registered as ninjatools:scythe_chain). Logged as "[ninjatools/jashin]".
 *
 * SRG names: m_21205_ getMainHandItem, m_41720_ getItem, m_7639_ getEntity, m_7640_ getDirectEntity, m_6144_
 * isShiftKeyDown, f_20911_ swinging, f_20913_ swingTime, m_21223_ getHealth, m_6469_ hurt, m_269291_ damageSources,
 * m_269104_ indirectMagic, m_269264_ generic, f_19802_ invulnerableTime, m_8767_ sendParticles, m_6263_ playSound,
 * m_5661_ displayClientMessage, m_7755_ getName, m_46467_ getGameTime, m_20182_ position, m_6084_ isAlive,
 * m_213877_ isRemoved, m_6846_ getPlayerList, m_11314_ getPlayers.
 */
final class Jashin {
    private static final long BLOOD_TICKS = 1200L;
    private static final int DRAW_TICKS = 30;
    private static final long RITUAL_TICKS = 600L;
    private static final long COOLDOWN = 600L;
    private static final double RADIUS = 2.0D;
    private static final float STAB_DAMAGE = 4.0F;
    private static final float LAST_HEALTH = 1.0F;
    private static final int HEART_WINDUP = 30;
    private static final float HEART_SHARE = 0.6F;
    private static final net.minecraft.sounds.SoundEvent SCYTHE_CHAIN =
            net.minecraft.sounds.SoundEvent.m_262824_(new net.minecraft.resources.ResourceLocation("ninjatools", "scythe_chain"));
    /** Who's in a ritual (the curse form), as last sent to the clients. */
    private static java.util.List<java.util.UUID> cursed = java.util.List.of();
    private static final ParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.6F, 0.0F, 0.02F), 1.4F);
    private static final ParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.08F, 0.08F, 0.08F), 1.2F);
    private static final String RITUAL_POSE = "ninjatools:jashin_ritual";
    private static final String STAB_POSE = "ninjatools:jashin_stab";
    private static final Logger LOG = LogManager.getLogger("ninjatools/jashin");

    private record Blood(LivingEntity of, long until) {
    }

    private static final class Ritual {
        final LivingEntity target;
        final Vec3 center;
        final long until;
        net.narutomod.entity.EntityHidan.EntityJashinSymbol symbol;
        /** The heart stab: ticks into its wind-up, or -1. */
        int heart = -1;

        Ritual(LivingEntity target, Vec3 center, long until) {
            this.target = target;
            this.center = center;
            this.until = until;
        }
    }

    private static final Map<ServerPlayer, Blood> BLOOD_OF = new WeakHashMap<>();
    private static final Map<ServerPlayer, Ritual> RITUALS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Integer> DRAWING = new WeakHashMap<>();
    private static final Map<ServerPlayer, Vec3> LAST_POS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    /** When each player last hit someone (so that swing isn't a self-stab). */
    private static final Map<ServerPlayer, Long> HIT_AT = new WeakHashMap<>();
    /** Passing damage on: don't pass it on again. */
    private static boolean mirroring;

    private Jashin() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Jashin::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingHurtEvent.class, Jashin::onHurt);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, Jashin::onDamage);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, AttackEntityEvent.class, Jashin::onSwingHit);
        MinecraftForge.EVENT_BUS.addListener(Jashin::onJoin);
    }

    /** A thrown Hidan scythe rattles its chain. */
    private static void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (!event.getLevel().m_5776_() && event.getEntity() instanceof ItemScytheHidan.EntityCustom scythe) {
            event.getLevel().m_6263_(null, scythe.m_20185_(), scythe.m_20186_(), scythe.m_20189_(), SCYTHE_CHAIN,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    /** For the Ultimates menu (and Super on Auto): standing in your circle, linked to someone alive. */
    static boolean canHeartStab(ServerPlayer p) {
        Ritual r = RITUALS.get(p);
        return r != null && r.heart < 0 && r.target.m_6084_() && inCircle(p, r);
    }

    private static boolean inCircle(ServerPlayer p, Ritual r) {
        return Math.hypot(p.m_20185_() - r.center.f_82479_, p.m_20189_() - r.center.f_82481_) <= RADIUS + 0.3D;
    }

    /** Hidan's Ultimate: the spike into your own heart, after a few heartbeats. */
    static void heartStab(ServerPlayer p) {
        Ritual r = RITUALS.get(p);
        if (r == null) {
            return;
        }
        r.heart = 0;
        Component title = Component.m_237113_("DEATH RULING POSSESSED BLOOD").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
        for (ServerPlayer sp : new ServerPlayer[] {p, r.target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(0, 40, 10));
                sp.f_8906_.m_9829_(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(p, "hidan", SoundEvents.f_12317_, 1.5F, 0.9F);
        LOG.info("Jashin: {} heart stab on {}", p.m_7755_().getString(), r.target);
    }

    private static boolean scythe(ServerPlayer p) {
        return p.m_21205_().m_41720_() instanceof ItemScytheHidan.RangedItem;
    }

    /** The scythe drew their blood (swung, or thrown). */
    private static void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().m_7639_() instanceof ServerPlayer p) || event.getEntity() == p || mirroring) {
            return;
        }
        boolean thrown = event.getSource().m_7640_() instanceof ItemScytheHidan.EntityCustom;
        if (!thrown && !(event.getSource().m_7640_() == p && scythe(p))) {
            return;
        }
        Blood had = BLOOD_OF.get(p);
        BLOOD_OF.put(p, new Blood(event.getEntity(), p.m_9236_().m_46467_() + BLOOD_TICKS));
        if (had == null || had.of() != event.getEntity()) {
            p.m_5661_(Component.m_237113_("Blood of " + event.getEntity().m_7755_().getString() + " - crouch still to draw the circle")
                    .m_130940_(ChatFormatting.DARK_RED), true);
        }
    }

    private static void onSwingHit(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            HIT_AT.put(p, p.m_9236_().m_46467_());
        }
    }

    /** In the ritual: what you take, they take; and you don't go below LAST_HEALTH. */
    private static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || mirroring) {
            return;
        }
        Ritual r = RITUALS.get(p);
        if (r == null || !r.target.m_6084_()) {
            return;
        }
        float amount = event.getAmount();
        mirroring = true;
        try {
            r.target.f_19802_ = 0;
            r.target.m_6469_(p.m_269291_().m_269104_(p, p), amount);
        } finally {
            mirroring = false;
        }
        ServerLevel level = (ServerLevel) r.target.m_9236_();
        level.m_8767_(BLOOD, r.target.m_20185_(), r.target.m_20186_() + r.target.m_20206_() * 0.6D, r.target.m_20189_(),
                12, 0.25D, 0.3D, 0.25D, 0.1D);
        if (p.m_21223_() - amount < LAST_HEALTH) {
            event.setAmount(Math.max(0.0F, p.m_21223_() - LAST_HEALTH));
        }
        LOG.info("Jashin: {} took {}, passed to {}", p.m_7755_().getString(), amount, r.target);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !NinjaCombat.enabled.get()) {
            return;
        }
        if (event.getServer().m_129921_() % 5 == 0) {
            syncCursed(event.getServer());
        }
        for (ServerPlayer p : event.getServer().m_6846_().m_11314_()) {
            Vec3 pos = p.m_20182_();
            Vec3 last = LAST_POS.put(p, pos);
            double moved = last == null ? 0.0D : pos.m_82554_(last);
            Ritual r = RITUALS.get(p);
            if (r != null) {
                tickRitual(p, r, moved);
            } else {
                tickDrawing(p, moved);
            }
        }
    }

    /** Crouching still with their blood: the circle gets drawn. */
    private static void tickDrawing(ServerPlayer p, double moved) {
        Blood b = BLOOD_OF.get(p);
        long now = p.m_9236_().m_46467_();
        if (b == null || !scythe(p) || !p.m_6144_() || moved > 0.03D || !p.m_6084_()) {
            DRAWING.remove(p);
            return;
        }
        if (now > b.until() || !b.of().m_6084_() || b.of().m_213877_()) {
            BLOOD_OF.remove(p);
            DRAWING.remove(p);
            return;
        }
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            if (now % 20L == 0L) {
                p.m_5661_(Component.m_237113_("Ritual ready in " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            }
            return;
        }
        int drawn = DRAWING.merge(p, 1, Integer::sum);
        ServerLevel level = (ServerLevel) p.m_9236_();
        double done = drawn / (double) DRAW_TICKS;
        // The circle being traced, going round as it's drawn.
        double a = done * Math.PI * 2.0D;
        level.m_8767_(BLOOD, p.m_20185_() + Math.cos(a) * RADIUS, p.m_20186_() + 0.05D, p.m_20189_() + Math.sin(a) * RADIUS,
                3, 0.05D, 0.0D, 0.05D, 0.0D);
        if (drawn < DRAW_TICKS) {
            return;
        }
        DRAWING.remove(p);
        BLOOD_OF.remove(p);
        READY_AT.put(p, now + RITUAL_TICKS + COOLDOWN);
        Cooldowns.start(p, "Jashin Ritual", RITUAL_TICKS + COOLDOWN);
        Ritual ritual = new Ritual(b.of(), p.m_20182_(), now + RITUAL_TICKS);
        RITUALS.put(p, ritual);
        try {
            // ShinobiCraft's own Jashin symbol, the size of the circle, fading in under you.
            ritual.symbol = new net.narutomod.entity.EntityHidan.EntityJashinSymbol(level);
            ritual.symbol.m_6034_(ritual.center.f_82479_, ritual.center.f_82480_, ritual.center.f_82481_);
            level.m_7967_(ritual.symbol);
        } catch (RuntimeException ex) {
            ritual.symbol = null;
        }
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11913_, SoundSource.PLAYERS, 0.8F, 0.5F);
        NinjaCombat.scSound(p, "hidan", SoundEvents.f_12317_, 1.2F, 1.0F);
        NinjaCombat.scSound(p, "heartbeat", SoundEvents.f_12317_, 1.2F, 0.8F);
        NinjaCombat.holdPose(p, RITUAL_POSE);
        p.m_5661_(Component.m_237113_("JASHIN RITUAL: linked to " + b.of().m_7755_().getString())
                .m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        if (b.of() instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("Hidan's curse: what he takes, you take").m_130940_(ChatFormatting.RED), true);
        }
        LOG.info("Jashin: {} linked to {}", p.m_7755_().getString(), b.of());
    }

    /** In the circle: the ring, the self-stab, and the end. */
    private static void tickRitual(ServerPlayer p, Ritual r, double moved) {
        long now = p.m_9236_().m_46467_();
        double out = Math.hypot(p.m_20185_() - r.center.f_82479_, p.m_20189_() - r.center.f_82481_);
        String over = !p.m_6084_() ? "" : now >= r.until ? "The ritual is over" : out > RADIUS + 0.3D ? "You left the circle"
                : !r.target.m_6084_() || r.target.m_213877_() || r.target.m_9236_() != p.m_9236_() ? "The ritual is complete" : null;
        if (over != null) {
            end(p, r);
            if (!over.isEmpty()) {
                p.m_5661_(Component.m_237113_(over).m_130940_(ChatFormatting.GRAY), true);
            }
            LOG.info("Jashin: {} ritual ended ({})", p.m_7755_().getString(), over);
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        if (r.heart >= 0) {
            tickHeart(p, r, level);
            return;
        }
        if (now % 4L == 0L) {
            level.m_8767_(BLACK, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 3, 0.3D, 0.5D, 0.3D, 0.0D);
        }
        // Sneak + swing at nothing: stab yourself.
        Long hit = HIT_AT.get(p);
        boolean swingStart = p.f_20911_ && p.f_20913_ <= 1;
        if (swingStart && p.m_6144_() && (hit == null || now - hit > 2L)) {
            NinjaCombat.animate(p, STAB_POSE, 1.0F);
            p.f_19802_ = 0;
            p.m_6469_(p.m_269291_().m_269264_(), STAB_DAMAGE);
            level.m_8767_(BLOOD, p.m_20185_(), p.m_20186_() + 1.1D, p.m_20189_(), 15, 0.2D, 0.2D, 0.2D, 0.1D);
            level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 0.8F, 0.6F);
            HIT_AT.put(p, now);
        } else if (moved < 0.03D) {
            try {
                if (!CustomAnimations.isPlaying(p)) {
                    NinjaCombat.holdPose(p, RITUAL_POSE);
                }
            } catch (RuntimeException ex) {
                // No pose then.
            }
        } else {
            stopPose(p);
        }
    }

    /** The heart stab: heartbeats, the spike raised, then driven in. */
    private static void tickHeart(ServerPlayer p, Ritual r, ServerLevel level) {
        int t = r.heart++;
        if (t % 10 == 0 && t < HEART_WINDUP) {
            NinjaCombat.scSound(p, "heartbeat", SoundEvents.f_12317_, 2.0F, 0.8F + t * 0.01F);
            NinjaNet.shake(p, 0.6F);
            if (r.target instanceof ServerPlayer tp) {
                NinjaNet.shake(tp, 0.8F);
            }
        }
        level.m_8767_(BLACK, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 4, 0.3D, 0.6D, 0.3D, 0.0D);
        if (t == HEART_WINDUP - 4) {
            NinjaCombat.animate(p, STAB_POSE, 0.8F);
        }
        if (t < HEART_WINDUP) {
            return;
        }
        // The spike into your own heart: they take it; you, immortal, are left at half a heart.
        mirroring = true;
        try {
            r.target.f_19802_ = 0;
            r.target.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(p, p), Math.max(4.0F, PvpMelee.share(r.target, HEART_SHARE)));
        } finally {
            mirroring = false;
        }
        p.m_21153_(Math.min(p.m_21223_(), LAST_HEALTH));
        Vec3 chest = p.m_20182_().m_82520_(0.0D, 1.2D, 0.0D);
        level.m_8767_(BLOOD, chest.f_82479_, chest.f_82480_, chest.f_82481_, 60, 0.2D, 0.2D, 0.2D, 0.25D);
        Vec3 theirs = r.target.m_20182_().m_82520_(0.0D, r.target.m_20206_() * 0.6D, 0.0D);
        level.m_8767_(BLOOD, theirs.f_82479_, theirs.f_82480_, theirs.f_82481_, 80, 0.25D, 0.3D, 0.25D, 0.3D);
        level.m_6263_(null, chest.f_82479_, chest.f_82480_, chest.f_82481_, SoundEvents.f_12317_, SoundSource.PLAYERS, 1.5F, 0.5F);
        NinjaCombat.scSound(p, "heartbeat", SoundEvents.f_12317_, 2.5F, 0.5F);
        NinjaCombat.shakeBoth(p, r.target, 2.5F);
        Component finish = Component.m_237113_("ULTIMATE FINISH!").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
        p.m_5661_(finish, true);
        if (r.target instanceof ServerPlayer tp) {
            tp.m_5661_(finish, true);
        }
        LOG.info("Jashin: {} stabbed their heart; {} took it", p.m_7755_().getString(), r.target);
        end(p, r);
    }

    /** The ritual's over: the symbol fades, the curse form goes. */
    private static void end(ServerPlayer p, Ritual r) {
        RITUALS.remove(p);
        stopPose(p);
        if (r.symbol != null && !r.symbol.m_213877_()) {
            r.symbol.fadeOut();
        }
    }

    /** Everyone's client learns who's in a ritual (for the curse form), whenever that changes. */
    private static void syncCursed(net.minecraft.server.MinecraftServer server) {
        java.util.List<java.util.UUID> now = new java.util.ArrayList<>();
        for (ServerPlayer p : RITUALS.keySet()) {
            if (!p.m_9232_()) {
                now.add(p.m_20148_());
            }
        }
        if (!now.equals(cursed)) {
            cursed = now;
            for (ServerPlayer p : server.m_6846_().m_11314_()) {
                NinjaNet.jashinPlayers(p, now);
            }
        }
    }

    private static void stopPose(ServerPlayer p) {
        try {
            if (CustomAnimations.isPlaying(p, RITUAL_POSE)) {
                CustomAnimations.stopAnimation(p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }
}
