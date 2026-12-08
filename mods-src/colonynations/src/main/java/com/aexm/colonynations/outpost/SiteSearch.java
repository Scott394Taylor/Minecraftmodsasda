package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.territory.Grid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Outposts Phase 4 (docs/outposts/design.md 11.1 and 11.2): an AI faction's candidate sites and their four terms, read
 * from sampled terrain only (the territory cache: nothing is loaded or generated, Rule 5). Pure; {@link Job} runs the
 * search in slices with the same result for any slice size, and the server only supplies the {@link Terrain} and the
 * {@link Context}.
 */
public final class SiteSearch
{
    /** Resources in the order R breaks ties (11.2: ore and stone from hills, wood from forest, food from water). */
    public static final List<String> RESOURCES = List.of("ore", "stone", "wood", "food");

    private SiteSearch()
    {
    }

    /** What the search reads of one chunk; coordinates are chunk coordinates. */
    public interface Terrain
    {
        boolean sampled(int x, int z);

        /** The chunk's terrain rule id (a {@code terrain_costs} id such as "forest"), or null when not sampled. */
        String rule(int x, int z);

        /** Surface height (block y) of a sampled chunk. */
        int height(int x, int z);

        /** Rise per block to the steepest sampled side neighbour ({@code TerrainCache.slope}). */
        double slope(int x, int z);

        /** True for a sampled chunk whose rule is river, lake or ocean water. */
        boolean water(int x, int z);
    }

    /** A foreign faction near the faction's settlements: its rel (11.2) and the chunks of its territory that were read. */
    public record Foreign(String faction, double rel, int[] xs, int[] zs)
    {
    }

    /** An own settlement that can be a parent: its chunk and block position. */
    public record Home(String id, int chunkX, int chunkZ, int x, int z)
    {
    }

    /**
     * What the faction brings to the search: its possible parents ({@link #homes}), the other homes the ring is drawn around
     * ({@link #rings}, own non-outpost settlements), finished own road chunks ({@link Grid#key}), its mean need per resource,
     * the foreign factions near it, the chunk radius of the outpost's footprint and a cheap site filter (design 3.1 rules 3
     * and 4 on the hub chunk; the full check runs on the best sites only).
     */
    public record Context(List<Home> rings, List<Home> homes, Set<Long> roads, Map<String, Double> need, List<Foreign> foreign, int footprint,
                          Filter filter, double linkWeight, boolean coastal)
    {
        /** No outpost form (Phase 4): link weight 1, not coastal. */
        public Context(final List<Home> rings, final List<Home> homes, final Set<Long> roads, final Map<String, Double> need,
                       final List<Foreign> foreign, final int footprint, final Filter filter)
        {
            this(rings, homes, roads, need, foreign, footprint, filter, 1.0, false);
        }
    }

    public interface Filter
    {
        boolean allowed(int chunkX, int chunkZ);
    }

    /** One scored site: its chunk, nearest home, terms and score. */
    public record Candidate(int chunkX, int chunkZ, Home home, SiteScore.Terms terms, SiteScore.Result result)
    {
    }

    /**
     * 11.1: grid points (multiples of {@code grid} chunks, so rings of two settlements share points) whose straight
     * distance from the centre chunk is within {@code ringMin} to {@code ringMax} chunks, row by row.
     */
    public static List<int[]> ring(final OutpostRulesDef.Sites p, final int cx, final int cz)
    {
        final List<int[]> out = new ArrayList<>();
        final int g = Math.max(1, p.grid);
        final int lo = Math.floorDiv(cz - p.ringMax, g) * g;
        final int hi = cz + p.ringMax;
        final int left = Math.floorDiv(cx - p.ringMax, g) * g;
        final int right = cx + p.ringMax;
        final double min2 = (double) p.ringMin * p.ringMin;
        final double max2 = (double) p.ringMax * p.ringMax;
        for (int z = lo; z <= hi; z += g)
        {
            for (int x = left; x <= right; x += g)
            {
                final double d2 = (double) (x - cx) * (x - cx) + (double) (z - cz) * (z - cz);
                if (d2 >= min2 && d2 <= max2)
                {
                    out.add(new int[] {x, z});
                }
            }
        }
        return out;
    }

    /** The resources a chunk gives: its rule's list, else ore and stone when it is as steep as hills (D-O84). */
    static List<String> gives(final OutpostRulesDef.Sites p, final Terrain t, final int x, final int z)
    {
        final String rule = t.rule(x, z);
        final List<String> r = rule == null || p.resources == null ? null : p.resources.get(rule);
        if (r != null && !r.isEmpty())
        {
            return r;
        }
        return t.slope(x, z) >= p.hillSlope ? List.of("ore", "stone") : List.of();
    }

    /**
     * 11.2 for one site at chunk (x, z) with parent {@code home}; null when fewer than {@code minSampled} of the window's
     * chunks are sampled or the hub chunk is not.
     */
    public static SiteScore.Terms terms(final OutpostRulesDef.Sites p, final Terrain t, final Context c, final Home home, final int x, final int z)
    {
        if (!t.sampled(x, z))
        {
            return null;
        }
        // R: share of the (2w + 1)^2 window per resource.
        final int w = Math.max(0, p.window);
        final int cells = (2 * w + 1) * (2 * w + 1);
        final Map<String, Integer> count = new java.util.HashMap<>();
        int sampled = 0;
        for (int dz = -w; dz <= w; dz++)
        {
            for (int dx = -w; dx <= w; dx++)
            {
                if (!t.sampled(x + dx, z + dz))
                {
                    continue;
                }
                sampled++;
                for (final String r : gives(p, t, x + dx, z + dz))
                {
                    count.merge(r, 1, Integer::sum);
                }
            }
        }
        if (sampled < p.minSampled * cells)
        {
            return null;
        }
        double rTerm = 0;
        String resource = null;
        for (final String r : RESOURCES)
        {
            final int n = count.getOrDefault(r, 0);
            if (n == 0)
            {
                continue;
            }
            final double v = SiteScore.resource(n / (double) cells, c.need().getOrDefault(r, 0.5));
            if (v > rTerm)
            {
                rTerm = v;
                resource = r;
            }
        }
        // B: the most pressing foreign faction.
        double b = 0;
        for (final Foreign f : c.foreign())
        {
            double best = Double.MAX_VALUE;
            for (int i = 0; i < f.xs().length; i++)
            {
                final double dx = f.xs()[i] - x;
                final double dz = f.zs()[i] - z;
                best = Math.min(best, dx * dx + dz * dz);
            }
            if (best < Double.MAX_VALUE)
            {
                b = Math.max(b, SiteScore.border(p, f.rel(), Math.sqrt(best)));
            }
        }
        // L: blocks from the site's chunk centre to the parent, halved when an own road passes within roadChunks.
        final double ex = x * 16 + 8 - home.x();
        final double ez = z * 16 + 8 - home.z();
        boolean road = false;
        final int rc = Math.max(0, p.roadChunks);
        for (int dz = -rc; dz <= rc && !road && c.roads() != null && !c.roads().isEmpty(); dz++)
        {
            for (int dx = -rc; dx <= rc && !road; dx++)
            {
                road = c.roads().contains(Grid.key(x + dx, z + dz));
            }
        }
        final double l = SiteScore.link(p, Math.sqrt(ex * ex + ez * ez), road);
        // D: rise over the ring ringOut chunks out, steep or water neighbours, mean slope of the footprint (in blocks).
        final int h = t.height(x, z);
        final int ro = Math.max(1, p.ringOut);
        double sum = 0;
        int n = 0;
        for (int dz = -ro; dz <= ro; dz++)
        {
            for (int dx = -ro; dx <= ro; dx++)
            {
                if (Math.max(Math.abs(dx), Math.abs(dz)) == ro && t.sampled(x + dx, z + dz))
                {
                    sum += t.height(x + dx, z + dz);
                    n++;
                }
            }
        }
        final double rise = n == 0 ? 0 : h - sum / n;
        int steep = 0;
        for (int dz = -1; dz <= 1; dz++)
        {
            for (int dx = -1; dx <= 1; dx++)
            {
                if ((dx != 0 || dz != 0) && t.sampled(x + dx, z + dz)
                    && (t.water(x + dx, z + dz) || t.height(x + dx, z + dz) <= h - p.cliffBlocks))
                {
                    steep++;
                }
            }
        }
        final int fp = Math.max(0, c.footprint());
        double slope = 0;
        int m = 0;
        for (int dz = -fp; dz <= fp; dz++)
        {
            for (int dx = -fp; dx <= fp; dx++)
            {
                if (t.sampled(x + dx, z + dz))
                {
                    slope += t.slope(x + dx, z + dz) * 16;
                    m++;
                }
            }
        }
        final double d = SiteScore.defense(p, rise, steep, m == 0 ? 0 : slope / m);
        return new SiteScore.Terms(rTerm, b, l, d, resource);
    }

    /** The nearest home by straight distance (ties: the first in the list). */
    static Home nearest(final List<Home> homes, final int x, final int z)
    {
        Home best = null;
        double bd = Double.MAX_VALUE;
        for (final Home h : homes)
        {
            final double dx = h.chunkX() - x;
            final double dz = h.chunkZ() - z;
            final double d = dx * dx + dz * dz;
            if (d < bd)
            {
                bd = d;
                best = h;
            }
        }
        return best;
    }

    /**
     * The whole search for one faction, in slices: every ring point of every ring home, once, filtered, scored. The
     * candidates are kept best first (score, then chunk x, then z), so the result does not depend on the slice size.
     */
    public static final class Job
    {
        private final OutpostRulesDef.Sites p;
        private final Terrain terrain;
        private final Context context;
        private final double eWorks;
        private final double eMarshal;
        private final List<int[]> points = new ArrayList<>();
        private final List<Candidate> found = new ArrayList<>();
        private int next;
        private int scored;

        public Job(final OutpostRulesDef.Sites p, final Terrain terrain, final Context context, final double eWorks, final double eMarshal)
        {
            this.p = p;
            this.terrain = terrain;
            this.context = context;
            this.eWorks = eWorks;
            this.eMarshal = eMarshal;
            final Set<Long> seen = new HashSet<>();
            for (final Home h : context.rings())
            {
                for (final int[] pt : ring(p, h.chunkX(), h.chunkZ()))
                {
                    if (seen.add(Grid.key(pt[0], pt[1])))
                    {
                        points.add(pt);
                    }
                }
            }
        }

        /** Works until {@code deadline} ({@link System#nanoTime}); true when every point is done. */
        public boolean step(final long deadline)
        {
            while (next < points.size())
            {
                final int[] pt = points.get(next++);
                evaluate(pt[0], pt[1]);
                if (System.nanoTime() >= deadline)
                {
                    break;
                }
            }
            return done();
        }

        public boolean done()
        {
            return next >= points.size();
        }

        private void evaluate(final int x, final int z)
        {
            // No site closer than ringMin to any own settlement (the ring of another home may reach there).
            for (final Home h : context.rings())
            {
                final double dx = h.chunkX() - x;
                final double dz = h.chunkZ() - z;
                if (dx * dx + dz * dz < (double) p.ringMin * p.ringMin)
                {
                    return;
                }
            }
            if (context.filter() != null && !context.filter().allowed(x, z))
            {
                return;
            }
            final Home home = nearest(context.homes().isEmpty() ? context.rings() : context.homes(), x, z);
            if (home == null)
            {
                return;
            }
            final SiteScore.Terms t = terms(p, terrain, context, home, x, z);
            if (t == null)
            {
                return;
            }
            scored++;
            SiteScore.Result r = SiteScore.score(p, t, eWorks, eMarshal, context.linkWeight());
            // Phase 5b (design 12.1): a coastal form (longphort, port of call) prefers sites with water in the window.
            if (context.coastal() && !water(terrain, x, z, Math.max(0, p.window)))
            {
                r = new SiteScore.Result(r.score() * p.inlandFactor, r.works(), r.marshal(), r.purpose());
            }
            found.add(new Candidate(x, z, home, t, r));
        }

        /** True when a sampled chunk within {@code radius} chunks of (x, z) is river, lake or ocean water. */
        private static boolean water(final Terrain t, final int x, final int z, final int radius)
        {
            for (int dz = -radius; dz <= radius; dz++)
            {
                for (int dx = -radius; dx <= radius; dx++)
                {
                    if (t.sampled(x + dx, z + dz) && t.water(x + dx, z + dz))
                    {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Points in the rings (after removing duplicates). */
        public int points()
        {
            return points.size();
        }

        /** Points that passed the filter and had enough sampled terrain. */
        public int scored()
        {
            return scored;
        }

        /** Every scored candidate, best first. */
        public List<Candidate> ranked()
        {
            final List<Candidate> out = new ArrayList<>(found);
            out.sort(Comparator.comparingDouble((Candidate c) -> -c.result().score()).thenComparingInt(Candidate::chunkX)
                .thenComparingInt(Candidate::chunkZ));
            return out;
        }
    }
}
