package com.aexm.colonynations.territory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * The chunks one player has been near in one dimension (spec 03 section 3.3, visibility mode "explored only";
 * docs/territory/design.md section 9.3): one bit per chunk, 1024 bits per 32 x 32 region, regions created when first
 * touched. The server marks a square around the player every second. Pure.
 */
public final class ExploredSet
{
    private static final int VERSION = 1;
    private final Map<Long, long[]> regions = new HashMap<>();
    private int count;

    private static int bit(final int cx, final int cz)
    {
        return ((cz & (Grid.REGION - 1)) << Grid.REGION_SHIFT) | (cx & (Grid.REGION - 1));
    }

    public boolean has(final int cx, final int cz)
    {
        final long[] r = regions.get(Grid.regionKey(cx, cz));
        if (r == null)
        {
            return false;
        }
        final int b = bit(cx, cz);
        return (r[b >>> 6] & (1L << (b & 63))) != 0;
    }

    /** Marks a chunk; true when it was new. */
    public boolean mark(final int cx, final int cz)
    {
        final long[] r = regions.computeIfAbsent(Grid.regionKey(cx, cz), k -> new long[Grid.CELLS / 64]);
        final int b = bit(cx, cz);
        final long m = 1L << (b & 63);
        if ((r[b >>> 6] & m) != 0)
        {
            return false;
        }
        r[b >>> 6] |= m;
        count++;
        return true;
    }

    /** Marks the square of chunks within {@code radius} of (cx, cz); adds the regions that gained a chunk to {@code changed}. */
    public int markAround(final int cx, final int cz, final int radius, final Collection<Long> changed)
    {
        int added = 0;
        for (int x = cx - radius; x <= cx + radius; x++)
        {
            for (int z = cz - radius; z <= cz + radius; z++)
            {
                if (mark(x, z))
                {
                    added++;
                    final long rk = Grid.regionKey(x, z);
                    if (changed != null && !changed.contains(rk))
                    {
                        changed.add(rk);
                    }
                }
            }
        }
        return added;
    }

    public int count()
    {
        return count;
    }

    public int regionCount()
    {
        return regions.size();
    }

    public byte[] write() throws IOException
    {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes))
        {
            out.writeInt(VERSION);
            out.writeInt(regions.size());
            for (final Map.Entry<Long, long[]> e : regions.entrySet())
            {
                out.writeLong(e.getKey());
                for (final long w : e.getValue())
                {
                    out.writeLong(w);
                }
            }
        }
        return bytes.toByteArray();
    }

    public static ExploredSet read(final byte[] data) throws IOException
    {
        final ExploredSet s = new ExploredSet();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data)))
        {
            final int version = in.readInt();
            if (version != VERSION)
            {
                throw new IOException("explored set version " + version);
            }
            final int n = in.readInt();
            if (n < 0 || n > 1_000_000)
            {
                throw new IOException("bad region count " + n);
            }
            for (int i = 0; i < n; i++)
            {
                final long key = in.readLong();
                final long[] r = new long[Grid.CELLS / 64];
                for (int k = 0; k < r.length; k++)
                {
                    r[k] = in.readLong();
                    s.count += Long.bitCount(r[k]);
                }
                s.regions.put(key, r);
            }
        }
        return s;
    }
}
