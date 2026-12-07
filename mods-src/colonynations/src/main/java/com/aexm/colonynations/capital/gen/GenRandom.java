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
}
