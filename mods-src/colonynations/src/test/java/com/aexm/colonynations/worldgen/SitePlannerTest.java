package com.aexm.colonynations.worldgen;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SitePlannerTest
{
    @Test
    void sameSeedSameSitesInAnyOrder()
    {
        final SitePlanner a = new SitePlanner(42, SitePlanner.Settings.defaults());
        final SitePlanner b = new SitePlanner(42, SitePlanner.Settings.defaults());
        for (int rx = 5; rx >= -5; rx--)
        {
            for (int rz = -5; rz <= 5; rz++)
            {
                assertEquals(a.site(rx, rz), b.site(rx, rz));
            }
        }
        assertNotEquals(sites(new SitePlanner(42, SitePlanner.Settings.defaults()), 5), sites(new SitePlanner(43, SitePlanner.Settings.defaults()), 5));
    }

    static List<SitePlanner.Site> sites(final SitePlanner p, final int r)
    {
        final List<SitePlanner.Site> out = new ArrayList<>();
        for (int rx = -r; rx <= r; rx++)
        {
            for (int rz = -r; rz <= r; rz++)
            {
                final SitePlanner.Site s = p.site(rx, rz);
                if (s != null)
                {
                    out.add(s);
                }
            }
        }
        return out;
    }

    @Test
    void spacingSpawnDistanceAndRegionBounds()
    {
        for (long seed = 0; seed < 20; seed++)
        {
            final SitePlanner p = new SitePlanner(seed, SitePlanner.Settings.defaults());
            final List<SitePlanner.Site> all = sites(p, 6);
            assertTrue(all.size() > 100, "density 1.0 fills most of 169 regions: " + all.size());
            for (final SitePlanner.Site s : all)
            {
                assertTrue((long) s.x() * s.x() + (long) s.z() * s.z() >= 1000L * 1000, "1000 blocks from spawn");
                assertEquals(s.regionX(), SitePlanner.regionOf(s.x(), 1500));
                assertEquals(s.regionZ(), SitePlanner.regionOf(s.z(), 1500));
                for (final SitePlanner.Site o : all)
                {
                    if (o != s)
                    {
                        final long dx = o.x() - s.x();
                        final long dz = o.z() - s.z();
                        assertTrue(dx * dx + dz * dz >= 600L * 600, "sites at least 600 apart");
                    }
                }
            }
        }
    }

    @Test
    void densityScalesSiteCount()
    {
        final var half = new SitePlanner.Settings(1500, 0.5, 1000, 150, 600);
        final int full = sites(new SitePlanner(7, SitePlanner.Settings.defaults()), 8).size();
        final int some = sites(new SitePlanner(7, half), 8).size();
        assertTrue(some < full * 0.7 && some > full * 0.3, full + " vs " + some);
    }
}
