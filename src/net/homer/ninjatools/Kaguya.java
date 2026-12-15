package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.narutomod.Chakra;
import net.narutomod.item.ItemRinnegan;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;

/**
 * Kaguya's dimensions, ONLY in Ten Tails stage 3 (user 2026-11-18): holding the Dimension key brings up DimensionWheel;
 * the world you let go on drags everyone within RADIUS into it (data/ninjatools/dimension: flat worlds with their own
 * biome, sky and fog), keeping where they stood around you. Inside, the wheel switches everyone to another world or
 * RETURNs (sneak + the key also returns). No time limit and no cooldown; dropping out of stage 3 sends everyone home.
 * Dimension action values: 0 tap, 1 sneak + tap, 9 return, 10 + world = go there.
 *   Lava: basalt islands in a lava sea (built once per arena); only you resist fire.
 *   Ice: a sheet of ice; everyone else freezes (vanilla powder-snow freezing: slowed, then hurt).
 *   Desert: a sandstorm slows everyone else; you're hidden (invisible) in the dust.
 *   Gravity: everyone else is pinned (no jumping, pulled down, slowed).
 * A player's way home is also saved on them (HOME_TAG), so logging out or a server stop never strands anyone:
 * they're sent back when they next log in. Logged as "[ninjatools/kaguya]".
 *
 * SRG names: m_129880_ MinecraftServer.getLevel, m_129783_ overworld, m_135785_ ResourceKey.create, m_46472_
 * dimension, m_8999_ ServerPlayer.teleportTo(level,...), m_6021_ teleportTo, f_19789_ fallDistance, f_19864_
 * hurtMarked, m_146917_ setTicksFrozen, m_146888_ getTicksFrozen, m_146891_ getTicksRequiredToFreeze, m_7731_ setBlock,
 * m_8055_ getBlockState, m_49966_ defaultBlockState, m_20148_ getUUID, m_146908_/m_146909_ yRot/xRot, m_20184_
 * getDeltaMovement, m_20334_ setDeltaMovement, m_20096_ onGround, m_5833_ isSpectator, m_45976_ getEntitiesOfClass,
 * m_82400_ inflate, m_20194_ getServer, m_220360_ getSharedSpawnPos, CompoundTag m_128359_/m_128347_/m_128350_ put,
 * m_128461_/m_128459_/m_128457_ get, m_128441_ contains, m_128469_ getCompound, m_128365_ put, m_128473_ remove.
 */
final class Kaguya {
    private static final String[] WORLDS = {"kaguya_lava", "kaguya_ice", "kaguya_desert", "kaguya_gravity", "kaguya_tsb"};
    private static final String[] NAMES = {"LAVA", "ICE", "DESERT", "GRAVITY", "A NEW SPACE"};
    private static final int LAVA = 0;
    private static final int ICE = 1;
    private static final int DESERT = 2;
    private static final int GRAVITY = 3;
    /** The 5th (user 2026-11-16): orange cracked ground where the opener's Expansive Truth-Seeking Ball is giant (GiantTsb). */
    private static final int TSB = 4;
    private static final double RADIUS = 15.0D;
    private static final int SWITCH_GAP = 30;
    private static final double CHAKRA_COST = 0.3D;
    /** Dimension action values from DimensionWheel. */
    static final int PICK_RETURN = 9;
    static final int PICK_WORLD = 10;
    /** Every arena's floor is 7 blocks of flat layers, so everyone stands at y 7. */
    private static final int STAND_Y = 7;
    static final int STAND_Y_PUBLIC = STAND_Y;
    /** Arenas of different casts sit this far apart along x. */
    private static final int SLOT_SPACING = 4096;
    private static final String HOME_TAG = "ninjatools_kaguya_home";
    private static final ParticleOptions SAND = new DustParticleOptions(new Vector3f(0.86F, 0.72F, 0.45F), 2.0F);
    private static final ParticleOptions PRESSURE = new DustParticleOptions(new Vector3f(0.25F, 0.05F, 0.35F), 1.5F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/kaguya");

    private static final class Participant {
        final UUID id;
        Entity entity;
        final ResourceKey<Level> home;
        final Vec3 homePos;
        final float yaw;
        final float pitch;

        Participant(Entity e) {
            id = e.m_20148_();
            entity = e;
            home = e.m_9236_().m_46472_();
            homePos = e.m_20182_();
            yaw = e.m_146908_();
            pitch = e.m_146909_();
        }
    }

    private static final class Session {
        final ServerPlayer caster;
        final int slot;
        final List<Participant> all = new ArrayList<>();
        int world;
        int age;
        int switchReady;

        Session(ServerPlayer caster, int slot) {
            this.caster = caster;
            this.slot = slot;
        }

        Vec3 center() {
            return new Vec3(slot * SLOT_SPACING + 0.5D, STAND_Y, 0.5D);
        }
    }

    private static final List<Session> SESSIONS = new ArrayList<>();

    private Kaguya() {
    }

    /** Kaguya's dimensions are a Ten Tails stage 3 power only. */
    static boolean allowed(ServerPlayer p) {
        return TenTailsForms.stage(p) == 3;
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Kaguya::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Kaguya::onLogin);
        // Single player keeps this class between worlds: a session from the closed one must not tick in the next
        // (players have HOME_TAG, onLogin sends them home; 4.306.1).
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStoppingEvent e) -> SESSIONS.clear());
    }

    /** A Rinnegan with the Rinne Sharingan activated (ShinobiCraft's own check). */
    static boolean rinneSharingan(LivingEntity e) {
        return ItemRinnegan.wearingRinnesharingan(e);
    }

    private static boolean inKaguya(Entity e) {
        ResourceLocation id = e.m_9236_().m_46472_().m_135782_();
        return "ninjatools".equals(id.m_135827_()) && id.m_135815_().startsWith("kaguya_");
    }

    private static ServerLevel level(MinecraftServer server, int world) {
        return server.m_129880_(ResourceKey.m_135785_(Registries.f_256858_, new ResourceLocation("ninjatools", WORLDS[world])));
    }

    private static Session castBy(ServerPlayer p) {
        for (Session s : SESSIONS) {
            if (s.caster == p) {
                return s;
            }
        }
        return null;
    }

    private static boolean taken(Entity e) {
        for (Session s : SESSIONS) {
            for (Participant pt : s.all) {
                if (pt.entity == e) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whoever opened a Kaguya dimension, standing in its 5th world (where their Expansive ball is the giant one). */
    static boolean openerInTsb(ServerPlayer p) {
        Session s = castBy(p);
        return s != null && s.world == TSB && p.m_9236_() == level(p.m_20194_(), TSB);
    }

    /** Ends the caster's dimension now (the giant ball landed). */
    static void endFor(ServerPlayer caster, String why) {
        Session s = castBy(caster);
        if (s != null) {
            end(s, why);
            SESSIONS.remove(s);
        }
    }

    /** The Dimension key / wheel (values in the class comment). */
    static void key(ServerPlayer p, float value) {
        int pick = value > PICK_RETURN - 0.5F ? Math.round(value) : -1;
        boolean sneaking = pick < 0 && value > 0.5F;
        Session s = castBy(p);
        if (s != null) {
            if (sneaking || pick == PICK_RETURN) {
                end(s, "ended");
                SESSIONS.remove(s);
            } else if (pick >= PICK_WORLD && pick < PICK_WORLD + WORLDS.length) {
                switchTo(s, pick - PICK_WORLD);
            } else {
                hint(p);
            }
            return;
        }
        if (!allowed(p)) {
            p.m_5661_(Component.m_237113_("Kaguya's dimensions: Ten Tails stage 3 only").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (inKaguya(p) || taken(p)) {
            return;
        }
        if (pick < PICK_WORLD || pick >= PICK_WORLD + WORLDS.length) {
            hint(p);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * CHAKRA_COST;
        if (chakra.getAmount() < cost) {
            p.m_5661_(Component.m_237113_("Not enough chakra").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        ServerLevel lava = level(p.m_20194_(), LAVA);
        if (lava == null) {
            LOG.error("Dimension ninjatools:{} is missing (datapack not loaded?)", WORLDS[LAVA]);
            return;
        }
        chakra.set(chakra.getAmount() - cost);
        start(p, pick - PICK_WORLD);
    }

    private static void hint(ServerPlayer p) {
        p.m_5661_(Component.m_237113_("Hold the Dimension key to pick a world").m_130940_(ChatFormatting.GRAY), true);
    }

    private static void start(ServerPlayer p, int world) {
        int slot = 0;
        while (true) {
            boolean used = false;
            for (Session s : SESSIONS) {
                used |= s.slot == slot;
            }
            if (!used) {
                break;
            }
            slot++;
        }
        Session s = new Session(p, slot);
        s.world = world;
        Vec3 origin = p.m_20182_();
        s.all.add(new Participant(p));
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82400_(RADIUS))) {
            if (e == p || !e.m_6084_() || !(e instanceof Player || e instanceof Mob) || (e instanceof Player pl && pl.m_5833_())
                    || e.m_20182_().m_82554_(origin) > RADIUS || taken(e)) {
                continue;
            }
            s.all.add(new Participant(e));
        }
        for (Participant pt : s.all) {
            if (pt.entity instanceof ServerPlayer sp) {
                saveHome(sp, pt);
            }
        }
        SESSIONS.add(s);
        // Offsets from you are kept from where everyone stood.
        List<Vec3> offsets = new ArrayList<>();
        for (Participant pt : s.all) {
            offsets.add(flat(pt.entity.m_20182_().m_82546_(origin)));
        }
        ServerLevel dest = level(p.m_20194_(), s.world);
        arrive(s, dest, offsets);
        LOG.info("Kaguya: {} took {} into {}", p.m_7755_().getString(), s.all.size() - 1, WORLDS[s.world]);
    }

    /** Horizontal offset, at most RADIUS long. */
    private static Vec3 flat(Vec3 v) {
        Vec3 h = new Vec3(v.f_82479_, 0.0D, v.f_82481_);
        double len = h.m_82553_();
        return len > RADIUS ? h.m_82490_(RADIUS / len) : h;
    }

    private static void switchTo(Session s, int world) {
        if (s.age < s.switchReady || world == s.world) {
            return;
        }
        if (GiantTsb.active(s.caster)) {
            s.caster.m_5661_(Component.m_237113_("Not while the Truth-Seeking Ball is falling").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        s.switchReady = s.age + SWITCH_GAP;
        ServerLevel from = level(s.caster.m_20194_(), s.world);
        s.world = world;
        Vec3 center = s.center();
        List<Vec3> offsets = new ArrayList<>();
        for (Participant pt : s.all) {
            offsets.add(flat(pt.entity.m_20182_().m_82546_(center)));
        }
        arrive(s, level(s.caster.m_20194_(), s.world), offsets, from);
        LOG.info("Kaguya: switched to {}", WORLDS[s.world]);
    }

    private static void arrive(Session s, ServerLevel dest, List<Vec3> offsets) {
        arrive(s, dest, offsets, null);
    }

    /** Everyone (still alive, and still in the old world if there is one) to the arena, keeping their offsets. */
    private static void arrive(Session s, ServerLevel dest, List<Vec3> offsets, ServerLevel from) {
        Vec3 center = s.center();
        if (s.world == LAVA) {
            buildIslands(dest, center, s.slot);
        } else if (s.world == TSB) {
            buildCracks(dest, center, s.slot);
        }
        for (int i = 0; i < s.all.size(); i++) {
            Participant pt = s.all.get(i);
            Entity e = pt.entity;
            if (e.m_213877_() || !e.m_6084_() || (from != null && e.m_9236_() != from)) {
                continue;
            }
            Vec3 at = center.m_82549_(offsets.get(i));
            if (s.world == LAVA) {
                island(dest, BlockPos.m_274561_(at.f_82479_, 0.0D, at.f_82481_), 2);
            }
            // Everyone faces you (you face the way you were facing).
            float yaw = e == s.caster ? e.m_146908_() : yawTowards(at, center);
            teleport(pt, dest, at, yaw, 0.0F);
        }
        Component title = Component.m_237113_(NAMES[s.world]).m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD);
        for (Participant pt : s.all) {
            if (pt.entity instanceof ServerPlayer sp && sp.m_9236_() == dest) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 25, 8));
                sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_(sp == s.caster
                        ? "Hold the Dimension key: another world or return" : "Kaguya's dimension").m_130940_(ChatFormatting.GRAY)));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
                NinjaNet.shake(sp, 1.0F);
            }
        }
        NinjaCombat.scSound(s.caster, "genjutsu", SoundEvents.f_12317_, 1.5F, 0.5F);
    }

    private static float yawTowards(Vec3 from, Vec3 to) {
        return (float) (Math.toDegrees(Math.atan2(to.f_82481_ - from.f_82481_, to.f_82479_ - from.f_82479_)) - 90.0D);
    }

    private static void teleport(Participant pt, ServerLevel dest, Vec3 at, float yaw, float pitch) {
        Entity e = pt.entity;
        e.f_19789_ = 0.0F;
        if (e instanceof ServerPlayer sp) {
            sp.m_8999_(dest, at.f_82479_, at.f_82480_, at.f_82481_, yaw, pitch);
            return;
        }
        if (e.m_9236_() == dest) {
            e.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
            return;
        }
        Entity moved = e.changeDimension(dest, new ITeleporter() {
            @Override
            public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                return new PortalInfo(at, Vec3.f_82478_, yaw, pitch);
            }

            @Override
            public Entity placeEntity(Entity entity, ServerLevel currentWorld, ServerLevel destWorld, float y,
                                      Function<Boolean, Entity> repositionEntity) {
                return repositionEntity.apply(false);
            }
        });
        if (moved != null) {
            pt.entity = moved;
        }
    }

    /** The 5th world's cracked earth (the manga panel): dark crack lines over the red sand round the arena, built once. */
    private static void buildCracks(ServerLevel level, Vec3 center, int slot) {
        BlockPos mark = BlockPos.m_274561_(center.f_82479_, 1.0D, center.f_82481_);
        net.minecraft.world.level.block.state.BlockState marker = FallsOfTruth.parse("minecraft:black_concrete");
        if (level.m_8055_(mark).m_60713_(marker.m_60734_())) {
            return;
        }
        net.minecraft.world.level.block.state.BlockState crack = FallsOfTruth.parse("minecraft:brown_terracotta");
        net.minecraft.world.level.block.state.BlockState deep = FallsOfTruth.parse("minecraft:packed_mud");
        Random r = new Random(slot * 131L + 5L);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int y = STAND_Y - 1;
        for (int i = 0; i < 320; i++) {
            double a = r.nextDouble() * Math.PI * 2.0D, d = r.nextDouble() * 170.0D;
            double x = center.f_82479_ + Math.cos(a) * d, z = center.f_82481_ + Math.sin(a) * d;
            double dir = r.nextDouble() * Math.PI * 2.0D;
            int len = 8 + r.nextInt(26);
            for (int k = 0; k < len; k++) {
                level.m_7731_(pos.m_122178_((int) Math.floor(x), y, (int) Math.floor(z)), k % 7 == 3 ? deep : crack, 2);
                dir += (r.nextDouble() - 0.5D) * 0.7D;
                x += Math.cos(dir);
                z += Math.sin(dir);
            }
        }
        level.m_7731_(mark, marker, 2);
    }

    /** The lava sea's islands around an arena's center, built the first time (a magma block under the middle marks it). */
    private static void buildIslands(ServerLevel level, Vec3 center, int slot) {
        BlockPos mark = BlockPos.m_274561_(center.f_82479_, 1.0D, center.f_82481_);
        if (level.m_8055_(mark).m_60713_(Blocks.f_50450_)) {
            return;
        }
        island(level, mark, 5);
        Random r = new Random(slot * 31L + 7L);
        for (int i = 0; i < 18; i++) {
            double a = r.nextDouble() * Math.PI * 2.0D;
            double d = 8.0D + r.nextDouble() * 22.0D;
            island(level, mark.m_7918_((int) (Math.cos(a) * d), 0, (int) (Math.sin(a) * d)), 2 + r.nextInt(3));
        }
        level.m_7731_(mark, Blocks.f_50450_.m_49966_(), 2);
    }

    /** A round basalt island, top at the standing height, if there's lava there. */
    private static void island(ServerLevel level, BlockPos at, int radius) {
        BlockState body = Blocks.f_50137_.m_49966_();
        BlockState top = Blocks.f_50730_.m_49966_();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius + 1) {
                    continue;
                }
                for (int y = 1; y < STAND_Y; y++) {
                    BlockPos p = new BlockPos(at.m_123341_() + dx, y, at.m_123343_() + dz);
                    if (y == 1 && dx == 0 && dz == 0 && level.m_8055_(p).m_60713_(Blocks.f_50450_)) {
                        continue;
                    }
                    level.m_7731_(p, y == STAND_Y - 1 ? top : body, 2);
                }
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) {
            return;
        }
        Iterator<Session> it = SESSIONS.iterator();
        while (it.hasNext()) {
            Session s = it.next();
            s.age++;
            if (s.caster.m_213877_() || !s.caster.m_6084_()) {
                end(s, "caster gone");
                it.remove();
                continue;
            }
            if (!allowed(s.caster)) {
                end(s, "the caster left Ten Tails stage 3");
                it.remove();
                continue;
            }
            if (!inKaguya(s.caster)) {
                // Left by another teleport (Kamui, Flying Thunder God, /tp...): the others come home too (4.306.1).
                end(s, "the caster left Kaguya's dimensions");
                it.remove();
                continue;
            }
            tickWorld(s);
        }
    }

    private static void tickWorld(Session s) {
        ServerLevel level = level(s.caster.m_20194_(), s.world);
        for (Participant pt : s.all) {
            if (!(pt.entity instanceof LivingEntity e) || e.m_213877_() || !e.m_6084_() || e.m_9236_() != level) {
                continue;
            }
            boolean caster = e == s.caster;
            switch (s.world) {
                case LAVA -> {
                    if (caster) {
                        e.m_7292_(new MobEffectInstance(MobEffects.f_19607_, 40, 0, false, false));
                    } else if (s.age % 6 == 0) {
                        level.m_8767_(ParticleTypes.f_123756_, e.m_20185_(), STAND_Y, e.m_20189_(), 2, 3.0D, 0.0D, 3.0D, 0.0D);
                    }
                }
                case ICE -> {
                    if (caster) {
                        e.m_146917_(0);
                    } else {
                        // Vanilla thaws 2 a tick outside powder snow, so this freezes 3 a tick: fully frozen in ~2.5s.
                        e.m_146917_(Math.min(e.m_146888_() + 5, e.m_146891_() + 40));
                        if (s.age % 4 == 0) {
                            level.m_8767_(ParticleTypes.f_175821_, e.m_20185_(), e.m_20186_() + 1.0D, e.m_20189_(), 3, 0.4D, 0.5D, 0.4D, 0.01D);
                        }
                    }
                }
                case DESERT -> {
                    if (caster) {
                        e.m_7292_(new MobEffectInstance(MobEffects.f_19609_, 30, 0, false, false));
                    } else {
                        if (s.age % 10 == 0) {
                            e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 1, false, false));
                        }
                        level.m_8767_(SAND, e.m_20185_(), e.m_20186_() + 1.0D, e.m_20189_(), 6, 2.0D, 1.0D, 2.0D, 0.0D);
                    }
                }
                case GRAVITY -> {
                    if (!caster) {
                        if (s.age % 10 == 0) {
                            e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 30, 2, false, false));
                            // Negative jump boost: no jumping at all.
                            e.m_7292_(new MobEffectInstance(MobEffects.f_19603_, 30, -6, false, false));
                        }
                        Vec3 v = e.m_20184_();
                        if (!e.m_20096_() || v.f_82480_ > 0.0D) {
                            e.m_20334_(v.f_82479_, Math.min(v.f_82480_, -0.6D), v.f_82481_);
                            e.f_19864_ = true;
                        }
                        if (s.age % 5 == 0) {
                            level.m_8767_(PRESSURE, e.m_20185_(), e.m_20186_() + 0.1D, e.m_20189_(), 8, 0.6D, 0.0D, 0.6D, 0.0D);
                        }
                    }
                }
                default -> {
                }
            }
        }
    }

    /** Everyone still alive goes back where they came from. */
    private static void end(Session s, String why) {
        GiantTsb.cancel(s.caster);
        MinecraftServer server = s.caster.m_20194_();
        for (Participant pt : s.all) {
            Entity e = pt.entity;
            if (e.m_213877_() || !e.m_6084_()) {
                continue;
            }
            if (!inKaguya(e)) {
                // Already got out some other way: leave them where they are (4.306.1).
                if (e instanceof ServerPlayer sp) {
                    sp.getPersistentData().m_128473_(HOME_TAG);
                }
                continue;
            }
            ServerLevel home = server.m_129880_(pt.home);
            teleport(pt, home != null ? home : server.m_129783_(), pt.homePos, pt.yaw, pt.pitch);
            if (pt.entity instanceof ServerPlayer sp) {
                sp.getPersistentData().m_128473_(HOME_TAG);
                sp.m_146917_(0);
            }
        }
        LOG.info("Kaguya: back home ({})", why);
    }

    private static void saveHome(ServerPlayer p, Participant pt) {
        CompoundTag t = new CompoundTag();
        t.m_128359_("dim", pt.home.m_135782_().toString());
        t.m_128347_("x", pt.homePos.f_82479_);
        t.m_128347_("y", pt.homePos.f_82480_);
        t.m_128347_("z", pt.homePos.f_82481_);
        t.m_128350_("yaw", pt.yaw);
        t.m_128350_("pitch", pt.pitch);
        p.getPersistentData().m_128365_(HOME_TAG, t);
    }

    /** Logged back in with a way home saved (logged out or the server stopped mid-jutsu): go home now. */
    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        for (Session s : SESSIONS) {
            s.all.removeIf(pt -> pt.id.equals(p.m_20148_()));
        }
        CompoundTag data = p.getPersistentData();
        MinecraftServer server = p.m_20194_();
        if (data.m_128441_(HOME_TAG) && !inKaguya(p)) {
            // Saved a way home but already out of Kaguya's dimensions: nothing to do (4.306.1).
            data.m_128473_(HOME_TAG);
        } else if (data.m_128441_(HOME_TAG)) {
            CompoundTag t = data.m_128469_(HOME_TAG);
            ServerLevel home = server.m_129880_(ResourceKey.m_135785_(Registries.f_256858_, new ResourceLocation(t.m_128461_("dim"))));
            data.m_128473_(HOME_TAG);
            p.m_146917_(0);
            p.m_8999_(home != null ? home : server.m_129783_(), t.m_128459_("x"), t.m_128459_("y"), t.m_128459_("z"),
                    t.m_128457_("yaw"), t.m_128457_("pitch"));
            LOG.info("Kaguya: {} sent home on login", p.m_7755_().getString());
        } else if (inKaguya(p)) {
            ServerLevel overworld = server.m_129783_();
            BlockPos spawn = overworld.m_220360_();
            p.m_8999_(overworld, spawn.m_123341_() + 0.5D, spawn.m_123342_(), spawn.m_123343_() + 0.5D, 0.0F, 0.0F);
        }
    }
}
