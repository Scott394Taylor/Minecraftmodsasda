package com.aexm.colonyfreight.storage;

import java.util.HashMap;
import java.util.Map;

/**
 * Phase 5: planned demand from a companion mod (Colony Nations trade contracts and joint-project shares, items per
 * in-game day) folded into the pick counts the Warehouse stock advice uses (docs/02 section 5).
 * <pre>
 * plannedPicks(item) = ceil(perDay * days / itemsPerPick)     (one pick = one courier delivery of up to a stack)
 * picks'(item)       = picks(item) + plannedPicks(item)
 * </pre>
 * So a contract item ranks in the ABC classes as if it had been delivered, and is never "dead stock" while a
 * contract needs it (any planned amount above 0 gives at least one pick).
 */
public final class PlannedDemand
{
    public static final int ITEMS_PER_PICK = 64;

    private PlannedDemand()
    {
    }

    public static Map<String, Integer> withPlanned(final Map<String, Integer> picks, final Map<String, Integer> plannedPerDay,
                                                   final double days, final int itemsPerPick)
    {
        if (plannedPerDay == null || plannedPerDay.isEmpty())
        {
            return picks;
        }
        final Map<String, Integer> out = new HashMap<>(picks);
        final int per = Math.max(1, itemsPerPick);
        for (final Map.Entry<String, Integer> e : plannedPerDay.entrySet())
        {
            if (e.getKey() == null || e.getValue() == null || e.getValue() <= 0 || days <= 0)
            {
                continue;
            }
            final int planned = (int) Math.max(1, Math.ceil(e.getValue() * days / per));
            out.merge(e.getKey(), planned, Integer::sum);
        }
        return out;
    }
}
