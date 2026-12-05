package com.aexm.colonyminds.autonomy;

/**
 * How far citizens may act on upgrade ideas (docs B4). Player-selectable per colony.
 */
public enum AutonomyLevel
{
    /** Chat suggestions only. */
    ADVISORY,
    /** Entries in the approval list; the player approves or denies. */
    REQUEST,
    /** Allowed upgrade types are queued within the colony's budget, using an online manager as the requesting player. */
    AUTONOMOUS
}
