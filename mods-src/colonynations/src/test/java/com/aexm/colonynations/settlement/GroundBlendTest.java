package com.aexm.colonynations.settlement;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ground blending around founded buildings (docs/17-founding-sites.md section 17.3 item 3). */
class GroundBlendTest
{
    private static final int APRON = 8;
    private static final GroundBlend.Pad PAD = new GroundBlend.Pad(0, 0, 9, 9, 64);

    @Test
    void flatGroundIsLeftAsItIs()
    {
        for (final long k : GroundBlend.columns(List.of(PAD), APRON))
        {
            assertEquals(64, GroundBlend.target(List.of(PAD), APRON, 1, GroundBlend.x(k), GroundBlend.z(k), 64));
        }
    }

    @Test
    void aHillBesideThePadIsCutToAOneInOneSlopeThatMeetsTheHill()
    {
        // The ground rises 3 blocks per block east of the footprint (x = 10 is the ring).
        int last = 64;
        for (int x = 10; x <= 10 + APRON; x++)
        {
            final int natural = 64 + 3 * (x - 9);
            final int t = GroundBlend.target(List.of(PAD), APRON, 1, x, 5, natural);
            assertEquals(Math.min(natural, 64 + (x - 10)), t, "x " + x);
            assertTrue(t - last <= 1, "no step over one block at x " + x);
            last = t;
        }
        // The ring is flat at the pad's height whatever the ground.
        assertEquals(64, GroundBlend.target(List.of(PAD), APRON, 1, 10, 5, 90));
        assertEquals(64, GroundBlend.target(List.of(PAD), APRON, 1, -1, -1, 40));
    }

    @Test
    void aDropBesideThePadIsFilledToASlope()
    {
        for (int d = 1; d <= APRON; d++)
        {
            assertEquals(64 - d, GroundBlend.target(List.of(PAD), APRON, 1, -1 - d, 5, 50), "distance " + d);
        }
    }

    @Test
    void groundOutsideTheApronIsNotTouchedAndNotListed()
    {
        final Set<Long> cols = GroundBlend.columns(List.of(PAD), APRON);
        assertEquals((10 + 2 * (1 + APRON)) * (10 + 2 * (1 + APRON)), cols.size());
        assertFalse(cols.contains(GroundBlend.key(10 + APRON + 1, 5)));
        assertEquals(99, GroundBlend.target(List.of(PAD), APRON, 1, 10 + APRON + 1, 5, 99));
    }

    @Test
    void twoPadsShareAColumnThatFitsBothSlopes()
    {
        final GroundBlend.Pad east = new GroundBlend.Pad(16, 0, 25, 9, 67);
        // x = 13: 3 from PAD's ring (x 10), 2 from east's ring (x 15): bands 61..67 and 65..69 overlap in 65..67.
        assertEquals(65, GroundBlend.target(List.of(PAD, east), APRON, 1, 13, 5, 50));
        assertEquals(67, GroundBlend.target(List.of(PAD, east), APRON, 1, 13, 5, 80));
        assertEquals(66, GroundBlend.target(List.of(PAD, east), APRON, 1, 13, 5, 66));
    }

    @Test
    void padsTooFarApartInHeightFollowTheNearerOne()
    {
        final GroundBlend.Pad high = new GroundBlend.Pad(14, 0, 23, 9, 80);
        // x = 11: 1 from PAD's ring, 2 from high's ring (x 13): bands 63..65 and 78..82 do not overlap: PAD wins.
        assertEquals(65, GroundBlend.target(List.of(PAD, high), APRON, 1, 11, 5, 70));
        // x = 12: 1 from high's ring: high wins.
        assertEquals(79, GroundBlend.target(List.of(PAD, high), APRON, 1, 12, 5, 70));
    }

    @Test
    void keysRoundTripNegativeCoordinates()
    {
        for (final int[] c : new int[][] {{0, 0}, {-1, -1}, {123456, -654321}, {-30000000, 30000000}})
        {
            final long k = GroundBlend.key(c[0], c[1]);
            assertEquals(c[0], GroundBlend.x(k));
            assertEquals(c[1], GroundBlend.z(k));
        }
    }

    @Test
    void outsideNeighboursAreTheColumnsNotWorked()
    {
        final Set<Long> cols = GroundBlend.columns(List.of(PAD), 0);
        assertEquals(0, GroundBlend.outside(cols, 5, 5).size());
        assertEquals(1, GroundBlend.outside(cols, 10, 5).size());
        assertEquals(2, GroundBlend.outside(cols, 10, 10).size());
    }
}
