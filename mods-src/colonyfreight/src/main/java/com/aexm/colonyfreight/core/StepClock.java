package com.aexm.colonyfreight.core;

/**
 * Recent cost of each kind of Dispatcher pass step, so a tick only starts a step that is expected to finish within
 * its budget (R4, docs/06). The estimate is an exponential moving average (each new measurement counts a quarter);
 * a kind never measured is expected to cost nothing, so it runs and gets measured.
 */
public final class StepClock
{
    private final long[] estimate;

    public StepClock(final int kinds)
    {
        estimate = new long[kinds];
    }

    /** Expected nanoseconds for a step of this kind. */
    public long estimate(final int kind)
    {
        return estimate[kind];
    }

    /** True when a step of this kind, started at {@code now}, is expected to end by {@code deadline}. */
    public boolean fits(final int kind, final long now, final long deadline)
    {
        return now + estimate[kind] <= deadline;
    }

    public void record(final int kind, final long nanos)
    {
        final long old = estimate[kind];
        estimate[kind] = old == 0 ? Math.max(1, nanos) : old + (nanos - old) / 4;
    }

    public void reset()
    {
        java.util.Arrays.fill(estimate, 0);
    }
}
