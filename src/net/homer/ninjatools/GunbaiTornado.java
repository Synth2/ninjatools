package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Gunbai Tornado: the barrage key with Madara's gunbai in hand fans out a tornado that creeps along the ground, homes
 * in on the nearest enemy, rips up real blocks and spins anyone close up its funnel, throwing them out of the top.
 * Any fire jutsu that touches it is swallowed and it becomes a bigger, longer fire tornado that burns the ground.
 * Rocks are block displays animated like Planetoid's. Logged as "[ninjatools/tornado]".
 *
 * SRG names: m_8767_ sendParticles, m_8624_ sendParticles (one player, force), m_6907_ players, m_6924_ getHeight,
 * m_8055_ getBlockState, m_46597_ setBlockAndUpdate, m_46796_ levelEvent, m_49956_ Block.getId, m_6674_ swing,
 * m_20256_ setDeltaMovement, m_20182_ position, m_20363_ hasPassenger, m_20254_ setSecondsOnFire, m_146870_ discard,
 * f_19864_ hurtMarked, f_19802_ invulnerableTime, m_60795_ isAir, m_49966_ defaultBlockState.
 */
final class GunbaiTornado {
    private static final Logger LOG = LogManager.getLogger("ninjatools/tornado");
    private static final long COOLDOWN = 400L;
    private static final double CHAKRA_SHARE = 0.15D;
    private static final int LIFE = 200;
    private static final int FIRE_EXTRA_LIFE = 100;
    static final double HEIGHT = 24.0D;
    private static final double BASE_RADIUS = 1.5D;
    private static final double GROWTH = 0.33D;
    private static final double FIRE_SCALE = 1.35D;
    private static final double SPEED = 0.28D;
    private static final double HOMING_RANGE = 24.0D;
    private static final double HOMING_TURN = 0.08D;
    private static final double PULL_MARGIN = 3.0D;
    private static final int HIT_EVERY = 10;
    private static final float WIND_DAMAGE = 25.0F;
    private static final float FIRE_DAMAGE = 50.0F;
    private static final int BURN_SECONDS = 6;
    private static final int MAX_ROCKS = 36;
    private static final float ROCK_SCALE = 0.9F;
    private static final int ROCK_STEP = 2;
    /** Debris particles a tick (the funnel itself is drawn on the client, TornadoClient). */
    private static final int POINTS = 8;
    /** How fast it turns, radians a tick (the client draws it turning the same). */
    static final double SPIN = 0.45D;
    private static final double SEEN_FROM = 96.0D;

    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    private static final List<Storm> STORMS = new ArrayList<>();

    private GunbaiTornado() {
    }

    private static final class Rock {
        final Display.BlockDisplay e;
        final BlockState state;
        double angle;
        double height;

        Rock(Display.BlockDisplay e, BlockState state, double angle) {
            this.e = e;
            this.state = state;
            this.angle = angle;
        }
    }

    private static final class Storm {
        final ServerLevel level;
        final ServerPlayer by;
        final Vec3 anchor;
        final List<Rock> rocks = new ArrayList<>();
        final Map<LivingEntity, Long> thrown = new HashMap<>();
        double x;
        double y;
        double z;
        Vec3 dir;
        double spin;
        double scale = 1.0D;
        int age;
        int life = LIFE;
        boolean fire;
        int hits;
        final int id = ++nextId;

        Storm(ServerPlayer by, Vec3 start, Vec3 dir) {
            this.level = by.m_284548_();
            this.by = by;
            this.anchor = start;
            this.x = start.f_82479_;
            this.y = start.f_82480_;
            this.z = start.f_82481_;
            this.dir = dir;
        }

        double height() {
            return HEIGHT * scale;
        }

        double radius(double h) {
            return GunbaiTornado.radius(h, scale);
        }
    }

    /** The funnel's radius at height h (blocks above its foot), for a tornado of this scale. */
    static double radius(double h, double scale) {
        return (BASE_RADIUS + h * GROWTH) * scale;
    }

    private static int nextId;

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(GunbaiTornado::onServerTick);
    }

    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void cast(ServerPlayer p) {
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            p.m_5661_(Component.m_237113_("Gunbai Tornado: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (!chakra.consume(chakra.getMax() * CHAKRA_SHARE)) {
            p.m_5661_(Component.m_237113_("Not enough chakra").m_130940_(ChatFormatting.RED), true);
            return;
        }
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Gunbai Tornado", COOLDOWN);
        p.m_6674_(InteractionHand.MAIN_HAND);
        Vec3 look = p.m_20154_();
        Vec3 dir = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        dir = dir.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : dir.m_82541_();
        STORMS.add(new Storm(p, p.m_20182_().m_82549_(dir.m_82490_(4.0D)), dir));
        p.m_9236_().m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11886_, SoundSource.PLAYERS, 1.5F, 1.4F);
        p.m_5661_(Component.m_237113_("GUNBAI TORNADO").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        LOG.info("{} cast a tornado", p.m_7755_().getString());
    }

    /** One that forms on its own, for Catastrophe. */
    static void spawn(ServerPlayer by, Vec3 at, Vec3 dir) {
        STORMS.add(new Storm(by, at, dir));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Iterator<Storm> it = STORMS.iterator(); it.hasNext();) {
            Storm s = it.next();
            if (!s.by.m_6084_() || s.by.m_284548_() != s.level || s.age >= s.life) {
                end(s);
                it.remove();
            } else {
                tick(s);
            }
        }
    }

    private static void tick(Storm s) {
        s.age++;
        s.spin += SPIN;
        walk(s);
        if (s.age % 2 == 0) {
            checkFire(s);
        }
        spinEntities(s);
        if (s.rocks.size() < MAX_ROCKS && s.age % 3 == 0) {
            rip(s);
        }
        if (s.age % ROCK_STEP == 0) {
            tickRocks(s);
        }
        if (s.fire && s.age % 3 == 0) {
            burnGround(s);
        }
        draw(s);
        if (s.age % 20 == 1) {
            s.level.m_6263_(null, s.x, s.y, s.z, SoundEvents.f_11886_, SoundSource.PLAYERS, 3.0F, 0.6F);
            if (s.fire) {
                s.level.m_6263_(null, s.x, s.y, s.z, SoundEvents.f_11705_, SoundSource.PLAYERS, 2.0F, 0.5F);
            }
        }
    }

    /** Towards the nearest enemy if there is one, stepping up and down with the ground. */
    private static void walk(Storm s) {
        LivingEntity near = null;
        double best = HOMING_RANGE * HOMING_RANGE;
        AABB box = new AABB(s.x, s.y, s.z, s.x, s.y, s.z).m_82400_(HOMING_RANGE);
        for (LivingEntity e : s.level.m_45976_(LivingEntity.class, box)) {
            double d = e.m_20275_(s.x, s.y, s.z);
            if (hittable(s, e) && d < best) {
                best = d;
                near = e;
            }
        }
        if (near != null) {
            Vec3 to = new Vec3(near.m_20185_() - s.x, 0.0D, near.m_20189_() - s.z);
            if (to.m_82556_() > 0.25D) {
                s.dir = s.dir.m_82490_(1.0D - HOMING_TURN).m_82549_(to.m_82541_().m_82490_(HOMING_TURN)).m_82541_();
            }
        }
        s.x += s.dir.f_82479_ * SPEED;
        s.z += s.dir.f_82481_ * SPEED;
        BlockPos at = BlockPos.m_274561_(s.x, s.y, s.z);
        if (!s.level.m_8055_(at).m_60795_()) {
            s.y += 1.0D;
        } else {
            for (int i = 0; i < 2 && s.level.m_8055_(BlockPos.m_274561_(s.x, s.y - 1.0D, s.z)).m_60795_(); i++) {
                s.y -= 1.0D;
            }
        }
    }

    private static boolean hittable(Storm s, LivingEntity e) {
        return e != s.by && e.m_6084_() && !e.m_20363_(s.by) && !s.by.m_7307_(e);
    }

    /** Any fire jutsu touching the funnel is swallowed, and the tornado catches. */
    private static void checkFire(Storm s) {
        double r = s.radius(s.height()) + 2.0D;
        AABB box = new AABB(s.x - r, s.y - 2.0D, s.z - r, s.x + r, s.y + s.height() + 2.0D, s.z + r);
        for (Entity e : s.level.m_45933_(null, box)) {
            if (!Elements.isFire(e)) {
                continue;
            }
            double dx = e.m_20185_() - s.x;
            double dz = e.m_20189_() - s.z;
            if (Math.sqrt(dx * dx + dz * dz) > s.radius(e.m_20186_() - s.y) + 2.0D) {
                continue;
            }
            e.m_146870_();
            if (!s.fire) {
                s.fire = true;
                s.scale = FIRE_SCALE;
                s.life += FIRE_EXTRA_LIFE;
                s.level.m_8767_(ParticleTypes.f_123812_, s.x, s.y + 2.0D, s.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                s.level.m_6263_(null, s.x, s.y, s.z, SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 0.6F);
                s.by.m_5661_(Component.m_237113_("FIRE TORNADO").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
                LOG.info("tornado caught fire from {}", e.m_6095_());
            }
        }
    }

    /** Pulled in, spun around the funnel and lifted; out of the top they're thrown clear. */
    private static void spinEntities(Storm s) {
        double top = s.height();
        double reach = s.radius(top) + PULL_MARGIN;
        AABB box = new AABB(s.x - reach, s.y - 1.0D, s.z - reach, s.x + reach, s.y + top + 1.0D, s.z + reach);
        long now = s.level.m_46467_();
        for (LivingEntity e : s.level.m_45976_(LivingEntity.class, box)) {
            Long free = s.thrown.get(e);
            if (!hittable(s, e) || free != null && now < free) {
                continue;
            }
            double h = e.m_20186_() - s.y;
            double dx = e.m_20185_() - s.x;
            double dz = e.m_20189_() - s.z;
            double d = Math.max(0.1D, Math.sqrt(dx * dx + dz * dz));
            double r = s.radius(Math.max(0.0D, h));
            if (h < -1.0D || d > r + PULL_MARGIN) {
                continue;
            }
            double ox = dx / d;
            double oz = dz / d;
            if (h >= top - 3.0D) {
                e.m_20334_(ox * 1.8D, 0.7D, oz * 1.8D);
                e.f_19864_ = true;
                s.thrown.put(e, now + 40L);
                NinjaCombat.trackLaunch(s.by, e);
                continue;
            }
            double in = d > r * 0.7D ? 0.45D : 0.0D;
            e.m_20334_(-oz * 0.6D - ox * in + s.dir.f_82479_ * SPEED, 0.34D, ox * 0.6D - oz * in + s.dir.f_82481_ * SPEED);
            e.f_19864_ = true;
            e.f_19789_ = 0.0F;
            if ((s.age + e.m_19879_()) % HIT_EVERY == 0) {
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(s.by, s.by), PvpMelee.jutsuShare(e, s.fire ? FIRE_DAMAGE : WIND_DAMAGE));
                s.hits++;
                if (s.fire) {
                    e.m_20254_(BURN_SECONDS);
                }
            }
        }
    }

    /** One real block off the ground under the funnel joins the rocks. */
    private static void rip(Storm s) {
        double a = s.level.f_46441_.m_188500_() * (Math.PI * 2.0D);
        double r = s.level.f_46441_.m_188500_() * (s.radius(0.0D) + 2.5D);
        int x = Mth.m_14107_(s.x + Math.cos(a) * r);
        int z = Mth.m_14107_(s.z + Math.sin(a) * r);
        BlockPos pos = new BlockPos(x, s.level.m_6924_(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        BlockState state = s.level.m_8055_(pos);
        if (!Planetoid.takeable(s.level, pos, state)) {
            return;
        }
        Display.BlockDisplay d = EntityType.f_268573_.m_20615_(s.level);
        if (d == null) {
            return;
        }
        s.level.m_46796_(2001, pos, Block.m_49956_(state));
        s.level.m_46597_(pos, Blocks.f_50016_.m_49966_());
        d.m_6034_(s.anchor.f_82479_, s.anchor.f_82480_, s.anchor.f_82481_);
        Rock rock = new Rock(d, state, a);
        CompoundTag tag = d.m_20240_(new CompoundTag());
        tag.m_128365_("block_state", NbtUtils.m_129202_(state));
        tag.m_128365_("transformation", transform(s, rock));
        tag.m_128405_("interpolation_duration", 0);
        tag.m_128405_("start_interpolation", -1);
        d.m_20258_(tag);
        s.level.m_7967_(d);
        s.rocks.add(rock);
    }

    private static void tickRocks(Storm s) {
        for (Rock r : s.rocks) {
            r.angle += 0.75D;
            r.height += 0.6D;
            if (r.height >= s.height()) {
                r.height = 0.0D;
            }
            CompoundTag tag = r.e.m_20240_(new CompoundTag());
            tag.m_128365_("transformation", transform(s, r));
            tag.m_128405_("interpolation_duration", ROCK_STEP);
            tag.m_128405_("start_interpolation", 0);
            r.e.m_20258_(tag);
        }
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) {
            list.m_7614_(list.size(), FloatTag.m_128566_(v));
        }
        return list;
    }

    private static CompoundTag transform(Storm s, Rock r) {
        double radius = s.radius(r.height);
        float half = ROCK_SCALE * 0.5F;
        float x = (float) (s.x + Math.cos(r.angle) * radius - s.anchor.f_82479_) - half;
        float y = (float) (s.y + r.height - s.anchor.f_82480_) - half;
        float z = (float) (s.z + Math.sin(r.angle) * radius - s.anchor.f_82481_) - half;
        CompoundTag tr = new CompoundTag();
        tr.m_128365_("translation", floats(x, y, z));
        tr.m_128365_("left_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        tr.m_128365_("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        tr.m_128365_("scale", floats(ROCK_SCALE, ROCK_SCALE, ROCK_SCALE));
        return tr;
    }

    private static void burnGround(Storm s) {
        double a = s.level.f_46441_.m_188500_() * (Math.PI * 2.0D);
        double r = s.level.f_46441_.m_188500_() * (s.radius(0.0D) + 3.0D);
        int x = Mth.m_14107_(s.x + Math.cos(a) * r);
        int z = Mth.m_14107_(s.z + Math.sin(a) * r);
        BlockPos pos = new BlockPos(x, s.level.m_6924_(Heightmap.Types.WORLD_SURFACE, x, z), z);
        if (s.level.m_8055_(pos).m_60795_() && !s.level.m_8055_(pos.m_7495_()).m_60795_()) {
            s.level.m_46597_(pos, Blocks.f_50083_.m_49966_());
        }
    }

    private static void draw(Storm s) {
        for (ServerPlayer p : s.level.m_6907_()) {
            if (p.m_20275_(s.x, s.y, s.z) > SEEN_FROM * SEEN_FROM) {
                continue;
            }
            NinjaNet.tornado(p, s.id, s.x, s.y, s.z, (float) s.scale, s.fire);
            for (int i = 0; i < POINTS; i++) {
                double f = s.level.f_46441_.m_188500_();
                double h = f * s.height();
                double a = s.spin + h * 0.5D + i % 3 * (Math.PI * 2.0D) / 3.0D;
                double r = s.radius(h) * (0.85D + s.level.f_46441_.m_188500_() * 0.2D);
                ParticleOptions type = !s.fire ? (i % 3 == 0 ? ParticleTypes.f_123759_ : ParticleTypes.f_123796_)
                        : i % 9 == 0 ? ParticleTypes.f_123756_ : i % 4 == 0 ? ParticleTypes.f_123755_ : ParticleTypes.f_123744_;
                s.level.m_8624_(p, type, true, s.x + Math.cos(a) * r, s.y + h, s.z + Math.sin(a) * r, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
    }

    private static void end(Storm s) {
        for (Rock r : s.rocks) {
            double radius = s.radius(r.height);
            s.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, r.state), s.x + Math.cos(r.angle) * radius,
                    s.y + r.height, s.z + Math.sin(r.angle) * radius, 12, 0.3D, 0.3D, 0.3D, 0.1D);
            r.e.m_146870_();
        }
        LOG.info("tornado ended after {} ticks: fire {}, {} rocks, {} hits", s.age, s.fire, s.rocks.size(), s.hits);
    }
}
