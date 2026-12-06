package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Trait;

import java.util.Collection;
import java.util.Set;

import static com.aexm.colonyrelations.api.Trait.*;

/**
 * Trait compatibility (spec section 4). Affinity between citizens drifts toward this baseline.
 */
public final class Compatibility
{
    private static final Set<Set<Trait>> HARMONIZING = Set.of(
        Set.of(WARM, GENTLE), Set.of(ROMANTIC), Set.of(LOYAL), Set.of(CHEERFUL, WARM),
        Set.of(PRACTICAL, AMBITIOUS), Set.of(ADVENTUROUS, CHEERFUL));

    private static final Set<Set<Trait>> CLASHING = Set.of(
        Set.of(PROUD, STUBBORN), Set.of(JEALOUS, CHEERFUL), Set.of(RESERVED, ADVENTUROUS), Set.of(PRACTICAL, ROMANTIC));

    private Compatibility()
    {
    }

    /** Number of harmonizing pairs between the two trait sets (used by courtship and flirt formulas too). */
    public static int harmonizingPairs(final Collection<Trait> a, final Collection<Trait> b)
    {
        int n = 0;
        for (final Trait x : a)
        {
            for (final Trait y : b)
            {
                if (HARMONIZING.contains(x == y ? Set.of(x) : Set.of(x, y)))
                {
                    n++;
                }
            }
        }
        return n;
    }

    public static int clashingPairs(final Collection<Trait> a, final Collection<Trait> b, final boolean sameWorkplace)
    {
        int n = 0;
        for (final Trait x : a)
        {
            for (final Trait y : b)
            {
                if (x == AMBITIOUS && y == AMBITIOUS)
                {
                    n += sameWorkplace ? 1 : 0;
                }
                else if (x != y && CLASHING.contains(Set.of(x, y)))
                {
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * Baseline = +15 per harmonizing pair − 15 per clashing pair + 10 if same workplace with both primary skills > 20
     * + 5 per net shared memory (capped ±20), clamped to −50..+50.
     *
     * @param sharedMemoryNet positive minus negative shared memories.
     */
    public static float baseline(final Collection<Trait> a, final Collection<Trait> b, final boolean sameWorkplace,
        final boolean bothSkilled, final int sharedMemoryNet)
    {
        float v = 15f * harmonizingPairs(a, b) - 15f * clashingPairs(a, b, sameWorkplace);
        if (sameWorkplace && bothSkilled)
        {
            v += 10f;
        }
        v += Math.max(-20, Math.min(20, 5 * sharedMemoryNet));
        return Math.max(-50f, Math.min(50f, v));
    }
}
