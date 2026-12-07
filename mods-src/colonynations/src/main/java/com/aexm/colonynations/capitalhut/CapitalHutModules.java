package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.moduleviews.LivingBuildingModuleView;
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
    // Housing (Phase 4 part 4, design 15.10): built after the six worker modules so their runtime ids stay as they were.
    public static final BuildingEntry.ModuleProducer<CapitalLivingModule, LivingBuildingModuleView> PALACE_LIVING = living0(CapitalHuts.PALACE);
    public static final BuildingEntry.ModuleProducer<CapitalLivingModule, LivingBuildingModuleView> ENVOY_HALL_LIVING = living0(CapitalHuts.ENVOY_HALL);
    /**
     * Phase 5 part 3 (design 9.2, 15.15): the Core Buildings tab on the Palace and on every core hut. Built after the
     * housing modules so every earlier runtime id stays as it was; key {@code colonynations_core_info} (it saves nothing).
     */
    public static final BuildingEntry.ModuleProducer<CoreInfoModule, com.aexm.colonynations.ui.CoreInfoModuleView> CORE_INFO =
        new BuildingEntry.ModuleProducer<>(ColonyNations.MOD_ID + "_core_info", CoreInfoModule::new, () -> com.aexm.colonynations.ui.CoreInfoModuleView::new);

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

    /** Serialization key of a housing hut's living module ({@code colonynations_<hut>_living}); never change it. */
    public static String livingKey(final String hut)
    {
        return ColonyNations.MOD_ID + "_" + hut + "_living";
    }

    /** The living module producer of a housing hut ({@link CapitalHuts#houses}), else null. */
    public static BuildingEntry.ModuleProducer<CapitalLivingModule, LivingBuildingModuleView> living(final String hut)
    {
        return switch (hut)
        {
            case CapitalHuts.PALACE -> PALACE_LIVING;
            case CapitalHuts.ENVOY_HALL -> ENVOY_HALL_LIVING;
            default -> null;
        };
    }

    /** MineColonies' own living module view (as the Tavern's living module, {@code BuildingModules.TAVERN_LIVING}). */
    private static BuildingEntry.ModuleProducer<CapitalLivingModule, LivingBuildingModuleView> living0(final String hut)
    {
        return new BuildingEntry.ModuleProducer<>(livingKey(hut), () -> new CapitalLivingModule(hut), () -> LivingBuildingModuleView::new);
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
