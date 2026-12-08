package com.aexm.colonynations.ledger.track;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackersTest
{
    @Test
    void atMostFiveValidDistinctPinsInOrder()
    {
        final Trackers t = new Trackers();
        assertFalse(t.pin("Bad:x"));
        assertFalse(t.pin("event:"));
        assertFalse(t.pin("event:a|b"));
        for (int i = 1; i <= Trackers.MAX; i++)
        {
            assertTrue(t.pin("event:e" + i));
        }
        assertFalse(t.pin("event:e1"));
        assertTrue(t.full());
        assertFalse(t.pin("event:e6"));
        assertTrue(t.unpin("event:e3"));
        assertTrue(t.pin("govevent:famine"));
        assertEquals(List.of("event:e1", "event:e2", "event:e4", "event:e5", "govevent:famine"), t.pins());
        assertEquals("govevent", Trackers.kind("govevent:famine"));
        assertEquals("famine", Trackers.entity("govevent:famine"));
    }

    @Test
    void restoreDropsInvalidRepeatsAndOverflow()
    {
        final Trackers t = new Trackers();
        t.restore(List.of("event:a", "event:a", "nope", "event:b", "event:c", "event:d", "event:e", "event:f"));
        assertEquals(List.of("event:a", "event:b", "event:c", "event:d", "event:e"), t.pins());
    }
}
