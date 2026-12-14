package com.aexm.colonyfreight.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PassProfileTest
{
    private static final int N = PassProfile.Section.values().length;

    @BeforeEach
    void reset()
    {
        PassProfile.reset();
    }

    private static long[] sections(final PassProfile.Section s, final long nanos)
    {
        final long[] out = new long[N];
        out[s.ordinal()] = nanos;
        return out;
    }

    @Test
    void percentileIsNearestRank()
    {
        final long[] sorted = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        assertEquals(5, PassProfile.percentile(sorted, 50));
        assertEquals(9, PassProfile.percentile(sorted, 90));
        assertEquals(10, PassProfile.percentile(sorted, 99));
        assertEquals(0, PassProfile.percentile(new long[0], 50));
    }

    @Test
    void summaryCountsBudgetGcAndWarmup()
    {
        // The first visit is slow (JIT warm-up), one later visit overlaps a GC, the rest take 0.5 ms.
        PassProfile.record(30_000_000L, false, sections(PassProfile.Section.SOLVE, 30_000_000L));
        for (int i = 0; i < PassProfile.WARMUP + 10; i++)
        {
            PassProfile.record(500_000L, false, sections(PassProfile.Section.CLASSIFY, 400_000L));
        }
        PassProfile.record(20_000_000L, true, sections(PassProfile.Section.BOARD, 20_000_000L));

        final Map<String, Object> s = PassProfile.summary(1_000_000L);
        assertEquals(PassProfile.WARMUP + 12, s.get("visits"));
        assertEquals(30.0, s.get("maxMs"));
        assertEquals(20.0, s.get("maxAfterWarmupMs"), "the warm-up visit is left out");
        assertEquals(30.0, s.get("maxWithoutGcMs"), "the GC visit is left out");
        assertEquals(1, s.get("visitsDuringGc"));
        assertEquals(2, s.get("visitsOverBudget"));
        assertEquals(0.5, s.get("p50Ms"));

        @SuppressWarnings("unchecked") final Map<String, Map<String, Double>> sec = (Map<String, Map<String, Double>>) s.get("sections");
        assertEquals(List.of("solve", "board", "classify"), List.copyOf(sec.keySet()), "slowest maximum first, unused sections left out");
        assertEquals(0.4, sec.get("classify").get("maxMs"));
    }

    @Test
    void markOutsideAVisitIsIgnoredAndEmptyVisitsAreNotCounted()
    {
        PassProfile.mark(PassProfile.Section.SOLVE);
        PassProfile.begin();
        PassProfile.end();
        assertEquals(0, PassProfile.summary(1_000_000L).get("visits"));

        PassProfile.begin();
        busyWait(200_000L);
        PassProfile.mark(PassProfile.Section.STOCK);
        PassProfile.end();
        final Map<String, Object> s = PassProfile.summary(1_000_000L);
        assertEquals(1, s.get("visits"));
        assertTrue((Double) s.get("maxMs") >= 0.2);
    }

    private static void busyWait(final long nanos)
    {
        final long until = System.nanoTime() + nanos;
        while (System.nanoTime() < until)
        {
            Thread.onSpinWait();
        }
    }
}
