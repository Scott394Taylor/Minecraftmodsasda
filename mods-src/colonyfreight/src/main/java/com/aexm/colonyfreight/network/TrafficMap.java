package com.aexm.colonyfreight.network;

import com.aexm.colonyfreight.storage.Ledger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Phase 6: route heat lines for the Network Map (docs/04). Every finished delivery in the ledger ({@code OUT} and
 * {@code MOVE}) adds one to the line between its source and its target; the busiest lines are drawn, the thickest
 * for the most traffic. Positions are block positions packed with {@code BlockPos#asLong}, unpacked by the caller.
 */
public final class TrafficMap
{
    /** Traffic between two positions: {@code stacks} finished deliveries since the window start. */
    public record Line(long from, long to, int stacks)
    {
    }

    private TrafficMap()
    {
    }

    public static List<Line> lines(final Iterable<Ledger.Entry> entries, final long sinceTick, final int maxLines)
    {
        final Map<List<Long>, Integer> counts = new HashMap<>();
        for (final Ledger.Entry e : entries)
        {
            if (e.tick() < sinceTick || (e.kind() != Ledger.Kind.OUT && e.kind() != Ledger.Kind.MOVE) || e.from() == 0L || e.to() == 0L
                || e.from() == e.to())
            {
                continue;
            }
            counts.merge(List.of(e.from(), e.to()), 1, Integer::sum);
        }
        final List<Line> out = new ArrayList<>();
        counts.forEach((k, v) -> out.add(new Line(k.get(0), k.get(1), v)));
        out.sort(Comparator.comparingInt(Line::stacks).reversed().thenComparingLong(Line::from).thenComparingLong(Line::to));
        return out.size() > maxLines ? List.copyOf(out.subList(0, Math.max(0, maxLines))) : out;
    }

    /** Line thickness 1..3 pixels: up to a third of the busiest line is 1, up to two thirds 2, above that 3. */
    public static int weight(final int stacks, final int busiest)
    {
        if (busiest <= 0)
        {
            return 1;
        }
        final double share = (double) stacks / busiest;
        return share > 2.0 / 3 ? 3 : share > 1.0 / 3 ? 2 : 1;
    }
}
