package com.aexm.colonynations.overhaul.client;

import com.aexm.colonynations.overhaul.config.OverhaulClientConfig;
import com.aexm.colonynations.overhaul.map.RegionLayer;
import com.aexm.colonynations.overhaul.map.RegionLines;
import com.aexm.colonynations.territory.RegionCodec;
import com.aexm.colonynations.ui.TerritoryClient;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The region layer on Territory 03's schematic map (F6; design 1.3): the owned-region tint outside territory, region
 * lines (one pixel, one side) and province lines (one pixel on each side), never over a territory outline, and the
 * names and resource icons of explored, unclaimed regions at their sites. Called by {@code ui/ScreenTerritoryMap}.
 * Client only.
 */
public final class RegionMapScreen
{
    /** Item icons for {@code CellResult.RESOURCES}: farmland, timber, stone, ore, fish, emerald. */
    private static ItemStack[] icons;
    private static final int NAME = 0xFFE8D28C;
    private static final int MAX_NAMES = 256;

    private RegionMapScreen()
    {
    }

    /**
     * Draws tint and lines for the chunks on screen.
     *
     * @param cl  chunk x (fractional) at the map's left edge
     * @param ct  chunk z at its top edge
     * @param ppc pixels per chunk
     */
    public static void drawLines(final GuiGraphics g, final String dim, final double cl, final double ct, final int ppc, final int x0, final int y0,
                                 final int x1, final int y1)
    {
        final RegionLines.Style style = RegionMapClient.style();
        if (!style.on() || ppc < 2 || RegionMapClient.STORE.blockCount(dim) == 0)
        {
            return;
        }
        final int cxFrom = (int) Math.floor(cl);
        final int czFrom = (int) Math.floor(ct);
        final int cxTo = (int) Math.ceil(cl + (x1 - x0) / (double) ppc);
        final int czTo = (int) Math.ceil(ct + (y1 - y0) / (double) ppc);
        for (int cz = czFrom; cz <= czTo; cz++)
        {
            final int sy = y0 + (int) Math.floor((cz - ct) * ppc);
            for (int cx = cxFrom; cx <= cxTo; cx++)
            {
                final RegionLayer.Entry e = RegionMapClient.STORE.entry(dim, cx, cz);
                if (e == null)
                {
                    continue;
                }
                final int sx = x0 + (int) Math.floor((cx - cl) * ppc);
                final int owner = RegionCodec.owner(TerritoryClient.STORE.cell(dim, cx, cz));
                if (owner == 0)
                {
                    final int tint = RegionLines.tint(e, style, RegionMapClient::ownerRgb);
                    if (tint != 0)
                    {
                        g.fill(sx, sy, sx + ppc, sy + ppc, tint);
                    }
                }
                for (int side = 1; side <= 4; side++)
                {
                    final int nx = cx + RegionLines.DX[side];
                    final int nz = cz + RegionLines.DZ[side];
                    final int line = RegionLines.line(e, RegionMapClient.STORE.entry(dim, nx, nz), style);
                    if (line == 0 || owner != 0 && RegionCodec.owner(TerritoryClient.STORE.cell(dim, nx, nz)) != owner)
                    {
                        continue; // no boundary, or the territory outline is drawn there
                    }
                    switch (side)
                    {
                        case 1 -> g.fill(sx, sy, sx + ppc, sy + 1, line);
                        case 2 -> g.fill(sx + ppc - 1, sy, sx + ppc, sy + ppc, line);
                        case 3 -> g.fill(sx, sy + ppc - 1, sx + ppc, sy + ppc, line);
                        default -> g.fill(sx, sy, sx + 1, sy + ppc, line);
                    }
                }
            }
        }
    }

    /** Names and up to two resource icons of explored, unclaimed regions, at their sites (from 3 pixels per chunk). */
    public static void drawNames(final GuiGraphics g, final Font font, final String dim, final double cl, final double ct, final int ppc, final int x0,
                                 final int y0, final int x1, final int y1)
    {
        if (!RegionMapClient.style().on() || !OverhaulClientConfig.names() || ppc < 3)
        {
            return;
        }
        int drawn = 0;
        for (final RegionLayer.Entry e : RegionMapClient.STORE.named(dim))
        {
            if (e.settled() || e.name().isEmpty())
            {
                continue;
            }
            final int sx = x0 + (int) Math.floor((e.siteX() + 0.5 - cl) * ppc);
            final int sy = y0 + (int) Math.floor((e.siteZ() + 0.5 - ct) * ppc);
            if (sx < x0 - 80 || sx > x1 + 80 || sy < y0 - 10 || sy > y1 + 10)
            {
                continue;
            }
            final int w = font.width(e.name());
            g.drawString(font, e.name(), sx - w / 2, sy - 4, NAME);
            int ix = sx + w / 2 + 2;
            for (final int r : new int[] {e.res1(), e.res2()})
            {
                final ItemStack icon = icon(r);
                if (icon != null)
                {
                    g.pose().pushPose();
                    g.pose().translate(ix, sy - 4, 0);
                    g.pose().scale(0.5f, 0.5f, 1f);
                    g.renderItem(icon, 0, 0);
                    g.pose().popPose();
                    ix += 9;
                }
            }
            if (++drawn >= MAX_NAMES)
            {
                return;
            }
        }
    }

    private static ItemStack icon(final int res)
    {
        if (icons == null)
        {
            icons = new ItemStack[] {new ItemStack(Items.WHEAT), new ItemStack(Items.OAK_LOG), new ItemStack(Items.STONE), new ItemStack(Items.IRON_ORE),
                new ItemStack(Items.COD), new ItemStack(Items.EMERALD)};
        }
        return res < 1 || res > icons.length ? null : icons[res - 1];
    }
}
