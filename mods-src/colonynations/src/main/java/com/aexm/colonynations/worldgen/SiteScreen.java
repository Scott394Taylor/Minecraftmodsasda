package com.aexm.colonynations.worldgen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Site screening from the world generator's plan (docs/17-founding-sites.md). Before a settlement is planned, and
 * again when founding refuses its spot for water or rough ground, the land around it is judged from the generator's
 * planned heights ({@code getBaseHeight}, no chunk is loaded or generated): the share of samples under water and the
 * spread of the surface height, the same two measures founding applies to the real, loaded ground
 * ({@code TerrainProbe#surface}). If the planned spot fails, the nearest spot within {@code maxShift} that passes is
 * used instead, so a settlement's borders are only drawn where a town can stand.
 * <p>
 * Samples sit on a fixed grid of {@code step} blocks, so neighbouring candidates share them; every sample is asked of
 * the generator at most once per search, and a search stops after {@code budget} samples (one sample costs about 6 ms
 * on the vanilla generator, docs/territory/design.md section 11.4, so searches run on a background thread).
 * Pure Java, unit tested.
 */
public final class SiteScreen
{
    private SiteScreen()
    {
    }

    /** One planned column: the top of everything (water included) and the top of the solid ground. */
    public record Sample(int surface, int floor)
    {
        public boolean wet()
        {
            return surface > floor;
        }
    }

    /** Asks the generator for one column. May throw; the caller decides what a failed search means. */
    @FunctionalInterface
    public interface Sampler
    {
        Sample at(int x, int z);
    }

    /**
     * {@code radius}: half the side of the judged square (blocks); {@code step}: sample spacing (blocks);
     * {@code maxWater}, {@code maxRoughness}: the founding limits; {@code maxShift}: farthest move from the planned spot
     * (blocks, each candidate on a {@code shiftStep} grid, nearest first); {@code budget}: most samples per search.
     */
    public record Params(int radius, int step, double maxWater, double maxRoughness, int maxShift, int shiftStep, int budget)
    {
        public static Params defaults(final double maxWater, final double maxRoughness)
        {
            return new Params(48, 24, maxWater, maxRoughness, 240, 48, 400);
        }

        public Params withShift(final int shift)
        {
            return new Params(radius, step, maxWater, maxRoughness, shift, shiftStep, budget);
        }
    }

    /** The judgement of one centre. */
    public record Score(int x, int z, double water, double roughness, double meanSurface, boolean ok)
    {
        /** What is wrong with it, in founding's words: "water", "terrain" or null. */
        public String problem(final Params p)
        {
            if (water > p.maxWater())
            {
                return "water";
            }
            return roughness > p.maxRoughness() ? "terrain" : null;
        }
    }

    /**
     * The outcome of a search: {@code best} is the passing centre nearest the planned spot (null if none passed);
     * {@code planned} is the planned spot's own score; {@code reason} is the most common problem among the candidates
     * when none passed ("water", "terrain", or "budget" when the sample budget ran out first); {@code samples} is how
     * many columns were asked of the generator.
     */
    public record Result(Score best, Score planned, String reason, int samples, int candidates)
    {
        public boolean moved()
        {
            return best != null && planned != null && (best.x() != planned.x() || best.z() != planned.z());
        }
    }

    /** Candidate offsets on a {@code step} grid within {@code radius}, nearest first (the planned spot first). */
    public static List<int[]> offsets(final int radius, final int step)
    {
        final List<int[]> out = new ArrayList<>();
        final int s = Math.max(1, step);
        for (int dx = -radius / s * s; dx <= radius; dx += s)
        {
            for (int dz = -radius / s * s; dz <= radius; dz += s)
            {
                if ((long) dx * dx + (long) dz * dz <= (long) radius * radius)
                {
                    out.add(new int[] {dx, dz});
                }
            }
        }
        out.sort(Comparator.<int[]>comparingLong(o -> (long) o[0] * o[0] + (long) o[1] * o[1]).thenComparingInt(o -> o[0]).thenComparingInt(o -> o[1]));
        return out;
    }

    /** Judges one centre, asking {@code cache} first. Returns null if the budget does not cover its new samples. */
    static Score judge(final Sampler sampler, final Map<Long, Sample> cache, final int[] used, final int cx, final int cz, final Params p)
    {
        final int step = Math.max(1, p.step());
        // Snap the square to the global sample grid so neighbouring candidates share columns.
        final int x0 = Math.floorDiv(cx - p.radius(), step) * step;
        final int z0 = Math.floorDiv(cz - p.radius(), step) * step;
        final int x1 = cx + p.radius();
        final int z1 = cz + p.radius();
        int missing = 0;
        for (int x = x0; x <= x1; x += step)
        {
            for (int z = z0; z <= z1; z += step)
            {
                if (!cache.containsKey(key(x, z)))
                {
                    missing++;
                }
            }
        }
        if (used[0] + missing > p.budget())
        {
            return null;
        }
        int n = 0;
        int wet = 0;
        double sum = 0;
        double sumSq = 0;
        for (int x = x0; x <= x1; x += step)
        {
            for (int z = z0; z <= z1; z += step)
            {
                Sample s = cache.get(key(x, z));
                if (s == null)
                {
                    s = sampler.at(x, z);
                    cache.put(key(x, z), s);
                    used[0]++;
                }
                if (s.wet())
                {
                    wet++;
                }
                sum += s.surface();
                sumSq += (double) s.surface() * s.surface();
                n++;
            }
        }
        final double mean = sum / Math.max(1, n);
        final double var = Math.max(0, sumSq / Math.max(1, n) - mean * mean);
        final double water = (double) wet / Math.max(1, n);
        final double rough = Math.sqrt(var);
        return new Score(cx, cz, water, rough, mean, water <= p.maxWater() && rough <= p.maxRoughness());
    }

    /**
     * Searches around (x, z): the planned spot first, then the candidates nearest first; the first that passes and that
     * {@code allowed} accepts (other settlements, colonies; checked by the caller's rules) wins.
     */
    public static Result search(final Sampler sampler, final int x, final int z, final Params p, final BiPredicate<Integer, Integer> allowed)
    {
        final Map<Long, Sample> cache = new HashMap<>();
        final int[] used = {0};
        Score planned = null;
        int water = 0;
        int rough = 0;
        int tried = 0;
        boolean outOfBudget = false;
        for (final int[] o : offsets(p.maxShift(), p.shiftStep()))
        {
            final int cx = x + o[0];
            final int cz = z + o[1];
            final boolean isPlanned = o[0] == 0 && o[1] == 0;
            if (!isPlanned && allowed != null && !allowed.test(cx, cz))
            {
                continue;
            }
            final Score s = judge(sampler, cache, used, cx, cz, p);
            if (s == null)
            {
                outOfBudget = true;
                break;
            }
            tried++;
            if (isPlanned)
            {
                planned = s;
            }
            if (s.ok() && (allowed == null || allowed.test(cx, cz)))
            {
                return new Result(s, planned, null, used[0], tried);
            }
            final String problem = s.problem(p);
            if ("water".equals(problem))
            {
                water++;
            }
            else if ("terrain".equals(problem))
            {
                rough++;
            }
        }
        final String reason = water + rough == 0 ? (outOfBudget ? "budget" : "colony") : water >= rough ? "water" : "terrain";
        return new Result(null, planned, reason, used[0], tried);
    }

    static long key(final int x, final int z)
    {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }
}
