package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeMod;
import net.narutomod.entity.EntityChakraMode;
import net.narutomod.procedure.ProcedureUtils;
import net.narutomod.item.ItemJutsu;
import net.narutomod.Chakra;
import net.narutomod.item.ItemBijuCloak;
import net.narutomod.item.ItemSenjutsu;
import net.narutomod.item.ItemSharingan;

import java.util.UUID;

/**
 * Bonuses for ShinobiCraft kits other than the Eight Gates (NinjaCombat uses these):
 * - Sharingan worn: prediction, a much bigger perfect-guard window
 * - Toad Sage Mode: Frog Kata (fist hits stronger, longer reach, small shockwaves)
 * - any Sage Mode: sensing (enemies glow, NinjaToolsClient)
 * - Toad Sage Mode: Frog Leap (huge air jump) and Frog Stomp (heavy during it: ground pound shockwave all around)
 * - Wood Sage Mode (Hashirama's; ShinobiCraft's SLUG): Wood Pillar (heavy aimed at the ground: a pillar bursts up
 *   under them), Root Bind (grab from up to 10 blocks: roots hold them 2s) and regeneration
 * - Snake Sage Mode: Snake Strikes (+3 reach, combo hits reel them in) and shedding (combo breaker key: out behind them)
 * - tailed beast cloak: longer dash that burns, and a long-range chakra arm grab
 * - anyone with 80%+ chakra: chakra-enhanced body, a little more damage and speed
 * - Sharingan: evasion, sidestepping a hit with an afterimage; any Sage Mode: Giant Fist (full heavy punch reaches far);
 *   tailed beast cloak: Roar on the combo breaker key; Lightning Chakra Mode: Lariat (heavy) and Liger Bomb (grab).
 *   NinjaCombat runs those; these say who has which kit.
 *
 * SRG names: m_6844_ getItemBySlot, m_21051_ getAttribute, m_22111_ getModifier, m_22118_ addTransientModifier,
 * m_22120_ removeModifier(UUID), f_22279_ MOVEMENT_SPEED, f_19797_ tickCount, m_21223_ getHealth, m_5634_ heal, m_41782_ hasTag, m_41783_ getTag, m_128451_ getInt, m_6815_ getEntity.
 */
final class Kits {
    static final double PREDICTION_WINDOW_MULT = 1.5D;
    static final float FROG_KATA_DAMAGE = 1.4F;
    static final double FROG_KATA_REACH = 1.5D;
    static final double SENSING_RANGE = 32.0D;
    static final double CHAKRA_ARM_RANGE = 10.0D;
    static final double CHAKRA_BODY_THRESHOLD = 0.8D;
    static final float CHAKRA_BODY_DAMAGE = 1.15F;
    private static final double CHAKRA_BODY_SPEED = 0.10D;

    private static final UUID FROG_KATA_ID = UUID.fromString("6c1f0b9e-3d0a-4f4e-9a51-2f8b5f0e7a11");
    private static final UUID CHAKRA_BODY_ID = UUID.fromString("b3e7d2c4-8a5f-4c1b-9e2d-7f6a1c0b5d22");
    private static final UUID SNAKE_REACH_ID = UUID.fromString("e4a9c1f7-2b6d-4e83-a5c0-9d1f3b7e6a44");
    static final double SNAKE_REACH = 3.0D;
    /** Wood Sage Mode: Root Bind range, and regeneration (share of max health per second). */
    static final double ROOT_RANGE = 10.0D;
    private static final float WOOD_REGEN = 0.02F;

    private Kits() {
    }

    static boolean sharingan(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof ItemSharingan.Base;
    }

    /** Sage Mode: ShinobiCraft's own, or Six Paths Sage Mode (which counts as Toad Sage). */
    static boolean sage(LivingEntity e) {
        return scSage(e) || sixPathsSage(e);
    }

    /** ShinobiCraft's own Sage Mode (the flag on your Senjutsu). */
    static boolean scSage(LivingEntity e) {
        try {
            return ItemSenjutsu.isSageModeActivated(e);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean sixPathsSage(LivingEntity e) {
        return e instanceof ServerPlayer p && SixPaths.active(p);
    }

    /** Snake Sage Mode: Snake Strikes (long reach that reels them in) and shedding. */
    static boolean snakeSage(LivingEntity e) {
        try {
            return !sixPathsSage(e) && sage(e) && ItemSenjutsu.getSageType(e) == ItemSenjutsu.Type.SNAKE;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * Hashirama's Wood Sage Mode. ShinobiCraft calls it SLUG by mistake: its helmet has Hashirama's forehead mark and
     * eye markings.
     */
    static boolean woodSage(LivingEntity e) {
        try {
            // Senju only (Clans): everyone else is taken out of it, and gets none of its kit.
            return !sixPathsSage(e) && sage(e) && ItemSenjutsu.getSageType(e) == ItemSenjutsu.Type.SLUG && Clans.senju(e);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** Frog Kata is the toad sages' style only. */
    static boolean toadSage(LivingEntity e) {
        try {
            // Six Paths Sage Mode is Toad Sage, whatever type your Senjutsu scroll has.
            return sixPathsSage(e) || sage(e) && ItemSenjutsu.getSageType(e) == ItemSenjutsu.Type.TOAD;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * Complete Kurama mode (KCM2, the coat): Kurama's cloak at level 2 with 4800+ cloak XP, the same rule ShinobiCraft's
     * ItemBijuCloak.getArmorTexture uses to show bijucloak_kcm2.png. Reads the cloak item, so it works on both sides.
     */
    static boolean kcm2(Player p) {
        try {
            ItemStack stack = ItemBijuCloak.getCloakStack(p);
            return stack != null && !stack.m_41619_() && ItemBijuCloak.getTails(stack) == 9
                    && ItemBijuCloak.getCloakLevel(stack) == 2 && ItemBijuCloak.getCloakXp(stack) >= 4800;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean cloak(Player p) {
        try {
            // ShinobiCraft keeps the cloak item when the cloak goes off, at level 0.
            ItemStack stack = ItemBijuCloak.getCloakStack(p);
            return stack != null && !stack.m_41619_() && ItemBijuCloak.getCloakLevel(stack) > 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * ShinobiCraft's Lightning Chakra Mode is on: your Lightning Release item holds the id of a live chakra mode entity.
     * Same check as EntityChakraMode.Jutsu.isActivated, done here because that one only works on ShinobiCraft's own
     * registered instance (it finds its jutsu by looking itself up).
     */
    static boolean lightningMode(LivingEntity e) {
        try {
            ItemStack stack = ProcedureUtils.getMatchingItemStack(e, ItemJutsu.JutsuEnum.Type.RAITON.getItem());
            return stack != null && stack.m_41782_()
                    && e.m_9236_().m_6815_(stack.m_41783_().m_128451_("EntityChakraModeIdKey")) instanceof EntityChakraMode;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean highChakra(ServerPlayer p) {
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        return chakra.getMax() > 0.0D && chakra.getAmount() >= chakra.getMax() * CHAKRA_BODY_THRESHOLD;
    }

    /** Server, every player tick: keep the Frog Kata reach and chakra-body speed modifiers in step with the kit. */
    static void tick(ServerPlayer p) {
        // Hashirama's regeneration: healing on its own, no hand signs.
        if (NinjaCombat.enabled.get() && p.f_19797_ % 20 == 0 && p.m_21223_() < p.m_21233_() && woodSage(p)) {
            p.m_5634_(p.m_21233_() * WOOD_REGEN);
            ((net.minecraft.server.level.ServerLevel) p.m_9236_()).m_8767_(net.minecraft.core.particles.ParticleTypes.f_123748_,
                    p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 3, 0.3D, 0.5D, 0.3D, 0.0D);
        }
        setModifier(p, ForgeMod.ENTITY_REACH.get(), FROG_KATA_ID, "Frog Kata reach", FROG_KATA_REACH,
                AttributeModifier.Operation.ADDITION, NinjaCombat.enabled.get() && toadSage(p));
        setModifier(p, ForgeMod.ENTITY_REACH.get(), SNAKE_REACH_ID, "Snake Strikes reach", SNAKE_REACH,
                AttributeModifier.Operation.ADDITION, NinjaCombat.enabled.get() && snakeSage(p));
        setModifier(p, Attributes.f_22279_, CHAKRA_BODY_ID, "Chakra-enhanced body", CHAKRA_BODY_SPEED,
                AttributeModifier.Operation.MULTIPLY_TOTAL, NinjaCombat.enabled.get() && highChakra(p));
    }

    static void setModifier(LivingEntity e, Attribute attribute, UUID id, String name, double amount,
                                    AttributeModifier.Operation op, boolean on) {
        AttributeInstance inst = e.m_21051_(attribute);
        if (inst == null) {
            return;
        }
        boolean has = inst.m_22111_(id) != null;
        if (on && !has) {
            inst.m_22118_(new AttributeModifier(id, name, amount, op));
        } else if (!on && has) {
            inst.m_22120_(id);
        }
    }
}
