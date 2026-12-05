package com.aexm.colonyfreight.storage;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 3 exit criterion "no double allocation across couriers", at the logic level. */
class ReservationBookTest
{
    @Test
    void secondCourierIsNotSentForTheSameStack()
    {
        final ReservationBook<String> book = new ReservationBook<>();
        // Rack holds 64 cobblestone; a courier already has a delivery of 48 queued from it.
        book.reserve("rackA|cobble", 48);
        assertEquals(16, book.available("rackA|cobble", 64));
        assertFalse(book.tryReserve("rackA|cobble", 32, 64), "32 more would need 80 from a rack holding 64");
        assertEquals(48, book.reserved("rackA|cobble"), "a refused reservation reserves nothing");
        assertTrue(book.tryReserve("rackA|cobble", 16, 64));
        assertEquals(0, book.available("rackA|cobble", 64));
    }

    @Test
    void keysAreIndependent()
    {
        final ReservationBook<String> book = new ReservationBook<>();
        assertTrue(book.tryReserve("rackA|cobble", 64, 64));
        assertTrue(book.tryReserve("rackB|cobble", 64, 64));
        assertTrue(book.tryReserve("rackA|dirt", 1, 1));
    }

    @Test
    void overReservationIsReportedNotFixed()
    {
        final ReservationBook<String> book = new ReservationBook<>();
        book.reserve("rackA|cobble", 48);
        book.reserve("rackA|cobble", 32);
        book.reserve("rackB|dirt", 10);
        final Map<String, Integer> over = book.overReserved(k -> k.startsWith("rackA") ? 64 : 10);
        assertEquals(Map.of("rackA|cobble", 16), over);
        assertEquals(80, book.reserved("rackA|cobble"));
    }
}
