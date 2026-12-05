package com.aexm.colonyfreight.dispatch;

import java.util.List;

/**
 * A group of tasks one courier can do in one trip.
 *
 * @param kind       DELIVERY: same-destination deliveries, then optional backhaul pickups near that destination;
 *                   PICKUP_LOOP: nearby pickups chained nearest-first
 * @param main       deliveries (DELIVERY) or pickups in visiting order (PICKUP_LOOP), most urgent first
 * @param backhaul   pickups collected on the way back (DELIVERY only)
 */
public record Batch(Kind kind, List<PlanTask> main, List<PlanTask> backhaul)
{
    public enum Kind
    {
        DELIVERY,
        PICKUP_LOOP
    }

    public PriorityClass topClass()
    {
        PriorityClass best = PriorityClass.LOW;
        for (final PlanTask t : main)
        {
            if (t.priorityClass().base() > best.base())
            {
                best = t.priorityClass();
            }
        }
        return best;
    }

    public int topEffective()
    {
        int best = Integer.MIN_VALUE;
        for (final PlanTask t : main)
        {
            best = Math.max(best, t.effective());
        }
        return best;
    }

    public int size()
    {
        return main.size() + backhaul.size();
    }
}
