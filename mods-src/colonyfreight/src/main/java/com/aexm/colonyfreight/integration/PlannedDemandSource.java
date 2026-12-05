package com.aexm.colonyfreight.integration;

import java.util.Map;

/**
 * Companion interface for Colony Nations. Phase 5: trade-contract and joint-project quantities become planned
 * demand (item id to count per in-game day) for replenishment and the Freight Dock. Default: none.
 */
@FunctionalInterface
public interface PlannedDemandSource
{
    Map<String, Integer> dailyDemand(int colonyId);

    PlannedDemandSource NONE = colonyId -> Map.of();
}
