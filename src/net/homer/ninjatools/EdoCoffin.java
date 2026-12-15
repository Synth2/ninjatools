package net.homer.ninjatools;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Edo Tensei's coffin (ninjatools:edo_coffin), after the Eden Addon's (EntityCoffin / ModelEdoCoffin): it rises out of
 * the ground and its lid swings open (OPEN ticks), stands open until CLOSE_AT, then the lid shuts and it sinks back
 * (OPEN ticks) and is gone. Nothing but a picture: no collision, never saved. Both sides run the same clock (its
 * age), so nothing needs syncing; EdoCoffinRenderer draws it.
 *
 * SRG names: f_19797_ tickCount, m_20242_ setNoGravity, m_146870_ discard, m_142391_ shouldBeSaved, m_6087_ isPickable,
 * m_5829_ canBeCollidedWith.
 */
final class EdoCoffin extends Entity {
    static final int OPEN = 30;
    static final int CLOSE_AT = 90;

    EdoCoffin(EntityType<? extends EdoCoffin> type, Level level) {
        super(type, level);
        m_20242_(true);
    }

    @Override
    public void m_8119_() {
        super.m_8119_();
        if (!m_9236_().f_46443_ && f_19797_ >= CLOSE_AT + OPEN) {
            m_146870_();
        }
    }

    /** 0 sunk, 1 fully risen (unsmoothed). */
    float rise(float partial) {
        float t = f_19797_ + partial;
        return t < CLOSE_AT ? clamp(t / 15.0F) : 1.0F - clamp((t - CLOSE_AT - 15.0F) / 15.0F);
    }

    /** 0 shut, 1 wide open. */
    float lid(float partial) {
        float t = f_19797_ + partial;
        if (t < CLOSE_AT) {
            float f = clamp((t - 15.0F) / 15.0F);
            return f * f;
        }
        float f = clamp((t - CLOSE_AT) / 15.0F);
        return 1.0F - f * f;
    }

    private static float clamp(float f) {
        return f < 0.0F ? 0.0F : Math.min(f, 1.0F);
    }

    @Override
    protected void m_8097_() {
    }

    @Override
    protected void m_7378_(CompoundTag tag) {
    }

    @Override
    protected void m_7380_(CompoundTag tag) {
    }

    @Override
    public boolean m_142391_() {
        return false;
    }

    @Override
    public boolean m_6087_() {
        return false;
    }
}
