package com.aexm.colonynations.markethut;

import com.aexm.colonynations.economy.market.MarketHut;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;

/**
 * The Market's module producers. Built when the Market's building entry is created in the registry event, never in an
 * earlier static initializer, for the reason given in {@code clergy/ClergyModules}.
 */
public final class MarketModules
{
    /** The Merchant: primary skill Intelligence, secondary Adaptability (game choice), not in rain, one per Market. */
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> MERCHANT_WORK =
        new BuildingEntry.ModuleProducer<>(MarketBuildings.WORK_MODULE,
            () -> new WorkerBuildingModule(MarketBuildings.MERCHANT.get(), Skill.Intelligence, Skill.Adaptability, false,
                b -> MarketHut.workers(b.getBuildingLevel())),
            () -> WorkerBuildingModuleView::new);

    private MarketModules()
    {
    }
}
