package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.Chakra;
import net.narutomod.CustomAnimations;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * K.O. in PvP: a player brought to 0 by another player is downed instead of killed. Downed, you crawl (swimming pose,
 * slowed, no jumping), have no chakra and can't hurt anyone, and nothing hurts you except:
 * - an enemy player's hit, which finishes you (a real death, a normal respawn);
 * - an Edo Tensei user's Grab, which takes your soul (EdoTensei.snatch).
 * A teammate sneaking right next to you for REVIVE ticks gets you up at REVIVE_HEALTH; left alone for DOWN_TICKS you
 * get up on your own at GETUP_HEALTH; Awakening or Baryon Mode (the Awaken key, NinjaCombat) gets you up at once, as a
 * comeback. Downed, the other Ninjatools keys do nothing. Edo Tensei bodies aren't downed (they crumble and rebuild, EdoTensei), and a death
 * let through on purpose (a finish, the Six Paths Seal) passes `bypass`. Logged as "[ninjatools/ko]".
 *
 * SRG names: m_21223_ getHealth, m_21153_ setHealth, m_21233_ getMaxHealth, m_6469_ hurt, m_6667_ die, f_19802_
 * invulnerableTime, setForcedPose (Forge), m_6144_ isShiftKeyDown, m_7307_ isAlliedTo, m_7292_ addEffect, m_21195_
 * removeEffect, m_20095_ clearFire, m_150110_ getAbilities, m_6885_ onUpdateAbilities, m_7500_ isCreative, m_5833_
 * isSpectator, f_268724_ FELL_OUT_OF_WORLD, f_286979_ GENERIC_KILL, m_276093_ is, m_8767_ sendParticles.
 */
final class KO {
    private static final long DOWN_TICKS = 400L;
    private static final int REVIVE = 60;
    private static final double REVIVE_RANGE = 2.5D;
    private static final float REVIVE_HEALTH = 0.3F;
    private static final float GETUP_HEALTH = 0.1F;
    private static final String LYING = "ninjatools:downed";
    private static final String CRAWL = "ninjatools:downed_crawl";
    /** One crawl cycle (ShinobiCraft won't loop a clip, so it's replayed while you move). */
    private static final long CRAWL_CYCLE = 20L;
    /** Just downed, nothing finishes you for this long (the rest of a combo or Ultimate doesn't kill on the spot). */
    private static final long GRACE = 20L;
    private static final Logger LOG = LogManager.getLogger("ninjatools/ko");

    /** Set while a death is let through on purpose (a finish, the Six Paths Seal). */
    static boolean bypass;

    private static final class Down {
        final long since;
        final long until;
        int revive;
        /** For the animation: where they were last tick, when the crawl cycle last started, lying still or not. */
        Vec3 last;
        long crawlAt = -CRAWL_CYCLE;
        boolean lying;

        Down(long since) {
            this.since = since;
            until = since + DOWN_TICKS;
        }
    }

    private static final Map<ServerPlayer, Down> DOWNED = new WeakHashMap<>();

    private KO() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, KO::onDamage);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDeathEvent.class, KO::onDeath);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, KO::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, AttackEntityEvent.class, KO::onSwing);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, PlayerInteractEvent.RightClickItem.class, KO::onUseItem);
        MinecraftForge.EVENT_BUS.addListener(KO::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(KO::onLogout);
    }

    static boolean downed(Entity e) {
        return e instanceof ServerPlayer p && DOWNED.containsKey(p);
    }

    /** Brought down by another player (not a teammate's friendly fire: that's cancelled before it gets here). */
    private static boolean pvp(LivingEntity victim, DamageSource source) {
        return victim instanceof ServerPlayer && source.m_7639_() instanceof Player by && by != victim;
    }

    /** A hit that would kill: they keep 1 health and go down instead. */
    private static void onDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (bypass || !pvp(victim, event.getSource()) || downed(victim) || EdoTensei.isEdo(victim)
                || event.getAmount() < victim.m_21223_()) {
            return;
        }
        if (NinjaCombat.rollFlow((ServerPlayer) victim, (Player) event.getSource().m_7639_())) {
            event.setAmount(0.0F);
            return;
        }
        event.setAmount(Math.max(0.0F, victim.m_21223_() - 1.0F));
        down((ServerPlayer) victim, (Player) event.getSource().m_7639_());
    }

    /** Anything that still gets a PvP death through (health set straight to 0): downed instead. */
    private static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (bypass || !pvp(victim, event.getSource()) || EdoTensei.isEdo(victim)) {
            return;
        }
        event.setCanceled(true);
        victim.m_21153_(1.0F);
        if (!downed(victim) && NinjaCombat.rollFlow((ServerPlayer) victim, (Player) event.getSource().m_7639_())) {
            return;
        }
        if (!downed(victim)) {
            down((ServerPlayer) victim, (Player) event.getSource().m_7639_());
        }
    }

    /** /kotest: down yourself, to see it alone. */
    static String test(ServerPlayer p) {
        if (DOWNED.containsKey(p)) {
            return "You're already down.";
        }
        down(p, null);
        return "Downed for " + DOWN_TICKS / 20 + "s (a teammate sneaking next to you revives you).";
    }

    private static void down(ServerPlayer victim, Player by) {
        DOWNED.put(victim, new Down(victim.m_9236_().m_46467_()));
        victim.setForcedPose(Pose.SWIMMING);
        victim.m_20095_();
        if (!victim.m_7500_() && victim.m_150110_().f_35935_) {
            victim.m_150110_().f_35935_ = false;
            victim.m_6885_();
        }
        effects(victim);
        Chakra.pathway(victim).set(0.0D);
        victim.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
        victim.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("a teammate can revive you (sneak next to you)")
                .m_130940_(ChatFormatting.GRAY)));
        victim.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("K.O.").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD)));
        NinjaNet.downed(victim, (int) DOWN_TICKS);
        NinjaNet.shake(victim, 2.0F);
        if (by instanceof ServerPlayer killer) {
            String hint = EdoTensei.canSnatch(killer) ? "hit them to finish, Grab to take their soul" : "hit them again to finish";
            killer.m_5661_(Component.m_237113_("K.O.! " + victim.m_7755_().getString() + " is down - " + hint)
                    .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        }
        ServerLevel level = (ServerLevel) victim.m_9236_();
        level.m_8767_(ParticleTypes.f_123796_, victim.m_20185_(), victim.m_20186_() + 0.3D, victim.m_20189_(), 30, 0.6D, 0.1D, 0.6D, 0.05D);
        NinjaCombat.scSound(victim, "ko", SoundEvents.f_12313_, 1.2F, 0.6F);
        LOG.info("K.O.: {} downed by {}", victim.m_7755_().getString(), by == null ? "-" : by.m_7755_().getString());
    }

    private static void effects(ServerPlayer p) {
        p.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 3, false, false));
        // Jump Boost past 127 wraps negative: no jumping.
        p.m_7292_(new MobEffectInstance(MobEffects.f_19603_, 30, 200, false, false));
    }

    /** Downed: you can't hurt anyone, and only an enemy (finish) or the void gets to you. */
    private static void onAttacked(LivingAttackEvent event) {
        DamageSource source = event.getSource();
        if (downed(source.m_7639_())) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer victim) || !DOWNED.containsKey(victim) || bypass) {
            return;
        }
        if (source.m_276093_(DamageTypes.f_268724_) || source.m_276093_(DamageTypes.f_286979_)) {
            clear(victim);
            return;
        }
        event.setCanceled(true);
        if (source.m_7639_() instanceof Player by && by != victim && !by.m_7307_(victim)
                && victim.m_9236_().m_46467_() - DOWNED.get(victim).since >= GRACE) {
            finish(victim, source);
        }
    }

    /** An enemy's hit on someone downed: a real death. */
    static void finish(ServerPlayer victim, DamageSource source) {
        clear(victim);
        bypass = true;
        try {
            victim.f_19802_ = 0;
            victim.m_6469_(source, Float.MAX_VALUE);
            if (victim.m_6084_()) {
                victim.m_21153_(0.0F);
                victim.m_6667_(source);
            }
        } finally {
            bypass = false;
        }
        LOG.info("K.O.: {} finished", victim.m_7755_().getString());
    }

    private static void onSwing(AttackEntityEvent event) {
        if (downed(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (downed(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** No longer downed (soul taken, finished, the void, logged out), without getting up. */
    static void clear(ServerPlayer p) {
        if (DOWNED.remove(p) != null) {
            try {
                if (CustomAnimations.isPlaying(p, LYING) || CustomAnimations.isPlaying(p, CRAWL)) {
                    CustomAnimations.stopAnimation(p);
                }
            } catch (RuntimeException ex) {
                // ShinobiCraft's animation code changed.
            }
            p.m_21195_(MobEffects.f_19597_);
            p.m_21195_(MobEffects.f_19603_);
            p.setForcedPose(null);
            NinjaNet.downed(p, 0);
        }
    }

    /** A comeback (Awakening, Baryon Mode) while downed: straight back up with this share of health. */
    static void comeback(ServerPlayer p, float share, String how) {
        if (DOWNED.containsKey(p)) {
            getUp(p, share, how);
            NinjaNet.shake(p, 1.5F);
        }
    }

    private static void getUp(ServerPlayer p, float share, String how) {
        clear(p);
        p.m_21153_(Math.max(1.0F, p.m_21233_() * share));
        p.m_5661_(Component.m_237113_(how).m_130940_(ChatFormatting.GREEN), true);
        NinjaCombat.ring(p, ParticleTypes.f_123796_, 0.4D);
        LOG.info("K.O.: {} up ({})", p.m_7755_().getString(), how);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DOWNED.isEmpty()) {
            return;
        }
        List<ServerPlayer> up = new ArrayList<>();
        for (Iterator<Map.Entry<ServerPlayer, Down>> it = DOWNED.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<ServerPlayer, Down> e = it.next();
            ServerPlayer p = e.getKey();
            Down d = e.getValue();
            if (!p.m_6084_() || p.m_9232_() || p.m_5833_()) {
                it.remove();
                p.setForcedPose(null);
                NinjaNet.downed(p, 0);
                continue;
            }
            long now = p.m_9236_().m_46467_();
            if (now % 20 == 0) {
                effects(p);
            }
            Chakra.pathway(p).set(0.0D);
            animate(p, d, now);
            ServerPlayer reviver = reviver(p);
            if (reviver != null) {
                d.revive++;
                int pct = d.revive * 100 / REVIVE;
                reviver.m_5661_(Component.m_237113_("Reviving " + p.m_7755_().getString() + ": " + pct + "%").m_130940_(ChatFormatting.GREEN), true);
                p.m_5661_(Component.m_237113_(reviver.m_7755_().getString() + " is reviving you: " + pct + "%").m_130940_(ChatFormatting.GREEN), true);
                ((ServerLevel) p.m_9236_()).m_8767_(ParticleTypes.f_123748_, p.m_20185_(), p.m_20186_() + 0.5D, p.m_20189_(), 1,
                        0.3D, 0.2D, 0.3D, 0.0D);
                if (d.revive >= REVIVE) {
                    up.add(p);
                    reviver.m_5661_(Component.m_237113_("Revived " + p.m_7755_().getString()).m_130940_(ChatFormatting.GREEN), true);
                }
                continue;
            }
            d.revive = Math.max(0, d.revive - 2);
            if (now >= d.until) {
                up.add(p);
            } else if (now % 10 == 0) {
                p.m_5661_(Component.m_237113_("DOWNED - up in " + (d.until - now + 19) / 20 + "s").m_130940_(ChatFormatting.RED), true);
            }
        }
        for (ServerPlayer p : up) {
            Down d = DOWNED.get(p);
            boolean revived = d != null && d.revive >= REVIVE;
            getUp(p, revived ? REVIVE_HEALTH : GETUP_HEALTH, revived ? "Revived!" : "You got back up");
        }
    }

    /** Crawling (the cycle, replayed) while they move, lying still with an arm reaching out when they don't. */
    private static void animate(ServerPlayer p, Down d, long now) {
        Vec3 pos = p.m_20182_();
        boolean moving = d.last != null && pos.m_82546_(d.last).m_165925_() > 0.0004D;
        d.last = pos;
        if (moving) {
            if (now - d.crawlAt >= CRAWL_CYCLE) {
                d.crawlAt = now;
                d.lying = false;
                NinjaCombat.animate(p, CRAWL, 1.0F);
            }
        } else if (!d.lying && now - d.crawlAt >= CRAWL_CYCLE) {
            d.lying = true;
            NinjaCombat.holdPose(p, LYING);
        }
    }

    /** A teammate sneaking right next to them. */
    private static ServerPlayer reviver(ServerPlayer p) {
        for (ServerPlayer o : p.m_9236_().m_7654_().m_6846_().m_11314_()) {
            if (o != p && o.m_6084_() && !o.m_5833_() && o.m_9236_() == p.m_9236_() && o.m_6144_() && p.m_7307_(o)
                    && !DOWNED.containsKey(o) && o.m_20270_(p) <= REVIVE_RANGE) {
                return o;
            }
        }
        return null;
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && DOWNED.remove(p) != null) {
            p.setForcedPose(null);
            NinjaNet.downed(p, 0);
        }
    }
}
