package com.aexm.colonyfreight.network;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Phase 5 Freight Dock rules that need no Minecraft classes (docs/02 section 9).
 * <ul>
 *     <li>Which Dock receives freight first: built Docks only, higher level first, then more free slots, then the
 *     lower packed position. Freight that does not fit goes to the next Dock; what fits nowhere goes back to the
 *     caller, which keeps its own behaviour (for example Colony Trade puts it straight into the Warehouse).</li>
 *     <li>When a Dock is "full": used slots at or above {@code urgentFill} of all its slots. Its put-away tasks are
 *     then High instead of Normal on the task board.</li>
 * </ul>
 */
public final class DockPlanner
{
    /** A Dock as the planner sees it. */
    public record Dock(long id, int level, int usedSlots, int totalSlots)
    {
        public int freeSlots()
        {
            return Math.max(0, totalSlots - usedSlots);
        }
    }

    private DockPlanner()
    {
    }

    public static List<Dock> receivingOrder(final List<Dock> docks)
    {
        final List<Dock> out = new ArrayList<>();
        for (final Dock d : docks)
        {
            if (d.level() >= 1 && d.totalSlots() > 0)
            {
                out.add(d);
            }
        }
        out.sort(Comparator.comparingInt((Dock d) -> -d.level())
            .thenComparingInt(d -> -d.freeSlots())
            .thenComparingLong(Dock::id));
        return out;
    }

    public static boolean full(final int usedSlots, final int totalSlots, final double urgentFill)
    {
        if (totalSlots <= 0)
        {
            return false;
        }
        return usedSlots >= Math.ceil(totalSlots * Math.max(0.0, Math.min(1.0, urgentFill)));
    }
}
