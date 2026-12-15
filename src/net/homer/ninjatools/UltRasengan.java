package net.homer.ninjatools;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.narutomod.entity.EntityRasengan;

/**
 * ShinobiCraft's Rasengan, for the Hiraishin Ultimate: touching it does nothing (ShinobiCraft's does 10 + 20 * scale^2
 * damage, flings you 20 blocks and goes away, which one-shots anyone with a giant one), so the Ultimate deals its own
 * damage and the ball stays visible while it grinds. Never saved. Clients see a plain Rasengan.
 *
 * SRG names: m_7334_ push(Entity), m_6094_ isPushable, m_142391_ shouldBeSaved.
 */
final class UltRasengan extends EntityRasengan.EC {
    UltRasengan(LivingEntity holder, float scale) {
        super(holder, scale);
    }

    /** Full size at once (ShinobiCraft grows a Rasengan over its first 30 ticks): standing in for one already formed. */
    UltRasengan grown() {
        ticksAlive = 31;
        setEntityScale(getFullScale());
        return this;
    }

    @Override
    public void m_7334_(Entity entity) {
    }

    @Override
    public boolean m_6094_() {
        return false;
    }

    @Override
    public boolean m_142391_() {
        return false;
    }
}
