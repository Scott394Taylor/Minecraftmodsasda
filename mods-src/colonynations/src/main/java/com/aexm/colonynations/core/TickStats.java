package com.aexm.colonynations.core;

/**
 * What Colony Nations costs the server (Phase 6 soak, spec "soak test reporting tick cost"): time spent in its own
 * server tick and in each new day, kept since the server started or the last reset ({@code /colonynations perf}).
 */
public final class TickStats
{
    private long ticks;
    private long totalNanos;
    private long worstNanos;
    private long days;
    private long dayTotalNanos;
    private long worstDayNanos;
    private long lastDayNanos;
    /** Ticks over 5 ms (one tenth of a 50 ms tick). */
    private long slowTicks;

    public static final long SLOW_NANOS = 5_000_000L;

    void tick(final long nanos)
    {
        ticks++;
        totalNanos += nanos;
        worstNanos = Math.max(worstNanos, nanos);
        if (nanos > SLOW_NANOS)
        {
            slowTicks++;
        }
    }

    void day(final long nanos)
    {
        days++;
        dayTotalNanos += nanos;
        lastDayNanos = nanos;
        worstDayNanos = Math.max(worstDayNanos, nanos);
    }

    public void reset()
    {
        ticks = 0;
        totalNanos = 0;
        worstNanos = 0;
        days = 0;
        dayTotalNanos = 0;
        worstDayNanos = 0;
        lastDayNanos = 0;
        slowTicks = 0;
    }

    public long ticks()
    {
        return ticks;
    }

    public double meanMicros()
    {
        return ticks == 0 ? 0 : totalNanos / 1e3 / ticks;
    }

    public double worstMillis()
    {
        return worstNanos / 1e6;
    }

    public long slowTicks()
    {
        return slowTicks;
    }

    public long days()
    {
        return days;
    }

    public double meanDayMillis()
    {
        return days == 0 ? 0 : dayTotalNanos / 1e6 / days;
    }

    public double worstDayMillis()
    {
        return worstDayNanos / 1e6;
    }

    public double lastDayMillis()
    {
        return lastDayNanos / 1e6;
    }
}
