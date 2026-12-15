package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Baryon Mode's Ultimate (Super at full meter in Baryon Mode): you flash right in front of them and drive a fist into
 * their gut (PUNCH_SHARE of their max health; a shockwave out of their back), which knocks them PUSH blocks back,
 * doubled over (GUT_POSE), and leaves them stunned and held there
 * while a Rasengan forms in your hand (CHARGE ticks: ShinobiCraft's own, growing as it forms, an UltRasengan so its
 * own touch does nothing) wrapped in Baryon's fire: a spiral of red and orange chakra round the blue, embers, flames
 * and sparks, with red lightning crackling off it (redAura). Then you rush in and drive it in: it grinds into them
 * for GRIND ticks (GRIND_SHARE in pulses) and sends them flying at FLY blocks a tick for FLIGHT ticks (about 250
 * blocks) behind a trail of fire, LAUNCH_SHARE more when it lets go. Their momentum tears a TUNNEL-wide hole through
 * everything in the way (buildings, hills; not bedrock-hard blocks or fluids) and bowls over anyone they pass
 * (SWEEP_SHARE); only an unbreakable wall stops them (STUCK_TICKS ticks without getting anywhere), in a blast. Every hit burns Kurama's life like any Baryon hit (Baryon.onHurt).
 * Logged as "[ninjatools/baryonult]".
 *
 * SRG names: m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_ resetFallDistance, f_19862_ horizontalCollision,
 * m_9774_ teleport, m_6469_ hurt, f_19802_ invulnerableTime, m_21233_ getMaxHealth, m_7292_ addEffect, m_8767_
 * sendParticles, m_6263_ playSound, m_255391_ explode, m_146870_ discard, m_213877_ isRemoved, m_20206_ getBbHeight,
 * f_123744_ FLAME, f_175834_ SMALL_FLAME, f_123755_ LARGE_SMOKE, f_175830_ ELECTRIC_SPARK, f_235902_ SONIC_BOOM.
 */
final class BaryonUltimate {
    private static final float ORB_RADIUS = 38.0F;
    private static final int ORB_LIFE = 50;
    private static final double BLAST_SEEN = 400.0D;
    private static final int CRATER = 30;
    private static final float BLAST_SHARE = 0.1F;
    private static final int PUNCH = 8;
    private static final int CHARGE = 30;
    private static final int GRIND = 20;
    private static final int GRIND_PULSE = 4;
    private static final int FLIGHT = 50;
    private static final double FLY = 5.0D;
    private static final double LIFT = 0.12D;
    private static final double FRONT = 1.3D;
    private static final float PUNCH_SHARE = 0.08F;
    private static final float GRIND_SHARE = 0.25F;
    private static final float LAUNCH_SHARE = 0.12F;
    /** How far the gut punch knocks them back before they're held there. */
    private static final double PUSH = 3.5D;
    /** Radius of the hole they tear through whatever's in the way while flying. */
    private static final double TUNNEL = 3.5D;
    /** Ticks of barely moving (less than STUCK_MOVE blocks a tick) before an unbreakable wall counts as stopping them. */
    private static final int STUCK_TICKS = 3;
    private static final double STUCK_MOVE = 1.0D;
    private static final float SWEEP_SHARE = 0.05F;
    private static final String GUT_POSE = "ninjatools:gut_punched";
    static final int RED_ARC = 0xFF3018;
    private static final ParticleOptions RED_BIG = new DustParticleOptions(new Vector3f(1.0F, 0.15F, 0.05F), 2.0F);
    private static final ParticleOptions ORANGE_BIG = new DustParticleOptions(new Vector3f(1.0F, 0.5F, 0.1F), 1.6F);
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(1.0F, 0.2F, 0.08F), 1.1F);
    private static final ParticleOptions ORANGE = new DustParticleOptions(new Vector3f(1.0F, 0.55F, 0.1F), 1.0F);
    private static final ParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.35F, 0.65F, 1.0F), 1.2F);
    private static final String LUNGE = "ninjatools:seal_palm_right";
    private static final Logger LOG = LogManager.getLogger("ninjatools/baryonult");
    private static final Random RAND = new Random();

    private static final int PUNCHING = 0;
    private static final int CHARGING = 1;
    private static final int GRINDING = 2;
    private static final int FLYING = 3;

    private static final class Ult {
        final ServerPlayer p;
        final LivingEntity target;
        Vec3 pin;
        Vec3 dir;
        int phase = PUNCHING;
        int t;
        UltRasengan ball;
        int broken;
        int stuck;
        Vec3 last;
        final Set<LivingEntity> swept = new HashSet<>();

        Ult(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
        }
    }

    private static final List<Ult> ULTS = new ArrayList<>();

    private BaryonUltimate() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(BaryonUltimate::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, BaryonUltimate::onAttacked);
    }

    static boolean active(LivingEntity e) {
        for (Ult u : ULTS) {
            if (u.p == e || u.target == e) {
                return true;
            }
        }
        return false;
    }

    /** Stunned, they can't hit back while it lasts (it would knock you out of it). */
    private static void onAttacked(LivingAttackEvent event) {
        for (Ult u : ULTS) {
            if (event.getEntity() == u.p && event.getSource().m_7639_() == u.target && u.phase != FLYING) {
                event.setCanceled(true);
                return;
            }
        }
    }

    /** Flash in front of them and drive a fist into their gut. */
    static void start(ServerPlayer p, LivingEntity target) {
        Ult u = new Ult(p, target);
        ULTS.add(u);
        ServerLevel level = (ServerLevel) p.m_9236_();
        u.dir = NinjaCombat.flatDir(target, p).m_82490_(-1.0D);
        Vec3 at = target.m_20182_().m_82546_(u.dir.m_82490_(FRONT));
        flash(level, p.m_20182_());
        float yaw = (float) Math.toDegrees(Math.atan2(-u.dir.f_82479_, u.dir.f_82481_));
        p.m_20256_(Vec3.f_82478_);
        p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, 10.0F);
        flash(level, at);
        // Knocked back a few steps (hold() slides them there), doubled over the fist.
        u.pin = target.m_20182_().m_82549_(u.dir.m_82490_(PUSH));
        NinjaCombat.holdPose(target, GUT_POSE);
        NinjaCombat.animate(p, "right_jab", 1.0F);
        hurt(u, PUNCH_SHARE);
        // The blow goes right through them: a shockwave out of their back.
        Vec3 back = mid(target).m_82549_(u.dir.m_82490_(0.6D));
        level.m_8767_(ParticleTypes.f_235902_, back.f_82479_, back.f_82480_, back.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123796_, back.f_82479_, back.f_82480_, back.f_82481_, 30, 0.2D, 0.2D, 0.2D, 0.4D);
        level.m_6263_(null, back.f_82479_, back.f_82480_, back.f_82481_, NinjaCombat.PUNCH_HEAVY, SoundSource.PLAYERS, 1.5F, 0.5F);
        level.m_6263_(null, back.f_82479_, back.f_82480_, back.f_82481_, SoundEvents.f_215778_, SoundSource.PLAYERS, 1.0F, 0.6F);
        target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, PUNCH + CHARGE + GRIND, 6, false, false));
        for (ServerPlayer sp : new ServerPlayer[] {p, target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("BARYON MODE: RASENGAN")
                        .m_130944_(ChatFormatting.RED, ChatFormatting.BOLD)));
                NinjaNet.shake(sp, 2.0F);
            }
        }
        LOG.info("Baryon Rasengan: {} on {}", p.m_7755_().getString(), target);
    }

    private static Vec3 mid(Entity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    private static void flash(ServerLevel level, Vec3 at) {
        level.m_8767_(ParticleTypes.f_123747_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(RED, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 20, 0.3D, 0.7D, 0.3D, 0.0D);
    }

    private static void hurt(Ult u, float share) {
        u.target.f_19802_ = 0;
        u.target.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(u.p, u.p), Math.max(4.0F, PvpMelee.share(u.target, share)));
    }

    /** Held right where they are (their own speed set every tick). */
    private static void hold(LivingEntity e, Vec3 at) {
        e.m_20256_(at.m_82546_(e.m_20182_()).m_82490_(0.5D));
        e.f_19864_ = true;
        e.m_183634_();
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ULTS.isEmpty()) {
            return;
        }
        for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
            Ult u = it.next();
            u.t++;
            if (!u.p.m_6084_() || !u.target.m_6084_() || u.target.m_213877_() || u.p.m_9236_() != u.target.m_9236_() || tick(u)) {
                end(u);
                it.remove();
            }
        }
    }

    /** True when it's over. */
    private static boolean tick(Ult u) {
        ServerLevel level = (ServerLevel) u.p.m_9236_();
        if (u.phase == PUNCHING || u.phase == CHARGING) {
            hold(u.target, u.pin);
            u.p.m_20256_(Vec3.f_82478_);
            u.p.f_19864_ = true;
        }
        if (u.phase == PUNCHING) {
            if (u.t >= PUNCH) {
                u.ball = new UltRasengan(u.p, 1.0F);
                RasenganStyle.tag(u.ball, RasenganStyle.BARYON);
                level.m_7967_(u.ball);
                NinjaCombat.scSound(u.p, "rasengan_start", SoundEvents.f_11705_, 1.5F, 1.0F);
                u.phase = CHARGING;
                u.t = 0;
            }
            return false;
        }
        if (u.phase == CHARGING) {
            aura(u, level, Math.min(1.0D, u.t / (double) CHARGE));
            if (u.t % 10 == 0) {
                NinjaCombat.scSound(u.p, "rasengan_during", SoundEvents.f_11705_, 1.2F, 0.9F + u.t * 0.01F);
            }
            if (u.t >= CHARGE) {
                // Rush the gap the punch opened and drive it in.
                Vec3 from = u.p.m_20182_(), to = u.target.m_20182_().m_82546_(u.dir.m_82490_(FRONT));
                for (int i = 0; i < 8; i++) {
                    Vec3 o = from.m_82549_(to.m_82546_(from).m_82490_(i / 8.0D));
                    level.m_8767_(ParticleTypes.f_123796_, o.f_82479_, o.f_82480_ + 0.8D, o.f_82481_, 2, 0.2D, 0.4D, 0.2D, 0.02D);
                    level.m_8767_(RED, o.f_82479_, o.f_82480_ + 1.0D, o.f_82481_, 3, 0.2D, 0.5D, 0.2D, 0.0D);
                }
                float yaw = (float) Math.toDegrees(Math.atan2(-u.dir.f_82479_, u.dir.f_82481_));
                u.p.f_8906_.m_9774_(to.f_82479_, to.f_82480_, to.f_82481_, yaw, 10.0F);
                NinjaCombat.animate(u.p, "ninjatools:rasengan_thrust", 1.0F);
                Vec3 m = mid(u.target);
                level.m_8767_(ParticleTypes.f_123747_, m.f_82479_, m.f_82480_, m.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                level.m_6263_(null, m.f_82479_, m.f_82480_, m.f_82481_, SoundEvents.f_12090_, SoundSource.PLAYERS, 2.0F, 0.7F);
                NinjaCombat.shakeBoth(u.p, u.target, 2.0F);
                u.phase = GRINDING;
                NinjaNet.slowMo(u.p, GRIND);
                if (u.target instanceof ServerPlayer tp) {
                    NinjaNet.slowMo(tp, GRIND);
                }
                u.t = 0;
            }
            return false;
        }
        if (u.phase == GRINDING) {
            if (u.t == 4) {
                NinjaCombat.holdPose(u.p, LUNGE);
            }
            // Pressed onto the Rasengan in front of you, shaking as it tears at them.
            Vec3 at = u.p.m_20182_().m_82549_(u.dir.m_82490_(FRONT + 0.3D)).m_82520_((RAND.nextDouble() - 0.5D) * 0.1D, 0.0D,
                    (RAND.nextDouble() - 0.5D) * 0.1D);
            hold(u.target, at);
            u.p.m_20256_(Vec3.f_82478_);
            u.p.f_19864_ = true;
            aura(u, level, 1.0D);
            grind(level, mid(u.target), u.t);
            if (u.t % GRIND_PULSE == 0) {
                hurt(u, GRIND_SHARE * GRIND_PULSE / GRIND);
                NinjaCombat.scSound(u.target, "rasengan_during", SoundEvents.f_11705_, 2.0F, 0.7F + u.t * 0.02F);
                NinjaCombat.shakeBoth(u.p, u.target, 0.8F);
            }
            if (u.t >= GRIND) {
                launch(u, level);
            }
            return false;
        }
        // Flying: sent far away behind a trail of fire, smashing through everything in the way.
        LivingEntity target = u.target;
        target.m_20256_(u.dir.m_82490_(FLY).m_82520_(0.0D, LIFT, 0.0D));
        target.f_19864_ = true;
        target.m_183634_();
        Vec3 m = mid(target);
        level.m_8767_(RED, m.f_82479_, m.f_82480_, m.f_82481_, 8, 0.4D, 0.4D, 0.4D, 0.0D);
        level.m_8767_(ParticleTypes.f_123744_, m.f_82479_, m.f_82480_, m.f_82481_, 4, 0.3D, 0.3D, 0.3D, 0.02D);
        level.m_8767_(ParticleTypes.f_123755_, m.f_82479_, m.f_82480_, m.f_82481_, 3, 0.3D, 0.3D, 0.3D, 0.01D);
        // The hole is torn just ahead of them, so they never stop on a wall: this tick's whole stretch and a bit more.
        int broke = tunnel(level, m, u.dir, FLY + 2.0D);
        u.broken += broke;
        if (broke > 0) {
            Vec3 ahead = m.m_82549_(u.dir.m_82490_(FLY * 0.5D));
            level.m_8767_(ParticleTypes.f_123813_, ahead.f_82479_, ahead.f_82480_, ahead.f_82481_, 2 + broke / 40, 1.5D, 1.5D, 1.5D, 0.0D);
            level.m_8767_(ParticleTypes.f_123796_, ahead.f_82479_, ahead.f_82480_, ahead.f_82481_, 10, 1.5D, 1.5D, 1.5D, 0.1D);
            if (u.t % 2 == 0) {
                level.m_6263_(null, ahead.f_82479_, ahead.f_82480_, ahead.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS,
                        2.0F, 0.7F + RAND.nextFloat() * 0.2F);
                if (target instanceof ServerPlayer tp) {
                    NinjaNet.shake(tp, 1.5F);
                }
            }
        }
        sweep(u, level, m);
        // Bumping into something (horizontalCollision) isn't enough: that flag goes up on ordinary terrain too, and cut
        // the flight short at 50 blocks. Only really getting nowhere for a few ticks ends it.
        double moved = u.last == null ? FLY : target.m_20182_().m_82554_(u.last);
        u.last = target.m_20182_();
        u.stuck = u.t > 1 && moved < STUCK_MOVE ? u.stuck + 1 : 0;
        if (u.t % 5 == 0 || target.f_19862_ || u.stuck > 0) {
            LOG.info("Baryon Rasengan flight t={} at {} moved {} collided {} stuck {} smashed {} (+{})", u.t,
                    String.format("%.1f %.1f %.1f", target.m_20185_(), target.m_20186_(), target.m_20189_()),
                    String.format("%.2f", moved), target.f_19862_, u.stuck, u.broken, broke);
        }
        if (u.stuck >= STUCK_TICKS) {
            blast(u, level, m);
            LOG.info("Baryon Rasengan: {} stuck against something unbreakable after {} ticks ({} blocks smashed)", target, u.t, u.broken);
            return true;
        }
        if (u.t >= FLIGHT) {
            blast(u, level, m);
            LOG.info("Baryon Rasengan: flight over, {} blocks smashed, {} bowled over", u.broken, u.swept.size());
            return true;
        }
        return false;
    }

    /** Clears a TUNNEL-radius hole along `len` blocks from `from` (not bedrock-hard blocks or fluids); blocks cleared. */
    static int tunnel(ServerLevel level, Vec3 from, Vec3 dir, double len) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.f_50016_.m_49966_();
        int r = (int) Math.ceil(TUNNEL), n = 0;
        for (double s = 0.0D; s <= len; s += 1.0D) {
            Vec3 c = from.m_82549_(dir.m_82490_(s));
            for (int x = -r; x <= r; x++) {
                for (int y = -r; y <= r; y++) {
                    for (int z = -r; z <= r; z++) {
                        if (x * x + y * y + z * z > TUNNEL * TUNNEL) {
                            continue;
                        }
                        pos.m_122178_((int) Math.floor(c.f_82479_) + x, (int) Math.floor(c.f_82480_) + y, (int) Math.floor(c.f_82481_) + z);
                        BlockState st = level.m_8055_(pos);
                        if (st.m_60795_() || !st.m_60819_().m_76178_()) {
                            continue;
                        }
                        float hard = st.m_60800_(level, pos);
                        if (hard < 0.0F || hard > 50.0F) {
                            continue;
                        }
                        if (n % 6 == 0) {
                            level.m_46796_(2001, pos, Block.m_49956_(st));
                        }
                        level.m_7731_(pos, air, 2 | 16);
                        n++;
                    }
                }
            }
        }
        return n;
    }

    /** Anyone in the way gets bowled over by them, once: thrown aside and up. */
    private static void sweep(Ult u, ServerLevel level, Vec3 m) {
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(m, m).m_82400_(TUNNEL).m_82369_(u.dir.m_82490_(FLY));
        for (LivingEntity e : level.m_45976_(LivingEntity.class, box)) {
            if (e == u.p || e == u.target || !e.m_6084_() || !u.swept.add(e)) {
                continue;
            }
            e.f_19802_ = 0;
            e.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(u.p, u.p), Math.max(4.0F, PvpMelee.share(e, SWEEP_SHARE)));
            Vec3 side = new Vec3(-u.dir.f_82481_, 0.0D, u.dir.f_82479_);
            double way = e.m_20182_().m_82546_(m).m_82526_(side) >= 0.0D ? 1.0D : -1.0D;
            e.m_20256_(side.m_82490_(way * 2.0D).m_82549_(u.dir.m_82490_(1.5D)).m_82520_(0.0D, 0.8D, 0.0D));
            e.f_19864_ = true;
            HitSounds.heavy(e, 0.8F);
            LOG.info("Baryon Rasengan: {} bowled over {}", u.target, e);
        }
    }

    /**
     * A red aura round a Rasengan of radius about `r`: red and orange chakra turning round it on two tilted rings, a red
     * glow, flames licking off it and red lightning crackling out (ShinobiCraft's own lightning arcs). Shared with
     * Heavenly Drill.
     */
    static void redAura(ServerLevel level, Vec3 c, double r, int t) {
        double shell = r * 1.35D;
        for (int i = 0; i < 12; i++) {
            double a = t * 0.45D + i * Math.PI * 2.0D / 12.0D;
            double tilt = i % 2 == 0 ? 0.7D : -0.7D;
            level.m_8767_(i % 3 == 0 ? ORANGE_BIG : RED_BIG, c.f_82479_ + Math.cos(a) * shell, c.f_82480_ + Math.sin(a) * shell * tilt,
                    c.f_82481_ + Math.sin(a) * shell, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        level.m_8767_(RED_BIG, c.f_82479_, c.f_82480_, c.f_82481_, 3, shell * 0.6D, shell * 0.6D, shell * 0.6D, 0.0D);
        if (t % 2 == 0) {
            level.m_8767_(ParticleTypes.f_123744_, c.f_82479_, c.f_82480_, c.f_82481_, 2, shell * 0.5D, shell * 0.5D, shell * 0.5D, 0.02D);
            level.m_8767_(ParticleTypes.f_175834_, c.f_82479_, c.f_82480_ + shell * 0.6D, c.f_82481_, 2, shell * 0.6D, 0.1D, shell * 0.6D, 0.03D);
        }
        redLightning(level, c, r, t);
    }

    /**
     * The red lightning out of a Rasengan: OFF (2026-11-05, user: "still has the ugly lightning"; ShinobiCraft's arcs at
     * this size are huge flat red/white panels). The Baryon ball's own look (RasenganLook BARYON: crimson, embers) does it.
     */
    static void redLightning(ServerLevel level, Vec3 c, double r, int t) {
    }

    /** Baryon's fire round the Rasengan: a red and orange spiral round the blue, embers, flames and sparks. */
    private static void aura(Ult u, ServerLevel level, double grown) {
        if (u.ball == null || u.ball.m_213877_()) {
            return;
        }
        Vec3 c = mid(u.ball);
        double r = 0.25D + 0.45D * grown;
        for (int arm = 0; arm < 3; arm++) {
            double a = u.t * 0.55D + arm * Math.PI * 2.0D / 3.0D;
            double y = Math.sin(u.t * 0.3D + arm) * r * 0.8D;
            level.m_8767_(arm == 0 ? ORANGE : RED, c.f_82479_ + Math.cos(a) * r, c.f_82480_ + y, c.f_82481_ + Math.sin(a) * r, 1,
                    0.0D, 0.0D, 0.0D, 0.0D);
        }
        level.m_8767_(BLUE, c.f_82479_, c.f_82480_, c.f_82481_, 2, r * 0.4D, r * 0.4D, r * 0.4D, 0.0D);
        redAura(level, c, r, u.t);
        if (u.t % 2 == 0) {
            level.m_8767_(ParticleTypes.f_123744_, c.f_82479_, c.f_82480_, c.f_82481_, 1, r * 0.5D, r * 0.5D, r * 0.5D, 0.01D);
            level.m_8767_(ParticleTypes.f_175834_, c.f_82479_, c.f_82480_ + r * 0.5D, c.f_82481_, 1, r * 0.6D, 0.1D, r * 0.6D, 0.02D);
        }
        if (u.t % 3 == 0) {
            level.m_8767_(ParticleTypes.f_175830_, c.f_82479_, c.f_82480_, c.f_82481_, 2, r, r, r, 0.1D);
        }
    }

    /** The whirl tearing at them: chakra and fire flung off the spin. */
    private static void grind(ServerLevel level, Vec3 at, int t) {
        for (int i = 0; i < 6; i++) {
            double a = t * 0.9D + i * Math.PI / 3.0D;
            Vec3 o = new Vec3(Math.cos(a) * 1.2D, (i % 2 == 0 ? 0.3D : -0.3D), Math.sin(a) * 1.2D);
            level.m_8767_(i % 2 == 0 ? BLUE : RED, at.f_82479_ + o.f_82479_, at.f_82480_ + o.f_82480_, at.f_82481_ + o.f_82481_, 1,
                    0.0D, 0.0D, 0.0D, 0.0D);
            level.m_8767_(ParticleTypes.f_123796_, at.f_82479_ + o.f_82479_, at.f_82480_ + o.f_82480_, at.f_82481_ + o.f_82481_, 0,
                    -Math.sin(a), 0.1D, Math.cos(a), 0.5D);
        }
        level.m_8767_(ParticleTypes.f_123744_, at.f_82479_, at.f_82480_, at.f_82481_, 2, 0.3D, 0.3D, 0.3D, 0.05D);
    }

    /** It lets go: sent flying. */
    private static void launch(Ult u, ServerLevel level) {
        hurt(u, LAUNCH_SHARE);
        Vec3 m = mid(u.target);
        level.m_8767_(ParticleTypes.f_235902_, m.f_82479_, m.f_82480_, m.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123812_, m.f_82479_, m.f_82480_, m.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(RED, m.f_82479_, m.f_82480_, m.f_82481_, 80, 0.8D, 0.8D, 0.8D, 0.0D);
        level.m_8767_(BLUE, m.f_82479_, m.f_82480_, m.f_82481_, 60, 0.8D, 0.8D, 0.8D, 0.0D);
        level.m_6263_(null, m.f_82479_, m.f_82480_, m.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 3.0F, 0.8F);
        NinjaCombat.scSound(u.target, "rasengan_start", SoundEvents.f_12090_, 2.0F, 0.6F);
        if (u.ball != null) {
            u.ball.m_146870_();
        }
        stopPose(u.p);
        for (ServerPlayer sp : new ServerPlayer[] {u.p, u.target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                NinjaNet.shake(sp, 3.0F);
                sp.m_5661_(Component.m_237113_("ULTIMATE FINISH!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
            }
        }
        u.target.m_21195_(MobEffects.f_19597_);
        u.phase = FLYING;
        u.t = 0;
    }

    private static void stopPose(ServerPlayer p) {
        try {
            if (CustomAnimations.isPlaying(p, LUNGE)) {
                CustomAnimations.stopAnimation(p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }

    /** Where the flight ends, the Rasengan finally goes off: a Baryon orb on a crater. */
    private static void blast(Ult u, ServerLevel level, Vec3 c) {
        for (ServerPlayer viewer : level.m_6907_()) {
            if (viewer.m_20182_().m_82554_(c) < BLAST_SEEN) {
                NinjaNet.orb(viewer, c, ORB_RADIUS, ORB_LIFE, OrbClient.BARYON);
                NinjaNet.shake(viewer, 3.5F);
            }
        }
        NinjaNet.slowMo(u.p, 0);
        if (u.target instanceof ServerPlayer tp) {
            NinjaNet.slowMo(tp, 0);
        }
        level.m_6263_(null, c.f_82479_, c.f_82480_, c.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 30.0F, 0.5F);
        new EventSphericalExplosion(Craters.on(level), u.p, (int) c.f_82479_, (int) c.f_82480_, (int) c.f_82481_, CRATER, 0L, 0.0F);
        u.target.f_19802_ = 0;
        hurt(u, BLAST_SHARE);
    }

    private static void end(Ult u) {
        if (u.ball != null && !u.ball.m_213877_()) {
            u.ball.m_146870_();
        }
        stopPose(u.p);
        try {
            if (CustomAnimations.isPlaying(u.target, GUT_POSE)) {
                CustomAnimations.stopAnimation(u.target);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }
}
