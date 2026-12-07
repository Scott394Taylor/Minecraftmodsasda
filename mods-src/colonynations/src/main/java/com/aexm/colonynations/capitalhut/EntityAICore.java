package com.aexm.colonynations.capitalhut;

import com.minecolonies.api.entity.ai.statemachine.AITarget;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIInteract;
import org.jetbrains.annotations.NotNull;

import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.IDLE;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.START_WORKING;
import static com.minecolonies.api.util.constant.Constants.TICKS_SECOND;

/**
 * What a core building's worker does in Phase 5 part 2: walk to the hut and keep its office once a minute, as the capital
 * huts' workers do ({@link EntityAICapital}); a job with no AI logs errors (ground truth GT 1). Being employed is what the
 * building's strength counts (s = assigned / W(L), design 7.3). Work in the world (goods made, fields kept) is not built:
 * effects on a real colony's MineColonies internals stay {@code UNVERIFIED} (design 7.3, R-C17).
 */
public class EntityAICore extends AbstractEntityAIInteract<JobCore, BuildingCore>
{
    /** Ticks between two turns at the office. */
    public static final int OFFICE_DELAY = 60 * TICKS_SECOND;

    /** Work experience per turn (the researcher gets 2 per study turn, a councillor 2 per sitting). */
    private static final double XP_PER_TURN = 2;

    /** Our own state: the worker is at the hut and keeps its office. */
    private enum CoreState implements IAIState
    {
        OFFICE;

        @Override
        public boolean isOkayToEat()
        {
            return true;
        }
    }

    public EntityAICore(@NotNull final JobCore job)
    {
        super(job);
        super.registerTargets(
            new AITarget(IDLE, START_WORKING, 1),
            new AITarget(START_WORKING, this::goToHut, TICKS_SECOND),
            new AITarget(CoreState.OFFICE, this::office, TICKS_SECOND)
        );
        worker.setCanPickUpLoot(true);
    }

    @Override
    public Class<BuildingCore> getExpectedBuildingClass()
    {
        return BuildingCore.class;
    }

    private IAIState goToHut()
    {
        if (!walkToBuilding())
        {
            return getState();
        }
        return CoreState.OFFICE;
    }

    private IAIState office()
    {
        worker.decreaseSaturationForContinuousAction();
        worker.getCitizenExperienceHandler().addExperience(XP_PER_TURN);
        setDelay(OFFICE_DELAY);
        return START_WORKING;
    }
}
