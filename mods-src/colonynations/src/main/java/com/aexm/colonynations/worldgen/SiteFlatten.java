package com.aexm.colonynations.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Flattening future town sites in new chunks (docs/17-founding-sites.md section 17.8; Scott, 2026-12-08: "Fix it plus
 * a ground-levelling structure"). While a planned AI settlement is still abstract, chunks generated around its centre
 * get gentler ground: within {@code radius} blocks the ground stays within {@code tolerance} blocks of the site's
 * planned height; beyond it, out to {@code radius + apron}, the allowed difference grows by one block per block, so the
 * smoothed ground meets the natural land on a slope. No building is placed: the town is still founded by the
 * Materializer when a player comes near. Pure Java, unit tested; the world-gen feature ({@code SiteFlattenFeature})
 * reads an immutable snapshot of the sites ({@link #publish}) on world-gen threads.
 */
public final class SiteFlatten
{
    /** Blocks of height difference allowed per block beyond the core radius. */
    public static final int SLOPE = 1;
    /** Most blocks cut or filled in one column. */
    public static final int MAX_CHANGE = 12;

    private SiteFlatten()
    {
    }

    /** A planned site: centre and planned ground height. */
    public record Site(int x, int z, int y)
    {
    }

    /** Core radius, apron width and core tolerance, in blocks. */
    public record Params(int radius, int apron, int tolerance)
    {
        public int reach()
        {
            return radius + apron;
        }
    }

    /** What world-gen threads read: sites by dimension id, and the parameters. Replaced whole, never changed. */
    public record Snapshot(Map<String, List<Site>> sites, Params params)
    {
        public List<Site> in(final String dimension)
        {
            final List<Site> l = sites.get(dimension);
            return l == null ? List.of() : l;
        }
    }

    private static volatile Snapshot snapshot;

    /** Replaces the snapshot (server thread); null turns flattening off. */
    public static void publish(final Snapshot s)
    {
        snapshot = s;
    }

    public static Snapshot snapshot()
    {
        return snapshot;
    }

    /** Height difference from the site's planned height allowed at a distance from its centre. */
    public static double allowed(final Params p, final double distance)
    {
        return p.tolerance() + Math.max(0, distance - p.radius()) * SLOPE;
    }

    /** True if any column of chunk (cx, cz) lies within the site's reach. */
    public static boolean touches(final Site s, final Params p, final int cx, final int cz)
    {
        final int minX = cx << 4;
        final int minZ = cz << 4;
        final long dx = Math.max(0, Math.max(minX - s.x(), s.x() - (minX + 15)));
        final long dz = Math.max(0, Math.max(minZ - s.z(), s.z() - (minZ + 15)));
        return dx * dx + dz * dz <= (long) p.reach() * p.reach();
    }

    /** The sites whose reach touches chunk (cx, cz). */
    public static List<Site> touching(final List<Site> sites, final Params p, final int cx, final int cz)
    {
        List<Site> out = null;
        for (final Site s : sites)
        {
            if (touches(s, p, cx, cz))
            {
                if (out == null)
                {
                    out = new ArrayList<>(1);
                }
                out.add(s);
            }
        }
        return out == null ? List.of() : out;
    }

    /**
     * The ground top a column should have: its natural top clamped to the site's band at that distance, moved at most
     * {@value #MAX_CHANGE} blocks; the natural top outside the reach. With several sites the nearest one counts.
     */
    public static int target(final List<Site> sites, final Params p, final int x, final int z, final int natural)
    {
        Site best = null;
        double bestD = Double.MAX_VALUE;
        for (final Site s : sites)
        {
            final double d = Math.hypot(x - s.x(), z - s.z());
            if (d <= p.reach() && d < bestD)
            {
                bestD = d;
                best = s;
            }
        }
        if (best == null)
        {
            return natural;
        }
        final int band = (int) Math.floor(allowed(p, bestD));
        final int t = Math.max(best.y() - band, Math.min(best.y() + band, natural));
        return Math.max(natural - MAX_CHANGE, Math.min(natural + MAX_CHANGE, t));
    }
}
