package com.aexm.colonynations.council;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.government.Council;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;
import com.minecolonies.core.colony.jobs.views.DefaultJobView;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The six council jobs (one per seat, spec 01 section 1.4) and their worker modules on the Town Hall.
 * <ul>
 *     <li>Jobs: registered in MineColonies' job registry ({@code minecolonies:jobs}, the registry MineColonies fills
 *         with DeferredRegister; a synced registry, so client and server must both have this mod).</li>
 *     <li>Modules: one {@link CouncilSeatModule} per seat, added to the Town Hall's building entry in common setup
 *         (same public list Colony Freight uses for the Warehouse's Dispatch tab). A seat holds one citizen once the
 *         Town Hall level opens it ({@link Council#open}); the limit depends on the building level only, so it is
 *         the same while the colony loads.</li>
 * </ul>
 * Removing the mod is safe: MineColonies skips module data whose key it does not know, and a citizen whose job type
 * no longer exists loads without a job (docs/government/ground-truth.md).
 */
public final class CouncilJobs
{
    /** MineColonies' job registry key (CommonMinecoloniesAPIImpl.JOBS = minecolonies:jobs in 1.1.1420). */
    public static final ResourceKey<Registry<JobEntry>> JOBS_KEY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("minecolonies", "jobs"));

    private static final DeferredRegister<JobEntry> JOBS = DeferredRegister.create(JOBS_KEY, ColonyNations.MOD_ID);

    /** Primary and secondary skill per seat (skill names from com.minecolonies.api.entity.citizen.Skill). */
    private static final Map<String, Skill[]> SKILLS = new LinkedHashMap<>();

    private static final Map<String, DeferredHolder<JobEntry, JobEntry>> ENTRIES = new LinkedHashMap<>();

    private static boolean attached;

    static
    {
        SKILLS.put(Council.LEADER, new Skill[] {Skill.Intelligence, Skill.Mana});
        SKILLS.put(Council.STEWARD, new Skill[] {Skill.Intelligence, Skill.Knowledge});
        SKILLS.put(Council.ENVOY, new Skill[] {Skill.Mana, Skill.Knowledge});
        SKILLS.put(Council.MARSHAL, new Skill[] {Skill.Strength, Skill.Agility});
        SKILLS.put(Council.WORKS, new Skill[] {Skill.Creativity, Skill.Intelligence});
        SKILLS.put(Council.SPIRITUAL, new Skill[] {Skill.Focus, Skill.Mana});
        for (final String seat : Council.SEATS)
        {
            final ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, jobPath(seat));
            ENTRIES.put(seat, JOBS.register(jobPath(seat), () -> new JobEntry.Builder()
                .setJobProducer(citizen -> new JobCouncillor(citizen, seat))
                .setJobViewProducer(() -> DefaultJobView::new)
                .setRegistryName(id)
                .createJobEntry()));
        }
    }

    private CouncilJobs()
    {
    }

    public static void register(final IEventBus modBus)
    {
        JOBS.register(modBus);
    }

    /** Registry path of a seat's job, e.g. "council_steward" (translation key com.colonynations.job.council_steward). */
    public static String jobPath(final String seat)
    {
        return "council_" + seat;
    }

    /** Serialization key of a seat's Town Hall module; never change it (it names the module's saved data). */
    public static String moduleKey(final String seat)
    {
        return ColonyNations.MOD_ID + "_council_" + seat;
    }

    public static JobEntry entry(final String seat)
    {
        return ENTRIES.get(seat).get();
    }

    /** The seat a job entry belongs to, or null if it is not a council job. */
    public static String seatOf(final JobEntry entry)
    {
        for (final Map.Entry<String, DeferredHolder<JobEntry, JobEntry>> e : ENTRIES.entrySet())
        {
            if (e.getValue().get() == entry)
            {
                return e.getKey();
            }
        }
        return null;
    }

    public static Skill primary(final String seat)
    {
        return SKILLS.get(seat)[0];
    }

    public static Skill secondary(final String seat)
    {
        return SKILLS.get(seat)[1];
    }

    /** Citizens a seat's module holds for this Town Hall: 1 once its level opens the seat, else 0. */
    static int seatLimit(final IBuilding townHall, final String seat)
    {
        return Council.open(seat, townHall.getBuildingLevel()) ? 1 : 0;
    }

    /**
     * Adds the six seat modules to the Town Hall. Runs once in common setup on the main thread, on both physical
     * sides, before any colony or colony view exists, so client and server agree on the module list.
     *
     * @return true when the modules are on the Town Hall.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static boolean attachToTownHall()
    {
        if (attached)
        {
            return true;
        }
        try
        {
            final List list = ModBuildings.townHall.get().getModuleProducers();
            for (final String seat : Council.SEATS)
            {
                final BuildingEntry.ModuleProducer<CouncilSeatModule, WorkerBuildingModuleView> producer = new BuildingEntry.ModuleProducer<>(
                    moduleKey(seat),
                    () -> new CouncilSeatModule(seat, entry(seat), primary(seat), secondary(seat)),
                    () -> WorkerBuildingModuleView::new);
                list.add(producer);
            }
            attached = true;
            ColonyNations.LOGGER.info("[colonynations] council seats added to the Town Hall ({} jobs)", Council.SEATS.size());
        }
        catch (final UnsupportedOperationException | IllegalStateException e)
        {
            // A future MineColonies may make the list immutable. The Government tab then shows the council as unavailable.
            ColonyNations.LOGGER.warn("[colonynations] could not add the council seats to the Town Hall; council jobs are off", e);
        }
        return attached;
    }

    public static boolean attached()
    {
        return attached;
    }
}
