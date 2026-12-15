package net.homer.ninjatools;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Optional;
import java.util.UUID;

/**
 * A reanimated shinobi (EdoTensei): someone you killed, brought back in their own skin and armor (ReanimatedRenderer
 * draws the player whose SOUL it is, cracked like Edo Tensei bodies), fighting for its MASTER for LIFE ticks. It
 * regenerates like a reanimated body rebuilding from ash, can't be hurt by its master, and goes for whoever attacks
 * its master, whoever its master attacks, and whoever attacks it; otherwise it follows its master.
 *
 * SRG names: m_135353_ defineId, m_135372_ define, m_135381_ set, m_135370_ get, f_19804_ entityData, m_8097_
 * defineSynchedData, m_8099_ registerGoals, f_21345_ goalSelector, m_25352_ addGoal, m_21552_ createMobAttributes,
 * m_22268_ add, m_21530_ setPersistenceRequired, m_5448_ getTarget, m_6710_ setTarget, m_21188_ getLastHurtByMob,
 * m_21214_ getLastHurtMob, m_21573_ getNavigation, m_5624_ moveTo, m_7307_ isAlliedTo, m_6469_ hurt, m_6667_ die,
 * m_7378_/m_7380_ read/addAdditionalSaveData, m_11259_ PlayerList.getPlayer, m_6846_ getPlayerList.
 */
final class Reanimated extends PathfinderMob {
    static final EntityDataAccessor<Optional<UUID>> SOUL = SynchedEntityData.m_135353_(Reanimated.class, EntityDataSerializers.f_135041_);
    private static final int LIFE = 2400;
    private static final int REGEN_EVERY = 10;
    private static final float REGEN = 2.0F;
    private static final double FOLLOW = 5.0D;
    private static final double CATCH_UP = 32.0D;
    private static final ParticleOptions ASH = new DustParticleOptions(new Vector3f(0.35F, 0.33F, 0.3F), 1.0F);
    private static final ParticleOptions PAPER = new DustParticleOptions(new Vector3f(0.95F, 0.93F, 0.85F), 1.0F);

    private UUID master;
    private int life;

    Reanimated(EntityType<? extends Reanimated> type, Level level) {
        super(type, level);
        m_21530_();
    }

    static AttributeSupplier.Builder attributes() {
        return Mob.m_21552_().m_22268_(Attributes.f_22276_, 60.0D).m_22268_(Attributes.f_22281_, 7.0D)
                .m_22268_(Attributes.f_22279_, 0.33D).m_22268_(Attributes.f_22277_, 40.0D).m_22268_(Attributes.f_22284_, 4.0D);
    }

    @Override
    protected void m_8097_() {
        super.m_8097_();
        f_19804_.m_135372_(SOUL, Optional.empty());
    }

    UUID soul() {
        return f_19804_.m_135370_(SOUL).orElse(null);
    }

    void setup(UUID soul, ServerPlayer master) {
        f_19804_.m_135381_(SOUL, Optional.of(soul));
        this.master = master.m_20148_();
    }

    UUID master() {
        return master;
    }

    @Override
    protected void m_8099_() {
        f_21345_.m_25352_(0, new FloatGoal(this));
        f_21345_.m_25352_(1, new MeleeAttackGoal(this, 1.3D, true));
        f_21345_.m_25352_(5, new RandomLookAroundGoal(this));
    }

    private ServerPlayer masterPlayer() {
        return master == null || !(m_9236_() instanceof ServerLevel level) ? null : level.m_7654_().m_6846_().m_11259_(master);
    }

    @Override
    public boolean m_7307_(Entity other) {
        if (other instanceof Reanimated r && master != null && master.equals(r.master)) {
            return true;
        }
        return other != null && master != null && master.equals(other.m_20148_()) || super.m_7307_(other);
    }

    @Override
    public boolean m_6469_(DamageSource source, float amount) {
        if (source.m_7639_() != null && m_7307_(source.m_7639_())) {
            return false;
        }
        return super.m_6469_(source, amount);
    }

    @Override
    public void m_8119_() {
        super.m_8119_();
        if (!(m_9236_() instanceof ServerLevel level)) {
            return;
        }
        life++;
        ServerPlayer m = masterPlayer();
        if (life >= LIFE || m == null || !m.m_6084_() || m.m_9236_() != level) {
            crumble();
            return;
        }
        if (life % REGEN_EVERY == 0 && m_21223_() < m_21233_()) {
            // The body rebuilds itself from ash, as reanimated bodies do.
            m_5634_(REGEN);
            level.m_8767_(ASH, m_20185_(), m_20186_() + 1.0D, m_20189_(), 6, 0.3D, 0.5D, 0.3D, 0.0D);
        }
        if (life % 10 == 0) {
            pickTarget(m);
        }
        LivingEntity target = m_5448_();
        if (target == null || !target.m_6084_()) {
            double d = m_20270_(m);
            if (d > CATCH_UP) {
                Vec3 behind = m.m_20182_().m_82546_(m.m_20154_().m_82490_(2.0D));
                m_6021_(behind.f_82479_, m.m_20186_(), behind.f_82481_);
            } else if (d > FOLLOW) {
                m_21573_().m_5624_(m, 1.2D);
            }
        }
    }

    /** Whoever attacks its master, whoever its master attacks, or whoever attacks it. */
    private void pickTarget(ServerPlayer m) {
        LivingEntity current = m_5448_();
        if (current != null && current.m_6084_() && !m_7307_(current)) {
            return;
        }
        for (LivingEntity candidate : new LivingEntity[] {m.m_21188_(), m.m_21214_(), m_21188_()}) {
            if (candidate != null && candidate != this && candidate.m_6084_() && !m_7307_(candidate)
                    && !(candidate instanceof Player p && (p.m_5833_() || p.m_7500_()))) {
                m_6710_(candidate);
                return;
            }
        }
        m_6710_(null);
    }

    /** Back to dust: the reanimation is over. */
    void crumble() {
        if (m_9236_() instanceof ServerLevel level) {
            level.m_8767_(PAPER, m_20185_(), m_20186_() + 1.0D, m_20189_(), 40, 0.35D, 0.8D, 0.35D, 0.0D);
            level.m_8767_(ASH, m_20185_(), m_20186_() + 1.0D, m_20189_(), 40, 0.35D, 0.8D, 0.35D, 0.0D);
            level.m_8767_(ParticleTypes.f_123796_, m_20185_(), m_20186_() + 1.0D, m_20189_(), 10, 0.3D, 0.6D, 0.3D, 0.02D);
        }
        m_146870_();
    }

    @Override
    public void m_6667_(DamageSource source) {
        super.m_6667_(source);
        crumble();
    }

    @Override
    public void m_7380_(CompoundTag tag) {
        super.m_7380_(tag);
        if (master != null) {
            tag.m_128362_("EdoMaster", master);
        }
        UUID soul = soul();
        if (soul != null) {
            tag.m_128362_("EdoSoul", soul);
        }
        tag.m_128405_("EdoLife", life);
    }

    @Override
    public void m_7378_(CompoundTag tag) {
        super.m_7378_(tag);
        if (tag.m_128403_("EdoMaster")) {
            master = tag.m_128342_("EdoMaster");
        }
        if (tag.m_128403_("EdoSoul")) {
            f_19804_.m_135381_(SOUL, Optional.of(tag.m_128342_("EdoSoul")));
        }
        life = tag.m_128451_("EdoLife");
    }
}
