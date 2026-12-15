package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.Chakra;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Edo Tensei (Impure World Reincarnation), Orochimaru's and Kabuto's, in Snake Sage Mode.
 *
 * Soul: Grab a player who is downed (KO) and their soul is yours: they're out of the fight as a spectator, holding
 * on for SOUL_TICKS (or until you log out), then they come back on their own at their respawn point.
 *
 * Reanimation: the Dimension key (when no eye of yours uses it) raises your latest soul in a coffin (EdoCoffin, the
 * Eden Addon's) that rises out of the ground in front of you in a swirl of paper and ash; as its lid opens (RISE): the player themself, back in the fight on your side (put on your team; you can't hurt each
 * other), with Edo Tensei's cracks over their skin (NinjaToolsClient draws them for everyone), infinite chakra and
 * health that keeps rebuilding. Killed, an Edo Tensei body only crumbles to ash and rebuilds CRUMBLE ticks later where
 * it fell. It ends when you release them (sneak + the Dimension key: all of yours), when the Six Paths Seal seals them,
 * or when you log out: then they're back to themselves at their respawn point, on their old team. At most MAX_ACTIVE.
 * Costs CHAKRA_COST of your max chakra.
 *
 * Both states are kept in the player's data (SOUL_TAG, EDO_TAG), so a logout or a restart never strands anyone: on
 * login, a soul or body whose caster isn't online (or whose time is up) is let go.
 *
 * A soul whose player isn't around (or /edotest's own soul) is raised the old way, as a Reanimated mob in their skin.
 * Logged as "[ninjatools/edo]".
 *
 * SRG names: m_20704_ EntityType.Builder.of, m_20699_ sized, m_20702_ clientTrackingRange, m_20712_ build, m_20615_
 * create, m_6844_ getItemBySlot, m_41777_ copy, m_8061_ setItemSlot, m_6593_ setCustomName, m_20340_
 * setCustomNameVisible, m_21409_ setDropChance, m_7678_ moveTo, m_45976_ getEntitiesOfClass, m_7967_ addFreshEntity,
 * m_143403_ setGameMode, f_8941_ gameMode, m_9290_ getGameModeForPlayer, m_46392_ GameType.getId, m_46393_ byId,
 * m_8999_ teleportTo(level, ...), m_8961_ getRespawnPosition, m_8963_ getRespawnDimension, m_129880_ getLevel,
 * m_129783_ overworld, m_220360_ getSharedSpawnPos, m_11259_ getPlayer(UUID), m_20148_ getUUID, m_128362_ putUUID,
 * m_128342_ getUUID, m_128403_ hasUUID, m_128356_ putLong, m_128454_ getLong, m_128359_ putString, m_128461_ getString,
 * m_128405_ putInt, m_128451_ getInt, m_128365_ put, m_128469_ getCompound, m_128441_ contains, m_128473_ remove.
 */
final class EdoTensei {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "ninjatools");
    static final RegistryObject<EntityType<Reanimated>> REANIMATED = ENTITIES.register("reanimated",
            () -> EntityType.Builder.<Reanimated>m_20704_(Reanimated::new, MobCategory.MISC).m_20699_(0.6F, 1.8F).m_20702_(10).m_20712_("reanimated"));
    static final RegistryObject<EntityType<EdoCoffin>> COFFIN = ENTITIES.register("edo_coffin",
            () -> EntityType.Builder.<EdoCoffin>m_20704_(EdoCoffin::new, MobCategory.MISC).m_20699_(1.4F, 2.7F).m_20702_(10).m_20712_("edo_coffin"));
    private static final int SOULS = 3;
    private static final long SOUL_TICKS = 6000L;
    private static final int RISE = 30;
    private static final int MAX_ACTIVE = 3;
    private static final double CHAKRA_COST = 0.3D;
    private static final long CRUMBLE = 100L;
    private static final int REGEN_EVERY = 10;
    private static final float REGEN = 1.0F;
    static final String SOUL_TAG = "ninjatoolsSoul";
    static final String EDO_TAG = "ninjatoolsEdo";
    private static final ParticleOptions PAPER = new DustParticleOptions(new Vector3f(0.95F, 0.93F, 0.85F), 1.2F);
    private static final ParticleOptions ASH = new DustParticleOptions(new Vector3f(0.3F, 0.28F, 0.26F), 1.4F);
    private static final ParticleOptions SOUL = new DustParticleOptions(new Vector3f(0.75F, 0.95F, 1.0F), 1.0F);
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final Logger LOG = LogManager.getLogger("ninjatools/edo");

    private record Soul(UUID id, String name, ItemStack[] gear, long until) {
    }

    private static final class Rising {
        final ServerPlayer p;
        final Soul soul;
        final Vec3 at;
        int age;

        Rising(ServerPlayer p, Soul soul, Vec3 at) {
            this.p = p;
            this.soul = soul;
            this.at = at;
        }
    }

    /** An Edo Tensei body crumbled to ash: rebuilt here at this game time. */
    private record Crumbled(Vec3 at, long until) {
    }

    private static final Map<ServerPlayer, Deque<Soul>> SOULS_BY_KILLER = new WeakHashMap<>();
    private static final List<Rising> RISING = new ArrayList<>();
    private static final Map<ServerPlayer, Crumbled> CRUMBLED = new WeakHashMap<>();

    private EdoTensei() {
    }

    static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener(EdoTensei::onAttributes);
    }

    private static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(REANIMATED.get(), Reanimated.attributes().m_22265_());
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EdoTensei::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EdoTensei::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDeathEvent.class, EdoTensei::onDeath);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, EdoTensei::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(EdoTensei::onLogin);
        MinecraftForge.EVENT_BUS.addListener(EdoTensei::onLogout);
    }

    static boolean canSnatch(ServerPlayer p) {
        return Kits.snakeSage(p);
    }

    static boolean isEdo(Entity e) {
        return e instanceof ServerPlayer p && p.getPersistentData().m_128441_(EDO_TAG);
    }

    private static UUID masterOf(ServerPlayer p, String tag) {
        CompoundTag t = p.getPersistentData().m_128469_(tag);
        return t.m_128403_("master") ? t.m_128342_("master") : null;
    }

    private static boolean mastered(ServerPlayer p, ServerPlayer master) {
        return master.m_20148_().equals(masterOf(p, EDO_TAG));
    }

    private static ItemStack[] gear(ServerPlayer p) {
        ItemStack[] gear = new ItemStack[SLOTS.length];
        for (int i = 0; i < SLOTS.length; i++) {
            gear[i] = p.m_6844_(SLOTS[i]).m_41777_();
        }
        return gear;
    }

    private static void addSoul(ServerPlayer killer, Soul soul) {
        Deque<Soul> souls = SOULS_BY_KILLER.computeIfAbsent(killer, k -> new ArrayDeque<>());
        souls.removeIf(s -> s.id().equals(soul.id()));
        souls.addFirst(soul);
        while (souls.size() > SOULS) {
            Soul dropped = souls.removeLast();
            ServerPlayer left = killer.m_9236_().m_7654_().m_6846_().m_11259_(dropped.id());
            if (left != null && left.getPersistentData().m_128441_(SOUL_TAG)) {
                freeSoul(left, "Your soul was let go");
            }
        }
    }

    /** Grab on someone downed, in Snake Sage Mode: their soul is yours, they're out as a spectator. */
    static boolean snatch(ServerPlayer caster, LivingEntity target) {
        if (!(target instanceof ServerPlayer victim) || !KO.downed(victim) || !canSnatch(caster)) {
            return false;
        }
        KO.clear(victim);
        long now = caster.m_9236_().m_46467_();
        addSoul(caster, new Soul(victim.m_20148_(), victim.m_7755_().getString(), gear(victim), now + SOUL_TICKS));
        CompoundTag t = new CompoundTag();
        t.m_128362_("master", caster.m_20148_());
        t.m_128356_("until", now + SOUL_TICKS);
        t.m_128405_("mode", victim.f_8941_.m_9290_().m_46392_());
        victim.getPersistentData().m_128365_(SOUL_TAG, t);
        // The soul pulled out of the body to the caster.
        ServerLevel level = (ServerLevel) victim.m_9236_();
        Vec3 from = victim.m_20182_().m_82520_(0.0D, 0.5D, 0.0D);
        Vec3 to = caster.m_20182_().m_82520_(0.0D, 1.2D, 0.0D);
        for (int i = 0; i <= 20; i++) {
            Vec3 p = from.m_82549_(to.m_82546_(from).m_82490_(i / 20.0D));
            level.m_8767_(SOUL, p.f_82479_, p.f_82480_, p.f_82481_, 3, 0.1D, 0.1D, 0.1D, 0.0D);
        }
        level.m_8767_(ParticleTypes.f_123746_, from.f_82479_, from.f_82480_, from.f_82481_, 20, 0.3D, 0.3D, 0.3D, 0.02D);
        victim.m_21153_(victim.m_21233_());
        victim.m_143403_(GameType.SPECTATOR);
        victim.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 60, 20));
        victim.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("by " + caster.m_7755_().getString()
                + " - wait to be reanimated (or 5 minutes)").m_130940_(ChatFormatting.GRAY)));
        victim.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("SOUL TAKEN")
                .m_130944_(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD)));
        caster.m_5661_(Component.m_237113_("Soul of " + victim.m_7755_().getString() + " taken - Edo Tensei is ready")
                .m_130940_(ChatFormatting.DARK_GREEN), true);
        NinjaCombat.scSound(caster, "snake_hiss", SoundEvents.f_11913_, 1.0F, 0.8F);
        LOG.info("Edo Tensei: {} took the soul of {}", caster.m_7755_().getString(), victim.m_7755_().getString());
        return true;
    }

    /** /edotest: your own soul, to try it alone (raised as a Reanimated). */
    static String testSoul(ServerPlayer p) {
        addSoul(p, new Soul(p.m_20148_(), p.m_7755_().getString(), gear(p), p.m_9236_().m_46467_() + SOUL_TICKS));
        return "Your own soul is ready for Edo Tensei (Snake Sage Mode, Dimension key).";
    }

    private static List<Reanimated> mine(ServerPlayer p) {
        List<Reanimated> out = new ArrayList<>();
        for (Reanimated r : p.m_9236_().m_45976_(Reanimated.class, new AABB(p.m_20182_(), p.m_20182_()).m_82400_(200.0D))) {
            if (p.m_20148_().equals(r.master())) {
                out.add(r);
            }
        }
        return out;
    }

    private static List<ServerPlayer> myBodies(ServerPlayer p) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer o : p.m_9236_().m_7654_().m_6846_().m_11314_()) {
            if (o != p && mastered(o, p)) {
                out.add(o);
            }
        }
        return out;
    }

    /** The Dimension key; false if it isn't Edo Tensei's to answer (no souls, nothing raised). */
    static boolean key(ServerPlayer p, boolean sneaking) {
        if (sneaking) {
            List<Reanimated> raised = mine(p);
            raised.forEach(Reanimated::crumble);
            List<ServerPlayer> bodies = myBodies(p);
            bodies.forEach(b -> release(b, "Released from Edo Tensei"));
            boolean any = !raised.isEmpty() || !bodies.isEmpty();
            if (any) {
                p.m_5661_(Component.m_237113_("Edo Tensei released").m_130940_(ChatFormatting.GRAY), true);
            }
            return any;
        }
        Deque<Soul> souls = SOULS_BY_KILLER.get(p);
        long now = p.m_9236_().m_46467_();
        if (souls != null) {
            souls.removeIf(s -> now >= s.until());
        }
        if (souls == null || souls.isEmpty()) {
            return false;
        }
        if (!Kits.snakeSage(p)) {
            p.m_5661_(Component.m_237113_("Edo Tensei needs Snake Sage Mode").m_130940_(ChatFormatting.GRAY), true);
            return true;
        }
        if (mine(p).size() + myBodies(p).size() + RISING.stream().filter(r -> r.p == p).count() >= MAX_ACTIVE) {
            p.m_5661_(Component.m_237113_("Edo Tensei: " + MAX_ACTIVE + " at most").m_130940_(ChatFormatting.GRAY), true);
            return true;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * CHAKRA_COST;
        if (chakra.getAmount() < cost) {
            p.m_5661_(Component.m_237113_("Not enough chakra").m_130940_(ChatFormatting.GRAY), true);
            return true;
        }
        chakra.set(chakra.getAmount() - cost);
        Soul soul = souls.removeFirst();
        Vec3 at = p.m_20182_().m_82549_(flatLook(p).m_82490_(2.5D));
        RISING.add(new Rising(p, soul, at));
        EdoCoffin coffin = COFFIN.get().m_20615_(p.m_9236_());
        if (coffin != null) {
            // Facing you, its lid opening toward you.
            coffin.m_7678_(at.f_82479_, at.f_82480_, at.f_82481_, p.m_146908_() + 180.0F, 0.0F);
            p.m_9236_().m_7967_(coffin);
        }
        p.m_5661_(Component.m_237113_("EDO TENSEI: " + soul.name()).m_130944_(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD), true);
        NinjaCombat.scSound(p, "snake_hiss", SoundEvents.f_11913_, 1.0F, 0.6F);
        return true;
    }

    private static Vec3 flatLook(ServerPlayer p) {
        Vec3 look = p.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        return flat.m_82553_() < 1.0E-3D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Iterator<Rising> it = RISING.iterator();
        while (it.hasNext()) {
            Rising r = it.next();
            r.age++;
            if (!r.p.m_6084_()) {
                it.remove();
                continue;
            }
            ServerLevel level = (ServerLevel) r.p.m_9236_();
            double h = 2.2D * r.age / RISE;
            for (int i = 0; i < 3; i++) {
                double a = r.age * 0.5D + i * Math.PI * 2.0D / 3.0D;
                level.m_8767_(PAPER, r.at.f_82479_ + Math.cos(a) * 0.7D, r.at.f_82480_ + h, r.at.f_82481_ + Math.sin(a) * 0.7D, 2, 0.05D, 0.1D, 0.05D, 0.0D);
            }
            level.m_8767_(ASH, r.at.f_82479_, r.at.f_82480_ + h * 0.5D, r.at.f_82481_, 4, 0.4D, h * 0.5D, 0.4D, 0.0D);
            level.m_8767_(ParticleTypes.f_123796_, r.at.f_82479_, r.at.f_82480_, r.at.f_82481_, 2, 0.5D, 0.0D, 0.5D, 0.01D);
            if (r.age < RISE) {
                continue;
            }
            it.remove();
            ServerPlayer soulPlayer = level.m_7654_().m_6846_().m_11259_(r.soul.id());
            if (soulPlayer != null && soulPlayer != r.p && r.p.m_20148_().equals(masterOf(soulPlayer, SOUL_TAG))) {
                reanimate(r.p, soulPlayer, r.at);
            } else {
                raiseMob(level, r);
            }
            level.m_8767_(PAPER, r.at.f_82479_, r.at.f_82480_ + 1.0D, r.at.f_82481_, 60, 0.4D, 0.9D, 0.4D, 0.05D);
            NinjaNet.shake(r.p, 0.8F);
        }
        MinecraftServer server = event.getServer();
        if (server.m_129921_() % 20 == 0) {
            checkSouls(server);
        }
        for (Iterator<Map.Entry<ServerPlayer, Crumbled>> ci = CRUMBLED.entrySet().iterator(); ci.hasNext(); ) {
            Map.Entry<ServerPlayer, Crumbled> e = ci.next();
            ServerPlayer p = e.getKey();
            Crumbled c = e.getValue();
            if (p.m_9232_() || !isEdo(p)) {
                ci.remove();
                continue;
            }
            ServerLevel level = (ServerLevel) p.m_9236_();
            level.m_8767_(ASH, c.at().f_82479_, c.at().f_82480_ + 0.8D, c.at().f_82481_, 3, 0.3D, 0.5D, 0.3D, 0.0D);
            if (level.m_46467_() >= c.until()) {
                ci.remove();
                rebuild(p, c.at());
            }
        }
    }

    /** The old way: a Reanimated mob in their skin and armor. */
    private static void raiseMob(ServerLevel level, Rising r) {
        Reanimated body = REANIMATED.get().m_20615_(level);
        if (body == null) {
            return;
        }
        body.setup(r.soul.id(), r.p);
        body.m_7678_(r.at.f_82479_, r.at.f_82480_, r.at.f_82481_, r.p.m_146908_() + 180.0F, 0.0F);
        for (int i = 0; i < SLOTS.length; i++) {
            body.m_8061_(SLOTS[i], r.soul.gear()[i].m_41777_());
            body.m_21409_(SLOTS[i], 0.0F);
        }
        body.m_6593_(Component.m_237113_("Reanimated " + r.soul.name()).m_130940_(ChatFormatting.GRAY));
        body.m_20340_(true);
        level.m_7967_(body);
        LOG.info("Edo Tensei: {} raised {} (Reanimated)", r.p.m_7755_().getString(), r.soul.name());
    }

    /** The player themself, back on your side as an Edo Tensei body. */
    private static void reanimate(ServerPlayer master, ServerPlayer p, Vec3 at) {
        CompoundTag soul = p.getPersistentData().m_128469_(SOUL_TAG);
        int mode = soul.m_128441_("mode") ? soul.m_128451_("mode") : GameType.SURVIVAL.m_46392_();
        p.getPersistentData().m_128473_(SOUL_TAG);
        CompoundTag edo = new CompoundTag();
        edo.m_128362_("master", master.m_20148_());
        edo.m_128405_("mode", mode);
        edo.m_128359_("team", Teams.joinTeamOf(master, p));
        p.getPersistentData().m_128365_(EDO_TAG, edo);
        GameType back = GameType.m_46393_(mode);
        p.m_143403_(back == GameType.SPECTATOR ? GameType.SURVIVAL : back);
        p.m_8999_((ServerLevel) master.m_9236_(), at.f_82479_, at.f_82480_, at.f_82481_, master.m_146908_() + 180.0F, 0.0F);
        p.m_21153_(p.m_21233_());
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        chakra.set(chakra.getMax());
        syncEdo(p.m_9236_().m_7654_());
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 50, 15));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("fighting for " + master.m_7755_().getString()
                + " - infinite chakra, you rebuild when killed").m_130940_(ChatFormatting.GRAY)));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("REANIMATED").m_130944_(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD)));
        LOG.info("Edo Tensei: {} reanimated {}", master.m_7755_().getString(), p.m_7755_().getString());
    }

    /** Edo Tensei bodies: infinite chakra, health rebuilding, a little ash. */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer p)
                || !isEdo(p) || CRUMBLED.containsKey(p)) {
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (chakra.getAmount() < chakra.getMax()) {
            chakra.set(chakra.getMax());
        }
        if (p.f_19797_ % REGEN_EVERY == 0 && p.m_21223_() < p.m_21233_()) {
            p.m_5634_(REGEN);
            ((ServerLevel) p.m_9236_()).m_8767_(ASH, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 2, 0.3D, 0.5D, 0.3D, 0.0D);
        }
    }

    /** Killed, an Edo Tensei body crumbles to ash and rebuilds where it fell. */
    private static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !isEdo(p) || KO.bypass) {
            return;
        }
        event.setCanceled(true);
        p.m_21153_(p.m_21233_());
        if (CRUMBLED.containsKey(p)) {
            return;
        }
        Vec3 at = p.m_20182_();
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(ASH, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 80, 0.4D, 0.9D, 0.4D, 0.05D);
        level.m_8767_(PAPER, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 40, 0.4D, 0.9D, 0.4D, 0.05D);
        p.m_143403_(GameType.SPECTATOR);
        CRUMBLED.put(p, new Crumbled(at, level.m_46467_() + CRUMBLE));
        p.m_5661_(Component.m_237113_("Your body crumbled - rebuilding...").m_130940_(ChatFormatting.GRAY), true);
        LOG.info("Edo Tensei: {} crumbled", p.m_7755_().getString());
    }

    private static void rebuild(ServerPlayer p, Vec3 at) {
        CompoundTag edo = p.getPersistentData().m_128469_(EDO_TAG);
        GameType back = GameType.m_46393_(edo.m_128451_("mode"));
        p.m_143403_(back == GameType.SPECTATOR ? GameType.SURVIVAL : back);
        p.m_8999_((ServerLevel) p.m_9236_(), at.f_82479_, at.f_82480_, at.f_82481_, p.m_146908_(), p.m_146909_());
        p.m_21153_(p.m_21233_());
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(PAPER, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 60, 0.4D, 0.9D, 0.4D, 0.05D);
        p.m_5661_(Component.m_237113_("Rebuilt").m_130940_(ChatFormatting.DARK_GREEN), true);
    }

    /** An Edo Tensei body and its caster can't hurt each other. */
    private static void onAttacked(LivingAttackEvent event) {
        Entity by = event.getSource().m_7639_();
        if (!(by instanceof ServerPlayer attacker) || !(event.getEntity() instanceof ServerPlayer hurt)) {
            return;
        }
        if (mastered(hurt, attacker) || mastered(attacker, hurt)) {
            event.setCanceled(true);
        }
    }

    /** Back to themselves: at their respawn point, their own game mode and team. */
    static void release(ServerPlayer p, String why) {
        if (!isEdo(p)) {
            return;
        }
        CompoundTag edo = p.getPersistentData().m_128469_(EDO_TAG);
        p.getPersistentData().m_128473_(EDO_TAG);
        CRUMBLED.remove(p);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(ASH, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 60, 0.4D, 0.9D, 0.4D, 0.05D);
        level.m_8767_(PAPER, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 40, 0.4D, 0.9D, 0.4D, 0.05D);
        Teams.restoreTeam(p, edo.m_128461_("team"));
        backToLife(p, edo.m_128451_("mode"));
        syncEdo(p.m_9236_().m_7654_());
        p.m_5661_(Component.m_237113_(why).m_130940_(ChatFormatting.GREEN), true);
        LOG.info("Edo Tensei: {} released ({})", p.m_7755_().getString(), why);
    }

    /** A held soul goes back to its body: at their respawn point, their own game mode. */
    private static void freeSoul(ServerPlayer p, String why) {
        CompoundTag soul = p.getPersistentData().m_128469_(SOUL_TAG);
        p.getPersistentData().m_128473_(SOUL_TAG);
        backToLife(p, soul.m_128441_("mode") ? soul.m_128451_("mode") : GameType.SURVIVAL.m_46392_());
        p.m_5661_(Component.m_237113_(why).m_130940_(ChatFormatting.GREEN), true);
        LOG.info("Edo Tensei: soul of {} freed ({})", p.m_7755_().getString(), why);
    }

    private static void backToLife(ServerPlayer p, int mode) {
        GameType back = GameType.m_46393_(mode);
        p.m_143403_(back == GameType.SPECTATOR ? GameType.SURVIVAL : back);
        MinecraftServer server = p.m_9236_().m_7654_();
        ServerLevel level = server.m_129880_(p.m_8963_());
        BlockPos pos = p.m_8961_();
        // A bed or anchor: stand on top of it; the world spawn is already where you stand.
        double up = 1.0D;
        if (level == null || pos == null) {
            level = server.m_129783_();
            pos = level.m_220360_();
            up = 0.1D;
        }
        p.m_8999_(level, pos.m_123341_() + 0.5D, pos.m_123342_() + up, pos.m_123343_() + 0.5D, p.m_146908_(), 0.0F);
        p.m_21153_(p.m_21233_());
    }

    /** Souls whose time is up, or whose caster is gone, go back; so do bodies whose caster is gone. */
    private static void checkSouls(MinecraftServer server) {
        for (ServerPlayer p : new ArrayList<>(server.m_6846_().m_11314_())) {
            check(server, p);
        }
    }

    private static void check(MinecraftServer server, ServerPlayer p) {
        if (p.getPersistentData().m_128441_(SOUL_TAG)) {
            CompoundTag soul = p.getPersistentData().m_128469_(SOUL_TAG);
            UUID master = masterOf(p, SOUL_TAG);
            ServerPlayer caster = master == null ? null : server.m_6846_().m_11259_(master);
            if (caster == null) {
                freeSoul(p, "Your soul came back (its holder left)");
            } else if (p.m_9236_().m_46467_() >= soul.m_128454_("until")) {
                Deque<Soul> souls = SOULS_BY_KILLER.get(caster);
                if (souls != null) {
                    souls.removeIf(s -> s.id().equals(p.m_20148_()));
                }
                freeSoul(p, "Your soul came back");
            }
        }
        if (isEdo(p)) {
            UUID master = masterOf(p, EDO_TAG);
            if (master == null || server.m_6846_().m_11259_(master) == null) {
                release(p, "Edo Tensei ended (its caster left)");
            }
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            check(p.m_9236_().m_7654_(), p);
            NinjaNet.edoPlayers(p, edoIds(p.m_9236_().m_7654_()));
        }
    }

    /** A caster leaving lets go of their souls and bodies. */
    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer caster)) {
            return;
        }
        MinecraftServer server = caster.m_9236_().m_7654_();
        for (ServerPlayer p : new ArrayList<>(server.m_6846_().m_11314_())) {
            if (p == caster) {
                continue;
            }
            if (caster.m_20148_().equals(masterOf(p, SOUL_TAG))) {
                freeSoul(p, "Your soul came back (its holder left)");
            }
            if (mastered(p, caster)) {
                release(p, "Edo Tensei ended (its caster left)");
            }
        }
        SOULS_BY_KILLER.remove(caster);
    }

    private static List<UUID> edoIds(MinecraftServer server) {
        List<UUID> ids = new ArrayList<>();
        for (ServerPlayer p : server.m_6846_().m_11314_()) {
            if (isEdo(p)) {
                ids.add(p.m_20148_());
            }
        }
        return ids;
    }

    /** Everyone's client learns who's an Edo Tensei body (for the cracks). */
    private static void syncEdo(MinecraftServer server) {
        List<UUID> ids = edoIds(server);
        for (ServerPlayer p : server.m_6846_().m_11314_()) {
            NinjaNet.edoPlayers(p, ids);
        }
    }
}
