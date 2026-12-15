package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntityRasengan;
import net.narutomod.entity.EntityRasenshuriken;
import net.narutomod.entity.EntityScalableProjectile;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Kurama cloak Ultimate (Ultimates.DOUBLE_RASENSHURIKEN): two golden chakra arms (ChakraArmsClient) rise out of your
 * back, each forming a ShinobiCraft Rasenshuriken over your shoulders (FORM ticks, you stand still), then they throw
 * them one after the other (STAGGER) at the target; the shurikens home in and burst as ShinobiCraft's own do.
 * Each Rasenshuriken is held by an invisible bat (ShinobiCraft would otherwise put it in a player's hand), kept from
 * launching itself while forming (ticksAlive held under its grow time), its damage credited to you; thrown by shooting
 * it at the target again every tick (homing; ShinobiCraft only flies sage Rasenshurikens by itself).
 * Logged as "[ninjatools/doublerasenshuriken]".
 *
 * SRG names: m_82426_ BlockHitResult.miss, m_274446_ BlockPos.containing, m_82443_ getEntity, m_82450_ getLocation,
 * m_6094_ isPushable, m_142391_ shouldBeSaved, m_7334_ push, m_20270_ distanceTo, m_6686_ shoot, f_82478_ Vec3.ZERO, m_146892_ getEyePosition, m_20154_ getLookAngle, m_146908_ getYRot, m_20182_ position, m_6021_ teleportTo,
 * m_20334_ setDeltaMovement, m_146870_ discard, m_213877_ isRemoved, m_6084_ isAlive, m_7967_ addFreshEntity,
 * m_20615_ create, m_21557_ setNoAi, m_6842_ setInvisible, m_20242_ setNoGravity, m_20331_ setInvulnerable,
 * m_20225_ setSilent, m_19879_ getId, m_7755_ getName, m_7640_ getDirectEntity, m_7639_ getEntity, m_20206_ getBbHeight,
 * f_8906_ connection, m_9829_ send, m_5661_ displayClientMessage.
 */
final class DoubleRasenshuriken {
    private static final float POWER = 4.0F;
    private static final float DAMAGE_MULTIPLIER = 6.0F;
    private static final int FORM = 50;
    private static final int STAGGER = 6;
    /** Blocks per tick in flight. */
    private static final float SPEED = 1.6F;
    /** Given up on if still flying after this long. */
    private static final int LIFE = 300;
    private static final double SIDE = 2.4D;
    private static final double UP = 3.4D;
    private static final double BACK = 0.6D;
    private static final float ARM_WIDTH = 0.6F;
    private static final Logger LOG = LogManager.getLogger("ninjatools/doublerasenshuriken");

    private static final class Throw {
        final ServerPlayer p;
        final LivingEntity target;
        final Bat[] holders = new Bat[2];
        final Held[] shurikens = new Held[2];
        final boolean[] launched = new boolean[2];
        final boolean[] gone = new boolean[2];
        final boolean[] burst = new boolean[2];
        int age;

        Throw(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
        }
    }

    private static final List<Throw> THROWS = new ArrayList<>();

    /**
     * ShinobiCraft's Rasenshuriken bursts on anything it touches (push) or flies into (forwardsRaycast). This one
     * ignores you, the bats and its twin, and touches nothing until it's thrown. Never saved.
     */
    static final class Held extends EntityRasenshuriken.EC {
        final List<Entity> ignore = new ArrayList<>();
        boolean thrown;

        Held(LivingEntity holder, float scale) {
            super(holder, scale);
            impactDamageMultiplier = DAMAGE_MULTIPLIER;
        }

        @Override
        public void m_7334_(Entity entity) {
            if (thrown && !ignore.contains(entity) && !(entity instanceof Held)) {
                super.m_7334_(entity);
            }
        }

        @Override
        protected HitResult forwardsRaycast(boolean entities, boolean blocks, Entity exclude) {
            HitResult hit = super.forwardsRaycast(entities, blocks, exclude);
            if (hit instanceof EntityHitResult eh && (!thrown || ignore.contains(eh.m_82443_()) || eh.m_82443_() instanceof Held)) {
                return BlockHitResult.m_82426_(hit.m_82450_(), Direction.UP, BlockPos.m_274446_(hit.m_82450_()));
            }
            return hit;
        }

        @Override
        public boolean m_6094_() {
            return false;
        }

        @Override
        public boolean m_142391_() {
            return false;
        }
    }

    private DoubleRasenshuriken() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(DoubleRasenshuriken::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, DoubleRasenshuriken::onAttacked);
    }

    /** Kurama's cloak (or Six Paths Mode's), like the Kurama chakra arms. */
    static boolean available(ServerPlayer p) {
        return KuramaArms.allowed(p);
    }

    static boolean busy(ServerPlayer p) {
        for (Throw t : THROWS) {
            if (t.p == p) {
                return true;
            }
        }
        return false;
    }

    /** Your own Rasenshurikens never hurt you, and the bats holding them can't be hurt. */
    private static void onAttacked(LivingAttackEvent event) {
        Entity by = event.getSource().m_7640_();
        for (Throw t : THROWS) {
            for (int i = 0; i < 2; i++) {
                if (event.getEntity() == t.holders[i] || event.getEntity() == t.p && (by == t.shurikens[i] || by == t.holders[i])) {
                    event.setCanceled(true);
                    return;
                }
            }
        }
    }

    static void start(ServerPlayer p, LivingEntity target) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Throw t = new Throw(p, target);
        try {
            for (int i = 0; i < 2; i++) {
                Bat holder = EntityType.f_20549_.m_20615_(level);
                if (holder == null) {
                    end(t);
                    return;
                }
                holder.m_21557_(true);
                holder.m_6842_(true);
                holder.m_20242_(true);
                holder.m_20331_(true);
                holder.m_20225_(true);
                Vec3 at = spot(p, i);
                holder.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
                level.m_7967_(holder);
                t.holders[i] = holder;
                Held s = new Held(holder, POWER);
                s.setDamageSource(ItemJutsu.causeJutsuDamageBypassArmor(s, p));
                level.m_7967_(s);
                t.shurikens[i] = s;
            }
            for (Held s : t.shurikens) {
                s.ignore.add(p);
                s.ignore.add(t.holders[0]);
                s.ignore.add(t.holders[1]);
            }
        } catch (RuntimeException ex) {
            LOG.error("Double Rasenshuriken failed", ex);
            end(t);
            return;
        }
        THROWS.add(t);
        NinjaCombat.freeze(p, FORM, null);
        NinjaNet.chakraArms(p, new int[]{t.shurikens[0].m_19879_(), t.shurikens[1].m_19879_()}, FORM + STAGGER + 4, 8, ARM_WIDTH);
        NinjaCombat.scSound(p, "rasenshuriken", SoundEvents.f_11705_, 2.0F, 1.0F);
        Component title = Component.m_237113_("DOUBLE RASENSHURIKEN").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer sp : new ServerPlayer[] {p, target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
                sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("Kurama's chakra arms").m_130940_(ChatFormatting.YELLOW)));
                NinjaNet.shake(sp, 1.0F);
            }
        }
        LOG.info("{} Double Rasenshuriken at {}", p.m_7755_().getString(), target.m_7755_().getString());
    }

    /** Over your left (0) or right (1) shoulder, up high, a little behind you. */
    private static Vec3 spot(ServerPlayer p, int side) {
        double yaw = Math.toRadians(p.m_146908_());
        Vec3 forward = new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
        Vec3 right = new Vec3(-forward.f_82481_, 0.0D, forward.f_82479_);
        return p.m_20182_().m_82549_(right.m_82490_(side == 0 ? -SIDE : SIDE)).m_82549_(forward.m_82490_(-BACK)).m_82520_(0.0D, UP, 0.0D);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || THROWS.isEmpty()) {
            return;
        }
        Iterator<Throw> it = THROWS.iterator();
        while (it.hasNext()) {
            Throw t = it.next();
            if (tick(t)) {
                end(t);
                it.remove();
            }
        }
    }

    /** True when it's over. */
    private static boolean tick(Throw t) {
        t.age++;
        if (!t.p.m_6084_() || t.age > LIFE) {
            LOG.info("Double Rasenshuriken over at tick {} (player alive {})", t.age, t.p.m_6084_());
            return true;
        }
        boolean any = false;
        for (int i = 0; i < 2; i++) {
            Held s = t.shurikens[i];
            if (s.m_213877_()) {
                if (!t.gone[i]) {
                    t.gone[i] = true;
                    LOG.info("Double Rasenshuriken: {} gone at tick {} (thrown {}, burst {}, at {})", i == 0 ? "left" : "right",
                            t.age, s.thrown, s.getImpactTicks() > 0, s.m_20182_());
                }
                continue;
            }
            any = true;
            if (!t.launched[i]) {
                holdForming(s);
                // ShinobiCraft puts the shuriken a bit off its holder: move the bat so the shuriken lands on the spot.
                Vec3 off = s.m_20182_().m_82546_(t.holders[i].m_20182_());
                if (t.age <= 1 || off.m_82553_() > 8.0D) {
                    off = Vec3.f_82478_;
                }
                Vec3 at = spot(t.p, i).m_82546_(off);
                t.holders[i].m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
                t.holders[i].m_20334_(0.0D, 0.0D, 0.0D);
                if (t.age >= FORM + i * STAGGER && t.target.m_6084_()) {
                    t.launched[i] = true;
                    s.thrown = true;
                    NinjaCombat.animate(t.p, "side_kick", 1.0F);
                    NinjaCombat.scSound(t.p, "rasenshuriken", SoundEvents.f_11705_, 1.5F, 1.3F);
                    LOG.info("Double Rasenshuriken: {} thrown", i == 0 ? "left" : "right");
                }
            }
            // Thrown: homes in on where they are now, every tick until it bursts (ShinobiCraft only flies sage ones itself).
            if (t.launched[i] && s.getImpactTicks() > 0 && !t.burst[i]) {
                t.burst[i] = true;
                LOG.info("Double Rasenshuriken: {} burst at {} ({} blocks from target)", i == 0 ? "left" : "right", s.m_20182_(),
                        String.format("%.1f", s.m_20270_(t.target)));
            }
            if (t.launched[i] && s.getImpactTicks() <= 0 && t.target.m_6084_()) {
                Vec3 to = t.target.m_20182_().m_82520_(0.0D, t.target.m_20206_() * 0.5D, 0.0D).m_82546_(s.m_20182_());
                s.m_6686_(to.f_82479_, to.f_82480_, to.f_82481_, SPEED, 0.0F);
                if (t.age % 10 == 0) {
                    LOG.info("Double Rasenshuriken: {} flying, {} blocks to go", i == 0 ? "left" : "right", String.format("%.1f", to.m_82553_()));
                }
            }
        }
        return !any;
    }

    /** Keeps it from launching itself at whatever the bat looks at: just under its grow time (so it's full size). */
    private static void holdForming(EntityRasenshuriken.EC s) {
        try {
            Field grow = EntityRasengan.EC.class.getDeclaredField("growTime");
            grow.setAccessible(true);
            Field alive = EntityScalableProjectile.Base.class.getDeclaredField("ticksAlive");
            alive.setAccessible(true);
            int limit = grow.getInt(s) - 1;
            if (alive.getInt(s) > limit) {
                alive.setInt(s, limit);
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.error("Couldn't hold the Rasenshuriken", ex);
        }
    }

    private static void end(Throw t) {
        NinjaNet.chakraArms(t.p, new int[0], 0, 1, ARM_WIDTH);
        for (int i = 0; i < 2; i++) {
            if (t.shurikens[i] != null && !t.shurikens[i].m_213877_() && t.shurikens[i].getImpactTicks() <= 0) {
                t.shurikens[i].m_146870_();
            }
            if (t.holders[i] != null && !t.holders[i].m_213877_()) {
                t.holders[i].m_146870_();
            }
        }
    }
}
