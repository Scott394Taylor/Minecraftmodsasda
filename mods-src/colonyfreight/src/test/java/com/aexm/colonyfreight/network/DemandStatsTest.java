package com.aexm.colonyfreight.network;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DemandStatsTest
{
    private static final long DAY = DemandStats.TICKS_PER_DAY;

    @Test
    void meanAndSigmaOverThreeDays()
    {
        final long now = 10 * DAY;
        // Day buckets (counted back from now): 320, 192, 256 -> mean 256, population sigma sqrt(((64^2)*2)/3)
        final List<DemandStats.Sample> s = List.of(
            new DemandStats.Sample(now - 100, 320),
            new DemandStats.Sample(now - DAY - 100, 192),
            new DemandStats.Sample(now - 2 * DAY - 100, 128),
            new DemandStats.Sample(now - 2 * DAY - 200, 128),
            new DemandStats.Sample(now - 3 * DAY - 1, 9999));
        final DemandStats.Demand d = DemandStats.of(s, now, 0, 3);
        assertEquals(256, d.perDay(), 1e-9);
        assertEquals(Math.sqrt(64.0 * 64 * 2 / 3), d.sigma(), 1e-9);
    }

    @Test
    void youngHistoryCountsOnlyObservedDays()
    {
        final long now = 5 * DAY;
        final DemandStats.Demand d = DemandStats.of(List.of(new DemandStats.Sample(now - 10, 100)), now, now - DAY / 2, 3);
        assertEquals(100, d.perDay(), 1e-9);
        assertEquals(0, d.sigma(), 1e-9);
    }

    @Test
    void noSamplesMeansNoDemand()
    {
        assertEquals(DemandStats.Demand.NONE, DemandStats.of(List.of(), 100, 0, 3));
    }
}
