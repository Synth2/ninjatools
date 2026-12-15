package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.narutomod.Chakra;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.ToDoubleFunction;

/**
 * Isshiki's Kokugan (Boruto.KOKUGAN), its moves rebuilt from the BorutoMod Addon's:
 * - You can fly while wearing it (ShinobiCraft's Flight effect).
 * - Jutsu 1, Sukunahikona: whoever you're aiming at (SHRINK_RANGE) shrinks to SHRINK_SCALE for SHRINK_TICKS: tiny
 *   hitbox, slowed, their hits do SHRINK_SCALE as much. Aiming at no one shrinks (or unshrinks) yourself: tiny and
 *   hard to hit. Their size is sent to every client (NinjaNet.shrink, BorutoClient draws them small) and their hitbox
 *   follows on both sides (EntityEvent.Size).
 * - Jutsu 2, Daikokuten: a giant cube (the addon's texture, block ninjatools:daikokuten, as a block display CUBE
 *   blocks wide) appears high over the spot you aim at and slams down; everyone under it is crushed.
 * - Jutsu 3, Samidare: black stakes fly from behind you at where you aim and pin whoever they hit (slowed). Sneaking:
 *   stakes burst up out of the ground there instead and throw people up.
 * Each move costs a share of your max chakra and has a cooldown. Player targets take the damage scaled like any
 * ShinobiCraft jutsu (PvpMelee.jutsuShare). The game log gets a "[ninjatools/kokugan]" line per move.
 *
 * SRG names: m_45547_ clip, m_82425_ getBlockPos, m_82450_ getLocation, m_6662_ getType, f_268573_ BLOCK_DISPLAY,
 * m_20615_ create, m_6034_ setPos, m_20240_ saveWithoutId, m_20258_ load, m_7967_ addFreshEntity, m_146870_ discard,
 * m_19880_ getTags, m_20049_ addTag, m_129202_ NbtUtils.writeBlockState, m_49966_ defaultBlockState, f_50505_
 * BLACK_CONCRETE, m_6210_ refreshDimensions, m_20388_ EntityDimensions.scale, m_142582_ hasLineOfSight, m_7292_
 * addEffect, f_19597_ MOVEMENT_SLOWDOWN, m_8767_ sendParticles, f_123813_ EXPLOSION, f_123812_ EXPLOSION_EMITTER,
 * f_123814_ BLOCK, f_123766_ SWEEP_ATTACK, f_123796_ CLOUD, f_123762_ SMOKE, f_11668_ ANVIL_LAND, f_11913_
 * GENERIC_EXPLODE, f_12317_ PLAYER_ATTACK_SWEEP, m_6263_ playSound, m_5776_ isClientSide, f_19853_ level.
 */
final class Kokugan {
    private static final float SHRINK_SCALE = 0.3F;
    private static final int SHRINK_TICKS = 200;
    private static final int SELF_SHRINK_TICKS = 1200;
    private static final double SHRINK_RANGE = 24.0D;
    private static final double AIM = 0.97D;
    private static final double SHRINK_CHAKRA = 0.10D;
    private static final long SHRINK_COOLDOWN = 300L;

    private static final double CUBE_RANGE = 40.0D;
    private static final float CUBE = 5.0F;
    private static final float CUBE_HEIGHT = 14.0F;
    private static final int CUBE_FALL = 8;
    private static final int CUBE_STAY = 60;
    private static final float CUBE_DAMAGE = 220.0F;
    private static final double CUBE_CHAKRA = 0.15D;
    private static final long CUBE_COOLDOWN = 200L;

    private static final double SPEAR_RANGE = 40.0D;
    private static final int SPEARS = 8;
    private static final double SPEAR_SPEED = 2.0D;
    private static final float SPEAR_DAMAGE = 60.0F;
    private static final int GROUND_SPEARS = 5;
    private static final float GROUND_DAMAGE = 80.0F;
    private static final int SPEAR_STAY = 40;
    private static final double SPEAR_CHAKRA = 0.08D;
    private static final long SPEAR_COOLDOWN = 120L;

    private static final String FX_TAG = "ninjatools_kokugan_fx";
    private static final SoundEvent SUKUNAHIKONA = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "sukunahikona"));
    private static final SoundEvent SAMIDARE = SoundEvent.m_262824_(new ResourceLocation("ninjatools", "samidare_spear"));
    private static final Logger LOG = LogManager.getLogger("ninjatools/kokugan");

    /** Shrunk entities on the server: scale and the tick it wears off. */
    private record Shrunk(float scale, long until) {
    }

    private static final Map<Entity, Shrunk> SHRUNK = new WeakHashMap<>();
    /** Client side: BorutoClient answers sizes there. */
    static ToDoubleFunction<Entity> clientScale = e -> 1.0D;

    private static final Map<ServerPlayer, long[]> READY = new WeakHashMap<>();
    private static final Set<Entity> OURS = Collections.newSetFromMap(new WeakHashMap<>());

    private static final class Cube {
        final ServerPlayer by;
        final ServerLevel level;
        final Vec3 ground;
        final Display.BlockDisplay display;
        int tick;

        Cube(ServerPlayer by, ServerLevel level, Vec3 ground, Display.BlockDisplay display) {
            this.by = by;
            this.level = level;
            this.ground = ground;
            this.display = display;
        }
    }

    private static final class Spear {
        final ServerPlayer by;
        final ServerLevel level;
        final Vec3 start;
        final Vec3 dir;
        final double length;
        final Display.BlockDisplay display;
        final boolean ground;
        int tick;
        boolean stuck;
        int stuckAt;

        Spear(ServerPlayer by, ServerLevel level, Vec3 start, Vec3 dir, double length, Display.BlockDisplay display, boolean ground) {
            this.by = by;
            this.level = level;
            this.start = start;
            this.dir = dir;
            this.length = length;
            this.display = display;
            this.ground = ground;
        }
    }

    private static final List<Cube> CUBES = new ArrayList<>();
    private static final List<Spear> SPEARS_FLYING = new ArrayList<>();

    private Kokugan() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Kokugan::onSize);
        MinecraftForge.EVENT_BUS.addListener(Kokugan::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Kokugan::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(Kokugan::onHurt);
        MinecraftForge.EVENT_BUS.addListener(Kokugan::onJoin);
    }

    /** Current size of an entity (1 = normal), on either side. */
    static double scale(Entity e) {
        if (e.m_9236_() != null && e.m_9236_().m_5776_()) {
            return clientScale.applyAsDouble(e);
        }
        Shrunk s = SHRUNK.get(e);
        return s == null ? 1.0D : s.scale();
    }

    private static void onSize(EntityEvent.Size event) {
        Entity e = event.getEntity();
        if (e == null || e.m_9236_() == null) {
            return;
        }
        double s = scale(e);
        if (s != 1.0D) {
            event.setNewSize(event.getNewSize().m_20388_((float) s), true);
        }
    }

    // ---- cost / cooldown -------------------------------------------------------------------------------------

    /** Ready and paid for (index 0 shrink, 1 cube, 2 spears): false (with a message) if not. */
    private static boolean pay(ServerPlayer p, int move, long cooldown, double share) {
        long now = p.m_9236_().m_46467_();
        long[] ready = READY.computeIfAbsent(p, k -> new long[3]);
        if (now < ready[move]) {
            p.m_5661_(Component.m_237113_("Ready in " + (ready[move] - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (!chakra.consume(chakra.getMax() * share)) {
            p.m_5661_(Component.m_237113_("Not enough chakra").m_130940_(ChatFormatting.RED), true);
            return false;
        }
        ready[move] = now + cooldown;
        Cooldowns.startFixed(p, new String[] {"Sukunahikona", "Daikokuten", "Samidare"}[move], cooldown);
        return true;
    }

    private static LivingEntity aimed(ServerPlayer p, double range) {
        Vec3 eye = p.m_146892_();
        Vec3 look = p.m_20154_();
        LivingEntity best = null;
        double bestDot = AIM;
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82400_(range))) {
            if (e == p || !e.m_6084_()) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D).m_82546_(eye);
            double dist = Math.sqrt(to.m_82556_());
            if (dist > range || dist < 1.0E-3D) {
                continue;
            }
            double dot = to.m_82490_(1.0D / dist).m_82526_(look);
            if (dot > bestDot && p.m_142582_(e)) {
                bestDot = dot;
                best = e;
            }
        }
        return best;
    }

    private static BlockHitResult aimedBlock(ServerPlayer p, double range) {
        Vec3 eye = p.m_146892_();
        BlockHitResult hit = p.m_9236_().m_45547_(new ClipContext(eye, eye.m_82549_(p.m_20154_().m_82490_(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.m_6662_() == HitResult.Type.MISS ? null : hit;
    }

    // ---- Sukunahikona ----------------------------------------------------------------------------------------

    static void sukunahikona(ServerPlayer p) {
        LivingEntity target = aimed(p, SHRINK_RANGE);
        if (target == null && SHRUNK.containsKey(p)) {
            unshrink(p);
            sound(p, SUKUNAHIKONA, 1.5F, 1.3F);
            LOG.info("{} back to full size", p.m_7755_().getString());
            return;
        }
        if (!pay(p, 0, SHRINK_COOLDOWN, SHRINK_CHAKRA)) {
            return;
        }
        LivingEntity who = target != null ? target : p;
        shrink(who, SHRINK_SCALE, target != null ? SHRINK_TICKS : SELF_SHRINK_TICKS);
        sound(who, SUKUNAHIKONA, 2.0F, 1.0F);
        ((ServerLevel) p.m_9236_()).m_8767_(ParticleTypes.f_123796_, who.m_20185_(), who.m_20186_() + 0.5D, who.m_20189_(),
                20, 0.4D, 0.5D, 0.4D, 0.02D);
        if (who != p) {
            who.m_7292_(new MobEffectInstance(MobEffects.f_19597_, SHRINK_TICKS, 1));
            if (who instanceof ServerPlayer sp) {
                sp.m_5661_(Component.m_237113_("SUKUNAHIKONA - you've been shrunk!").m_130940_(ChatFormatting.GOLD), true);
            }
        }
        p.m_5661_(Component.m_237113_("Sukunahikona").m_130940_(ChatFormatting.GOLD), true);
        LOG.info("{} Sukunahikona on {}", p.m_7755_().getString(), who.m_7755_().getString());
    }

    static void shrink(Entity e, float scale, int ticks) {
        SHRUNK.put(e, new Shrunk(scale, e.m_9236_().m_46467_() + ticks));
        e.m_6210_();
        NinjaNet.shrink(e, scale, ticks);
    }

    private static void unshrink(Entity e) {
        SHRUNK.remove(e);
        e.m_6210_();
        NinjaNet.shrink(e, 1.0F, 0);
    }

    /** A shrunk attacker's hits are as small as they are. */
    private static void onHurt(LivingHurtEvent event) {
        Entity attacker = event.getSource().m_7639_();
        if (attacker != null && !attacker.m_9236_().m_5776_()) {
            Shrunk s = SHRUNK.get(attacker);
            if (s != null) {
                event.setAmount(event.getAmount() * s.scale());
            }
        }
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.f_19797_ % 20 != 0) {
            return;
        }
        if (Boruto.wearingKokugan(p)) {
            p.m_7292_(new MobEffectInstance(ModEffects.FLIGHT.get(), 40, 0, false, false));
        }
        Shrunk s = SHRUNK.get(p);
        if (s != null) {
            // Late joiners see it too.
            NinjaNet.shrink(p, s.scale(), (int) Math.max(1L, s.until() - p.m_9236_().m_46467_()));
        }
    }

    // ---- Daikokuten ------------------------------------------------------------------------------------------

    static void daikokuten(ServerPlayer p) {
        LivingEntity target = aimed(p, CUBE_RANGE);
        Vec3 ground;
        if (target != null) {
            ground = target.m_20182_();
        } else {
            BlockHitResult hit = aimedBlock(p, CUBE_RANGE);
            if (hit == null) {
                p.m_5661_(Component.m_237113_("Aim at the ground or at someone").m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            ground = Vec3.m_82512_(hit.m_82425_()).m_82520_(0.0D, 0.5D, 0.0D);
        }
        if (!pay(p, 1, CUBE_COOLDOWN, CUBE_CHAKRA)) {
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        Display.BlockDisplay d = display(level, ground, Boruto.DAIKOKUTEN.get().m_49966_(),
                transform(new Vector3f(-CUBE / 2.0F, CUBE_HEIGHT, -CUBE / 2.0F), new Quaternionf(), new Vector3f(CUBE, CUBE, CUBE)), 0);
        if (d == null) {
            return;
        }
        CUBES.add(new Cube(p, level, ground, d));
        level.m_8767_(ParticleTypes.f_123762_, ground.f_82479_, ground.f_82480_ + CUBE_HEIGHT, ground.f_82481_, 30,
                CUBE * 0.4D, 1.0D, CUBE * 0.4D, 0.02D);
        p.m_5661_(Component.m_237113_("Daikokuten").m_130940_(ChatFormatting.GOLD), true);
        LOG.info("{} Daikokuten at {}", p.m_7755_().getString(), String.format("%.0f %.0f %.0f", ground.f_82479_, ground.f_82480_, ground.f_82481_));
    }

    private static void tickCube(Cube c) {
        c.tick++;
        if (c.tick == 1) {
            // The fall: the client slides it down smoothly.
            retransform(c.display, transform(new Vector3f(-CUBE / 2.0F, 0.0F, -CUBE / 2.0F), new Quaternionf(),
                    new Vector3f(CUBE, CUBE, CUBE)), CUBE_FALL);
        } else if (c.tick == CUBE_FALL + 1) {
            Vec3 g = c.ground;
            c.level.m_6263_(null, g.f_82479_, g.f_82480_, g.f_82481_, SoundEvents.f_11668_, SoundSource.PLAYERS, 2.0F, 0.5F);
            c.level.m_6263_(null, g.f_82479_, g.f_82480_, g.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 0.6F);
            c.level.m_8767_(ParticleTypes.f_123812_, g.f_82479_, g.f_82480_, g.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            BlockState under = c.level.m_8055_(net.minecraft.core.BlockPos.m_274446_(g.m_82520_(0.0D, -1.0D, 0.0D)));
            if (!under.m_60795_()) {
                c.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, under), g.f_82479_, g.f_82480_, g.f_82481_,
                        80, CUBE * 0.5D, 0.3D, CUBE * 0.5D, 0.3D);
            }
            for (ServerPlayer near : c.level.m_6907_()) {
                if (near.m_20182_().m_82554_(g) < 24.0D) {
                    NinjaNet.shake(near, 1.5F);
                }
            }
            int hit = 0;
            AABB box = new AABB(g.f_82479_ - CUBE / 2.0D - 0.5D, g.f_82480_ - 1.0D, g.f_82481_ - CUBE / 2.0D - 0.5D,
                    g.f_82479_ + CUBE / 2.0D + 0.5D, g.f_82480_ + CUBE, g.f_82481_ + CUBE / 2.0D + 0.5D);
            for (LivingEntity e : c.level.m_45976_(LivingEntity.class, box)) {
                if (e == c.by || !e.m_6084_() || e.m_7307_(c.by)) {
                    continue;
                }
                e.f_19802_ = 0;
                e.m_6469_(ItemJutsu.causeJutsuDamage(c.by, c.by), PvpMelee.jutsuShare(e, CUBE_DAMAGE));
                e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 40, 3));
                hit++;
            }
            LOG.info("{} Daikokuten landed: {} crushed", c.by.m_7755_().getString(), hit);
        }
    }

    // ---- Samidare --------------------------------------------------------------------------------------------

    static void samidare(ServerPlayer p) {
        LivingEntity target = aimed(p, SPEAR_RANGE);
        Vec3 aim;
        if (target != null) {
            aim = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
        } else {
            BlockHitResult hit = aimedBlock(p, SPEAR_RANGE);
            aim = hit != null ? hit.m_82450_() : p.m_146892_().m_82549_(p.m_20154_().m_82490_(SPEAR_RANGE));
        }
        if (!pay(p, 2, SPEAR_COOLDOWN, SPEAR_CHAKRA)) {
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 look = p.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        flat = flat.m_165925_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
        Vec3 side = new Vec3(-flat.f_82481_, 0.0D, flat.f_82479_);
        for (int i = 0; i < SPEARS; i++) {
            double s = (i - (SPEARS - 1) / 2.0D) * 0.7D;
            Vec3 from = p.m_20182_().m_82549_(flat.m_82490_(-1.2D)).m_82549_(side.m_82490_(s))
                    .m_82520_(0.0D, 2.2D + Math.abs(s) * 0.35D + (i % 2) * 0.4D, 0.0D);
            Vec3 to = aim.m_82549_(side.m_82490_(s * 0.25D));
            Vec3 dir = to.m_82546_(from);
            double dist = Math.min(SPEAR_RANGE + 4.0D, Math.sqrt(dir.m_82556_()) + 3.0D);
            dir = dir.m_82541_();
            spawnSpear(p, level, from, dir, dist, false);
        }
        sound(p, SAMIDARE, 2.0F, 1.0F);
        p.m_5661_(Component.m_237113_("Samidare").m_130940_(ChatFormatting.GOLD), true);
        LOG.info("{} Samidare spears", p.m_7755_().getString());
    }

    static void groundSpears(ServerPlayer p) {
        LivingEntity target = aimed(p, SPEAR_RANGE);
        Vec3 center;
        if (target != null && target.m_20096_()) {
            center = target.m_20182_();
        } else {
            BlockHitResult hit = aimedBlock(p, SPEAR_RANGE);
            if (hit == null) {
                p.m_5661_(Component.m_237113_("Aim at the ground").m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            center = Vec3.m_82512_(hit.m_82425_()).m_82520_(0.0D, 0.5D, 0.0D);
        }
        if (!pay(p, 2, SPEAR_COOLDOWN, SPEAR_CHAKRA)) {
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        for (int i = 0; i < GROUND_SPEARS; i++) {
            double a = i * Math.PI * 2.0D / GROUND_SPEARS + level.f_46441_.m_188500_() * 0.6D;
            double r = i == 0 ? 0.0D : 1.2D + level.f_46441_.m_188500_() * 1.3D;
            Vec3 at = center.m_82520_(Math.cos(a) * r, -3.2D, Math.sin(a) * r);
            spawnSpear(p, level, at, new Vec3(0.0D, 1.0D, 0.0D), 3.2D, true);
        }
        sound(p, SAMIDARE, 2.0F, 0.8F);
        level.m_8767_(ParticleTypes.f_123762_, center.f_82479_, center.f_82480_, center.f_82481_, 30, 1.5D, 0.2D, 1.5D, 0.05D);
        p.m_5661_(Component.m_237113_("Samidare - from below").m_130940_(ChatFormatting.GOLD), true);
        LOG.info("{} ground spears", p.m_7755_().getString());
    }

    private static void spawnSpear(ServerPlayer p, ServerLevel level, Vec3 from, Vec3 dir, double length, boolean ground) {
        float width = ground ? 0.3F : 0.16F;
        float len = ground ? 3.2F : 2.4F;
        Quaternionf turn = new Quaternionf().rotationTo(0.0F, 0.0F, 1.0F, (float) dir.f_82479_, (float) dir.f_82480_, (float) dir.f_82481_);
        Vector3f offset = turn.transform(new Vector3f(-width / 2.0F, -width / 2.0F, ground ? 0.0F : -len));
        Display.BlockDisplay d = display(level, from, Blocks.f_50505_.m_49966_(),
                transform(offset, turn, new Vector3f(width, width, len)), 0);
        if (d == null) {
            return;
        }
        Spear s = new Spear(p, level, from, dir, length, d, ground);
        SPEARS_FLYING.add(s);
        // The whole flight is drawn by the client: from here to the end, at SPEAR_SPEED (ground ones in 3 ticks).
        int ticks = ground ? 3 : (int) Math.ceil(length / SPEAR_SPEED);
        Vec3 travel = dir.m_82490_(length);
        retransform(d, transform(new Vector3f(offset).add((float) travel.f_82479_, (float) travel.f_82480_, (float) travel.f_82481_),
                turn, new Vector3f(width, width, len)), ticks);
    }

    private static void tickSpear(Spear s) {
        s.tick++;
        if (s.stuck) {
            return;
        }
        int flight = s.ground ? 3 : (int) Math.ceil(s.length / SPEAR_SPEED);
        double travelled = s.ground ? s.length * Math.min(1.0D, s.tick / 3.0D) : Math.min(s.length, s.tick * SPEAR_SPEED);
        Vec3 tip = s.start.m_82549_(s.dir.m_82490_(travelled));
        double reach = s.ground ? 1.2D : 1.0D;
        AABB box = s.ground ? new AABB(tip.f_82479_ - reach, tip.f_82480_ - 3.2D, tip.f_82481_ - reach, tip.f_82479_ + reach, tip.f_82480_ + 0.5D, tip.f_82481_ + reach)
                : new AABB(tip, tip).m_82400_(reach);
        for (LivingEntity e : s.level.m_45976_(LivingEntity.class, box)) {
            if (e == s.by || !e.m_6084_() || e.m_7307_(s.by)) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamage(s.by, s.by), PvpMelee.jutsuShare(e, s.ground ? GROUND_DAMAGE : SPEAR_DAMAGE));
            if (s.ground) {
                e.m_20256_(e.m_20184_().m_82520_(0.0D, 0.9D, 0.0D));
                e.f_19864_ = true;
            } else {
                e.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 40, 2));
                // Pinned: the stake stops in them.
                stop(s, travelled);
            }
            s.level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.5D, e.m_20189_(), 8,
                    0.2D, 0.3D, 0.2D, 0.2D);
            NinjaCombat.sound(e, SoundEvents.f_12317_, 0.8F, 0.6F);
            if (!s.ground) {
                return;
            }
        }
        if (!s.ground && s.tick < flight && !s.level.m_8055_(net.minecraft.core.BlockPos.m_274446_(tip)).m_60795_()) {
            stop(s, travelled);
            return;
        }
        if (s.tick >= flight) {
            s.stuck = true;
            s.stuckAt = s.tick;
        }
    }

    private static void stop(Spear s, double travelled) {
        s.stuck = true;
        s.stuckAt = s.tick;
        float width = s.ground ? 0.3F : 0.16F;
        float len = s.ground ? 3.2F : 2.4F;
        Quaternionf turn = new Quaternionf().rotationTo(0.0F, 0.0F, 1.0F, (float) s.dir.f_82479_, (float) s.dir.f_82480_, (float) s.dir.f_82481_);
        Vector3f offset = turn.transform(new Vector3f(-width / 2.0F, -width / 2.0F, s.ground ? 0.0F : -len));
        Vec3 travel = s.dir.m_82490_(travelled);
        retransform(s.display, transform(offset.add((float) travel.f_82479_, (float) travel.f_82480_, (float) travel.f_82481_),
                turn, new Vector3f(width, width, len)), 0);
    }

    // ---- displays and ticking --------------------------------------------------------------------------------

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) {
            list.add(FloatTag.m_128566_(v));
        }
        return list;
    }

    private static CompoundTag transform(Vector3f translation, Quaternionf turn, Vector3f scale) {
        CompoundTag tr = new CompoundTag();
        tr.m_128365_("translation", floats(translation.x, translation.y, translation.z));
        tr.m_128365_("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
        tr.m_128365_("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        tr.m_128365_("scale", floats(scale.x, scale.y, scale.z));
        return tr;
    }

    private static Display.BlockDisplay display(ServerLevel level, Vec3 at, BlockState state, CompoundTag transformation, int interpolation) {
        Display.BlockDisplay d = EntityType.f_268573_.m_20615_(level);
        if (d == null) {
            return null;
        }
        d.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
        CompoundTag tag = d.m_20240_(new CompoundTag());
        tag.m_128365_("block_state", NbtUtils.m_129202_(state));
        tag.m_128365_("transformation", transformation);
        tag.m_128405_("interpolation_duration", interpolation);
        tag.m_128405_("start_interpolation", -1);
        d.m_20258_(tag);
        d.m_20049_(FX_TAG);
        OURS.add(d);
        level.m_7967_(d);
        return d;
    }

    private static void retransform(Display.BlockDisplay d, CompoundTag transformation, int ticks) {
        CompoundTag tag = d.m_20240_(new CompoundTag());
        tag.m_128365_("transformation", transformation);
        tag.m_128405_("interpolation_duration", ticks);
        tag.m_128405_("start_interpolation", 0);
        d.m_20258_(tag);
    }

    private static void sound(Entity at, SoundEvent sound, float volume, float pitch) {
        at.m_9236_().m_6263_(null, at.m_20185_(), at.m_20186_(), at.m_20189_(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    /** Displays left over from a stopped server shouldn't come back. */
    private static void onJoin(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (!event.getLevel().m_5776_() && e.m_19880_().contains(FX_TAG) && !OURS.contains(e)) {
            event.setCanceled(true);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!SHRUNK.isEmpty()) {
            for (Map.Entry<Entity, Shrunk> en : new HashMap<>(SHRUNK).entrySet()) {
                Entity e = en.getKey();
                if (e.m_213877_() || e.m_9236_().m_46467_() >= en.getValue().until()) {
                    unshrink(e);
                }
            }
        }
        for (Cube c : new ArrayList<>(CUBES)) {
            tickCube(c);
            if (c.tick > CUBE_FALL + CUBE_STAY || c.display.m_213877_()) {
                c.display.m_146870_();
                CUBES.remove(c);
            }
        }
        for (Spear s : new ArrayList<>(SPEARS_FLYING)) {
            tickSpear(s);
            if (s.stuck && s.tick - s.stuckAt > SPEAR_STAY || s.display.m_213877_()) {
                s.display.m_146870_();
                SPEARS_FLYING.remove(s);
            }
        }
    }
}
