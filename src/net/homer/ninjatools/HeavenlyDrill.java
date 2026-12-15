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
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.event.EventSphericalExplosion;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Baryon Rasengan: Heavenly Drill (Ultimates.HEAVENLY_DRILL, Baryon Mode, full meter). Reworked 2026-11-11 from the
 * user's Storm Connections clip, no teleports anywhere - you really rush between the blows (HeavenlyFx draws it):
 * 1. FLARE: Baryon's fire flares round you, everything slows for a beat.
 * 2. RUSH: you rush at them (gold trail) and punch them point blank: they fly off as a fireball (comet) that burns
 *    a streak along the ground.
 * 3. COMET: you rush after them and palm-strike them on, through PILLARS rock pillars that rise in their path.
 * 4. KICK: you catch them and kick them straight up, past the clouds (they punch a hole in the cloud layer), you
 *    flying up after them.
 * 5. ABOVE: you rise over them; a Rasengan forms in Baryon's fire (slow motion).
 * 6. DIVE + DRIVE: you drive it into their back: they fall alone as a long red streak, leaving a spiral in the clouds.
 * 7. BLAST: a dark flash, then a huge red-orange dome where they hit, and a CRATER-radius crater.
 * Damage is shares of their max health (about 40% in all). You can't be hurt by them, the fall or the blast
 * while it lasts (and SAFE ticks after). Pillars are real stone placed only in air and always taken away again.
 * Logged as "[ninjatools/heavenlydrill]".
 *
 * SRG names: m_9774_ teleport, m_20256_ setDeltaMovement, f_19864_ hurtMarked, m_183634_ resetFallDistance,
 * f_19862_ horizontalCollision, m_6469_ hurt, f_19802_ invulnerableTime, m_21233_ getMaxHealth, m_45547_ clip,
 * m_255391_ explode, m_8767_ sendParticles, m_6263_ playSound, m_7731_ setBlock, m_8055_ getBlockState, m_46859_
 * isEmptyBlock, m_60734_ getBlock, m_49966_ defaultBlockState, m_46796_ levelEvent (2001 = block break particles),
 * m_49956_ Block.getId, m_274561_ BlockPos.containing, m_146870_ discard, m_213877_ isRemoved, m_7292_ addEffect,
 * m_269533_ is(tag), f_50069_ STONE, f_50652_ COBBLESTONE, f_50016_ AIR.
 */
final class HeavenlyDrill {
    private static final int FLARE_TICKS = 6;
    private static final double RUSH_SPEED = 3.2D;
    private static final int RUSH_MAX = 30;
    private static final int COMET_FLY = 12;
    private static final double COMET_SPEED = 2.6D;
    private static final int PILLAR_FLY = 14;
    private static final double PILLAR_SPEED = 3.0D;
    private static final double DRIFT = 0.25D;
    /** Rushing after them: this far behind and off to the side, so the comet isn't hidden behind you. */
    private static final double CHASE_BEHIND = 2.0D, CHASE_SIDE = 1.3D;
    private static final int PILLARS = 3;
    private static final double PILLAR_RADIUS = 1.6D;
    private static final int RISE_TICKS = 50;
    /** Up past the clouds (overworld cloud layer ~192) or at least this high. */
    private static final double RISE_MIN = 60.0D, ABOVE_CLOUDS = 232.0D;
    private static final double RISE_SPEED = 6.0D;
    private static final int CLIMB_MAX = 14;
    private static final int DIVE_TICKS = 3;
    private static final float BALL_SCALE = 2.0F;
    private static final int CRATER = 28;
    private static final float DOME_RADIUS = 60.0F;
    private static final int HOLD = 14;
    private static final double DRIVE_SPEED = 6.0D;
    /** How far ahead the fall clears: with the tunnel's radius, less than the depth where it looks for the land. */
    private static final double DRIVE_TUNNEL = 2.5D;
    private static final int DRIVE_MAX = 80;
    private static final int SAFE = 30;
    private static final List<ServerPlayer> FALLING = new ArrayList<>();
    private static final float KICK_SHARE = 0.05F;
    private static final float PUNCH_SHARE = 0.06F;
    private static final float PILLAR_SHARE = 0.01F;
    private static final float LAUNCH_SHARE = 0.05F;
    private static final float DRIVE_SHARE = 0.06F;
    private static final float BLAST_SHARE = 0.15F;
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(1.0F, 0.2F, 0.08F), 1.2F);
    private static final ParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.35F, 0.65F, 1.0F), 1.3F);
    private static final String CHARGE_POSE = "ninjatools:rasengan_charge_down";
    private static final String DIVE_POSE = "ninjatools:rasengan_dive";
    private static final Logger LOG = LogManager.getLogger("ninjatools/heavenlydrill");

    private static final int FLARE = 0, RUSH = 1, COMET = 2, PILLAR = 3, KICK = 4, LAUNCH = 5, CLIMB = 6, ABOVE = 7, DIVE = 8, DRIVE = 9;

    private static final class Boulder {
        final Vec3 center;
        final List<BlockPos> blocks = new ArrayList<>();
        boolean smashed;

        Boulder(Vec3 center) {
            this.center = center;
        }
    }

    private static final class Drill {
        final ServerPlayer p;
        final LivingEntity target;
        Vec3 dir;
        Vec3 hang;
        int phase = FLARE;
        Vec3 side;
        Vec3 holdAt;
        int t;
        UltRasengan ball;
        final List<Boulder> boulders = new ArrayList<>();

        Drill(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
        }
    }

    private static final List<Drill> DRILLS = new ArrayList<>();
    private static final Map<ServerPlayer, Long> SAFE_UNTIL = new WeakHashMap<>();

    private HeavenlyDrill() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(HeavenlyDrill::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, HeavenlyDrill::onAttacked);
    }

    static boolean busy(LivingEntity e) {
        for (Drill d : DRILLS) {
            if (d.p == e || d.target == e) {
                return true;
            }
        }
        return false;
    }

    /** You: untouchable by them, the fall, walls and the blast. */
    private static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        Long until = SAFE_UNTIL.get(p);
        boolean safe = until != null && p.m_9236_().m_46467_() <= until;
        for (Drill d : DRILLS) {
            if (d.p == p) {
                safe = true;
            }
        }
        if (safe) {
            event.setCanceled(true);
        }
    }

    static void start(ServerPlayer p, LivingEntity target) {
        Drill d = new Drill(p, target);
        DRILLS.add(d);
        ServerLevel level = (ServerLevel) p.m_9236_();
        d.dir = NinjaCombat.flatDir(p, target);
        d.side = new Vec3(-d.dir.f_82481_, 0.0D, d.dir.f_82479_);
        target.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 400, 6, false, false));
        for (ServerPlayer sp : viewers(d)) {
            sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
            sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("BARYON RASENGAN")
                    .m_130944_(ChatFormatting.RED, ChatFormatting.BOLD)));
            sp.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(Component.m_237113_("Heavenly Drill").m_130940_(ChatFormatting.GOLD)));
            NinjaNet.slowMo(sp, FLARE_TICKS);
        }
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11705_, SoundSource.PLAYERS, 2.0F, 0.6F);
        p.m_5661_(Component.m_237113_("\"Kurama, do your thing!\"").m_130940_(ChatFormatting.GOLD), true);
        LOG.info("Heavenly Drill: {} on {}", p.m_7755_().getString(), target);
    }

    private static void fx(Drill d, int kind, int id, Vec3 at, float size) {
        NinjaNet.heavenly((ServerLevel) d.p.m_9236_(), d.p.m_20182_(), kind, id, at.f_82479_, at.f_82480_, at.f_82481_, size);
    }

    /** Flies you toward `to` (your client moves you: HeavenlyClient MOVE), at most `speed` blocks a tick. True once within `near`. */
    private static boolean rush(ServerPlayer p, Vec3 to, double speed, double near) {
        NinjaNet.heavenlySelf(p, HeavenlyClient.MOVE, to.f_82479_, to.f_82480_, to.f_82481_, (float) Math.min(8.0D, speed));
        p.m_183634_();
        return p.m_20182_().m_82554_(to) <= near;
    }

    /** Hold you where you are (hanging in the air). */
    private static void hold(Drill d) {
        if (d.holdAt == null) d.holdAt = d.p.m_20182_();
        rush(d.p, d.holdAt, 1.0D, 0.0D);
    }

    private static void face(ServerPlayer p, LivingEntity t) {
        p.m_7618_(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mid(t));
    }

    private static ServerPlayer[] viewers(Drill d) {
        return d.target instanceof ServerPlayer tp ? new ServerPlayer[] {d.p, tp} : new ServerPlayer[] {d.p};
    }

    private static Vec3 mid(Entity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    private static void blink(ServerPlayer p, Vec3 at, Vec3 face, float pitch) {
        float yaw = (float) Math.toDegrees(Math.atan2(-face.f_82479_, face.f_82481_));
        p.m_20256_(Vec3.f_82478_);
        p.f_8906_.m_9774_(at.f_82479_, at.f_82480_, at.f_82481_, yaw, pitch);
        p.m_183634_();
    }

    private static void flash(ServerLevel level, Vec3 at) {
        level.m_8767_(ParticleTypes.f_123747_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(RED, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 20, 0.3D, 0.7D, 0.3D, 0.0D);
    }

    private static void impact(ServerLevel level, Vec3 at, float size) {
        level.m_8767_(ParticleTypes.f_235902_, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_, at.f_82481_, (int) (30 * size), 0.2D, 0.2D, 0.2D, 0.4D * size);
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_215778_, SoundSource.PLAYERS, 1.2F, 0.7F);
    }

    private static void hurt(Drill d, float share) {
        d.target.f_19802_ = 0;
        DamageSource src = ItemJutsu.causeJutsuDamageBypassArmor(d.p, d.p);
        d.target.m_6469_(src, Math.max(2.0F, PvpMelee.share(d.target, share)));
    }

    /** Their speed set every tick (players too), no fall damage building up. */
    private static void fly(LivingEntity e, Vec3 v) {
        // Whatever's in the way goes. Not on the fall: that one has to stop at the ground (DRIVE).
        if (v.f_82480_ >= 0.0D && v.m_82556_() > 1.0D) {
            BaryonUltimate.tunnel((ServerLevel) e.m_9236_(), mid(e), v.m_82541_(), v.m_82553_() + 1.0D);
        }
        e.m_20256_(v);
        e.f_19864_ = true;
        e.m_183634_();
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        FALLING.removeIf(p -> {
            p.m_183634_();
            return p.m_20096_() || !p.m_6084_();
        });
        if (DRILLS.isEmpty()) {
            return;
        }
        for (Iterator<Drill> it = DRILLS.iterator(); it.hasNext(); ) {
            Drill d = it.next();
            d.t++;
            boolean over;
            if (!d.p.m_6084_() || !d.target.m_6084_() || d.target.m_213877_() || d.p.m_9236_() != d.target.m_9236_()) {
                LOG.info("Heavenly Drill cut short in phase {} (player alive {}, target alive {})", d.phase, d.p.m_6084_(), d.target.m_6084_());
                over = true;
            } else {
                over = tick(d);
            }
            if (over) {
                end(d);
                it.remove();
            }
        }
    }

    /** True when it's over. */
    private static boolean tick(Drill d) {
        ServerLevel level = (ServerLevel) d.p.m_9236_();
        LivingEntity target = d.target;
        ServerPlayer p = d.p;
        switch (d.phase) {
            case FLARE -> {
                // Baryon's fire flares round you; both held for the beat.
                hold(d);
                BaryonUltimate.redAura(level, mid(p), 1.6D + d.t * 0.15D, d.t);
                if (d.t >= FLARE_TICKS) {
                    fx(d, HeavenlyClient.TRAIL_ON, p.m_19879_(), p.m_20182_(), 0);
                    next(d, RUSH);
                }
            }
            case RUSH -> {
                Vec3 at = target.m_20182_().m_82546_(d.dir.m_82490_(1.3D));
                double dist = p.m_20182_().m_82554_(at);
                boolean there = rush(p, at, Math.max(RUSH_SPEED, dist / 6.0D), 1.4D);
                if (there || d.t >= RUSH_MAX) {
                    // Point-blank punch: they fly off as a fireball.
                    face(p, target);
                    d.dir = NinjaCombat.flatDir(p, target);
                    d.side = new Vec3(-d.dir.f_82481_, 0.0D, d.dir.f_82479_);
                    NinjaCombat.animate(p, "right_jab", 1.0F);
                    hurt(d, KICK_SHARE);
                    impact(level, mid(target), 1.2F);
                    HitSounds.heavy(target, 0.9F);
                    NinjaCombat.shakeBoth(p, target, 1.6F);
                    fx(d, HeavenlyClient.COMET_ON, target.m_19879_(), target.m_20182_(), 0);
                    LOG.info("punch after {} ticks of rush (arrived {})", d.t, there);
                    next(d, COMET);
                }
            }
            case COMET -> {
                fly(target, d.dir.m_82490_(COMET_SPEED * (d.t > COMET_FLY ? DRIFT : 1.0D)).m_82520_(0.0D, 0.04D, 0.0D));
                Vec3 chase = target.m_20182_().m_82546_(d.dir.m_82490_(CHASE_BEHIND)).m_82549_(d.side.m_82490_(CHASE_SIDE));
                boolean close = d.t >= 3 && rush(p, chase, RUSH_SPEED + 0.6D, 1.2D);
                if (d.t >= COMET_FLY && close || d.t >= COMET_FLY + 12 || target.f_19862_ && d.t > 2) {
                    face(p, target);
                    NinjaCombat.animate(p, "right_jab", 1.0F);
                    hurt(d, PUNCH_SHARE);
                    impact(level, mid(target).m_82549_(d.dir.m_82490_(0.6D)), 1.2F);
                    HitSounds.heavy(target, 0.9F);
                    NinjaCombat.shakeBoth(p, target, 1.6F);
                    placePillars(d, level);
                    next(d, PILLAR);
                }
            }
            case PILLAR -> {
                fly(target, d.dir.m_82490_(PILLAR_SPEED * (d.t > PILLAR_FLY ? DRIFT : 1.0D)).m_82520_(0.0D, 0.03D, 0.0D));
                // Wide of the pillars (they stand on the comet's line).
                Vec3 chase = target.m_20182_().m_82546_(d.dir.m_82490_(CHASE_BEHIND + 2.0D)).m_82549_(d.side.m_82490_(PILLAR_RADIUS + 2.0D));
                rush(p, chase, PILLAR_SPEED + 0.4D, 1.0D);
                for (Boulder b : d.boulders) {
                    if (!b.smashed && Math.hypot(target.m_20185_() - b.center.f_82479_, target.m_20189_() - b.center.f_82481_) <= PILLAR_RADIUS + 1.2D) {
                        smash(d, level, b, mid(target));
                    }
                }
                if (d.t >= PILLAR_FLY + 4 || target.f_19862_ && d.t > 2) {
                    if (target.f_19862_) {
                        level.m_6263_(null, target.m_20185_(), target.m_20186_(), target.m_20189_(), SoundEvents.f_11913_, SoundSource.PLAYERS, 1.2F, 0.9F);
                    }
                    next(d, KICK);
                }
            }
            case KICK -> {
                // Catch them (they drift), then kick them straight up.
                fly(target, Vec3.f_82478_);
                Vec3 at = target.m_20182_().m_82546_(d.dir.m_82490_(1.2D));
                if (rush(p, at, RUSH_SPEED + 1.0D, 1.4D) || d.t >= 10) {
                    face(p, target);
                    NinjaCombat.animate(p, "spinning_back_kick", 1.0F);
                    hurt(d, LAUNCH_SHARE);
                    impact(level, mid(target), 1.0F);
                    HitSounds.heavy(target, 0.8F);
                    NinjaCombat.shakeBoth(p, target, 1.4F);
                    double top = level.m_151558_() - 6.0D;
                    double y = target.m_20186_();
                    double goal = level.m_46472_() == Level.f_46428_ ? Math.max(y + RISE_MIN, ABOVE_CLOUDS) : y + RISE_MIN;
                    d.hang = new Vec3(target.m_20185_(), Math.min(goal, top), target.m_20189_());
                    next(d, LAUNCH);
                }
            }
            case LAUNCH -> {
                double left = d.hang.f_82480_ - target.m_20186_();
                fly(target, new Vec3(0.0D, Math.max(0.3D, Math.min(RISE_SPEED, left * 0.3D)), 0.0D));
                // You fly up after them, a little below and to the side.
                rush(p, target.m_20182_().m_82520_(0.0D, -6.0D, 0.0D).m_82549_(d.side.m_82490_(CHASE_SIDE)), RISE_SPEED + 0.8D, 0.5D);
                if (d.t >= RISE_TICKS || left < 0.5D) {
                    d.hang = target.m_20182_();
                    next(d, CLIMB);
                }
            }
            case CLIMB -> {
                fly(target, d.hang.m_82546_(target.m_20182_()).m_82490_(0.5D));
                Vec3 above = d.hang.m_82520_(0.0D, target.m_20206_() + 2.2D, 0.0D);
                if (rush(p, above, 8.0D, 1.0D) || d.t >= CLIMB_MAX) {
                    fx(d, HeavenlyClient.COMET_OFF, target.m_19879_(), target.m_20182_(), 0);
                    fx(d, HeavenlyClient.TRAIL_OFF, p.m_19879_(), p.m_20182_(), 0);
                    face(p, target);
                    d.ball = new UltRasengan(p, BALL_SCALE);
                    RasenganStyle.tag(d.ball, RasenganStyle.BARYON);
                    level.m_7967_(d.ball);
                    NinjaCombat.holdPose(p, CHARGE_POSE);
                    NinjaCombat.scSound(p, "rasengan_start", SoundEvents.f_11705_, 1.5F, 0.9F);
                    for (ServerPlayer sp : viewers(d)) {
                        NinjaNet.slowMo(sp, HOLD);
                    }
                    next(d, ABOVE);
                }
            }
            case ABOVE -> {
                fly(target, d.hang.m_82546_(target.m_20182_()).m_82490_(0.5D));
                Vec3 above = d.hang.m_82520_(0.0D, target.m_20206_() + 2.2D, 0.0D);
                rush(p, above, 1.0D, 0.0D);
                aura(level, d);
                if (d.t % 8 == 0) {
                    NinjaCombat.scSound(p, "rasengan_during", SoundEvents.f_11705_, 1.2F, 0.9F + d.t * 0.02F);
                }
                if (d.t >= HOLD) {
                    NinjaCombat.holdPose(p, DIVE_POSE);
                    NinjaCombat.animate(p, "ninjatools:rasengan_thrust", 1.0F);
                    next(d, DIVE);
                }
            }
            case DIVE -> {
                // Down into their back with it.
                fly(target, d.hang.m_82546_(target.m_20182_()).m_82490_(0.5D));
                rush(p, d.hang.m_82520_(0.0D, target.m_20206_() + 0.6D, 0.0D), 1.2D, 0.0D);
                aura(level, d);
                if (d.t >= DIVE_TICKS) {
                    impact(level, mid(target), 1.5F);
                    HitSounds.crack(target);
                    NinjaCombat.shakeBoth(p, target, 2.0F);
                    if (d.ball != null) {
                        d.ball.m_146870_();
                        d.ball = null;
                    }
                    level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11913_, SoundSource.PLAYERS, 4.0F, 0.8F);
                    fx(d, HeavenlyClient.COMET_ON, target.m_19879_(), target.m_20182_(), 0);
                    fx(d, HeavenlyClient.BEAM_ON, target.m_19879_(), mid(p), 0);
                    next(d, DRIVE);
                }
            }
            case DRIVE -> {
                // Through trees and buildings; only the land itself (or something unbreakable) stops them.
                Vec3 ground = groundBelow(target, DRIVE_SPEED + 0.5D);
                if (ground != null && !terrain(level, ground)) {
                    ground = null;
                }
                if (ground == null) {
                    BaryonUltimate.tunnel(level, target.m_20182_(), new Vec3(0.0D, -1.0D, 0.0D), DRIVE_TUNNEL);
                }
                fly(target, new Vec3(0.0D, -DRIVE_SPEED, 0.0D));
                // They fall alone, a long red streak, while you hang up there.
                hold(d);
                if (d.t % 4 == 0) {
                    hurt(d, DRIVE_SHARE * 4 / 20);
                    NinjaCombat.scSound(target, "rasengan_during", SoundEvents.f_11705_, 1.6F, 0.7F + d.t * 0.02F);
                }
                if (ground != null || d.t >= DRIVE_MAX) {
                    blast(d, level, ground != null ? ground : target.m_20182_());
                    return true;
                }
            }
            default -> {
                return true;
            }
        }
        return false;
    }

    private static void next(Drill d, int phase) {
        d.holdAt = null;
        LOG.info("phase {} -> {} after {} ticks", d.phase, phase, d.t);
        d.phase = phase;
        d.t = 0;
    }

    private static boolean terrain(ServerLevel level, Vec3 hit) {
        BlockPos pos = BlockPos.m_274561_(hit.f_82479_, hit.f_82480_ - 0.1D, hit.f_82481_);
        BlockState s = level.m_8055_(pos);
        return s.m_60800_(level, pos) < 0.0F || s.m_204336_(BlockTags.f_144274_) || s.m_204336_(BlockTags.f_13061_)
                || s.m_204336_(BlockTags.f_13029_) || s.m_204336_(BlockTags.f_198156_);
    }

    /** Real ground (blocks only) within `depth` under them. */
    private static Vec3 groundBelow(LivingEntity e, double depth) {
        Vec3 from = e.m_20182_().m_82520_(0.0D, 0.2D, 0.0D);
        BlockHitResult hit = e.m_9236_().m_45547_(new ClipContext(from, from.m_82520_(0.0D, -depth - 0.2D, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        return hit.m_6662_() == HitResult.Type.MISS ? null : hit.m_82450_();
    }

    private static void trail(ServerLevel level, LivingEntity e) {
        Vec3 m = mid(e);
        level.m_8767_(RED, m.f_82479_, m.f_82480_, m.f_82481_, 6, 0.3D, 0.3D, 0.3D, 0.0D);
        level.m_8767_(ParticleTypes.f_123796_, m.f_82479_, m.f_82480_, m.f_82481_, 3, 0.2D, 0.2D, 0.2D, 0.02D);
    }

    /** Rock pillars standing up from the ground in their path, ahead of them (only into air). */
    private static void placePillars(Drill d, ServerLevel level) {
        BlockState[] stones = {Blocks.f_50069_.m_49966_(), Blocks.f_50652_.m_49966_()};
        double step = PILLAR_SPEED * PILLAR_FLY / (PILLARS + 1.0D);
        for (int i = 1; i <= PILLARS; i++) {
            Vec3 c = mid(d.target).m_82549_(d.dir.m_82490_(step * i)).m_82520_(0.0D, 0.03D * step * i, 0.0D);
            Boulder b = new Boulder(c);
            // From the ground under it (or 4 below) up to 3 above their path.
            BlockHitResult hit = level.m_45547_(new ClipContext(c, c.m_82520_(0.0D, -12.0D, 0.0D), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d.target));
            int bottom = (int) Math.floor(hit.m_6662_() == HitResult.Type.MISS ? c.f_82480_ - 4.0D : hit.m_82450_().f_82480_);
            int topY = (int) Math.floor(c.f_82480_ + 3.0D + (i % 2));
            int r = (int) Math.ceil(PILLAR_RADIUS);
            for (int y = bottom; y <= topY; y++) {
                double taper = PILLAR_RADIUS * (1.0D - 0.25D * (y - bottom) / Math.max(1, topY - bottom));
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        if (x * x + z * z > taper * taper) {
                            continue;
                        }
                        BlockPos pos = BlockPos.m_274561_(c.f_82479_ + x, y, c.f_82481_ + z);
                        if (level.m_46859_(pos)) {
                            level.m_7731_(pos, stones[(x + y + z) & 1], 3);
                            b.blocks.add(pos);
                        }
                    }
                }
            }
            level.m_8767_(ParticleTypes.f_123759_, c.f_82479_, bottom + 0.5D, c.f_82481_, 20, 1.2D, 0.3D, 1.2D, 0.05D);
            d.boulders.add(b);
        }
        level.m_6263_(null, d.target.m_20185_(), d.target.m_20186_(), d.target.m_20189_(), SoundEvents.f_11908_, SoundSource.BLOCKS, 1.5F, 0.6F);
    }

    /** They go right through it: a hole bursts through the pillar where they pass (the rest goes at the end). */
    private static void smash(Drill d, ServerLevel level, Boulder b, Vec3 through) {
        b.smashed = true;
        for (Iterator<BlockPos> it = b.blocks.iterator(); it.hasNext(); ) {
            BlockPos pos = it.next();
            if (Math.abs(pos.m_123342_() + 0.5D - through.f_82480_) > 2.2D) {
                continue;
            }
            BlockState state = level.m_8055_(pos);
            if (state.m_60734_() == Blocks.f_50069_ || state.m_60734_() == Blocks.f_50652_) {
                level.m_46796_(2001, pos, Block.m_49956_(state));
                level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 3);
            }
            it.remove();
        }
        hurt(d, PILLAR_SHARE);
        level.m_8767_(ParticleTypes.f_123812_, through.f_82479_, through.f_82480_, through.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_6263_(null, through.f_82479_, through.f_82480_, through.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 1.0F, 1.1F);
        HitSounds.crack(d.target);
        NinjaCombat.shakeBoth(d.p, d.target, 1.0F);
    }

    /** Baryon's fire round the Rasengan. */
    private static void aura(ServerLevel level, Drill d) {
        if (d.ball == null || d.ball.m_213877_()) {
            return;
        }
        Vec3 c = mid(d.ball);
        level.m_8767_(BLUE, c.f_82479_, c.f_82480_, c.f_82481_, 2, 0.3D, 0.3D, 0.3D, 0.0D);
        BaryonUltimate.redAura(level, c, 0.7D * BALL_SCALE, d.t);
        if (d.t % 2 == 0) {
            level.m_8767_(ParticleTypes.f_123744_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.4D, 0.4D, 0.4D, 0.01D);
        }
    }

    private static void grind(ServerLevel level, Vec3 at, int t) {
        for (int i = 0; i < 6; i++) {
            double a = t * 0.9D + i * Math.PI / 3.0D;
            Vec3 o = new Vec3(Math.cos(a) * 1.3D, 0.2D, Math.sin(a) * 1.3D);
            level.m_8767_(i % 2 == 0 ? BLUE : RED, at.f_82479_ + o.f_82479_, at.f_82480_ + o.f_82480_, at.f_82481_ + o.f_82481_, 1,
                    0.0D, 0.0D, 0.0D, 0.0D);
        }
        level.m_8767_(ParticleTypes.f_123744_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 3, 0.3D, 1.0D, 0.3D, 0.05D);
    }

    /** The massive explosion where they hit the ground. */
    private static void blast(Drill d, ServerLevel level, Vec3 at) {
        SAFE_UNTIL.put(d.p, level.m_46467_() + SAFE);
        hurt(d, BLAST_SHARE);
        level.m_255391_(d.p, at.f_82479_, at.f_82480_ + 0.5D, at.f_82481_, 6.0F, false, Level.ExplosionInteraction.NONE);
        new EventSphericalExplosion(Craters.on(level), d.p, (int) Math.floor(at.f_82479_), (int) Math.floor(at.f_82480_), (int) Math.floor(at.f_82481_),
                CRATER, 0L, 0.0F);
        // The drawn impact (HeavenlyFx.dome): a dark flash, then the red-orange dome. Streak and comet end here.
        fx(d, HeavenlyClient.BEAM_OFF, d.target.m_19879_(), at, 0);
        fx(d, HeavenlyClient.COMET_OFF, d.target.m_19879_(), at, 0);
        fx(d, HeavenlyClient.DOME, 0, at, DOME_RADIUS);
        NinjaNet.heavenlySelf(d.p, HeavenlyClient.STOP, 0, 0, 0, 0);
        level.m_8767_(ParticleTypes.f_123812_, at.f_82479_, at.f_82480_ + 2.0D, at.f_82481_, 6, CRATER * 0.4D, 2.0D, CRATER * 0.4D, 0.0D);
        for (ServerPlayer o : level.m_6907_()) {
            double dist = o.m_20182_().m_82554_(at);
            if (dist < 80.0D) {
                NinjaNet.shake(o, 5.0F * (float) (1.0D - dist / 80.0D * 0.7D));
            }
        }
        for (int i = 0; i < 4; i++) {
            level.m_8767_(ParticleTypes.f_123812_, at.f_82479_ + (i - 1.5D) * 2.0D, at.f_82480_ + 1.0D, at.f_82481_ + (i % 2 - 0.5D) * 3.0D,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        // Debris thrown up out of the crater.
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2.0D * i / 48.0D;
            level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_ + 0.3D, at.f_82481_, 0, Math.cos(a), 0.4D, Math.sin(a), 1.6D);
        }
        level.m_8767_(ParticleTypes.f_235902_, at.f_82479_, at.f_82480_ + 1.0D, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11913_, SoundSource.PLAYERS, 4.0F, 0.6F);
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_215771_, SoundSource.PLAYERS, 2.0F, 0.8F);
        HitSounds.heavy(d.target, 1.0F);
        // You drop back down from up there, and the landing doesn't hurt.
        FALLING.add(d.p);
        for (ServerPlayer sp : viewers(d)) {
            NinjaNet.shake(sp, 3.5F);
            sp.m_5661_(Component.m_237113_("HEAVENLY DRILL!").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        }
        LOG.info("Heavenly Drill: blast at {}, crater {}", at, CRATER);
    }

    private static void end(Drill d) {
        NinjaNet.heavenlySelf(d.p, HeavenlyClient.STOP, 0, 0, 0, 0);
        fx(d, HeavenlyClient.TRAIL_OFF, d.p.m_19879_(), d.p.m_20182_(), 0);
        fx(d, HeavenlyClient.COMET_OFF, d.target.m_19879_(), d.target.m_20182_(), 0);
        if (d.ball != null && !d.ball.m_213877_()) {
            d.ball.m_146870_();
        }
        ServerLevel level = (ServerLevel) d.p.m_9236_();
        for (Boulder b : d.boulders) {
            for (BlockPos pos : b.blocks) {
                BlockState state = level.m_8055_(pos);
                if (state.m_60734_() == Blocks.f_50069_ || state.m_60734_() == Blocks.f_50652_) {
                    level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 3);
                }
            }
        }
        d.target.m_21195_(MobEffects.f_19597_);
        SAFE_UNTIL.put(d.p, level.m_46467_() + SAFE);
        try {
            if (net.narutomod.CustomAnimations.isPlaying(d.p)) {
                net.narutomod.CustomAnimations.stopAnimation(d.p);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }
}
