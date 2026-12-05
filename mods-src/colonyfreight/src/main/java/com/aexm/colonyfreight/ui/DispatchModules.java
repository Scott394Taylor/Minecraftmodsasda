package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.ColonyFreight;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.buildings.modules.IBuildingModule;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;

import java.util.List;

/**
 * Adds the Dispatch tab to the MineColonies Warehouse through the public {@link BuildingEntry#getModuleProducers()}
 * list (no Mixins, no reflection). Runs once in common setup on the main thread, before any colony or colony
 * view exists, on both physical sides, so client and server agree on the module list.
 */
public final class DispatchModules
{
    public static final String KEY = ColonyFreight.MOD_ID + "_dispatch";

    private static BuildingEntry.ModuleProducer<IBuildingModule, DispatchModuleView> producer;

    private DispatchModules()
    {
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void attachToWarehouse()
    {
        if (producer != null)
        {
            return;
        }
        producer = new BuildingEntry.ModuleProducer<>(KEY, null, () -> DispatchModuleView::new);
        try
        {
            final List list = ModBuildings.wareHouse.get().getModuleProducers();
            if (!list.contains(producer))
            {
                list.add(producer);
            }
            ColonyFreight.LOGGER.info("Colony Freight: Dispatch tab added to the Warehouse window");
        }
        catch (final UnsupportedOperationException | IllegalStateException e)
        {
            // Risk R14: a future MineColonies may make the list immutable. Commands keep working without the tab.
            ColonyFreight.LOGGER.warn("Colony Freight: could not add the Dispatch tab to the Warehouse window; use /colonyfreight commands", e);
        }
    }
}
