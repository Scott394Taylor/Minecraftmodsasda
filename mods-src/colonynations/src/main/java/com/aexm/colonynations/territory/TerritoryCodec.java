package com.aexm.colonynations.territory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Binary save of one dimension's territory (spec 03 "per-dimension territory store ... versioned"): the terrain cache,
 * the colony claims seen, and the owner map with its hysteresis state, per 32 x 32-chunk region, gzipped. Influence
 * fields are not saved; they are recomputed after loading (the saved owners stand until then). Terrain classified under
 * other {@code terrain_costs} data (another signature) is dropped and sampled again. Pure.
 */
public final class TerritoryCodec
{
    public static final int VERSION = 1;

    private TerritoryCodec()
    {
    }

    public static byte[] write(final TerritoryEngine e) throws IOException
    {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes)))
        {
            out.writeInt(VERSION);
            out.writeUTF(e.terrain.signature == null ? "" : e.terrain.signature);
            final var flagRegions = e.terrain.flags.regionKeys();
            out.writeInt(flagRegions.size());
            for (final long rk : flagRegions)
            {
                out.writeLong(rk);
                writeBytes(out, e.terrain.flags.region(rk));
                writeBytes(out, e.terrain.rule.region(rk));
                writeShorts(out, e.terrain.height.region(rk));
            }
            final var claimRegions = e.claims.regionKeys();
            out.writeInt(claimRegions.size());
            for (final long rk : claimRegions)
            {
                out.writeLong(rk);
                final int[] cells = e.claims.region(rk);
                for (int i = 0; i < Grid.CELLS; i++)
                {
                    out.writeInt(cells[i]);
                }
            }
            final TerritoryMap m = e.map;
            out.writeInt(m.factions.size());
            for (final String f : m.factions)
            {
                out.writeUTF(f);
            }
            final var mapRegions = m.owner.regionKeys();
            out.writeInt(mapRegions.size());
            for (final long rk : mapRegions)
            {
                out.writeLong(rk);
                writeShorts(out, m.owner.region(rk));
                writeShorts(out, m.runnerUp.region(rk));
                writeShorts(out, m.pending.region(rk));
                writeBytes(out, m.pendingCount.region(rk));
                writeBytes(out, m.flags.region(rk));
                writeFloats(out, m.top.region(rk));
                writeFloats(out, m.second.region(rk));
            }
        }
        return bytes.toByteArray();
    }

    /** Reads a save into an empty engine. Returns a note on what was dropped, or null. */
    public static String read(final TerritoryEngine e, final byte[] data) throws IOException
    {
        String note = null;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data))))
        {
            final int version = in.readInt();
            if (version != VERSION)
            {
                return "territory save version " + version + " is not " + VERSION + "; recomputing from scratch";
            }
            final String signature = in.readUTF();
            final boolean keepTerrain = signature.equals(e.rules().signature());
            final int terrainRegions = in.readInt();
            for (int r = 0; r < terrainRegions; r++)
            {
                final long rk = in.readLong();
                final byte[] flags = readBytes(in);
                final byte[] rule = readBytes(in);
                final short[] height = readShorts(in);
                if (keepTerrain)
                {
                    e.terrain.flags.putRegion(rk, flags);
                    e.terrain.rule.putRegion(rk, rule);
                    e.terrain.height.putRegion(rk, height);
                }
            }
            e.terrain.recount();
            if (!keepTerrain && terrainRegions > 0)
            {
                note = "terrain_costs data changed; terrain will be sampled again";
            }
            final int claimRegions = in.readInt();
            for (int r = 0; r < claimRegions; r++)
            {
                final long rk = in.readLong();
                final int[] cells = new int[Grid.CELLS];
                for (int i = 0; i < Grid.CELLS; i++)
                {
                    cells[i] = in.readInt();
                }
                e.claims.putRegion(rk, cells);
            }
            final TerritoryMap m = e.map;
            final int factions = in.readInt();
            for (int i = 0; i < factions; i++)
            {
                m.factions.add(in.readUTF());
            }
            final int mapRegions = in.readInt();
            for (int r = 0; r < mapRegions; r++)
            {
                final long rk = in.readLong();
                m.owner.putRegion(rk, readShorts(in));
                m.runnerUp.putRegion(rk, readShorts(in));
                m.pending.putRegion(rk, readShorts(in));
                m.pendingCount.putRegion(rk, readBytes(in));
                m.flags.putRegion(rk, readBytes(in));
                final float[] top = readFloats(in);
                final float[] second = readFloats(in);
                for (int i = 0; i < Grid.CELLS; i++)
                {
                    final int x = Grid.cellX(Grid.x(rk), i);
                    final int z = Grid.cellZ(Grid.z(rk), i);
                    if (top[i] != 0f) m.top.set(x, z, top[i]);
                    if (second[i] != 0f) m.second.set(x, z, second[i]);
                }
            }
        }
        return note;
    }

    private static void writeBytes(final DataOutputStream out, final byte[] a) throws IOException
    {
        out.write(a == null ? new byte[Grid.CELLS] : a);
    }

    private static void writeShorts(final DataOutputStream out, final short[] a) throws IOException
    {
        for (int i = 0; i < Grid.CELLS; i++)
        {
            out.writeShort(a == null ? 0 : a[i]);
        }
    }

    private static void writeFloats(final DataOutputStream out, final float[] a) throws IOException
    {
        for (int i = 0; i < Grid.CELLS; i++)
        {
            out.writeFloat(a == null ? 0f : a[i]);
        }
    }

    private static byte[] readBytes(final DataInputStream in) throws IOException
    {
        final byte[] a = new byte[Grid.CELLS];
        in.readFully(a);
        return a;
    }

    private static short[] readShorts(final DataInputStream in) throws IOException
    {
        final short[] a = new short[Grid.CELLS];
        for (int i = 0; i < Grid.CELLS; i++)
        {
            a[i] = in.readShort();
        }
        return a;
    }

    private static float[] readFloats(final DataInputStream in) throws IOException
    {
        final float[] a = new float[Grid.CELLS];
        for (int i = 0; i < Grid.CELLS; i++)
        {
            a[i] = in.readFloat();
        }
        return a;
    }
}
