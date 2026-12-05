package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KpiWindowTest
{
    @Test
    void docsWorkedExample()
    {
        final KpiWindow w = new KpiWindow(100);
        for (int i = 1; i <= 10; i++)
        {
            w.recordCompletion(1000, i * 100L, PriorityClass.NORMAL);
        }
        w.recordFailure(1000, PriorityClass.NORMAL);
        final KpiWindow.Summary s = w.summary(1000, 24000, null);
        assertEquals(10, s.completed());
        assertEquals(1, s.failed());
        assertEquals(550.0, s.meanLeadTicks(), 1e-9);
        assertEquals(900, s.p90LeadTicks());
    }

    @Test
    void windowAndFilter()
    {
        final KpiWindow w = new KpiWindow(100);
        w.recordCompletion(0, 50, PriorityClass.HIGH);
        w.recordCompletion(30_000, 70, PriorityClass.LOW);
        assertEquals(1, w.summary(30_000, 24_000, null).completed());
        assertEquals(0, w.summary(30_000, 24_000, PriorityClass.HIGH).completed());
        assertEquals(1, w.summary(30_000, 48_000, PriorityClass.HIGH).completed());
    }

    @Test
    void capacityDropsOldest()
    {
        final KpiWindow w = new KpiWindow(3);
        for (int i = 0; i < 5; i++)
        {
            w.recordCompletion(i, i, PriorityClass.NORMAL);
        }
        assertEquals(3, w.samples().size());
        assertEquals(2, w.samples().get(0).leadTicks());
    }

    @Test
    void percentileEdgeCases()
    {
        assertEquals(0, KpiWindow.percentile(List.of(), 0.9));
        assertEquals(7, KpiWindow.percentile(List.of(7L), 0.9));
    }
}
