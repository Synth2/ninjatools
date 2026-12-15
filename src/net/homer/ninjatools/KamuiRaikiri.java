package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemMangekyoSharinganObito;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Kakashi's Ultimate (Ultimates.KAMUI_RAIKIRI): KAMUI RAIKIRI, wearing Obito's Mangekyo (ShinobiCraft's
 * ItemMangekyoSharinganObito; nothing like it in ShinobiCraft, which has Chidori, the Lightning Hound and Obito's own
 * Kamui). He charges a Raikiri in his hand (screens dim, both held), a Kamui swirl opens by his hand and another right in
 * front of them: he goes through and drives the Raikiri into them, no run-up, then the swirl takes him back where he
 * stood. Logged as "[ninjatools/kamuiraikiri]".
 */
final class KamuiRaikiri {
    private static final Logger LOG = LogManager.getLogger("ninjatools/kamuiraikiri");
    private static final int CHARGE = 22;
    private static final int THROUGH = CHARGE + 4;
    private static final int BACK = THROUGH + 14;
    private static final int END = BACK + 4;
    private static final float RAIKIRI_RAW = 170.0F;
    private static final ParticleOptions KAMUI = new DustParticleOptions(new Vector3f(0.08F, 0.05F, 0.12F), 1.6F);
    private static final ParticleOptions BOLT = new DustParticleOptions(new Vector3f(0.75F, 0.9F, 1.0F), 1.0F);

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity t;
        final ServerLevel level;
        final Vec3 home;
        final float homeYaw;
        /** ShinobiCraft's own Chidori in his hand (drawn by ChidoriLook: the lightning the user liked). */
        net.narutomod.entity.EntityChidori.EC raikiri;
        int age;

        Ult(ServerPlayer p, LivingEntity t) {
            this.p = p;
            this.t = t;
            this.level = (ServerLevel) p.m_9236_();
            this.home = p.m_20182_();
            this.homeYaw = p.m_146908_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();

    private KamuiRaikiri() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(KamuiRaikiri::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return p.m_6844_(EquipmentSlot.HEAD).m_41720_() == ItemMangekyoSharinganObito.helmet();
    }

    static boolean busy(ServerPlayer p) {
        for (Ult u : ULTS) {
            if (u.p == p) {
                return true;
            }
        }
        return false;
    }

    static void start(ServerPlayer p, LivingEntity t) {
        Ult u = new Ult(p, t);
        ULTS.add(u);
        NinjaCombat.holdPose(p, "ninjatools:chidori_run");
        NinjaCombat.freeze(p, CHARGE, null);
        NinjaCombat.freeze(t, THROUGH + 2, null);
        NinjaNet.superFx(p, 0, CHARGE);
        NinjaNet.slowMo(p, CHARGE);
        if (t instanceof ServerPlayer tp) {
            NinjaNet.superFx(tp, 0, CHARGE);
            NinjaNet.slowMo(tp, CHARGE);
        }
        Component title = Component.m_237113_("KAMUI RAIKIRI").m_130944_(ChatFormatting.AQUA, ChatFormatting.BOLD);
        for (ServerPlayer o : u.level.m_6907_()) {
            if (o.m_20182_().m_82554_(p.m_20182_()) < 96.0D) {
                o.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                o.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
            }
        }
        NinjaCombat.scSound(u.level, p.m_20182_(), "chidori", SoundEvents.f_12090_, 3.0F, 1.0F);
        try {
            u.raikiri = new net.narutomod.entity.EntityChidori.EC(p, 0.0D, THROUGH + 6);
            u.level.m_7967_(u.raikiri);
        } catch (RuntimeException ex) {
            LOG.warn("no Chidori in hand: {}", ex.toString());
        }
        LOG.info("{} -> {}", p.m_7755_().getString(), t.m_7755_().getString());
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            boolean done;
            try {
                done = tick(u);
            } catch (RuntimeException ex) {
                LOG.error("Kamui Raikiri failed", ex);
                done = true;
            }
            if (done) {
                it.remove();
            }
        }
    }

    /** His right hand, about where the Raikiri crackles. */
    private static Vec3 hand(ServerPlayer p) {
        Vec3 look = NinjaCombat.flatLook(p);
        Vec3 right = new Vec3(-look.f_82481_, 0.0D, look.f_82479_);
        return p.m_20182_().m_82520_(0.0D, 1.1D, 0.0D).m_82549_(look.m_82490_(0.5D)).m_82549_(right.m_82490_(0.35D));
    }

    private static boolean tick(Ult u) {
        u.age++;
        if (!u.p.m_6084_() || u.p.m_9236_() != u.level) {
            return true;
        }
        LivingEntity t = u.t;
        if (u.age < CHARGE) {
            // The Raikiri: lightning in his hand, louder and wilder as it builds.
            Vec3 h = hand(u.p);
            if (u.age % 5 == 0) {
                NinjaCombat.scSound(u.level, h, "electricity", SoundEvents.f_12090_, 1.5F, 1.4F);
            }
            if (u.age == CHARGE - 8 && t.m_6084_()) {
                // Two Kamui swirls open: by his hand, and in front of them.
                NinjaNet.kamui(u.level, h.m_82549_(NinjaCombat.flatLook(u.p).m_82490_(0.6D)), 1.6F, 14);
                NinjaNet.kamui(u.level, front(u).m_82520_(0.0D, 1.1D, 0.0D), 1.6F, 14);
            }
            if (u.age == CHARGE - 8) {
                NinjaCombat.scSound(u.level, u.p.m_20182_(), "kamui", SoundEvents.f_12090_, 2.0F, 1.0F);
            }
            return false;
        }
        if (u.age == CHARGE && t.m_6084_()) {
            // Through the Kamui: he's in front of them, the Raikiri already in.
            Vec3 at = front(u);
            float yaw = (float) Math.toDegrees(Math.atan2(-(t.m_20185_() - at.f_82479_), t.m_20189_() - at.f_82481_));
            u.p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, 0.0F);
            u.p.m_183634_();
            NinjaCombat.animate(u.p, "ninjatools:chidori_impale", 1.2F);
            if (u.raikiri != null) {
                // The lightning goes into them: big bolts from the hand (ChidoriLook), the hand's Chidori spent.
                for (int i = 0; i < 5; i++) {
                    Vec3 c0 = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.55D, 0.0D);
                    Vec3 end = c0.m_82520_((u.level.f_46441_.m_188500_() - 0.5D) * 5.0D, (u.level.f_46441_.m_188500_() - 0.3D) * 3.0D,
                            (u.level.f_46441_.m_188500_() - 0.5D) * 5.0D);
                    for (ServerPlayer o : u.level.m_6907_()) {
                        if (o.m_20182_().m_82554_(c0) < 96.0D) {
                            NinjaNet.chidoriBolt(o, c0, end, ChidoriLook.STYLE_BLUE, 10);
                        }
                    }
                }
            }
            Vec3 chest = t.m_20182_().m_82520_(0.0D, t.m_20206_() * 0.55D, 0.0D);
            t.f_19802_ = 0;
            t.m_6469_(ItemJutsu.causeJutsuDamage(u.p, u.p), PvpMelee.jutsuShare(t, RAIKIRI_RAW));
            NinjaCombat.holdPose(t, "ninjatools:gut_punched");
            NinjaNet.airSlice(u.level, AirSliceClient.HIT, chest, new Vec3(4.0D, 1.0D, 0.0D), 10);
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3.0D;
                Vec3 end = chest.m_82520_(Math.cos(a) * 2.5D, (i % 2 == 0 ? 1.0D : -0.6D), Math.sin(a) * 2.5D);
                u.level.m_7967_(new EntityLightningArc.Base(u.level, chest, end, 0xC8E6FF, 4, 0.6F, 1.0F));
            }
            u.level.m_8767_(ParticleTypes.f_175830_, chest.f_82479_, chest.f_82480_, chest.f_82481_, 60, 0.6D, 0.6D, 0.6D, 0.6D);
            NinjaCombat.scSound(u.level, chest, "lightning_shoot", SoundEvents.f_11913_, 3.0F, 1.0F);
            u.level.m_6263_(null, chest.f_82479_, chest.f_82480_, chest.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 2.0F, 1.3F);
            NinjaNet.shake(u.p, 2.0F);
            NinjaNet.shake(t, 3.0F);
            LOG.info("Raikiri through the Kamui into {}", t.m_7755_().getString());
        }
        if (u.age == THROUGH && t.m_6084_()) {
            // Off the blade, thrown back.
            Vec3 back = t.m_20182_().m_82546_(u.p.m_20182_());
            back = new Vec3(back.f_82479_, 0.0D, back.f_82481_);
            back = back.m_82556_() < 1.0E-4D ? new Vec3(0, 0, 1) : back.m_82541_();
            unpose(t);
            NinjaCombat.freeze(t, 1, new Vec3(back.f_82479_ * 1.6D, 0.55D, back.f_82481_ * 1.6D));
            NinjaCombat.trackLaunch(u.p, t);
        }
        if (u.age == THROUGH && u.raikiri != null) {
            u.raikiri.m_146870_();
            u.raikiri = null;
        }
        if (u.age == BACK - 8) {
            // The Kamui takes him back: a swirl swallows him.
            NinjaNet.kamui(u.level, u.p.m_20182_().m_82520_(0.0D, 1.0D, 0.0D), 1.8F, 12);
        }
        if (u.age == BACK) {
            // The Kamui takes him back where he stood.
            NinjaCombat.scSound(u.level, u.p.m_20182_(), "kamui", SoundEvents.f_12090_, 1.5F, 1.2F);
            u.p.f_8906_.m_9774_(u.home.f_82479_, u.home.f_82480_, u.home.f_82481_, u.homeYaw, u.p.m_146909_());
            u.p.m_183634_();
        }
        return u.age >= END;
    }

    /** Where he comes out: just in front of them, on his side. */
    private static Vec3 front(Ult u) {
        Vec3 d = u.home.m_82546_(u.t.m_20182_());
        d = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
        d = d.m_82556_() < 1.0E-4D ? new Vec3(0, 0, 1) : d.m_82541_();
        return u.t.m_20182_().m_82549_(d.m_82490_(u.t.m_20205_() * 0.5D + 0.9D));
    }

    /** A Kamui swirl: dark arms spiralling in to a point, quick. */
    private static void swirl(Ult u, Vec3 c, int step) {
        double r = 1.4D - step * 0.12D;
        for (int arm = 0; arm < 3; arm++) {
            for (int i = 0; i < 6; i++) {
                double k = i / 6.0D;
                double a = arm * Math.PI * 2.0D / 3.0D + k * Math.PI * 1.5D + step * 0.6D;
                double rr = Math.max(0.1D, r * (1.0D - k));
                u.level.m_8767_(KAMUI, c.f_82479_ + Math.cos(a) * rr, c.f_82480_ + Math.sin(a) * rr * 0.9D, c.f_82481_ + Math.sin(a + 1.0D) * rr * 0.3D,
                        1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
        u.level.m_8767_(ParticleTypes.f_123760_, c.f_82479_, c.f_82480_, c.f_82481_, 3, 0.2D, 0.2D, 0.2D, 0.3D);
    }

    private static void unpose(LivingEntity e) {
        try {
            if (net.narutomod.CustomAnimations.isPlaying(e, "ninjatools:gut_punched")) {
                net.narutomod.CustomAnimations.stopAnimation(e);
            }
        } catch (RuntimeException ignored) {
            // ShinobiCraft's animation code changed.
        }
    }
}
