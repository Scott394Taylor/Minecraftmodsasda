package com.aexm.colonynations.settlement;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutTest
{
    @Test
    void candidatesAreNearestFirstAndSkipTheCentre()
    {
        final List<int[]> c = Layout.candidates(100, 200, 16);
        assertEquals(8, Math.abs(c.get(0)[0] - 100) + Math.abs(c.get(0)[1] - 200), "first ring is 8 blocks out");
        for (final int[] o : c)
        {
            assertFalse(o[0] == 100 && o[1] == 200);
            assertTrue((o[0] - 100) * (o[0] - 100) + (o[1] - 200) * (o[1] - 200) <= 16 * 16);
        }
        // 8-block grid -16..16: 25 points, minus the centre, the 4 corners (22.6 out) and the 8 at (16, 8)-like
        // offsets (17.9 out) = 12
        assertEquals(12, c.size());
    }

    @Test
    void boxesOverlapIncludingEdges()
    {
        final Layout.Box a = Layout.Box.of(10, 10, 0, 0);
        assertEquals(new Layout.Box(0, 0, 10, 10), a);
        assertTrue(a.overlaps(new Layout.Box(10, 10, 20, 20)));
        assertFalse(a.overlaps(new Layout.Box(11, 0, 20, 10)));
        // 7x5 blueprint centred on (0,0): minX = 0 - 3 = -3, minZ = -2
        assertEquals(new Layout.Box(-3, -2, 3, 2), Layout.Box.around(0, 0, 7, 5, 0));
        assertEquals(new Layout.Box(-6, -5, 6, 5), Layout.Box.around(0, 0, 7, 5, 3));
    }

    /** Worked example (docs/11-phase-2.md): a 21x21 Town Hall at the centre, a 9x9 house goes to the nearest free plot. */
    @Test
    void workedExampleNextToTheTownHall()
    {
        final List<Layout.Box> taken = new ArrayList<>();
        taken.add(Layout.Box.around(0, 0, 21, 21, 0));          // -10..10
        final int[] first = Layout.place(0, 0, 64, 9, 9, taken, c -> true);
        assertNotNull(first);
        // needs |x| >= 10 + 3 + 4 + 1 = 18 on one axis (house half-size 4, margin 3): the nearest grid point is 24 out
        assertEquals(24, Math.max(Math.abs(first[0]), Math.abs(first[1])));
        assertEquals(0, Math.min(Math.abs(first[0]), Math.abs(first[1])));
        assertEquals(2, taken.size());
        final int[] second = Layout.place(0, 0, 64, 9, 9, taken, c -> true);
        assertNotNull(second);
        assertFalse(first[0] == second[0] && first[1] == second[1]);
        assertFalse(Layout.Box.around(second[0], second[1], 9, 9, 3).overlaps(taken.get(1)));
    }

    @Test
    void worldCheckAndFullTown()
    {
        final List<Layout.Box> taken = new ArrayList<>();
        assertNull(Layout.place(0, 0, 32, 9, 9, taken, c -> false));
        assertTrue(taken.isEmpty());
        final int[] east = Layout.place(0, 0, 32, 9, 9, taken, c -> c[0] > 0);
        assertNotNull(east);
        assertTrue(east[0] > 0);
        assertArrayEquals(new int[] {8, 0}, east);
    }
}
