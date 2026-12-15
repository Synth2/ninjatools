package net.homer.ninjatools;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Melee sound kit, layered from ShinobiCraft's own fight sounds (throwpunch = a Naruto game's swing, bonecrack; not kairikimuso, which is a voice shouting the jutsu name)
 * and vanilla ones:
 * - swing: a whoosh on every barehanded punch or kick, hit or miss (the client sends NinjaNet.SWING), higher each combo hit
 * - rapid: each hit of a flurry (barrage, Blitz, rushes, Lotus)
 * - combo: the hit itself, heavier with every step (a slap, a punchy thump, a body thud)
 * - heavy: finishers, launchers and charged punches (a deep impact + a knockback hit + a body slam)
 * - crack: full-charge heavies and counter hits
 * - blocked: a dull thud for a hit into a guard
 *
 * Every hit is built on the explosion boom (f_11913_ GENERIC_EXPLODE): small and high for flurry hits, deep for heavies.
 * Minecraft's attack sounds played through NinjaCombat.sound become real punches (NinjaCombat.punchy).
 *
 * SRG names (SoundEvents): f_11913_ GENERIC_EXPLODE, f_12317_ PLAYER_ATTACK_SWEEP, f_12316_ PLAYER_ATTACK_STRONG, f_12057_ IRON_GOLEM_ATTACK,
 * f_11916_ GENERIC_SMALL_FALL, f_11908_ GENERIC_BIG_FALL, f_215778_ WARDEN_ATTACK_IMPACT, f_12315_ PLAYER_ATTACK_NODAMAGE,
 * f_11708_ BONE_BLOCK_BREAK, f_12314_ PLAYER_ATTACK_KNOCKBACK; m_46467_ getGameTime.
 */
final class HitSounds {
    /** Ticks between two whooshes (fast clicking doesn't stack them). */
    private static final long SWING_GAP = 3L;
    private static final Map<ServerPlayer, Long> LAST_SWING = new WeakHashMap<>();

    private HitSounds() {
    }

    private static float wobble(Entity e, float amount) {
        return (java.util.concurrent.ThreadLocalRandom.current().nextFloat() - 0.5F) * amount;
    }

    static void swing(ServerPlayer p, int step) {
        long now = p.m_9236_().m_46467_();
        Long last = LAST_SWING.get(p);
        if (last != null && now - last < SWING_GAP && now >= last) {
            return;
        }
        LAST_SWING.put(p, now);
        NinjaCombat.scSound(p, "throwpunch", SoundEvents.f_12317_, 0.7F, 1.0F + 0.07F * step + wobble(p, 0.12F));
    }

    /** Combo hit number `step` (1 to 3) landing. */
    /**
     * True while a sword hit is being processed (NinjaCombat.onLivingHurt sets it, cleared on the next hurt and every
     * server tick): the punch sounds (booms, thuds, bone crack) are left out, only the slash sounds play (user
     * 2026-11-14: "the sound effects doesnt sound like slashing").
     */
    static boolean blade;

    static void combo(Entity target, int step) {
        if (blade) {
            return;
        }
        // The weight is the explosion's boom (what makes the shockwave punches feel heavy), a smaller, higher one per hit.
        NinjaCombat.sound(target, SoundEvents.f_11913_, 0.3F + 0.12F * step, 1.7F - 0.15F * step + wobble(target, 0.1F));
        NinjaCombat.sound(target, SoundEvents.f_12316_, 0.6F, 0.9F + 0.1F * step + wobble(target, 0.1F));
        NinjaCombat.sound(target, SoundEvents.f_11916_, 0.6F + 0.1F * step, 0.8F);
    }

    /**
     * One hit of a rapid flurry (barrage, Blitz, Rising Rush, Lion's Barrage, Hidden Lotus): a short thump and a body hit
     * every time, a whoosh every other one (pitch wobbles so a flurry doesn't sound like one sound looping).
     */
    static void rapid(ServerPlayer p, Entity target) {
        NinjaCombat.sound(target, SoundEvents.f_11913_, 0.25F, 1.85F + wobble(target, 0.2F));
        NinjaCombat.sound(target, NinjaCombat.PUNCH, 0.45F, 1.15F + wobble(target, 0.2F));
        NinjaCombat.sound(target, SoundEvents.f_11916_, 0.5F, 0.9F + wobble(target, 0.2F));
        if (p.f_19797_ % 2 == 0) {
            NinjaCombat.scSound(p, "throwpunch", SoundEvents.f_12317_, 0.5F, 1.2F + wobble(p, 0.25F));
        }
    }

    /** A finisher, launcher or heavy: `power` 0 (light heavy) to 1 (full charge). */
    static void heavy(Entity target, float power) {
        if (blade) {
            NinjaCombat.sound(target, Kenjutsu.SLASH_HEAVY, 0.9F, 1.0F);
            return;
        }
        NinjaCombat.sound(target, SoundEvents.f_11913_, 0.7F + 0.4F * power, 1.1F - 0.4F * power + wobble(target, 0.1F));
        NinjaCombat.sound(target, SoundEvents.f_215778_, 0.6F + 0.5F * power, 1.15F - 0.3F * power);
        NinjaCombat.sound(target, SoundEvents.f_12314_, 0.8F, 0.8F - 0.2F * power);
        NinjaCombat.sound(target, SoundEvents.f_11908_, 0.8F, 0.7F);
    }

    static void crack(Entity target) {
        if (blade) {
            return;
        }
        NinjaCombat.scSound(target, "bonecrack", SoundEvents.f_11708_, 0.9F, 1.0F + wobble(target, 0.15F));
    }

    static void blocked(Entity guard) {
        NinjaCombat.sound(guard, SoundEvents.f_12315_, 0.9F, 0.7F);
        NinjaCombat.sound(guard, SoundEvents.f_11916_, 0.8F, 0.6F);
    }
}
