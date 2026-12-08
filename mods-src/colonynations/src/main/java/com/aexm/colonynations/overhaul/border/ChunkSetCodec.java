package com.aexm.colonynations.overhaul.border;

import com.aexm.colonynations.territory.Grid;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A set of chunks as a short string for Colony Nations' JSON save (design 14.1: chunk sets stored compactly): each
 * chunk relative to an origin (the settlement's chunk) packed in 32 bits, sorted, as varint gaps, in Base64. A border
 * of a few thousand chunks takes a few kilobytes. Chunks farther than 32,767 chunks from the origin cannot be stored
 * and are left out (no border reaches that far). Pure.
 */
public final class ChunkSetCodec
{
    private static final int SPAN = 32768;

    private ChunkSetCodec()
    {
    }

    public static String encode(final Collection<Long> chunks, final int originX, final int originZ)
    {
        if (chunks == null || chunks.isEmpty())
        {
            return "";
        }
        final long[] packed = new long[chunks.size()];
        int n = 0;
        for (final long k : chunks)
        {
            final int dx = Grid.x(k) - originX;
            final int dz = Grid.z(k) - originZ;
            if (dx < -SPAN || dx >= SPAN || dz < -SPAN || dz >= SPAN)
            {
                continue;
            }
            packed[n++] = ((long) (dx + SPAN) << 16) | (dz + SPAN);
        }
        final long[] sorted = Arrays.copyOf(packed, n);
        Arrays.sort(sorted);
        final ByteArrayOutputStream out = new ByteArrayOutputStream(n * 2 + 8);
        long last = -1;
        for (final long v : sorted)
        {
            long gap = v - last - 1; // distinct values: gaps are >= 0
            last = v;
            while ((gap & ~0x7FL) != 0)
            {
                out.write((int) ((gap & 0x7F) | 0x80));
                gap >>>= 7;
            }
            out.write((int) gap);
        }
        return Base64.getEncoder().withoutPadding().encodeToString(out.toByteArray());
    }

    /** The chunks of {@code text}, in ascending packed order; empty for null, blank or unreadable text. */
    public static Set<Long> decode(final String text, final int originX, final int originZ)
    {
        final Set<Long> out = new LinkedHashSet<>();
        if (text == null || text.isBlank())
        {
            return out;
        }
        final byte[] bytes;
        try
        {
            bytes = Base64.getDecoder().decode(text);
        }
        catch (final IllegalArgumentException e)
        {
            return out;
        }
        long last = -1;
        int i = 0;
        while (i < bytes.length)
        {
            long gap = 0;
            int shift = 0;
            while (i < bytes.length)
            {
                final int b = bytes[i++] & 0xFF;
                gap |= (long) (b & 0x7F) << shift;
                shift += 7;
                if ((b & 0x80) == 0 || shift > 56)
                {
                    break;
                }
            }
            final long v = last + 1 + gap;
            last = v;
            final int dx = (int) (v >>> 16) - SPAN;
            final int dz = (int) (v & 0xFFFF) - SPAN;
            out.add(Grid.key(originX + dx, originZ + dz));
        }
        return out;
    }
}
