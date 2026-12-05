package com.aexm.colonyfreight.dispatch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongPredicate;

/**
 * Phase 6: the KPI panel's numbers (docs/04 "KPI panel"), computed from {@link KpiWindow} samples and
 * {@link KpiDays} counters. Every series covers the last {@link #WINDOW} days, oldest first; {@code NaN} means
 * "no data that day" (shown as a gap, never as zero).
 * <ul>
 *     <li>Mean / p90 lead time (seconds): finished tasks completed that day ({@link KpiWindow#percentile}).</li>
 *     <li>On-time rate (%): finished tasks with lead time at or under their class target / finished tasks.</li>
 *     <li>Backlog (tasks): open tasks by class, last snapshot of the day.</li>
 *     <li>Courier utilization (%): busy ticks / awake ticks.</li>
 *     <li>Distance per stack (blocks): courier distance / delivered stacks.</li>
 *     <li>Stockouts (per day), Warehouse fill (%), cycle-count discrepancies (items per day).</li>
 * </ul>
 */
public final class KpiReport
{
    public static final int WINDOW = 7;
    private static final String BARS = "▁▂▃▄▅▆▇█";

    public enum Kpi
    {
        LEAD_MEAN("s"),
        LEAD_P90("s"),
        ON_TIME("%"),
        BACKLOG(""),
        UTILIZATION("%"),
        DISTANCE_PER_STACK("blocks"),
        STOCKOUTS(""),
        FILL("%"),
        DISCREPANCIES("");

        private final String unit;

        Kpi(final String unit)
        {
            this.unit = unit;
        }

        public String unit()
        {
            return unit;
        }

        public String key()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** One KPI: its values for the last {@link #WINDOW} days (oldest first, today last). */
    public record Series(Kpi kpi, double[] days)
    {
        public double today()
        {
            return days[days.length - 1];
        }
    }

    private KpiReport()
    {
    }

    /**
     * @param targets on-time target in ticks per class (missing class = no target, never late)
     */
    public static List<Series> build(final List<KpiWindow.Sample> samples, final KpiDays counters, final long now,
                                     final Map<PriorityClass, Long> targets)
    {
        final long today = KpiDays.dayOf(now);
        final List<Long> window = KpiDays.window(today, WINDOW);
        final Map<Kpi, double[]> out = new EnumMap<>(Kpi.class);
        for (final Kpi k : Kpi.values())
        {
            final double[] v = new double[WINDOW];
            Arrays.fill(v, Double.NaN);
            out.put(k, v);
        }
        for (int i = 0; i < WINDOW; i++)
        {
            final long day = window.get(i);
            final List<Long> leads = new ArrayList<>();
            int onTime = 0;
            for (final KpiWindow.Sample s : samples)
            {
                if (s.failed() || KpiDays.dayOf(s.completedTick()) != day)
                {
                    continue;
                }
                leads.add(s.leadTicks());
                final Long target = targets.get(s.priorityClass());
                if (target == null || s.leadTicks() <= target)
                {
                    onTime++;
                }
            }
            if (!leads.isEmpty())
            {
                out.get(Kpi.LEAD_MEAN)[i] = KpiWindow.mean(leads) / 20.0;
                out.get(Kpi.LEAD_P90)[i] = KpiWindow.percentile(leads, 0.9) / 20.0;
                out.get(Kpi.ON_TIME)[i] = 100.0 * onTime / leads.size();
            }
            final KpiDays.Day d = counters.get(day);
            if (d == null)
            {
                continue;
            }
            if (d.backlogSeen)
            {
                int sum = 0;
                for (final int b : d.backlog)
                {
                    sum += b;
                }
                out.get(Kpi.BACKLOG)[i] = sum;
            }
            if (d.awakeTicks > 0)
            {
                out.get(Kpi.UTILIZATION)[i] = 100.0 * d.busyTicks / d.awakeTicks;
            }
            if (d.stacks > 0)
            {
                out.get(Kpi.DISTANCE_PER_STACK)[i] = d.distance / d.stacks;
            }
            out.get(Kpi.STOCKOUTS)[i] = d.stockouts;
            out.get(Kpi.DISCREPANCIES)[i] = d.discrepancy;
            if (d.fillTotal > 0)
            {
                out.get(Kpi.FILL)[i] = 100.0 * d.fillUsed / d.fillTotal;
            }
        }
        final List<Series> list = new ArrayList<>();
        for (final Kpi k : Kpi.values())
        {
            list.add(new Series(k, out.get(k)));
        }
        return list;
    }

    /**
     * Seven little bars, scaled from 0 to the window's maximum; a day without data is a space.
     * Example: 0, 5, 10 (max 10) gives the lowest, middle and highest bar.
     */
    public static String sparkline(final double[] values)
    {
        double max = 0;
        for (final double v : values)
        {
            if (!Double.isNaN(v))
            {
                max = Math.max(max, v);
            }
        }
        final StringBuilder sb = new StringBuilder(values.length);
        for (final double v : values)
        {
            if (Double.isNaN(v))
            {
                sb.append(' ');
                continue;
            }
            final int idx = max <= 0 ? 0 : (int) Math.round(v / max * (BARS.length() - 1));
            sb.append(BARS.charAt(Math.max(0, Math.min(BARS.length() - 1, idx))));
        }
        return sb.toString();
    }

    /**
     * Expected remaining wait of an open task: the median lead time of finished tasks of the same class (and, when
     * {@code hutFilter} is given and matches at least {@code minSamples}, of matching huts only) in the last
     * {@code windowTicks}, minus how long it has waited already, never below 0. -1 = no data.
     * <p>
     * Example: finished High tasks took 400, 600 and 2000 ticks; median 600. A High task waiting 100 ticks has
     * an ETA of 500 ticks.
     */
    public static long eta(final List<KpiWindow.Sample> samples, final PriorityClass c, final long ageTicks, final long now,
                           final long windowTicks, final LongPredicate hutFilter, final int minSamples)
    {
        final long median = expectedLead(samples, c, now, windowTicks, hutFilter, minSamples);
        return median < 0 ? -1 : Math.max(0, median - ageTicks);
    }

    /** Median lead time for the class (hut-filtered when enough samples match), -1 for no data. */
    public static long expectedLead(final List<KpiWindow.Sample> samples, final PriorityClass c, final long now,
                                    final long windowTicks, final LongPredicate hutFilter, final int minSamples)
    {
        final List<Long> all = new ArrayList<>();
        final List<Long> local = new ArrayList<>();
        for (final KpiWindow.Sample s : samples)
        {
            if (s.failed() || s.priorityClass() != c || now - s.completedTick() > windowTicks)
            {
                continue;
            }
            all.add(s.leadTicks());
            if (hutFilter != null && hutFilter.test(s.hut()))
            {
                local.add(s.leadTicks());
            }
        }
        final List<Long> use = hutFilter != null && local.size() >= Math.max(1, minSamples) ? local : all;
        return use.isEmpty() ? -1 : KpiWindow.percentile(use, 0.5);
    }
}
