package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CoreHuts;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The core buildings' worker modules, one per job (design 7.3; the Great Temple uses the Religion module's
 * {@code ClergyModules.CLERGY_WORK}). A {@link BuildingEntry.ModuleProducer} takes a runtime id from a counter when it is
 * constructed, and the client sends that id back (hire and fire), so every producer is built at one point and in one
 * order on both sides: this class loads when the first core building entry is created in the registry event, as
 * {@link CapitalHutModules} does, and walks {@link CoreHuts#ownJobs()} in table order. Serialization keys
 * {@code colonynations_core_<job>_work} name the modules' saved data; never change them.
 */
public final class CoreHutModules
{
    /** Per "type|job", in {@link CoreHuts#ownJobs()} order. */
    private static final Map<String, BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView>> WORK;

    static
    {
        final Map<String, BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView>> m = new LinkedHashMap<>();
        for (final String[] tj : CoreHuts.ownJobs())
        {
            m.put(tj[0] + "|" + tj[1], work0(tj[0], tj[1]));
        }
        WORK = Collections.unmodifiableMap(m);
    }

    private CoreHutModules()
    {
    }

    /** Serialization key of a core job's worker module. */
    public static String key(final String job)
    {
        return ColonyNations.MOD_ID + "_" + CoreHuts.jobId(job) + "_work";
    }

    /** The worker module producers of a core building (not the Great Temple), in its job order. */
    public static List<BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView>> work(final String core)
    {
        return CoreHuts.JOBS.get(core).stream().map(job -> WORK.get(core + "|" + job)).toList();
    }

    /** Slots from {@link CoreHuts#workers} (W(L) shared among the jobs); skills from {@link CoreHuts#skills}; indoor work. */
    private static BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> work0(final String core, final String job)
    {
        final List<String> skills = CoreHuts.skills(job);
        final int index = CoreHuts.JOBS.get(core).indexOf(job);
        return new BuildingEntry.ModuleProducer<>(key(job),
            () -> new WorkerBuildingModule(CoreHutBuildings.job(core, job), Skill.valueOf(skills.get(0)), Skill.valueOf(skills.get(1)), true,
                b -> CoreHuts.workers(core, index, b.getBuildingLevel())),
            () -> WorkerBuildingModuleView::new);
    }
}
