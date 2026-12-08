package com.aexm.colonynations.worldgen;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Flattening future town sites in new chunks (docs/17-founding-sites.md section 17.8). */
class SiteFlattenTest
{
    private static final SiteFlatten.Params P = new SiteFlatten.Params(40, 16, 1);
    private static final SiteFlatten.Site SITE = new SiteFlatten.Site(1000, -2000, 70);

    @AfterEach
    void reset()
    {
        SiteFlatten.publish(null);
    }

    @Test
    void theCoreKeepsWithinTheToleranceOfThePlannedHeight()
    {
        assertEquals(71, SiteFlatten.target(List.of(SITE), P, 1000, -2000, 78));
        assertEquals(69, SiteFlatten.target(List.of(SITE), P, 1010, -1990, 60));
        assertEquals(70, SiteFlatten.target(List.of(SITE), P, 1000, -1965, 70));
    }

    @Test
    void theApronSlopesOneBlockPerBlockToTheNaturalGround()
    {
        // Natural ground at 80, within MAX_CHANGE of every target.
        int last = SiteFlatten.target(List.of(SITE), P, 1040, -2000, 80);
        for (int x = 1041; x <= 1056; x++)
        {
            final int t = SiteFlatten.target(List.of(SITE), P, x, -2000, 80);
            assertTrue(t - last <= 1, "step at x " + x);
            assertEquals(Math.min(80, 70 + 1 + (x - 1040)), t, "x " + x);
            last = t;
        }
    }

    @Test
    void nothingChangesOutsideTheReach()
    {
        assertEquals(95, SiteFlatten.target(List.of(SITE), P, 1057, -2000, 95));
        assertEquals(40, SiteFlatten.target(List.of(SITE), P, 1000, -2060, 40));
    }

    @Test
    void aColumnMovesAtMostTwelveBlocks()
    {
        assertEquals(100 - SiteFlatten.MAX_CHANGE, SiteFlatten.target(List.of(SITE), P, 1000, -2000, 100));
        assertEquals(30 + SiteFlatten.MAX_CHANGE, SiteFlatten.target(List.of(SITE), P, 1000, -2000, 30));
    }

    @Test
    void touchingFindsTheChunksWithinReach()
    {
        // Reach 56: the site's own chunk, 3 and 4 chunks east (nearest columns 48 and 56 away), not 5 east (72 away).
        assertTrue(SiteFlatten.touches(SITE, P, 1000 >> 4, -2000 >> 4));
        assertTrue(SiteFlatten.touches(SITE, P, (1000 >> 4) + 3, -2000 >> 4));
        assertTrue(SiteFlatten.touches(SITE, P, (1000 >> 4) + 4, -2000 >> 4));
        assertFalse(SiteFlatten.touches(SITE, P, (1000 >> 4) + 5, -2000 >> 4));
        assertEquals(1, SiteFlatten.touching(List.of(SITE, new SiteFlatten.Site(5000, 5000, 64)), P, 1000 >> 4, -2000 >> 4).size());
    }

    @Test
    void theNearestSiteCounts()
    {
        final SiteFlatten.Site other = new SiteFlatten.Site(1100, -2000, 90);
        assertEquals(71, SiteFlatten.target(List.of(SITE, other), P, 1020, -2000, 80));
        assertEquals(89, SiteFlatten.target(List.of(SITE, other), P, 1080, -2000, 80));
    }

    @Test
    void theSnapshotIsReadByDimension()
    {
        assertNull(SiteFlatten.snapshot());
        SiteFlatten.publish(new SiteFlatten.Snapshot(Map.of("minecraft:overworld", List.of(SITE)), P));
        assertEquals(List.of(SITE), SiteFlatten.snapshot().in("minecraft:overworld"));
        assertEquals(List.of(), SiteFlatten.snapshot().in("minecraft:the_nether"));
    }
}
