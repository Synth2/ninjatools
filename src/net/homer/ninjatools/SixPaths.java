package net.homer.ninjatools;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.items.ItemHandlerHelper;
import net.narutomod.Chakra;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.entity.EntityTruthSeekerBall;
import net.narutomod.item.ItemSenjutsu;
import net.narutomod.item.ItemSixPathSenjutsu;
import net.narutomod.procedure.ProcedureUtils;
import net.narutomod.registry.ModEffects;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Six Paths Mode, in two layers (key J, NinjaNet.SIXPATHS; its value says whether you were sneaking):
 * - J: Six Paths Sage Mode, for whoever owns the Six Paths Senjutsu: the Six Paths eyes (golden, cross pupils, drawn
 *   by NinjaToolsClient on everyone's screen, from sagePlayers), flight, infinite chakra, Magnet Release Rasengan
 *   (NinjaCombat), and it is Sage Mode: ShinobiCraft's own Sage Mode is switched on on your Senjutsu (if you have one)
 *   so its senjutsu jutsus work, and Ninjatools' Sage kit counts it as Toad Sage (Kits). J again ends it all.
 * - Sneak + J, in Sage Mode, for a Nine-Tails (Kurama) jinchuriki: Kurama's cloak on top, at level 2 (the golden
 *   Kurama Chakra Mode 2 once mastered), nine truth-seeking balls behind you, a golden aura, Kurama's chakra arms
 *   (KuramaArms) and the Ultra-Big Ball Rasengan (UltraRasengan). Sneak + J again takes just the cloak off.
 * In the cloak, key V (NinjaNet.SHOOT) fires a ball where you look; fist finishers and heavy punches fire one at the
 * enemy (NinjaCombat calls launchBall). ShinobiCraft's own Shoot jutsu can't fire these balls: it only uses balls
 * belonging to a Six Paths Senjutsu held in hand.
 *
 * ShinobiCraft moves the Six Paths Senjutsu out of the inventory into the player's data ("6pSenjutsuItem") unless
 * the Rinne-Sharingan is worn, so either place counts as owning it.
 *
 * The ShinobiCraft jar in "e (1)" is patched so the Senjutsu stays in the inventory without the Rinne-Sharingan; one
 * that was already stashed is given back.
 *
 * Flight: Six Paths Sage Mode lets you fly (double-tap jump), faster than creative flight. Taken away again when it
 * ends, unless you're in creative/spectator.
 *
 * The balls are ShinobiCraft's own, spawned without a Six Paths Senjutsu item: that item needs the Rinne-Sharingan,
 * and a ball spawned with an item vanishes when you stop holding it. With no item (null) it stays until you die.
 *
 * SRG names: m_7967_ addFreshEntity, m_146870_ discard, m_213877_ isRemoved, m_8767_ sendParticles, m_5661_ displayClientMessage,
 * m_237113_ Component.literal, m_128471_ getBoolean, m_128379_ putBoolean, m_20185_/m_20186_/m_20189_ getX/Y/Z,
 * m_20206_ getBbHeight, f_19797_ tickCount, m_6084_ isAlive, m_128441_ contains, f_19604_ CONFUSION, f_19613_ WEAKNESS,
 * m_21195_ removeEffect, m_41619_ isEmpty, m_6686_ shoot, m_20154_ getLookAngle, m_20299_ getEyePosition(partial),
 * m_20182_ position, m_82546_ subtract, m_82541_ normalize, m_150110_ getAbilities, f_35936_ mayfly, f_35935_ flying,
 * m_35943_ setFlyingSpeed, m_6885_ onUpdateAbilities, m_7500_ isCreative, m_5833_ isSpectator, m_41712_ ItemStack.of,
 * m_128469_ getCompound, m_128473_ remove.
 */
final class SixPaths {
    static final String KEY = "ninjatools_sixpaths";
    private static final String CLOAK = "ninjatools_sixpaths_cloak";
    /** ShinobiCraft's Sage Mode was switched on by Six Paths Sage Mode (so ending it switches that off too). */
    private static final String SC_SAGE = "ninjatools_sixpaths_scsage";
    /** Who has the Six Paths eyes on, as last sent to the clients. */
    private static List<java.util.UUID> sagePlayers = List.of();
    private static List<java.util.UUID> cloakPlayers = List.of();
    private static final String FLIGHT = "ninjatools_sixpaths_flight";
    private static final String STASH = "6pSenjutsuItem";
    private static final float FLY_SPEED = 0.12F;
    private static final int BALLS = 9;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0F, 0.75F, 0.1F), 1.2F);

    private static final Map<Player, List<EntityTruthSeekerBall.EC>> BALLS_BY_PLAYER = new WeakHashMap<>();
    private static final Map<Player, Integer> NEXT_BALL = new WeakHashMap<>();

    private SixPaths() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SixPaths::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(SixPaths::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(SixPaths::onLogin);
    }

    /** This player's truth-seeking balls (empty outside Six Paths Mode). */
    static List<EntityTruthSeekerBall.EC> balls(Player player) {
        List<EntityTruthSeekerBall.EC> balls = BALLS_BY_PLAYER.get(player);
        return balls == null ? List.of() : balls;
    }

    /** In Six Paths Sage Mode (with or without the cloak). */
    static boolean active(Player player) {
        return player.getPersistentData().m_128471_(KEY);
    }

    /** In Six Paths Sage Mode with Kurama's cloak on top. */
    static boolean cloak(Player player) {
        return active(player) && player.getPersistentData().m_128471_(CLOAK);
    }

    static boolean hasSixPathSenjutsu(Player player) {
        ItemStack stack = ProcedureUtils.getMatchingItemStack(player, ItemSixPathSenjutsu.block());
        return (stack != null && !stack.m_41619_()) || player.getPersistentData().m_128441_("6pSenjutsuItem");
    }

    /** The J key: Sage Mode on or off; sneaking, Kurama's cloak on or off; the result shown above the hotbar. */
    static void onKey(ServerPlayer player, boolean sneaking) {
        if (FiveElementsSeal.sealed(player) && !active(player)) {
            player.m_5661_(Component.m_237113_("Your chakra is sealed").m_130940_(ChatFormatting.DARK_PURPLE), true);
            return;
        }
        String msg;
        try {
            msg = sneaking ? toggleCloak(player) : toggleSage(player);
        } catch (NinjaTools.Fail f) {
            msg = f.getMessage();
        }
        player.m_5661_(Component.m_237113_(msg), true);
    }

    private static String toggleSage(ServerPlayer player) {
        if (active(player)) {
            deactivate(player);
            return "Six Paths Sage Mode OFF.";
        }
        if (!hasSixPathSenjutsu(player)) {
            throw new NinjaTools.Fail("You need the Six Paths Senjutsu.");
        }
        if (Baryon.active(player)) {
            throw new NinjaTools.Fail("Baryon Mode doesn't stack with Six Paths Mode - end it first (sneak + Awaken).");
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        chakra.set(chakra.getMax());
        player.getPersistentData().m_128379_(KEY, true);
        boolean scroll = scSage(player, true);
        ServerLevel level = (ServerLevel) player.m_9236_();
        level.m_8767_(GOLD, player.m_20185_(), player.m_20186_() + 1.6D, player.m_20189_(), 30, 0.3D, 0.2D, 0.3D, 0.0D);
        boolean kurama = EntityBijuManager.getTails(player) == 9;
        String more = scroll ? "" : " (Sage jutsus need a Senjutsu scroll.)";
        return (kurama ? "Six Paths Sage Mode ON. Sneak + J for Kurama's cloak." : "Six Paths Sage Mode ON.") + more;
    }

    private static String toggleCloak(ServerPlayer player) {
        if (!active(player)) {
            throw new NinjaTools.Fail("Six Paths Sage Mode first (J).");
        }
        if (cloak(player)) {
            cloakOff(player);
            return "Kurama's cloak OFF.";
        }
        if (EntityBijuManager.getTails(player) != 9) {
            throw new NinjaTools.Fail("Kurama's cloak needs Kurama (the Nine-Tails) sealed inside you.");
        }
        if (Baryon.active(player)) {
            throw new NinjaTools.Fail("Baryon Mode doesn't stack with a cloak - end it first (sneak + Awaken).");
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        chakra.set(chakra.getMax());
        EntityBijuManager<?> manager = manager(player);
        if (manager == null) {
            throw new NinjaTools.Fail("Couldn't find your Nine-Tails.");
        }
        manager.setCloakCD(0L);
        if (EntityBijuManager.cloakLevel(player) == 0) {
            EntityBijuManager.toggleBijuCloak(player);
        }
        // Level 2 with full mastery is the golden Kurama Chakra Mode 2 look; level 3 would turn you into the full beast.
        for (int i = 0; i < 2 && EntityBijuManager.cloakLevel(player) < 2; i++) {
            chakra.set(chakra.getMax());
            EntityBijuManager.increaseCloakLevel(player);
        }
        // Leveling up drains chakra; nearly empty chakra gives exhaustion (nausea, weakness, heaviness).
        chakra.set(chakra.getMax());
        clearExhaustion(player);
        int level = EntityBijuManager.cloakLevel(player);
        if (level == 0) {
            throw new NinjaTools.Fail("The Nine-Tails cloak didn't activate. Try again in a moment.");
        }
        player.getPersistentData().m_128379_(CLOAK, true);
        spawnMissingBalls(player);
        return level < 2 ? "Kurama's cloak ON. Master Kurama more for the golden cloak." : "Kurama's cloak ON.";
    }

    /** ShinobiCraft's Sage Mode flag on a Senjutsu scroll (its jutsus only work with it set; the value is its chakra). */
    private static final String SC_SAGE_FLAG = "SageChakraDepletionAmount";

    /**
     * ShinobiCraft's own Sage Mode, switched on (or, if we did it, off) on every Senjutsu scroll you carry: its jutsus
     * check that scroll's flag. Set directly: ShinobiCraft's own switch only works with Sage Mode selected on the
     * scroll. True if there was a scroll.
     */
    private static boolean scSage(ServerPlayer player, boolean on) {
        CompoundTag data = player.getPersistentData();
        boolean any = false;
        try {
            Inventory inv = player.m_150109_();
            for (int i = 0; i < inv.m_6643_(); i++) {
                ItemStack stack = inv.m_8020_(i);
                if (stack.m_41720_() != ItemSenjutsu.block()) {
                    continue;
                }
                any = true;
                if (on && !ItemSenjutsu.isSageModeActivated(stack)) {
                    stack.m_41784_().m_128347_(SC_SAGE_FLAG, Chakra.pathway(player).getMax());
                    data.m_128379_(SC_SAGE, true);
                } else if (!on && data.m_128471_(SC_SAGE) && stack.m_41782_()) {
                    stack.m_41783_().m_128473_(SC_SAGE_FLAG);
                }
            }
            if (!on && data.m_128471_(SC_SAGE)) {
                data.m_128379_(SC_SAGE, false);
                if (ItemSenjutsu.isSageModeActivated(player)) {
                    ItemSenjutsu.deactivateSageMode(player);
                }
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's Sage Mode code changed: Six Paths Sage Mode works without it.
        }
        return any;
    }

    private static void clearExhaustion(Player player) {
        player.m_21195_(MobEffects.f_19604_);
        player.m_21195_(MobEffects.f_19613_);
        player.m_21195_(ModEffects.HEAVINESS.get());
    }

    /** Ends Six Paths Mode, cloak and all. */
    static void deactivate(ServerPlayer player) {
        if (cloak(player)) {
            cloakOff(player);
        }
        player.getPersistentData().m_128379_(KEY, false);
        scSage(player, false);
    }

    /** Takes just Kurama's cloak (and the balls) off. */
    private static void cloakOff(ServerPlayer player) {
        player.getPersistentData().m_128379_(CLOAK, false);
        removeBalls(player);
        if (EntityBijuManager.cloakLevel(player) > 0) {
            EntityBijuManager.toggleBijuCloak(player);
        }
        EntityBijuManager<?> manager = manager(player);
        if (manager != null) {
            manager.setCloakCD(0L);
        }
    }

    private static EntityBijuManager<?> manager(Player player) {
        for (EntityBijuManager<?> manager : EntityBijuManager.getBMList()) {
            if (player.m_20148_().equals(manager.getVesselUuid())) {
                return manager;
            }
        }
        return null;
    }

    /** Fires the next idle truth-seeking ball at the target. */
    static void launchBall(Player player, Entity target) {
        EntityTruthSeekerBall.EC ball = nextBall(player);
        if (ball != null) {
            fire(ball, target.m_20299_(1.0F).m_82546_(ball.m_20182_()));
        }
    }

    /** The V key: fires the next idle ball where the player looks. */
    static void shoot(ServerPlayer player) {
        if (!cloak(player)) {
            return;
        }
        EntityTruthSeekerBall.EC ball = nextBall(player);
        if (ball == null) {
            player.m_5661_(Component.m_237113_("No truth-seeking ball ready."), true);
            return;
        }
        fire(ball, player.m_20154_());
    }

    /** Same speed as ShinobiCraft's Shoot jutsu. */
    private static void fire(EntityTruthSeekerBall.EC ball, Vec3 dir) {
        Vec3 d = dir.m_82541_();
        ball.m_6686_(d.f_82479_, d.f_82480_, d.f_82481_, 0.98F, 0.0F);
    }

    private static EntityTruthSeekerBall.EC nextBall(Player player) {
        List<EntityTruthSeekerBall.EC> balls = BALLS_BY_PLAYER.get(player);
        if (balls == null || balls.isEmpty() || !cloak(player)) {
            return null;
        }
        int start = NEXT_BALL.getOrDefault(player, 0);
        for (int i = 0; i < balls.size(); i++) {
            EntityTruthSeekerBall.EC ball = balls.get((start + i) % balls.size());
            if (!ball.m_213877_() && !ball.isLaunched() && !ball.isShieldOn()) {
                NEXT_BALL.put(player, (start + i + 1) % balls.size());
                return ball;
            }
        }
        return null;
    }

    private static void spawnMissingBalls(ServerPlayer player) {
        List<EntityTruthSeekerBall.EC> balls = BALLS_BY_PLAYER.computeIfAbsent(player, p -> new ArrayList<>());
        balls.removeIf(Entity::m_213877_);
        for (int i = balls.size(); i < BALLS; i++) {
            EntityTruthSeekerBall.EC ball = new EntityTruthSeekerBall.EC(player, i, null);
            player.m_9236_().m_7967_(ball);
            balls.add(ball);
        }
    }

    private static void removeBalls(Player player) {
        List<EntityTruthSeekerBall.EC> balls = BALLS_BY_PLAYER.remove(player);
        if (balls != null) {
            balls.forEach(Entity::m_146870_);
        }
    }

    /** Gives back a Senjutsu ShinobiCraft stashed in the player's data before the jar was patched. */
    private static void returnStashed(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.m_128441_(STASH)) {
            return;
        }
        ItemStack held = ProcedureUtils.getMatchingItemStack(player, ItemSixPathSenjutsu.block());
        if (held == null || held.m_41619_()) {
            ItemStack stack = ItemStack.m_41712_(data.m_128469_(STASH));
            if (stack.m_41619_()) {
                stack = new ItemStack(ItemSixPathSenjutsu.block());
            }
            ItemHandlerHelper.giveItemToPlayer(player, stack);
        }
        data.m_128473_(STASH);
    }

    private static void updateFlight(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        boolean can = player.m_6084_() && active(player) && hasSixPathSenjutsu(player);
        boolean had = data.m_128471_(FLIGHT);
        Abilities abilities = player.m_150110_();
        // Changing game mode, respawning or rejoining resets flight, so keep re-granting it while it applies.
        if (can && (!had || !abilities.f_35936_)) {
            data.m_128379_(FLIGHT, true);
            abilities.f_35936_ = true;
            abilities.m_35943_(FLY_SPEED);
            player.m_6885_();
            if (!had) {
                player.m_5661_(Component.m_237113_("You can fly (double-tap jump)."), true);
            }
            return;
        }
        if (can || !had) {
            return;
        }
        data.m_128379_(FLIGHT, false);
        abilities.m_35943_(0.05F);
        if (!player.m_7500_() && !player.m_5833_()) {
            abilities.f_35936_ = false;
            abilities.f_35935_ = false;
        }
        player.m_6885_();
    }

    /** The first stage's aura colour: ShinobiCraft's Kurama cloak smoke (ItemBijuCloak.applyEffects, tails 9). */
    private static final int AURA_COLOUR = 0x20FF8C00;

    /**
     * Six Paths Sage Mode's first stage (no cloak): the orange chakra aura round the body. It's ShinobiCraft's own Kurama
     * cloak smoke (the same call as ItemBijuCloak.applyEffects: SMOKE particles stuck to the player, full bright). The
     * user found it by accident (SC cloak on in Six Paths Sage Mode = its model hidden, only this left) and wanted it as
     * the first stage's look (2026-11-06). Skipped while a ShinobiCraft cloak is on, which makes it itself.
     */
    private static void sageAura(ServerPlayer player) {
        if (EntityBijuManager.cloakLevel(player) > 0) {
            return;
        }
        net.narutomod.particle.Particles.spawnParticle(player.m_9236_(), net.narutomod.particle.Particles.Types.SMOKE,
                player.m_20185_(), player.m_20186_() + 0.9D, player.m_20189_(), 50, 0.18D, 0.4D, 0.18D, 0.0D, 0.0D, 0.0D,
                AURA_COLOUR, 10, (int) (4.0D / (player.m_217043_().m_188500_() * 0.8D + 0.2D)), 240, player.m_19879_());
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (player.f_19797_ % 10 == 0) {
            returnStashed(player);
            updateFlight(player);
        }
        if (!data.m_128471_(KEY)) {
            if (BALLS_BY_PLAYER.containsKey(player)) {
                removeBalls(player);
            }
            return;
        }
        // Lost the Six Paths Senjutsu: end the mode.
        if (player.f_19797_ % 20 == 0 && !hasSixPathSenjutsu(player)) {
            deactivate(player);
            player.m_5661_(Component.m_237113_("Six Paths Mode ended."), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        if (chakra.getAmount() < chakra.getMax()) {
            chakra.set(chakra.getMax());
        }
        clearExhaustion(player);
        // ShinobiCraft's Sage Mode ended on its own (or the Senjutsu came back): on again.
        if (player.f_19797_ % 20 == 0) {
            scSage(player, true);
        }
        if (!data.m_128471_(CLOAK)) {
            if (BALLS_BY_PLAYER.containsKey(player)) {
                removeBalls(player);
            }
            sageAura(player);
            return;
        }
        // The cloak taken off with ShinobiCraft's own cloak key, or the beast lost: just the cloak ends.
        if (!player.m_6084_() || EntityBijuManager.getTails(player) != 9 || EntityBijuManager.cloakLevel(player) == 0) {
            cloakOff(player);
            player.m_5661_(Component.m_237113_("Kurama's cloak ended."), true);
            return;
        }
        if (player.f_19797_ % 20 == 0) {
            try {
                spawnMissingBalls(player);
            } catch (Throwable ignored) {
                // A ShinobiCraft update changed the balls: keep the rest of the mode working instead of crashing.
            }
        }
        if (player.f_19797_ % 2 == 0) {
            ServerLevel level = (ServerLevel) player.m_9236_();
            double y = player.m_20186_() + player.m_20206_() * 0.5D;
            level.m_8767_(GOLD, player.m_20185_(), y, player.m_20189_(), 4, 0.4D, 0.7D, 0.4D, 0.0D);
            level.m_8767_(ParticleTypes.f_123810_, player.m_20185_(), y, player.m_20189_(), 1, 0.4D, 0.7D, 0.4D, 0.02D);
        }
    }

    /** Everyone's client learns who has the Six Paths eyes on, whenever that changes. */
    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().m_129921_() % 10 != 0) {
            return;
        }
        List<java.util.UUID> now = new ArrayList<>(), cloaked = new ArrayList<>();
        for (ServerPlayer p : event.getServer().m_6846_().m_11314_()) {
            if (active(p)) {
                now.add(p.m_20148_());
                if (cloak(p)) {
                    cloaked.add(p.m_20148_());
                }
            }
        }
        if (!now.equals(sagePlayers) || !cloaked.equals(cloakPlayers)) {
            sagePlayers = now;
            cloakPlayers = cloaked;
            for (ServerPlayer p : event.getServer().m_6846_().m_11314_()) {
                NinjaNet.sagePlayers(p, now, cloaked);
            }
        }
    }

    private static void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            NinjaNet.sagePlayers(p, sagePlayers, cloakPlayers);
        }
    }
}
