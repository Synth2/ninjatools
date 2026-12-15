package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntityKirin;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModBlocks;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Sasuke's Ultimate (Super at full meter with Sasuke's Rinnegan; Ultimates.KIRIN): Chibaku Tensei, then a black-flame
 * Kirin.
 * 1. UPPERCUT: you flash in front of them and punch them RISE blocks up (RISE_TICKS).
 * 2. CHIBAKU TENSEI: at the top, the Six Paths Seal's planetoid (Planetoid, taking real blocks: torn out of the ground below, flying
 *    into a SHELL around them, closing over SPREAD ticks) with them held at its exact centre. ShinobiCraft's own
 *    Chibaku Tensei pulled them out under its sphere, so it isn't used. KIRIN_AT ticks in, ShinobiCraft's Kirin forms in
 *    the sky above you (it gathers for 60 ticks, then dives), named BLACK so RenderBlackKirin draws it in Amaterasu's
 *    black fire, aimed at the sphere's centre (aim), so it strikes about as the shell closes.
 * 3. IMPACT: when it strikes (or MAX_TICKS pass): IMPACT_SHARE of their max health, Amaterasu on them, and the
 *    sphere blown apart at once (Planetoid.explode), its pieces flying out in black fire; Amaterasu is left burning
 *    on the ground below.
 * Logged as "[ninjatools/kirin]".
 *
 * SRG names: m_9774_ teleport, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_ resetFallDistance, m_6034_
 * setPos, m_6593_ setCustomName, m_7967_ addFreshEntity, m_146870_ discard, m_213877_ isRemoved, m_6469_ hurt,
 * m_7292_ addEffect, m_21233_ getMaxHealth, m_46859_ isEmptyBlock, m_7731_ setBlock, m_49966_ defaultBlockState.
 */
final class SasukeKirin {
    static final String BLACK = "ninjatools:black_kirin";
    private static final double RISE = 25.0D;
    private static final int RISE_TICKS = 14;
    private static final int MAX_TICKS = 320;
    private static final double SHELL = 7.0D;
    private static final int SPREAD = 50;
    private static final int KIRIN_AT = 20;
    private static final float PUNCH_SHARE = 0.05F;
    private static final float IMPACT_SHARE = 0.4F;
    private static final int AMATERASU_TICKS = 200;
    private static final int FLAMES = 40;
    private static final ParticleOptions BLACK_FIRE = new DustParticleOptions(new Vector3f(0.04F, 0.0F, 0.06F), 3.0F);
    private static final ParticleOptions EMBER = new DustParticleOptions(new Vector3f(0.4F, 0.05F, 0.3F), 1.5F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/kirin");
    private static final Random RAND = new Random();

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity target;
        final Vec3 start;
        Vec3 apex;
        Planetoid planet;
        EntityKirin.EC kirin;
        int t;
        int struckAt = -1;

        Ult(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
            start = target.m_20182_();
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static Field shootVec;

    private SasukeKirin() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(SasukeKirin::onServerTick);
    }

    static boolean available(ServerPlayer p) {
        return SasukeRinnegan.wearing(p);
    }

    static void start(ServerPlayer p, LivingEntity target) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 dir = NinjaCombat.flatDir(p, target);
        Vec3 at = target.m_20182_().m_82546_(dir.m_82490_(1.3D));
        level.m_8767_(ParticleTypes.f_123747_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.f_82479_, dir.f_82481_));
        p.m_20256_(Vec3.f_82478_);
        p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, -30.0F);
        NinjaCombat.animate(p, "ninjatools:ult_uppercut", 1.0F);
        target.f_19802_ = 0;
        target.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(p, p), Math.max(3.0F, PvpMelee.share(target, PUNCH_SHARE)));
        HitSounds.heavy(target, 1.0F);
        NinjaCombat.shakeBoth(p, target, 2.0F);
        Ult u = new Ult(p, target);
        u.apex = target.m_20182_().m_82520_(0.0D, RISE, 0.0D);
        ULTS.add(u);
        for (ServerPlayer sp : new ServerPlayer[] {p, target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
                sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("Chibaku Tensei").m_130940_(ChatFormatting.DARK_PURPLE)));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("RINNEGAN").m_130944_(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)));
            }
        }
        LOG.info("Black-Flame Kirin: {} on {}", p.m_7755_().getString(), target);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            u.t++;
            boolean over;
            if (!u.p.m_6084_() || !u.target.m_6084_() || u.target.m_213877_() || u.p.m_9236_() != u.target.m_9236_()) {
                LOG.info("Black-Flame Kirin: cut short at tick {} (caster alive {}, target alive {}, removed {})", u.t, u.p.m_6084_(),
                        u.target.m_6084_(), u.target.m_213877_());
                over = true;
            } else {
                over = tick(u);
            }
            if (over) {
                it.remove();
                if (u.kirin != null && !u.kirin.m_213877_()) {
                    u.kirin.m_146870_();
                }
                if (u.planet != null) {
                    u.planet.crumble();
                }
            }
        }
    }

    private static Vec3 mid(Entity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    private static void hold(LivingEntity e, Vec3 at) {
        e.m_20256_(at.m_82546_(e.m_20182_()).m_82490_(0.5D));
        e.f_19864_ = true;
        e.m_183634_();
    }

    /** True when it's over. */
    private static boolean tick(Ult u) {
        ServerLevel level = (ServerLevel) u.p.m_9236_();
        LivingEntity target = u.target;
        if (u.t <= RISE_TICKS) {
            double left = u.apex.f_82480_ - target.m_20186_();
            target.m_20256_(new Vec3(0.0D, Math.max(0.2D, Math.min(4.0D, left * 0.35D)), 0.0D));
            target.f_19864_ = true;
            target.m_183634_();
            if (u.t == RISE_TICKS) {
                chibaku(u, level);
            }
            return false;
        }
        Vec3 core = u.planet != null ? u.planet.center : u.apex;
        hold(target, core.m_82546_(new Vec3(0.0D, target.m_20206_() * 0.5D, 0.0D)));
        if (u.planet != null) {
            u.planet.tick();
        }
        if (u.struckAt >= 0) {
            // The sphere blown apart, its pieces trailing black fire.
            if (u.t - u.struckAt < Planetoid.BLAST) {
                burn(level, core);
            }
            return u.t - u.struckAt >= Planetoid.BLAST + 2;
        }
        if (u.t == RISE_TICKS + KIRIN_AT) {
            kirin(u, level, core);
        }
        if (u.kirin != null && !u.kirin.m_213877_()) {
            aim(u.kirin, core);
        }
        if (u.kirin != null && u.t % 20 == 0) {
            LOG.info("Black-Flame Kirin: tick {} kirin at {} ({} from the sphere, removed {}), sphere closed {}", u.t, u.kirin.m_20182_(),
                    String.format("%.1f", u.kirin.m_20182_().m_82554_(core)), u.kirin.m_213877_(), u.planet != null && u.planet.closed());
        }
        boolean struck = u.kirin != null && (u.kirin.m_213877_() || u.kirin.m_20182_().m_82554_(core) < SHELL + 2.0D);
        if (struck || u.t >= MAX_TICKS) {
            LOG.info("Black-Flame Kirin: {} at tick {}", struck ? "struck" : "timed out", u.t);
            impact(u, level, core);
            if (u.planet != null) {
                u.planet.explode();
            }
            u.struckAt = u.t;
        }
        return false;
    }

    /** The sphere: the Six Paths Seal's planetoid closing in around them, drawn from the ground they were punched off. */
    private static void chibaku(Ult u, ServerLevel level) {
        Vec3 at = mid(u.target);
        u.planet = new Planetoid(level, at, u.start, SHELL, SPREAD, u.target, true);
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11862_, SoundSource.PLAYERS, 3.0F, 0.5F);
        NinjaSounds.at(u.p, NinjaSounds.RINNEGAN_OPEN, 2.0F, 0.8F);
        LOG.info("Black-Flame Kirin: Chibaku Tensei at {} ({} rocks, {} real blocks taken from the ground)", at, u.planet.rocks(), u.planet.taken);
    }

    /** ShinobiCraft's Kirin in the sky above you, in black fire, aimed at the sphere's centre. */
    private static void kirin(Ult u, ServerLevel level, Vec3 core) {
        try {
            EntityKirin.EC kirin = new EntityKirin.EC(u.p);
            kirin.m_6593_(Component.m_237113_(BLACK));
            level.m_7967_(kirin);
            aim(kirin, core);
            u.kirin = kirin;
            LOG.info("Black-Flame Kirin: Kirin formed at {}", kirin.m_20182_());
        } catch (RuntimeException ex) {
            LOG.error("Black-Flame Kirin: Kirin failed", ex);
        }
    }

    /**
     * Its shootVec is the direction it launches in (it's shot along it), not a point: kept pointing from where it is
     * to the sphere while it gathers; once launched, steered onto the sphere at its own speed so it can't miss.
     */
    private static void aim(EntityKirin.EC kirin, Vec3 core) {
        Vec3 to = core.m_82546_(kirin.m_20182_());
        if (!kirin.isLaunched()) {
            try {
                if (shootVec == null) {
                    shootVec = EntityKirin.EC.class.getDeclaredField("shootVec");
                    shootVec.setAccessible(true);
                }
                shootVec.set(kirin, to);
            } catch (ReflectiveOperationException ex) {
                LOG.error("Black-Flame Kirin: couldn't aim", ex);
            }
            return;
        }
        double speed = Math.max(2.0D, kirin.m_20184_().m_82553_());
        kirin.m_20256_(to.m_82541_().m_82490_(speed));
        kirin.f_19864_ = true;
    }

    private static void burn(ServerLevel level, Vec3 core) {
        for (int i = 0; i < 30; i++) {
            double a = RAND.nextDouble() * Math.PI * 2.0D, b = RAND.nextDouble() * Math.PI - Math.PI / 2.0D;
            Vec3 o = new Vec3(Math.cos(a) * Math.cos(b), Math.sin(b), Math.sin(a) * Math.cos(b)).m_82490_(SHELL + 0.8D);
            level.m_8767_(i % 3 == 0 ? EMBER : BLACK_FIRE, core.f_82479_ + o.f_82479_, core.f_82480_ + o.f_82480_, core.f_82481_ + o.f_82481_,
                    1, 0.3D, 0.6D, 0.3D, 0.0D);
        }
        level.m_8767_(ParticleTypes.f_123755_, core.f_82479_, core.f_82480_ + SHELL, core.f_82481_, 6, SHELL * 0.5D, 1.0D, SHELL * 0.5D, 0.02D);
    }

    /** Black flames: the sphere's core burnt out, them in Amaterasu, the ground around alight with it. */
    private static void impact(Ult u, ServerLevel level, Vec3 core) {
        LivingEntity t = u.target;
        t.f_19802_ = 0;
        t.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(u.p, u.p), Math.max(8.0F, PvpMelee.share(t, IMPACT_SHARE)));
        try {
            t.m_7292_(new MobEffectInstance(ModEffects.AMATERASU_FLAME.get(), AMATERASU_TICKS, 1, false, true));
        } catch (RuntimeException ex) {
            t.m_20254_(10);
        }
        level.m_8767_(BLACK_FIRE, core.f_82479_, core.f_82480_, core.f_82481_, 200, 4.0D, 4.0D, 4.0D, 0.0D);
        level.m_8767_(EMBER, core.f_82479_, core.f_82480_, core.f_82481_, 120, 5.0D, 5.0D, 5.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123755_, core.f_82479_, core.f_82480_, core.f_82481_, 80, 4.0D, 4.0D, 4.0D, 0.05D);
        level.m_8767_(ParticleTypes.f_123812_, core.f_82479_, core.f_82480_, core.f_82481_, 4, 2.0D, 2.0D, 2.0D, 0.0D);
        level.m_255391_(u.p, core.f_82479_, core.f_82480_, core.f_82481_, 6.0F, false, Level.ExplosionInteraction.NONE);
        // Amaterasu left burning on the ground below and around.
        BlockState flame = ModBlocks.AMATERASU_BLOCK.get().m_49966_();
        int placed = 0;
        for (int i = 0; i < FLAMES * 4 && placed < FLAMES; i++) {
            double x = u.start.f_82479_ + (RAND.nextDouble() - 0.5D) * 16.0D, z = u.start.f_82481_ + (RAND.nextDouble() - 0.5D) * 16.0D;
            BlockPos pos = BlockPos.m_274561_(x, u.start.f_82480_ + 6.0D, z);
            for (int d = 0; d < 48 && pos.m_123342_() > level.m_141937_(); d++, pos = pos.m_7495_()) {
                if (level.m_46859_(pos) && !level.m_46859_(pos.m_7495_())) {
                    level.m_7731_(pos, flame, 3);
                    placed++;
                    break;
                }
            }
        }
        for (ServerPlayer sp : new ServerPlayer[] {u.p, t instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                NinjaNet.shake(sp, 4.0F);
                sp.m_5661_(Component.m_237113_("BLACK-FLAME KIRIN!").m_130944_(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), true);
            }
        }
        LOG.info("Black-Flame Kirin: struck at {} after {} ticks ({} flames)", core, u.t, placed);
    }
}
