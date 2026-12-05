package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.ui.DepotModuleView;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;

/** Module producers of the Depot. The key is stored in building saves, so it must not change. */
public final class DepotModules
{
    public static final BuildingEntry.ModuleProducer<DepotModule, DepotModuleView> DEPOT =
        new BuildingEntry.ModuleProducer<>(ColonyFreight.MOD_ID + "_depot", DepotModule::new, () -> DepotModuleView::new);

    private DepotModules()
    {
    }
}
