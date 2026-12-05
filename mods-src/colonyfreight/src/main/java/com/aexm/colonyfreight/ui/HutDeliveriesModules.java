package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.ColonyFreight;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.buildings.modules.IBuildingModule;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;

import java.util.List;

/**
 * Phase 6: adds a view-only "Deliveries" tab to every MineColonies building type except the Warehouse (which has
 * the Dispatch tab), the same way {@link DispatchModules} adds the Dispatch tab and the way MineColonies shares one
 * module producer between many building types. Runs once in common setup on both sides; nothing is saved in any
 * building, so removing Colony Freight leaves the huts untouched.
 */
public final class HutDeliveriesModules
{
    public static final String KEY = ColonyFreight.MOD_ID + "_deliveries";

    private static BuildingEntry.ModuleProducer<IBuildingModule, HutDeliveriesModuleView> producer;

    private HutDeliveriesModules()
    {
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void attachToAll()
    {
        if (producer != null)
        {
            return;
        }
        producer = new BuildingEntry.ModuleProducer<>(KEY, null, () -> HutDeliveriesModuleView::new);
        final BuildingEntry warehouse = ModBuildings.wareHouse.get();
        int added = 0;
        for (final BuildingEntry entry : IMinecoloniesAPI.getInstance().getBuildingRegistry())
        {
            if (entry == warehouse)
            {
                continue;
            }
            try
            {
                final List list = entry.getModuleProducers();
                if (!list.contains(producer))
                {
                    list.add(producer);
                    added++;
                }
            }
            catch (final UnsupportedOperationException | IllegalStateException e)
            {
                ColonyFreight.LOGGER.warn("Colony Freight: could not add the Deliveries tab to {}", entry.getRegistryName(), e);
            }
        }
        ColonyFreight.LOGGER.info("Colony Freight: Deliveries tab added to {} building types", added);
    }
}
