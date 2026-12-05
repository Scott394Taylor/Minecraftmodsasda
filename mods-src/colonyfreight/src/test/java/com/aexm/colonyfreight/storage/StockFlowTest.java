package com.aexm.colonyfreight.storage;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** docs/02 section 8 worked example and the in-transit rule. */
class StockFlowTest
{
    @Test
    void docsWorkedExampleOneStackMissing()
    {
        // Yesterday 1280 cobblestone, 0 delivered out by couriers, today 1216 counted.
        assertEquals(Map.of("minecraft:cobblestone", -64),
            StockFlow.unexplained(Map.of("minecraft:cobblestone", 1280), Map.of("minecraft:cobblestone", 1216), Map.of()));
    }

    @Test
    void loggedDeliveriesExplainTheDrop()
    {
        assertEquals(Map.of(),
            StockFlow.unexplained(Map.of("a", 1280), Map.of("a", 1216), Map.of("a", 64)));
    }

    @Test
    void arrivalsArePositive()
    {
        assertEquals(Map.of("b", 32, "a", -10),
            StockFlow.unexplained(Map.of("a", 100), Map.of("a", 90, "b", 32), Map.of()));
    }
}
