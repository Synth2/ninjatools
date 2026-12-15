package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.Chakra;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Karma (Boruto's or Kawaki's), a mode rather than an item, after the Kabuto Addon's Karma Seal (absorb jutsus, fire
 * them back) and the BorutoMod Addon's Stage 2 (stat boosts, the marks over the body):
 * - Switched on from the Modes menu (either Karma) or the Karma key (the last one you used): Stage 1, the seal on the
 *   hand. Jutsus that hit you from the front are absorbed: no damage, the jutsu itself is gone if it was a thrown
 *   thing, and its damage is stored on you (up to MAX_STORE).
 * - Karma key again: Stage 2 (the marks up the arm and the face), again: Stage 3 (the horn, the eye, flight). HEALTH,
 *   ATTACK, SPEED and DRAIN by stage. Sneak + Karma key: released (user 2026-11-12: the old off/1/2/off cycle was
 *   clunky).
 * - The takeover (user 2026-11-12: Stage 3 by the key AND at low health): below TAKEOVER_HEALTH with Karma on, once a
 *   life, Momoshiki (Boruto's) or Isshiki (Kawaki's) takes the body for TAKEOVER_TICKS: Stage 3, healed to
 *   TAKEOVER_HEAL, no drain, jutsus absorbed from EVERY side (only then), it can't be released; after it your chakra
 *   is gone, you're slowed and weak, and Karma is sealed for LOCK_TICKS.
 * - Sneak + Barrage, any stage: Karma Discharge, a beam from your palm ending in a blast whose damage and size
 *   come from what you'd stored; the store empties. Player targets take it scaled like any ShinobiCraft jutsu
 *   (PvpMelee.jutsuShare).
 * - It ends below MIN_CHAKRA.
 * Looks: tools/karma_marks.py (textures karma_{boruto,kawaki}_{1,2,3}.png + the horn), drawn by BorutoClient.
 * The game log gets a "[ninjatools/karma]" line for each absorb, discharge and stage change.
 *
 * SRG names: m_7270_ getSourcePosition, m_7640_ getDirectEntity, m_7639_ getEntity, m_146870_ discard, m_21205_
 * getMainHandItem, m_21206_ getOffhandItem, m_150109_ getInventory, m_6643_ getContainerSize, m_8020_ getItem,
 * m_41784_ getOrCreateTag, m_128350_ putFloat, m_128457_ getFloat, m_21051_ getAttribute, m_22111_ getModifier,
 * m_22118_ addTransientModifier, m_22120_ removeModifier, m_21153_ setHealth, f_22276_ MAX_HEALTH, f_22281_
 * ATTACK_DAMAGE, f_22279_ MOVEMENT_SPEED, m_8767_ sendParticles, f_123745_ SOUL_FIRE_FLAME, f_175830_ ELECTRIC_SPARK,
 * f_123812_ EXPLOSION_EMITTER, f_123810_ END_ROD, f_11739_ BEACON_POWER_SELECT, f_11913_ GENERIC_EXPLODE, f_215771_
 * WARDEN_SONIC_BOOM, m_8055_ getBlockState, m_60795_ isAir, m_45976_ getEntitiesOfClass, m_7307_ isAlliedTo.
 */
final class Karma {
    private static final String STORED = "KarmaAbsorbed";
    private static final String LAST_KAWAKI = "KarmaLastKawaki";
    private static final float MAX_STORE = 600.0F;
    private static final float MIN_DISCHARGE = 10.0F;
    private static final double FRONT = 0.2D;
    private static final double RANGE = 40.0D;
    /** By stage (index = stage): extra max health, attack, speed share, chakra share drained a tick. */
    private static final double[] HEALTH = {0.0D, 0.0D, 80.0D, 120.0D};
    private static final double[] ATTACK = {0.0D, 0.0D, 6.0D, 9.0D};
    private static final double[] SPEED = {0.0D, 0.0D, 0.2D, 0.3D};
    private static final double[] DRAIN = {0.0D, 0.00025D, 0.001D, 0.0015D};
    /** The takeover: below this share of max health with Karma on, once a life, for TAKEOVER_TICKS; then sealed. */
    private static final double TAKEOVER_HEALTH = 0.25D;
    private static final int TAKEOVER_TICKS = 600;
    private static final double TAKEOVER_HEAL = 0.5D;
    private static final int LOCK_TICKS = 1200;
    private static final double MIN_CHAKRA = 0.05D;
    private static final double START_CHAKRA = 0.2D;
    private static final UUID HEALTH_ID = UUID.fromString("3f1c9d2a-6b7e-4a51-9c0d-8e2f4a6b1c71");
    private static final UUID ATTACK_ID = UUID.fromString("3f1c9d2a-6b7e-4a51-9c0d-8e2f4a6b1c72");
    private static final UUID SPEED_ID = UUID.fromString("3f1c9d2a-6b7e-4a51-9c0d-8e2f4a6b1c73");
    private static final Logger LOG = LogManager.getLogger("ninjatools/karma");

    /** Players with Karma on, and whose it is (true = Kawaki's). */
    private static final Map<ServerPlayer, Boolean> ACTIVE = new WeakHashMap<>();
    /** Their stage, 1 to 3. */
    private static final Map<ServerPlayer, Integer> STAGE = new WeakHashMap<>();
    /** Taken over (Momoshiki / Isshiki), and the server tick it ends. */
    private static final Map<ServerPlayer, Long> TAKEOVER = new WeakHashMap<>();
    /** Already taken over once this life (a respawn is a new ServerPlayer). */
    private static final Set<ServerPlayer> TAKEN = Collections.newSetFromMap(new WeakHashMap<>());
    /** Karma sealed until this server tick, after a takeover. */
    private static final Map<UUID, Long> LOCKED = new java.util.HashMap<>();
    /** Last absorb effect per player, so a jutsu hitting every tick doesn't spam. */
    private static final Map<ServerPlayer, Long> LAST_FX = new WeakHashMap<>();

    private Karma() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, Karma::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(Karma::onPlayerTick);
    }

    private static float stored(Player p) {
        return p.getPersistentData().m_128457_(STORED);
    }

    // ---- absorbing -------------------------------------------------------------------------------------------

    private static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAmount() <= 0.0F) {
            return;
        }
        if (!ACTIVE.containsKey(p)) {
            return;
        }
        DamageSource src = event.getSource();
        Entity direct = src.m_7640_();
        Entity owner = src.m_7639_();
        if (owner == p || !jutsu(src, direct, owner)) {
            return;
        }
        // Only whoever took you over absorbs from every side without looking.
        boolean all = TAKEOVER.containsKey(p);
        if (!all && !front(p, src, direct)) {
            return;
        }
        event.setCanceled(true);
        float before = stored(p);
        float now = Math.min(MAX_STORE, before + event.getAmount());
        p.getPersistentData().m_128350_(STORED, now);
        if (direct != null && direct != owner && !(direct instanceof LivingEntity)) {
            // A thrown jutsu is swallowed whole.
            direct.m_146870_();
        }
        long t = p.m_9236_().m_46467_();
        Long last = LAST_FX.get(p);
        if (last == null || t - last >= 5L) {
            LAST_FX.put(p, t);
            ServerLevel level = (ServerLevel) p.m_9236_();
            Vec3 palm = p.m_146892_().m_82549_(p.m_20154_().m_82490_(0.7D)).m_82520_(0.0D, -0.4D, 0.0D);
            level.m_8767_(ParticleTypes.f_123745_, palm.f_82479_, palm.f_82480_, palm.f_82481_, 16, 0.4D, 0.4D, 0.4D, 0.05D);
            level.m_8767_(ParticleTypes.f_175830_, palm.f_82479_, palm.f_82480_, palm.f_82481_, 10, 0.3D, 0.3D, 0.3D, 0.2D);
            NinjaCombat.sound(p, SoundEvents.f_11739_, 0.8F, 1.6F);
            p.m_5661_(Component.m_237113_("KARMA absorbed " + Math.round(event.getAmount()) + "  (" + Math.round(now) + " stored)")
                    .m_130940_(ChatFormatting.AQUA), true);
            LOG.info("{} absorbed {} from {} (stored {})", p.m_7755_().getString(), String.format("%.1f", event.getAmount()),
                    direct != null ? direct.m_7755_().getString() : src.m_19385_(), String.format("%.1f", now));
        }
    }

    /** A jutsu: ShinobiCraft's jutsu damage, or anything thrown by a ShinobiCraft jutsu (not a punch). */
    private static boolean jutsu(DamageSource src, Entity direct, Entity owner) {
        if (ItemJutsu.isDamageSourceJutsu(src)) {
            return true;
        }
        if (direct == null || direct == owner || direct instanceof Player) {
            return false;
        }
        var key = ForgeRegistries.ENTITY_TYPES.getKey(direct.m_6095_());
        return key != null && key.m_135827_().equals("narutomod");
    }

    private static boolean front(Player p, DamageSource src, Entity direct) {
        Vec3 from = src.m_7270_();
        if (from == null && direct != null) {
            from = direct.m_20182_();
        }
        if (from == null) {
            return false;
        }
        Vec3 to = from.m_82546_(p.m_146892_());
        if (to.m_82556_() < 1.0E-4D) {
            return true;
        }
        return to.m_82541_().m_82526_(p.m_20154_()) > FRONT;
    }

    // ---- Karma Discharge -------------------------------------------------------------------------------------

    /** Sneak + Barrage with Karma on (NinjaCombat): true if that was a Karma Discharge (or would have been). */
    static boolean discharge(ServerPlayer p) {
        if (!ACTIVE.containsKey(p)) {
            return false;
        }
        float stored = stored(p);
        if (stored < MIN_DISCHARGE) {
            p.m_5661_(Component.m_237113_("Karma: nothing absorbed yet").m_130940_(ChatFormatting.GRAY), true);
            return true;
        }
        float power = stored;
        p.getPersistentData().m_128350_(STORED, 0.0F);
        ServerLevel level = (ServerLevel) p.m_9236_();
        NinjaCombat.animate(p, "ninjatools:palm_strike_right", 1.0F);
        NinjaCombat.sound(p, SoundEvents.f_215771_, 1.0F, 1.3F);
        Vec3 eye = p.m_146892_();
        Vec3 look = p.m_20154_();
        Vec3 end = eye.m_82549_(look.m_82490_(RANGE));
        // The beam: to the first thing in the way.
        for (double d = 1.0D; d <= RANGE; d += 0.5D) {
            Vec3 at = eye.m_82549_(look.m_82490_(d));
            boolean stop = !level.m_8055_(BlockPos.m_274446_(at)).m_60795_();
            for (LivingEntity e : level.m_45976_(LivingEntity.class, new AABB(at, at).m_82400_(0.8D))) {
                if (e != p && e.m_6084_() && !e.m_7307_(p)) {
                    stop = true;
                    break;
                }
            }
            if (d % 1.0D == 0.0D) {
                level.m_8767_(ParticleTypes.f_123745_, at.f_82479_, at.f_82480_, at.f_82481_, 3, 0.15D, 0.15D, 0.15D, 0.01D);
                level.m_8767_(ParticleTypes.f_123810_, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.05D, 0.05D, 0.05D, 0.0D);
            }
            if (stop) {
                end = at;
                break;
            }
        }
        double radius = Math.min(7.0D, 2.0D + stored / 120.0D);
        level.m_8767_(ParticleTypes.f_123812_, end.f_82479_, end.f_82480_, end.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123745_, end.f_82479_, end.f_82480_, end.f_82481_, 60, radius * 0.4D, radius * 0.4D,
                radius * 0.4D, 0.15D);
        level.m_8767_(ParticleTypes.f_175830_, end.f_82479_, end.f_82480_, end.f_82481_, 40, radius * 0.3D, radius * 0.3D,
                radius * 0.3D, 0.5D);
        level.m_6263_(null, end.f_82479_, end.f_82480_, end.f_82481_, SoundEvents.f_11913_,
                net.minecraft.sounds.SoundSource.PLAYERS, 2.0F, 0.8F);
        NinjaNet.shake(p, 0.8F);
        int hit = 0;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new AABB(end, end).m_82400_(radius))) {
            if (e == p || !e.m_6084_() || e.m_7307_(p)) {
                continue;
            }
            double dist = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D).m_82554_(end);
            if (dist > radius + e.m_20205_() * 0.5D) {
                continue;
            }
            float falloff = (float) (1.0D - 0.5D * Math.min(1.0D, dist / radius));
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamage(p, p), PvpMelee.jutsuShare(e, power * falloff));
            Vec3 away = e.m_20182_().m_82546_(end);
            away = away.m_82556_() < 1.0E-4D ? look : away.m_82541_();
            e.m_20256_(e.m_20184_().m_82549_(away.m_82490_(1.2D)).m_82520_(0.0D, 0.4D, 0.0D));
            e.f_19864_ = true;
            hit++;
        }
        LOG.info("{} Karma Discharge: stored {}, radius {}, {} hit", p.m_7755_().getString(),
                String.format("%.1f", stored), String.format("%.1f", radius), hit);
        return true;
    }

    // ---- the mode ----------------------------------------------------------------------------------------------

    static boolean active(ServerPlayer p, boolean kawaki) {
        Boolean now = ACTIVE.get(p);
        return now != null && now == kawaki;
    }

    static int stage(ServerPlayer p) {
        return ACTIVE.containsKey(p) ? STAGE.getOrDefault(p, 1) : 0;
    }

    private static boolean enoughChakra(ServerPlayer p) {
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        return chakra.getAmount() >= chakra.getMax() * START_CHAKRA;
    }

    private static long now(ServerPlayer p) {
        return p.m_20194_().m_129921_();
    }

    private static boolean locked(ServerPlayer p) {
        Long until = LOCKED.get(p.m_20148_());
        if (until == null) {
            return false;
        }
        if (now(p) >= until) {
            LOCKED.remove(p.m_20148_());
            return false;
        }
        p.m_5661_(Component.m_237113_("Karma is sealed for " + (until - now(p) + 19L) / 20L + "s").m_130940_(ChatFormatting.RED), true);
        return true;
    }

    /** Modes menu: can this Karma be switched on? */
    static boolean ready(ServerPlayer p) {
        return enoughChakra(p);
    }

    /** The Karma key: on (Stage 1), then a stage up each press (2, 3); with sneak, Karma released. */
    static void key(ServerPlayer p) {
        Boolean kawaki = ACTIVE.get(p);
        if (TAKEOVER.containsKey(p)) {
            p.m_5661_(Component.m_237113_(who(kawaki) + " is in control").m_130940_(ChatFormatting.RED), true);
        } else if (p.m_6144_()) {
            if (kawaki != null) {
                end(p, "Karma released");
            }
        } else if (kawaki == null) {
            start(p, p.getPersistentData().m_128471_(LAST_KAWAKI));
        } else if (stage(p) < 3) {
            stageUp(p, kawaki, stage(p) + 1);
        } else {
            p.m_5661_(Component.m_237113_("Karma Stage 3 - sneak + the key releases it").m_130940_(ChatFormatting.GRAY), true);
        }
    }

    /** Modes menu: that Karma on or off (switching straight from the other one is fine). */
    static void toggle(ServerPlayer p, boolean kawaki) {
        if (TAKEOVER.containsKey(p)) {
            return;
        }
        if (active(p, kawaki)) {
            end(p, "Karma released");
        } else {
            start(p, kawaki);
        }
    }

    private static String who(Boolean kawaki) {
        return Boolean.TRUE.equals(kawaki) ? "Isshiki" : "Momoshiki";
    }

    private static void start(ServerPlayer p, boolean kawaki) {
        if (locked(p)) {
            return;
        }
        if (!enoughChakra(p)) {
            p.m_5661_(Component.m_237113_("Not enough chakra for Karma").m_130940_(ChatFormatting.RED), true);
            return;
        }
        ACTIVE.put(p, kawaki);
        STAGE.putIfAbsent(p, 1);
        p.getPersistentData().m_128379_(LAST_KAWAKI, kawaki);
        NinjaNet.karma(p, 60, kawaki, stage(p));
        NinjaCombat.sound(p, SoundEvents.f_11739_, 0.8F, 1.0F);
        p.m_5661_(Component.m_237113_("KARMA").m_130944_(kawaki ? ChatFormatting.RED : ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        LOG.info("{} Karma on ({})", p.m_7755_().getString(), kawaki ? "Kawaki" : "Boruto");
    }

    private static void stageUp(ServerPlayer p, boolean kawaki, int stage) {
        if (!enoughChakra(p)) {
            p.m_5661_(Component.m_237113_("Not enough chakra for Stage " + stage).m_130940_(ChatFormatting.RED), true);
            return;
        }
        setStage(p, kawaki, stage);
        NinjaCombat.sound(p, SoundEvents.f_215771_, 0.7F, stage == 3 ? 0.45F : 0.6F);
        NinjaNet.shake(p, stage == 3 ? 0.9F : 0.6F);
        p.m_5661_(Component.m_237113_("KARMA STAGE " + stage).m_130944_(kawaki ? ChatFormatting.RED : ChatFormatting.AQUA, ChatFormatting.BOLD), true);
        LOG.info("{} Karma Stage {} on ({})", p.m_7755_().getString(), stage, kawaki ? "Kawaki" : "Boruto");
    }

    private static void setStage(ServerPlayer p, boolean kawaki, int stage) {
        STAGE.put(p, stage);
        clearModifiers(p);
        if (HEALTH[stage] > 0.0D) {
            modifier(p, Attributes.f_22276_, HEALTH_ID, "Karma health", HEALTH[stage], AttributeModifier.Operation.ADDITION);
            modifier(p, Attributes.f_22281_, ATTACK_ID, "Karma attack", ATTACK[stage], AttributeModifier.Operation.ADDITION);
            modifier(p, Attributes.f_22279_, SPEED_ID, "Karma speed", SPEED[stage], AttributeModifier.Operation.MULTIPLY_TOTAL);
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(ParticleTypes.f_123745_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 16, 0.4D, 0.8D, 0.4D, 0.04D);
        NinjaNet.karma(p, 60, kawaki, stage);
    }

    /** Below TAKEOVER_HEALTH with Karma on: whoever is in the seal takes the body, once a life. */
    private static void takeover(ServerPlayer p, boolean kawaki) {
        TAKEN.add(p);
        TAKEOVER.put(p, now(p) + TAKEOVER_TICKS);
        setStage(p, kawaki, 3);
        p.m_21153_(Math.max(p.m_21223_(), (float) (p.m_21233_() * TAKEOVER_HEAL)));
        p.f_8906_.m_9829_(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(5, 50, 15));
        p.f_8906_.m_9829_(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.m_237113_(who(kawaki).toUpperCase())
                .m_130944_(kawaki ? ChatFormatting.DARK_RED : ChatFormatting.AQUA, ChatFormatting.BOLD)));
        p.f_8906_.m_9829_(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(Component.m_237113_(
                "has taken over for " + TAKEOVER_TICKS / 20 + "s: flight, every jutsu absorbed").m_130940_(ChatFormatting.GRAY)));
        NinjaCombat.sound(p, SoundEvents.f_215771_, 1.0F, 0.4F);
        NinjaNet.shake(p, 1.4F);
        LOG.info("{} taken over by {} at {} health", p.m_7755_().getString(), who(kawaki), String.format("%.1f", p.m_21223_()));
    }

    private static void clearModifiers(ServerPlayer p) {
        for (Object[] m : new Object[][] {{Attributes.f_22276_, HEALTH_ID}, {Attributes.f_22281_, ATTACK_ID}, {Attributes.f_22279_, SPEED_ID}}) {
            AttributeInstance inst = p.m_21051_((Attribute) m[0]);
            if (inst != null && inst.m_22111_((UUID) m[1]) != null) {
                inst.m_22120_((UUID) m[1]);
            }
        }
    }

    private static void end(ServerPlayer p, String why) {
        ACTIVE.remove(p);
        STAGE.remove(p);
        TAKEOVER.remove(p);
        clearModifiers(p);
        if (p.m_21223_() > p.m_21233_()) {
            p.m_21153_(p.m_21233_());
        }
        NinjaNet.karma(p, 0, false, 0);
        p.m_5661_(Component.m_237113_(why).m_130940_(ChatFormatting.GRAY), true);
        LOG.info("{} Karma off: {}", p.m_7755_().getString(), why);
    }

    private static void modifier(ServerPlayer p, Attribute attr, UUID id, String name, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.m_21051_(attr);
        if (inst != null && inst.m_22111_(id) == null) {
            inst.m_22118_(new AttributeModifier(id, name, amount, op));
        }
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer p)) {
            return;
        }
        Boolean kawaki = ACTIVE.get(p);
        if (kawaki == null) {
            return;
        }
        if (!p.m_6084_()) {
            ACTIVE.remove(p);
            STAGE.remove(p);
            TAKEOVER.remove(p);
            NinjaNet.karma(p, 0, false, 0);
            return;
        }
        int stage = stage(p);
        Long taken = TAKEOVER.get(p);
        if (taken != null) {
            long left = taken - now(p);
            if (left <= 0L) {
                // They let go: nothing left in you, and the seal stays shut for a while.
                Chakra.PathwayPlayer chakra = Chakra.pathway(p);
                chakra.consume(Math.max(0.0D, chakra.getAmount() - chakra.getMax() * MIN_CHAKRA));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 200, 1));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19613_, 200, 1));
                LOCKED.put(p.m_20148_(), now(p) + LOCK_TICKS);
                end(p, who(kawaki) + " lets go - Karma is sealed for " + LOCK_TICKS / 20 + "s");
                return;
            }
            if (left % 20L == 0L) {
                p.m_5661_(Component.m_237113_(who(kawaki) + " " + left / 20L + "s").m_130940_(ChatFormatting.RED), true);
            }
        } else {
            Chakra.PathwayPlayer chakra = Chakra.pathway(p);
            chakra.consume(chakra.getMax() * DRAIN[stage]);
            if (chakra.getAmount() < chakra.getMax() * MIN_CHAKRA) {
                end(p, "Karma ended: out of chakra");
                return;
            }
            if (!TAKEN.contains(p) && p.m_21223_() < p.m_21233_() * TAKEOVER_HEALTH && !KO.downed(p)) {
                takeover(p, kawaki);
                stage = 3;
            }
        }
        // (Stage 3 float / flight removed 2026-11-12 at the user's request: Stage 3 = stats, horn, eye.)
        if (p.f_19797_ % 20 == 0) {
            NinjaNet.karma(p, 60, kawaki, stage);
        }
    }
}
