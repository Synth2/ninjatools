package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.Chakra;
import net.narutomod.item.ItemRinnegan;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Infinite Tsukuyomi (an Ultimate, picked in the Ultimates menu): with the Rinne Sharingan, at night, under the sky.
 * The moon turns into the Rinne Sharingan for everyone in the dimension (InfiniteTsukuyomiClient, ShinobiCraft's own
 * Rinne Sharingan art, and a red cast over the world) and every other player within RANGE is caught in the dream:
 * wrapped in a cocoon of roots (block displays, nothing placed), held in the air, dreaming (a white haze with the
 * Rinne Sharingan turning slowly on their screen), their chakra drained; they can't act and can't be hurt. Immune:
 * your team, any Rinnegan (Sasuke's too), anyone in a Susanoo, creative and spectators. It lasts DURATION, or until
 * someone not caught has dealt the caster BREAK_SHARE of their max health, or the caster dies, leaves or takes the
 * eye off. Logged as "[ninjatools/infinitetsukuyomi]".
 *
 * SRG names: m_46462_ isNight, m_6042_ dimensionType, f_223549_ hasSkyLight, m_45527_ canSeeSky, m_20183_
 * blockPosition, m_20202_ getVehicle, m_7307_ isAlliedTo, m_7500_ isCreative, m_5833_ isSpectator, m_20242_
 * setNoGravity, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_ resetFallDistance, f_268573_ BLOCK_DISPLAY,
 * m_20615_ create, m_20240_ saveWithoutId, m_20258_ load, m_129202_ writeBlockState, f_220833_ MANGROVE_ROOTS,
 * m_7967_ addFreshEntity, m_146870_ discard, m_8767_ sendParticles, m_6263_ playSound, m_240416_ broadcastSystemMessage.
 */
final class InfiniteTsukuyomi {
    private static final double RANGE = 300.0D;
    private static final int DURATION = 1200;
    private static final float BREAK_SHARE = 0.3F;
    private static final double LIFT = 0.6D;
    private static final double DRAIN = 0.03D;
    private static final int ROOTS = 14;
    private static final Logger LOG = LogManager.getLogger("ninjatools/infinitetsukuyomi");
    private static final Random RAND = new Random();

    private static final class Dreamer {
        final ServerPlayer p;
        final Vec3 pin;
        final List<Entity> cocoon = new ArrayList<>();

        Dreamer(ServerPlayer p) {
            this.p = p;
            pin = p.m_20182_().m_82520_(0.0D, LIFT, 0.0D);
        }
    }

    private static ServerPlayer caster;
    private static ServerLevel level;
    private static int ticks;
    private static float brokenBy;
    private static final Map<ServerPlayer, Dreamer> DREAMERS = new HashMap<>();

    private InfiniteTsukuyomi() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(InfiniteTsukuyomi::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, InfiniteTsukuyomi::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, InfiniteTsukuyomi::onDamage);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, AttackEntityEvent.class, InfiniteTsukuyomi::onSwing);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, PlayerInteractEvent.RightClickItem.class, InfiniteTsukuyomi::onUse);
    }

    static boolean active() {
        return caster != null;
    }

    /** For the Ultimates menu: Ten Tails stage 3 ONLY (user 2026-11-18), night, under the open sky, none going already. */
    static boolean available(ServerPlayer p) {
        return caster == null && Kaguya.allowed(p) && p.m_9236_().m_46462_() && p.m_9236_().m_6042_().f_223549_()
                && p.m_9236_().m_45527_(p.m_20183_().m_7494_());
    }

    private static boolean immune(ServerPlayer p) {
        if (p == caster || p.m_7500_() || p.m_5833_() || p.m_7307_(caster) || ItemRinnegan.wearingRinnegan(p) || SasukeRinnegan.wearing(p)) {
            return true;
        }
        Entity vehicle = p.m_20202_();
        return vehicle != null && vehicle.getClass().getName().contains("Susanoo");
    }

    static void start(ServerPlayer p) {
        caster = p;
        level = (ServerLevel) p.m_9236_();
        ticks = 0;
        brokenBy = 0.0F;
        for (ServerPlayer o : level.m_6907_().stream().filter(x -> x instanceof ServerPlayer).map(x -> (ServerPlayer) x).toList()) {
            if (immune(o) || o.m_20270_(p) > RANGE) {
                continue;
            }
            Dreamer d = new Dreamer(o);
            DREAMERS.put(o, d);
            o.m_20242_(true);
            cocoon(d);
            NinjaNet.infiniteTsukuyomi(o, DURATION, DURATION);
        }
        for (Player o : level.m_6907_()) {
            if (o instanceof ServerPlayer sp && !DREAMERS.containsKey(sp)) {
                NinjaNet.infiniteTsukuyomi(sp, DURATION, 0);
            }
        }
        Component msg = Component.m_237113_("INFINITE TSUKUYOMI - " + p.m_7755_().getString() + " casts the world into a dream")
                .m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
        level.m_7654_().m_6846_().m_240416_(msg, false);
        NinjaCombat.scSound(p, "genjutsu", SoundEvents.f_11860_, 4.0F, 0.5F);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11860_, SoundSource.PLAYERS, 10.0F, 0.4F);
        LOG.info("Infinite Tsukuyomi: {} caught {} player(s)", p.m_7755_().getString(), DREAMERS.size());
    }

    /** A cocoon of roots wrapped round them. */
    private static void cocoon(Dreamer d) {
        BlockState roots = Blocks.f_220833_.m_49966_();
        for (int i = 0; i < ROOTS; i++) {
            double a = RAND.nextDouble() * Math.PI * 2.0D;
            double y = RAND.nextDouble() * 2.0D;
            double r = 0.45D + RAND.nextDouble() * 0.2D;
            Vec3 at = d.pin.m_82520_(Math.cos(a) * r, y, Math.sin(a) * r);
            Display.BlockDisplay root = EntityType.f_268573_.m_20615_(level);
            if (root == null) {
                continue;
            }
            root.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
            float scale = 0.6F + RAND.nextFloat() * 0.3F;
            Quaternionf turn = new Quaternionf().rotateXYZ(RAND.nextFloat() * 6.28F, RAND.nextFloat() * 6.28F, RAND.nextFloat() * 6.28F);
            Vector3f half = new Vector3f(scale * 0.5F, scale * 0.5F, scale * 0.5F).rotate(turn);
            CompoundTag tag = root.m_20240_(new CompoundTag());
            tag.m_128365_("block_state", NbtUtils.m_129202_(roots));
            CompoundTag t = new CompoundTag();
            t.m_128365_("translation", floats(-half.x, -half.y, -half.z));
            t.m_128365_("left_rotation", floats(turn.x, turn.y, turn.z, turn.w));
            t.m_128365_("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
            t.m_128365_("scale", floats(scale, scale, scale));
            tag.m_128365_("transformation", t);
            root.m_20258_(tag);
            level.m_7967_(root);
            d.cocoon.add(root);
        }
        level.m_8767_(ParticleTypes.f_123790_, d.pin.f_82479_, d.pin.f_82480_ + 1.0D, d.pin.f_82481_, 30, 0.5D, 1.0D, 0.5D, 0.0D);
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) {
            list.add(FloatTag.m_128566_(v));
        }
        return list;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || caster == null) {
            return;
        }
        ticks++;
        String over = caster.m_9232_() || !caster.m_6084_() ? "its caster is gone"
                : !Kaguya.allowed(caster) ? "its caster left Ten Tails stage 3"
                : brokenBy >= caster.m_21233_() * BREAK_SHARE ? "it was broken"
                : ticks >= DURATION ? "the dream fades" : null;
        if (over != null) {
            end(over);
            return;
        }
        for (Dreamer d : new ArrayList<>(DREAMERS.values())) {
            ServerPlayer p = d.p;
            if (p.m_9232_() || !p.m_6084_()) {
                release(d);
                DREAMERS.remove(p);
                continue;
            }
            p.m_20256_(d.pin.m_82546_(p.m_20182_()).m_82490_(0.5D));
            p.f_19864_ = true;
            p.m_183634_();
            if (ticks % 20 == 0) {
                Chakra.PathwayPlayer chakra = Chakra.pathway(p);
                chakra.set(Math.max(0.0D, chakra.getAmount() - chakra.getMax() * DRAIN));
                level.m_8767_(ParticleTypes.f_123790_, d.pin.f_82479_, d.pin.f_82480_ + 1.0D, d.pin.f_82481_, 4, 0.4D, 0.8D, 0.4D, 0.0D);
            }
        }
    }

    private static void release(Dreamer d) {
        for (Entity root : d.cocoon) {
            root.m_146870_();
        }
        d.p.m_20242_(false);
        d.p.m_183634_();
        NinjaNet.infiniteTsukuyomi(d.p, 0, 0);
        level.m_8767_(ParticleTypes.f_123790_, d.pin.f_82479_, d.pin.f_82480_ + 1.0D, d.pin.f_82481_, 40, 0.5D, 1.0D, 0.5D, 0.05D);
    }

    private static void end(String why) {
        for (Dreamer d : DREAMERS.values()) {
            release(d);
            d.p.m_5661_(Component.m_237113_("You wake up - " + why).m_130940_(ChatFormatting.GRAY), true);
        }
        DREAMERS.clear();
        for (Player o : level.m_6907_()) {
            if (o instanceof ServerPlayer sp) {
                NinjaNet.infiniteTsukuyomi(sp, 0, 0);
            }
        }
        LOG.info("Infinite Tsukuyomi ended: {}", why);
        level.m_7654_().m_6846_().m_240416_(Component.m_237113_("The Infinite Tsukuyomi is over - " + why)
                .m_130940_(ChatFormatting.GRAY), false);
        caster = null;
        level = null;
    }

    /** Dreamers can't be hurt, and can't hurt anyone. */
    private static void onAttacked(LivingAttackEvent event) {
        if (caster == null) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer p && DREAMERS.containsKey(p)
                || event.getSource().m_7639_() instanceof ServerPlayer by && DREAMERS.containsKey(by)) {
            event.setCanceled(true);
        }
    }

    /** What the ones still awake deal to the caster wears the dream down. */
    private static void onDamage(LivingDamageEvent event) {
        if (caster != null && event.getEntity() == caster && event.getSource().m_7639_() instanceof ServerPlayer by
                && by != caster && !DREAMERS.containsKey(by)) {
            brokenBy += event.getAmount();
        }
    }

    private static void onSwing(AttackEntityEvent event) {
        if (caster != null && event.getEntity() instanceof ServerPlayer p && DREAMERS.containsKey(p)) {
            event.setCanceled(true);
        }
    }

    private static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (caster != null && event.getEntity() instanceof ServerPlayer p && DREAMERS.containsKey(p)) {
            event.setCanceled(true);
        }
    }
}
