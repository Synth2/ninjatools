package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tailed beast passives: every jinchuriki gets their beast's own passive, cloak or not; stronger with the cloak on.
 * 1 Shukaku    Sand Guard: sand blocks one hit by someone, then recharges (SAND_COOLDOWN, faster in the cloak).
 * 2 Matatabi   Blue Cat Fire: your hits stack blue flames on them; at CAT_STACKS they burst. No fall damage.
 * 3 Isobu      Coral Shell: each hit in a row on you does less (CORAL_STEP per hit, down to CORAL_FLOOR).
 * 4 Son Goku   Lava Skin: whoever punches you is burned and pushed off.
 * 5 Kokuo      Steam Charge: sprint STEAM_SPRINT ticks and your next hit is a ram: more damage, sent flying.
 * 6 Saiken     Acid Slime: your hits corrode (ShinobiCraft's Corrosion), whoever punches you is slowed by slime.
 * 7 Chomei     Insect Wings: more air jumps and gliding (client, NinjaToolsClient; synced by NinjaNet.beast). No fall damage.
 * 8 Gyuki      Ink Escape: a big hit (INK_BIG of your max health) sprays ink: they're blinded, you slip away, cooldown.
 * 9 Kurama     Nine-Tails Healing: you heal all the time, faster out of combat.
 * Logged as "[ninjatools/beast]" when one goes off.
 *
 * SRG names: f_19797_ tickCount, m_21233_ getMaxHealth, m_21223_ getHealth, m_5634_ heal, m_20142_ isSprinting,
 * m_7639_ getEntity, m_7640_ getDirectEntity, m_6469_ hurt, f_19802_ invulnerableTime, m_20254_ setSecondsOnFire,
 * m_7292_ addEffect, m_8767_ sendParticles, m_9774_ teleport, m_6021_ teleportTo, m_45756_ noCollision, m_20191_
 * getBoundingBox, m_82383_ AABB.move, m_269291_ damageSources, m_269075_ playerAttack, m_269425_ magic, m_49966_
 * defaultBlockState, f_123794_ BLOCK, f_123745_ SOUL_FIRE_FLAME, f_123765_ SQUID_INK, f_123753_ ITEM_SLIME, f_123756_ LAVA,
 * f_123796_ CLOUD, f_123762_ SMOKE, f_49992_ SAND; sounds f_12331_ SAND_BREAK, f_11874_ FIRECHARGE_USE, f_11827_
 * CORAL_BLOCK_HIT, f_12032_ LAVA_POP, f_11937_ FIRE_EXTINGUISH, f_12388_ SLIME_SQUISH, f_12441_ SQUID_SQUIRT,
 * f_11705_ BLAZE_SHOOT; effects f_19610_ BLINDNESS, f_19597_ MOVEMENT_SLOWDOWN.
 */
final class BeastPassives {
    private static final long SAND_COOLDOWN = 160L;
    private static final long SAND_COOLDOWN_CLOAK = 100L;
    private static final int CAT_STACKS = 5;
    private static final int CAT_STACKS_CLOAK = 3;
    private static final long CAT_DECAY = 60L;
    private static final float CAT_BURST = 6.0F;
    private static final long CORAL_WINDOW = 30L;
    private static final float CORAL_STEP = 0.08F;
    private static final float CORAL_STEP_CLOAK = 0.12F;
    private static final float CORAL_FLOOR = 0.4F;
    private static final float LAVA_DAMAGE = 2.0F;
    private static final long LAVA_GAP = 10L;
    private static final int STEAM_SPRINT = 30;
    private static final int STEAM_SPRINT_CLOAK = 15;
    private static final float STEAM_DAMAGE = 1.5F;
    private static final float INK_BIG = 0.15F;
    private static final float INK_BIG_CLOAK = 0.10F;
    private static final long INK_COOLDOWN = 400L;
    private static final long INK_COOLDOWN_CLOAK = 240L;
    private static final double INK_DISTANCE = 5.0D;
    private static final float HEAL_FIGHTING = 0.01F;
    private static final float HEAL_RESTING = 0.03F;
    private static final long COMBAT = 100L;
    private static final ParticleOptions SAND = new BlockParticleOption(ParticleTypes.f_123794_, Blocks.f_49992_.m_49966_());
    private static final Logger LOG = LogManager.getLogger("ninjatools/beast");

    private static final class Beast {
        int tails;
        boolean cloak;
        long sandReadyAt;
        long inkReadyAt;
        int sprint;
        boolean steam;
        long lastCombat = -1000L;
        long coralLast = -1000L;
        int coralStreak;
        long inkSafeUntil = -1L;
        int syncedTails = -1;
        boolean syncedCloak;
    }

    private record Fire(int stacks, long at) {
    }

    private static final Map<ServerPlayer, Beast> BEASTS = new WeakHashMap<>();
    private static final Map<LivingEntity, Fire> FIRE = new WeakHashMap<>();
    private static final Map<LivingEntity, Long> LAVA_LAST = new WeakHashMap<>();

    private BeastPassives() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(BeastPassives::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, BeastPassives::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingHurtEvent.class, BeastPassives::onHurt);
        MinecraftForge.EVENT_BUS.addListener(BeastPassives::onFall);
    }

    private static Beast beast(ServerPlayer p) {
        return BEASTS.computeIfAbsent(p, k -> new Beast());
    }

    private static int tails(ServerPlayer p) {
        Beast b = BEASTS.get(p);
        return b == null ? 0 : b.tails;
    }

    private static long now(Entity e) {
        return e.m_9236_().m_46467_();
    }

    private static void say(ServerPlayer p, String text, ChatFormatting color) {
        p.m_5661_(Component.m_237113_(text).m_130940_(color), true);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !NinjaCombat.enabled.get()) {
            return;
        }
        Beast b = beast(p);
        long now = now(p);
        if (p.f_19797_ % 10 == 0) {
            int tails;
            try {
                tails = EntityBijuManager.getTails(p);
            } catch (RuntimeException ex) {
                tails = 0;
            }
            b.tails = tails;
            // Mastered at the Falls of Truth: always at cloak strength.
            b.cloak = Kits.cloak(p) || FallsOfTruth.mastered(p);
            if (b.tails != b.syncedTails || b.cloak != b.syncedCloak) {
                b.syncedTails = b.tails;
                b.syncedCloak = b.cloak;
                NinjaNet.beast(p, b.tails, b.cloak);
            }
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        // Kurama: always healing, faster out of combat.
        if (b.tails == 9 && p.f_19797_ % 20 == 0 && p.m_21223_() < p.m_21233_() && p.m_6084_()) {
            float share = now - b.lastCombat > COMBAT ? HEAL_RESTING : HEAL_FIGHTING;
            p.m_5634_(p.m_21233_() * share * (b.cloak ? 2.0F : 1.0F));
            level.m_8767_(ParticleTypes.f_123744_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 3, 0.3D, 0.5D, 0.3D, 0.01D);
        }
        // Kokuo: sprinting builds steam for a ram.
        if (b.tails == 5) {
            b.sprint = p.m_20142_() ? b.sprint + 1 : Math.max(0, b.sprint - 2);
            if (!b.steam && b.sprint >= (b.cloak ? STEAM_SPRINT_CLOAK : STEAM_SPRINT)) {
                b.steam = true;
                NinjaCombat.sound(p, SoundEvents.f_11937_, 0.8F, 0.8F);
                say(p, "STEAM CHARGED - next hit rams", ChatFormatting.WHITE);
            }
            if (b.steam && p.f_19797_ % 3 == 0) {
                level.m_8767_(ParticleTypes.f_123796_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 2, 0.3D, 0.4D, 0.3D, 0.02D);
            }
        }
    }

    /** Shukaku's sand catches the hit; Gyuki's ink escape keeps you untouchable a moment. */
    private static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !NinjaCombat.enabled.get()) {
            return;
        }
        Beast b = BEASTS.get(p);
        Entity by = event.getSource().m_7639_();
        if (b == null || by == null || by == p) {
            return;
        }
        long now = now(p);
        if (now <= b.inkSafeUntil) {
            event.setCanceled(true);
            return;
        }
        if (b.tails == 1 && now >= b.sandReadyAt) {
            event.setCanceled(true);
            b.sandReadyAt = now + (b.cloak ? SAND_COOLDOWN_CLOAK : SAND_COOLDOWN);
            ServerLevel level = (ServerLevel) p.m_9236_();
            Vec3 to = by.m_20182_().m_82546_(p.m_20182_());
            Vec3 at = p.m_20182_().m_82520_(0.0D, 1.0D, 0.0D).m_82549_(to.m_82553_() > 1.0E-4D ? to.m_82541_().m_82490_(0.8D) : Vec3.f_82478_);
            level.m_8767_(SAND, at.f_82479_, at.f_82480_, at.f_82481_, 60, 0.6D, 0.8D, 0.6D, 0.1D);
            NinjaCombat.sound(p, SoundEvents.f_12331_, 1.2F, 0.7F);
            say(p, "SAND GUARD", ChatFormatting.GOLD);
            LOG.info("{}: Sand Guard blocked {}", p.m_7755_().getString(), by.m_7755_().getString());
        }
    }

    private static void onHurt(LivingHurtEvent event) {
        if (!NinjaCombat.enabled.get()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        DamageSource source = event.getSource();
        Entity by = source.m_7639_();
        boolean melee = by != null && source.m_7640_() == by;
        if (victim instanceof ServerPlayer p && by != null && by != p) {
            victimSide(event, p, beast(p), by, melee);
        }
        if (by instanceof ServerPlayer p && victim != p) {
            Beast b = beast(p);
            b.lastCombat = now(p);
            if (melee) {
                attackerSide(event, p, b, victim);
            }
        }
    }

    private static void victimSide(LivingHurtEvent event, ServerPlayer p, Beast b, Entity by, boolean melee) {
        long now = now(p);
        b.lastCombat = now;
        ServerLevel level = (ServerLevel) p.m_9236_();
        switch (b.tails) {
            case 3 -> {
                // Isobu: the shell hardens with every hit in a row.
                b.coralStreak = now - b.coralLast <= CORAL_WINDOW ? b.coralStreak + 1 : 0;
                b.coralLast = now;
                if (b.coralStreak > 0) {
                    float cut = Math.max(CORAL_FLOOR, 1.0F - b.coralStreak * (b.cloak ? CORAL_STEP_CLOAK : CORAL_STEP));
                    event.setAmount(event.getAmount() * cut);
                    level.m_8767_(ParticleTypes.f_123769_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 8, 0.4D, 0.6D, 0.4D, 0.1D);
                    NinjaCombat.sound(p, SoundEvents.f_11827_, 1.0F, 0.6F + 0.05F * b.coralStreak);
                    if (b.coralStreak == 3) {
                        say(p, "CORAL SHELL", ChatFormatting.DARK_AQUA);
                    }
                }
            }
            case 4 -> {
                // Son Goku: lava skin burns whoever punches you.
                if (melee && by instanceof LivingEntity hitter) {
                    Long last = LAVA_LAST.get(hitter);
                    if (last == null || now - last >= LAVA_GAP || now < last) {
                        LAVA_LAST.put(hitter, now);
                        hitter.m_20254_(b.cloak ? 5 : 3);
                        hitter.f_19802_ = 0;
                        hitter.m_6469_(p.m_269291_().m_269425_(), LAVA_DAMAGE * (b.cloak ? 2.0F : 1.0F));
                        Vec3 away = NinjaCombat.flatDir(p, hitter);
                        NinjaCombat.freeze(hitter, 1, new Vec3(away.f_82479_ * 0.7D, 0.25D, away.f_82481_ * 0.7D));
                        level.m_8767_(ParticleTypes.f_123756_, hitter.m_20185_(), hitter.m_20186_() + 1.0D, hitter.m_20189_(), 8,
                                0.3D, 0.4D, 0.3D, 0.0D);
                        NinjaCombat.sound(hitter, SoundEvents.f_12032_, 1.0F, 0.8F);
                    }
                }
            }
            case 6 -> {
                // Saiken: slime sticks to whoever punches you.
                if (melee && by instanceof LivingEntity hitter) {
                    hitter.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 40, b.cloak ? 2 : 1));
                    level.m_8767_(ParticleTypes.f_123753_, hitter.m_20185_(), hitter.m_20186_() + 1.0D, hitter.m_20189_(), 10,
                            0.3D, 0.5D, 0.3D, 0.05D);
                    NinjaCombat.sound(hitter, SoundEvents.f_12388_, 0.8F, 0.9F);
                }
            }
            case 8 -> inkEscape(event, p, b, by);
            default -> {
            }
        }
    }

    /** Gyuki: a big hit sprays ink in their face and you slip away. */
    private static void inkEscape(LivingHurtEvent event, ServerPlayer p, Beast b, Entity by) {
        long now = now(p);
        if (now < b.inkReadyAt || event.getAmount() < p.m_21233_() * (b.cloak ? INK_BIG_CLOAK : INK_BIG)) {
            return;
        }
        b.inkReadyAt = now + (b.cloak ? INK_COOLDOWN_CLOAK : INK_COOLDOWN);
        event.setAmount(event.getAmount() * 0.5F);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(ParticleTypes.f_123765_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 80, 1.0D, 1.0D, 1.0D, 0.1D);
        NinjaCombat.sound(p, SoundEvents.f_12441_, 1.5F, 0.7F);
        if (by instanceof LivingEntity hitter && hitter.m_20270_(p) < 12.0F) {
            hitter.m_7292_(new MobEffectInstance(MobEffects.f_19610_, b.cloak ? 80 : 50, 0));
            level.m_8767_(ParticleTypes.f_123765_, hitter.m_20185_(), hitter.m_20186_() + 1.5D, hitter.m_20189_(), 30, 0.3D, 0.3D, 0.3D, 0.05D);
        }
        Vec3 away = NinjaCombat.flatDir(by, p).m_82490_(INK_DISTANCE);
        Vec3 dest = p.m_20182_().m_82549_(away);
        if (level.m_45756_(p, p.m_20191_().m_82383_(away))) {
            p.f_8906_.m_9774_(dest.f_82479_, dest.f_82480_, dest.f_82481_, p.m_146908_(), p.m_146909_());
        }
        b.inkSafeUntil = now + 10L;
        say(p, "INK ESCAPE", ChatFormatting.DARK_GRAY);
        LOG.info("{}: Ink Escape from {}", p.m_7755_().getString(), by.m_7755_().getString());
    }

    private static void attackerSide(LivingHurtEvent event, ServerPlayer p, Beast b, LivingEntity target) {
        long now = now(p);
        ServerLevel level = (ServerLevel) p.m_9236_();
        switch (b.tails) {
            case 2 -> {
                // Matatabi: blue cat fire stacks up and bursts.
                Fire f = FIRE.get(target);
                int stacks = f != null && now - f.at() <= CAT_DECAY ? f.stacks() + 1 : 1;
                level.m_8767_(ParticleTypes.f_123745_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 4 * stacks,
                        0.3D, 0.5D, 0.3D, 0.02D);
                if (stacks >= (b.cloak ? CAT_STACKS_CLOAK : CAT_STACKS)) {
                    FIRE.remove(target);
                    target.f_19802_ = 0;
                    target.m_6469_(p.m_269291_().m_269425_(), CAT_BURST * (b.cloak ? 1.5F : 1.0F));
                    target.m_20254_(3);
                    level.m_8767_(ParticleTypes.f_123745_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 60,
                            0.6D, 0.8D, 0.6D, 0.15D);
                    NinjaCombat.sound(target, SoundEvents.f_11874_, 1.2F, 0.7F);
                    say(p, "BLUE CAT FIRE!", ChatFormatting.BLUE);
                } else {
                    FIRE.put(target, new Fire(stacks, now));
                }
            }
            case 5 -> {
                // Kokuo: the charged hit is a ram.
                if (b.steam) {
                    b.steam = false;
                    b.sprint = 0;
                    event.setAmount(event.getAmount() * STEAM_DAMAGE * (b.cloak ? 1.2F : 1.0F));
                    Vec3 dir = NinjaCombat.flatDir(p, target);
                    double power = b.cloak ? 2.6D : 2.0D;
                    NinjaCombat.freeze(target, 2, new Vec3(dir.f_82479_ * power, 0.5D, dir.f_82481_ * power));
                    NinjaCombat.trackLaunch(p, target);
                    level.m_8767_(ParticleTypes.f_123796_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 40,
                            0.5D, 0.5D, 0.5D, 0.2D);
                    NinjaCombat.sound(target, SoundEvents.f_11937_, 1.2F, 0.6F);
                    HitSounds.heavy(target, 0.7F);
                    say(p, "STEAM RAM!", ChatFormatting.WHITE);
                }
            }
            case 6 -> {
                // Saiken: acid corrodes them.
                target.m_7292_(new MobEffectInstance(ModEffects.CORROSION.get(), 60, b.cloak ? 1 : 0));
                level.m_8767_(ParticleTypes.f_123753_, target.m_20185_(), target.m_20186_() + 1.0D, target.m_20189_(), 6,
                        0.3D, 0.4D, 0.3D, 0.02D);
            }
            default -> {
            }
        }
    }

    /** Matatabi lands on its feet; Chomei glides. */
    private static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && NinjaCombat.enabled.get() && (tails(p) == 2 || tails(p) == 7)) {
            event.setCanceled(true);
        }
    }
}
