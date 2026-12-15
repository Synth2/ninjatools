package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import net.narutomod.Chakra;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Chakra healing, for everyone (JujutsuCraft's Reverse Cursed Technique, with chakra instead of cursed energy): hold
 * the heal key (default M) and your chakra turns into health; a full bar from empty takes /healspeed seconds (default 10)
 * (nerfed 2026-11-06: costs a full chakra bar per health bar, not within NinjaCombat.COMBAT_LOCK of a hit, slowed while healing,
 * fatigue lingers)
 * at any max health. Healing a full health bar costs FULL_COST of your max chakra.
 * Like JujutsuCraft's fatigue, healing a lot in a short time makes it slower (down to 1 / (1 + FATIGUE_MAX * 0.4));
 * the fatigue wears off when you stop. Not while downed (KO). Works whether the fist combat is on or not.
 * The game log gets a "[ninjatools/heal]" line when a heal starts and stops.
 *
 * SRG names: m_21223_ getHealth, m_21233_ getMaxHealth, m_5634_ heal, m_6084_ isAlive, m_9236_ level, m_8767_
 * sendParticles, m_6263_ playSound, m_5661_ displayClientMessage, f_123748_ HAPPY_VILLAGER, f_123750_ HEART,
 * f_144243_ AMETHYST_BLOCK_CHIME, m_20185_/m_20186_/m_20189_ getX/Y/Z, m_46467_ getGameTime.
 */
final class ChakraHeal {
    /** Share of max chakra a full health bar of healing costs. */
    private static final double FULL_COST = 1.0D;
    /** Fatigue goes up 1 per tick healed and down FATIGUE_DECAY per tick otherwise; every FATIGUE_STEP slows it. */
    private static final double FATIGUE_STEP = 60.0D;
    private static final double FATIGUE_MAX = 10.0D;
    private static final double FATIGUE_DECAY = 0.15D;
    private static final Logger LOG = LogManager.getLogger("ninjatools/heal");

    /**
     * Burnout (user 2026-11-06): every health bar you heal adds 1 to your burn (kept in your data, so it lasts the
     * fight; dying clears it); at BURN_LIMIT you burn out and healing gives only BURNOUT_SHARE of the health until the
     * burn has drained to BURN_RECOVER (it drains 1 every BURN_DRAIN_TICKS). Byakugo (Tsunade's) never burns.
     */
    private static final String BURN = "ninjatools_heal_burn";
    private static final String BURN_AT = "ninjatools_heal_burn_at";
    private static final String BURNOUT = "ninjatools_heal_burnout";
    private static final double BURN_LIMIT = 1.5D;
    private static final double BURN_RECOVER = 0.5D;
    private static final double BURN_DRAIN_TICKS = 4800.0D;
    private static final float BURNOUT_SHARE = 0.15F;

    /** Your burn now (drained for the time since it was last looked at); flips burnout on/off at the limits. */
    private static double burn(ServerPlayer p) {
        net.minecraft.nbt.CompoundTag d = p.getPersistentData();
        long now = p.m_9236_().m_46467_();
        double burn = d.m_128459_(BURN);
        if (d.m_128441_(BURN_AT)) {
            burn = Math.max(0.0D, burn - Math.max(0L, now - d.m_128454_(BURN_AT)) / BURN_DRAIN_TICKS);
        }
        d.m_128347_(BURN, burn);
        d.m_128356_(BURN_AT, now);
        boolean out = d.m_128471_(BURNOUT);
        if (!out && burn >= BURN_LIMIT) {
            d.m_128379_(BURNOUT, true);
            p.m_5661_(Component.m_237113_("BURNOUT: you've healed too much, healing barely works now").m_130944_(ChatFormatting.DARK_RED,
                    ChatFormatting.BOLD), true);
            LOG.info("{} burned out (burn {})", p.m_7755_().getString(), String.format("%.2f", burn));
        } else if (out && burn <= BURN_RECOVER) {
            d.m_128379_(BURNOUT, false);
            p.m_5661_(Component.m_237113_("Burnout over: healing works normally again").m_130940_(ChatFormatting.GREEN), true);
            LOG.info("{} recovered from burnout", p.m_7755_().getString());
        }
        return burn;
    }

    static boolean burntOut(ServerPlayer p) {
        burn(p);
        return p.getPersistentData().m_128471_(BURNOUT) && !Byakugo.active(p);
    }

    /** Seconds until burnout is over. */
    private static long burnoutLeft(ServerPlayer p) {
        return (long) Math.ceil(Math.max(0.0D, burn(p) - BURN_RECOVER) * BURN_DRAIN_TICKS / 20.0D);
    }

    private static final class State {
        boolean holding;
        boolean healing;
        double fatigue;
        float healed;
        double spent;
        long noChakraMessage;
    }

    private static final Map<ServerPlayer, State> STATES = new WeakHashMap<>();

    private ChakraHeal() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ChakraHeal::onPlayerTick);
    }

    /** The heal key went down (true) or up (false). */
    static void key(ServerPlayer player, boolean down) {
        STATES.computeIfAbsent(player, p -> new State()).holding = down;
    }

    /** Healing this tick (NinjaCombat: no chakra charging at the same time). */
    static boolean healing(ServerPlayer player) {
        State s = STATES.get(player);
        return s != null && s.healing;
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        State s = STATES.get(player);
        if (s == null) {
            return;
        }
        boolean want = s.holding && player.m_6084_() && !KO.downed(player) && player.m_21223_() < player.m_21233_();
        // Nerf (user 2026-11-06): not right after being hit (a hit stops it), and not while charging chakra.
        if (want && NinjaCombat.inCombat(player)) {
            want = false;
            long now = player.m_9236_().m_46467_();
            if (now - s.noChakraMessage > 20L) {
                s.noChakraMessage = now;
                player.m_5661_(Component.m_237113_("Can't heal right after being hit (" + NinjaCombat.combatLockLeft(player) + "s)")
                        .m_130940_(ChatFormatting.RED), true);
            }
        }
        if (want && heal(player, s)) {
            s.fatigue = Math.min(FATIGUE_STEP * FATIGUE_MAX, s.fatigue + 1.0D);
            return;
        }
        if (s.healing) {
            s.healing = false;
            player.m_5661_(Component.m_237113_(String.format("Healed +%.0f HP for %.0f chakra", s.healed, s.spent))
                    .m_130940_(ChatFormatting.GREEN), true);
            LOG.info("{} stopped healing: +{} hp, now {}/{}, fatigue {}", player.m_7755_().getString(),
                    String.format("%.1f", s.healed), String.format("%.1f", player.m_21223_()),
                    String.format("%.1f", player.m_21233_()), String.format("%.0f", s.fatigue));
        }
        s.fatigue = Math.max(0.0D, s.fatigue - FATIGUE_DECAY);
        if (!s.holding && s.fatigue <= 0.0D) {
            STATES.remove(player);
        }
    }

    /** One tick of healing; false if there's no chakra for it. */
    private static boolean heal(ServerPlayer player, State s) {
        float max = player.m_21233_();
        double slow = 1.0D + 0.4D * Math.min(FATIGUE_MAX, Math.floor(s.fatigue / FATIGUE_STEP));
        boolean burnt = burntOut(player);
        float amount = Math.min(max - player.m_21223_(), (float) (max / (20.0D * NinjaTools.healSeconds()) / slow) * (burnt ? BURNOUT_SHARE : 1.0F));
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        double cost = chakra.getMax() * FULL_COST * amount / max;
        if (chakra.getAmount() < cost) {
            long now = player.m_9236_().m_46467_();
            if (now - s.noChakraMessage > 40L) {
                s.noChakraMessage = now;
                player.m_5661_(Component.m_237113_("Not enough chakra to heal").m_130940_(ChatFormatting.RED), true);
            }
            return false;
        }
        chakra.set(chakra.getAmount() - cost);
        player.m_5634_(amount);
        player.m_7292_(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.f_19597_, 3, 2, false, false));
        ServerLevel level = (ServerLevel) player.m_9236_();
        if (!s.healing) {
            s.healing = true;
            s.healed = 0.0F;
            s.spent = 0.0D;
            LOG.info("{} started healing at {}/{} hp, chakra {}/{}, fatigue {}", player.m_7755_().getString(),
                    String.format("%.1f", player.m_21223_()), String.format("%.1f", max),
                    String.format("%.0f", chakra.getAmount()), String.format("%.0f", chakra.getMax()), String.format("%.0f", s.fatigue));
            level.m_6263_(null, player.m_20185_(), player.m_20186_(), player.m_20189_(), SoundEvents.f_144243_, SoundSource.PLAYERS, 1.0F, 1.2F);
        }
        s.healed += amount;
        s.spent += cost;
        if (!Byakugo.active(player)) {
            net.minecraft.nbt.CompoundTag d = player.getPersistentData();
            d.m_128347_(BURN, burn(player) + amount / max);
        }
        if (level.m_46467_() % 4 == 0) {
            if (burnt) {
                player.m_5661_(Component.m_237113_(String.format("BURNOUT: +%.0f HP   -%.0f chakra   (normal again in %ds)",
                        s.healed, s.spent, burnoutLeft(player))).m_130940_(ChatFormatting.DARK_RED), true);
            } else {
                player.m_5661_(Component.m_237113_(String.format("Healing +%.0f HP   -%.0f chakra   (%.0f / %.0f chakra left)   burnout %d%%",
                        s.healed, s.spent, chakra.getAmount(), chakra.getMax(), Math.round(burn(player) / BURN_LIMIT * 100.0D)))
                        .m_130940_(Byakugo.active(player) ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GREEN), true);
            }
        }
        level.m_8767_(ParticleTypes.f_123748_, player.m_20185_(), player.m_20186_() + 1.0D, player.m_20189_(), 3, 0.4D, 0.6D, 0.4D, 0.0D);
        if (level.m_46467_() % 5 == 0) {
            level.m_8767_(ParticleTypes.f_123750_, player.m_20185_(), player.m_20186_() + 2.0D, player.m_20189_(), 1, 0.3D, 0.1D, 0.3D, 0.0D);
        }
        return true;
    }
}
