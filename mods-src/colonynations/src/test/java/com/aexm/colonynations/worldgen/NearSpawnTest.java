package com.aexm.colonynations.worldgen;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The near-spawn settlement's geometry (docs/17-founding-sites.md section 17.6). */
class NearSpawnTest
{
    @Test
    void orderIsARotationOfTheFourDirectionsAndStableForASeed()
    {
        for (long seed = -5; seed < 50; seed++)
        {
            final int[] o = NearSpawn.order(seed);
            assertEquals(4, o.length);
            for (int i = 0; i < 4; i++)
            {
                assertEquals((o[0] + i) % 4, o[i], "rotation for seed " + seed);
            }
            assertArrayEquals(o, NearSpawn.order(seed));
        }
    }

    @Test
    void ordersDifferAcrossSeeds()
    {
        final boolean[] starts = new boolean[4];
        for (long seed = 0; seed < 200; seed++)
        {
            starts[NearSpawn.order(seed)[0]] = true;
        }
        assertTrue(starts[0] && starts[1] && starts[2] && starts[3], Arrays.toString(starts));
    }

    @Test
    void plannedSpotIsHalfWayAlongTheBandInEachDirection()
    {
        assertArrayEquals(new int[] {100, 20 - 750}, NearSpawn.planned(100, 20, 0, 300, 1200)); // north = -z
        assertArrayEquals(new int[] {100 + 750, 20}, NearSpawn.planned(100, 20, 1, 300, 1200)); // east = +x
        assertArrayEquals(new int[] {100, 20 + 750}, NearSpawn.planned(100, 20, 2, 300, 1200)); // south = +z
        assertArrayEquals(new int[] {100 - 750, 20}, NearSpawn.planned(100, 20, 3, 300, 1200)); // west = -x
        for (int dir = 0; dir < 4; dir++)
        {
            final int[] p = NearSpawn.planned(100, 20, dir, 300, 1200);
            assertTrue(NearSpawn.inCone(100, 20, dir, 300, 1200, p[0], p[1]));
        }
    }

    @Test
    void shiftReachesBothEndsOfTheBand()
    {
        assertEquals(450, NearSpawn.shift(300, 1200));
        assertTrue(750 - NearSpawn.shift(300, 1200) <= 300);
        assertTrue(750 + NearSpawn.shift(300, 1200) >= 1200);
        assertEquals(0, NearSpawn.shift(500, 400));
    }

    @Test
    void coneKeepsTheTownInTheBandAndClearlyInItsDirection()
    {
        // East of spawn (0, 0).
        assertTrue(NearSpawn.inCone(0, 0, 1, 300, 1200, 300, 0));
        assertTrue(NearSpawn.inCone(0, 0, 1, 300, 1200, 1200, 0));
        assertFalse(NearSpawn.inCone(0, 0, 1, 300, 1200, 299, 0), "too close");
        assertFalse(NearSpawn.inCone(0, 0, 1, 300, 1200, 1201, 0), "too far");
        assertTrue(NearSpawn.inCone(0, 0, 1, 300, 1200, 600, 300), "side = half of along");
        assertFalse(NearSpawn.inCone(0, 0, 1, 300, 1200, 600, 301), "north-east, not east");
        assertFalse(NearSpawn.inCone(0, 0, 1, 300, 1200, -600, 0), "west is not east");
        // North is -z.
        assertTrue(NearSpawn.inCone(0, 0, 0, 300, 1200, 0, -700));
        assertFalse(NearSpawn.inCone(0, 0, 0, 300, 1200, 0, 700));
    }

    @Test
    void rollsDifferByDirection()
    {
        final long a = NearSpawn.roll(42L, 0);
        for (int dir = 1; dir < 4; dir++)
        {
            assertTrue(a != NearSpawn.roll(42L, dir));
        }
    }
}
