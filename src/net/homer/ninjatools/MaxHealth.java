package net.homer.ninjatools;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import net.narutomod.PlayerTracker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * /maxhealth <amount> [players]: a player's normal max health, exactly, for when fights hit too hard even with
 * /playerdamage. ShinobiCraft's own health (base 20 plus its ninja-level modifier, PlayerTracker.PlayerHook.HP_UUID) is
 * topped up or cut down to it by one modifier of ours; modes still add or take on top (Sage, cloaks, Baryon drain).
 * Kept across deaths (Forge's PlayerPersisted data). /maxhealth reset [players] goes back to ShinobiCraft's own.
 *
 * SRG names: m_21051_ getAttribute, f_22276_ MAX_HEALTH, m_22115_ getBaseValue, m_22111_ getModifier, m_22218_
 * getAmount, m_22118_ addTransientModifier, m_22120_ removeModifier, m_21153_ setHealth, m_21233_ getMaxHealth,
 * m_91470_ EntityArgument.players, m_91477_ getPlayers, m_81375_ getPlayerOrException, m_288197_ sendSuccess,
 * m_81352_ sendFailure, m_6761_ hasPermission, m_82127_ literal, m_82129_ argument.
 */
final class MaxHealth {
    private static final UUID ID = UUID.fromString("6b1c2f0e-5a3d-4e8b-9c71-0d2e4f6a8b12");
    private static final String KEY = "ninjatools_max_health";
    private static final String KEPT = "PlayerPersisted";
    private static final double MAX = 10000.0D;
    private static final Logger LOG = LogManager.getLogger("ninjatools/maxhealth");
    private static UUID scHealth;
    private static boolean lookedUp;

    private MaxHealth() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(MaxHealth::onPlayerTick);
    }

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.m_82127_("maxhealth").requires(src -> src.m_6761_(2))
                .then(Commands.m_82127_("reset")
                        .executes(ctx -> run(ctx, List.of(ctx.getSource().m_81375_()), MaxHealth::reset))
                        .then(Commands.m_82129_("players", EntityArgument.m_91470_())
                                .executes(ctx -> run(ctx, EntityArgument.m_91477_(ctx, "players"), MaxHealth::reset))))
                .then(Commands.m_82129_("amount", DoubleArgumentType.doubleArg(1.0D, MAX))
                        .executes(ctx -> run(ctx, List.of(ctx.getSource().m_81375_()),
                                (p, c) -> set(p, DoubleArgumentType.getDouble(c, "amount"))))
                        .then(Commands.m_82129_("players", EntityArgument.m_91470_())
                                .executes(ctx -> run(ctx, EntityArgument.m_91477_(ctx, "players"),
                                        (p, c) -> set(p, DoubleArgumentType.getDouble(c, "amount")))))));
    }

    private static int run(CommandContext<CommandSourceStack> ctx, Collection<ServerPlayer> players,
                           BiFunction<ServerPlayer, CommandContext<CommandSourceStack>, String> action) throws CommandSyntaxException {
        int done = 0;
        for (ServerPlayer p : players) {
            String msg = action.apply(p, ctx);
            ctx.getSource().m_288197_(() -> Component.m_237113_(msg), true);
            done++;
        }
        return done;
    }

    private static String set(ServerPlayer p, double amount) {
        CompoundTag data = p.getPersistentData();
        CompoundTag kept = data.m_128469_(KEPT);
        kept.m_128347_(KEY, amount);
        data.m_128365_(KEPT, kept);
        apply(p);
        p.m_21153_(p.m_21233_());
        return p.m_7755_().getString() + ": max health " + (int) amount + " (modes still add or take on top)";
    }

    private static String reset(ServerPlayer p, CommandContext<CommandSourceStack> ctx) {
        CompoundTag data = p.getPersistentData();
        CompoundTag kept = data.m_128469_(KEPT);
        kept.m_128473_(KEY);
        data.m_128365_(KEPT, kept);
        apply(p);
        return p.m_7755_().getString() + ": max health back to ShinobiCraft's (" + (int) p.m_21233_() + ")";
    }

    /**
     * Their health without any form: base, ShinobiCraft's ninja-level modifier and our /maxhealth one (so not Sage Mode,
     * cloaks, Rinne-Sharingan, Gates...). 520 for a max-level ninja.
     */
    static float levelHealth(net.minecraft.world.entity.LivingEntity e) {
        AttributeInstance max = e.m_21051_(Attributes.f_22276_);
        if (max == null) {
            return e.m_21233_();
        }
        double hp = max.m_22115_();
        UUID sc = scHealthId();
        AttributeModifier m = sc == null ? null : max.m_22111_(sc);
        if (m != null) {
            hp += m.m_22218_();
        }
        AttributeModifier ours = max.m_22111_(ID);
        if (ours != null) {
            hp += ours.m_22218_();
        }
        return (float) Math.max(1.0D, hp);
    }

    /** ShinobiCraft's ninja-level health modifier's id (its PlayerTracker.PlayerHook.HP_UUID), or null. */
    private static UUID scHealthId() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                Field f = PlayerTracker.PlayerHook.class.getDeclaredField("HP_UUID");
                f.setAccessible(true);
                scHealth = (UUID) f.get(null);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                LOG.warn("ShinobiCraft's health modifier not found; /maxhealth works from the base value only", ex);
            }
        }
        return scHealth;
    }

    /** Our modifier set so base + ShinobiCraft's + ours = the chosen amount (or gone, if none is chosen). */
    private static void apply(ServerPlayer p) {
        AttributeInstance max = p.m_21051_(Attributes.f_22276_);
        if (max == null) {
            return;
        }
        CompoundTag kept = p.getPersistentData().m_128469_(KEPT);
        AttributeModifier ours = max.m_22111_(ID);
        if (!kept.m_128441_(KEY)) {
            if (ours != null) {
                max.m_22120_(ID);
                if (p.m_21223_() > p.m_21233_()) {
                    p.m_21153_(p.m_21233_());
                }
            }
            return;
        }
        UUID scId = scHealthId();
        AttributeModifier sc = scId == null ? null : max.m_22111_(scId);
        double want = kept.m_128459_(KEY) - max.m_22115_() - (sc == null ? 0.0D : sc.m_22218_());
        if (ours != null && Math.abs(ours.m_22218_() - want) < 0.01D) {
            return;
        }
        max.m_22120_(ID);
        max.m_22118_(new AttributeModifier(ID, "ninjatools max health", want, AttributeModifier.Operation.ADDITION));
        if (p.m_21223_() > p.m_21233_()) {
            p.m_21153_(p.m_21233_());
        }
    }

    /** Kept right as ShinobiCraft's level health changes, and after respawning. */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.side == LogicalSide.SERVER && event.player instanceof ServerPlayer p
                && p.f_19797_ % 20 == 0) {
            apply(p);
        }
    }
}
