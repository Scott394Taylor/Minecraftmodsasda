package com.aexm.colonynations.council;

import com.minecolonies.api.entity.ai.statemachine.AITarget;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIInteract;
import org.jetbrains.annotations.NotNull;

import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.IDLE;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.START_WORKING;
import static com.minecolonies.api.util.constant.Constants.TICKS_SECOND;

/**
 * What a councillor does at work in Phase 1: walk to the Town Hall and hold a sitting once a minute, which trains the
 * seat's skills (through MineColonies' normal work experience, which goes to the job module's primary and secondary
 * skill) and costs a little food like any other work. The ministries start acting in Phase 3 (docs/government/roadmap.md).
 * Modelled on MineColonies' researcher AI (EntityAIWorkResearcher): same three states.
 */
public class EntityAICouncillor extends AbstractEntityAIInteract<JobCouncillor, BuildingTownHall>
{
    /** Ticks between sittings. */
    public static final int SITTING_DELAY = 60 * TICKS_SECOND;

    /** Work experience per sitting (the researcher gets 2 per study turn). */
    private static final double XP_PER_SITTING = 2;

    /** Our own state: the worker is at the Town Hall and holds a sitting. */
    private enum CouncilState implements IAIState
    {
        SITTING;

        @Override
        public boolean isOkayToEat()
        {
            return true;
        }
    }

    public EntityAICouncillor(@NotNull final JobCouncillor job)
    {
        super(job);
        super.registerTargets(
            new AITarget(IDLE, START_WORKING, 1),
            new AITarget(START_WORKING, this::goToTownHall, TICKS_SECOND),
            new AITarget(CouncilState.SITTING, this::sit, TICKS_SECOND)
        );
        worker.setCanPickUpLoot(true);
    }

    @Override
    public Class<BuildingTownHall> getExpectedBuildingClass()
    {
        return BuildingTownHall.class;
    }

    private IAIState goToTownHall()
    {
        if (!walkToBuilding())
        {
            return getState();
        }
        return CouncilState.SITTING;
    }

    private IAIState sit()
    {
        worker.decreaseSaturationForContinuousAction();
        worker.getCitizenExperienceHandler().addExperience(XP_PER_SITTING);
        setDelay(SITTING_DELAY);
        return START_WORKING;
    }
}
