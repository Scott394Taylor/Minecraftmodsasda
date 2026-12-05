package com.aexm.colonyfreight.network;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForwardStockPlannerTest
{
    private static DemandStats.Demand d(final double perDay)
    {
        return new DemandStats.Demand(perDay, 0);
    }

    @Test
    void mostDemandedFirstWithHalfDayCover()
    {
        final Map<String, ForwardStockPlanner.Rule> out = ForwardStockPlanner.plan(
            Map.of("planks", d(256), "bread", d(40), "dirt", d(5)), Map.of("bread", 64), Map.of(), Set.of(), 54,
            ForwardStockPlanner.Settings.defaults());
        assertEquals(List.of("planks", "bread"), List.copyOf(out.keySet()));
        // planks: 256 * 0.5 = 128 -> 2 stacks, min 64. bread: 20 -> 1 stack, min 32. dirt below 16/day.
        assertEquals(new ForwardStockPlanner.Rule(64, 128), out.get("planks"));
        assertEquals(new ForwardStockPlanner.Rule(32, 64), out.get("bread"));
    }

    @Test
    void playerRulesUseCapacityFirstAndAreNeverReplaced()
    {
        // 4 slots * 0.75 = 3 stacks. Player keeps 2 stacks of stone; only 1 stack is left.
        final Map<String, ForwardStockPlanner.Rule> out = ForwardStockPlanner.plan(
            Map.of("stone", d(500), "planks", d(256), "bread", d(40)), Map.of(),
            Map.of("stone", new ForwardStockPlanner.Rule(64, 128)), Set.of(), 4, ForwardStockPlanner.Settings.defaults());
        assertFalse(out.containsKey("stone"));
        assertFalse(out.containsKey("planks"), "planks need 2 stacks, only 1 fits");
        assertTrue(out.containsKey("bread"));
    }

    @Test
    void excludedItemsAreSkipped()
    {
        final Map<String, ForwardStockPlanner.Rule> out = ForwardStockPlanner.plan(Map.of("planks", d(256)), Map.of(), Map.of(),
            Set.of("planks"), 54, ForwardStockPlanner.Settings.defaults());
        assertTrue(out.isEmpty());
    }
}
