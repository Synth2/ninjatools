package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Optional;
import java.util.UUID;

/**
 * Your Dark Self (FallsOfTruth): comes out of the Falls of Truth when you meditate there. Your own skin, washed dark
 * (DarkSelfRenderer), with your own max health, attack (+ATTACK_BONUS) and armor. It only fights you: it walks you
 * down, blinks behind you when you keep away (BLINK_EVERY), and winds up a heavy punch now and then (HEAVY_EVERY,
 * telegraphed for WINDUP ticks). It fades if you leave or die; beating it is FallsOfTruth.defeated. Never saved.
 *
 * SRG names: m_135353_ defineId, m_135372_ define, m_135381_ set, m_135370_ get, f_19804_ entityData, m_8097_
 * defineSynchedData, m_8099_ registerGoals, f_21345_ goalSelector, m_25352_ addGoal, m_21552_ createMobAttributes,
 * m_22268_ add, m_21051_ getAttribute, m_22100_ setBaseValue, m_22135_ getValue, m_21153_ setHealth, m_6710_ setTarget,
 * m_6469_ hurt, m_6667_ die, m_142391_ shouldBeSaved, m_21530_ setPersistenceRequired, m_7654_ getServer, m_11259_ getPlayer.
 */
final class DarkSelf extends PathfinderMob {
    static final EntityDataAccessor<Optional<UUID>> SOUL = SynchedEntityData.m_135353_(DarkSelf.class, EntityDataSerializers.f_135041_);
    private static final double ATTACK_BONUS = 2.0D;
    private static final int BLINK_EVERY = 50;
    private static final int HEAVY_EVERY = 120;
    private static final int WINDUP = 12;
    private static final ParticleOptions DARK = new DustParticleOptions(new Vector3f(0.15F, 0.05F, 0.2F), 1.4F);

    private int age;
    private int windup = -1;
    private boolean taunted;

    DarkSelf(EntityType<? extends DarkSelf> type, Level level) {
        super(type, level);
        m_21530_();
    }

    static AttributeSupplier.Builder attributes() {
        return Mob.m_21552_().m_22268_(Attributes.f_22276_, 20.0D).m_22268_(Attributes.f_22281_, 4.0D)
                .m_22268_(Attributes.f_22279_, 0.36D).m_22268_(Attributes.f_22277_, 64.0D).m_22268_(Attributes.f_22284_, 0.0D);
    }

    @Override
    protected void m_8097_() {
        super.m_8097_();
        f_19804_.m_135372_(SOUL, Optional.empty());
    }

    UUID soul() {
        return f_19804_.m_135370_(SOUL).orElse(null);
    }

    /** Becomes the dark side of `p`: their skin, health, attack and armor. */
    void mirror(ServerPlayer p) {
        f_19804_.m_135381_(SOUL, Optional.of(p.m_20148_()));
        copy(p, Attributes.f_22276_, 0.0D);
        copy(p, Attributes.f_22281_, ATTACK_BONUS);
        copy(p, Attributes.f_22284_, 0.0D);
        m_21153_(m_21233_());
        m_6710_(p);
    }

    private void copy(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attribute, double plus) {
        AttributeInstance from = p.m_21051_(attribute);
        AttributeInstance to = m_21051_(attribute);
        if (from != null && to != null) {
            to.m_22100_(from.m_22135_() + plus);
        }
    }

    private ServerPlayer player() {
        UUID id = soul();
        return id == null || !(m_9236_() instanceof ServerLevel level) ? null : level.m_7654_().m_6846_().m_11259_(id);
    }

    @Override
    protected void m_8099_() {
        f_21345_.m_25352_(0, new FloatGoal(this));
        f_21345_.m_25352_(1, new MeleeAttackGoal(this, 1.4D, true));
    }

    @Override
    public boolean m_142391_() {
        return false;
    }

    /** Only you can hurt it, and it only cares about you. */
    @Override
    public boolean m_6469_(DamageSource source, float amount) {
        ServerPlayer p = player();
        if (p != null && source.m_7639_() != null && source.m_7639_() != p) {
            return false;
        }
        boolean hurt = super.m_6469_(source, amount);
        if (hurt && p != null && !taunted && m_21223_() < m_21233_() * 0.5F) {
            taunted = true;
            p.m_213846_(Component.m_237113_("<Dark " + p.m_7755_().getString() + "> You can't get rid of me. I AM you.")
                    .m_130940_(ChatFormatting.DARK_PURPLE));
        }
        return hurt;
    }

    @Override
    public void m_8119_() {
        super.m_8119_();
        if (!(m_9236_() instanceof ServerLevel level)) {
            return;
        }
        age++;
        ServerPlayer p = player();
        if (p == null || !p.m_6084_() || p.m_9236_() != level) {
            fade();
            return;
        }
        m_6710_(p);
        if (age % 4 == 0) {
            level.m_8767_(DARK, m_20185_(), m_20186_() + 1.0D, m_20189_(), 2, 0.3D, 0.6D, 0.3D, 0.0D);
        }
        double d = m_20270_(p);
        // Keep away and it's right behind you.
        if (age % BLINK_EVERY == 0 && d > 5.0D && d < 40.0D) {
            Vec3 behind = p.m_20182_().m_82546_(p.m_20154_().m_82542_(1.0D, 0.0D, 1.0D).m_82541_().m_82490_(1.5D));
            level.m_8767_(ParticleTypes.f_123759_, m_20185_(), m_20186_() + 1.0D, m_20189_(), 10, 0.3D, 0.6D, 0.3D, 0.02D);
            m_6021_(behind.f_82479_, p.m_20186_(), behind.f_82481_);
            level.m_8767_(DARK, m_20185_(), m_20186_() + 1.0D, m_20189_(), 20, 0.3D, 0.6D, 0.3D, 0.0D);
            NinjaCombat.sound(this, SoundEvents.f_12317_, 0.8F, 0.6F);
        }
        // A heavy punch, wound up so you can see it coming.
        if (windup < 0 && age % HEAVY_EVERY == 0 && d < 4.0D) {
            windup = WINDUP;
            NinjaCombat.sound(this, SoundEvents.f_215771_, 0.4F, 1.6F);
        }
        if (windup > 0) {
            windup--;
            level.m_8767_(DARK, m_20185_(), m_20186_() + 1.2D, m_20189_(), 6, 0.5D, 0.5D, 0.5D, 0.0D);
            if (windup == 0) {
                windup = -1;
                if (m_20270_(p) < 4.5D) {
                    p.f_19802_ = 0;
                    p.m_6469_(m_269291_().m_269333_(this), (float) m_21051_(Attributes.f_22281_).m_22135_() * 1.8F);
                    Vec3 dir = NinjaCombat.flatDir(this, p);
                    NinjaCombat.freeze(p, 2, new Vec3(dir.f_82479_ * 1.6D, 0.5D, dir.f_82481_ * 1.6D));
                    HitSounds.heavy(p, 0.8F);
                    NinjaNet.shake(p, 1.2F);
                }
            }
        }
    }

    private void fade() {
        if (m_9236_() instanceof ServerLevel level) {
            level.m_8767_(DARK, m_20185_(), m_20186_() + 1.0D, m_20189_(), 40, 0.4D, 0.8D, 0.4D, 0.0D);
        }
        m_146870_();
    }

    @Override
    public void m_6667_(DamageSource source) {
        super.m_6667_(source);
        ServerPlayer p = player();
        if (p != null && source.m_7639_() == p) {
            FallsOfTruth.defeated(p);
        }
        fade();
    }
}
