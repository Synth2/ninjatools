package net.homer.ninjatools;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityClone;

/**
 * A shadow clone for moves to puppet: ShinobiCraft's clones look like their summoner (drawn by its RenderClone) but can't
 * play animations, since only players and CustomAnimations.AnimatedEntity mobs do. This one can.
 *
 * SRG names: m_20704_ of, m_20699_ sized, m_20698_ noSummon, m_20702_ clientTrackingRange, m_20712_ build,
 * m_22265_ AttributeSupplier.Builder.build.
 */
final class AnimatedClone extends EntityClone.Base implements CustomAnimations.AnimatedEntity {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "ninjatools");
    static final RegistryObject<EntityType<AnimatedClone>> TYPE = ENTITIES.register("animated_clone", () -> EntityType.Builder
            .<AnimatedClone>m_20704_(AnimatedClone::new, MobCategory.MISC).m_20699_(0.6F, 1.8F).m_20698_().m_20702_(10)
            .m_20712_("animated_clone"));

    static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        modBus.addListener(AnimatedClone::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(TYPE.get(), EntityClone.Base.createAttributes().m_22265_());
    }

    AnimatedClone(EntityType<AnimatedClone> type, Level level) {
        super(type, level);
    }

    AnimatedClone(LivingEntity user) {
        super(TYPE.get(), user);
    }
}
