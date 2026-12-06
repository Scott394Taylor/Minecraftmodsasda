package com.aexm.colonynations.territory;

import java.util.Map;

/**
 * Colours of the territory layer (spec 03 sections 3.1 and 3.2, the FTB-style look; design.md section 8.4), shared by
 * the Xaero overlay and the built-in schematic map so the two never disagree. Pure.
 * <ul>
 *   <li>Fill: the holder's colour at the fill opacity.</li>
 *   <li>Outline: each side of the chunk that borders land not held by the same faction (another faction, or nobody)
 *       gets the holder's colour at the outline opacity, so a territory has a solid edge and no inner lines.</li>
 *   <li>Contested: the fill alternates between the holder's and the challenger's colours in diagonal stripes
 *       ((x + z) even: holder, odd: challenger).</li>
 * </ul>
 * Xaero's chunk highlighter takes five colours: centre, then the north (z - 1), east (x + 1), south (z + 1) and west
 * (x - 1) edges, each packed as {@code blue << 24 | green << 16 | red << 8 | alpha} (ground-truth.md section 1; the
 * edge order is read from one addon's source and checked in game, R-T11).
 */
public final class TerritoryColors
{
    /** Fill and outline opacity (0 to 255), whether contested stripes show, and this player's colour per faction id. */
    public record Style(int fillAlpha, int outlineAlpha, boolean stripes, Map<String, Integer> overrides)
    {
        public Style
        {
            overrides = overrides == null ? Map.of() : Map.copyOf(overrides);
        }

        /** The faction's colour as drawn: the player's override, else the faction's own. */
        public int rgb(final ClientTerritoryStore.Faction f)
        {
            final Integer o = overrides.get(f.id());
            return o != null ? o & 0xFFFFFF : f.rgb();
        }

        public int hash()
        {
            return ((fillAlpha * 31 + outlineAlpha) * 2 + (stripes ? 1 : 0)) * 31 + overrides.hashCode();
        }
    }

    public static final int[] DX = {0, 0, 1, 0, -1};
    public static final int[] DZ = {0, -1, 0, 1, 0};

    private TerritoryColors()
    {
    }

    /** Xaero's channel order. */
    public static int xaero(final int rgb, final int alpha)
    {
        final int r = (rgb >> 16) & 0xFF;
        final int g = (rgb >> 8) & 0xFF;
        final int b = rgb & 0xFF;
        return (b << 24) | (g << 16) | (r << 8) | (alpha & 0xFF);
    }

    /** Minecraft's GUI order (0xAARRGGBB). */
    public static int argb(final int rgb, final int alpha)
    {
        return ((alpha & 0xFF) << 24) | (rgb & 0xFFFFFF);
    }

    /**
     * Writes the chunk's five colours as 0xAARRGGBB into {@code out} (centre, north, east, south, west). Returns false
     * (and leaves {@code out} alone) when this client sees no holder for the chunk.
     */
    public static boolean colors(final ClientTerritoryStore store, final String dimension, final int cx, final int cz, final Style style,
                                 final int[] out)
    {
        final int cell = store.cell(dimension, cx, cz);
        final ClientTerritoryStore.Faction owner = store.faction(RegionCodec.owner(cell));
        if (owner == null)
        {
            return false;
        }
        final int ownerRgb = style.rgb(owner);
        int fillRgb = ownerRgb;
        final ClientTerritoryStore.Faction challenger = store.faction(RegionCodec.challenger(cell));
        if (style.stripes() && challenger != null && ((cx + cz) & 1) != 0)
        {
            fillRgb = style.rgb(challenger);
        }
        final int fill = argb(fillRgb, style.fillAlpha());
        out[0] = fill;
        final int ownerIndex = RegionCodec.owner(cell);
        for (int side = 1; side <= 4; side++)
        {
            final int n = RegionCodec.owner(store.cell(dimension, cx + DX[side], cz + DZ[side]));
            out[side] = n == ownerIndex ? fill : argb(ownerRgb, style.outlineAlpha());
        }
        return true;
    }

    /** {@link #colors} converted to Xaero's channel order. */
    public static boolean xaeroColors(final ClientTerritoryStore store, final String dimension, final int cx, final int cz, final Style style,
                                      final int[] out)
    {
        if (!colors(store, dimension, cx, cz, style, out))
        {
            return false;
        }
        for (int i = 0; i < 5; i++)
        {
            out[i] = xaero(out[i] & 0xFFFFFF, out[i] >>> 24);
        }
        return true;
    }

    /**
     * Repaint hash of a region: its own version, its four side neighbours' (their cells decide this region's edge
     * outlines), the palette version and the style. Changes exactly when something drawn in the region may change.
     */
    public static int regionHash(final ClientTerritoryStore store, final String dimension, final int rx, final int rz, final Style style)
    {
        int h = store.regionVersion(dimension, rx, rz);
        for (int side = 1; side <= 4; side++)
        {
            h = h * 31 + store.regionVersion(dimension, rx + DX[side], rz + DZ[side]);
        }
        h = h * 31 + store.paletteVersion();
        return h * 31 + style.hash();
    }
}
