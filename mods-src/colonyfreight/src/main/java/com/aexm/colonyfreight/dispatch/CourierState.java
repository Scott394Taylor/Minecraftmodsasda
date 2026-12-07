package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;

import java.util.Set;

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
 * @param serving      destinations of the deliveries already in its queue (Phase 5 crew pairing)
 */
public record CourierState(int id, Specialization spec, Pos pos, int queued, int maxParallel, double saturation,
                           int agility, int adaptability, int strength, Set<Pos> serving)
{
    public CourierState
    {
        serving = serving == null ? Set.of() : Set.copyOf(serving);
    }

    public CourierState(final int id, final Specialization spec, final Pos pos, final int queued, final int maxParallel,
                        final double saturation, final int agility, final int adaptability, final int strength)
    {
        this(id, spec, pos, queued, maxParallel, saturation, agility, adaptability, strength, Set.of());
    }

    /**
     * Queue depth the Dispatcher fills up to: the trip in progress plus one planned trip with backhaul,
     * {@code 2 * maxParallel + backhaulMax}.
     */
    public int depthLimit(final int backhaulMax)
    {
        return fullDepth(maxParallel, backhaulMax);
    }

    /** {@link #depthLimit} for a courier that is not built yet. */
    public static int fullDepth(final int maxParallel, final int backhaulMax)
    {
        return 2 * Math.max(1, maxParallel) + backhaulMax;
    }

    public int slots(final int backhaulMax)
    {
        return Math.max(0, depthLimit(backhaulMax) - queued);
    }
}
