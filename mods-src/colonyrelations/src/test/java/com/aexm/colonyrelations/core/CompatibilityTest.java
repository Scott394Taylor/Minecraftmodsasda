package com.aexm.colonyrelations.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.aexm.colonyrelations.api.Trait.GENTLE;
import static com.aexm.colonyrelations.api.Trait.PROUD;
import static com.aexm.colonyrelations.api.Trait.STUBBORN;
import static com.aexm.colonyrelations.api.Trait.WARM;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Phase 5: the faith factor on the affinity baseline (Colony Nations' Religion, design 23 there; its decision D-R4: a
 * mild compatibility factor only, nothing forbidden).
 */
class CompatibilityTest
{
    @Test
    void aSharedFaithAddsTheWeightAndADifferentOneTakesItAway()
    {
        final float base = Compatibility.baseline(List.of(WARM), List.of(GENTLE), false, false, 0);
        assertEquals(15f, base, 1e-6);
        assertEquals(20f, Compatibility.withFaith(base, 1.0, 5), 1e-6);
        assertEquals(10f, Compatibility.withFaith(base, -1.0, 5), 1e-6);
        // Close traditions (Colony Nations sends -1 / 1.5 for Latin Christianity and Utraquism) take less away.
        assertEquals(15f - 5f / 1.5f, Compatibility.withFaith(base, -1.0 / 1.5, 5), 1e-5);
    }

    @Test
    void unknownFaithOrWeightZeroChangesNothing()
    {
        assertEquals(15f, Compatibility.withFaith(15f, 0.0, 5), 1e-6);
        assertEquals(15f, Compatibility.withFaith(15f, 1.0, 0), 1e-6);
        assertEquals(15f, Compatibility.withFaith(15f, Double.NaN, 5), 1e-6);
    }

    @Test
    void theFactorIsClampedAndTheBaselineStaysInItsRange()
    {
        assertEquals(20f, Compatibility.withFaith(15f, 7.0, 5), 1e-6);
        assertEquals(50f, Compatibility.withFaith(48f, 1.0, 15), 1e-6);
        final float low = Compatibility.baseline(List.of(PROUD), List.of(STUBBORN), false, false, -4);
        assertEquals(-35f, low, 1e-6);
        assertEquals(-50f, Compatibility.withFaith(low, -1.0, 15), 1e-6);
    }
}
