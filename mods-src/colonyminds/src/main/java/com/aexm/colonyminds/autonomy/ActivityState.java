package com.aexm.colonyminds.autonomy;

import com.minecolonies.api.entity.ai.statemachine.states.IState;

/**
 * Colony Minds' own states on the citizen AI, the same pattern MineColonies uses for
 * {@code EntityAICitizenWander.WanderState}. Leisure states only start from IDLE; emergency states can start
 * from any state and always end by returning {@code CitizenAIState.IDLE}.
 */
public enum ActivityState implements IState
{
    // leisure (workstream B)
    CM_VISIT_FRIEND,
    CM_GATHER_AT_LEISURE,
    CM_STUDY,
    CM_REST_AT_HOME,
    CM_STROLL_SAFE,
    // emergencies (workstream A3)
    CM_ESCAPE_FIRE,
    CM_SURFACE,
    CM_RETREAT,
    CM_SHELTER;

    public static ActivityState of(final Activity activity)
    {
        return switch (activity)
        {
            case VISIT_FRIEND -> CM_VISIT_FRIEND;
            case GATHER_AT_LEISURE -> CM_GATHER_AT_LEISURE;
            case STUDY -> CM_STUDY;
            case REST_AT_HOME -> CM_REST_AT_HOME;
            case STROLL_SAFE -> CM_STROLL_SAFE;
            case DEFER -> null;
        };
    }
}
