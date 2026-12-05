package com.aexm.colonyfreight.network;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Districts (docs/02 section 2). Huts inside a player box belong to that box's district. The other huts are
 * clustered with k-means: k = ceil(huts / hutsPerDistrict), seeds = huts farthest apart, at most
 * {@code maxIterations} rounds. A point outside every box belongs to the nearest automatic district centroid
 * (or the nearest player district when there are no automatic ones).
 * <p>
 * Automatic districts keep their names between runs: a new centroid takes the name of the closest old centroid
 * within {@code matchRadius} blocks, so a Depot's district does not change name when one hut is added.
 * Everything is deterministic (ties go to the lower hut id or the lower index) so tests and saves are stable.
 */
public final class DistrictPlanner
{
    /** Prefix of automatic district names: D1, D2, ... */
    public static final String AUTO_PREFIX = "D";

    /** A hut (any colony building) by id (packed position) and map position. */
    public record Hut(long id, int x, int z)
    {
    }

    /** A district drawn by the player: a name and one or more boxes. */
    public record Manual(String name, List<Box> boxes)
    {
        public Manual
        {
            boxes = List.copyOf(boxes);
        }

        public boolean contains(final int x, final int z)
        {
            for (final Box b : boxes)
            {
                if (b.contains(x, z))
                {
                    return true;
                }
            }
            return false;
        }
    }

    /** One district of a plan. Automatic districts have no boxes. */
    public record District(String name, boolean manual, double cx, double cz, List<Box> boxes, List<Long> huts)
    {
        public District
        {
            boxes = List.copyOf(boxes);
            huts = List.copyOf(huts);
        }
    }

    /** Result: districts sorted by name, and every hut's district. */
    public record Plan(List<District> districts, Map<Long, String> assignment)
    {
        public Plan
        {
            districts = List.copyOf(districts);
            assignment = Map.copyOf(assignment);
        }

        public static Plan empty()
        {
            return new Plan(List.of(), Map.of());
        }

        public District byName(final String name)
        {
            for (final District d : districts)
            {
                if (d.name().equals(name))
                {
                    return d;
                }
            }
            return null;
        }

        /** District of any map position, or null when there are no districts. */
        public String districtOf(final int x, final int z)
        {
            for (final District d : districts)
            {
                if (d.manual())
                {
                    for (final Box b : d.boxes())
                    {
                        if (b.contains(x, z))
                        {
                            return d.name();
                        }
                    }
                }
            }
            String best = nearest(x, z, false);
            if (best == null)
            {
                best = nearest(x, z, true);
            }
            return best;
        }

        private String nearest(final int x, final int z, final boolean manual)
        {
            String best = null;
            double bestD = Double.MAX_VALUE;
            for (final District d : districts)
            {
                if (d.manual() != manual)
                {
                    continue;
                }
                final double dist = sq(x - d.cx()) + sq(z - d.cz());
                if (dist < bestD)
                {
                    bestD = dist;
                    best = d.name();
                }
            }
            return best;
        }
    }

    /** Tunables (config: hutsPerDistrict, kMeansIterations, districtMatchRadius). */
    public record Settings(int hutsPerDistrict, int maxIterations, double matchRadius)
    {
        public static Settings defaults()
        {
            return new Settings(12, 8, 64.0);
        }
    }

    private DistrictPlanner()
    {
    }

    /** k for the automatic part: ceil(huts / perDistrict), 0 for no huts. */
    public static int autoCount(final int huts, final int perDistrict)
    {
        if (huts <= 0)
        {
            return 0;
        }
        final int per = Math.max(1, perDistrict);
        return (huts + per - 1) / per;
    }

    /**
     * @param huts         every building of the colony
     * @param manual       player districts (names must be unique and must not look like automatic names)
     * @param previousAuto last plan's automatic centroids by name, for stable names (may be empty)
     */
    public static Plan plan(final List<Hut> huts, final List<Manual> manual, final Map<String, double[]> previousAuto, final Settings settings)
    {
        final List<Hut> sorted = new ArrayList<>(huts);
        sorted.sort(Comparator.comparingLong(Hut::id));
        final List<Manual> manuals = new ArrayList<>(manual);
        manuals.sort(Comparator.comparing(Manual::name));

        final Map<String, List<Hut>> manualHuts = new LinkedHashMap<>();
        for (final Manual m : manuals)
        {
            manualHuts.put(m.name(), new ArrayList<>());
        }
        final List<Hut> rest = new ArrayList<>();
        for (final Hut h : sorted)
        {
            Manual owner = null;
            for (final Manual m : manuals)
            {
                if (m.contains(h.x(), h.z()))
                {
                    owner = m;
                    break;
                }
            }
            if (owner != null)
            {
                manualHuts.get(owner.name()).add(h);
            }
            else
            {
                rest.add(h);
            }
        }

        final List<double[]> centroids = kMeans(rest, autoCount(rest.size(), settings.hutsPerDistrict()), settings.maxIterations());
        final List<String> names = nameCentroids(centroids, previousAuto, settings.matchRadius());

        final List<District> districts = new ArrayList<>();
        for (final Manual m : manuals)
        {
            final List<Hut> mine = manualHuts.get(m.name());
            double cx = 0;
            double cz = 0;
            if (mine.isEmpty())
            {
                for (final Box b : m.boxes())
                {
                    cx += b.centerX();
                    cz += b.centerZ();
                }
                cx /= Math.max(1, m.boxes().size());
                cz /= Math.max(1, m.boxes().size());
            }
            else
            {
                for (final Hut h : mine)
                {
                    cx += h.x();
                    cz += h.z();
                }
                cx /= mine.size();
                cz /= mine.size();
            }
            districts.add(new District(m.name(), true, cx, cz, m.boxes(), mine.stream().map(Hut::id).toList()));
        }
        final Map<String, List<Long>> autoHuts = new HashMap<>();
        for (int i = 0; i < centroids.size(); i++)
        {
            autoHuts.put(names.get(i), new ArrayList<>());
        }
        // Assign by the same rule as Plan#districtOf so lookups and the plan always agree.
        final Plan probe = new Plan(buildAuto(centroids, names, Map.of(), districts), Map.of());
        final Map<Long, String> assignment = new HashMap<>();
        for (final Map.Entry<String, List<Hut>> e : manualHuts.entrySet())
        {
            for (final Hut h : e.getValue())
            {
                assignment.put(h.id(), e.getKey());
            }
        }
        for (final Hut h : rest)
        {
            final String d = probe.districtOf(h.x(), h.z());
            if (d != null)
            {
                assignment.put(h.id(), d);
                autoHuts.computeIfAbsent(d, k -> new ArrayList<>()).add(h.id());
            }
        }
        final List<District> all = buildAuto(centroids, names, autoHuts, districts);
        // Drop automatic districts that ended up with no huts (k-means can leave one empty).
        all.removeIf(d -> !d.manual() && d.huts().isEmpty());
        all.sort(Comparator.comparing(District::name));
        return new Plan(all, assignment);
    }

    private static List<District> buildAuto(final List<double[]> centroids, final List<String> names, final Map<String, List<Long>> huts,
                                            final List<District> manual)
    {
        final List<District> out = new ArrayList<>(manual);
        for (int i = 0; i < centroids.size(); i++)
        {
            out.add(new District(names.get(i), false, centroids.get(i)[0], centroids.get(i)[1], List.of(),
                huts.getOrDefault(names.get(i), List.of())));
        }
        return out;
    }

    /** k-means on x/z with farthest-apart seeds. Returns k centroids (fewer when there are fewer huts). */
    static List<double[]> kMeans(final List<Hut> huts, final int k, final int maxIterations)
    {
        final List<double[]> centroids = new ArrayList<>();
        if (huts.isEmpty() || k <= 0)
        {
            return centroids;
        }
        final int kk = Math.min(k, huts.size());
        // Seed 1: the hut farthest from the mean. Next seeds: the hut farthest from every chosen seed.
        double mx = 0;
        double mz = 0;
        for (final Hut h : huts)
        {
            mx += h.x();
            mz += h.z();
        }
        mx /= huts.size();
        mz /= huts.size();
        final List<Hut> seeds = new ArrayList<>();
        Hut first = huts.get(0);
        double far = -1;
        for (final Hut h : huts)
        {
            final double d = sq(h.x() - mx) + sq(h.z() - mz);
            if (d > far)
            {
                far = d;
                first = h;
            }
        }
        seeds.add(first);
        while (seeds.size() < kk)
        {
            Hut next = null;
            double best = -1;
            for (final Hut h : huts)
            {
                if (seeds.contains(h))
                {
                    continue;
                }
                double min = Double.MAX_VALUE;
                for (final Hut s : seeds)
                {
                    min = Math.min(min, sq(h.x() - s.x()) + sq(h.z() - s.z()));
                }
                if (min > best)
                {
                    best = min;
                    next = h;
                }
            }
            if (next == null)
            {
                break;
            }
            seeds.add(next);
        }
        for (final Hut s : seeds)
        {
            centroids.add(new double[] {s.x(), s.z()});
        }

        int[] member = new int[huts.size()];
        java.util.Arrays.fill(member, -1);
        for (int iter = 0; iter < Math.max(1, maxIterations); iter++)
        {
            boolean changed = false;
            for (int i = 0; i < huts.size(); i++)
            {
                final int c = nearestIndex(centroids, huts.get(i).x(), huts.get(i).z());
                if (c != member[i])
                {
                    member[i] = c;
                    changed = true;
                }
            }
            if (!changed)
            {
                break;
            }
            final double[][] sum = new double[centroids.size()][3];
            for (int i = 0; i < huts.size(); i++)
            {
                sum[member[i]][0] += huts.get(i).x();
                sum[member[i]][1] += huts.get(i).z();
                sum[member[i]][2]++;
            }
            for (int c = 0; c < centroids.size(); c++)
            {
                if (sum[c][2] > 0)
                {
                    centroids.set(c, new double[] {sum[c][0] / sum[c][2], sum[c][1] / sum[c][2]});
                }
            }
        }
        return centroids;
    }

    private static int nearestIndex(final List<double[]> centroids, final int x, final int z)
    {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int c = 0; c < centroids.size(); c++)
        {
            final double d = sq(x - centroids.get(c)[0]) + sq(z - centroids.get(c)[1]);
            if (d < bestD)
            {
                bestD = d;
                best = c;
            }
        }
        return best;
    }

    /** Gives each new centroid the name of the closest unused old centroid within the radius, else a new name. */
    static List<String> nameCentroids(final List<double[]> centroids, final Map<String, double[]> previous, final double radius)
    {
        final String[] names = new String[centroids.size()];
        record Pair(int index, String name, double dist)
        {
        }
        final List<Pair> pairs = new ArrayList<>();
        for (int i = 0; i < centroids.size(); i++)
        {
            for (final Map.Entry<String, double[]> e : previous.entrySet())
            {
                final double d = Math.sqrt(sq(centroids.get(i)[0] - e.getValue()[0]) + sq(centroids.get(i)[1] - e.getValue()[1]));
                if (d <= radius)
                {
                    pairs.add(new Pair(i, e.getKey(), d));
                }
            }
        }
        pairs.sort(Comparator.comparingDouble(Pair::dist).thenComparing(Pair::name).thenComparingInt(Pair::index));
        final Set<String> used = new HashSet<>();
        for (final Pair p : pairs)
        {
            if (names[p.index()] == null && !used.contains(p.name()))
            {
                names[p.index()] = p.name();
                used.add(p.name());
            }
        }
        final Set<String> taken = new HashSet<>(previous.keySet());
        int n = 1;
        for (int i = 0; i < names.length; i++)
        {
            if (names[i] == null)
            {
                while (taken.contains(AUTO_PREFIX + n) || used.contains(AUTO_PREFIX + n))
                {
                    n++;
                }
                names[i] = AUTO_PREFIX + n;
                used.add(names[i]);
                n++;
            }
        }
        return List.of(names);
    }

    /** True when a player-chosen name would clash with automatic names (D followed by digits). */
    public static boolean looksAutomatic(final String name)
    {
        return name.length() > AUTO_PREFIX.length() && name.startsWith(AUTO_PREFIX) && name.substring(AUTO_PREFIX.length()).chars().allMatch(Character::isDigit);
    }

    private static double sq(final double v)
    {
        return v * v;
    }
}
