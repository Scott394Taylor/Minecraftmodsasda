package com.aexm.colonyfreight.core;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the time of a colony visit goes (risk R4, docs/06): one visit is {@link FreightScheduler}'s work on one
 * colony in one tick (stock scan, district rebuild, Dispatcher scan). Sections are timed with {@link System#nanoTime}
 * only, about twenty calls per visit, so this stays on in normal play; the benchmark harness reads {@link #summary()}.
 * <p>
 * A visit that overlapped a garbage collection is counted apart, because the collector's pause lands in whatever
 * code was running and is not Colony Freight's own cost.
 */
public final class PassProfile
{
    public enum Section
    {
        STOCK, DISTRICTS, SETUP, RESERVATIONS, COURIERS, CLASSIFY, SHORT_STOCK, BATCH, SOLVE, MOVE, REORDER, OBSERVE, BOARD, KPIS, POST
    }

    /** Visits measured before this many are left out of the "warm" maximum (the JIT compiles the code meanwhile). */
    static final int WARMUP = 50;

    private static final int N = Section.values().length;
    private static final long[] TOTAL = new long[N];
    private static final long[] MAX = new long[N];
    private static final long[] CURRENT = new long[N];
    private static long[] visits = new long[1024];
    private static int visitCount;
    private static int gcVisits;
    private static long maxWithoutGc;
    private static long maxWarm;
    private static long gcAtStart;
    private static long visitStart;
    private static long last;
    private static boolean open;
    private static List<GarbageCollectorMXBean> collectors;

    private PassProfile()
    {
    }

    public static void reset()
    {
        Arrays.fill(TOTAL, 0);
        Arrays.fill(MAX, 0);
        Arrays.fill(CURRENT, 0);
        visits = new long[1024];
        visitCount = 0;
        gcVisits = 0;
        maxWithoutGc = 0;
        maxWarm = 0;
        open = false;
    }

    /** Starts a visit. */
    public static void begin()
    {
        Arrays.fill(CURRENT, 0);
        gcAtStart = gcCount();
        open = true;
        visitStart = System.nanoTime();
        last = visitStart;
    }

    /** Adds the time since the previous mark (or {@link #begin}) to {@code section}. Does nothing outside a visit. */
    public static void mark(final Section section)
    {
        if (!open)
        {
            return;
        }
        final long now = System.nanoTime();
        CURRENT[section.ordinal()] += now - last;
        last = now;
    }

    /** Ends the visit begun by {@link #begin}; a visit with no lap is not counted. */
    public static void end()
    {
        if (!open)
        {
            return;
        }
        open = false;
        final long dt = System.nanoTime() - visitStart;
        boolean any = false;
        for (int i = 0; i < N; i++)
        {
            any |= CURRENT[i] > 0;
        }
        if (!any)
        {
            return;
        }
        record(dt, gcCount() != gcAtStart, CURRENT);
    }

    /** Package-private for tests: one finished visit. */
    static void record(final long visitNanos, final boolean gc, final long[] sections)
    {
        for (int i = 0; i < N; i++)
        {
            TOTAL[i] += sections[i];
            MAX[i] = Math.max(MAX[i], sections[i]);
        }
        if (visitCount == visits.length)
        {
            visits = Arrays.copyOf(visits, visits.length * 2);
        }
        visits[visitCount++] = visitNanos;
        if (gc)
        {
            gcVisits++;
        }
        else
        {
            maxWithoutGc = Math.max(maxWithoutGc, visitNanos);
        }
        if (visitCount > WARMUP)
        {
            maxWarm = Math.max(maxWarm, visitNanos);
        }
    }

    /**
     * Visit count, percentiles and per-section mean and maximum, in milliseconds, for the benchmark report.
     * Sections are listed slowest-maximum first.
     */
    public static Map<String, Object> summary(final long budgetNanos)
    {
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("visits", visitCount);
        final long[] sorted = Arrays.copyOf(visits, visitCount);
        Arrays.sort(sorted);
        out.put("p50Ms", ms(percentile(sorted, 50)));
        out.put("p90Ms", ms(percentile(sorted, 90)));
        out.put("p99Ms", ms(percentile(sorted, 99)));
        out.put("maxMs", ms(visitCount == 0 ? 0 : sorted[visitCount - 1]));
        out.put("maxAfterWarmupMs", ms(maxWarm));
        out.put("maxWithoutGcMs", ms(maxWithoutGc));
        out.put("visitsDuringGc", gcVisits);
        int over = 0;
        for (final long v : sorted)
        {
            if (v > budgetNanos)
            {
                over++;
            }
        }
        out.put("visitsOverBudget", over);
        final Integer[] order = new Integer[N];
        for (int i = 0; i < N; i++)
        {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Long.compare(MAX[b], MAX[a]));
        final Map<String, Map<String, Double>> sections = new LinkedHashMap<>();
        for (final int i : order)
        {
            if (MAX[i] == 0)
            {
                continue;
            }
            final Map<String, Double> s = new LinkedHashMap<>();
            s.put("meanMs", ms(visitCount == 0 ? 0 : (double) TOTAL[i] / visitCount));
            s.put("maxMs", ms(MAX[i]));
            sections.put(Section.values()[i].name().toLowerCase(), s);
        }
        out.put("sections", sections);
        return out;
    }

    /** Nearest-rank percentile of an ascending array (0 when empty). */
    static long percentile(final long[] sorted, final int p)
    {
        if (sorted.length == 0)
        {
            return 0;
        }
        final int rank = (int) Math.ceil(p / 100.0 * sorted.length);
        return sorted[Math.max(0, Math.min(sorted.length - 1, rank - 1))];
    }

    private static double ms(final double nanos)
    {
        return Math.round(nanos / 1_000.0) / 1_000.0;
    }

    private static long gcCount()
    {
        if (collectors == null)
        {
            collectors = ManagementFactory.getGarbageCollectorMXBeans();
        }
        long n = 0;
        for (final GarbageCollectorMXBean b : collectors)
        {
            n += Math.max(0, b.getCollectionCount());
        }
        return n;
    }
}
