package com.aexm.colonynations.clergy;

import java.util.Set;

/**
 * Which real colonies' clergy are the Military Order's priest-brothers (design 4.2, F60), published by the daily religion
 * run so the job's model lookup needs no access to the world state.
 */
public final class ClergyLook
{
    private static volatile Set<Integer> brothers = Set.of();

    private ClergyLook()
    {
    }

    public static boolean priestBrothers(final int colonyId)
    {
        return brothers.contains(colonyId);
    }

    public static void publish(final Set<Integer> colonies)
    {
        brothers = colonies == null ? Set.of() : Set.copyOf(colonies);
    }

    public static void reset()
    {
        brothers = Set.of();
    }
}
