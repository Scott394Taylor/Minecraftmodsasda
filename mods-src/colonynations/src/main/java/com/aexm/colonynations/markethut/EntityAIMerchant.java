package com.aexm.colonynations.markethut;

import com.minecolonies.api.entity.ai.statemachine.AITarget;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIInteract;
import org.jetbrains.annotations.NotNull;

import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.IDLE;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.START_WORKING;
import static com.minecolonies.api.util.constant.Constants.TICKS_SECOND;

/**
 * What the Merchant does at work in Phase 2b: walk to the Market and tend the stalls once a minute, which trains
 * Intelligence and Adaptability through MineColonies' normal work experience and costs a little food like any other
 * work. Pricing is the economy's dawn step (design 9.1); stocking the stalls from a request list and serving citizens
 * come with citizen trade in Phase 3. Modelled on the clergy's {@code EntityAIClergy}.
 */
public class EntityAIMerchant extends AbstractEntityAIInteract<JobMerchant, BuildingMarket>
{
    /** Ticks between two turns of tending the stalls. */
    public static final int TEND_DELAY = 60 * TICKS_SECOND;

    /** Work experience per turn (as the clergy). */
    private static final double XP_PER_TURN = 2;

    /** Our own state: the worker is at the Market and tends it. */
    private enum MerchantState implements IAIState
    {
        TEND;

        @Override
        public boolean isOkayToEat()
        {
            return true;
        }
    }

    public EntityAIMerchant(@NotNull final JobMerchant job)
    {
        super(job);
        super.registerTargets(
            new AITarget(IDLE, START_WORKING, 1),
            new AITarget(START_WORKING, this::goToMarket, TICKS_SECOND),
            new AITarget(MerchantState.TEND, this::tend, TICKS_SECOND)
        );
        worker.setCanPickUpLoot(true);
    }

    @Override
    public Class<BuildingMarket> getExpectedBuildingClass()
    {
        return BuildingMarket.class;
    }

    private IAIState goToMarket()
    {
        if (!walkToBuilding())
        {
            return getState();
        }
        return MerchantState.TEND;
    }

    private IAIState tend()
    {
        worker.decreaseSaturationForContinuousAction();
        worker.getCitizenExperienceHandler().addExperience(XP_PER_TURN);
        setDelay(TEND_DELAY);
        return START_WORKING;
    }
}
