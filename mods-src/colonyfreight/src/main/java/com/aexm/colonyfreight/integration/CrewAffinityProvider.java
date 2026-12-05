package com.aexm.colonyfreight.integration;

/**
 * Crew affinity between two couriers (citizen ids of one colony), used by the assignment score's pairing term
 * (docs/03 section 4). Phase 5 sources, first match wins: a companion mod's provider sent over IMC
 * ({@link Companions#METHOD_CREW_AFFINITY}, e.g. Colony Relations), otherwise MineColonies' own partner link
 * (spouses get {@code nativePartnerAffinity}). Default: neutral.
 * <p>
 * Pure Java on purpose (no Minecraft imports) so the scorer stays unit-testable.
 */
@FunctionalInterface
public interface CrewAffinityProvider
{
    /**
     * Affinity in [-1, 1] for pairing two couriers on the same destination (friends and spouses positive);
     * {@code Double.NEGATIVE_INFINITY} = never pair (rivals). NaN = unknown, ignored.
     */
    double pairing(int citizenA, int citizenB);

    CrewAffinityProvider NEUTRAL = (a, b) -> 0.0;
}
