package com.aexm.colonynations.clergy;

import com.minecolonies.api.entity.ai.statemachine.AITarget;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIInteract;
import org.jetbrains.annotations.NotNull;

import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.IDLE;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.START_WORKING;
import static com.minecolonies.api.util.constant.Constants.TICKS_SECOND;

/**
 * What a clergy worker does at work in Phase 2a: walk to the temple and keep it (prepare the next service) once a minute,
 * which trains Mana and Knowledge through MineColonies' normal work experience and costs a little food like any other
 * work. Being employed is what counts for devotion (the religion day counts the temple's assigned clergy, design 3.2).
 * Services on observance and festival days, and teaching on other days, come with the customs in Phase 2b
 * (docs/religion/roadmap.md). Modelled on MineColonies' researcher AI ({@code EntityAIWorkResearcher}), like the
 * councillors' {@code EntityAICouncillor}.
 */
public class EntityAIClergy extends AbstractEntityAIInteract<JobClergy, BuildingTemple>
{
    /** Ticks between two turns of keeping the temple. */
    public static final int PREPARE_DELAY = 60 * TICKS_SECOND;

    /** Work experience per turn (the researcher gets 2 per study turn, a councillor 2 per sitting). */
    private static final double XP_PER_TURN = 2;

    /** Our own state: the worker is at the temple and keeps it. */
    private enum ClergyState implements IAIState
    {
        PREPARE;

        @Override
        public boolean isOkayToEat()
        {
            return true;
        }
    }

    public EntityAIClergy(@NotNull final JobClergy job)
    {
        super(job);
        super.registerTargets(
            new AITarget(IDLE, START_WORKING, 1),
            new AITarget(START_WORKING, this::goToTemple, TICKS_SECOND),
            new AITarget(ClergyState.PREPARE, this::prepare, TICKS_SECOND)
        );
        worker.setCanPickUpLoot(true);
    }

    @Override
    public Class<BuildingTemple> getExpectedBuildingClass()
    {
        return BuildingTemple.class;
    }

    private IAIState goToTemple()
    {
        if (!walkToBuilding())
        {
            return getState();
        }
        return ClergyState.PREPARE;
    }

    private IAIState prepare()
    {
        worker.decreaseSaturationForContinuousAction();
        worker.getCitizenExperienceHandler().addExperience(XP_PER_TURN);
        setDelay(PREPARE_DELAY);
        return START_WORKING;
    }
}
