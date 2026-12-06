package com.aexm.colonynations.territory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Chunk-indexed storage in 32 x 32-chunk regions (the size of a Minecraft region file and of the sync unit in spec 03
 * section 3.4). Only regions that hold a value exist, so a sparse territory costs memory only where it is. Pure Java.
 */
public final class Grid
{
    public static final int REGION_SHIFT = 5;
    public static final int REGION = 1 << REGION_SHIFT;
    public static final int CELLS = REGION * REGION;

    private Grid()
    {
    }

    /** Packs chunk coordinates into one long (x in the high half, z in the low half), like vanilla ChunkPos#asLong. */
    public static long key(final int x, final int z)
    {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public static int x(final long key)
    {
        return (int) (key >> 32);
    }

    public static int z(final long key)
    {
        return (int) key;
    }

    public static int regionOf(final int chunk)
    {
        return chunk >> REGION_SHIFT;
    }

    public static long regionKey(final int chunkX, final int chunkZ)
    {
        return key(chunkX >> REGION_SHIFT, chunkZ >> REGION_SHIFT);
    }

    static int cell(final int x, final int z)
    {
        return ((z & (REGION - 1)) << REGION_SHIFT) | (x & (REGION - 1));
    }

    /** Chunk x of cell {@code i} in region (rx, rz). */
    public static int cellX(final int rx, final int i)
    {
        return (rx << REGION_SHIFT) + (i & (REGION - 1));
    }

    public static int cellZ(final int rz, final int i)
    {
        return (rz << REGION_SHIFT) + (i >> REGION_SHIFT);
    }

    /** A float per chunk; {@code missing} where nothing was set. */
    public static final class Floats
    {
        private final Map<Long, float[]> regions = new HashMap<>();
        private final float missing;

        public Floats(final float missing)
        {
            this.missing = missing;
        }

        public float get(final int x, final int z)
        {
            final float[] r = regions.get(regionKey(x, z));
            return r == null ? missing : r[cell(x, z)];
        }

        public void set(final int x, final int z, final float v)
        {
            regions.computeIfAbsent(regionKey(x, z), k -> {
                final float[] a = new float[CELLS];
                Arrays.fill(a, missing);
                return a;
            })[cell(x, z)] = v;
        }

        public float[] region(final long regionKey)
        {
            return regions.get(regionKey);
        }

        public List<Long> regionKeys()
        {
            return new ArrayList<>(regions.keySet());
        }

        public int regionCount()
        {
            return regions.size();
        }

        public void clear()
        {
            regions.clear();
        }
    }

    /** A byte per chunk, 0 where nothing was set. */
    public static final class Bytes
    {
        private final Map<Long, byte[]> regions = new HashMap<>();

        public byte get(final int x, final int z)
        {
            final byte[] r = regions.get(regionKey(x, z));
            return r == null ? 0 : r[cell(x, z)];
        }

        public void set(final int x, final int z, final byte v)
        {
            final byte[] r = regions.get(regionKey(x, z));
            if (r == null && v == 0)
            {
                return;
            }
            regions.computeIfAbsent(regionKey(x, z), k -> new byte[CELLS])[cell(x, z)] = v;
        }

        public byte[] region(final long regionKey)
        {
            return regions.get(regionKey);
        }

        public void putRegion(final long regionKey, final byte[] cells)
        {
            regions.put(regionKey, cells);
        }

        public List<Long> regionKeys()
        {
            return new ArrayList<>(regions.keySet());
        }

        public void clear()
        {
            regions.clear();
        }
    }

    /** A short per chunk, 0 where nothing was set. */
    public static final class Shorts
    {
        private final Map<Long, short[]> regions = new HashMap<>();

        public short get(final int x, final int z)
        {
            final short[] r = regions.get(regionKey(x, z));
            return r == null ? 0 : r[cell(x, z)];
        }

        public void set(final int x, final int z, final short v)
        {
            final short[] r = regions.get(regionKey(x, z));
            if (r == null && v == 0)
            {
                return;
            }
            regions.computeIfAbsent(regionKey(x, z), k -> new short[CELLS])[cell(x, z)] = v;
        }

        public short[] region(final long regionKey)
        {
            return regions.get(regionKey);
        }

        public void putRegion(final long regionKey, final short[] cells)
        {
            regions.put(regionKey, cells);
        }

        public List<Long> regionKeys()
        {
            return new ArrayList<>(regions.keySet());
        }

        public void clear()
        {
            regions.clear();
        }
    }

    /** An int per chunk, 0 where nothing was set. */
    public static final class Ints
    {
        private final Map<Long, int[]> regions = new HashMap<>();

        public int get(final int x, final int z)
        {
            final int[] r = regions.get(regionKey(x, z));
            return r == null ? 0 : r[cell(x, z)];
        }

        public void set(final int x, final int z, final int v)
        {
            final int[] r = regions.get(regionKey(x, z));
            if (r == null && v == 0)
            {
                return;
            }
            regions.computeIfAbsent(regionKey(x, z), k -> new int[CELLS])[cell(x, z)] = v;
        }

        public int[] region(final long regionKey)
        {
            return regions.get(regionKey);
        }

        public void putRegion(final long regionKey, final int[] cells)
        {
            regions.put(regionKey, cells);
        }

        public List<Long> regionKeys()
        {
            return new ArrayList<>(regions.keySet());
        }

        public void clear()
        {
            regions.clear();
        }
    }
}
