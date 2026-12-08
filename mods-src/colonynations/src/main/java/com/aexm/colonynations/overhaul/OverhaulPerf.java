package com.aexm.colonynations.overhaul;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-unit time counters of the overhaul (docs/overhaul/design.md section 13.3): how many times each unit of work ran,
 * its total and its worst time, plus the module's whole time per server tick. Shown by
 * {@code /colonynations overhaul perf}; the GameTests read the worst tick. Server thread only; memory only. Pure.
 */
public final class OverhaulPerf
{
    /** One unit's counters (nanoseconds). */
    public record Unit(String id, long count, long totalNanos, long worstNanos)
    {
        public double meanMicros()
        {
            return count == 0 ? 0 : totalNanos / 1000.0 / count;
        }
    }

    private final Map<String, long[]> units = new LinkedHashMap<>();
    private long ticks;
    private long tickNanos;
    private long worstTickNanos;

    /** Counts one run of {@code id} that took {@code nanos}. */
    public void add(final String id, final long nanos)
    {
        final long[] u = units.computeIfAbsent(id, k -> new long[3]);
        u[0]++;
        u[1] += nanos;
        u[2] = Math.max(u[2], nanos);
    }

    /** Counts the module's whole time in one server tick (only ticks where it did something). */
    public void tick(final long nanos)
    {
        ticks++;
        tickNanos += nanos;
        worstTickNanos = Math.max(worstTickNanos, nanos);
    }

    public List<Unit> units()
    {
        final List<Unit> out = new ArrayList<>();
        units.forEach((k, v) -> out.add(new Unit(k, v[0], v[1], v[2])));
        return out;
    }

    public Unit unit(final String id)
    {
        final long[] v = units.get(id);
        return v == null ? new Unit(id, 0, 0, 0) : new Unit(id, v[0], v[1], v[2]);
    }

    public long ticks()
    {
        return ticks;
    }

    public long tickNanos()
    {
        return tickNanos;
    }

    public long worstTickNanos()
    {
        return worstTickNanos;
    }

    public void reset()
    {
        units.clear();
        ticks = 0;
        tickNanos = 0;
        worstTickNanos = 0;
    }
}
