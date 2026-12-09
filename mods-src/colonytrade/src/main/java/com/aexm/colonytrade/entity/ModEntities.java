package com.aexm.colonytrade.entity;

import com.aexm.colonytrade.ColonyTrade;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities
{
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ColonyTrade.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<CaravanTrader>> CARAVAN_TRADER = ENTITIES.register("caravan_trader",
        () -> EntityType.Builder.<CaravanTrader>of(CaravanTrader::new, MobCategory.MISC)
            .sized(0.6F, 1.95F)
            .clientTrackingRange(10)
            .build("caravan_trader"));

    private ModEntities()
    {
    }

    public static void register(final IEventBus modBus)
    {
        ENTITIES.register(modBus);
        modBus.addListener(ModEntities::attributes);
    }

    private static void attributes(final EntityAttributeCreationEvent event)
    {
        event.put(CARAVAN_TRADER.get(), Mob.createMobAttributes()
            .add(Attributes.MOVEMENT_SPEED, 0.5)
            .add(Attributes.FOLLOW_RANGE, 128.0)
            .build());
    }
}
