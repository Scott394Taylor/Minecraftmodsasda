package com.aexm.colonyfreight.dispatch;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Rolling lead-time samples for the KPI panel (spec C). Lead time = ticks from the board first seeing a task
 * to the task leaving MineColonies' queues as finished.
 * <p>
 * Mean is the arithmetic mean. The 90th percentile uses the nearest-rank method:
 * {@code p90 = sorted[ceil(0.9 * n) - 1]}. Example: samples 100, 200, ..., 1000 ticks (n = 10):
 * mean = 550, p90 = sorted[8] = 900.
 */
public final class KpiWindow
{
    /** {@code hut} = the task's hut position ({@code BlockPos#asLong}), 0 when unknown (Phase 6, for hut ETAs). */
    public record Sample(long completedTick, long leadTicks, PriorityClass priorityClass, boolean failed, long hut)
    {
        public Sample(final long completedTick, final long leadTicks, final PriorityClass priorityClass, final boolean failed)
        {
            this(completedTick, leadTicks, priorityClass, failed, 0L);
        }
    }

    public record Summary(int completed, int failed, double meanLeadTicks, long p90LeadTicks)
    {
    }

    private final int capacity;
    private final Deque<Sample> samples = new ArrayDeque<>();

    public KpiWindow(final int capacity)
    {
        this.capacity = Math.max(1, capacity);
    }

    public void recordCompletion(final long now, final long leadTicks, final PriorityClass c)
    {
        recordCompletion(now, leadTicks, c, 0L);
    }

    public void recordCompletion(final long now, final long leadTicks, final PriorityClass c, final long hut)
    {
        add(new Sample(now, leadTicks, c, false, hut));
    }

    public void recordFailure(final long now, final PriorityClass c)
    {
        recordFailure(now, c, 0L);
    }

    public void recordFailure(final long now, final PriorityClass c, final long hut)
    {
        add(new Sample(now, 0, c, true, hut));
    }

    public void add(final Sample s)
    {
        samples.addLast(s);
        while (samples.size() > capacity)
        {
            samples.removeFirst();
        }
    }

    public List<Sample> samples()
    {
        return List.copyOf(samples);
    }

    /**
     * @param now         current tick
     * @param windowTicks only samples completed within this many ticks count (e.g. 7 days = 168000)
     * @param filter      null for all classes
     */
    public Summary summary(final long now, final long windowTicks, final PriorityClass filter)
    {
        final List<Long> leads = new ArrayList<>();
        int failed = 0;
        for (final Sample s : samples)
        {
            if (now - s.completedTick() > windowTicks || (filter != null && s.priorityClass() != filter))
            {
                continue;
            }
            if (s.failed())
            {
                failed++;
            }
            else
            {
                leads.add(s.leadTicks());
            }
        }
        return new Summary(leads.size(), failed, mean(leads), percentile(leads, 0.9));
    }

    public static double mean(final List<Long> values)
    {
        if (values.isEmpty())
        {
            return 0;
        }
        double sum = 0;
        for (final long v : values)
        {
            sum += v;
        }
        return sum / values.size();
    }

    /** Nearest-rank percentile; 0 for no values. */
    public static long percentile(final List<Long> values, final double p)
    {
        if (values.isEmpty())
        {
            return 0;
        }
        final List<Long> sorted = new ArrayList<>(values);
        sorted.sort(Long::compare);
        final int rank = (int) Math.ceil(p * sorted.size());
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, rank - 1)));
    }
}
