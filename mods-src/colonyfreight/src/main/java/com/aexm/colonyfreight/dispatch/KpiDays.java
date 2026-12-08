package com.aexm.colonyfreight.dispatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Phase 6: per-day counters for the KPI panel (docs/04 "KPI panel"), kept for today and the {@link #DAYS} - 1 days
 * before it. A "day" is a day by the sun ({@link FreightClock}: a slept night counts as a day, single-player audit
 * SP-3). Lead times come from {@link KpiWindow}; this
 * class holds what the task board alone cannot know:
 * <ul>
 *     <li>courier utilization: ticks couriers were awake, and ticks of those with work queued;</li>
 *     <li>courier distance: blocks between position samples (a straight line per sample, so it undercounts winding
 *     paths a little; jumps longer than the walking limit are teleports and are ignored);</li>
 *     <li>delivered stacks, stockouts (requests that fell to the player), cycle-count discrepancies;</li>
 *     <li>the last Warehouse fill and backlog by class seen that day.</li>
 * </ul>
 */
public final class KpiDays
{
    public static final int DAYS = 8;
    public static final long TICKS_PER_DAY = 24000L;

    /** One day's counters. Mutable; only touched on the server thread. */
    public static final class Day
    {
        public long awakeTicks;
        public long busyTicks;
        public double distance;
        public int stacks;
        public int stockouts;
        public int discrepancy;
        public int fillUsed = -1;
        public int fillTotal = -1;
        public final int[] backlog = new int[PriorityClass.values().length];
        public boolean backlogSeen;
    }

    private final TreeMap<Long, Day> days = new TreeMap<>();

    public static long dayOf(final long tick)
    {
        return FreightClock.current().day(tick);
    }

    /** The counters of the day {@code tick} falls in, created if needed; days older than the window are dropped. */
    public Day at(final long tick)
    {
        final long day = dayOf(tick);
        final Day d = days.computeIfAbsent(day, k -> new Day());
        while (!days.isEmpty() && days.firstKey() <= day - DAYS)
        {
            days.pollFirstEntry();
        }
        return d;
    }

    /** May be null: no data for that day. */
    public Day get(final long day)
    {
        return days.get(day);
    }

    public Map<Long, Day> all()
    {
        return Collections.unmodifiableMap(days);
    }

    public void put(final long day, final Day d)
    {
        days.put(day, d);
    }

    public void clear()
    {
        days.clear();
    }

    /**
     * Records one courier sample covering {@code dtTicks}.
     *
     * @param awake  the courier was awake and on duty
     * @param busy   it had work queued
     * @param moved  blocks between this and its previous position sample, or a negative value for no previous sample
     * @param maxBlocksPerTick walking limit: a larger jump is a teleport and does not count as distance
     */
    public void sampleCourier(final long now, final long dtTicks, final boolean awake, final boolean busy, final double moved,
                              final double maxBlocksPerTick)
    {
        if (dtTicks <= 0)
        {
            return;
        }
        final Day d = at(now);
        if (awake)
        {
            d.awakeTicks += dtTicks;
            if (busy)
            {
                d.busyTicks += dtTicks;
            }
        }
        if (moved > 0 && moved <= maxBlocksPerTick * dtTicks + 2.0)
        {
            d.distance += moved;
        }
    }

    public void addStacks(final long now, final int n)
    {
        at(now).stacks += n;
    }

    public void addStockouts(final long now, final int n)
    {
        at(now).stockouts += n;
    }

    public void addDiscrepancy(final long now, final int absQty)
    {
        at(now).discrepancy += Math.abs(absQty);
    }

    public void setFill(final long now, final int used, final int total)
    {
        final Day d = at(now);
        d.fillUsed = used;
        d.fillTotal = total;
    }

    public void setBacklog(final long now, final int[] byClass)
    {
        final Day d = at(now);
        System.arraycopy(byClass, 0, d.backlog, 0, Math.min(byClass.length, d.backlog.length));
        d.backlogSeen = true;
    }

    /** Day numbers from {@code today - n + 1} to {@code today}, oldest first. */
    public static List<Long> window(final long today, final int n)
    {
        final List<Long> out = new ArrayList<>(n);
        for (long d = today - n + 1; d <= today; d++)
        {
            out.add(d);
        }
        return out;
    }
}
