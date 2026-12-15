package net.homer.ninjatools;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.taijutsu.TaijutsuCombat;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Set;

/**
 * Kenjutsu: with a sword in hand the combo swings ShinobiCraft's own sword_slice and sword_chop. With the Taijutsu item
 * ShinobiCraft already plays that chain on every click, so only without it does the combo play them here. Each swing
 * cuts everyone in an ARC in front of you, not just who you clicked: SWEEP of the hit for the others. The 4th swing is
 * a cleave that throws everyone it cut back. Swords: any SwordItem (ShinobiCraft's katanas, chokuto, Zabuza's
 * Kubikiribocho...) and ShinobiCraft's swords that aren't SwordItems (SWORDS); not kunai, claws, staffs or spears,
 * which keep their own moves. The damage itself goes through NinjaCombat's combo and PvpMelee like a punch.
 * The game log gets a "[ninjatools/kenjutsu]" line per swing.
 *
 * SRG names: m_21205_ getMainHandItem, m_41720_ getItem, m_135827_ getNamespace, m_135815_ getPath, m_45976_
 * getEntitiesOfClass, m_20191_ getBoundingBox, m_82400_ inflate, m_7307_ isAlliedTo, m_6084_ isAlive, f_19802_
 * invulnerableTime, m_6469_ hurt, m_269291_ damageSources, m_269075_ playerAttack, m_21133_ getAttributeValue,
 * f_22281_ ATTACK_DAMAGE, m_20256_ setDeltaMovement, m_20184_ getDeltaMovement, f_19864_ hurtMarked, m_8767_
 * sendParticles, f_123766_ SWEEP_ATTACK, f_123797_ CRIT, m_146892_ getEyePosition, m_20154_ getLookAngle.
 */
final class Kenjutsu {
    private static final Set<String> SWORDS = Set.of("kusanagi_sword", "samehada", "hiramekarei_sword", "nuibari_sword",
            "kiba_blades", "kagutsuchiswordranged");
    private static final double REACH = 4.5D; // 3.5 + EXTRA_REACH
    /** Cosine of half the arc: about 70 degrees each side. */
    private static final double ARC = 0.35D;
    private static final float SWEEP = 0.6F;
    private static final float[] STEP = {1.0F, 1.15F, 1.3F, 1.8F};
    private static final double CLEAVE_PUSH = 1.1D;
    private static final String[] COMBO_CLIPS = {"kenjutsu_bc_1", "kenjutsu_bc_2", "kenjutsu_bc_3",
            "kenjutsu_bc_4"};
    static final SoundEvent[] SWING = new SoundEvent[4];
    /** More slash sounds (res/assets/ninjatools/sounds/slash, BleachCraft's): greatsword swings, heavy slashes,
     * sakanade cuts, a cutting impact, the dash cut. Sword hits use these, never the punch sounds. */
    static final SoundEvent GREATSWORD = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "greatsword_slash"));
    static final SoundEvent SLASH_HEAVY = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "slash_heavy"));
    static final SoundEvent SAKANADE = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "sakanade_slash"));
    static final SoundEvent STRIKE_CUT = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "strike_cut"));
    static final SoundEvent SLASH_SPIN = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "slash_spin"));
    static final SoundEvent SLASH_DASH = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "slash_dash"));
    static final SoundEvent SLASH_HIT = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "slash_hit"));
    static final Logger LOG = LogManager.getLogger("ninjatools/kenjutsu");

    static {
        for (int i = 0; i < 4; i++) {
            SWING[i] = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "katana_" + (i + 1)));
        }
    }

    private Kenjutsu() {
    }

    /** Cancels the held sword's own attack speed (Kenjutsu.tick), then SLOW sets the sword's rhythm. */
    private static final java.util.UUID FIST_SPEED = java.util.UUID.fromString("7d3f0c52-4b1e-4c8e-9a51-2f6b8d1e0a11");
    private static final java.util.UUID SLOW_ID = java.util.UUID.fromString("7d3f0c52-4b1e-4c8e-9a51-2f6b8d1e0a12");
    private static final java.util.UUID REACH_ID = java.util.UUID.fromString("7d3f0c52-4b1e-4c8e-9a51-2f6b8d1e0a13");
    /** The sword recharges this many times slower than your fists: 4.2 ticks -> 9 (user: fist speed "wayyy too fast"). */
    private static final double RHYTHM = 9.0D / 4.2D;
    /** A sword reaches this much further than a fist. */
    static final double EXTRA_REACH = 1.0D;
    /** Swings 1-3 push whoever they cut back this much (blocks/tick), so the fight stays at sword range. */
    static final double PUSH = 0.32D;

    /**
     * Every server tick: with a sword in hand, its own vanilla cooldown (a katana's 16.7 ticks, which with the anti-mash
     * rule whiffed nearly every click) is cancelled and replaced by RHYTHM x your fist recharge, and your reach grows by
     * EXTRA_REACH. Swapping off the sword removes all of it.
     * m_21051_ getAttribute, m_22111_ getModifier, m_22120_ removeModifier, m_22118_ addTransientModifier,
     * m_22218_ getAmount, m_22217_ getOperation, f_22283_ ATTACK_SPEED, m_41638_ getAttributeModifiers(slot).
     */
    static void tick(ServerPlayer player, boolean enabled) {
        net.minecraft.world.entity.ai.attributes.AttributeInstance speed = player.m_21051_(Attributes.f_22283_);
        if (speed == null) {
            return;
        }
        boolean on = enabled && holding(player);
        double cancel = 0.0D;
        if (on) {
            for (net.minecraft.world.entity.ai.attributes.AttributeModifier m : player.m_21205_()
                    .m_41638_(net.minecraft.world.entity.EquipmentSlot.MAINHAND).get(Attributes.f_22283_)) {
                if (m.m_22217_() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION) {
                    cancel -= m.m_22218_();
                }
            }
        }
        boolean was = speed.m_22111_(SLOW_ID) != null;
        net.minecraft.world.entity.ai.attributes.AttributeModifier have = speed.m_22111_(FIST_SPEED);
        double had = have == null ? 0.0D : have.m_22218_();
        if (Math.abs(had - cancel) > 1.0E-6D) {
            if (have != null) {
                speed.m_22120_(FIST_SPEED);
            }
            if (cancel != 0.0D) {
                speed.m_22118_(new net.minecraft.world.entity.ai.attributes.AttributeModifier(FIST_SPEED,
                        "ninjatools kenjutsu cancel item speed", cancel,
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION));
            }
        }
        Kits.setModifier(player, Attributes.f_22283_, SLOW_ID, "ninjatools kenjutsu rhythm", 1.0D / RHYTHM - 1.0D,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL, on);
        Kits.setModifier(player, net.minecraftforge.common.ForgeMod.ENTITY_REACH.get(), REACH_ID, "ninjatools kenjutsu reach",
                EXTRA_REACH, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION, on);
        if (on != was) {
            LOG.info("{} sword {}: recharge {}t (cancelled {} item attack speed), reach {}", player.m_7755_().getString(),
                    on ? "out" : "away", String.format("%.1f", player.m_36333_()), String.format("%.2f", cancel),
                    String.format("%.1f", player.getEntityReach()));
        }
    }

    /** After a ground combo swing (1-3) the one you clicked slides back a little instead of being held in place. */
    static Vec3 pushBack(Vec3 dir) {
        return new Vec3(dir.f_82479_ * PUSH, 0.0D, dir.f_82481_ * PUSH);
    }

    /** A sword (not a kunai, claw, staff or spear) in the main hand. */
    static boolean holding(Player player) {
        Item item = player.m_21205_().m_41720_();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        String path = id == null ? "" : id.m_135815_();
        if (path.contains("kunai") || path.contains("claw") || path.contains("staff") || path.contains("spear")) {
            return false;
        }
        return item instanceof SwordItem || id != null && id.m_135827_().equals("narutomod") && SWORDS.contains(path);
    }

    /** Attack speed (item modifier) at or below which a sword is heavy: Kubikiribocho and Samehada (-3.4). */
    private static final double HEAVY_SPEED = -3.39D;

    /**
     * A heavy sword (a greatsword): judged by the sword's own attack speed, as slow as Kubikiribocho or Samehada,
     * so other mods' greatswords count too. Heavy swords get the big cleave on the barrage key instead of the flurry.
     */
    static boolean heavy(Player player) {
        double add = 0.0D;
        for (net.minecraft.world.entity.ai.attributes.AttributeModifier m : player.m_21205_()
                .m_41638_(net.minecraft.world.entity.EquipmentSlot.MAINHAND).get(Attributes.f_22283_)) {
            if (m.m_22217_() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION) {
                add += m.m_22218_();
            }
        }
        return add <= HEAVY_SPEED;
    }

    /** A ShinobiCraft sword that isn't a SwordItem (so NinjaCombat counts it as a blade too). */
    static boolean shinobiCraftSword(Player player) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(player.m_21205_().m_41720_());
        return id != null && id.m_135827_().equals("narutomod") && SWORDS.contains(id.m_135815_());
    }

    /** Combo swing number step (1-4) that hit main: the animation, the sound, and the cut through the arc. */
    static void swing(ServerPlayer player, int step, LivingEntity main) {
        int i = Math.max(1, Math.min(4, step)) - 1;
        // BleachCraft katana_1-4, wind-up trimmed (tools/bleach_to_sc.py; user picked them 2026-11-14). Played
        // with or without the Taijutsu item: ShinobiCraft sees this clip playing and skips its own slice/chop.
        NinjaCombat.animate(player, "ninjatools:" + COMBO_CLIPS[i], 1.0F);
        NinjaCombat.sound(player, heavy(player) ? GREATSWORD : SWING[i], 1.0F, 0.95F + player.m_217043_().m_188501_() * 0.1F);
        NinjaCombat.sound(main, SLASH_HIT, i == 3 ? 1.0F : 0.8F, 1.0F);
        NinjaCombat.sound(main, STRIKE_CUT, i == 3 ? 0.9F : 0.6F, 1.0F);
        ServerLevel level = (ServerLevel) player.m_9236_();
        Vec3 eye = player.m_146892_();
        Vec3 look = player.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        // No sweep crescents (user 2026-11-14: "that crescent visual effect kinda sucks"): ShinobiCraft's own blade trail
        // on the kenjutsu_ clips shows the swing; vanilla's sweep crescent is dropped on the client (sweepFilter).
        float damage = Math.max(1.0F, (float) player.m_21133_(Attributes.f_22281_)) * STEP[i] * SWEEP;
        int cut = 0;
        for (LivingEntity e : level.m_45976_(LivingEntity.class, player.m_20191_().m_82400_(REACH))) {
            if (e == player || !e.m_6084_() || e.m_7307_(player)) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82546_(player.m_20182_());
            Vec3 toFlat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            double dist = toFlat.m_82553_();
            if (dist > REACH + e.m_20205_() * 0.5D || Math.abs(to.f_82480_) > 2.5D
                    || dist > 0.5D && toFlat.m_82541_().m_82526_(flat) < ARC) {
                continue;
            }
            if (e != main) {
                e.f_19802_ = 0;
                e.m_6469_(player.m_269291_().m_269075_(player), damage);
                cut++;
            }
            level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.6D, e.m_20189_(), 6,
                    0.2D, 0.3D, 0.2D, 0.3D);
            Vec3 push = dist > 0.1D ? toFlat.m_82541_() : flat;
            if (i == 3) {
                e.m_20256_(e.m_20184_().m_82520_(push.f_82479_ * CLEAVE_PUSH, 0.35D, push.f_82481_ * CLEAVE_PUSH));
                e.f_19864_ = true;
            } else if (e != main && e.m_20096_()) {
                // Everyone else the swing cut slides back too (the one you clicked gets it after its hit-stop).
                e.m_20256_(e.m_20184_().m_82520_(push.f_82479_ * PUSH, 0.0D, push.f_82481_ * PUSH));
                e.f_19864_ = true;
            }
        }
        LOG.info("{} kenjutsu swing {} ({}) on {}: {} more cut in the arc, taijutsu item {}", player.m_7755_().getString(),
                i + 1, COMBO_CLIPS[i], main.m_7755_().getString(), cut, TaijutsuCombat.eligible(player));
    }
}
