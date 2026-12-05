package com.aexm.colonynations.sim;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Spreads work over server ticks (spec hard constraint: "time-sliced scheduler"). Each simulated day every
 * settlement id is queued once; each tick takes at most {@code perTick} of them. With the defaults
 * (2 per tick) 30 settlements take 15 ticks of a 24000-tick day. Pure Java, unit tested.
 */
public final class TimeSlicer
{
    private final Deque<String> queue = new ArrayDeque<>();
    private final Set<String> queued = new LinkedHashSet<>();

    public void enqueueAll(final Collection<String> ids)
    {
        for (final String id : ids)
        {
            if (queued.add(id))
            {
                queue.addLast(id);
            }
        }
    }

    /** Next ids to process this tick, at most {@code perTick}. */
    public Collection<String> take(final int perTick)
    {
        final java.util.List<String> out = new java.util.ArrayList<>(perTick);
        while (out.size() < perTick && !queue.isEmpty())
        {
            final String id = queue.pollFirst();
            queued.remove(id);
            out.add(id);
        }
        return out;
    }

    public int pending()
    {
        return queue.size();
    }

    public void clear()
    {
        queue.clear();
        queued.clear();
    }
}
