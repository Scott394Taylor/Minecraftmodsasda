package com.aexm.colonynations.util;

import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Deterministic randomness. Every roll that shapes the world (site positions, cultures, names, personalities)
 * comes from {@link #forKey} so the same world seed always gives the same settlements, and nothing depends on
 * the order in which players explore. Pure Java: no Minecraft classes, so it is unit tested.
 */
public final class Rng
{
    private Rng()
    {
    }

    /** SplitMix64 finalizer: a good 64-bit mix for combining seeds and coordinates. */
    public static long mix(long z)
    {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    public static long hash(final long seed, final long a, final long b, final String salt)
    {
        long h = mix(seed ^ 0x9E3779B97F4A7C15L);
        h = mix(h ^ a * 0x632BE59BD9B4E019L);
        h = mix(h ^ b * 0x85157AF5L);
        h = mix(h ^ salt.hashCode());
        return h;
    }

    public static SplittableRandom forKey(final long seed, final long a, final long b, final String salt)
    {
        return new SplittableRandom(hash(seed, a, b, salt));
    }

    public static <T> T pick(final SplittableRandom rng, final List<T> list)
    {
        return list.get(rng.nextInt(list.size()));
    }

    /** Weighted pick; entries with weight <= 0 are never chosen. Returns null if nothing has positive weight. */
    public static <T> T weighted(final SplittableRandom rng, final Map<T, Double> weights)
    {
        double total = 0;
        for (final double w : weights.values())
        {
            total += Math.max(0, w);
        }
        if (total <= 0)
        {
            return null;
        }
        double roll = rng.nextDouble() * total;
        T last = null;
        for (final Map.Entry<T, Double> e : weights.entrySet())
        {
            final double w = Math.max(0, e.getValue());
            if (w <= 0)
            {
                continue;
            }
            last = e.getKey();
            roll -= w;
            if (roll < 0)
            {
                return e.getKey();
            }
        }
        return last;
    }
}
