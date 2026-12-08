package com.aexm.colonynations.overhaul.region;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Save format of a {@link RegionStore} (design 14.1), gzip-compressed, versioned: geometry and signature, regions,
 * provinces, then each cell as a run-length list of region indices. A newer version than this build knows is refused
 * (the saved data keeps the bytes aside, as the territory save does). Pure.
 */
public final class RegionStoreCodec
{
    private static final int MAGIC = 0x434E5247; // "CNRG"

    private RegionStoreCodec()
    {
    }

    public static byte[] write(final RegionStore s) throws IOException
    {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes)))
        {
            out.writeInt(MAGIC);
            out.writeInt(RegionStore.VERSION);
            out.writeInt(s.parcelChunks);
            out.writeInt(s.cellChunks);
            out.writeUTF(s.signature == null ? "" : s.signature);
            out.writeInt(s.regions.size());
            for (final RegionRecord r : s.regions)
            {
                out.writeInt(RegionRecord.VERSION);
                out.writeUTF(r.id);
                out.writeUTF(r.neutralName);
                out.writeUTF(nz(r.name));
                out.writeUTF(nz(r.province));
                out.writeBoolean(r.island);
                out.writeInt(r.genX);
                out.writeInt(r.genZ);
                out.writeInt(r.siteX);
                out.writeInt(r.siteZ);
                out.writeDouble(r.suit);
                out.writeLong(r.hash);
                out.writeUTF(nz(r.climate));
                out.writeUTF(nz(r.settlement));
                out.writeInt(r.parcels);
                out.writeInt(r.sums.length);
                for (final double d : r.sums)
                {
                    out.writeDouble(d);
                }
            }
            out.writeInt(s.provinces.size());
            for (final ProvinceRecord p : s.provinces.values())
            {
                out.writeUTF(p.id);
                out.writeUTF(nz(p.name));
                out.writeInt(p.regions.size());
                for (final String r : p.regions)
                {
                    out.writeUTF(r);
                }
                out.writeUTF(nz(p.capital));
                out.writeUTF(nz(p.genCapital));
                out.writeBoolean(p.island);
            }
            final List<Long> keys = new ArrayList<>(s.cells.keySet());
            keys.sort(Long::compare);
            out.writeInt(keys.size());
            for (final long key : keys)
            {
                final int[] cell = s.cells.get(key);
                out.writeLong(key);
                out.writeInt(cell.length);
                int i = 0;
                final List<int[]> runs = new ArrayList<>();
                while (i < cell.length)
                {
                    int run = 1;
                    while (i + run < cell.length && cell[i + run] == cell[i])
                    {
                        run++;
                    }
                    runs.add(new int[] {cell[i], run});
                    i += run;
                }
                out.writeInt(runs.size());
                for (final int[] r : runs)
                {
                    out.writeInt(r[0]);
                    out.writeInt(r[1]);
                }
            }
        }
        return bytes.toByteArray();
    }

    public static RegionStore read(final byte[] data) throws IOException
    {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data))))
        {
            if (in.readInt() != MAGIC)
            {
                throw new IOException("not a region store");
            }
            final int version = in.readInt();
            if (version > RegionStore.VERSION || version < 1)
            {
                throw new IOException("region store version " + version + " is newer than this build reads (" + RegionStore.VERSION + ")");
            }
            final RegionStore s = new RegionStore(in.readInt(), in.readInt());
            if (s.parcelChunks < 1 || s.cellChunks < s.parcelChunks || s.cellChunks % s.parcelChunks != 0)
            {
                throw new IOException("bad geometry " + s.parcelChunks + "/" + s.cellChunks);
            }
            s.signature = in.readUTF();
            final int nr = in.readInt();
            for (int i = 0; i < nr; i++)
            {
                in.readInt(); // record version 1
                final String id = in.readUTF();
                final String neutral = in.readUTF();
                final String name = in.readUTF();
                final String province = in.readUTF();
                final boolean island = in.readBoolean();
                final RegionRecord r = new RegionRecord(id, neutral, in.readInt(), in.readInt());
                r.name = name.isEmpty() ? neutral : name;
                r.province = province.isEmpty() ? null : province;
                r.island = island;
                r.siteX = in.readInt();
                r.siteZ = in.readInt();
                r.suit = in.readDouble();
                r.hash = in.readLong();
                r.climate = nn(in.readUTF());
                r.settlement = nn(in.readUTF());
                r.parcels = in.readInt();
                final int ns = in.readInt();
                for (int k = 0; k < ns; k++)
                {
                    final double d = in.readDouble();
                    if (k < r.sums.length)
                    {
                        r.sums[k] = d;
                    }
                }
                s.regionIndex.put(id, s.regions.size());
                s.regions.add(r);
            }
            final int np = in.readInt();
            for (int i = 0; i < np; i++)
            {
                final ProvinceRecord p = new ProvinceRecord(in.readUTF(), in.readUTF());
                final int n = in.readInt();
                for (int k = 0; k < n; k++)
                {
                    p.regions.add(in.readUTF());
                }
                p.capital = nn(in.readUTF());
                p.genCapital = nn(in.readUTF());
                p.island = in.readBoolean();
                s.provinces.put(p.id, p);
            }
            final int nc = in.readInt();
            final int expected = s.cellParcels() * s.cellParcels();
            for (int i = 0; i < nc; i++)
            {
                final long key = in.readLong();
                final int len = in.readInt();
                if (len != expected)
                {
                    throw new IOException("cell of " + len + " parcels, expected " + expected);
                }
                final int[] cell = new int[len];
                final int runs = in.readInt();
                int at = 0;
                for (int k = 0; k < runs; k++)
                {
                    final int v = in.readInt();
                    final int run = in.readInt();
                    if (run <= 0 || at + run > len || v < -1 || v >= s.regions.size())
                    {
                        throw new IOException("bad run in cell " + key);
                    }
                    for (int j = 0; j < run; j++)
                    {
                        cell[at++] = v;
                    }
                }
                if (at != len)
                {
                    throw new IOException("short cell " + key);
                }
                s.cells.put(key, cell);
            }
            return s;
        }
    }

    private static String nz(final String s)
    {
        return s == null ? "" : s;
    }

    private static String nn(final String s)
    {
        return s == null || s.isEmpty() ? null : s;
    }

    /** Test helper: the cells of a store, for comparing two stores. */
    public static Map<Long, int[]> cells(final RegionStore s)
    {
        return s.cells;
    }
}
