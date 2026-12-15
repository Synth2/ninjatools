package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntitySummonAnimal;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Player-vs-player damage scaling, built on how ShinobiCraft sizes things: a player's health is 20 + ninja XP x 0.005
 * (520 at max level; MaxHealth.levelHealth), forms add more on top (Rinne-Sharingan +380, tailed beast cloak +180,
 * Gates, Sage Mode +80), and jutsu damage is fixed per jutsu (a strong one at full power is about 100-150), so it was
 * made for max-level fights. Everything here is measured against the target's level health, not their max health, so
 * a form's extra health still makes them tougher.
 *
 * - Melee (a punch, kick or weapon hit from the player themself): BASE of the target's level health per plain hit,
 *   times the move's own multiplier (the hit's damage over the attacker's attack damage: heavies, finishers, combo
 *   steps, guard, kits; at most MOVE_CAP), times the attacker's form (attack damage ^ 0.25, between 1 and FORM_CAP),
 *   capped at HIT_CAP. Flurry hits (barrage, Blitz, Lion's Barrage, Hidden Lotus, rush; NinjaCombat sets rapid) count
 *   RAPID of that, so a whole barrage is a few punches, not a health bar. Armor doesn't reduce it.
 * - ShinobiCraft jutsus, thrown weapons and summons a player causes (the direct entity is a narutomod one): its own
 *   damage, times JUTSU_SCALE, scaled from a max-level target (REF_HEALTH) to this one's level health, at most
 *   JUTSU_CAP of their max health per second (JUTSU_WINDOW) from one attacker however many hits it's split into, so
 *   nothing one-shots. Armor doesn't reduce it either.
 * - Ninjatools' own moves that size their damage themselves (jutsuShare, or share = a set share of max health) are
 *   marked for that tick and left alone.
 * - EVERYTHING ELSE a player causes (4.286, user: "some moves or m1s in certain form can remove like 300 hp in base form
 *   on max level"; logs: explosions, form shockwaves, Gates/electric hits, raw ninjutsu from our moves went through
 *   "unscaled", up to 27000): scaled like a ShinobiCraft jutsu ("other" in the log).
 * - Safety net on top of all of it: one attacker never takes more than TOTAL_CAP of a target's max health per
 *   TOTAL_WINDOW ticks, whatever the source (after armor and /playerdamage; a K.O. finish is exempt).
 * /playerdamage scales all of it (100 = as above). The server log gets a "[ninjatools/pvp]" line per hit.
 *
 * SRG names: m_276093_ DamageSource.is, f_268464_ PLAYER_ATTACK, m_7639_ getEntity, m_7640_ getDirectEntity,
 * m_21133_ getAttributeValue, f_22281_ ATTACK_DAMAGE, m_21233_ getMaxHealth, m_46467_ getGameTime, m_7755_ getName,
 * m_19385_ DamageSource.getMsgId, m_20613_ EntityType.getKey, m_6095_ getType, m_135827_ getNamespace, m_135815_ getPath.
 */
final class PvpMelee {
    private static final float BASE = 0.02F;
    private static final float MOVE_CAP = 6.0F;
    private static final float FORM_CAP = 2.0F;
    private static final float HIT_CAP = 0.08F;
    private static final float RAPID = 0.5F;
    private static final float REF_HEALTH = 520.0F;
    /** Long fights: a strong jutsu (100-150 raw) takes about 6-9% of a max-level player's health. */
    private static final float JUTSU_SCALE = 0.3F;
    private static final float JUTSU_CAP = 0.12F;
    /**
     * JUTSU_CAP is per JUTSU_WINDOW ticks from one attacker to one target, however many hits it's split into: some
     * jutsus hit every tick (a truth-seeking ball's blast hits everyone inside once per tick while it grows, radius x 10
     * each), which added up to more than a full health bar.
     */
    private static final long JUTSU_WINDOW = 20L;
    /** The safety net: at most this share of max health from one attacker per TOTAL_WINDOW ticks (user OK'd 25%/s). */
    private static final float TOTAL_CAP = 0.25F;
    private static final long TOTAL_WINDOW = 20L;
    private static final Logger LOG = LogManager.getLogger("ninjatools/pvp");

    /** Set by NinjaCombat around a flurry hit. */
    static boolean rapid;

    private record Pending(long tick, float amount, String kind) {
    }

    /** Jutsu damage one attacker has done to one target since start. */
    private static final class Window {
        long start;
        float dealt;
    }

    private static final Map<LivingEntity, Map<Player, Window>> WINDOWS = new WeakHashMap<>();

    private static final Map<LivingEntity, Pending> PENDING = new WeakHashMap<>();
    /** Targets hit this tick by damage our own moves already sized (jutsuShare / share): tick. */
    private static final Map<LivingEntity, Long> PRESCALED = new WeakHashMap<>();
    /** The safety net's windows: target -> attacker -> damage dealt since start. */
    private static final Map<LivingEntity, Map<Player, Window>> TOTALS = new WeakHashMap<>();

    private PvpMelee() {
    }

    /** Must run before NinjaTools' /playerdamage listener (same LOWEST priority, registered first). */
    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingHurtEvent.class, PvpMelee::onHurt);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDamageEvent.class, PvpMelee::onDamage);
    }

    /** The player behind this damage (summons count as their summoner), or null. */
    private static Player attacker(DamageSource source) {
        Entity e = source.m_7639_();
        if (e instanceof EntitySummonAnimal.ISummon summon && summon.getSummoner() != null) {
            e = summon.getSummoner();
        }
        return e instanceof Player p ? p : null;
    }

    /** A ShinobiCraft jutsu, weapon or summon did it (not the player directly, and not one of our own moves). */
    private static boolean shinobiCraft(Entity direct) {
        return direct != null && !(direct instanceof Player) && "narutomod".equals(EntityType.m_20613_(direct.m_6095_()).m_135827_());
    }

    /**
     * A punch, kick or weapon hit from the attacker themself. In Sage Mode ShinobiCraft cancels every hit a sage makes
     * and deals it again as senjutsu damage (ItemSenjutsu.EventHook.onSageModeAttack), still from the player directly:
     * that's a punch too, or it would skip all of this at full raw damage.
     */
    private static boolean melee(DamageSource source, Player attacker) {
        if (source.m_7640_() != attacker) {
            return false;
        }
        if (source.m_276093_(DamageTypes.f_268464_)) {
            return true;
        }
        try {
            return net.narutomod.item.ItemJutsu.isDamageSourceSenjutsu(source);
        } catch (Throwable ex) {
            return false;
        }
    }

    /** Players, and sparring dummies (which stand in for a player with their spawner's stats). */
    private static boolean pvpTarget(LivingEntity e) {
        return e instanceof ServerPlayer || Sparring.isDummy(e);
    }

    private static float levelHealth(LivingEntity e) {
        return e instanceof ServerPlayer ? MaxHealth.levelHealth(e) : Sparring.levelHealth(e);
    }

    private static void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (!pvpTarget(target)) {
            return;
        }
        DamageSource source = event.getSource();
        Player attacker = attacker(source);
        if (attacker == null || attacker == target) {
            return;
        }
        float level = levelHealth(target);
        float amount;
        String kind;
        if (melee(source, attacker)) {
            float atk = Math.max(1.0F, (float) attacker.m_21133_(Attributes.f_22281_));
            float move = Math.min(MOVE_CAP, event.getAmount() / atk);
            float form = Math.max(1.0F, Math.min(FORM_CAP, (float) Math.pow(atk, 0.25D)));
            amount = Math.min(HIT_CAP * level, BASE * level * move * form * (rapid ? RAPID : 1.0F));
            kind = rapid ? "flurry" : "melee";
        } else {
            Long marked = PRESCALED.get(target);
            boolean prescaled = marked != null && marked == target.m_9236_().m_46467_();
            if (prescaled) {
                // One of our own moves already sized this (a set share of health or jutsuShare).
                LOG.info("{} -> {}: {} pre-scaled ({})", attacker.m_7755_().getString(), target.m_7755_().getString(), source.m_19385_(),
                        String.format("%.1f", event.getAmount()));
                return;
            }
            amount = Math.min(JUTSU_CAP * target.m_21233_(), event.getAmount() * JUTSU_SCALE * level / REF_HEALTH);
            long now = target.m_9236_().m_46467_();
            Window w = WINDOWS.computeIfAbsent(target, t -> new WeakHashMap<>()).computeIfAbsent(attacker, a -> new Window());
            if (now - w.start >= JUTSU_WINDOW) {
                w.start = now;
                w.dealt = 0.0F;
            }
            amount = Math.min(amount, JUTSU_CAP * target.m_21233_() - w.dealt);
            if (amount <= 0.0F) {
                event.setCanceled(true);
                return;
            }
            w.dealt += amount;
            kind = shinobiCraft(source.m_7640_())
                    ? source.m_19385_() + " from " + EntityType.m_20613_(source.m_7640_().m_6095_()).m_135815_()
                    : source.m_19385_() + " other";
        }
        PENDING.put(target, new Pending(target.m_9236_().m_46467_(), amount, kind + " (raw " + String.format("%.1f", event.getAmount()) + ")"));
        event.setAmount(amount);
    }

    /**
     * Raw jutsu damage from one of Ninjatools' own moves, scaled for a player target the way ShinobiCraft's jutsus are
     * (JUTSU_SCALE, from a max-level target, at most JUTSU_CAP of their max health); anyone else takes it as it is.
     */
    static float jutsuShare(LivingEntity target, float raw) {
        if (!pvpTarget(target)) {
            return raw;
        }
        PRESCALED.put(target, target.m_9236_().m_46467_());
        return Math.min(JUTSU_CAP * target.m_21233_(), raw * JUTSU_SCALE * levelHealth(target) / REF_HEALTH);
    }

    /** A set share of the target's max health (our ultimates' hits), marked so it isn't scaled again. */
    static float share(LivingEntity target, float fraction) {
        if (pvpTarget(target)) {
            PRESCALED.put(target, target.m_9236_().m_46467_());
        }
        return target.m_21233_() * fraction;
    }

    /** After armor: put back the scaled amount, times /playerdamage; then the safety net. */
    private static void onDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (!pvpTarget(target)) {
            return;
        }
        Player attacker = attacker(event.getSource());
        if (attacker == null || attacker == target) {
            return;
        }
        Pending p = PENDING.remove(target);
        if (p != null && p.tick() == target.m_9236_().m_46467_()) {
            float amount = p.amount() * NinjaTools.playerDamageScale();
            event.setAmount(amount);
            LOG.info("{} -> {}: {} = {} ({}% of their {} max)", attacker.m_7755_().getString(), target.m_7755_().getString(),
                    p.kind(), String.format("%.1f", amount), String.format("%.1f", 100.0F * amount / target.m_21233_()),
                    String.format("%.0f", target.m_21233_()));
        }
        if (KO.bypass) {
            return;
        }
        long now = target.m_9236_().m_46467_();
        Window w = TOTALS.computeIfAbsent(target, t -> new WeakHashMap<>()).computeIfAbsent(attacker, a -> new Window());
        if (now - w.start >= TOTAL_WINDOW) {
            w.start = now;
            w.dealt = 0.0F;
        }
        float room = TOTAL_CAP * target.m_21233_() - w.dealt;
        float amount = event.getAmount();
        if (amount > room) {
            LOG.info("{} -> {}: safety net cut {} to {} ({}% of their {} max in {}t already)", attacker.m_7755_().getString(),
                    target.m_7755_().getString(), String.format("%.1f", amount), String.format("%.1f", Math.max(0.0F, room)),
                    String.format("%.0f", 100.0F * w.dealt / target.m_21233_()), String.format("%.0f", target.m_21233_()), now - w.start);
            if (room <= 0.0F) {
                event.setCanceled(true);
                return;
            }
            amount = room;
            event.setAmount(amount);
        }
        w.dealt += amount;
    }
}
