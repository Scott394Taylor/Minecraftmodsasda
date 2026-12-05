package com.aexm.colonyfreight.storage;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Daily cycle count without a walking Stocker (docs/02 section 8, deviation D10). Stock is counted as rack contents
 * plus items couriers are carrying out of the Warehouse right now, so a delivery in progress never looks like a loss.
 * <pre>
 * unexplained(item) = now(item) - before(item) + deliveredOut(item)
 * </pre>
 * Negative: items left the Warehouse without a courier task (a citizen or player took them). Positive: items arrived
 * without a logged task (pickups, crafters, players putting things in).
 */
public final class StockFlow
{
    private StockFlow()
    {
    }

    /** Non-zero unexplained changes per item, sorted by item id. */
    public static Map<String, Integer> unexplained(final Map<String, Integer> before, final Map<String, Integer> now,
                                                   final Map<String, Integer> deliveredOut)
    {
        final Set<String> items = new HashSet<>(before.keySet());
        items.addAll(now.keySet());
        items.addAll(deliveredOut.keySet());
        final Map<String, Integer> out = new TreeMap<>();
        for (final String item : items)
        {
            final int delta = now.getOrDefault(item, 0) - before.getOrDefault(item, 0) + deliveredOut.getOrDefault(item, 0);
            if (delta != 0)
            {
                out.put(item, delta);
            }
        }
        return out;
    }
}
