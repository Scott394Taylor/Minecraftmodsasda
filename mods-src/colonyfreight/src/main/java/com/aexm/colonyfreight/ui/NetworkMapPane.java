package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.net.DispatchViewPayload;
import com.aexm.colonyfreight.network.MapProjection;
import com.ldtteam.blockui.BOGuiGraphics;
import com.ldtteam.blockui.Pane;

/**
 * Phase 6 Network Map (docs/04): a flat top-down view of the colony drawn with plain rectangles, north up.
 * Player-drawn district boxes are outlined in their district colour, huts are small dots in their district colour,
 * the Warehouse is a large black square, Depots blue squares, Freight Docks brown squares, and the busiest delivery
 * routes of the last 7 days are red lines (thicker = more stacks). No textures are needed.
 */
public class NetworkMapPane extends Pane
{
    private static final int[] GROUP_COLORS = {
        0xFF2E7D32, 0xFF1565C0, 0xFF6A1B9A, 0xFFEF6C00, 0xFF00838F, 0xFFAD1457, 0xFF9E9D24, 0xFF4E342E
    };
    private static final int NO_GROUP = 0xFF757575;
    private static final int BACKGROUND = 0x22000000;
    private static final int ROUTE = 0xB0C62828;

    private DispatchViewPayload.MapData data = DispatchViewPayload.MapData.empty();

    public void setData(final DispatchViewPayload.MapData data)
    {
        this.data = data == null ? DispatchViewPayload.MapData.empty() : data;
    }

    @Override
    public void drawSelf(final BOGuiGraphics g, final double mx, final double my)
    {
        final int ox = getX();
        final int oy = getY();
        final int w = getWidth();
        final int h = getHeight();
        g.fill(ox, oy, ox + w, oy + h, BACKGROUND);
        if (data.points().isEmpty())
        {
            return;
        }
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (final DispatchViewPayload.MapPoint p : data.points())
        {
            minX = Math.min(minX, p.x());
            minZ = Math.min(minZ, p.z());
            maxX = Math.max(maxX, p.x());
            maxZ = Math.max(maxZ, p.z());
        }
        for (final DispatchViewPayload.MapBox b : data.boxes())
        {
            minX = Math.min(minX, b.minX());
            minZ = Math.min(minZ, b.minZ());
            maxX = Math.max(maxX, b.maxX());
            maxZ = Math.max(maxZ, b.maxZ());
        }
        final MapProjection proj = MapProjection.fit(minX, minZ, maxX, maxZ, w, h, 4, 48);

        for (final DispatchViewPayload.MapBox b : data.boxes())
        {
            final int c = color(b.group());
            final int x1 = ox + proj.px(b.minX());
            final int y1 = oy + proj.py(b.minZ());
            final int x2 = ox + proj.px(b.maxX());
            final int y2 = oy + proj.py(b.maxZ());
            g.fill(x1, y1, x2 + 1, y1 + 1, c);
            g.fill(x1, y2, x2 + 1, y2 + 1, c);
            g.fill(x1, y1, x1 + 1, y2 + 1, c);
            g.fill(x2, y1, x2 + 1, y2 + 1, c);
        }
        for (final DispatchViewPayload.MapLine l : data.lines())
        {
            line(g, ox + proj.px(l.x1()), oy + proj.py(l.z1()), ox + proj.px(l.x2()), oy + proj.py(l.z2()), Math.max(1, l.weight()), ROUTE);
        }
        for (final DispatchViewPayload.MapPoint p : data.points())
        {
            final int x = ox + proj.px(p.x());
            final int y = oy + proj.py(p.z());
            switch (p.kind())
            {
                case DispatchViewPayload.MapPoint.WAREHOUSE -> square(g, x, y, 5, 0xFF000000);
                case DispatchViewPayload.MapPoint.DEPOT -> square(g, x, y, 4, 0xFF0D47A1);
                case DispatchViewPayload.MapPoint.DOCK -> square(g, x, y, 4, 0xFF795548);
                default -> square(g, x, y, 2, color(p.group()));
            }
        }
    }

    private static int color(final int group)
    {
        return group < 0 ? NO_GROUP : GROUP_COLORS[group % GROUP_COLORS.length];
    }

    private static void square(final BOGuiGraphics g, final int cx, final int cy, final int size, final int color)
    {
        final int half = size / 2;
        g.fill(cx - half, cy - half, cx - half + size, cy - half + size, color);
    }

    /** A straight line of square dots (Bresenham), {@code thick} pixels wide. */
    private static void line(final BOGuiGraphics g, final int x0, final int y0, final int x1, final int y1, final int thick, final int color)
    {
        int x = x0;
        int y = y0;
        final int dx = Math.abs(x1 - x0);
        final int dy = -Math.abs(y1 - y0);
        final int sx = x0 < x1 ? 1 : -1;
        final int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        for (int guard = 0; guard < 2048; guard++)
        {
            g.fill(x, y, x + thick, y + thick, color);
            if (x == x1 && y == y1)
            {
                break;
            }
            final int e2 = 2 * err;
            if (e2 >= dy)
            {
                err += dy;
                x += sx;
            }
            if (e2 <= dx)
            {
                err += dx;
                y += sy;
            }
        }
    }
}
