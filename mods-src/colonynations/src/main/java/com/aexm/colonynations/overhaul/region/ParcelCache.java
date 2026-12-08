package com.aexm.colonynations.overhaul.region;

import java.util.Arrays;

/**
 * Region generation's own estimate-only parcel cache (design 1.1, D-V2): parcel key ({@link #key}) to packed
 * {@link ParcelSample}. Open addressing with linear probing; when it passes {@code cap} entries it is emptied, since
 * every estimate can be made again and gives the same value (the answers are a function of the world seed). Not thread
 * safe: only the region worker uses it. Pure.
 */
public final class ParcelCache
{
    private static final long EMPTY = ParcelSample.MISSING;

    private final int cap;
    private long[] keys;
    private long[] values;
    private int size;
    private long clears;

    public ParcelCache(final int cap)
    {
        this.cap = Math.max(1024, cap);
        alloc(4096);
    }

    public static long key(final int px, final int pz)
    {
        return ((long) px << 32) | (pz & 0xFFFFFFFFL);
    }

    private void alloc(final int n)
    {
        keys = new long[n];
        values = new long[n];
        Arrays.fill(keys, EMPTY);
        size = 0;
    }

    private static int slot(final long key, final int mask)
    {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        return (int) h & mask;
    }

    /** The sample, or {@link ParcelSample#MISSING}. */
    public long get(final long key)
    {
        final int mask = keys.length - 1;
        int i = slot(key, mask);
        while (true)
        {
            final long k = keys[i];
            if (k == EMPTY)
            {
                return ParcelSample.MISSING;
            }
            if (k == key)
            {
                return values[i];
            }
            i = (i + 1) & mask;
        }
    }

    public void put(final long key, final long value)
    {
        if (size >= cap)
        {
            alloc(4096);
            clears++;
        }
        if ((size + 1) * 2 > keys.length)
        {
            final long[] ok = keys;
            final long[] ov = values;
            alloc(keys.length * 2);
            for (int j = 0; j < ok.length; j++)
            {
                if (ok[j] != EMPTY)
                {
                    insert(ok[j], ov[j]);
                }
            }
        }
        insert(key, value);
    }

    private void insert(final long key, final long value)
    {
        final int mask = keys.length - 1;
        int i = slot(key, mask);
        while (keys[i] != EMPTY && keys[i] != key)
        {
            i = (i + 1) & mask;
        }
        if (keys[i] == EMPTY)
        {
            size++;
        }
        keys[i] = key;
        values[i] = value;
    }

    public int size()
    {
        return size;
    }

    /** Times the cache was emptied because it was full. */
    public long clears()
    {
        return clears;
    }
}
