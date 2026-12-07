package com.aexm.colonynations.capitalhut;

import com.minecolonies.api.entity.ai.statemachine.AITarget;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIInteract;
import org.jetbrains.annotations.NotNull;

import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.IDLE;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.START_WORKING;
import static com.minecolonies.api.util.constant.Constants.TICKS_SECOND;

/**
 * What a capital hut worker does in Phase 4 part 1: walk to the hut and keep its office once a minute, which trains the
 * job's skills through MineColonies' normal work experience and costs a little food like any other work. A job with no
 * AI logs errors (ground truth GT 1), so each job has this minimal one, modelled on the clergy's
 * ({@code clergy/EntityAIClergy}) and the councillors' {@code EntityAICouncillor}. Being employed is what the hut's
 * effects will count (staffing share, design 6.2, Phase 4 part 2).
 */
public class EntityAICapital extends AbstractEntityAIInteract<JobCapital, BuildingCapital>
{
    /** Ticks between two turns at the office. */
    public static final int OFFICE_DELAY = 60 * TICKS_SECOND;

    /** Work experience per turn (the researcher gets 2 per study turn, a councillor 2 per sitting). */
    private static final double XP_PER_TURN = 2;

    /** Our own state: the worker is at the hut and keeps its office. */
    private enum CapitalState implements IAIState
    {
        OFFICE;

        @Override
        public boolean isOkayToEat()
        {
            return true;
        }
    }

    public EntityAICapital(@NotNull final JobCapital job)
    {
        super(job);
        super.registerTargets(
            new AITarget(IDLE, START_WORKING, 1),
            new AITarget(START_WORKING, this::goToHut, TICKS_SECOND),
            new AITarget(CapitalState.OFFICE, this::office, TICKS_SECOND)
        );
        worker.setCanPickUpLoot(true);
    }

    @Override
    public Class<BuildingCapital> getExpectedBuildingClass()
    {
        return BuildingCapital.class;
    }

    private IAIState goToHut()
    {
        if (!walkToBuilding())
        {
            return getState();
        }
        return CapitalState.OFFICE;
    }

    private IAIState office()
    {
        worker.decreaseSaturationForContinuousAction();
        worker.getCitizenExperienceHandler().addExperience(XP_PER_TURN);
        setDelay(OFFICE_DELAY);
        return START_WORKING;
    }
}
