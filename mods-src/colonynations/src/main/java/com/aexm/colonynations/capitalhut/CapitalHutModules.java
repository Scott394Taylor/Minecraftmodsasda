package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;

/**
 * The capital huts' worker modules, one per hut. A {@link BuildingEntry.ModuleProducer} takes a runtime id from a counter
 * when it is constructed and the client sends that id back (hire and fire), so all six are built at one point on both
 * sides: this class loads when the first capital hut's building entry is created in the registry event, as
 * {@code clergy/ClergyModules} does for the temple. Serialization keys {@code colonynations_<job>_work} name the
 * modules' saved data; never change them.
 */
public final class CapitalHutModules
{
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> PALACE_WORK = work0(CapitalHuts.PALACE);
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> ENVOY_HALL_WORK = work0(CapitalHuts.ENVOY_HALL);
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> TREASURY_WORK = work0(CapitalHuts.TREASURY);
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> EXCHANGE_WORK = work0(CapitalHuts.EXCHANGE);
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> LUXURY_WORKSHOP_WORK = work0(CapitalHuts.LUXURY_WORKSHOP);
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> FEAST_HALL_WORK = work0(CapitalHuts.FEAST_HALL);

    private CapitalHutModules()
    {
    }

    /** Serialization key of a hut's worker module. */
    public static String key(final String hut)
    {
        return ColonyNations.MOD_ID + "_" + CapitalHuts.job(hut) + "_work";
    }

    /** The worker module producer of {@code hut}. */
    public static BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> work(final String hut)
    {
        return switch (hut)
        {
            case CapitalHuts.PALACE -> PALACE_WORK;
            case CapitalHuts.ENVOY_HALL -> ENVOY_HALL_WORK;
            case CapitalHuts.TREASURY -> TREASURY_WORK;
            case CapitalHuts.EXCHANGE -> EXCHANGE_WORK;
            case CapitalHuts.LUXURY_WORKSHOP -> LUXURY_WORKSHOP_WORK;
            case CapitalHuts.FEAST_HALL -> FEAST_HALL_WORK;
            default -> throw new IllegalArgumentException("unknown capital hut " + hut);
        };
    }

    /** Workers per level from {@link CapitalHuts#workers}; skills from {@link CapitalHuts#skills}; may work in the rain (indoor work). */
    private static BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> work0(final String hut)
    {
        final Skill primary = Skill.valueOf(CapitalHuts.skills(hut).get(0));
        final Skill secondary = Skill.valueOf(CapitalHuts.skills(hut).get(1));
        return new BuildingEntry.ModuleProducer<>(key(hut),
            () -> new WorkerBuildingModule(CapitalHutBuildings.job(hut), primary, secondary, true, b -> CapitalHuts.workers(hut, b.getBuildingLevel())),
            () -> WorkerBuildingModuleView::new);
    }
}
