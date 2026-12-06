package com.aexm.colonyfreight.network;

import com.aexm.colonyfreight.storage.Ledger;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Phase 6 Network Map: projection and heat lines (docs/04). */
class NetworkMapTest
{
    @Test
    void projectionKeepsTheAspectAndCentres()
    {
        final MapProjection p = MapProjection.fit(0, 0, 200, 100, 164, 104, 4, 32);
        // scale = min(156 / 200, 96 / 100) = 0.78
        assertEquals(0.78, p.scale(), 1e-9);
        assertEquals(4, p.px(0));
        assertEquals(160, p.px(200));
        assertEquals(13, p.py(0));   // (0 - 50) * 0.78 + 52 = 13
        assertEquals(91, p.py(100));
    }

    @Test
    void tinyColoniesAreNotBlownUp()
    {
        final MapProjection p = MapProjection.fit(0, 0, 4, 4, 164, 104, 4, 64);
        assertEquals(96.0 / 64, p.scale(), 1e-9);
    }

    @Test
    void heatLinesCountDeliveriesBetweenTwoPlaces()
    {
        final List<Ledger.Entry> entries = List.of(
            new Ledger.Entry(100, Ledger.Kind.OUT, "a", 1, 1L, 2L, "t1", 5),
            new Ledger.Entry(110, Ledger.Kind.OUT, "b", 1, 1L, 2L, "t2", 5),
            new Ledger.Entry(120, Ledger.Kind.MOVE, "c", 1, 3L, 2L, "t3", 5),
            new Ledger.Entry(130, Ledger.Kind.IN, "d", 1, 0L, 4L, "dock", -1),
            new Ledger.Entry(10, Ledger.Kind.OUT, "e", 1, 3L, 2L, "old", 5));
        final List<TrafficMap.Line> lines = TrafficMap.lines(entries, 50, 10);
        assertEquals(2, lines.size());
        assertEquals(new TrafficMap.Line(1L, 2L, 2), lines.get(0));
        assertEquals(new TrafficMap.Line(3L, 2L, 1), lines.get(1));
        assertEquals(1, TrafficMap.lines(entries, 50, 1).size());
        assertEquals(3, TrafficMap.weight(10, 10));
        assertEquals(2, TrafficMap.weight(5, 10));
        assertEquals(1, TrafficMap.weight(3, 10));
    }
}
