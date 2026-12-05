package com.aexm.colonyfreight.integration;

import net.minecraft.core.BlockPos;

/**
 * Companion interface for Colony Minds (hazard-aware pathing). Phase 5 implements it by asking Colony Minds'
 * hazard map; until then {@link #STRAIGHT_LINE} is used. Must be cheap: it is called inside the tick budget.
 */
@FunctionalInterface
public interface RouteCostProvider
{
    /** Estimated travel cost in blocks-equivalent from {@code a} to {@code b}. */
    double cost(BlockPos a, BlockPos b);

    RouteCostProvider STRAIGHT_LINE = (a, b) -> Math.sqrt(a.distSqr(b));
}
