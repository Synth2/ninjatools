package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.item.ItemSharingan;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Izanagi (Danzo against Sasuke): the Eye key while wearing any Sharingan (ItemSharingan.Base: Sharingan, Mangekyo,
 * Eternal, Ninjatools' own). For DURATION ticks every death is an illusion: a hit that would kill (or a death that gets
 * through) never happened - you fade where you stood and stand behind your killer at full health (with no killer: back
 * on the last ground you stood on). When the time is up the eye closes for good: the Sharingan item is REMOVED
 * (the user's choice, 2026-11-12). Sneak + the key is Izanami.
 * Must init BEFORE KO: its LivingDamageEvent listener (LOW) cancels the lethal hit before KO (LOWEST) downs the player.
 * Logged as "[ninjatools/izanagi]".
 *
 * SRG names: m_6844_ getItemBySlot, m_8061_ setItemSlot, m_41720_ getItem, m_150109_ getInventory, m_6643_
 * getContainerSize, m_8020_ getItem(slot), m_6836_ setItem, f_41583_ ItemStack.EMPTY, m_21153_ setHealth, m_21233_
 * getMaxHealth, m_21223_ getHealth, m_20095_ clearFire, f_19789_ fallDistance, f_19802_ invulnerableTime, m_20096_
 * onGround, m_9774_ connection.teleport, m_45756_ noCollision(entity, box), m_82386_ AABB.move, m_7639_
 * DamageSource.getEntity, m_129921_ getTickCount, m_7292_ addEffect, f_19610_ BLINDNESS, f_123755_ LARGE_SMOKE,
 * m_6144_ isShiftKeyDown.
 */
final class Izanagi {
    static final int DURATION = 1200;
    private static final double BEHIND = 2.5D;
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(0.85F, 0.05F, 0.05F), 1.0F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/izanagi");

    private static final class Cast {
        final long until;
        ServerLevel safeLevel;
        Vec3 safe;
        int undone;

        Cast(long until) {
            this.until = until;
        }
    }

    private static final Map<UUID, Cast> ACTIVE = new HashMap<>();

    private Izanagi() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, LivingDamageEvent.class, Izanagi::onDamage);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingDeathEvent.class, Izanagi::onDeath);
        MinecraftForge.EVENT_BUS.addListener(Izanagi::onServerTick);
    }

    static boolean wearingSharingan(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof ItemSharingan.Base;
    }

    static boolean active(Entity e) {
        return ACTIVE.containsKey(e.m_20148_());
    }

    /** The Eye key; sneaking = Izanami. */
    static void key(ServerPlayer p) {
        if (p.m_6144_()) {
            Izanami.arm(p);
            return;
        }
        MinecraftServer server = p.m_20194_();
        long now = server.m_129921_();
        Cast c = ACTIVE.get(p.m_20148_());
        if (c != null) {
            bar(p, "Izanagi: " + Math.max(1L, (c.until - now + 19L) / 20L) + "s left");
            return;
        }
        if (!wearingSharingan(p)) {
            bar(p, "Izanagi needs a Sharingan on");
            return;
        }
        c = new Cast(now + DURATION);
        c.safeLevel = (ServerLevel) p.m_9236_();
        c.safe = p.m_20182_();
        ACTIVE.put(p.m_20148_(), c);
        title(p, "IZANAGI", DURATION / 20 + "s: death is an illusion - then the eye closes for good");
        NinjaCombat.scSound(p, "sharingansfx", SoundEvents.f_12317_, 1.0F, 0.8F);
        Vec3 eyes = p.m_146892_();
        ((ServerLevel) p.m_9236_()).m_8767_(RED, eyes.f_82479_, eyes.f_82480_, eyes.f_82481_, 12, 0.2D, 0.2D, 0.2D, 0.0D);
        LOG.info("{} casts Izanagi ({} ticks)", p.m_7755_().getString(), DURATION);
    }

    /**
     * The price both jutsus pay: the Sharingan they wear (else the first one they carry) is gone. Ends Izanagi too.
     */
    static void loseEye(ServerPlayer p, String jutsu) {
        ACTIVE.remove(p.m_20148_());
        String lost = null;
        ItemStack head = p.m_6844_(EquipmentSlot.HEAD);
        if (head.m_41720_() instanceof ItemSharingan.Base) {
            lost = head.m_41786_().getString();
            p.m_8061_(EquipmentSlot.HEAD, ItemStack.f_41583_);
        } else {
            Inventory inv = p.m_150109_();
            for (int i = 0; i < inv.m_6643_(); i++) {
                ItemStack s = inv.m_8020_(i);
                if (s.m_41720_() instanceof ItemSharingan.Base) {
                    lost = s.m_41786_().getString();
                    inv.m_6836_(i, ItemStack.f_41583_);
                    break;
                }
            }
        }
        p.m_7292_(new MobEffectInstance(MobEffects.f_19610_, 60, 0, false, false));
        NinjaCombat.scSound(p, "genjutsu", SoundEvents.f_12317_, 0.8F, 0.7F);
        p.m_213846_(Component.m_237113_(jutsu + ": your " + (lost == null ? "Sharingan" : lost) + " has closed for good.")
                .m_130940_(ChatFormatting.DARK_RED));
        LOG.info("{} loses the eye to {} ({})", p.m_7755_().getString(), jutsu, lost == null ? "none found" : lost);
    }

    private static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getAmount() < p.m_21223_()) {
            return;
        }
        Cast c = ACTIVE.get(p.m_20148_());
        if (c == null) {
            return;
        }
        event.setCanceled(true);
        undo(p, c, event.getSource().m_7639_());
    }

    private static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        Cast c = ACTIVE.get(p.m_20148_());
        if (c == null) {
            return;
        }
        event.setCanceled(true);
        undo(p, c, event.getSource().m_7639_());
    }

    /** That death never happened. */
    private static void undo(ServerPlayer p, Cast c, Entity killer) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 was = p.m_20182_();
        NinjaNet.afterimage(p, 0);
        level.m_8767_(ParticleTypes.f_123755_, was.f_82479_, was.f_82480_ + 1.0D, was.f_82481_, 8, 0.25D, 0.5D, 0.25D, 0.01D);
        p.m_21153_(p.m_21233_());
        p.m_20095_();
        p.f_19789_ = 0.0F;
        p.f_19802_ = 20;
        p.m_20256_(Vec3.f_82478_);
        p.f_19864_ = true;
        String where = "stays";
        if (killer instanceof LivingEntity k && k != p && k.m_9236_() == level) {
            Vec3 look = k.m_20154_();
            Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
            flat = flat.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : flat.m_82541_();
            Vec3 to = k.m_20182_().m_82546_(flat.m_82490_(BEHIND));
            if (level.m_45756_(p, p.m_20191_().m_82386_(to.f_82479_ - was.f_82479_, to.f_82480_ - was.f_82480_, to.f_82481_ - was.f_82481_))) {
                float yaw = (float) (Math.toDegrees(Math.atan2(flat.f_82481_, flat.f_82479_)) - 90.0D);
                p.f_8906_.m_9774_(to.f_82479_, to.f_82480_, to.f_82481_, yaw, 0.0F);
                where = "behind " + k.m_7755_().getString();
            }
        } else if (c.safe != null && c.safeLevel == level) {
            p.f_8906_.m_9774_(c.safe.f_82479_, c.safe.f_82480_, c.safe.f_82481_, p.m_146908_(), p.m_146909_());
            where = "last ground";
        }
        c.undone++;
        bar(p, "Izanagi: that death never happened");
        NinjaCombat.scSound(p, "sharingansfx", SoundEvents.f_12317_, 0.8F, 1.2F);
        if (killer instanceof ServerPlayer kp && kp != p) {
            bar(kp, p.m_7755_().getString() + " was an illusion");
        }
        LOG.info("{} death undone (#{}, {}, by {})", p.m_7755_().getString(), c.undone, where,
                killer == null ? "nobody" : killer.m_7755_().getString());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.m_129921_();
        for (Map.Entry<UUID, Cast> e : new ArrayList<>(ACTIVE.entrySet())) {
            ServerPlayer p = server.m_6846_().m_11259_(e.getKey());
            Cast c = e.getValue();
            if (p == null) {
                // Logged out mid-cast: the eye is not paid for, so the cast is simply over.
                ACTIVE.remove(e.getKey());
                continue;
            }
            if (now >= c.until) {
                LOG.info("{} Izanagi over ({} deaths undone)", p.m_7755_().getString(), c.undone);
                loseEye(p, "Izanagi");
                continue;
            }
            if (now % 10L == 0L && p.m_20096_()) {
                c.safeLevel = (ServerLevel) p.m_9236_();
                c.safe = p.m_20182_();
            }
            if ((c.until - now) % 20L == 0L) {
                bar(p, "Izanagi " + (c.until - now) / 20L + "s");
            }
        }
    }

    static void bar(ServerPlayer p, String text) {
        p.m_5661_(Component.m_237113_(text).m_130940_(ChatFormatting.RED), true);
    }

    static void title(ServerPlayer p, String title, String sub) {
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(5, 40, 15));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_(title).m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD)));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_(sub).m_130940_(ChatFormatting.GRAY)));
    }
}
