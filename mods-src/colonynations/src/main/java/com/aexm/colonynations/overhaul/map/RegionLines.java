package com.aexm.colonynations.overhaul.map;

import java.util.function.ToIntFunction;

/**
 * Colours of the region layer (design 1.3), added to Territory 03's chunk colours for Xaero's maps and the schematic map
 * so they never disagree. Pure. Five colours per chunk, as {@code territory/TerritoryColors}: centre, then the north
 * (z - 1), east (x + 1), south (z + 1) and west (x - 1) edges, each 0xAARRGGBB here; an edge in the centre's colour draws
 * no line.
 * <ul>
 *   <li>Region boundary: a thin line in a neutral grey, drawn on one side only (by the chunk whose region has the lower
 *       key).</li>
 *   <li>Province boundary: a stronger colour and alpha, drawn on both sides, so it reads twice as thick (Xaero sets the
 *       line width itself, R-T12, R-V5).</li>
 *   <li>No line where the neighbour is in no region (open ocean, land no site reaches, a cell not generated yet).</li>
 *   <li>Territory first: where 03 draws a faction outline on an edge, that edge keeps it.</li>
 *   <li>Tint: a chunk of an owned region with no territory fill gets the owner's colour at a light alpha (10% by default),
 *       only for factions the viewer may see.</li>
 * </ul>
 */
public final class RegionLines
{
    /** Whether the layer shows, the two line colours (0xAARRGGBB) and the tint alpha (0..255). */
    public record Style(boolean on, int region, int province, int tintAlpha)
    {
        public int hash()
        {
            return ((on ? 1 : 2) * 31 + region) * 31 * 31 + province * 31 + tintAlpha;
        }
    }

    public static final int[] DX = {0, 0, 1, 0, -1};
    public static final int[] DZ = {0, -1, 0, 1, 0};

    private RegionLines()
    {
    }

    /**
     * Adds the region layer to a chunk's colours.
     *
     * @param territory true when {@code out} already holds Territory 03's colours for this chunk
     * @param ownerRgb  a faction's colour (0xRRGGBB) as this viewer draws it, or -1 when unknown
     * @return whether anything is drawn (territory or region layer)
     */
    public static boolean apply(final ClientRegionStore store, final String dimension, final int cx, final int cz, final Style style,
                                final boolean territory, final ToIntFunction<String> ownerRgb, final int[] out)
    {
        if (!style.on())
        {
            return territory;
        }
        final RegionLayer.Entry e = store.entry(dimension, cx, cz);
        if (e == null)
        {
            return territory;
        }
        boolean drawn = territory;
        if (!territory)
        {
            final int tint = tint(e, style, ownerRgb);
            for (int i = 0; i < 5; i++)
            {
                out[i] = tint;
            }
            drawn = tint != 0;
        }
        for (int side = 1; side <= 4; side++)
        {
            if (territory && out[side] != out[0])
            {
                continue;
            }
            final int line = line(e, store.entry(dimension, cx + DX[side], cz + DZ[side]), style);
            if (line != 0)
            {
                out[side] = line;
                drawn = true;
            }
        }
        return drawn;
    }

    /** True when the region layer alone draws something on this chunk (Xaero asks before it asks for colours). */
    public static boolean drawn(final ClientRegionStore store, final String dimension, final int cx, final int cz, final Style style,
                                final ToIntFunction<String> ownerRgb)
    {
        if (!style.on())
        {
            return false;
        }
        final RegionLayer.Entry e = store.entry(dimension, cx, cz);
        if (e == null)
        {
            return false;
        }
        if (tint(e, style, ownerRgb) != 0)
        {
            return true;
        }
        for (int side = 1; side <= 4; side++)
        {
            if (line(e, store.entry(dimension, cx + DX[side], cz + DZ[side]), style) != 0)
            {
                return true;
            }
        }
        return false;
    }

    /** The line between a chunk's region and its neighbour's, from the chunk's side: 0 for none. */
    public static int line(final RegionLayer.Entry e, final RegionLayer.Entry n, final Style style)
    {
        if (n == null || n.key() == e.key())
        {
            return 0;
        }
        if (n.province() != e.province())
        {
            return style.province();
        }
        return e.key() < n.key() ? style.region() : 0;
    }

    /** The owned-region tint of a chunk outside any territory (0xAARRGGBB), or 0. */
    public static int tint(final RegionLayer.Entry e, final Style style, final ToIntFunction<String> ownerRgb)
    {
        if (style.tintAlpha() <= 0 || e.owner().isEmpty())
        {
            return 0;
        }
        final int rgb = ownerRgb.applyAsInt(e.owner());
        return rgb < 0 ? 0 : (style.tintAlpha() & 0xFF) << 24 | (rgb & 0xFFFFFF);
    }

    /**
     * Repaint hash of a 32 x 32-chunk map region for the region layer: its block's version and its four side
     * neighbours' (their regions decide this one's edge lines) and the style.
     */
    public static int hash(final ClientRegionStore store, final String dimension, final int rx, final int rz, final Style style)
    {
        int h = store.version(dimension, rx, rz);
        for (int side = 1; side <= 4; side++)
        {
            h = h * 31 + store.version(dimension, rx + DX[side], rz + DZ[side]);
        }
        return h * 31 + style.hash();
    }
}
