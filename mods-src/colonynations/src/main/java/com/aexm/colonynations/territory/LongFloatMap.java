package com.aexm.colonynations.territory;

import java.util.Arrays;

/**
 * A small open-addressing map from long keys (chunk keys, {@link Grid#key}) to float values, without boxing, for the
 * capital searches ({@link CapitalPath}), which look up and store a few hundred thousand entries a day. Pure.
 */
final class LongFloatMap
{
    private long[] keys;
    private float[] values;
    private boolean[] used;
    private int size;
    private int mask;

    LongFloatMap(final int expected)
    {
        int cap = 16;
        while (cap < expected * 2)
        {
            cap <<= 1;
        }
        alloc(cap);
    }

    private void alloc(final int cap)
    {
        keys = new long[cap];
        values = new float[cap];
        used = new boolean[cap];
        mask = cap - 1;
        size = 0;
    }

    private static int hash(final long k)
    {
        final long h = k * 0x9E3779B97F4A7C15L;
        return (int) (h ^ (h >>> 32));
    }

    /** The value of {@code k}, or {@code missing} when it has none. */
    float get(final long k, final float missing)
    {
        int i = hash(k) & mask;
        while (used[i])
        {
            if (keys[i] == k)
            {
                return values[i];
            }
            i = (i + 1) & mask;
        }
        return missing;
    }

    void put(final long k, final float v)
    {
        if ((size + 1) * 2 > keys.length)
        {
            grow();
        }
        int i = hash(k) & mask;
        while (used[i])
        {
            if (keys[i] == k)
            {
                values[i] = v;
                return;
            }
            i = (i + 1) & mask;
        }
        used[i] = true;
        keys[i] = k;
        values[i] = v;
        size++;
    }

    private void grow()
    {
        final long[] k = keys;
        final float[] v = values;
        final boolean[] u = used;
        alloc(k.length * 2);
        for (int i = 0; i < k.length; i++)
        {
            if (u[i])
            {
                put(k[i], v[i]);
            }
        }
    }

    int size()
    {
        return size;
    }

    void clear()
    {
        Arrays.fill(used, false);
        size = 0;
    }
}
