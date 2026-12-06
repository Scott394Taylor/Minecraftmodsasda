package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Tier;
import com.aexm.colonyrelations.api.Trait;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatMathTest
{
    @Test
    void specExampleLovedGiftWarmAt64()
    {
        // Spec section 12: +8 loved gift at Affinity 64, Warm -> 8 x 1.25 x 0.6 = 6.
        final float m = StatMath.traitMultiplier(List.of(Trait.WARM), Stat.AFFINITY, 8);
        assertEquals(1.25f, m, 1e-6);
        assertEquals(6f, StatMath.applied(8, m, 64, Stat.AFFINITY), 1e-4);
    }

    @Test
    void lossesTowardZeroAreNotDiminished()
    {
        assertEquals(-4f, StatMath.applied(-4, 1f, 64, Stat.AFFINITY), 1e-6);
        assertEquals(4f, StatMath.applied(4, 1f, -64, Stat.AFFINITY), 1e-6);
    }

    @Test
    void negativeSideDiminishesToo()
    {
        assertEquals(-2f, StatMath.applied(-4, 1f, -75, Stat.AFFINITY), 1e-4);
    }

    @Test
    void nothingGainedAtTheCap()
    {
        assertEquals(0f, StatMath.applied(5, 1f, 100, Stat.TRUST), 1e-6);
    }

    @Test
    void traitMultipliers()
    {
        assertEquals(0.75f, StatMath.traitMultiplier(List.of(Trait.RESERVED), Stat.FAMILIARITY, 2), 1e-6);
        assertEquals(1.25f, StatMath.traitMultiplier(List.of(Trait.RESERVED), Stat.TRUST, 2), 1e-6);
        assertEquals(1f, StatMath.traitMultiplier(List.of(Trait.WARM), Stat.AFFINITY, -3), 1e-6);
        assertEquals(1.5f, StatMath.traitMultiplier(List.of(Trait.PROUD), Stat.RESPECT, -3), 1e-6);
        assertEquals(1.3f * 1.25f, StatMath.traitMultiplier(List.of(Trait.ROMANTIC, Trait.WARM), Stat.ROMANCE, 4) * 1.25f, 1e-6);
        assertEquals(1.2f, StatMath.traitMultiplier(List.of(Trait.LOYAL), Stat.LOYALTY, 3), 1e-6);
    }

    @Test
    void tiers()
    {
        assertEquals(Tier.STRANGER, TierRules.compute(5, 0, 0, 0, false));
        assertEquals(Tier.ACQUAINTANCE, TierRules.compute(10, 0, 0, 0, false));
        assertEquals(Tier.FRIEND, TierRules.compute(30, 30, 0, 0, false));
        assertEquals(Tier.CLOSE_FRIEND, TierRules.compute(30, 60, 50, 0, false));
        assertEquals(Tier.CONFIDANT, TierRules.compute(30, 80, 75, 0, false));
        assertEquals(Tier.DISLIKED, TierRules.compute(50, -20, 0, 0, false));
        assertEquals(Tier.RIVAL, TierRules.compute(50, -40, 0, 30, false));
        assertEquals(Tier.DISLIKED, TierRules.compute(50, -40, 0, 30, true));
        assertEquals(Tier.RIVAL, TierRules.compute(50, -60, 0, 30, true));
        assertEquals(Tier.DISLIKED, TierRules.compute(50, -45, 0, 29, false));
        assertEquals(Tier.ENEMY, TierRules.compute(50, -70, 0, 90, false));
    }

    @Test
    void compatibility()
    {
        assertEquals(30f, Compatibility.baseline(List.of(Trait.WARM, Trait.ROMANTIC), List.of(Trait.GENTLE, Trait.ROMANTIC), false, false, 0));
        assertEquals(2, Compatibility.harmonizingPairs(List.of(Trait.WARM, Trait.ROMANTIC), List.of(Trait.GENTLE, Trait.ROMANTIC)));
        assertEquals(-15f, Compatibility.baseline(List.of(Trait.PROUD), List.of(Trait.STUBBORN), false, false, 0));
        assertEquals(0f, Compatibility.baseline(List.of(Trait.AMBITIOUS), List.of(Trait.AMBITIOUS), false, false, 0));
        assertEquals(-15f, Compatibility.baseline(List.of(Trait.AMBITIOUS), List.of(Trait.AMBITIOUS), true, false, 0));
        assertEquals(10f, Compatibility.baseline(List.of(Trait.AMBITIOUS), List.of(Trait.AMBITIOUS), true, true, 3));
        assertEquals(20f, Compatibility.baseline(List.of(), List.of(), false, false, 9));
        assertEquals(50f, Compatibility.baseline(List.of(Trait.WARM, Trait.CHEERFUL), List.of(Trait.GENTLE, Trait.WARM), true, true, 4));
    }
}
