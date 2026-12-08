package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.capital.LeaderCitizen;
import com.aexm.colonynations.capitalhut.CapitalHutBuildings;
import com.aexm.colonynations.council.CouncilSeatModule;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.CaptiveCitizens;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.core.colony.buildings.modules.LivingBuildingModule;

import java.util.ArrayList;
import java.util.List;

/**
 * The AI faction leader as a citizen of its capital (docs/capitals/design.md 15.26; pure rules in {@link LeaderCitizen}).
 * Every {@value #EVERY} ticks, for each standing AI faction whose capital is a loaded real colony:
 * <ol>
 *   <li>a leader moved away (the capital changed) gets its own name back and leaves the leader seat;</li>
 *   <li>the leader citizen is kept, or chosen ({@link LeaderCitizen#choose}); its name before is remembered;</li>
 *   <li>it carries {@code Nation.leaderName} ({@code ICivilianData#setName});</li>
 *   <li>it holds the council's leader seat ({@link CouncilSeatModule} for {@link Council#LEADER}; off its old job first, as
 *       {@code GovernmentService#appoint} needs a jobless citizen; another holder is dismissed);</li>
 *   <li>it lives in the Palace when the capital has one (off its old home's {@code LivingBuildingModule}, then
 *       {@code assignCitizen} on the Palace's; a full Palace lets one other resident go, who finds a home through
 *       MineColonies' auto-housing).</li>
 * </ol>
 * MineColonies' public API only ({@code LivingBuildingModule} {@code onAssignment}/{@code onRemoval} set and clear the
 * home building, {@code LivingBuildingModule.java:89-100} at tag v1.21.1-1.1.1420; {@code AbstractAssignedCitizenModule}
 * {@code assignCitizen} refuses a full module).
 */
public final class CapitalLeaderKeeper
{
    public static final int EVERY = 200;

    private CapitalLeaderKeeper()
    {
    }

    /** Each server tick from {@code CapitalHutKeeper.tick}. */
    static void tick(final NationsService svc)
    {
        if (svc.ticks() % EVERY == 0)
        {
            runNow(svc);
        }
    }

    /** Runs the keeper once for every AI faction (also the GameTest's hook). */
    public static void runNow(final NationsService svc)
    {
        if (!LeaderCitizen.enabled)
        {
            return; // off: names, seats and homes stay as they are
        }
        final WorldState state = svc.state();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (!n.isAi() || n.ended())
            {
                continue;
            }
            try
            {
                keep(svc, state, n);
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations] leader citizen of {} failed", n.name, e);
            }
        }
    }

    private static void keep(final NationsService svc, final WorldState state, final Nation n)
    {
        final CapitalRecord r = Capitals.record(state, n.id);
        final Settlement s = LeaderCitizen.seat(state, n);
        if (r != null && r.leaderSettlement != null && (s == null || !r.leaderSettlement.equals(s.id)))
        {
            release(state, r);
        }
        if (s == null)
        {
            return;
        }
        final IColony colony = RealColonies.colony(s);
        if (colony == null)
        {
            return;
        }
        final CapitalRecord rec = r != null ? r : Capitals.ensure(state, n, state.day);
        if (rec == null)
        {
            return;
        }
        final List<LeaderCitizen.Candidate> candidates = new ArrayList<>();
        final CouncilSeatModule seat = GovernmentService.seatModule(colony, Council.LEADER);
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            final IJob<?> job = c.getJob();
            candidates.add(new LeaderCitizen.Candidate(c.getId(), c.getUUID().toString(), c.isChild(),
                CaptiveCitizens.isCaptive(state, c.getUUID().toString()), job == null, job != null && job.isGuard(),
                seat != null && seat.hasAssignedCitizen(c)));
        }
        final String current = s.id.equals(rec.leaderSettlement) ? rec.leaderCitizen : null;
        final LeaderCitizen.Candidate pick = LeaderCitizen.choose(candidates, current);
        if (pick == null)
        {
            return; // nobody yet (the town fills with people over time)
        }
        final ICitizenData leader = colony.getCitizenManager().getCivilian(pick.id());
        if (leader == null)
        {
            return;
        }
        if (!pick.uuid().equals(current))
        {
            if (current != null)
            {
                // The old leader is gone or no longer eligible: give the name back if the citizen is still there.
                final ICitizenData old = find(colony, current);
                if (old != null && rec.leaderBornName != null)
                {
                    old.setName(rec.leaderBornName);
                }
            }
            rec.leaderSettlement = s.id;
            rec.leaderCitizen = pick.uuid();
            rec.leaderBornName = leader.getName();
            svc.markDirty();
            ColonyNations.LOGGER.info("[colonynations] {}: citizen {} ({}) of {} is the faction leader {}", n.name, leader.getId(),
                leader.getName(), s.name, n.leaderName);
        }
        if (!n.leaderName.equals(leader.getName()))
        {
            leader.setName(n.leaderName);
        }
        seat(colony, seat, leader);
        home(colony, leader);
    }

    /** The leader seat for {@code leader}: off any other job, other holders dismissed. */
    private static void seat(final IColony colony, final CouncilSeatModule seat, final ICitizenData leader)
    {
        if (seat == null || seat.getModuleMax() < 1 || seat.hasAssignedCitizen(leader))
        {
            return;
        }
        takeOffJob(leader);
        for (final ICitizenData holder : List.copyOf(seat.getAssignedCitizen()))
        {
            seat.removeCitizen(holder);
        }
        if (seat.assignCitizen(leader))
        {
            leader.setPaused(false);
            ColonyNations.LOGGER.info("[colonynations] colony {}: {} holds the leader seat", colony.getID(), leader.getName());
        }
    }

    /** The Palace as {@code leader}'s home, when the colony has a built one. */
    private static void home(final IColony colony, final ICitizenData leader)
    {
        IBuilding palace = null;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingLevel() > 0 && CapitalHuts.PALACE.equals(CapitalHutBuildings.hutOf(b.getBuildingType())))
            {
                palace = b;
                break;
            }
        }
        if (palace == null || palace == leader.getHomeBuilding())
        {
            return;
        }
        final List<LivingBuildingModule> rooms = palace.getModulesByType(LivingBuildingModule.class);
        if (rooms.isEmpty())
        {
            return;
        }
        final LivingBuildingModule room = rooms.get(0);
        if (room.getModuleMax() < 1)
        {
            return;
        }
        final IBuilding old = leader.getHomeBuilding();
        if (old != null)
        {
            for (final LivingBuildingModule m : old.getModulesByType(LivingBuildingModule.class))
            {
                if (m.hasAssignedCitizen(leader))
                {
                    m.removeCitizen(leader);
                }
            }
        }
        if (room.isFull())
        {
            for (final ICitizenData other : List.copyOf(room.getAssignedCitizen()))
            {
                if (other != leader)
                {
                    room.removeCitizen(other);
                    break;
                }
            }
        }
        if (room.assignCitizen(leader))
        {
            ColonyNations.LOGGER.info("[colonynations] colony {}: {} lives in the Palace", colony.getID(), leader.getName());
        }
    }

    /**
     * Gives the old leader its name back and takes it off the leader seat when its colony is loaded; when it is not, the
     * citizen keeps the name (D-C88: the new capital does not wait for the old one to load).
     */
    private static void release(final WorldState state, final CapitalRecord r)
    {
        final Settlement old = state.settlement(r.leaderSettlement);
        final IColony colony = old == null ? null : RealColonies.colony(old);
        if (colony != null)
        {
            final ICitizenData c = r.leaderCitizen == null ? null : find(colony, r.leaderCitizen);
            if (c != null)
            {
                if (r.leaderBornName != null)
                {
                    c.setName(r.leaderBornName);
                }
                final CouncilSeatModule seat = GovernmentService.seatModule(colony, Council.LEADER);
                if (seat != null && seat.hasAssignedCitizen(c))
                {
                    seat.removeCitizen(c);
                }
            }
        }
        r.leaderSettlement = null;
        r.leaderCitizen = null;
        r.leaderBornName = null;
    }

    private static ICitizenData find(final IColony colony, final String uuid)
    {
        for (final ICitizenData c : colony.getCitizenManager().getCitizens())
        {
            if (uuid.equals(c.getUUID().toString()))
            {
                return c;
            }
        }
        return null;
    }

    /** Takes the citizen off whatever job module holds it (as {@code CaptiveKeeper.takeOffJob}). */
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
}
