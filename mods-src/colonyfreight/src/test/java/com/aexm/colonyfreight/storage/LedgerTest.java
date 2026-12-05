package com.aexm.colonyfreight.storage;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LedgerTest
{
    private static Ledger.Entry out(final long tick, final String item, final int qty)
    {
        return new Ledger.Entry(tick, Ledger.Kind.OUT, item, qty, 1L, 2L, "t" + tick, 7);
    }

    @Test
    void ringBufferKeepsNewestEntries()
    {
        final Ledger l = new Ledger(3);
        for (int i = 1; i <= 5; i++)
        {
            l.add(out(i, "minecraft:stone", 1));
        }
        assertEquals(3, l.size());
        assertEquals(5, l.latest(1).get(0).tick());
        assertEquals(3, l.latest(10).get(2).tick());
    }

    @Test
    void pruneDropsOldEntries()
    {
        final Ledger l = new Ledger(100);
        l.add(out(100, "a", 1));
        l.add(out(5000, "a", 1));
        l.prune(6000, 2000);
        assertEquals(1, l.size());
    }

    @Test
    void picksAndQuantitiesCountOnlyWarehouseOutflow()
    {
        final Ledger l = new Ledger(100);
        l.add(out(10, "a", 64));
        l.add(out(20, "a", 32));
        l.add(out(30, "b", 5));
        l.add(new Ledger.Entry(40, Ledger.Kind.MOVE, "a", 64, 3L, 4L, "m", 7));
        l.add(new Ledger.Entry(50, Ledger.Kind.COUNT, "a", -64, 0L, 0L, "", -1));
        assertEquals(Map.of("a", 2, "b", 1), l.picksSince(0));
        assertEquals(Map.of("a", 32, "b", 5), l.outQtySince(10));
    }
}
