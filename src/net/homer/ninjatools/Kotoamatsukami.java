package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Kotoamatsukami, Shisui's Ultimate: the Super key at full meter while wearing Shisui's Mangekyo, on someone who meets
 * your eyes (mobs always do). The meter stays if they don't.
 * - A mob is yours for good (OWNER_TAG in its data, kept through saves): it never targets you, your team or your other
 *   ones, goes after whoever hurts you or whoever you hit, and follows you around.
 * - A player is yours without being told: they can't hurt you or your team, and their body turns on whoever is nearest
 *   (anyone but you, your team and themselves): their view is turned to them, they're walked over and they swing at
 *   them, for DURATION ticks. With nobody else around (a 1v1) their body turns on itself instead for SOLO_DURATION
 *   ticks: walked away from you, looking away, striking themselves (SELF_RAW every SELF_EVERY ticks).
 * Every cast opens with the cinematic (KotoClient, after the user's Storm gif): Shisui's Mangekyo rising behind you
 * like a red moon while they stand frozen for CINEMATIC ticks, the eye filling your screens, a white flash; then a
 * player takes CRUSH_RAW before their body is yours.
 * Logged as "[ninjatools/koto]".
 *
 * SRG names: m_5706_ Player.attack, m_6674_ swing, m_21188_ getLastHurtByMob, m_21213_ getLastHurtByMobTimestamp,
 * m_21214_ getLastHurtMob, m_6710_ setTarget, m_5448_ getTarget, m_21530_ setPersistenceRequired, m_21573_ getNavigation,
 * m_5624_ moveTo(entity, speed), m_7307_ isAlliedTo, m_7654_ getServer, m_6846_ getPlayerList, m_11259_ getPlayer,
 * m_7500_ isCreative, m_5833_ isSpectator, m_20256_ setDeltaMovement, m_20184_ getDeltaMovement, f_19864_ hurtMarked,
 * m_142582_ hasLineOfSight, m_146892_ getEyePosition, m_20154_ getLookAngle, f_19797_ tickCount, m_20148_ getUUID.
 */
final class Kotoamatsukami {
    static final int DURATION = 600;
    static final int SOLO_DURATION = 200;
    static final int CINEMATIC = 56;
    private static final float CRUSH_RAW = 50.0F;
    private static final float SELF_RAW = 8.0F;
    private static final int SELF_EVERY = 20;
    private static final String OWNER_TAG = "ninjatools_koto_owner";
    private static final double EYE_CONTACT = 0.6D;
    private static final double REACH = 20.0D;
    private static final double WALK = 0.3D;
    private static final double SWING_RANGE = 3.2D;
    private static final int SWING_EVERY = 12;
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(0.85F, 0.05F, 0.05F), 1.2F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/koto");

    private static final class Control {
        final UUID caster;
        final ServerPlayer target;
        final long from;
        final long until;
        LivingEntity victim;
        int swings;
        boolean crushed;

        Control(UUID caster, ServerPlayer target, long from, long until) {
            this.caster = caster;
            this.target = target;
            this.from = from;
            this.until = until;
        }
    }

    private static final List<Control> CONTROLS = new ArrayList<>();
    private static final Map<Mob, UUID> ALLIES = new WeakHashMap<>();

    private Kotoamatsukami() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Kotoamatsukami::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Kotoamatsukami::onAttack);
        MinecraftForge.EVENT_BUS.addListener(Kotoamatsukami::onChangeTarget);
        MinecraftForge.EVENT_BUS.addListener(Kotoamatsukami::onJoin);
    }

    static boolean available(ServerPlayer p) {
        return ShisuiMangekyo.wearing(p);
    }

    static boolean eyeContact(ServerPlayer caster, LivingEntity target) {
        if (!target.m_142582_(caster)) {
            return false;
        }
        if (!(target instanceof ServerPlayer)) {
            return true;
        }
        Vec3 toCaster = caster.m_146892_().m_82546_(target.m_146892_()).m_82541_();
        return target.m_20154_().m_82526_(toCaster) >= EYE_CONTACT;
    }

    /** True if it took (the meter is spent). */
    static boolean cast(ServerPlayer caster, LivingEntity target) {
        if (target == null || target instanceof ArmorStand || !(target instanceof Mob || target instanceof ServerPlayer)) {
            caster.m_5661_(Component.m_237113_("Kotoamatsukami: look at someone").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        if (!eyeContact(caster, target)) {
            caster.m_5661_(Component.m_237113_("Kotoamatsukami: they have to look into your eyes").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        ServerLevel level = (ServerLevel) caster.m_9236_();
        String name = target.m_7755_().getString();
        if (target instanceof Mob mob) {
            mob.getPersistentData().m_128359_(OWNER_TAG, caster.m_20149_());
            mob.m_21530_();
            mob.m_6710_(null);
            ALLIES.put(mob, caster.m_20148_());
            title(caster, name + " is on your side now");
            LOG.info("{} took {} for good", caster.m_7755_().getString(), name);
        } else {
            ServerPlayer tp = (ServerPlayer) target;
            CONTROLS.removeIf(c -> c.target == tp);
            long from = level.m_46467_() + CINEMATIC;
            Control probe = new Control(caster.m_20148_(), tp, from, from);
            int length = nearest(probe, caster, tp, level) == null ? SOLO_DURATION : DURATION;
            CONTROLS.add(new Control(caster.m_20148_(), tp, from, from + length));
            title(caster, name + " is yours for " + length / 20 + "s");
            LOG.info("{} controls {} for {} ticks{}", caster.m_7755_().getString(), name, length, length == SOLO_DURATION ? " (alone: turns on itself)" : "");
        }
        NinjaCombat.freeze(target, CINEMATIC, null);
        NinjaNet.koto(caster, target, CINEMATIC);
        NinjaCombat.scSound(caster, "sharingansfx", SoundEvents.f_12317_, 1.0F, 0.9F);
        caster.m_6330_(NinjaSounds.SHARINGAN_REVEAL, net.minecraft.sounds.SoundSource.PLAYERS, 1.2F, 1.0F);
        Vec3 eyes = target.m_146892_();
        level.m_8767_(RED, eyes.f_82479_, eyes.f_82480_, eyes.f_82481_, 30, 0.3D, 0.3D, 0.3D, 0.0D);
        return true;
    }

    private static void title(ServerPlayer p, String sub) {
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(5, 40, 15));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("KOTOAMATSUKAMI").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD)));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_(sub).m_130940_(ChatFormatting.GRAY)));
    }

    /** You, your team, and anything else that's yours. */
    private static boolean friendly(UUID owner, ServerPlayer ownerPlayer, Entity e) {
        if (e == null) {
            return false;
        }
        if (owner.equals(e.m_20148_())) {
            return true;
        }
        if (ownerPlayer != null && (e.m_7307_(ownerPlayer) || ownerPlayer.m_7307_(e))) {
            return true;
        }
        return e instanceof Mob m && owner.equals(ALLIES.get(m));
    }

    private static ServerPlayer player(MinecraftServer server, UUID id) {
        return server == null ? null : server.m_6846_().m_11259_(id);
    }

    private static Control controlOf(Entity e) {
        for (Control c : CONTROLS) {
            if (c.target == e) {
                return c;
            }
        }
        return null;
    }

    // ---- keeping them on your side ------------------------------------------------------------------------

    private static void onAttack(LivingAttackEvent event) {
        Entity attacker = event.getSource().m_7639_();
        LivingEntity victim = event.getEntity();
        if (attacker == null || victim.m_9236_().f_46443_) {
            return;
        }
        UUID owner = attacker instanceof Mob m ? ALLIES.get(m) : null;
        Control c = controlOf(attacker);
        if (c != null) {
            owner = c.caster;
        }
        if (owner != null && friendly(owner, player(victim.m_9236_().m_7654_(), owner), victim)) {
            event.setCanceled(true);
        }
    }

    private static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || event.getNewTarget() == null) {
            return;
        }
        UUID owner = ALLIES.get(mob);
        if (owner != null && friendly(owner, player(mob.m_9236_().m_7654_(), owner), event.getNewTarget())) {
            event.setCanceled(true);
        }
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().f_46443_ && event.getEntity() instanceof Mob mob && mob.getPersistentData().m_128441_(OWNER_TAG)) {
            try {
                ALLIES.put(mob, UUID.fromString(mob.getPersistentData().m_128461_(OWNER_TAG)));
            } catch (IllegalArgumentException ignored) {
                mob.getPersistentData().m_128473_(OWNER_TAG);
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        tickControls(server);
        if (server.m_129921_() % 5 == 0) {
            tickAllies(server);
        }
    }

    private static void tickAllies(MinecraftServer server) {
        for (Map.Entry<Mob, UUID> e : new ArrayList<>(ALLIES.entrySet())) {
            Mob mob = e.getKey();
            if (!mob.m_6084_() || mob.m_213877_()) {
                ALLIES.remove(mob);
                continue;
            }
            ServerPlayer owner = player(server, e.getValue());
            if (owner == null || owner.m_9236_() != mob.m_9236_()) {
                continue;
            }
            LivingEntity t = mob.m_5448_();
            if (t != null && friendly(e.getValue(), owner, t)) {
                mob.m_6710_(null);
                t = null;
            }
            // Whoever hurt you lately, or whoever you hit.
            LivingEntity foe = owner.m_21188_();
            if (foe == null || owner.f_19797_ - owner.m_21213_() > 200) {
                foe = owner.m_21214_();
            }
            if (foe != null && foe != t && foe.m_6084_() && !friendly(e.getValue(), owner, foe) && foe.m_20280_(mob) < 32.0D * 32.0D) {
                mob.m_6710_(foe);
                t = foe;
            }
            double d = mob.m_20280_(owner);
            if (t == null && d > 10.0D * 10.0D) {
                if (d > 40.0D * 40.0D) {
                    mob.m_6021_(owner.m_20185_() + 1.5D, owner.m_20186_(), owner.m_20189_() + 1.5D);
                } else {
                    mob.m_21573_().m_5624_(owner, 1.2D);
                }
            }
        }
    }

    private static void tickControls(MinecraftServer server) {
        for (Control c : new ArrayList<>(CONTROLS)) {
            ServerPlayer p = c.target;
            ServerLevel level = (ServerLevel) p.m_9236_();
            ServerPlayer caster = player(server, c.caster);
            if (p.m_213877_() || !p.m_6084_() || level.m_46467_() >= c.until) {
                CONTROLS.remove(c);
                LOG.info("{} is free again ({} swings)", p.m_7755_().getString(), c.swings);
                if (caster != null) {
                    caster.m_5661_(Component.m_237113_("Kotoamatsukami: " + p.m_7755_().getString() + " is free").m_130940_(ChatFormatting.GRAY), true);
                }
                continue;
            }
            long now = level.m_46467_();
            if (now < c.from) {
                continue;
            }
            if (!c.crushed) {
                c.crushed = true;
                if (caster != null) {
                    p.f_19802_ = 0;
                    p.m_6469_(net.narutomod.item.ItemJutsu.causeJutsuDamage(caster, caster), PvpMelee.jutsuShare(p, CRUSH_RAW));
                    NinjaNet.shake(p, 1.2F);
                }
            }
            int age = (int) (now - c.from);
            if (c.victim == null || !c.victim.m_6084_() || c.victim.m_9236_() != level || age % 10 == 0) {
                LivingEntity next = nearest(c, caster, p, level);
                if (next != c.victim) {
                    LOG.info("{} turns on {}", p.m_7755_().getString(), next == null ? "nobody" : next.m_7755_().getString());
                }
                c.victim = next;
            }
            if (c.victim == null) {
                turnOnItself(c, caster, p, level, age);
                continue;
            }
            Vec3 at = c.victim.m_146892_();
            if (age % 2 == 0) {
                p.f_8906_.m_9829_(new ClientboundPlayerLookAtPacket(EntityAnchorArgument.Anchor.EYES, at.f_82479_, at.f_82480_, at.f_82481_));
            }
            Vec3 to = c.victim.m_20182_().m_82546_(p.m_20182_());
            double dist = Math.sqrt(to.f_82479_ * to.f_82479_ + to.f_82481_ * to.f_82481_);
            if (dist > SWING_RANGE - 0.6D) {
                Vec3 v = p.m_20184_();
                p.m_20256_(new Vec3(to.f_82479_ / dist * WALK, v.f_82480_, to.f_82481_ / dist * WALK));
                p.f_19864_ = true;
            }
            if (age % SWING_EVERY == 0 && p.m_20280_(c.victim) < SWING_RANGE * SWING_RANGE) {
                p.m_6674_(InteractionHand.MAIN_HAND);
                p.m_5706_(c.victim);
                c.swings++;
            }
        }
    }

    /** Nobody else to turn on: their body walks away from you, looks away, and strikes itself. */
    private static void turnOnItself(Control c, ServerPlayer caster, ServerPlayer p, ServerLevel level, int age) {
        Vec3 away = caster == null || caster.m_9236_() != level ? p.m_20154_() : p.m_20182_().m_82546_(caster.m_20182_());
        away = new Vec3(away.f_82479_, 0.0D, away.f_82481_);
        if (away.m_82556_() < 1.0E-4D) {
            away = new Vec3(1.0D, 0.0D, 0.0D);
        }
        away = away.m_82541_();
        if (age % 2 == 0) {
            // Head down, looking off away from you: at the ground a few blocks ahead.
            Vec3 at = p.m_20182_().m_82549_(away.m_82490_(3.0D));
            p.f_8906_.m_9829_(new ClientboundPlayerLookAtPacket(EntityAnchorArgument.Anchor.EYES, at.f_82479_, at.f_82480_, at.f_82481_));
        }
        Vec3 v = p.m_20184_();
        p.m_20256_(new Vec3(away.f_82479_ * WALK * 0.6D, v.f_82480_, away.f_82481_ * WALK * 0.6D));
        p.f_19864_ = true;
        if (age % SELF_EVERY == SELF_EVERY / 2 && caster != null) {
            p.m_6674_(InteractionHand.MAIN_HAND);
            p.f_19802_ = 0;
            p.m_6469_(net.narutomod.item.ItemJutsu.causeJutsuDamage(caster, caster), PvpMelee.jutsuShare(p, SELF_RAW));
            Vec3 e = p.m_146892_();
            level.m_8767_(RED, e.f_82479_, e.f_82480_ - 0.5D, e.f_82481_, 10, 0.25D, 0.3D, 0.25D, 0.0D);
            c.swings++;
        }
    }

    private static LivingEntity nearest(Control c, ServerPlayer caster, ServerPlayer p, ServerLevel level) {
        LivingEntity best = null;
        double bestD = REACH * REACH;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, p.m_20191_().m_82400_(REACH))) {
            if (e == p || !e.m_6084_() || e instanceof ArmorStand || friendly(c.caster, caster, e)
                    || e instanceof ServerPlayer sp && (sp.m_5833_() || sp.m_7500_())) {
                continue;
            }
            double d = e.m_20280_(p);
            if (d < bestD && p.m_142582_(e)) {
                best = e;
                bestD = d;
            }
        }
        return best;
    }
}
