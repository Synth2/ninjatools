package net.homer.ninjatools;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * An entity of our own, with no model, that carries a ShinobiCraft Rasengan away from a hand: it has to be a mob because
 * the ball needs a living owner. Nothing can touch it, on the client either, so no crosshair, health bar or ball ever
 * lands on it (a real bat, even invisible, kept getting hit). Never saved.
 *
 * SRG names: m_6087_ isPickable, m_6094_ isPushable, m_6138_ pushEntities, m_7324_ doPush, m_7334_ push, m_142391_
 * shouldBeSaved, m_21552_ createMobAttributes, m_20704_ of, m_20699_ sized, m_20698_ noSummon, m_20702_ clientTrackingRange, m_20712_ build.
 */
final class HolderBat extends Mob {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "ninjatools");
    static final RegistryObject<EntityType<HolderBat>> TYPE = ENTITIES.register("ball_holder", () -> EntityType.Builder
            .<HolderBat>m_20704_(HolderBat::new, MobCategory.MISC).m_20699_(0.1F, 0.1F).m_20698_().m_20702_(10)
            .m_20712_("ball_holder"));

    static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener(HolderBat::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(TYPE.get(), Mob.m_21552_().m_22265_());
    }

    HolderBat(EntityType<HolderBat> type, Level level) {
        super(type, level);
    }

    HolderBat(Level level) {
        this(TYPE.get(), level);
    }

    @Override
    public boolean m_6087_() {
        return false;
    }

    @Override
    public boolean m_6094_() {
        return false;
    }

    @Override
    protected void m_6138_() {
    }

    @Override
    protected void m_7324_(Entity entity) {
    }

    @Override
    public void m_7334_(Entity entity) {
    }

    @Override
    public boolean m_142391_() {
        return false;
    }
}
