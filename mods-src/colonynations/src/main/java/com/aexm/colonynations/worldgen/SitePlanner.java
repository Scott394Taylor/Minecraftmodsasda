package com.aexm.colonynations.worldgen;

import com.aexm.colonynations.util.Rng;

import java.util.SplittableRandom;

/**
 * Deterministic settlement sites (spec A3, docs/02 "Spawning"). The world is cut into square regions
 * ({@code regionSize}, default 1500 blocks, Scott's spec default). Each region holds at most one site whose
 * position comes only from the world seed and the region coordinates, so:
 * <ul>
 *     <li>no chunk is generated or loaded to plan a site (biomes are read from the generator, docs/00 section 7);</li>
 *     <li>the same seed always gives the same map, whatever order regions are explored in;</li>
 *     <li>sites stay at least {@code minSettlementDistance} apart: of two sites too close, the one with the lower
 *         hash wins (both regions compute the same answer).</li>
 * </ul>
 * Pure Java, unit tested.
 */
public final class SitePlanner
{
    public record Settings(int regionSize, double density, int minSpawnDistance, int margin, int minSettlementDistance)
    {
        public static Settings defaults()
        {
            return new Settings(1500, 1.0, 1000, 150, 600);
        }
    }

    /** A planned site. {@code roll} seeds every later random choice for it (culture, nation, names). */
    public record Site(int regionX, int regionZ, int x, int z, long roll)
    {
        public String regionKey(final String dimension)
        {
            return SitePlanner.regionKey(dimension, regionX, regionZ);
        }
    }

    private final long seed;
    private final Settings settings;

    public SitePlanner(final long seed, final Settings settings)
    {
        this.seed = seed;
        this.settings = settings;
    }

    public Settings settings()
    {
        return settings;
    }

    public static String regionKey(final String dimension, final int rx, final int rz)
    {
        return dimension + "|" + rx + "|" + rz;
    }

    public static int regionOf(final int blockCoord, final int regionSize)
    {
        return Math.floorDiv(blockCoord, regionSize);
    }

    /** The region's raw candidate, ignoring neighbours and spawn distance. Null if the density roll fails. */
    Site raw(final int rx, final int rz)
    {
        final SplittableRandom rng = Rng.forKey(seed, rx, rz, "colonynations:site");
        if (rng.nextDouble() >= settings.density())
        {
            return null;
        }
        final int size = settings.regionSize();
        final int span = Math.max(1, size - 2 * settings.margin());
        final int x = rx * size + settings.margin() + rng.nextInt(span);
        final int z = rz * size + settings.margin() + rng.nextInt(span);
        return new Site(rx, rz, x, z, rng.nextLong());
    }

    /** The site of a region after the spawn-distance and neighbour rules, or null. */
    public Site site(final int rx, final int rz)
    {
        final Site s = raw(rx, rz);
        if (s == null)
        {
            return null;
        }
        final long dSpawn = (long) s.x() * s.x() + (long) s.z() * s.z();
        if (dSpawn < (long) settings.minSpawnDistance() * settings.minSpawnDistance())
        {
            return null;
        }
        final long min = (long) settings.minSettlementDistance() * settings.minSettlementDistance();
        for (int dx = -1; dx <= 1; dx++)
        {
            for (int dz = -1; dz <= 1; dz++)
            {
                if (dx == 0 && dz == 0)
                {
                    continue;
                }
                final Site n = raw(rx + dx, rz + dz);
                if (n == null)
                {
                    continue;
                }
                final long ddx = n.x() - s.x();
                final long ddz = n.z() - s.z();
                if (ddx * ddx + ddz * ddz < min && Long.compareUnsigned(n.roll(), s.roll()) < 0)
                {
                    return null;
                }
            }
        }
        return s;
    }
}
