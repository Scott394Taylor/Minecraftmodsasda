package com.aexm.colonyrelations.core.romance;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** A date in progress survives save and reload as one colony note (single-player audit SP-4, D50). */
class DateNoteTest
{
    @Test
    void aPlacedDateComesBackWhole()
    {
        final String note = DateNote.encode(12, 4321L, List.of("family", "work", "dreams", "food"), List.of("work"), 123456789L, "tavern", true);
        assertArrayEquals(new Object[] {12, 4321L, List.of("family", "work", "dreams", "food"), List.of("work"), 123456789L, "tavern", true},
            DateNote.decode(note));
    }

    @Test
    void aDateNotYetPlacedHasNoSpot()
    {
        final String note = DateNote.encode(3, 0L, List.of("a", "b"), List.of(), null, "", false);
        assertArrayEquals(new Object[] {3, 0L, List.of("a", "b"), List.of(), null, "", false}, DateNote.decode(note));
    }

    @Test
    void somethingElseIsNotADate()
    {
        assertNull(DateNote.decode(null));
        assertNull(DateNote.decode(""));
        assertNull(DateNote.decode("x;1;a;b;-;;0"));
        assertNull(DateNote.decode("1;2;a;b;-;;0;extra"));
    }
}
