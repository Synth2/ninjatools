package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hitstun, fighting-game style, from melee MOVES only (barrage, blitz, heavy, dash hits and the rest): a player's
 * hit that lands with the attacker striking directly, but NOT a normal click hit (the M1 combo and its finisher, a
 * sword swing), locks the one hit out of acting for a moment: no attacking, guarding, dashing, jutsu or other moves. Hit while in the air (launched, juggled), it lasts
 * until they land (capped). Mobs hit get their own attacks cancelled. The escapes still work: parry (a 3rd Strike
 * "red parry", which also ends the hitstun), combo breaker, tech and mashing.
 *
 * The stunned player's client is told too (NinjaNet.Stun) so dash and clicks are stopped there, where they start.
 */
final class Hitstun {
    /** A normal hit: longer than the gap between two combo punches, so a hit that lands makes the next one safe. */
    static final int HIT = 8;
    /** Stuck in the air: hitstun holds until landing, but never more than this after the first hit. */
    private static final long AIR_CAP = 60L;

    /** entity -> {stunned until, when this stun started}. */
    private static final Map<LivingEntity, long[]> STUNS = new WeakHashMap<>();
    /** player -> {target entity id, game time} of their last normal click hit that went through: no hitstun from it. */
    private static final Map<Player, long[]> CLICKS = new WeakHashMap<>();

    private Hitstun() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, Hitstun::onDamage);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Hitstun::onLivingAttack);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Hitstun::onAttack);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, Hitstun::onClickHit);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Hitstun::onUseStart);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Hitstun::onRightClick);
        MinecraftForge.EVENT_BUS.addListener(Hitstun::onServerTick);
    }

    private static long now(Entity e) {
        return e.m_9236_().m_46467_();
    }

    static boolean stunned(Entity e) {
        long[] s = e instanceof LivingEntity l ? STUNS.get(l) : null;
        return s != null && now(e) < s[0];
    }

    static void stun(LivingEntity e, int ticks) {
        long t = now(e);
        long[] s = STUNS.get(e);
        if (s == null || t >= s[0]) {
            s = new long[] {t + ticks, t};
            STUNS.put(e, s);
        } else {
            s[0] = Math.max(s[0], t + ticks);
        }
        tell(e, s[0] - t);
    }

    /** Ticks of stun left (0 = free). */
    static long left(LivingEntity e) {
        long[] s = STUNS.get(e);
        return s == null ? 0L : Math.max(0L, s[0] - now(e));
    }

    /** A parry while stunned (red parry): you're free at once. */
    static void clear(LivingEntity e) {
        if (STUNS.remove(e) != null) {
            tell(e, 0L);
        }
    }

    private static void tell(LivingEntity e, long ticks) {
        if (e instanceof ServerPlayer p) {
            NinjaNet.stun(p, (int) ticks);
        }
    }

    /** A move's melee hit (the player struck directly, and not with a normal click this tick) that did damage. */
    private static void onDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        Entity by = event.getSource().m_7639_();
        if (target.m_9236_().f_46443_ || !NinjaCombat.enabled.get() || event.getAmount() <= 0.0F
                || !(by instanceof Player p) || by == target || event.getSource().m_7640_() != by) {
            return;
        }
        long[] click = CLICKS.get(p);
        if (click != null && click[0] == target.m_19879_() && click[1] == now(p) || NinjaCombat.blocks(target, event.getSource())) {
            return;
        }
        stun(target, HIT);
    }

    /** A normal click hit that wasn't turned into something else (it isn't a move). */
    private static void onClickHit(AttackEntityEvent event) {
        if (!event.getEntity().m_9236_().f_46443_ && !event.isCanceled()) {
            CLICKS.put(event.getEntity(), new long[] {event.getTarget().m_19879_(), now(event.getEntity())});
        }
    }

    /** Stunned: your own melee hits don't land (mobs too, whose attacks aren't key presses we can stop). */
    private static void onLivingAttack(LivingAttackEvent event) {
        Entity by = event.getSource().m_7639_();
        if (by != null && event.getSource().m_7640_() == by && stunned(by)) {
            event.setCanceled(true);
        }
    }

    private static void onAttack(AttackEntityEvent event) {
        if (!event.getEntity().m_9236_().f_46443_ && stunned(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** No jutsu (or anything else held to use) while stunned. */
    private static void onUseStart(LivingEntityUseItemEvent.Start event) {
        if (!event.getEntity().m_9236_().f_46443_ && stunned(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void onRightClick(PlayerInteractEvent.RightClickItem event) {
        if (!event.getEntity().m_9236_().f_46443_ && stunned(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** In the air, hitstun lasts until landing (up to AIR_CAP); gone or dead entries are dropped. */
    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || STUNS.isEmpty()) {
            return;
        }
        List<LivingEntity> done = new ArrayList<>();
        for (Map.Entry<LivingEntity, long[]> en : STUNS.entrySet()) {
            LivingEntity e = en.getKey();
            long[] s = en.getValue();
            long t = now(e);
            if (!e.m_6084_() || e.m_213877_()) {
                done.add(e);
            } else if (t < s[0] && !e.m_20096_() && t < s[1] + AIR_CAP && s[0] - t <= 2L) {
                s[0] = t + 3L;
                tell(e, 3L);
            } else if (t >= s[0]) {
                done.add(e);
            }
        }
        for (LivingEntity e : done) {
            STUNS.remove(e);
        }
    }
}
