package com.aexm.colonynations.territory;

import java.io.ByteArrayOutputStream;

/**
 * Run-length code for one 32 x 32 region of the territory layer as a client sees it (spec 03 section 3.4; design.md
 * section 8.2). A cell is an int: the owner's palette index (bits 0 to 11, 0 = nobody) plus, for a contested chunk the
 * viewer may see, the challenger's palette index in bits 12 to 23. The code is a list of (cell, run length) pairs, both
 * as unsigned LEB128 varints, covering the 1024 cells in {@link Grid} order. Pure.
 */
public final class RegionCodec
{
    public static final int OWNER_MASK = 0xFFF;
    public static final int CHALLENGER_SHIFT = 12;
    /** Most factions one palette can name. */
    public static final int MAX_PALETTE = OWNER_MASK;

    private RegionCodec()
    {
    }

    public static int cell(final int owner, final int challenger)
    {
        return (owner & OWNER_MASK) | ((challenger & OWNER_MASK) << CHALLENGER_SHIFT);
    }

    public static int owner(final int cell)
    {
        return cell & OWNER_MASK;
    }

    /** The challenger's palette index if the viewer may see the chunk as contested, else 0. */
    public static int challenger(final int cell)
    {
        return (cell >>> CHALLENGER_SHIFT) & OWNER_MASK;
    }

    public static byte[] encode(final int[] cells)
    {
        if (cells.length != Grid.CELLS)
        {
            throw new IllegalArgumentException("a region has " + Grid.CELLS + " cells, not " + cells.length);
        }
        final ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        int i = 0;
        while (i < cells.length)
        {
            final int v = cells[i];
            int run = 1;
            while (i + run < cells.length && cells[i + run] == v)
            {
                run++;
            }
            varint(out, v);
            varint(out, run);
            i += run;
        }
        return out.toByteArray();
    }

    /** Decodes {@link #encode}; throws IllegalArgumentException on a malformed code (the client then drops the region). */
    public static int[] decode(final byte[] data)
    {
        final int[] cells = new int[Grid.CELLS];
        final int[] pos = {0};
        int i = 0;
        while (i < cells.length)
        {
            final int v = readVarint(data, pos);
            final int run = readVarint(data, pos);
            if (run <= 0 || i + run > cells.length)
            {
                throw new IllegalArgumentException("bad run " + run + " at cell " + i);
            }
            for (int k = 0; k < run; k++)
            {
                cells[i++] = v;
            }
        }
        if (pos[0] != data.length)
        {
            throw new IllegalArgumentException("trailing bytes after 1024 cells");
        }
        return cells;
    }

    private static void varint(final ByteArrayOutputStream out, int v)
    {
        while ((v & ~0x7F) != 0)
        {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }

    private static int readVarint(final byte[] data, final int[] pos)
    {
        int v = 0;
        int shift = 0;
        while (true)
        {
            if (pos[0] >= data.length || shift > 28)
            {
                throw new IllegalArgumentException("truncated varint");
            }
            final int b = data[pos[0]++] & 0xFF;
            v |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0)
            {
                return v;
            }
            shift += 7;
        }
    }
}
