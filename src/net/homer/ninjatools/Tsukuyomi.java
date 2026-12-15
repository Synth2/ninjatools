package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.Chakra;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Tsukuyomi, Itachi's Ultimate: the Super key at full meter while wearing Itachi's Mangekyo, on someone who looks into
 * your eyes. For you it's over in an instant: you stay free. They hang on a cross in the black and red Tsukuyomi world
 * (TsukuyomiClient), stabbed again and again by a crowd of you (STAB_RAW every STAB_EVERY ticks from STAB_START) while
 * their body stands helpless for DURATION ticks; 72 hours pass for them. Then they collapse (BREAK_RAW, held COLLAPSE
 * ticks more) and come out of it broken: half their chakra gone, weak, slow and dizzy. A Sharingan breaks it in half
 * the time. Logged as "[ninjatools/tsukuyomi]".
 *
 * SRG names: m_20154_ getLookAngle, m_146892_ getEyePosition, m_142582_ hasLineOfSight, m_269291_ damageSources,
 * m_269104_ indirectMagic, m_6469_ hurt, f_19802_ invulnerableTime, m_8767_ sendParticles, m_7292_ addEffect,
 * f_8906_ connection, m_9829_ send, m_5661_ displayClientMessage, m_6084_ isAlive, m_213877_ isRemoved.
 */
final class Tsukuyomi {
    private static final int DURATION = 72;
    private static final int RESISTED = 36;
    static final int STAB_START = 12;
    static final int STAB_EVERY = 6;
    private static final float STAB_RAW = 10.0F;
    private static final float BREAK_RAW = 40.0F;
    private static final int COLLAPSE = 25;
    private static final int AFTER_TICKS = 140;
    private static final double CHAKRA_DRAIN = 0.5D;
    /** How directly a player must face you (cosine) to meet your eyes. */
    private static final double EYE_CONTACT = 0.6D;
    private static final ParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.6F, 0.0F, 0.02F), 1.4F);
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(0.9F, 0.05F, 0.05F), 2.0F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/tsukuyomi");

    private static final class Cast {
        final ServerPlayer caster;
        final LivingEntity target;
        final int length;
        final boolean resisted;
        int age;

        Cast(ServerPlayer caster, LivingEntity target, int length, boolean resisted) {
            this.caster = caster;
            this.target = target;
            this.length = length;
            this.resisted = resisted;
        }
    }

    private static final List<Cast> ACTIVE = new ArrayList<>();

    private Tsukuyomi() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Tsukuyomi::onServerTick);
    }

    static boolean active(LivingEntity e) {
        for (Cast c : ACTIVE) {
            if (c.caster == e || c.target == e) {
                return true;
            }
        }
        return false;
    }

    /** Players have to be looking at you; mobs and dummies always meet your eyes. */
    private static boolean eyeContact(ServerPlayer caster, LivingEntity target) {
        if (!target.m_142582_(caster)) {
            return false;
        }
        if (!(target instanceof ServerPlayer)) {
            return true;
        }
        Vec3 toCaster = caster.m_146892_().m_82546_(target.m_146892_()).m_82541_();
        return target.m_20154_().m_82526_(toCaster) >= EYE_CONTACT;
    }

    /** Starts it if they meet your eyes; false (meter kept) if they don't. */
    static boolean cast(ServerPlayer caster, LivingEntity target) {
        if (active(caster) || active(target)) {
            return false;
        }
        if (!eyeContact(caster, target)) {
            caster.m_5661_(Component.m_237113_("Tsukuyomi: they have to look into your eyes").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        boolean resisted = Kits.sharingan(target);
        int length = resisted ? RESISTED : DURATION;
        ACTIVE.add(new Cast(caster, target, length, resisted));
        NinjaCombat.freeze(target, length, null);
        NinjaNet.tsukuyomi(caster, length, false, caster.m_19879_());
        title(caster, "TSUKUYOMI", "");
        if (target instanceof ServerPlayer tp) {
            NinjaNet.tsukuyomi(tp, length, true, caster.m_19879_());
            title(tp, "TSUKUYOMI", "For the next 72 hours...");
        }
        NinjaCombat.scSound(caster, "sharingansfx", SoundEvents.f_12317_, 1.5F, 0.7F);
        NinjaSounds.at(caster, NinjaSounds.TSUKUYOMI, 2.0F, 1.0F);
        NinjaCombat.scSound(target, "genjutsu", SoundEvents.f_12317_, 1.5F, 0.6F);
        ServerLevel level = (ServerLevel) caster.m_9236_();
        Vec3 eyes = caster.m_146892_();
        level.m_8767_(RED, eyes.f_82479_, eyes.f_82480_, eyes.f_82481_, 20, 0.15D, 0.1D, 0.15D, 0.0D);
        NinjaCombat.ring(target, RED, 0.3D);
        LOG.info("Tsukuyomi: {} on {} ({} ticks{})", caster.m_7755_().getString(), target, length, resisted ? ", Sharingan" : "");
        return true;
    }

    private static void title(ServerPlayer p, String title, String subtitle) {
        p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
        p.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_(subtitle).m_130940_(ChatFormatting.GRAY)));
        p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_(title).m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD)));
        NinjaNet.shake(p, 1.0F);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) {
            return;
        }
        Iterator<Cast> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Cast c = it.next();
            c.age++;
            if (!c.caster.m_6084_() || !c.target.m_6084_() || c.target.m_213877_() || c.caster.m_213877_()) {
                breakOff(c);
                it.remove();
                continue;
            }
            if (c.age >= STAB_START && (c.age - STAB_START) % STAB_EVERY == STAB_EVERY / 2) {
                stab(c);
            }
            if (c.age >= c.length) {
                release(c);
                it.remove();
            }
        }
    }

    /** One of the countless stabs inside the genjutsu. */
    private static void stab(Cast c) {
        LivingEntity t = c.target;
        t.f_19802_ = 0;
        t.m_6469_(net.narutomod.item.ItemJutsu.causeJutsuDamage(c.caster, c.caster), PvpMelee.jutsuShare(t, STAB_RAW));
        ServerLevel level = (ServerLevel) t.m_9236_();
        double y = t.m_20186_() + t.m_20206_() * 0.6D;
        level.m_8767_(BLOOD, t.m_20185_(), y, t.m_20189_(), 12, 0.25D, 0.3D, 0.25D, 0.0D);
        level.m_8767_(ParticleTypes.f_123797_, t.m_20185_(), y, t.m_20189_(), 6, 0.3D, 0.3D, 0.3D, 0.1D);
        NinjaCombat.scSound(t, "heartbeat", SoundEvents.f_12317_, 0.8F, 0.6F);
    }

    /** It ends: 72 hours have passed for them. */
    private static void release(Cast c) {
        LivingEntity t = c.target;
        NinjaCombat.unfreeze(t);
        t.f_19802_ = 0;
        t.m_6469_(net.narutomod.item.ItemJutsu.causeJutsuDamage(c.caster, c.caster), PvpMelee.jutsuShare(t, c.resisted ? BREAK_RAW / 2.0F : BREAK_RAW));
        NinjaCombat.freeze(t, c.resisted ? COLLAPSE / 2 : COLLAPSE, null);
        int after = c.resisted ? AFTER_TICKS / 2 : AFTER_TICKS;
        t.m_7292_(new MobEffectInstance(MobEffects.f_19597_, after, 1));
        t.m_7292_(new MobEffectInstance(MobEffects.f_19613_, after, 1));
        t.m_7292_(new MobEffectInstance(MobEffects.f_19604_, after, 0));
        if (t instanceof ServerPlayer tp) {
            Chakra.PathwayPlayer chakra = Chakra.pathway(tp);
            double drain = chakra.getMax() * (c.resisted ? CHAKRA_DRAIN / 2.0D : CHAKRA_DRAIN);
            chakra.set(Math.max(0.0D, chakra.getAmount() - drain));
            tp.m_5661_(Component.m_237113_(c.resisted ? "Your Sharingan broke the genjutsu early..."
                    : "72 hours... in an instant.").m_130940_(ChatFormatting.RED), true);
        }
        c.caster.m_5661_(Component.m_237113_("TSUKUYOMI").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        ServerLevel level = (ServerLevel) t.m_9236_();
        level.m_8767_(ParticleTypes.f_123755_, t.m_20185_(), t.m_20186_() + 1.0D, t.m_20189_(), 25, 0.4D, 0.6D, 0.4D, 0.02D);
        LOG.info("Tsukuyomi over: {} now at {} hp", t, t.m_21223_());
    }

    /** One of them died or left: clear both screens. */
    private static void breakOff(Cast c) {
        NinjaCombat.unfreeze(c.target);
        NinjaNet.tsukuyomi(c.caster, 0, false, 0);
        if (c.target instanceof ServerPlayer tp) {
            NinjaNet.tsukuyomi(tp, 0, true, 0);
        }
        LOG.info("Tsukuyomi broken off at tick {}", c.age);
    }
}
