package com.aexm.colonyfreight.network;

import java.util.List;

/**
 * Daily demand from delivery history (docs/02 section 3): the mean {@code d} and standard deviation
 * {@code sigma_d} of the items delivered per in-game day over the last {@code days} days.
 * Days are counted back from {@code now} in 24000-tick buckets. When the history is younger than the window,
 * only the days actually observed count (at least one), so a new colony is not under-estimated by empty days
 * that were never recorded.
 */
public final class DemandStats
{
    public static final long TICKS_PER_DAY = 24000L;

    /** One delivered quantity at a game tick. */
    public record Sample(long tick, int qty)
    {
    }

    public record Demand(double perDay, double sigma)
    {
        public static final Demand NONE = new Demand(0, 0);
    }

    private DemandStats()
    {
    }

    /**
     * @param samples    deliveries (any order); samples older than the window or in the future are ignored
     * @param now        current game tick
     * @param startTick  first tick the history covers (ledger start), or a negative value when unknown
     * @param days       window length in days (config abcWindowDays-style, default 3)
     */
    public static Demand of(final List<Sample> samples, final long now, final long startTick, final int days)
    {
        final int window = Math.max(1, days);
        int observed = window;
        if (startTick >= 0 && now >= startTick)
        {
            final long span = now - startTick;
            observed = (int) Math.max(1, Math.min(window, (span + TICKS_PER_DAY - 1) / TICKS_PER_DAY));
        }
        final double[] buckets = new double[observed];
        boolean any = false;
        for (final Sample s : samples)
        {
            final long age = now - s.tick();
            if (age < 0)
            {
                continue;
            }
            final int day = (int) (age / TICKS_PER_DAY);
            if (day < observed)
            {
                buckets[day] += s.qty();
                any = true;
            }
        }
        if (!any)
        {
            return Demand.NONE;
        }
        double sum = 0;
        for (final double b : buckets)
        {
            sum += b;
        }
        final double mean = sum / observed;
        double var = 0;
        for (final double b : buckets)
        {
            var += (b - mean) * (b - mean);
        }
        return new Demand(mean, Math.sqrt(var / observed));
    }
}
