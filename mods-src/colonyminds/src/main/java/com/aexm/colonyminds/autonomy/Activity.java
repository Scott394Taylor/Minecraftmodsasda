package com.aexm.colonyminds.autonomy;

/**
 * Leisure activities Colony Minds may choose while MineColonies has put a citizen in IDLE.
 * {@link #DEFER} means "let MineColonies' own wander AI decide".
 */
public enum Activity
{
    VISIT_FRIEND,
    GATHER_AT_LEISURE,
    STUDY,
    REST_AT_HOME,
    STROLL_SAFE,
    DEFER
}
