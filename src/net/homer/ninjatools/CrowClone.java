package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.Chakra;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * Itachi's crow clone, for players wearing Itachi's Mangekyo Sharingan: a hit from someone that would land on you lands on a
 * crow clone instead. You burst into ShinobiCraft's crows (narutomod:crow, cleared after CROW_TICKS), go unseen for a
 * moment and reappear behind them, while more crows swarm them: blinded and slowed (a genjutsu). Costs CHAKRA_COST of
 * your max chakra; COOLDOWN between clones. Logged as "[ninjatools/crows]".
 *
 * SRG names: m_6844_ getItemBySlot, m_7639_ DamageSource.getEntity, m_9236_ level, m_46467_ getGameTime, m_20182_
 * position, m_20206_ getBbHeight, m_20615_ EntityType.create, m_6034_ setPos, m_20334_ setDeltaMovement, m_7967_
 * addFreshEntity, m_146870_ discard, m_213877_ isRemoved, m_7292_ addEffect, m_8767_ sendParticles, m_5661_
 * displayClientMessage, m_7755_ getName, m_6084_ isAlive.
 */
final class CrowClone {
    private static final long COOLDOWN = 300L;
    private static final double CHAKRA_COST = 0.15D;
    private static final int BURST_CROWS = 10;
    private static final int SWARM_CROWS = 6;
    private static final int CROW_TICKS = 50;
    private static final int UNSEEN_TICKS = 12;
    private static final int GENJUTSU_TICKS = 60;
    private static final Logger LOG = LogManager.getLogger("ninjatools/crows");

    private record Crow(Entity crow, long until) {
    }

    private static final Map<ServerPlayer, Long> READY_AT = new WeakHashMap<>();
    private static final List<Crow> CROWS = new ArrayList<>();
    private static final Random RANDOM = new Random();

    private CrowClone() {
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY_AT.remove(p);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingAttackEvent.class, CrowClone::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(CrowClone::onServerTick);
    }

    /** Only Itachi's Mangekyo (ninjatools:itachi_mangekyo) has the crow clone. */
    static boolean itachiMangekyo(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof ItachiMangekyo;
    }

    private static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getSource().m_7639_() instanceof LivingEntity attacker)
                || attacker == p || !NinjaCombat.enabled.get() || !itachiMangekyo(p) || JutsuClash.busy(p)) {
            return;
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p);
        if (ready != null && now < ready && ready - now <= COOLDOWN) {
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * CHAKRA_COST;
        if (chakra.getAmount() < cost) {
            return;
        }
        chakra.set(chakra.getAmount() - cost);
        READY_AT.put(p, now + COOLDOWN);
        Cooldowns.start(p, "Crow Clone", COOLDOWN);
        event.setCanceled(true);
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 was = p.m_20182_().m_82520_(0.0D, p.m_20206_() * 0.5D, 0.0D);
        crows(level, was, BURST_CROWS, 0.6D);
        level.m_8767_(ParticleTypes.f_123755_, was.f_82479_, was.f_82480_, was.f_82481_, 20, 0.3D, 0.5D, 0.3D, 0.02D);
        NinjaCombat.appearBeside(p, attacker, true);
        p.m_7292_(new MobEffectInstance(MobEffects.f_19609_, UNSEEN_TICKS, 0, false, false));
        // The genjutsu: a swarm around their head.
        Vec3 head = attacker.m_20182_().m_82520_(0.0D, attacker.m_20206_() * 0.85D, 0.0D);
        crows(level, head, SWARM_CROWS, 0.25D);
        attacker.m_7292_(new MobEffectInstance(MobEffects.f_19610_, GENJUTSU_TICKS, 0));
        attacker.m_7292_(new MobEffectInstance(MobEffects.f_19597_, GENJUTSU_TICKS, 2));
        NinjaCombat.scSound(p, "genjutsu", SoundEvents.f_12317_, 1.0F, 0.8F);
        NinjaNet.shake(p, 0.5F);
        p.m_5661_(Component.m_237113_("CROW CLONE!").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        if (attacker instanceof ServerPlayer ap) {
            ap.m_5661_(Component.m_237113_("...a crow clone. Genjutsu!").m_130940_(ChatFormatting.RED), true);
        }
        LOG.info("Crow clone: {} dodged {}", p.m_7755_().getString(), attacker);
    }

    /** A burst of ShinobiCraft crows flying out from here. */
    private static void crows(ServerLevel level, Vec3 at, int count, double speed) {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("narutomod", "crow"));
        if (type == null) {
            return;
        }
        long until = level.m_46467_() + CROW_TICKS;
        for (int i = 0; i < count; i++) {
            Entity crow = type.m_20615_(level);
            if (crow == null) {
                continue;
            }
            double a = RANDOM.nextDouble() * Math.PI * 2.0D;
            crow.m_6034_(at.f_82479_ + Math.cos(a) * 0.3D, at.f_82480_ + RANDOM.nextDouble() * 0.4D, at.f_82481_ + Math.sin(a) * 0.3D);
            crow.m_20334_(Math.cos(a) * speed, 0.2D + RANDOM.nextDouble() * speed, Math.sin(a) * speed);
            level.m_7967_(crow);
            CROWS.add(new Crow(crow, until));
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CROWS.isEmpty()) {
            return;
        }
        Iterator<Crow> it = CROWS.iterator();
        while (it.hasNext()) {
            Crow c = it.next();
            if (c.crow().m_213877_()) {
                it.remove();
            } else if (c.crow().m_9236_().m_46467_() >= c.until()) {
                ((ServerLevel) c.crow().m_9236_()).m_8767_(ParticleTypes.f_123755_, c.crow().m_20185_(), c.crow().m_20186_(),
                        c.crow().m_20189_(), 3, 0.1D, 0.1D, 0.1D, 0.01D);
                c.crow().m_146870_();
                it.remove();
            }
        }
    }
}
