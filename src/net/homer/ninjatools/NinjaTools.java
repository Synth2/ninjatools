package net.homer.ninjatools;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.Chakra;
import net.narutomod.NarutomodModVariables;
import net.narutomod.PlayerTracker;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemDojutsu;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemSenjutsu;
import net.narutomod.procedure.ProcedureUtils;
import net.narutomod.registry.ModEntities;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Cheat commands for ShinobiCraft (narutomod): /fillchakra, /resetcd, /healme, /maxjutsu, /ninjamax,
 * /sagemode <type>, /tailedbeast <tails|remove>, /bijumastery, /unlockall, /infchakra, /nocd,
 * /ninjalevel, /maxchakra, /ryo, /eye, /element, /givejutsu, /nofall, /chargespeed <1-10>,
 * /ninjaanim [name] (lists Ninjatools' animations, or plays one on you at half speed), /playerdamage [10-300], /healspeed [seconds], /sparring <easy|normal|hard|immortal|remove>, /jutsudummy <fire|water|wind|lightning|earth|off>,
 * /ninjacombat (NinjaCombat, no cheats needed). A menu (NinjaToolsClient) runs them with buttons.
 * All need permission level 2 (cheats on / OP).
 *
 * Minecraft methods use SRG names because the game runs with them:
 * m_82127_ literal, m_6761_ hasPermission, m_81375_ getPlayerOrException, m_288197_ sendSuccess,
 * m_81352_ sendFailure, m_237113_ Component.literal, m_21153_ setHealth, m_21233_ getMaxHealth,
 * m_36324_ getFoodData, m_38705_ setFoodLevel, m_38717_ setSaturation, m_20095_ clearFire,
 * m_150109_ getInventory, m_6643_ getContainerSize, m_8020_ getItem(slot), m_41619_ isEmpty, m_41720_ getItem,
 * m_82129_ argument, m_36054_ Inventory.add, m_20148_ getUUID, m_82970_ SharedSuggestionProvider.suggest,
 * m_128347_ putDouble, m_128379_ putBoolean, m_128471_ getBoolean, m_135827_ getNamespace, m_135815_ getPath,
 * m_41741_ getMaxStackSize, m_41764_ setCount, m_36176_ Player.drop, m_32055_ ItemEntity.getItem,
 * m_46467_ getGameTime, m_5776_ isClientSide, m_20185_/m_20186_/m_20189_ getX/Y/Z, m_146870_ discard,
 * m_123341_/m_123342_/m_123343_ BlockPos getX/Y/Z, m_8583_ getAllEntities, m_9236_ Entity.level,
 * m_128451_ getInt, m_128405_ putInt, m_6095_ getType, m_151558_ getMaxBuildHeight, f_19797_ tickCount.
 */
@Mod(NinjaTools.MODID)
public class NinjaTools {
    public static final String MODID = "ninjatools";

    private static final String INF_CHAKRA_KEY = "ninjatools_infchakra";
    private static final String NO_CD_KEY = "ninjatools_nocd";
    private static final String NO_FALL_KEY = "ninjatools_nofall";
    /** Jutsu charge speed multiplier; 0 or 1 = normal. */
    private static final String CHARGE_SPEED_KEY = "ninjatools_chargespeed";
    /** Ninja level is sqrt(battle XP), and ShinobiCraft caps battle XP at 100000; max chakra is battle XP / 2. */
    private static final double MAX_BATTLE_XP = 100000.0D;
    private static final String[] RYO_ITEMS = {"ryo_1_m", "ryo_10000", "ryo_1000", "ryo_100"};
    private static final int[] RYO_VALUES = {1000000, 10000, 1000, 100};

    private static final ForgeConfigSpec.Builder CONFIG = new ForgeConfigSpec.Builder();
    private static final ForgeConfigSpec.BooleanValue REMOVE_JUTSU_DROPS = CONFIG
            .comment("Delete block items dropped by blocks that weren't mined by a player (jutsu terrain damage). Saves FPS.")
            .define("removeJutsuBlockDrops", true);
    private static final ForgeConfigSpec.IntValue PLAYER_DAMAGE_PERCENT = CONFIG
            .comment("Damage players take from everything (jutsus, punches, weapons, mobs), in percent, on top of the PvP scaling (PvpMelee). 100 = normal. Change in game with /playerdamage.")
            .defineInRange("damagePercent", 100, 10, 300);
    private static final ForgeConfigSpec.IntValue HEAL_SECONDS = CONFIG
            .comment("Chakra healing (hold M): seconds to heal a full health bar from empty. Change in game with /healspeed.")
            .defineInRange("healSeconds", 10, 1, 120);
    private static final ForgeConfigSpec CONFIG_SPEC = buildConfig();

    private static ForgeConfigSpec buildConfig() {
        NinjaCombat.defineConfig(CONFIG);
        return CONFIG.build();
    }

    /** Recently player-mined blocks as {x, y, z, gameTime}; drops near these are kept. */
    private static final List<long[]> PLAYER_BROKEN = new ArrayList<>();
    private static final long PLAYER_BROKEN_TICKS = 5L;
    /** Items thrown by players or dropped on death are always kept. */
    private static final Set<Entity> KEEP_ITEMS = Collections.newSetFromMap(new WeakHashMap<>());
    /** Kagutsuchi black fireballs that miss keep flying forever, and each tick does a long, slow collision check. */
    private static final Set<Entity> BLACK_FIREBALLS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final int FIREBALL_MAX_TICKS = 600;
    private static int serverTicks;

    public NinjaTools() {
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onPlayerClone);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, CONFIG_SPEC);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onPlayerBreakBlock);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onItemToss);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onLivingDrops);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, NinjaTools::onEntityJoin);
        ItachiMangekyo.register(FMLJavaModLoadingContext.get().getModEventBus());
        ItachiSusanoo.register(FMLJavaModLoadingContext.get().getModEventBus());
        ShisuiMangekyo.register(FMLJavaModLoadingContext.get().getModEventBus());
        Boruto.register(FMLJavaModLoadingContext.get().getModEventBus());
        Nunoboko.register(FMLJavaModLoadingContext.get().getModEventBus());
        MadaraEMS.register(FMLJavaModLoadingContext.get().getModEventBus());
        MadaraRinnegan.register(FMLJavaModLoadingContext.get().getModEventBus());
        NarutoWarJacket.register(FMLJavaModLoadingContext.get().getModEventBus());
        HashiramaCells.register(FMLJavaModLoadingContext.get().getModEventBus());
        SageRobe.register(FMLJavaModLoadingContext.get().getModEventBus());
        RaikagePants.register(FMLJavaModLoadingContext.get().getModEventBus());
        Shisui.register(FMLJavaModLoadingContext.get().getModEventBus());
        HolderBat.register(FMLJavaModLoadingContext.get().getModEventBus());
        AnimatedClone.register(FMLJavaModLoadingContext.get().getModEventBus());
        Cursemark.register(FMLJavaModLoadingContext.get().getModEventBus());
        NinjaTab.register(FMLJavaModLoadingContext.get().getModEventBus());
        FallsOfTruth.register(FMLJavaModLoadingContext.get().getModEventBus());
        GiantTsb.register(FMLJavaModLoadingContext.get().getModEventBus());
        SasukeRinnegan.register(FMLJavaModLoadingContext.get().getModEventBus());
        EdoTensei.register(FMLJavaModLoadingContext.get().getModEventBus());
        NinjaCombat.init();
        SixPaths.init();
        JutsuClash.init();
        MadaraRinnegan.init();
        SusanooHand.init();
        MountainCleaver.init();
        TwinBladeSpin.init();
        MadaraUlt.init();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(NinjaCombat::noPeacockOnM1);
        LostArm.init();
        Elements.init();
        GunbaiTornado.init();
        RasenganForms.init();
        Tsunami.init();
        WaterSpiral.init();
        Shisui.init();
        DashClash.init();
        Cursemark.init();
        Catastrophe.init();
        SageBigBall.init();
        CloneAssist.init();
        ThunderFx.init();
        LeafKicks.init();
        PursuitChase.init();
        TrueDragon.init();
        SandFuneral.init();
        BlueCatPounce.init();
        Volcano.init();
        BijudamaBlast.init();
        Gyuki.init();
        BoilRam.init();
        AcidFlood.init();
        ScaleDive.init();
        RasenganImpact.init();
        Nunoboko.init();
        DivineTree.init();
        WoodDragon.init();
        TeleportWatch.init();
        KamuiRaikiri.init();
        Goemon.init();
        YinYangErasure.init();
        YinYangEclipse.init();
        ElementPack.init();
        Unmaking.init();
        Clans.init();
        Taijutsu.init();
        EyeSlots.init();
        Craters.init();
        WaterWalk.init();
        Byakugo.init();
        RasenFlash.init();
        ShurikenClash.init();
        SusanooClash.init();
        RasenganAssist.init();
        ChidoriAssist.init();
        AirSlice.init();
        Hiraishin.init();
        FtgRasengan.init();
        CrowClone.init();
        Tsukuyomi.init();
        Kotoamatsukami.init();
        // Before KO.init: Izanagi undoes a lethal hit before KO turns it into a knock-down.
        Izanagi.init();
        JutsuBar.init();
        Izanami.init();
        KamuiNerf.init();
        MadaraSusanoo.init();
        ItachiSusanoo.init();
        EyeGuard.init();
        FiveElementsSeal.init();
        SasukeKirin.init();
        CanonColors.init();
        NinjaSounds.init();
        Kaguya.init();
        IndraArrow.init();
        UltraRasengan.init();
        KuramaArms.init();
        KuramaSweep.init();
        MagnetRasengan.init();
        LavaShuriken.init();
        MagnetShuriken.init();
        YangHeal.init();
        EdoTensei.init();
        Baryon.init();
        MaxHealth.init();
        ChakraHeal.init();
        PvpMelee.init();
        HiraishinUltimate.init();
        SixPathsSeal.init();
        Teams.init();
        RasenganChidori.init();
        ParentChild.init();
        TailedBeastArrow.init();
        KO.init();
        BaryonUltimate.init();
        SharkForm.init();
        ElementUlts.init();
        InfiniteTsukuyomi.init();
        Shurikenjutsu.init();
        Karma.init();
        Kokugan.init();
        Jashin.init();
        BombClash.init();
        CloakShockwave.init();
        ArmRasengan.init();
        DoubleRasenshuriken.init();
        HeavenlyDrill.init();
        BeastPassives.init();
        Moon.init();
        FallsOfTruth.init();
        ChuninArena.init();
        TenTailsForms.init();
        Shakujo.init();
        GiantTsb.init();
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onFall);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, NinjaTools::onPlayerHurt);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onUseItemTick);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onUseItemStart);
        MinecraftForge.EVENT_BUS.addListener(NinjaTools::onServerTick);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            NinjaToolsClient.init(FMLJavaModLoadingContext.get().getModEventBus());
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        register(d, "fillchakra", p -> { fillChakra(p); return "Chakra filled."; });
        register(d, "resetcd", p -> "Reset cooldowns on " + resetCooldowns(p) + " jutsus.");
        register(d, "healme", p -> { heal(p); return "Healed."; });
        register(d, "fillmeter", p -> { NinjaCombat.fillMeter(p); return "Super meter full."; });
        register(d, "kotest", KO::test);
        register(d, "flowtest", NinjaCombat::flowTest);
        register(d, "maxjutsu", p -> "Maxed XP on " + maxJutsuXp(p) + " jutsus.");
        // Cheats tab "Max Level" (user 2026-11-16): ninja level to the top, so max chakra too (ShinobiCraft: battle XP / 2), filled.
        // + ShinobiCraft's "ninja" advancement (user): without it ShinobiCraft never logs battle XP (PlayerTracker.logBattleExp).
        register(d, "maxlevel", p -> {
            net.narutomod.procedure.ProcedureUtils.grantAdvancement(p, "narutomod:ninjaachievement", true);
            return setMaxChakra(p, MAX_BATTLE_XP / 2.0D);
        });
        register(d, "ninjamax", p -> {
            heal(p);
            fillChakra(p);
            int maxed = maxJutsuXp(p);
            int reset = resetCooldowns(p);
            return "Healed, chakra filled, maxed " + maxed + " jutsus, reset " + reset + " cooldowns.";
        });

        LiteralArgumentBuilder<CommandSourceStack> sage = Commands.m_82127_("sagemode").requires(src -> src.m_6761_(2));
        for (ItemSenjutsu.Type type : ItemSenjutsu.Type.values()) {
            if (type != ItemSenjutsu.Type.NONE) {
                String name = type.name().toLowerCase(Locale.ROOT);
                sage.then(Commands.m_82127_(name).executes(ctx -> execute(ctx, p -> setSageType(p, type))));
            }
        }
        d.register(sage);

        d.register(Commands.m_82127_("tailedbeast").requires(src -> src.m_6761_(2))
                .then(Commands.m_82127_("remove").executes(ctx -> execute(ctx, NinjaTools::removeTailedBeast)))
                .then(Commands.m_82129_("tails", IntegerArgumentType.integer(1, 10)).executes(ctx ->
                        execute(ctx, p -> setTailedBeast(p, IntegerArgumentType.getInteger(ctx, "tails"))))));

        register(d, "bijumastery", NinjaTools::maxBijuMastery);

        register(d, "unlockall", p -> "Unlocked every jutsu on " + unlockAllJutsus(p) + " jutsu items.");
        register(d, "infchakra", p -> "Infinite chakra " + (toggle(p, INF_CHAKRA_KEY) ? "ON." : "OFF."));
        register(d, "valleytest", UltraRasengan::armTest);
        MaxHealth.register(d);
        register(d, "edotest", EdoTensei::testSoul);
        register(d, "nocd", p -> "No cooldowns " + (toggle(p, NO_CD_KEY) ? "ON." : "OFF."));
        register(d, "nofall", p -> "No fall damage " + (toggle(p, NO_FALL_KEY) ? "ON." : "OFF."));
        d.register(Commands.m_82127_("chargespeed").requires(src -> src.m_6761_(2))
                .then(Commands.m_82129_("multiplier", IntegerArgumentType.integer(1, 10)).executes(ctx ->
                        execute(ctx, p -> setChargeSpeed(p, IntegerArgumentType.getInteger(ctx, "multiplier"))))));
        // Menu button: switches between normal and 3x.
        register(d, "fastcharge", p -> setChargeSpeed(p, p.getPersistentData().m_128451_(CHARGE_SPEED_KEY) > 1 ? 1 : 3));
        LiteralArgumentBuilder<CommandSourceStack> sparring = Commands.m_82127_("sparring").requires(src -> src.m_6761_(2));
        for (String level : Sparring.levels()) {
            sparring.then(Commands.m_82127_(level).executes(ctx -> execute(ctx, p -> Sparring.spawn(p, level))));
        }
        sparring.then(Commands.m_82127_("remove").executes(ctx -> execute(ctx, Sparring::remove)));
        d.register(sparring);
        LiteralArgumentBuilder<CommandSourceStack> jutsuDummy = Commands.m_82127_("jutsudummy").requires(src -> src.m_6761_(2));
        for (String element : Sparring.jutsuElements()) {
            jutsuDummy.then(Commands.m_82127_(element).executes(ctx -> execute(ctx, p -> Sparring.setJutsu(p, element))));
        }
        d.register(jutsuDummy);
        register(d, "clearitems", p -> "Removed " + clearItems((ServerLevel) p.m_9236_()) + " items from the ground.");
        register(d, "jutsudrops", p -> {
            boolean remove = !REMOVE_JUTSU_DROPS.get();
            REMOVE_JUTSU_DROPS.set(remove);
            REMOVE_JUTSU_DROPS.save();
            return remove ? "Blocks broken by jutsus no longer drop items." : "Blocks broken by jutsus drop items again.";
        });
        d.register(Commands.m_82127_("ninjacombat").executes(ctx -> execute(ctx, p -> NinjaCombat.toggle())));
        d.register(Commands.m_82127_("ninjaanim").executes(ctx -> execute(ctx, p -> NinjaCombat.animList()))
                .then(Commands.m_82129_("name", StringArgumentType.word())
                        .suggests((ctx, b) -> SharedSuggestionProvider.m_82970_(NinjaCombat.animNames(), b))
                        .executes(ctx -> execute(ctx, p -> NinjaCombat.animTest(p, StringArgumentType.getString(ctx, "name"))))));
        d.register(Commands.m_82127_("playerdamage").requires(src -> src.m_6761_(2))
                .executes(ctx -> execute(ctx, p -> "Players take " + PLAYER_DAMAGE_PERCENT.get() + "% damage (100 = normal)."))
                .then(Commands.m_82129_("percent", IntegerArgumentType.integer(10, 300)).executes(ctx ->
                        execute(ctx, p -> setPlayerDamage(IntegerArgumentType.getInteger(ctx, "percent"))))));
        d.register(Commands.m_82127_("healspeed").requires(src -> src.m_6761_(2))
                .executes(ctx -> execute(ctx, p -> "Chakra healing fills a full health bar in " + HEAL_SECONDS.get() + " seconds."))
                .then(Commands.m_82129_("seconds", IntegerArgumentType.integer(1, 120)).executes(ctx ->
                        execute(ctx, p -> setHealSeconds(IntegerArgumentType.getInteger(ctx, "seconds"))))));

        d.register(Commands.m_82127_("ninjalevel").requires(src -> src.m_6761_(2))
                .then(Commands.m_82129_("level", DoubleArgumentType.doubleArg(0.0D, Math.sqrt(MAX_BATTLE_XP))).executes(ctx ->
                        execute(ctx, p -> setNinjaLevel(p, DoubleArgumentType.getDouble(ctx, "level"))))));
        d.register(Commands.m_82127_("maxchakra").requires(src -> src.m_6761_(2))
                .then(Commands.m_82129_("amount", DoubleArgumentType.doubleArg(0.0D, MAX_BATTLE_XP / 2.0D)).executes(ctx ->
                        execute(ctx, p -> setMaxChakra(p, DoubleArgumentType.getDouble(ctx, "amount"))))));
        d.register(Commands.m_82127_("ryo").requires(src -> src.m_6761_(2))
                .then(Commands.m_82129_("amount", IntegerArgumentType.integer(100)).executes(ctx ->
                        execute(ctx, p -> giveRyo(p, IntegerArgumentType.getInteger(ctx, "amount"))))));

        registerGive(d, "eye", "Eye", NinjaTools::eyeNames,
                name -> name.equals("itachi_mangekyo") || name.equals("shisui_mangekyo") || name.equals("madara_ems") || name.equals("sasuke_rinnegan")
                        || name.equals("kokugan") || name.equals("jogan") ? "ninjatools:" + name : name + "helmet");
        registerGive(d, "element", "Jutsu item", NinjaTools::elementNames, name -> name);
        registerGive(d, "givejutsu", "Scroll", NinjaTools::scrollNames, name -> "scroll_" + name);
    }

    /** /<command> <name>, with Tab suggestions, giving the narutomod item named by toId(name). */
    private static void registerGive(CommandDispatcher<CommandSourceStack> d, String command, String what,
                                     Supplier<List<String>> names, Function<String, String> toId) {
        d.register(Commands.m_82127_(command).requires(src -> src.m_6761_(2))
                .then(Commands.m_82129_("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.m_82970_(names.get(), builder))
                        .executes(ctx -> execute(ctx, p -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            if (!names.get().contains(name)) {
                                throw new Fail(what + " '" + name + "' not found. Press Tab to see the list.");
                            }
                            giveOwned(p, item(toId.apply(name)));
                            return "Gave you " + name + ".";
                        }))));
    }

    private interface Action {
        String run(ServerPlayer player);
    }

    /** Thrown by an action to show a plain red message instead of an error. */
    static class Fail extends RuntimeException {
        Fail(String message) {
            super(message);
        }
    }

    private static void register(CommandDispatcher<CommandSourceStack> d, String name, Action action) {
        d.register(Commands.m_82127_(name)
                .requires(src -> src.m_6761_(2))
                .executes(ctx -> execute(ctx, action)));
    }

    private static int execute(CommandContext<CommandSourceStack> ctx, Action action) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().m_81375_();
        try {
            String msg = action.run(player);
            ctx.getSource().m_288197_(() -> Component.m_237113_(msg), false);
            return 1;
        } catch (Fail f) {
            ctx.getSource().m_81352_(Component.m_237113_(f.getMessage()));
            return 0;
        } catch (Throwable t) {
            ctx.getSource().m_81352_(Component.m_237113_("ninjatools error: " + t));
            return 0;
        }
    }

    /** The sage type lives on the Senjutsu item; give the player one if they don't have it. */
    private static String setSageType(ServerPlayer player, ItemSenjutsu.Type type) {
        ItemStack stack = ProcedureUtils.getMatchingItemStack(player, ItemSenjutsu.block());
        boolean given = stack == null || stack.m_41619_();
        if (given) {
            stack = new ItemStack(ItemSenjutsu.block());
        }
        if (!(stack.m_41720_() instanceof ItemSenjutsu.RangedItem item)) {
            throw new Fail("Senjutsu item not found.");
        }
        if (ItemSenjutsu.isSageModeActivated(player)) {
            ItemSenjutsu.deactivateSageMode(player);
        }
        if (given) {
            item.setOwner(stack, player);
            item.enableJutsu(stack, ItemSenjutsu.SAGEMODE, true);
        }
        item.setSageType(stack, type);
        if (given && !player.m_150109_().m_36054_(stack)) {
            throw new Fail("Inventory full, make some space and try again.");
        }
        return "Sage mode set to " + type.getLocalizedName() + (given ? " (gave you the Senjutsu scroll)." : ".");
    }

    static String setTailedBeast(ServerPlayer player, int tails) {
        String name = EntityBijuManager.getBijuNameByTails(tails);
        if (EntityBijuManager.getTails(player) == tails) {
            return "You already have " + name + ".";
        }
        if (!EntityBijuManager.isVesselAssignmentAvailable(tails)) {
            // Taken by someone else: free it first, like /shinobicraftcmd jinchuriki revoke.
            EntityBijuManager.revokeJinchurikiByTails(tails);
            if (!EntityBijuManager.isVesselAssignmentAvailable(tails)) {
                throw new Fail("Tailed beast " + tails + " can't be assigned right now.");
            }
        }
        EntityBijuManager.unsetPlayerAsJinchuriki(player);
        if (!EntityBijuManager.setVesselByTails(player, tails)) {
            throw new Fail("Couldn't make you the jinchuriki of " + name + ".");
        }
        return "You are now the jinchuriki of " + name + " (" + tails + " tails).";
    }

    private static String removeTailedBeast(ServerPlayer player) {
        if (!EntityBijuManager.isJinchuriki(player)) {
            throw new Fail("You don't have a tailed beast.");
        }
        EntityBijuManager.unsetPlayerAsJinchuriki(player);
        return "Tailed beast removed.";
    }

    /** Cloak XP is kept per cloak level and capped at 20000; 3600 and 4800 unlock levels 2 and 3. */
    static String maxBijuMastery(ServerPlayer player) {
        for (EntityBijuManager<?> manager : EntityBijuManager.getBMList()) {
            if (player.m_20148_().equals(manager.getVesselUuid())) {
                int[] xp = manager.getCloakXPs();
                Arrays.fill(xp, 20000);
                manager.setCloakXPs(xp);
                manager.markDirty();
                return "Tailed beast mastery maxed for " + EntityBijuManager.getNameOfJinchurikisBiju(player) + ".";
            }
        }
        throw new Fail("You don't have a tailed beast. Use /tailedbeast <1-10> first.");
    }

    private static int unlockAllJutsus(ServerPlayer player) {
        int count = 0;
        Inventory inv = player.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack stack = inv.m_8020_(i);
            if (!stack.m_41619_() && stack.m_41720_() instanceof ItemJutsu.Base item) {
                item.enableAllJutsus(stack, true);
                count++;
            }
        }
        return count;
    }

    private static void setBattleXp(ServerPlayer player, double xp) {
        player.getPersistentData().m_128347_(NarutomodModVariables.BATTLEXP, xp);
        PlayerTracker.sendBattleXPToTracking(player);
    }

    private static String setNinjaLevel(ServerPlayer player, double level) {
        setBattleXp(player, level * level);
        return String.format(Locale.ROOT, "Ninja level set to %.1f (max chakra %.0f).", level, level * level / 2.0D);
    }

    /** Max chakra comes from battle XP, so this also changes the ninja level. */
    private static String setMaxChakra(ServerPlayer player, double amount) {
        setBattleXp(player, amount * 2.0D);
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        chakra.setMax(amount);
        chakra.set(amount);
        return String.format(Locale.ROOT, "Max chakra set to %.0f (ninja level is now %.1f).", amount, Math.sqrt(amount * 2.0D));
    }

    private static String giveRyo(ServerPlayer player, int amount) {
        int left = amount;
        for (int i = 0; i < RYO_ITEMS.length; i++) {
            int count = left / RYO_VALUES[i];
            left -= count * RYO_VALUES[i];
            Item item = item(RYO_ITEMS[i]);
            while (count > 0) {
                ItemStack stack = new ItemStack(item);
                int n = Math.min(count, stack.m_41741_());
                stack.m_41764_(n);
                give(player, stack);
                count -= n;
            }
        }
        return "Gave you " + (amount - left) + " ryo.";
    }

    private static boolean toggle(ServerPlayer player, String key) {
        CompoundTag data = player.getPersistentData();
        boolean on = !data.m_128471_(key);
        data.m_128379_(key, on);
        return on;
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (data.m_128471_(INF_CHAKRA_KEY)) {
            Chakra.PathwayPlayer chakra = Chakra.pathway(player);
            if (chakra.getAmount() < chakra.getMax()) {
                chakra.set(chakra.getMax());
            }
        }
        if (data.m_128471_(NO_CD_KEY)) {
            resetCooldowns(player);
        }
    }

    /** Keep the toggles after dying or leaving the End. */
    private static int clearItems(ServerLevel level) {
        List<Entity> items = new ArrayList<>();
        for (Entity e : level.m_8583_()) {
            if (e instanceof ItemEntity) {
                items.add(e);
            }
        }
        items.forEach(Entity::m_146870_);
        return items.size();
    }

    /** Once a second, removes black fireballs older than 30 seconds or far above the build limit. */
    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BLACK_FIREBALLS.isEmpty() || ++serverTicks % 20 != 0) {
            return;
        }
        List<Entity> stale = new ArrayList<>();
        for (Entity e : BLACK_FIREBALLS) {
            if (e.m_213877_()) {
                stale.add(e);
            } else if (e.f_19797_ > FIREBALL_MAX_TICKS || e.m_20186_() > e.m_9236_().m_151558_() + 64) {
                e.m_146870_();
                stale.add(e);
            }
        }
        BLACK_FIREBALLS.removeAll(stale);
    }

    private static void onPlayerBreakBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && !level.m_5776_()) {
            long now = level.m_46467_();
            PLAYER_BROKEN.removeIf(b -> now - b[3] > PLAYER_BROKEN_TICKS || b[3] > now);
            PLAYER_BROKEN.add(new long[] {event.getPos().m_123341_(), event.getPos().m_123342_(), event.getPos().m_123343_(), now});
        }
    }

    /** An item entity we drop ourselves (not a jutsu's terrain drop): the block-drop cleaner leaves it. */
    static void keepItem(net.minecraft.world.entity.Entity item) {
        KEEP_ITEMS.add(item);
    }

    private static void onItemToss(ItemTossEvent event) {
        KEEP_ITEMS.add(event.getEntity());
    }

    private static void onLivingDrops(LivingDropsEvent event) {
        KEEP_ITEMS.addAll(event.getDrops());
    }

    /** Block drops that appear away from any block a player just mined came from jutsus breaking terrain. */
    private static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().m_5776_() && (event.getEntity().m_6095_() == ModEntities.BIG_BLACK_FIREBALL.get()
                || event.getEntity().m_6095_() == ModEntities.BLACK_FIREBALL.get())) {
            BLACK_FIREBALLS.add(event.getEntity());
        }
        if (!(event.getEntity() instanceof ItemEntity item) || event.loadedFromDisk() || event.getLevel().m_5776_()
                || !REMOVE_JUTSU_DROPS.get() || KEEP_ITEMS.contains(item)
                || !(item.m_32055_().m_41720_() instanceof BlockItem)) {
            return;
        }
        long now = event.getLevel().m_46467_();
        for (long[] b : PLAYER_BROKEN) {
            if (now - b[3] <= PLAYER_BROKEN_TICKS
                    && Math.abs(item.m_20185_() - (b[0] + 0.5D)) <= 1.5D
                    && Math.abs(item.m_20186_() - (b[1] + 0.5D)) <= 1.5D
                    && Math.abs(item.m_20189_() - (b[2] + 0.5D)) <= 1.5D) {
                return;
            }
        }
        event.setCanceled(true);
    }

    private static String setChargeSpeed(ServerPlayer player, int multiplier) {
        player.getPersistentData().m_128405_(CHARGE_SPEED_KEY, multiplier);
        return multiplier > 1 ? "Jutsus charge " + multiplier + "x faster." : "Jutsu charge speed back to normal.";
    }

    /**
     * Jutsu power grows with how long the item has been in use (max use time minus ticks left), so taking extra
     * ticks off what's left charges faster. Never down to 0, which would finish the use instead of charging.
     */
    /**
     * Instant cast: a jutsu started mid-combo begins with enough use time for half its max power, so tapping fires it
     * at once. Power only depends on the server's remaining use ticks, so shortening them here is all it takes.
     */
    private static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getItem().m_41720_() instanceof ItemJutsu.Base jutsu)
                || !NinjaCombat.inCombo(player)) {
            return;
        }
        ItemStack stack = event.getItem();
        int duration = event.getDuration();
        float wanted;
        try {
            wanted = jutsu.getMaxPower(stack, player) * NinjaCombat.INSTANT_CAST_POWER;
        } catch (RuntimeException ex) {
            return;
        }
        for (int used = 1; used < duration; used++) {
            float power;
            try {
                power = jutsu.getPower(stack, player, duration - used);
            } catch (RuntimeException ex) {
                return;
            }
            if (power >= wanted) {
                event.setDuration(duration - used);
                player.m_5661_(Component.m_237113_("INSTANT CAST").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD), true);
                return;
            }
        }
    }

    private static void onUseItemTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getItem().m_41720_() instanceof ItemJutsu.Base) {
            // Combo cast: 3x faster while someone you launched is in the jutsu follow-up window, stacking, up to 10x.
            int speed = Math.max(1, player.getPersistentData().m_128451_(CHARGE_SPEED_KEY));
            if (NinjaCombat.comboCasting(player)) {
                speed = Math.min(10, speed * NinjaCombat.COMBO_CAST_MULT);
            }
            int extra = speed - 1;
            if (extra > 0) {
                event.setDuration(Math.max(1, event.getDuration() - extra));
            }
        }
    }

    /** /playerdamage as a factor (1 = normal). */
    static float playerDamageScale() {
        return PLAYER_DAMAGE_PERCENT.get() / 100.0F;
    }

    static int healSeconds() {
        return HEAL_SECONDS.get();
    }

    private static String setHealSeconds(int seconds) {
        HEAL_SECONDS.set(seconds);
        HEAL_SECONDS.save();
        return "Chakra healing now fills a full health bar in " + seconds + " seconds.";
    }

    private static String setPlayerDamage(int percent) {
        PLAYER_DAMAGE_PERCENT.set(percent);
        PLAYER_DAMAGE_PERCENT.save();
        return "Players now take " + percent + "% damage.";
    }

    /** Scales all damage players take, so PvP fights last longer. Runs last, after other mods change the amount. */
    private static void onPlayerHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            event.setAmount(event.getAmount() * PLAYER_DAMAGE_PERCENT.get() / 100.0F);
        }
    }

    private static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().m_128471_(NO_FALL_KEY)) {
            event.setDamageMultiplier(0.0F);
        }
    }

    private static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag from = event.getOriginal().getPersistentData();
        CompoundTag to = event.getEntity().getPersistentData();
        // A lost arm stays lost through death (only Hashirama Cells grow it back), and a bandaged one stays.
        for (String key : new String[] {LostArm.KEY, LostArm.LOST_AT}) {
            if (from.m_128441_(key)) {
                to.m_128356_(key, from.m_128454_(key));
            }
        }
        if (from.m_128471_(LostArm.BANDAGED)) {
            to.m_128379_(LostArm.BANDAGED, true);
        }
        for (String key : new String[] {INF_CHAKRA_KEY, NO_CD_KEY, NO_FALL_KEY}) {
            to.m_128379_(key, from.m_128471_(key));
        }
        to.m_128405_(CHARGE_SPEED_KEY, from.m_128451_(CHARGE_SPEED_KEY));
        if (from.m_128441_(Ultimates.KEY)) {
            to.m_128405_(Ultimates.KEY, from.m_128451_(Ultimates.KEY));
        }
    }

    private static Item item(String id) {
        ResourceLocation rl = id.contains(":") ? new ResourceLocation(id) : new ResourceLocation("narutomod", id);
        if (!ForgeRegistries.ITEMS.containsKey(rl)) {
            throw new Fail("Item " + rl + " doesn't exist.");
        }
        return ForgeRegistries.ITEMS.getValue(rl);
    }

    /** Gives one of the item, owned by the player so its jutsus/eyes work for them. Jutsu items come fully unlocked. */
    private static void giveOwned(ServerPlayer player, Item item) {
        ItemStack stack = new ItemStack(item);
        if (item instanceof ItemDojutsu.Base eye) {
            eye.setOwner(stack, player);
        } else if (item instanceof ItemJutsu.Base jutsu) {
            jutsu.setOwner(stack, player);
            jutsu.enableAllJutsus(stack, true);
        }
        give(player, stack);
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.m_150109_().m_36054_(stack) && !stack.m_41619_()) {
            player.m_36176_(stack, false);
        }
    }

    private static List<String> narutomodItems(Predicate<Item> filter, Function<String, String> toName) {
        List<String> out = new ArrayList<>();
        for (ResourceLocation rl : ForgeRegistries.ITEMS.getKeys()) {
            if (rl.m_135827_().equals("narutomod") && filter.test(ForgeRegistries.ITEMS.getValue(rl))) {
                String name = toName.apply(rl.m_135815_());
                if (name != null) {
                    out.add(name);
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    static List<String> eyeNames() {
        List<String> names = narutomodItems(i -> i instanceof ItemDojutsu.Base,
                path -> path.endsWith("helmet") ? path.substring(0, path.length() - "helmet".length()) : null);
        names.add("itachi_mangekyo");
        names.add("shisui_mangekyo");
        names.add("madara_ems");
        names.add("sasuke_rinnegan");
        names.add("kokugan");
        names.add("jogan");
        Collections.sort(names);
        return names;
    }

    private static List<String> elementNames() {
        return narutomodItems(i -> i instanceof ItemJutsu.Base, path -> path);
    }

    private static List<String> scrollNames() {
        return narutomodItems(i -> true, path -> path.startsWith("scroll_") ? path.substring("scroll_".length()) : null);
    }

    private static void fillChakra(ServerPlayer player) {
        Chakra.PathwayPlayer chakra = Chakra.pathway(player);
        chakra.set(chakra.getMax());
    }

    private static void heal(ServerPlayer player) {
        player.m_21153_(player.m_21233_());
        player.m_36324_().m_38705_(20);
        player.m_36324_().m_38717_(20.0F);
        player.m_20095_();
    }

    /** Cooldowns are stored as the game time when the jutsu is ready again, so 0 means ready now. */
    /** For the Cheats tab, a bit each: inf chakra, no cooldowns, no fall, fast charge, fist combat, jutsu drops. */
    static int toggleBits(ServerPlayer p) {
        var data = p.getPersistentData();
        return (data.m_128471_(INF_CHAKRA_KEY) ? 1 : 0) | (data.m_128471_(NO_CD_KEY) ? 2 : 0) | (data.m_128471_(NO_FALL_KEY) ? 4 : 0)
                | (data.m_128451_(CHARGE_SPEED_KEY) > 1 ? 8 : 0) | (NinjaCombat.enabled.get() ? 16 : 0)
                | (REMOVE_JUTSU_DROPS.get() ? 0 : 32);
    }

    private static int resetCooldowns(ServerPlayer player) {
        // Ninjatools' own moves.
        Cooldowns.clear(player);
        Unmaking.resetCooldown(player);
        AirSlice.resetCooldown(player);
        GunbaiTornado.resetCooldown(player);
        Hiraishin.resetCooldown(player);
        CrowClone.resetCooldown(player);
        Jashin.resetCooldown(player);
        Amenotejikara.resetCooldown(player);
        IndraArrow.resetCooldown(player);
        UltraRasengan.resetCooldown(player);
        DivineTree.resetCooldown(player);
        Shurikenjutsu.resetCooldown(player);
        KuramaArms.resetCooldown(player);
        KuramaSweep.resetCooldown(player);
        MagnetRasengan.resetCooldown(player);
        LavaShuriken.resetCooldown(player);
        MagnetShuriken.resetCooldown(player);
        FiveElementsSeal.resetCooldown(player);
        YangHeal.resetCooldown(player);
        Baryon.resetCooldown(player);
        int[] count = {0};
        forEachJutsu(player, (item, stack, jutsu) -> {
            if (item.getJutsuCooldown(stack, jutsu) != 0L) {
                item.setJutsuCooldown(stack, jutsu, 0L);
            }
            count[0]++;
        });
        return count[0];
    }

    /** A jutsu counts as mastered once its XP reaches the required XP. */
    private static int maxJutsuXp(ServerPlayer player) {
        int[] count = {0};
        forEachJutsu(player, (item, stack, jutsu) -> {
            int missing = item.getRequiredXp(stack, jutsu) - item.getJutsuXp(stack, jutsu);
            if (missing > 0) {
                item.addJutsuXp(stack, jutsu, missing);
            }
            count[0]++;
        });
        return count[0];
    }

    private interface JutsuVisitor {
        void visit(ItemJutsu.Base item, ItemStack stack, ItemJutsu.JutsuEnum jutsu);
    }

    private static void forEachJutsu(ServerPlayer player, JutsuVisitor visitor) {
        Inventory inv = player.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack stack = inv.m_8020_(i);
            if (!stack.m_41619_() && stack.m_41720_() instanceof ItemJutsu.Base item) {
                for (ItemJutsu.JutsuEnum jutsu : item.getAllJutsus(stack)) {
                    visitor.visit(item, stack, jutsu);
                }
            }
        }
    }
}
