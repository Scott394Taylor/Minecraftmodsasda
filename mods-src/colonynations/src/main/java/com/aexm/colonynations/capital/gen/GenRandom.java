package com.aexm.colonynations.capital.gen;

import java.nio.charset.StandardCharsets;

/**
 * Capitals Phase 3 (docs/capitals/design.md 8.5): the generator's seed and random numbers, the same as
 * {@code tools/capitalgen/rng.py} (checked against {@code tools/capitalgen/vectors.json}). Runtime generation (Phase 7)
 * uses it so a pack's buildings come out the same on every machine.
 *
 * <pre>
 * seed = FNV-1a-64("&lt;pack name&gt;|&lt;pack version&gt;|&lt;government&gt;|&lt;building&gt;|&lt;level&gt;|&lt;generator version&gt;")
 * rng  = SplitMix64(seed + attempt)
 * </pre>
 * {@link #nextLong()} equals {@code new java.util.SplittableRandom(seed).nextLong()} in sequence.
 */
public final class GenRandom
{
    private static final long FNV_OFFSET = 0xCBF29CE484222325L;
    private static final long FNV_PRIME = 0x100000001B3L;
    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;

    private long state;

    public GenRandom(final long seed)
    {
        this.state = seed;
    }

    /** FNV-1a, 64 bits, over the UTF-8 bytes of {@code text}. */
    public static long fnv1a64(final String text)
    {
        long h = FNV_OFFSET;
        for (final byte b : text.getBytes(StandardCharsets.UTF_8))
        {
            h ^= b & 0xFF;
            h *= FNV_PRIME;
        }
        return h;
    }

    public static long seed(final String pack, final String version, final String government, final String building, final int level,
                            final String generator)
    {
        return fnv1a64(pack + "|" + version + "|" + government + "|" + building + "|" + level + "|" + generator);
    }

    public long nextLong()
    {
        state += GOLDEN_GAMMA;
        long z = state;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 0 &lt;= n &lt; bound: the top 31 bits modulo bound. */
    public int nextInt(final int bound)
    {
        if (bound < 1)
        {
            throw new IllegalArgumentException("bound must be >= 1");
        }
        return (int) ((nextLong() >>> 33) % bound);
    }

    /** 0 &lt;= d &lt; 1 from the top 53 bits. */
    public double nextDouble()
    {
        return (nextLong() >>> 11) * 0x1.0p-53;
    }

    /** {@code rng.py pick}: one of the items, uniformly (one draw). */
    public <T> T pick(final java.util.List<T> items)
    {
        return items.get(nextInt(items.size()));
    }

    /**
     * {@code rng.py weighted}: an item with probability weight / total (weights &gt; 0), one {@link #nextDouble()}. The
     * total is summed as Python 3.12+'s {@code sum()} sums floats (Neumaier's compensated sum), so the same draw picks
     * the same item.
     */
    public <T> T weighted(final java.util.List<T> items, final double[] weights)
    {
        double r = nextDouble() * pythonSum(weights);
        for (int i = 0; i < items.size(); i++)
        {
            r -= weights[i];
            if (r < 0)
            {
                return items.get(i);
            }
        }
        return items.get(items.size() - 1);
    }

    /** CPython 3.12+ {@code sum()} of a list of floats (bltinmodule.c: start 0, then Neumaier's compensation). */
    static double pythonSum(final double[] xs)
    {
        if (xs.length == 0)
        {
            return 0.0;
        }
        double total = 0.0 + xs[0];
        double c = 0.0;
        for (int i = 1; i < xs.length; i++)
        {
            final double x = xs[i];
            final double t = total + x;
            if (Math.abs(total) >= Math.abs(x))
            {
                c += (total - t) + x;
            }
            else
            {
                c += (x - t) + total;
            }
            total = t;
        }
        if (c != 0.0 && Double.isFinite(c))
        {
            total += c;
        }
        return total;
    }
}
