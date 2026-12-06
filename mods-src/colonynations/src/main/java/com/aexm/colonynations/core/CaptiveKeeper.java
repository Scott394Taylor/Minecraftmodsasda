package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.aexm.colonynations.war.CaptiveMark;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.colony.managers.interfaces.ICitizenManager;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.entity.citizen.citizenhandlers.ICitizenSkillHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Government Phase 7 part 3 (docs/government/design.md section 25): captives as real MineColonies citizens. Every
 * {@link CaptiveCitizens#CHECK_TICKS} ticks, for each loaded colony that holds captive citizens or should, it applies
 * {@link CaptiveCitizens#plan} (citizens arrive, leave, marks are dropped) and keeps each captive's status:
 * <ul>
 *   <li>no partner (MineColonies' {@code ICitizenData#setPartner(0)}, as its own quest rewards do to part a couple);</li>
 *   <li>no guard job and no job the government's model does not document: the citizen is taken off it
 *       ({@code IAssignsCitizen#removeCitizen}); a jobless captive is given a documented job where a building of that job
 *       has room ({@code IAssignsJob#assignCitizen});</li>
 *   <li>skills held at half the colony's free adults' average ({@code ICitizenSkillHandler#incrementLevel}, negative).</li>
 * </ul>
 * MineColonies hires jobless adults by itself ({@code WorkerBuildingModule#onColonyTick} with
 * {@code getJoblessCitizen}, every 500 ticks), so a captive may hold a job it may not have for up to one check before it
 * is taken off again (R-G28). Children are never marked: new captive citizens are adults (MineColonies' new civilians
 * start as adults, {@code CitizenData.isChild = false}), and a child's mark is dropped.
 */
public final class CaptiveKeeper
{
    /** GameTest hook: when 0 or more, the number of captive citizens every colony takes, instead of its beds' share. */
    public static volatile int wantedOverride = -1;

    record Result(int arrived, int left, int gone, int fired, int hired, int parted, int capped)
    {
        int total()
        {
            return arrived + left + gone + fired + hired + parted + capped;
        }
    }

    private CaptiveKeeper()
    {
    }

    static void tick(final NationsService service, final Set<String> awake, final long ticks)
    {
        if (ticks % CaptiveCitizens.CHECK_TICKS != 0)
        {
            return;
        }
        final WorldState state = service.state();
        if (CaptiveCitizens.dropOrphans(state) > 0)
        {
            service.markDirty();
        }
        // Colonies that hold captive citizens, and every faction's site while it holds captives.
        final Set<String> towns = new LinkedHashSet<>();
        for (final CaptiveMark m : state.captiveCitizens)
        {
            towns.add(m.settlement);
        }
        if (NationsConfig.government())
        {
            for (final Nation n : state.nations.values())
            {
                final Settlement site = CaptiveCitizens.site(state, n);
                if (site != null && com.aexm.colonynations.war.Captives.held(state, n.id) > 0)
                {
                    towns.add(site.id);
                }
            }
        }
        for (final String id : towns)
        {
            final Settlement s = state.settlement(id);
            if (s != null && (s.playerOwned || awake.contains(s.id)))
            {
                runSafely(service, s);
            }
        }
    }

    /** One check of one settlement's colony (also called by the GameTest). */
    public static void runSafely(final NationsService service, final Settlement s)
    {
        if (s.state != SettlementState.REAL)
        {
            return;
        }
        final IColony colony = RealColonies.colony(s);
        if (colony == null || !colony.isActive())
        {
            return;
        }
        try
        {
            final Result r = run(service, s, colony);
            if (r.total() > 0)
            {
                service.markDirty();
                ColonyNations.LOGGER.debug("[colonynations] captives in {}: {} arrived, {} left, {} gone, {} taken off a job, {} put to work, {} parted, "
                    + "{} skill(s) held", s.name, r.arrived(), r.left(), r.gone(), r.fired(), r.hired(), r.parted(), r.capped());
            }
        }
        catch (final RuntimeException e)
        {
            ColonyNations.LOGGER.warn("[colonynations] captives in {} failed: {}", s.name, e.toString());
        }
    }

    static Result run(final NationsService service, final Settlement s, final IColony colony)
    {
        final WorldState state = service.state();
        final ICitizenManager citizens = colony.getCitizenManager();
        final Map<Integer, CaptiveCitizens.Citizen> seen = new HashMap<>();
        for (final ICitizenData c : citizens.getCitizens())
        {
            seen.put(c.getId(), new CaptiveCitizens.Citizen(c.getId(), c.getUUID().toString(), c.isChild()));
        }
        final int captivesNow = CaptiveCitizens.count(state, s.id);
        final int free = citizens.getCurrentCitizenCount() - captivesNow;
        final int wanted = wantedOverride >= 0 && CaptiveCitizens.wanted(state, s, Integer.MAX_VALUE / 2, 0) > 0
            ? Math.min(wantedOverride, com.aexm.colonynations.war.Captives.held(state, s.nation))
            : CaptiveCitizens.wanted(state, s, citizens.getMaxCitizens(), free);
        final CaptiveCitizens.Plan plan = CaptiveCitizens.plan(state, s, seen, wanted, Math.max(1, NationsConfig.NEW_CITIZENS_PER_RUN.get()));

        int gone = 0;
        for (final CaptiveMark m : plan.gone())
        {
            CaptiveCitizens.lost(state, m);
            gone++;
        }
        for (final CaptiveMark m : plan.drop())
        {
            CaptiveCitizens.unmark(state, m);
        }
        int left = 0;
        for (final CaptiveMark m : plan.leave())
        {
            final ICitizenData c = citizens.getCivilian(m.citizen);
            CaptiveCitizens.unmark(state, m);
            if (c != null)
            {
                takeOffJob(c);
                c.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                citizens.removeCivilian(c);
                left++;
            }
        }
        int arrived = 0;
        if (!plan.arrive().isEmpty() && colony.getServerBuildingManager().hasTownHall())
        {
            final BlockPos hall = colony.getServerBuildingManager().getTownHall().getPosition();
            for (final String home : plan.arrive())
            {
                final ICitizenData added = citizens.spawnOrCreateCivilian((ICitizenData) null, colony.getWorld(), new ArrayList<>(List.of(hall)), true);
                if (added == null)
                {
                    break;
                }
                if (added.isChild())
                {
                    // Never happens with MineColonies 1.1.1420 (new civilians are adults); a child is never made captive.
                    continue;
                }
                CaptiveCitizens.add(state, s, added.getId(), added.getUUID().toString(), s.nation, home, state.day);
                arrived++;
            }
        }

        // Status of every captive citizen in the colony.
        final Nation holder = state.nation(s.nation);
        final List<String> jobs = holder == null ? List.of() : CaptiveCitizens.jobs(service.content(), holder);
        final Map<Skill, Double> freeAverage = freeAverages(state, citizens);
        int fired = 0;
        int hired = 0;
        int parted = 0;
        int capped = 0;
        for (final CaptiveMark m : CaptiveCitizens.in(state, s.id))
        {
            final ICitizenData c = citizens.getCivilian(m.citizen);
            if (c == null || !m.uuid.equals(c.getUUID().toString()))
            {
                continue;
            }
            final ICitizenData partner = c.getPartner();
            if (partner != null)
            {
                if (partner.getPartner() == c)
                {
                    partner.setPartner(0);
                    partner.markDirty(0);
                }
                c.setPartner(0);
                c.markDirty(0);
                parted++;
            }
            final IJob<?> job = c.getJob();
            if (job != null && !CaptiveCitizens.jobAllowed(jobs, job.getJobRegistryEntry().getKey().getPath(), job.isGuard()))
            {
                takeOffJob(c);
                fired++;
            }
            if (c.getJob() == null && !jobs.isEmpty() && hire(colony, c, jobs))
            {
                hired++;
            }
            if (capSkills(c.getCitizenSkillHandler(), freeAverage))
            {
                c.markDirty(40);
                capped++;
            }
        }
        return new Result(arrived, left, gone, fired, hired, parted, capped);
    }

    /** Takes the citizen off whatever job module holds it (its home is kept). */
    private static void takeOffJob(final ICitizenData c)
    {
        final IJob<?> job = c.getJob();
        if (job != null && job.getWorkModule() instanceof IAssignsJob module)
        {
            module.removeCitizen(c);
        }
        final IBuilding work = c.getWorkBuilding();
        if (work != null)
        {
            for (final IAssignsJob module : work.getModules(IAssignsJob.class))
            {
                if (module.hasAssignedCitizen(c))
                {
                    module.removeCitizen(c);
                }
            }
        }
    }

    /** Puts a jobless captive into the first built building of a documented job that has room. */
    private static boolean hire(final IColony colony, final ICitizenData c, final List<String> jobs)
    {
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingLevel() <= 0)
            {
                continue;
            }
            for (final IAssignsJob module : b.getModules(IAssignsJob.class))
            {
                if (module.getJobEntry() != null && jobs.contains(module.getJobEntry().getKey().getPath()) && !module.isFull() && module.assignCitizen(c))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** Average level of each skill among the colony's free adults (captives and children left out); empty when none. */
    private static Map<Skill, Double> freeAverages(final WorldState state, final ICitizenManager citizens)
    {
        final Map<Skill, Double> sum = new EnumMap<>(Skill.class);
        int n = 0;
        for (final ICitizenData c : citizens.getCitizens())
        {
            if (c.isChild() || CaptiveCitizens.isCaptive(state, c.getUUID().toString()))
            {
                continue;
            }
            n++;
            for (final Skill k : Skill.values())
            {
                sum.merge(k, (double) c.getCitizenSkillHandler().getLevel(k), Double::sum);
            }
        }
        if (n > 0)
        {
            final int count = n;
            sum.replaceAll((k, v) -> v / count);
        }
        return sum;
    }

    /** Lowers each skill to {@link CaptiveCitizens#skillCap} of the free adults' average; true if anything changed. */
    private static boolean capSkills(final ICitizenSkillHandler skills, final Map<Skill, Double> freeAverage)
    {
        boolean changed = false;
        for (final Map.Entry<Skill, Double> e : freeAverage.entrySet())
        {
            final int cap = CaptiveCitizens.skillCap(e.getValue());
            final int level = skills.getLevel(e.getKey());
            if (level > cap)
            {
                skills.incrementLevel(e.getKey(), cap - level);
                changed = true;
            }
        }
        return changed;
    }
}
