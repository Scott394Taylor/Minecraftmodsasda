package com.aexm.colonynations.settlement;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ground blending around founded buildings (docs/17-founding-sites.md section 17.3 item 3; Scott, 2026-12-08: "I want
 * the terrain surrounding the settlements hut buildings to blend smoothly with the hut"). Each building stands on a pad:
 * its footprint plus a {@value #RING}-block walkway at the height of its ground layer. Around the pad, out to the apron
 * width, the ground is cut or filled to a slope of at most {@code slope} blocks of height per block of distance, so it
 * meets the natural ground without a cliff or a pit. Where two buildings' aprons meet, a column takes a height that
 * fits both slopes when one exists, else the nearer building's. Pure Java, unit tested; Materializer does the blocks.
 */
public final class GroundBlend
{
    /** Flat walkway around each footprint, at the pad's height. */
    public static final int RING = 1;

    private GroundBlend()
    {
    }

    /** A building's footprint (inclusive) and the y of its ground layer (the top block the building stands on). */
    public record Pad(int minX, int minZ, int maxX, int maxZ, int top)
    {
        /** Chebyshev distance from the footprint grown by the ring: 0 on the footprint or ring, 1 just outside. */
        public int distance(final int x, final int z)
        {
            final int dx = Math.max(0, Math.max(minX - RING - x, x - maxX - RING));
            final int dz = Math.max(0, Math.max(minZ - RING - z, z - maxZ - RING));
            return Math.max(dx, dz);
        }
    }

    public static long key(final int x, final int z)
    {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    public static int x(final long key)
    {
        return (int) (key >> 32);
    }

    public static int z(final long key)
    {
        return (int) key;
    }

    /** Every column on a pad, its ring or its apron, each once, pad by pad. */
    public static Set<Long> columns(final List<Pad> pads, final int apron)
    {
        final Set<Long> out = new LinkedHashSet<>();
        final int reach = RING + Math.max(0, apron);
        for (final Pad p : pads)
        {
            for (int x = p.minX() - reach; x <= p.maxX() + reach; x++)
            {
                for (int z = p.minZ() - reach; z <= p.maxZ() + reach; z++)
                {
                    out.add(key(x, z));
                }
            }
        }
        return out;
    }

    /**
     * The ground top a column should have, given its natural top {@code natural}: the pad's top on a footprint or ring;
     * in an apron, the natural top clamped to every nearby pad's slope band ({@code top +- distance * slope}); where the
     * bands of two pads do not overlap, the nearest pad's band; outside every apron, the natural top.
     */
    public static int target(final List<Pad> pads, final int apron, final int slope, final int x, final int z, final int natural)
    {
        long lo = Long.MIN_VALUE;
        long hi = Long.MAX_VALUE;
        Pad nearest = null;
        int nearestD = Integer.MAX_VALUE;
        for (final Pad p : pads)
        {
            final int d = p.distance(x, z);
            if (d == 0)
            {
                return p.top();
            }
            if (d > apron)
            {
                continue;
            }
            lo = Math.max(lo, p.top() - (long) d * slope);
            hi = Math.min(hi, p.top() + (long) d * slope);
            if (d < nearestD)
            {
                nearestD = d;
                nearest = p;
            }
        }
        if (nearest == null)
        {
            return natural;
        }
        if (lo > hi)
        {
            lo = nearest.top() - (long) nearestD * slope;
            hi = nearest.top() + (long) nearestD * slope;
        }
        return (int) Math.max(lo, Math.min(hi, natural));
    }

    /** The four horizontal neighbours of a column that are not in {@code worked}: where water could come in from. */
    public static List<long[]> outside(final Set<Long> worked, final int x, final int z)
    {
        final List<long[]> out = new ArrayList<>(4);
        final int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (final int[] s : steps)
        {
            if (!worked.contains(key(x + s[0], z + s[1])))
            {
                out.add(new long[] {x + s[0], z + s[1]});
            }
        }
        return out;
    }
}
