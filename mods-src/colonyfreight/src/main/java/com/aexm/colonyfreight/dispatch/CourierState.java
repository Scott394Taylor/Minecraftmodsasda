package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;

/**
 * A courier as the Phase 2 planner sees it.
 *
 * @param id           citizen id
 * @param spec         specialization
 * @param pos          where the courier is now (its Warehouse if the entity is not loaded)
 * @param queued       tasks already in its own MineColonies queue
 * @param maxParallel  MineColonies' 1 + Adaptability / 5: same-destination deliveries per trip
 * @param saturation   0..20
 * @param agility      skill level
 * @param adaptability skill level
 * @param strength     skill level
 */
public record CourierState(int id, Specialization spec, Pos pos, int queued, int maxParallel, double saturation,
                           int agility, int adaptability, int strength)
{
    /**
     * Queue depth the Dispatcher fills up to: the trip in progress plus one planned trip with backhaul,
     * {@code 2 * maxParallel + backhaulMax}.
     */
    public int depthLimit(final int backhaulMax)
    {
        return 2 * Math.max(1, maxParallel) + backhaulMax;
    }

    public int slots(final int backhaulMax)
    {
        return Math.max(0, depthLimit(backhaulMax) - queued);
    }
}
