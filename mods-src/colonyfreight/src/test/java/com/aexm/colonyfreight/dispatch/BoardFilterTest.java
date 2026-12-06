package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 6 board filter and manual reassign order. */
class BoardFilterTest
{
    @Test
    void filtersByClassAndKind()
    {
        assertTrue(BoardFilter.ALL.matches("low", "pickup"));
        assertTrue(BoardFilter.HIGH.matches("high", "delivery"));
        assertFalse(BoardFilter.HIGH.matches("normal", "delivery"));
        assertTrue(BoardFilter.PICKUPS.matches("normal", "put_away"));
        assertFalse(BoardFilter.DELIVERIES.matches("normal", "pickup"));
        assertTrue(BoardFilter.DELIVERIES.matches("normal", "replenishment"));
        assertEquals(BoardFilter.ALL, BoardFilter.PICKUPS.next());
    }

    @Test
    void reassignCyclesThroughTheRoster()
    {
        assertEquals(9, BoardFilter.nextCourier(List.of(7, 4, 9), 7));
        assertEquals(4, BoardFilter.nextCourier(List.of(7, 4, 9), 9));
        assertEquals(4, BoardFilter.nextCourier(List.of(7, 4, 9), -1));
        assertEquals(-1, BoardFilter.nextCourier(List.of(7), 7));
        assertEquals(-1, BoardFilter.nextCourier(List.of(), -1));
    }
}
