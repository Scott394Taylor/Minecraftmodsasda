package com.aexm.colonynations.overhaul.map;

import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionGenerator;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * The region layer of the map (spec 10 section 1.1 "Map display"; docs/overhaul/design.md sections 1.3 and 14.2) for one
 * block of 32 x 32 chunks, the size of a Xaero map region and of Territory 03's sync regions: which region each chunk
 * is in, and per region its key, province key, owner (only a faction the viewer may see), name and province name (only
 * for regions the viewer has explored; a settled region's own name is the settlement's and is never sent), site and its
 * two strongest resources. Built on the server from the {@link RegionStore}, coded as a byte array for one payload,
 * decoded on the client. Pure.
 */
public final class RegionLayer
{
    public static final int VERSION = 1;
    public static final int SHIFT = 5;
    public static final int SIDE = 1 << SHIFT;
    public static final int CELLS = SIDE * SIDE;
    /** Largest coded block (a payload refuses more). */
    public static final int MAX_BYTES = 16384;
    public static final int MAX_ENTRIES = 255;
    public static final int MAX_NAME = 48;
    public static final int FLAG_ISLAND = 1;
    public static final int FLAG_SETTLED = 2;
    /** A resource shows as an icon when its mean over the region is at least this (0..1). */
    public static final double RESOURCE_SHOWN = 0.3;

    /**
     * One region as the viewer sees it.
     *
     * @param key          the region's index in the server's store (stable for the store's life; a client forgets it on leaving)
     * @param province     the province's key (1 and up; 0 = no province)
     * @param owner        the owning faction's id, or "" (neutral, or a faction the viewer may not see)
     * @param name         the region's neutral name, or "" (settled, or not explored)
     * @param provinceName the province's name, or "" (not explored)
     * @param siteX        the region's site now (chunk x)
     * @param siteZ        chunk z
     * @param flags        {@link #FLAG_ISLAND}, {@link #FLAG_SETTLED}
     * @param res1         the strongest resource shown ({@link CellResult#RESOURCES} index + 1), or 0
     * @param res2         the second, or 0
     */
    public record Entry(int key, int province, String owner, String name, String provinceName, int siteX, int siteZ, int flags, int res1, int res2)
    {
        public boolean island()
        {
            return (flags & FLAG_ISLAND) != 0;
        }

        public boolean settled()
        {
            return (flags & FLAG_SETTLED) != 0;
        }
    }

    /**
     * A block: its regions and, per chunk (row by row, z outer, x inner), 0 for no region or the entry's index + 1.
     */
    public record Block(List<Entry> entries, int[] cells)
    {
    }

    /** Chunks the viewer has explored. */
    public interface Explored
    {
        boolean has(int chunkX, int chunkZ);
    }

    private RegionLayer()
    {
    }

    /** The block holding a chunk. */
    public static int blockOf(final int chunk)
    {
        return chunk >> SHIFT;
    }

    /**
     * Builds a block from the store, or null when no chunk of it is in a region.
     *
     * @param ownerOf     the faction owning a region, or null
     * @param ownerShown  whether the viewer may see a faction (Territory 03's palette rule)
     * @param explored    the viewer's explored chunks; null = every chunk counts as explored (visibility "everything")
     * @param provinceKey a stable key (1 and up) per province id
     */
    public static Block build(final RegionStore store, final int bx, final int bz, final Function<RegionRecord, String> ownerOf,
                              final Predicate<String> ownerShown, final Explored explored, final ToIntFunction<String> provinceKey)
    {
        final int p = store.parcelChunks;
        final int cp = store.cellParcels();
        final int[] cells = new int[CELLS];
        final List<RegionRecord> recs = new ArrayList<>();
        final List<Integer> indices = new ArrayList<>();
        final boolean[] seen = new boolean[MAX_ENTRIES];
        long lastCell = Long.MIN_VALUE;
        int[] cell = null;
        int lastIndex = Integer.MIN_VALUE;
        int lastSlot = 0;
        for (int z = 0; z < SIDE; z++)
        {
            final int cz = (bz << SHIFT) + z;
            final int pz = Math.floorDiv(cz, p);
            final int cellZ = Math.floorDiv(pz, cp);
            for (int x = 0; x < SIDE; x++)
            {
                final int cx = (bx << SHIFT) + x;
                final int px = Math.floorDiv(cx, p);
                final int cellX = Math.floorDiv(px, cp);
                final long key = RegionGenerator.cellKey(cellX, cellZ);
                if (key != lastCell)
                {
                    cell = store.cellParcels(cellX, cellZ);
                    lastCell = key;
                }
                if (cell == null)
                {
                    continue;
                }
                final int v = cell[(pz - cellZ * cp) * cp + (px - cellX * cp)];
                if (v < 0 || v >= store.regions().size())
                {
                    continue;
                }
                int slot;
                if (v == lastIndex)
                {
                    slot = lastSlot;
                }
                else
                {
                    slot = indices.indexOf(v);
                    if (slot < 0)
                    {
                        if (recs.size() >= MAX_ENTRIES)
                        {
                            continue;
                        }
                        slot = recs.size();
                        indices.add(v);
                        recs.add(store.regions().get(v));
                    }
                    lastIndex = v;
                    lastSlot = slot;
                }
                cells[(z << SHIFT) | x] = slot + 1;
                if (explored != null && !seen[slot] && explored.has(cx, cz))
                {
                    seen[slot] = true;
                }
            }
        }
        if (recs.isEmpty())
        {
            return null;
        }
        final List<Entry> entries = new ArrayList<>(recs.size());
        for (int i = 0; i < recs.size(); i++)
        {
            final RegionRecord r = recs.get(i);
            final boolean settled = r.settlement != null;
            final String owner = ownerOf.apply(r);
            final boolean named = explored == null || seen[i];
            final ProvinceRecord pr = store.province(r.province);
            final int[] res = topResources(r);
            entries.add(new Entry(indices.get(i), r.province == null ? 0 : Math.max(0, provinceKey.applyAsInt(r.province)),
                owner != null && ownerShown.test(owner) ? owner : "", named && !settled ? cut(r.name) : "",
                named && pr != null ? cut(pr.name) : "", r.siteX, r.siteZ, (r.island ? FLAG_ISLAND : 0) | (settled ? FLAG_SETTLED : 0), res[0], res[1]));
        }
        return new Block(entries, cells);
    }

    /** The two strongest resources of a region at or above {@link #RESOURCE_SHOWN}, as index + 1 (0 = none). */
    static int[] topResources(final RegionRecord r)
    {
        int best = -1;
        int second = -1;
        for (int i = 0; i < CellResult.RESOURCES.length; i++)
        {
            final double v = r.resource(i);
            if (v < RESOURCE_SHOWN)
            {
                continue;
            }
            if (best < 0 || v > r.resource(best))
            {
                second = best;
                best = i;
            }
            else if (second < 0 || v > r.resource(second))
            {
                second = i;
            }
        }
        return new int[] {best + 1, second + 1};
    }

    private static String cut(final String s)
    {
        if (s == null)
        {
            return "";
        }
        return s.length() <= MAX_NAME ? s : s.substring(0, MAX_NAME);
    }

    // ------------------------------------------------------------------------------------------------ coding

    public static byte[] encode(final Block b)
    {
        try
        {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream(256);
            final DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(VERSION);
            varint(out, b.entries().size());
            for (final Entry e : b.entries())
            {
                varint(out, e.key());
                varint(out, e.province());
                out.writeUTF(e.owner());
                out.writeUTF(e.name());
                out.writeUTF(e.provinceName());
                varint(out, zig(e.siteX()));
                varint(out, zig(e.siteZ()));
                out.writeByte(e.flags());
                out.writeByte(e.res1());
                out.writeByte(e.res2());
            }
            final int[] c = b.cells();
            int i = 0;
            while (i < CELLS)
            {
                final int v = c[i];
                int run = 1;
                while (i + run < CELLS && c[i + run] == v)
                {
                    run++;
                }
                varint(out, v);
                varint(out, run);
                i += run;
            }
            out.flush();
            return bytes.toByteArray();
        }
        catch (final IOException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /** Reads a coded block; throws {@link IllegalArgumentException} for anything malformed. */
    public static Block decode(final byte[] data)
    {
        if (data == null || data.length == 0 || data.length > MAX_BYTES)
        {
            throw new IllegalArgumentException("size " + (data == null ? -1 : data.length));
        }
        try
        {
            final DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            final int version = in.readUnsignedByte();
            if (version != VERSION)
            {
                throw new IllegalArgumentException("version " + version);
            }
            final int n = readVarint(in);
            if (n < 1 || n > MAX_ENTRIES)
            {
                throw new IllegalArgumentException("entries " + n);
            }
            final List<Entry> entries = new ArrayList<>(n);
            for (int k = 0; k < n; k++)
            {
                final int key = readVarint(in);
                final int province = readVarint(in);
                final String owner = in.readUTF();
                final String name = in.readUTF();
                final String provinceName = in.readUTF();
                final int sx = unzig(readVarint(in));
                final int sz = unzig(readVarint(in));
                final int flags = in.readUnsignedByte();
                final int r1 = in.readUnsignedByte();
                final int r2 = in.readUnsignedByte();
                if (r1 > CellResult.RESOURCES.length || r2 > CellResult.RESOURCES.length)
                {
                    throw new IllegalArgumentException("resource " + r1 + " " + r2);
                }
                entries.add(new Entry(key, province, owner, name, provinceName, sx, sz, flags, r1, r2));
            }
            final int[] cells = new int[CELLS];
            int i = 0;
            while (i < CELLS)
            {
                final int v = readVarint(in);
                final int run = readVarint(in);
                if (v < 0 || v > n || run < 1 || i + run > CELLS)
                {
                    throw new IllegalArgumentException("run " + v + " x " + run + " at " + i);
                }
                for (int j = 0; j < run; j++)
                {
                    cells[i + j] = v;
                }
                i += run;
            }
            if (in.available() > 0)
            {
                throw new IllegalArgumentException(in.available() + " bytes left over");
            }
            return new Block(List.copyOf(entries), cells);
        }
        catch (final IOException e)
        {
            throw new IllegalArgumentException("truncated: " + e.getMessage());
        }
    }

    private static void varint(final DataOutputStream out, final int value) throws IOException
    {
        int v = value;
        while ((v & ~0x7F) != 0)
        {
            out.writeByte((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.writeByte(v);
    }

    private static int readVarint(final DataInputStream in) throws IOException
    {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7)
        {
            final int b = in.readUnsignedByte();
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0)
            {
                return value;
            }
        }
        throw new IllegalArgumentException("varint too long");
    }

    private static int zig(final int v)
    {
        return (v << 1) ^ (v >> 31);
    }

    private static int unzig(final int v)
    {
        return (v >>> 1) ^ -(v & 1);
    }
}
