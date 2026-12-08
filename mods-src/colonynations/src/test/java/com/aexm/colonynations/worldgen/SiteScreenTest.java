package com.aexm.colonynations.worldgen;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SiteScreenTest
{
    private static final SiteScreen.Params P = SiteScreen.Params.defaults(0.15, 3.5);

    private static SiteScreen.Sample land(final int h)
    {
        return new SiteScreen.Sample(h, h);
    }

    @Test
    void flatDryLandPassesWhereItIsPlanned()
    {
        final SiteScreen.Result r = SiteScreen.search((x, z) -> land(70), 1000, 2000, P, null);
        assertNotNull(r.best());
        assertFalse(r.moved());
        assertEquals(1000, r.best().x());
        assertEquals(2000, r.best().z());
        assertEquals(0.0, r.best().water());
        assertEquals(0.0, r.best().roughness());
        // A 96 x 96 square snapped to a 24-block grid: 5 or 6 columns a side.
        assertTrue(r.samples() >= 25 && r.samples() <= 36, "samples " + r.samples());
    }

    @Test
    void aLakeMovesTheSiteToTheNearestDryLand()
    {
        // Water (surface 62 over a floor of 50) west of x = 1100, dry land at 70 east of it.
        final SiteScreen.Sampler s = (x, z) -> x < 1100 ? new SiteScreen.Sample(62, 50) : land(70);
        final SiteScreen.Result r = SiteScreen.search(s, 1000, 0, P, null);
        assertNotNull(r.best(), "reason " + r.reason());
        assertTrue(r.moved());
        assertEquals("water", r.planned().problem(P));
        assertTrue(r.best().x() - P.radius() >= 1100 - P.step(), "square must reach dry land only, centre " + r.best().x());
        assertTrue(r.best().water() <= P.maxWater());
        // Nearest first: no passing candidate is nearer than the one chosen.
        final long chosen = (long) (r.best().x() - 1000) * (r.best().x() - 1000) + (long) r.best().z() * r.best().z();
        for (final int[] o : SiteScreen.offsets(P.maxShift(), P.shiftStep()))
        {
            if ((long) o[0] * o[0] + (long) o[1] * o[1] >= chosen)
            {
                break;
            }
            assertTrue(1000 + o[0] - P.radius() < 1100, "a nearer dry candidate was skipped at " + o[0] + " " + o[1]);
        }
    }

    @Test
    void anOceanFindsNothingAndSaysWater()
    {
        final SiteScreen.Result r = SiteScreen.search((x, z) -> new SiteScreen.Sample(62, 40), 0, 0, P.withShift(96), null);
        assertNull(r.best());
        assertEquals("water", r.reason());
    }

    @Test
    void mountainsFindNothingAndSayTerrain()
    {
        // A ridge every 24 blocks: 70 and 90 alternating, standard deviation about 10.
        final SiteScreen.Sampler s = (x, z) -> land(Math.floorMod(Math.floorDiv(x, 24) + Math.floorDiv(z, 24), 2) == 0 ? 70 : 90);
        final SiteScreen.Result r = SiteScreen.search(s, 0, 0, P.withShift(96), null);
        assertNull(r.best());
        assertEquals("terrain", r.reason());
        assertTrue(r.planned().roughness() > 9 && r.planned().roughness() < 11, "roughness " + r.planned().roughness());
    }

    @Test
    void eachColumnIsAskedOnceAndTheBudgetHolds()
    {
        final AtomicInteger calls = new AtomicInteger();
        final SiteScreen.Sampler s = (x, z) -> {
            calls.incrementAndGet();
            return new SiteScreen.Sample(62, 40);
        };
        final SiteScreen.Params small = new SiteScreen.Params(48, 24, 0.15, 3.5, 240, 48, 120);
        final SiteScreen.Result r = SiteScreen.search(s, 0, 0, small, null);
        assertNull(r.best());
        assertEquals(calls.get(), r.samples());
        assertTrue(r.samples() <= 120, "samples " + r.samples());
        assertTrue(r.candidates() > 1, "candidates " + r.candidates());
    }

    @Test
    void refusedSpotsAreSkippedButThePlannedSpotIsAlwaysJudged()
    {
        // Everything is fine, but the caller allows only spots with x >= 96 (another settlement to the west).
        final SiteScreen.Result r = SiteScreen.search((x, z) -> land(64), 0, 0, P, (x, z) -> x >= 96);
        assertNotNull(r.best());
        assertNotNull(r.planned());
        assertTrue(r.planned().ok());
        assertTrue(r.best().x() >= 96);
        assertEquals(96, r.best().x());
        assertEquals(0, r.best().z());
    }

    @Test
    void offsetsAreNearestFirstAndWithinTheRadius()
    {
        final List<int[]> o = SiteScreen.offsets(240, 48);
        assertArrayEquals(new int[] {0, 0}, o.get(0));
        long last = -1;
        for (final int[] p : o)
        {
            final long d = (long) p[0] * p[0] + (long) p[1] * p[1];
            assertTrue(d >= last);
            assertTrue(d <= 240L * 240L);
            last = d;
        }
        assertEquals(81, o.size());
    }

    @Test
    void aFailingSamplerThrowsToTheCaller()
    {
        assertThrows(IllegalStateException.class, () -> SiteScreen.search((x, z) -> {
            throw new IllegalStateException("generator");
        }, 0, 0, P, null));
    }
}
