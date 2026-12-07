package com.aexm.colonynations.clergy;

import com.aexm.colonynations.religion.Temples;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;
import com.aexm.colonynations.ui.TempleInfoModuleView;

/**
 * The temple's module producers. A {@link BuildingEntry.ModuleProducer} takes a runtime id from a counter when it is
 * constructed, and the client sends that id back (hire and fire), so it must be built at the same point on both sides:
 * this class loads when the temple's building entry is created in the registry event, as Colony Freight's
 * {@code DepotModules} does, never in a static initializer that runs earlier.
 */
public final class ClergyModules
{
    /** Clergy workers: primary skill Mana, secondary Knowledge (design 4.1), not in rain, per level {@link Temples#workers}. */
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> CLERGY_WORK =
        new BuildingEntry.ModuleProducer<>(ClergyBuildings.WORK_MODULE,
            () -> new WorkerBuildingModule(ClergyBuildings.CLERGY.get(), Skill.Mana, Skill.Knowledge, false, b -> Temples.workers(b.getBuildingLevel())),
            () -> WorkerBuildingModuleView::new);

    /** Phase 5b part 2 (design 25): the temple's own tab (workers, congregation, missions, upgrade path). After CLERGY_WORK, on both sides. */
    public static final BuildingEntry.ModuleProducer<TempleInfoModule, TempleInfoModuleView> TEMPLE_INFO =
        new BuildingEntry.ModuleProducer<>(ClergyBuildings.INFO_MODULE, TempleInfoModule::new, () -> TempleInfoModuleView::new);

    private ClergyModules()
    {
    }
}
