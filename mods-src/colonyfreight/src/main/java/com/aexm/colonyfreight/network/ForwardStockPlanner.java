package com.aexm.colonyfreight.network;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Automatic forward-stock lists (docs/02 section 3): which items a Depot keeps, and how many.
 * <ul>
 *     <li>Candidates: items the district received at least {@code minDaily} per day of (last days, from the
 *     ledger), not set by the player and not excluded, most demanded first.</li>
 *     <li>Max M = demand over {@code coverDays}, rounded up to whole stacks (at least one stack).
 *     Min m = half of M: the Depot refills once half of its cover is gone (or earlier, when the reorder point
 *     says so).</li>
 *     <li>Capacity: player rules are counted first; automatic items are added while their stacks fit in
 *     {@code fillLimit} of the Depot's slots, up to {@code maxItems} items.</li>
 * </ul>
 */
public final class ForwardStockPlanner
{
    /** A min/max rule in items. */
    public record Rule(int min, int max)
    {
        public Rule
        {
            if (min < 0 || max < min)
            {
                throw new IllegalArgumentException("need 0 <= min <= max");
            }
        }

        public int stacks(final int stackSize)
        {
            final int s = Math.max(1, stackSize);
            return (max + s - 1) / s;
        }
    }

    public record Settings(double coverDays, double minDaily, int maxItems, double fillLimit)
    {
        public static Settings defaults()
        {
            return new Settings(0.5, 16, 12, 0.75);
        }
    }

    private ForwardStockPlanner()
    {
    }

    /**
     * @param demand     district demand per item
     * @param stackSizes max stack size per item (missing = 64)
     * @param manual     player rules (they always stay and use capacity first)
     * @param excluded   items the player removed from automatic stocking
     * @param slots      total rack slots of the Depot
     * @return automatic rules, in priority order
     */
    public static Map<String, Rule> plan(final Map<String, DemandStats.Demand> demand, final Map<String, Integer> stackSizes,
                                         final Map<String, Rule> manual, final Set<String> excluded, final int slots, final Settings settings)
    {
        int budget = (int) Math.floor(slots * settings.fillLimit());
        for (final Map.Entry<String, Rule> e : manual.entrySet())
        {
            budget -= e.getValue().stacks(stackSizes.getOrDefault(e.getKey(), 64));
        }
        final List<Map.Entry<String, DemandStats.Demand>> candidates = new ArrayList<>();
        for (final Map.Entry<String, DemandStats.Demand> e : demand.entrySet())
        {
            if (manual.containsKey(e.getKey()) || excluded.contains(e.getKey()) || e.getValue().perDay() < settings.minDaily())
            {
                continue;
            }
            candidates.add(e);
        }
        candidates.sort(Comparator.comparingDouble((Map.Entry<String, DemandStats.Demand> e) -> -e.getValue().perDay())
            .thenComparing(Map.Entry::getKey));
        final Map<String, Rule> out = new LinkedHashMap<>();
        for (final Map.Entry<String, DemandStats.Demand> e : candidates)
        {
            if (out.size() >= settings.maxItems())
            {
                break;
            }
            final int stack = Math.max(1, stackSizes.getOrDefault(e.getKey(), 64));
            final int cover = (int) Math.ceil(e.getValue().perDay() * settings.coverDays());
            final int max = Math.max(stack, ((cover + stack - 1) / stack) * stack);
            final int stacks = max / stack;
            if (stacks > budget)
            {
                continue;
            }
            budget -= stacks;
            out.put(e.getKey(), new Rule(max / 2, max));
        }
        return out;
    }
}
