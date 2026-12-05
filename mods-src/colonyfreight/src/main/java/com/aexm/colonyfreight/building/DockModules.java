package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.ColonyFreight;
import com.aexm.colonyfreight.ui.DockModuleView;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;

/** Module producer for the Freight Dock tab (server {@link DockModule}, client {@link DockModuleView}). */
public final class DockModules
{
    public static final BuildingEntry.ModuleProducer<DockModule, DockModuleView> DOCK =
        new BuildingEntry.ModuleProducer<>(ColonyFreight.MOD_ID + "_dock", DockModule::new, () -> DockModuleView::new);

    private DockModules()
    {
    }
}
