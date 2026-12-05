package com.aexm.colonynations.sim;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TimeSlicerTest
{
    @Test
    void takesAtMostPerTickAndDeduplicates()
    {
        final TimeSlicer t = new TimeSlicer();
        t.enqueueAll(List.of("a", "b", "c"));
        t.enqueueAll(List.of("b", "d"));
        assertEquals(4, t.pending());
        assertEquals(List.of("a", "b"), List.copyOf(t.take(2)));
        assertEquals(List.of("c", "d"), List.copyOf(t.take(5)));
        assertTrue(t.take(2).isEmpty());
    }
}
