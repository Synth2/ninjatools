package net.homer.ninjatools;

import com.google.common.collect.ImmutableList;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.narutomod.item.ItemDoton;
import net.narutomod.item.ItemFuton;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemKaton;
import net.narutomod.item.ItemRaiton;
import net.narutomod.item.ItemSuiton;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * THE FIVE ELEMENTS UPDATE (2026-12-15, team autonomy: the user asked for "a LOT of content"). New jutsu for Fire,
 * Water, Wind, Lightning and Earth Release, added at load to ShinobiCraft's own release items (their private jutsuList /
 * defaultCooldownMap / jutsuXpMap, by reflection, like Unmaking), so they sit in SC's normal Cycle list and are cast like
 * any SC jutsu: hold the release, let go. No new keys. Each is unlocked (mastery filled) on any of those release items
 * you carry, checked every second, and uses SC's own per-jutsu cooldown and chakra.
 *
 * This class holds the list (SPECS), the injection, the unlock, the running casts (Cast, ticked every server tick) and
 * the shared helpers; each element's jutsu live in their own class (FireJutsu, ...), drawn by ElementPackClient from
 * one packet (NinjaNet.ElemFx: kind, id, age, two points, one number). Logged as "[ninjatools/elements]".
 *
 * SRG names: m_150109_ getInventory, m_6643_ getContainerSize, m_8020_ getItem, m_41619_ isEmpty, m_41720_ getItem,
 * m_41786_ getHoverName, f_19797_ tickCount, m_7755_ getName, m_9236_ level, m_6084_ isAlive, m_213877_ isRemoved,
 * m_7307_ isAlliedTo, m_5833_ isSpectator, m_7500_ isCreative, m_45976_ getEntitiesOfClass, m_20191_ getBoundingBox,
 * m_82400_ inflate, f_19802_ invulnerableTime, m_6469_ hurt, m_146892_ getEyePosition, m_20154_ getLookAngle, m_45547_
 * clip, m_6662_ getType, m_82450_ getLocation, m_6907_ players, m_20182_ position, m_82554_ distanceTo, m_5661_
 * displayClientMessage, m_237113_ literal, m_130940_ withStyle, m_19879_ getId.
 */
final class ElementPack {
    static final Logger LOG = LogManager.getLogger("ninjatools/elements");

    // ---- kinds (shared with ElementPackClient) ----
    static final int PHOENIX_FLOWER = 1;
    static final int RUNNING_FIRE = 2;
    static final int FIRE_DRAGON = 3;
    static final int FIRE_PHOENIX_ULT = 4;
    static final int RUNNING_FIRE_PILLAR = 5;
    static final int WATER_WALL = 10;
    static final int WATERFALL = 11;
    static final int WATER_FANG = 12;
    static final int WATER_SEVER = 13;
    static final int CUTTING_WHIRLWIND = 20;
    static final int GALE_PALM = 21;
    static final int PRESSURE_DAMAGE = 22;
    static final int CHIDORI_SENBON = 30;
    static final int CHIDORI_SPEAR = 31;
    static final int FOUR_PILLAR = 32;
    static final int HEADHUNTER = 40;
    static final int EARTH_RIVER = 41;
    static final int WEIGHT_ROCK = 42;
    static final int MOUNTAIN_CRUSHER = 43;

    /** One new jutsu: its name key (lang), release item, rank, chakra, SC cooldown (ticks) and what casting does. */
    interface CastFn {
        boolean cast(ServerPlayer p, ItemStack release);
    }

    record Spec(String key, Supplier<Item> item, char rank, double chakra, long cooldown, CastFn fn) {
    }

    /** In order: they go into each release's Cycle list in this order. */
    static final List<Spec> SPECS = List.of(
            new Spec("jutsu.ninjatools.phoenix_flower", ItemKaton::block, 'C', 40.0D, 120L, FireJutsu::phoenixFlower),
            new Spec("jutsu.ninjatools.running_fire", ItemKaton::block, 'B', 60.0D, 200L, FireJutsu::runningFire),
            new Spec("jutsu.ninjatools.fire_dragon", ItemKaton::block, 'A', 120.0D, 300L, FireJutsu::fireDragon),
            new Spec("jutsu.ninjatools.water_wall", ItemSuiton::block, 'B', 80.0D, 300L, WaterJutsu::waterWall),
            new Spec("jutsu.ninjatools.waterfall", ItemSuiton::block, 'A', 120.0D, 300L, WaterJutsu::waterfall),
            new Spec("jutsu.ninjatools.water_fang", ItemSuiton::block, 'B', 60.0D, 200L, WaterJutsu::waterFang),
            new Spec("jutsu.ninjatools.water_sever", ItemSuiton::block, 'A', 80.0D, 180L, WaterJutsu::severingWave),
            new Spec("jutsu.ninjatools.cutting_whirlwind", ItemFuton::block, 'B', 60.0D, 200L, WindJutsu::cuttingWhirlwind),
            new Spec("jutsu.ninjatools.gale_palm", ItemFuton::block, 'C', 40.0D, 120L, WindJutsu::galePalm),
            new Spec("jutsu.ninjatools.chidori_senbon", ItemRaiton::block, 'C', 40.0D, 120L, LightningJutsu::senbon),
            new Spec("jutsu.ninjatools.chidori_spear", ItemRaiton::block, 'A', 90.0D, 200L, LightningJutsu::spear),
            new Spec("jutsu.ninjatools.four_pillar", ItemRaiton::block, 'A', 120.0D, 300L, LightningJutsu::fourPillar),
            new Spec("jutsu.ninjatools.headhunter", ItemDoton::block, 'A', 100.0D, 240L, EarthJutsu::headhunter),
            new Spec("jutsu.ninjatools.earth_river", ItemDoton::block, 'B', 80.0D, 240L, EarthJutsu::river),
            new Spec("jutsu.ninjatools.weight_rock", ItemDoton::block, 'B', 60.0D, 200L, EarthJutsu::weightRock));

    /** Spec -> its JutsuEnum (once injected). */
    private static final Map<Spec, ItemJutsu.JutsuEnum> INJECTED = new LinkedHashMap<>();
    /** Release item -> our jutsu on it. */
    private static final Map<Item, List<ItemJutsu.JutsuEnum>> BY_ITEM = new HashMap<>();

    /** A jutsu (or ultimate) running: ticked every server tick until tick() says it's done. */
    abstract static class Cast {
        final ServerPlayer p;
        final ServerLevel level;
        final int id;
        int age;

        Cast(ServerPlayer p) {
            this.p = p;
            this.level = (ServerLevel) p.m_9236_();
            this.id = nextId++;
        }

        /** True when finished. */
        abstract boolean tick();

        /** Called once when it ends (finished, failed or the server stopping). */
        void end() {
        }
    }

    private static final List<Cast> CASTS = new ArrayList<>();
    private static final List<Cast> ADDED = new ArrayList<>();
    private static int nextId = 1;

    private ElementPack() {
    }

    static void init() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLCommonSetupEvent e) -> e.enqueueWork(ElementPack::inject));
        MinecraftForge.EVENT_BUS.addListener(ElementPack::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(ElementPack::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            for (Cast c : CASTS) {
                safeEnd(c);
            }
            CASTS.clear();
            ADDED.clear();
        });
        FireJutsu.init();
        WaterJutsu.init();
        WindJutsu.init();
        LightningJutsu.init();
        EarthJutsu.init();
    }

    static void start(Cast c) {
        ADDED.add(c);
    }

    static boolean busy(ServerPlayer p, Class<? extends Cast> type) {
        for (Cast c : CASTS) {
            if (c.p == p && type.isInstance(c)) {
                return true;
            }
        }
        for (Cast c : ADDED) {
            if (c.p == p && type.isInstance(c)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- the jutsu, in ShinobiCraft's own lists

    private static final class Callback implements ItemJutsu.IJutsuCallback {
        private final Spec spec;

        Callback(Spec spec) {
            this.spec = spec;
        }

        @Override
        public boolean createJutsu(ItemStack stack, LivingEntity entity, float power) {
            if (!(entity instanceof ServerPlayer p) || stack == null) {
                return false;
            }
            boolean ok;
            try {
                ok = spec.fn().cast(p, stack);
            } catch (RuntimeException ex) {
                LOG.error("{} failed", spec.key(), ex);
                ok = false;
            }
            ItemJutsu.JutsuEnum je = INJECTED.get(spec);
            if (ok && je != null) {
                ItemJutsu.setJutsuCooldown(stack, p, je, spec.cooldown());
            }
            return ok;
        }

        @Override
        public float getBasePower() {
            return 1.0F;
        }

        @Override
        public float getMaxPower() {
            return 1.0F;
        }

        @Override
        public boolean canBeCopied() {
            return false;
        }
    }

    private static void inject() {
        for (Spec spec : SPECS) {
            Item item = spec.item().get();
            if (!(item instanceof ItemJutsu.Base base) || INJECTED.containsKey(spec)) {
                continue;
            }
            try {
                Field listF = ItemJutsu.Base.class.getDeclaredField("jutsuList");
                Field cdF = ItemJutsu.Base.class.getDeclaredField("defaultCooldownMap");
                Field xpF = ItemJutsu.Base.class.getDeclaredField("jutsuXpMap");
                listF.setAccessible(true);
                cdF.setAccessible(true);
                xpF.setAccessible(true);
                @SuppressWarnings("unchecked")
                ImmutableList<ItemJutsu.JutsuEnum> list = (ImmutableList<ItemJutsu.JutsuEnum>) listF.get(base);
                long[] cd = (long[]) cdF.get(base);
                int[] xp = (int[]) xpF.get(base);
                int index = list.size();
                ItemJutsu.JutsuEnum je = new ItemJutsu.JutsuEnum(index, spec.key(), spec.rank(), spec.chakra(), new Callback(spec));
                je.basePower = 1.0F;
                je.powerUpDelay = 0.0F;
                Method setType = ItemJutsu.JutsuEnum.class.getDeclaredMethod("setType", ItemJutsu.JutsuEnum.Type.class);
                setType.setAccessible(true);
                setType.invoke(je, list.get(0).getType());
                long[] cd2 = java.util.Arrays.copyOf(cd, index + 1);
                cd2[index] = -1L;   // locked until the unlock below runs for your item
                int[] xp2 = java.util.Arrays.copyOf(xp, index + 1);
                cdF.set(base, cd2);
                xpF.set(base, xp2);
                listF.set(base, ImmutableList.<ItemJutsu.JutsuEnum>builder().addAll(list).add(je).build());
                INJECTED.put(spec, je);
                BY_ITEM.computeIfAbsent(item, k -> new ArrayList<>()).add(je);
                LOG.info("added {} to {} as jutsu #{}", spec.key(), item, index);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                LOG.error("could not add {} to {}", spec.key(), item, ex);
            }
        }
    }

    /** Every second: our jutsu unlocked (mastery filled) on every release item of theirs you carry. */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || BY_ITEM.isEmpty()
                || !(event.player instanceof ServerPlayer p) || p.f_19797_ % 20 != 7) {
            return;
        }
        Inventory inv = p.m_150109_();
        for (int i = 0; i < inv.m_6643_(); i++) {
            ItemStack s = inv.m_8020_(i);
            List<ItemJutsu.JutsuEnum> ours = s.m_41619_() ? null : BY_ITEM.get(s.m_41720_());
            if (ours == null || !(s.m_41720_() instanceof ItemJutsu.Base b)) {
                continue;
            }
            for (ItemJutsu.JutsuEnum je : ours) {
                if (!b.isJutsuEnabled(s, je)) {
                    b.enableJutsu(s, je, true);
                    LOG.info("{}: {} unlocked on {}", p.m_7755_().getString(), je.unlocalizedName, s.m_41786_().getString());
                }
                if (b.getJutsuXp(s, je) < b.getRequiredXp(s, je)) {
                    b.addJutsuXp(s, je, b.getRequiredXp(s, je));
                }
            }
        }
    }

    // ---------------------------------------------------------------- running casts

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!ADDED.isEmpty()) {
            CASTS.addAll(ADDED);
            ADDED.clear();
        }
        for (Iterator<Cast> it = CASTS.iterator(); it.hasNext(); ) {
            Cast c = it.next();
            boolean done;
            try {
                c.age++;
                done = c.tick();
            } catch (RuntimeException ex) {
                LOG.error("{} failed", c.getClass().getSimpleName(), ex);
                done = true;
            }
            if (done) {
                safeEnd(c);
                it.remove();
            }
        }
    }

    private static void safeEnd(Cast c) {
        try {
            c.end();
        } catch (RuntimeException ex) {
            LOG.error("{} end failed", c.getClass().getSimpleName(), ex);
        }
    }

    // ---------------------------------------------------------------- shared helpers

    /** True if the caster has gone (dead, removed, other dimension): casts stop. */
    static boolean gone(Cast c) {
        return !c.p.m_6084_() || c.p.m_213877_() || c.p.m_9236_() != c.level;
    }

    /** Can this jutsu touch e: alive, not you, not an ally, not a holder, not a spectator. */
    static boolean canHit(ServerPlayer p, Entity e) {
        // By UUID: a cast still flying when its caster respawns must not hit the new them.
        return e instanceof LivingEntity l && e != p && !e.m_20148_().equals(p.m_20148_()) && l.m_6084_() && !(e instanceof HolderBat) && !(e instanceof ArmorStand)
                && !e.m_7307_(p) && !(e instanceof Player pl && (pl.m_5833_() || pl.m_7500_()));
    }

    /** Everyone it can touch inside a box. */
    static List<LivingEntity> targets(Cast c, AABB box) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : c.level.m_45976_(LivingEntity.class, box)) {
            if (canHit(c.p, e)) {
                out.add(e);
            }
        }
        return out;
    }

    /** A jutsu hit (SC's jutsu damage; PvpMelee scales it for players like any SC jutsu). Our jutsu are all shot from
     *  a distance: someone inside their Water Wall takes none (WaterJutsu.walled). */
    static boolean hurt(ServerPlayer p, LivingEntity e, float raw) {
        if (WaterJutsu.walled(e)) {
            return false;
        }
        e.f_19802_ = 0;
        return e.m_6469_(ItemJutsu.causeJutsuDamage(p, p), raw);
    }

    /** An ultimate's hit: a share of their max health, no combo scaling, no meter. */
    static void ultHit(ServerPlayer p, LivingEntity e, float share, float min) {
        e.f_19802_ = 0;
        NinjaCombat.asUltimate(p, () -> e.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(p, p), Math.max(min, PvpMelee.share(e, share))));
    }

    /** Where you look, up to reach (stops at a block). */
    static Vec3 lookPoint(ServerPlayer p, double reach) {
        Vec3 eye = p.m_146892_();
        Vec3 to = eye.m_82549_(p.m_20154_().m_82490_(reach));
        BlockHitResult hit = p.m_9236_().m_45547_(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.m_6662_() == HitResult.Type.MISS ? to : hit.m_82450_();
    }

    /** The first block between two points, or null. */
    static Vec3 blockHit(ServerLevel level, Vec3 from, Vec3 to, Entity who) {
        BlockHitResult hit = level.m_45547_(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
        return hit.m_6662_() == HitResult.Type.MISS ? null : hit.m_82450_();
    }

    /** Nothing solid between the two points. */
    static boolean sees(ServerLevel level, Vec3 from, Vec3 to, Entity who) {
        return blockHit(level, from, to, who) == null;
    }

    /** A point pulled back a little from where a flight hit a block (so checks from it don't start inside the block). */
    static Vec3 backOff(Vec3 at, Vec3 from, double by) {
        Vec3 d = from.m_82546_(at);
        double len = d.m_82553_();
        return len < 1.0E-6D ? at : at.m_82549_(d.m_82490_(Math.min(by, len) / len));
    }

    /** The ground under a point (up to depth down), or null. */
    static Vec3 groundUnder(ServerLevel level, Vec3 at, double depth, Entity who) {
        Vec3 from = at.m_82520_(0.0D, 0.6D, 0.0D);
        return blockHit(level, from, from.m_82520_(0.0D, -depth, 0.0D), who);
    }

    /** "<name>: <why>" in grey over the hotbar. */
    static void say(ServerPlayer p, String text) {
        p.m_5661_(Component.m_237113_(text).m_130940_(ChatFormatting.GRAY), true);
    }

    static final double SEND = 96.0D;

    /** The drawing packet to everyone near a or b. */
    static void fx(Cast c, int kind, Vec3 a, Vec3 b, float f) {
        fx(c.level, kind, c.id, c.age, a, b, f);
    }

    static void fx(ServerLevel level, int kind, int id, int age, Vec3 a, Vec3 b, float f) {
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(a) < SEND || o.m_20182_().m_82554_(b) < SEND) {
                NinjaNet.elemFx(o, kind, id, age, a, b, f);
            }
        }
    }
}
