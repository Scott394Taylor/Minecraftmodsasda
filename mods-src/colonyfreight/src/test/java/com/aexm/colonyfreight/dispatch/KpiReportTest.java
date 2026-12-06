package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 6 KPI panel numbers (docs/04). */
class KpiReportTest
{
    private static final long DAY = KpiDays.TICKS_PER_DAY;
    private static final Map<PriorityClass, Long> TARGETS = Map.of(PriorityClass.HIGH, 2400L, PriorityClass.NORMAL, 6000L);

    private static KpiReport.Series of(final List<KpiReport.Series> all, final KpiReport.Kpi k)
    {
        return all.stream().filter(s -> s.kpi() == k).findFirst().orElseThrow();
    }

    @Test
    void leadTimesAndOnTimeRatePerDay()
    {
        final long now = 10 * DAY + 100;
        final List<KpiWindow.Sample> samples = List.of(
            new KpiWindow.Sample(10 * DAY + 10, 2000, PriorityClass.HIGH, false),   // on time (2000 <= 2400)
            new KpiWindow.Sample(10 * DAY + 20, 3000, PriorityClass.HIGH, false),   // late
            new KpiWindow.Sample(10 * DAY + 30, 4000, PriorityClass.NORMAL, false), // on time
            new KpiWindow.Sample(10 * DAY + 40, 0, PriorityClass.NORMAL, true),     // failed: not counted
            new KpiWindow.Sample(9 * DAY + 5, 600, PriorityClass.LOW, false));      // yesterday, no target
        final List<KpiReport.Series> r = KpiReport.build(samples, new KpiDays(), now, TARGETS);

        // Today: leads 2000, 3000, 4000 ticks -> mean 3000 ticks = 150 s; p90 = sorted[ceil(2.7)-1] = 4000 = 200 s.
        assertEquals(150.0, of(r, KpiReport.Kpi.LEAD_MEAN).today(), 1e-9);
        assertEquals(200.0, of(r, KpiReport.Kpi.LEAD_P90).today(), 1e-9);
        assertEquals(200.0 / 3, of(r, KpiReport.Kpi.ON_TIME).today(), 1e-9);
        // Yesterday is the 6th of 7 values; the days before have no data.
        assertEquals(30.0, of(r, KpiReport.Kpi.LEAD_MEAN).days()[5], 1e-9);
        assertTrue(Double.isNaN(of(r, KpiReport.Kpi.LEAD_MEAN).days()[0]));
    }

    @Test
    void countersBecomeUtilizationDistanceFillAndBacklog()
    {
        final long now = 3 * DAY + 50;
        final KpiDays days = new KpiDays();
        days.sampleCourier(now, 100, true, true, 20, 0.5);
        days.sampleCourier(now, 100, true, false, 10, 0.5);
        days.sampleCourier(now, 100, false, false, 500, 0.5); // asleep; and a 500-block jump is a teleport
        days.addStacks(now, 6);
        days.setFill(now, 30, 120);
        days.setBacklog(now, new int[] {1, 2, 3, 4});
        days.addStockouts(now, 2);
        days.addDiscrepancy(now, -5);

        final List<KpiReport.Series> r = KpiReport.build(List.of(), days, now, TARGETS);
        assertEquals(50.0, of(r, KpiReport.Kpi.UTILIZATION).today(), 1e-9);      // 100 busy / 200 awake
        assertEquals(5.0, of(r, KpiReport.Kpi.DISTANCE_PER_STACK).today(), 1e-9); // 30 blocks / 6 stacks
        assertEquals(25.0, of(r, KpiReport.Kpi.FILL).today(), 1e-9);
        assertEquals(10.0, of(r, KpiReport.Kpi.BACKLOG).today(), 1e-9);
        assertEquals(2.0, of(r, KpiReport.Kpi.STOCKOUTS).today(), 1e-9);
        assertEquals(5.0, of(r, KpiReport.Kpi.DISCREPANCIES).today(), 1e-9);
    }

    @Test
    void oldDaysAreDropped()
    {
        final KpiDays days = new KpiDays();
        days.addStacks(0, 1);
        days.addStacks(KpiDays.DAYS * DAY, 1);
        assertEquals(1, days.all().size());
    }

    @Test
    void sparklineScalesToTheMaximumAndLeavesGaps()
    {
        assertEquals("▁▅█ ", KpiReport.sparkline(new double[] {0, 5, 10, Double.NaN}));
        assertEquals("▁▁", KpiReport.sparkline(new double[] {0, 0}));
    }

    @Test
    void etaIsTheMedianMinusTheWaitAndPrefersTheDistrict()
    {
        final long now = 1000;
        final List<KpiWindow.Sample> samples = List.of(
            new KpiWindow.Sample(900, 400, PriorityClass.HIGH, false, 1L),
            new KpiWindow.Sample(900, 600, PriorityClass.HIGH, false, 1L),
            new KpiWindow.Sample(900, 2000, PriorityClass.HIGH, false, 2L),
            new KpiWindow.Sample(900, 9000, PriorityClass.NORMAL, false, 1L));
        // All High: 400, 600, 2000 -> median 600; waited 100 -> 500.
        assertEquals(500, KpiReport.eta(samples, PriorityClass.HIGH, 100, now, 10_000, null, 1));
        // Only hut 1 (2 samples, enough): 400, 600 -> nearest-rank median sorted[0] = 400.
        assertEquals(400, KpiReport.expectedLead(samples, PriorityClass.HIGH, now, 10_000, h -> h == 1L, 2));
        // Too few local samples -> colony-wide.
        assertEquals(600, KpiReport.expectedLead(samples, PriorityClass.HIGH, now, 10_000, h -> h == 2L, 2));
        assertEquals(-1, KpiReport.eta(samples, PriorityClass.LOW, 0, now, 10_000, null, 1));
        assertEquals(0, KpiReport.eta(samples, PriorityClass.HIGH, 5000, now, 10_000, null, 1));
    }
}
