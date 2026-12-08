package com.aexm.colonyminds.autonomy;

import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.core.GameDays;
import com.aexm.colonyminds.data.CitizenMind;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.data.PendingRequest;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Daily career and upgrade decisions (docs B3, B4). Skeleton: scoring formulas are implemented for building
 * upgrades; job-change scoring needs job-group skill data and is left as a documented stub.
 * <p>
 * Nothing here changes the colony. It only adds {@link PendingRequest}s (REQUEST), chat lines (ADVISORY), or,
 * for AUTONOMOUS colonies, hands an approved request to {@link ApprovalService} which checks permission and budget.
 */
public final class CareerAndUpgradeAdvisor
{
    private static final Map<String, Long> LAST_RUN = new HashMap<>();

    private CareerAndUpgradeAdvisor()
    {
    }

    public static void maybeRunDaily(final ICitizenData citizen, final CitizenMind mind, final ColonyData data, final long now)
    {
        if (citizen.isChild())
        {
            return;
        }
        final String key = citizen.getColony().getID() + "#" + citizen.getId();
        // Once per day as defined by GameDays (a slept night starts a new day).
        final long today = ColonyMindsState.today();
        if (!GameDays.isNewDay(LAST_RUN.getOrDefault(key, Long.MIN_VALUE), today))
        {
            return;
        }
        LAST_RUN.put(key, today);
        considerUpgrade(citizen, mind, data, now);
        if (ColonyMindsConfig.CAREER_REQUESTS.get())
        {
            considerCareer(citizen, mind, data, now);
        }
    }

    /**
     * S = 0.4·ambitious + 0.3·[level below colony mean] + 0.2·[goal matches] + 0.1·(1 − happiness/10); propose at S ≥ 0.5.
     */
    static void considerUpgrade(final ICitizenData citizen, final CitizenMind mind, final ColonyData data, final long now)
    {
        final IBuilding work = citizen.getWorkBuilding();
        if (work == null || work.getBuildingLevel() >= work.getMaxBuildingLevel() || work.isPendingConstruction())
        {
            return;
        }
        double meanLevel = 0;
        int n = 0;
        for (final IBuilding b : citizen.getColony().getServerBuildingManager().getBuildings().values())
        {
            meanLevel += b.getBuildingLevel();
            n++;
        }
        meanLevel = n == 0 ? 0 : meanLevel / n;
        final double happiness = citizen.getCitizenHappinessHandler().getHappiness(citizen.getColony(), citizen);
        final double s = 0.4 * mind.traits.getOrDefault(Trait.AMBITIOUS, 0f)
            + (work.getBuildingLevel() < meanLevel ? 0.3 : 0)
            + (mind.goal == CitizenMind.Goal.LEAD_WORKPLACE ? 0.2 : 0)
            + 0.1 * (1 - happiness / 10.0);
        if (s < 0.5)
        {
            return;
        }
        for (final PendingRequest p : data.pending)
        {
            if (p.target() == work.getPosition().asLong())
            {
                return;
            }
        }
        final PendingRequest request = new PendingRequest(data.nextRequestId++, citizen.getId(), "upgrade_work", work.getPosition().asLong(),
            "colonyminds.reason.upgrade_work", List.of(work.getBuildingDisplayName()), now);
        switch (data.settings.autonomy())
        {
            case ADVISORY -> ApprovalService.advise(citizen, request);
            case REQUEST -> data.pending.add(request);
            case AUTONOMOUS -> ApprovalService.tryAutonomous(citizen, request, data);
        }
        mind.addDecision(new CitizenMind.DecisionRecord(now, "upgrade", data.settings.autonomy().name().toLowerCase(java.util.Locale.ROOT),
            "colonyminds.reason.upgrade_work", List.of(work.getBuildingDisplayName()), (float) s));
    }

    /** Job-change and volunteer scoring (docs B3). Stub: needs job-group → building and skill lookups. */
    static void considerCareer(final ICitizenData citizen, final CitizenMind mind, final ColonyData data, final long now)
    {
        // S = affinity(g) − affinity(current) + 0.3·ambitious·(skillFit(g) − skillFit(cur))/20 + goalBonus − 0.4·[days in job < 5]
        // Emits PendingRequest("job_change" | "volunteer") when S > 0.5 and a building of group g has a free worker slot.
    }
}
