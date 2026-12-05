package com.aexm.colonyfreight.storage;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlannedDemandTest
{
    @Test
    void plannedItemsBecomePicks()
    {
        // 7-day ABC window: wheat 96/day planned -> ceil(96 * 7 / 64) = 11 extra picks on top of 3 real ones.
        final Map<String, Integer> out = PlannedDemand.withPlanned(Map.of("minecraft:wheat", 3, "minecraft:stone", 5),
            Map.of("minecraft:wheat", 96, "minecraft:iron_ingot", 1), 7, PlannedDemand.ITEMS_PER_PICK);
        assertEquals(14, out.get("minecraft:wheat"));
        assertEquals(5, out.get("minecraft:stone"));
        // Any planned amount gives at least one pick, so a contract item is never dead stock.
        assertEquals(1, out.get("minecraft:iron_ingot"));
    }

    @Test
    void nothingPlannedReturnsTheSameMap()
    {
        final Map<String, Integer> picks = Map.of("minecraft:stone", 5);
        assertSame(picks, PlannedDemand.withPlanned(picks, Map.of(), 7, 64));
        assertEquals(picks, PlannedDemand.withPlanned(picks, Map.of("minecraft:dirt", 0), 7, 64));
    }
}
