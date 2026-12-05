package com.aexm.colonyfreight.integration;

/**
 * Companion interface for Colony Relations. Phase 2/5: pairing bonus for crews of friends or spouses
 * (positive), refusal for rivals (negative infinity). Default: neutral.
 */
@FunctionalInterface
public interface CrewAffinityProvider
{
    /** Multiplier-style bonus in [-1, 1] for pairing two couriers; {@code Double.NEGATIVE_INFINITY} = never pair. */
    double pairing(int citizenA, int citizenB);

    CrewAffinityProvider NEUTRAL = (a, b) -> 0.0;
}
