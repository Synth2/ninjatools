package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntitySuitonShark;
import net.narutomod.entity.EntityWaterDragon;
import net.narutomod.entity.EntityWaterShockwave;
import net.narutomod.item.ItemDoton;
import net.narutomod.item.ItemFuton;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemKaton;
import net.narutomod.item.ItemRaiton;
import net.narutomod.item.ItemSuiton;
import net.narutomod.procedure.ProcedureUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The elemental Ultimates (picked in the Ultimates menu, Super at full meter, for whoever has that element: its
 * jutsu scroll): ShinobiCraft's own jutsu at Ultimate scale, its own entities driven by us. The enemy is pinned while
 * it comes, and the Ultimate deals the damage (about TOTAL of their max health) instead of the jutsu's own hits,
 * which are cancelled (onAttacked) so nothing one-shots.
 * - Water: Giant Shark Bomb (ShinobiCraft's Water Shark Bomb at SHARK_SCALE), Triple Water Dragon (three Water Dragon
 *   Bullets, one after another, a third of the damage each), Great Exploding Water Colliding Shockwave (its Exploding
 *   Water Shockwave at FLOOD_POWER round them: a dome of real water that swallows them, a whirlpool spinning them in
 *   it, then it collapses and throws them out). Where a shark or dragon hits, a burst of its real water (a small
 *   Exploding Water Shockwave, WATER_BURST ticks) floods out and drains away again.
 * Logged as "[ninjatools/elementult]".
 *
 * SRG names: m_9774_ teleport, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_ resetFallDistance, m_6469_
 * hurt, f_19802_ invulnerableTime, m_21233_ getMaxHealth, m_7967_ addFreshEntity, m_146870_ discard, m_213877_
 * isRemoved, m_20205_ getBbWidth, m_20206_ getBbHeight, m_20154_ getLookAngle, m_146892_ getEyePosition, m_8767_
 * sendParticles, m_6263_ playSound, f_123769_ SPLASH, f_123795_ BUBBLE, f_11917_ GENERIC_SPLASH, f_11913_ EXPLODE.
 */
final class ElementUlts {
    static final int WATER_SHARK = 0;
    static final int WATER_DRAGONS = 1;
    static final int WATER_FLOOD = 2;

    private static final float TOTAL = 0.45F;
    private static final float SHARK_SCALE = 6.0F;
    private static final float DRAGON_POWER = 4.0F;
    private static final int DRAGON_GAP = 15;
    private static final float FLOOD_POWER = 16.0F;
    private static final int FLOOD_TICKS = 90;
    private static final int FLOOD_PULSE = 5;
    private static final int WATER_BURST = 40;
    private static final int TIMEOUT = 160;
    /** How far away you can aim an elemental Ultimate (it comes to them). */
    static final double RANGE = 50.0D;
    private static final Logger LOG = LogManager.getLogger("ninjatools/elementult");

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity target;
        final int kind;
        final Vec3 pin;
        final List<Entity> spawned = new ArrayList<>();
        final List<Entity> resolved = new ArrayList<>();
        int t;

        Ult(ServerPlayer p, LivingEntity target, int kind) {
            this.p = p;
            this.target = target;
            this.kind = kind;
            pin = target.m_20182_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    /**
     * Bursts of real water (ShinobiCraft's Exploding Water Shockwave) and when they drain away. Each is owned by an
     * invisible stand-in where the water goes: ShinobiCraft pulls a dome's owner to its centre while it builds and
     * moves the dome with them, so it can't be the caster.
     */
    private record Burst(EntityWaterShockwave.EC dome, net.minecraft.world.entity.decoration.ArmorStand holder, int[] left) {
    }

    private static final List<Burst> BURSTS = new ArrayList<>();
    /** Set while the Ultimate itself hurts them, so onAttacked lets it through. */
    private static boolean dealing;

    private ElementUlts() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ElementUlts::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, ElementUlts::onAttacked);
    }

    static boolean has(ServerPlayer p, Item scroll) {
        try {
            ItemStack stack = ProcedureUtils.getMatchingItemStack(p, scroll);
            return stack != null && !stack.m_41619_();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean fire(ServerPlayer p) {
        return has(p, ItemKaton.block());
    }

    static boolean water(ServerPlayer p) {
        return has(p, ItemSuiton.block());
    }

    static boolean wind(ServerPlayer p) {
        return has(p, ItemFuton.block());
    }

    static boolean lightning(ServerPlayer p) {
        return has(p, ItemRaiton.block());
    }

    static boolean earth(ServerPlayer p) {
        return has(p, ItemDoton.block());
    }

    static boolean busy(LivingEntity e) {
        for (Ult u : ULTS) {
            if (u.p == e || u.target == e) {
                return true;
            }
        }
        return false;
    }

    /**
     * The jutsu's own hits are cancelled (and anything else from you on them while it lasts: the beam's come from you):
     * the Ultimate deals its damage itself.
     */
    private static void onAttacked(LivingAttackEvent event) {
        Entity direct = event.getSource().m_7640_();
        for (Ult u : ULTS) {
            if (!dealing && (direct != null && u.spawned.contains(direct)
                    || event.getEntity() == u.target && event.getSource().m_7639_() == u.p)) {
                event.setCanceled(true);
                return;
            }
            // Pinned, they can't hit back while it comes.
            if (event.getEntity() == u.p && event.getSource().m_7639_() == u.target) {
                event.setCanceled(true);
                return;
            }
        }
    }

    static void start(ServerPlayer p, LivingEntity target, int kind) {
        Ult u = new Ult(p, target, kind);
        ULTS.add(u);
        face(p, target);
        String name = switch (kind) {
            case WATER_SHARK -> "WATER RELEASE: GIANT SHARK BOMB";
            case WATER_DRAGONS -> "WATER RELEASE: TRIPLE WATER DRAGON";
            default -> "WATER RELEASE: GREAT EXPLODING WATER COLLIDING SHOCKWAVE";
        };
        for (ServerPlayer sp : new ServerPlayer[] {p, target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_(name).m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD)));
                NinjaNet.shake(sp, 1.0F);
            }
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        // The hand seals.
        NinjaCombat.scSound(p, "jutsu", SoundEvents.f_12317_, 1.5F, 1.0F);
        if (kind == WATER_SHARK) {
            EntitySuitonShark.EC shark = new EntitySuitonShark.EC(p, SHARK_SCALE);
            aim(shark, "target", target);
            level.m_7967_(shark);
            u.spawned.add(shark);
            NinjaCombat.scSound(p, "suikodannojutsu", SoundEvents.f_11917_, 3.0F, 0.8F);
        } else if (kind == WATER_DRAGONS) {
            NinjaCombat.scSound(p, "suiton_suiryuudan", SoundEvents.f_11917_, 3.0F, 1.0F);
        } else {
            // The flood rises round them.
            waterBurst(p, target.m_20182_(), FLOOD_POWER, FLOOD_TICKS + 20);
            NinjaCombat.scSound(p, "daibakusuishoha", SoundEvents.f_11917_, 3.0F, 1.0F);
            NinjaCombat.scSound(target, "waterfall", SoundEvents.f_11917_, 3.0F, 0.7F);
        }
        LOG.info("Element Ultimate {}: {} on {}", name, p.m_7755_().getString(), target);
    }

    /** Turns you to them (the jutsu goes where you look). */
    private static void face(ServerPlayer p, LivingEntity target) {
        Vec3 to = target.m_20182_().m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D).m_82546_(p.m_146892_());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.f_82479_, to.f_82481_));
        float pitch = (float) Math.toDegrees(Math.atan2(-to.f_82480_, Math.sqrt(to.f_82479_ * to.f_82479_ + to.f_82481_ * to.f_82481_)));
        p.f_8906_.m_9774_(p.m_20185_(), p.m_20186_(), p.m_20189_(), yaw, pitch);
    }

    /** Points one of ShinobiCraft's homing jutsu at them (its own `target` field), so it goes for them. */
    private static void aim(Entity jutsu, String field, LivingEntity target) {
        for (Class<?> c = jutsu.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(field);
                f.setAccessible(true);
                f.set(jutsu, target);
                return;
            } catch (NoSuchFieldException ex) {
                // Up a class.
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return;
            }
        }
    }

    private static void hold(LivingEntity e, Vec3 at) {
        e.m_20256_(at.m_82546_(e.m_20182_()).m_82490_(0.5D));
        e.f_19864_ = true;
        e.m_183634_();
    }

    private static void hurt(Ult u, float share) {
        u.target.f_19802_ = 0;
        dealing = true;
        try {
            u.target.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(u.p, u.p), Math.max(4.0F, PvpMelee.share(u.target, share)));
        } finally {
            dealing = false;
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        tickBursts();
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            u.t++;
            boolean gone = !u.p.m_6084_() || !u.target.m_6084_() || u.target.m_213877_() || u.p.m_9236_() != u.target.m_9236_();
            if (gone || u.t > TIMEOUT || tick(u)) {
                u.spawned.forEach(e -> {
                    if (!e.m_213877_()) {
                        e.m_146870_();
                    }
                });
                it.remove();
            }
        }
    }

    /** True when it's over. */
    private static boolean tick(Ult u) {
        ServerLevel level = (ServerLevel) u.p.m_9236_();
        return switch (u.kind) {
            case WATER_SHARK -> tickProjectiles(u, level, 1, 1.0F);
            case WATER_DRAGONS -> {
                if (u.spawned.size() < 3 && u.t % DRAGON_GAP == 1) {
                    face(u.p, u.target);
                    EntityWaterDragon.EC dragon = new EntityWaterDragon.EC(u.p, DRAGON_POWER);
                    aim(dragon, "target", u.target);
                    level.m_7967_(dragon);
                    u.spawned.add(dragon);
                    NinjaCombat.scSound(dragon, "dragon_roar", SoundEvents.f_11917_, 2.0F, 1.0F);
                }
                yield tickProjectiles(u, level, 3, 1.0F / 3.0F);
            }
            default -> tickFlood(u, level);
        };
    }

    /**
     * Pinned while the jutsu come; each one that reaches them (or bursts) hits for its share, with a splash and a
     * knock away; over once all `count` have.
     */
    private static boolean tickProjectiles(Ult u, ServerLevel level, int count, float each) {
        if (u.resolved.size() < u.spawned.size() || u.spawned.size() < count) {
            hold(u.target, u.pin);
        }
        for (Entity jutsu : u.spawned) {
            if (u.resolved.contains(jutsu)) {
                continue;
            }
            double reach = jutsu.m_20205_() * 0.5D + u.target.m_20205_() + 0.8D;
            Vec3 mid = u.target.m_20182_().m_82520_(0.0D, u.target.m_20206_() * 0.5D, 0.0D);
            boolean hit = jutsu.m_213877_() || jutsu.m_20182_().m_82520_(0.0D, jutsu.m_20206_() * 0.5D, 0.0D).m_82554_(mid) < reach;
            if (!hit) {
                continue;
            }
            u.resolved.add(jutsu);
            hurt(u, TOTAL * each);
            double size = Math.max(1.5D, jutsu.m_20205_());
            splash(level, mid, size);
            // A burst of real water floods out where it hit, and drains away.
            waterBurst(u.p, u.target.m_20182_(), u.kind == WATER_SHARK ? 5.0F : 3.0F, WATER_BURST);
            NinjaCombat.scSound(u.target, "waterblast", SoundEvents.f_11917_, 3.0F, 0.8F);
            level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_11917_, SoundSource.PLAYERS, 3.0F, 0.6F);
            level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 1.5F, 0.8F);
            Vec3 away = NinjaCombat.flatDir(u.p, u.target);
            double power = u.resolved.size() == count ? 2.2D : 0.6D;
            u.target.m_20256_(new Vec3(away.f_82479_ * power, 0.6D, away.f_82481_ * power));
            u.target.f_19864_ = true;
            NinjaCombat.shakeBoth(u.p, u.target, u.resolved.size() == count ? 2.5F : 1.2F);
            if (!jutsu.m_213877_()) {
                jutsu.m_146870_();
            }
        }
        return u.spawned.size() >= count && u.resolved.size() >= count;
    }

    /** Water everywhere: splashes, falling water, bubbles. */
    private static void splash(ServerLevel level, Vec3 at, double size) {
        level.m_8767_(ParticleTypes.f_123769_, at.f_82479_, at.f_82480_, at.f_82481_, (int) (150 * size), size, size, size, 0.6D);
        level.m_8767_(ParticleTypes.f_123804_, at.f_82479_, at.f_82480_ + size, at.f_82481_, (int) (120 * size), size * 1.5D, size, size * 1.5D, 0.0D);
        level.m_8767_(ParticleTypes.f_123795_, at.f_82479_, at.f_82480_, at.f_82481_, (int) (60 * size), size, size, size, 0.3D);
        level.m_8767_(ParticleTypes.f_123772_, at.f_82479_, at.f_82480_, at.f_82481_, (int) (40 * size), size, size, size, 0.1D);
    }

    /** ShinobiCraft's Exploding Water Shockwave, `power` blocks across, round `at`, draining away after `life` ticks. */
    private static void waterBurst(ServerPlayer p, Vec3 at, float power, int life) {
        try {
            ServerLevel level = (ServerLevel) p.m_9236_();
            net.minecraft.world.entity.decoration.ArmorStand holder = net.minecraft.world.entity.EntityType.f_20529_.m_20615_(level);
            if (holder == null) {
                return;
            }
            holder.m_6842_(true);
            holder.m_20242_(true);
            holder.m_20331_(true);
            holder.m_20225_(true);
            holder.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
            level.m_7967_(holder);
            EntityWaterShockwave.EC dome = new EntityWaterShockwave.EC(holder, power);
            level.m_7967_(dome);
            BURSTS.add(new Burst(dome, holder, new int[] {life}));
        } catch (RuntimeException ex) {
            LOG.warn("Element Ultimate: no water burst", ex);
        }
    }

    private static void tickBursts() {
        for (Iterator<Burst> it = BURSTS.iterator(); it.hasNext(); ) {
            Burst b = it.next();
            if (b.dome().m_213877_()) {
                // Drained: the stand-in goes too.
                b.holder().m_146870_();
                it.remove();
            } else if (b.left()[0] > 0 && --b.left()[0] <= 0) {
                b.dome().setShouldDie();
            }
        }
    }

    /** The flood: they're swallowed by the dome and spun in a whirlpool, then it collapses and throws them out. */
    private static boolean tickFlood(Ult u, ServerLevel level) {
        Vec3 center = u.pin.m_82520_(0.0D, 3.0D, 0.0D);
        double a = u.t * 0.35D;
        double r = 1.2D + Math.sin(u.t * 0.1D) * 0.4D;
        hold(u.target, center.m_82520_(Math.cos(a) * r, Math.sin(u.t * 0.2D) * 0.5D, Math.sin(a) * r));
        for (int i = 0; i < 6; i++) {
            double b = u.t * 0.5D + i * Math.PI / 3.0D;
            level.m_8767_(ParticleTypes.f_123774_, center.f_82479_ + Math.cos(b) * 2.5D, center.f_82480_ - 1.5D,
                    center.f_82481_ + Math.sin(b) * 2.5D, 2, 0.1D, 0.5D, 0.1D, 0.1D);
            level.m_8767_(ParticleTypes.f_123795_, center.f_82479_ + Math.cos(b) * 1.5D, center.f_82480_ + (i - 3) * 0.4D,
                    center.f_82481_ + Math.sin(b) * 1.5D, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (u.t % FLOOD_PULSE == 0) {
            hurt(u, TOTAL * FLOOD_PULSE / FLOOD_TICKS);
            NinjaCombat.shakeBoth(u.p, u.target, 0.6F);
        }
        if (u.t % 20 == 0) {
            NinjaCombat.scSound(u.target, "waterfall", SoundEvents.f_11917_, 2.5F, 0.8F);
        }
        if (u.t < FLOOD_TICKS) {
            return false;
        }
        // It collapses: thrown out on the wave.
        for (Burst b : BURSTS) {
            if (b.holder().m_20182_().m_82554_(u.pin) < 1.5D && b.left()[0] > 0) {
                b.left()[0] = 1;
            }
        }
        Vec3 mid = u.target.m_20182_().m_82520_(0.0D, u.target.m_20206_() * 0.5D, 0.0D);
        splash(level, mid, 4.0D);
        NinjaCombat.scSound(u.target, "waterblast", SoundEvents.f_11917_, 3.0F, 0.6F);
        level.m_6263_(null, mid.f_82479_, mid.f_82480_, mid.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 0.6F);
        Vec3 away = NinjaCombat.flatDir(u.p, u.target);
        u.target.m_20256_(new Vec3(away.f_82479_ * 2.5D, 1.2D, away.f_82481_ * 2.5D));
        u.target.f_19864_ = true;
        NinjaCombat.shakeBoth(u.p, u.target, 2.5F);
        return true;
    }
}
