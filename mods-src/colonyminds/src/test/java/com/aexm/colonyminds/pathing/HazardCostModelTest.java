package com.aexm.colonyminds.pathing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HazardCostModelTest
{
    private static final HazardCostModel.Weights W = HazardCostModel.Weights.DEFAULT;

    private static HazardCostModel.NodeFacts facts(final int adjacent, final boolean lava, final int drop, final double threat, final double memory)
    {
        return new HazardCostModel.NodeFacts(adjacent, lava, false, false, drop, false, false, false, false, threat, memory);
    }

    @Test
    void safeNodeCostsNothing()
    {
        assertEquals(0.0, HazardCostModel.extraCost(facts(0, false, 0, 0, 0), W, 1.0, false), 1e-9);
    }

    @Test
    void costIsNeverNegativeAndCapped()
    {
        final HazardCostModel.NodeFacts worst = new HazardCostModel.NodeFacts(4, true, true, true, 20, true, true, true, true, 5, 1);
        final double cost = HazardCostModel.extraCost(worst, W, 3.0, false);
        assertEquals(W.maxExtra(), cost, 1e-9);
        assertTrue(HazardCostModel.extraCost(facts(0, false, 0, 0, 0), W, -1.0, false) >= 0);
    }

    @Test
    void fallsUpToThreeBlocksAreFree()
    {
        assertEquals(0.0, HazardCostModel.rawSum(facts(0, false, 3, 0, 0), W, false), 1e-9);
        // 5-block drop: 1.5 · (5 − 3)² = 6
        assertEquals(6.0, HazardCostModel.rawSum(facts(0, false, 5, 0, 0), W, false), 1e-9);
    }

    @Test
    void guardsIgnoreThreatsButNotTerrain()
    {
        final HazardCostModel.NodeFacts f = facts(1, false, 0, 1.0, 0);
        assertEquals(2.0 + 8.0, HazardCostModel.rawSum(f, W, false), 1e-9);
        assertEquals(2.0, HazardCostModel.rawSum(f, W, true), 1e-9);
    }

    @Test
    void riskMultiplierMatchesDocFormula()
    {
        // Full health, no armour, neutral traits.
        assertEquals(1.0, HazardCostModel.riskMultiplier(1.0, 0, 1.0), 1e-9);
        // Half health, full armour (20), cautious 1.4: (1 + 0.4) · 0.75 · 1.4 = 1.47
        assertEquals(1.47, HazardCostModel.riskMultiplier(0.5, 20, 1.4), 1e-9);
    }

    @Test
    void threatFalloffIsLinearAndClamped()
    {
        assertEquals(1.0, HazardCostModel.threatFalloff(0, 8), 1e-9);
        assertEquals(0.5, HazardCostModel.threatFalloff(4, 8), 1e-9);
        assertEquals(0.0, HazardCostModel.threatFalloff(12, 8), 1e-9);
        assertEquals(0.0, HazardCostModel.threatFalloff(1, 0), 1e-9);
    }
}
