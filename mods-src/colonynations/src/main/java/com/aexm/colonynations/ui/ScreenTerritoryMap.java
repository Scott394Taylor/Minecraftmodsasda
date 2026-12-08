package com.aexm.colonynations.ui;

import com.aexm.colonynations.config.TerritoryClientConfig;
import com.aexm.colonynations.network.TerritoryPalettePayload;
import com.aexm.colonynations.overhaul.client.RegionMapClient;
import com.aexm.colonynations.overhaul.client.RegionMapScreen;
import com.aexm.colonynations.territory.ClientTerritoryStore;
import com.aexm.colonynations.territory.RegionCodec;
import com.aexm.colonynations.territory.TerritoryColors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The built-in schematic territory map (spec 03 Phase 2: "the Faction panel's built-in schematic map without Xaero";
 * docs/territory/design.md section 8.7). Draws only what the server sent this player: chunks as squares in the
 * faction colour, a solid outline on every edge to land of another holder (spec 03 section 3.2, width from the client
 * config), contested chunks in stripes of both colours, settlement markers and the player. Fill fades as the map zooms
 * out so the outline stays readable. Drag to move, mouse wheel to zoom, R to centre on the player. Client only.
 */
public final class ScreenTerritoryMap extends Screen
{
    private static final int MARGIN = 20;
    private static final int LEGEND_WIDTH = 120;
    private static final int[] ZOOMS = {1, 2, 3, 4, 6, 8, 12, 16, 24, 32};
    private static final int BACKDROP = 0xFF15181C;
    private static final int FRAME = 0xFF505050;

    private double centreX;
    private double centreZ;
    private int zoom = -1;
    private boolean centred;
    private boolean dragging;
    private final int[] colors = new int[5];

    public ScreenTerritoryMap()
    {
        super(Component.translatable("colonynations.territory.map.title"));
    }

    @Override
    protected void init()
    {
        if (zoom < 0)
        {
            final int start = TerritoryClientConfig.loaded() ? TerritoryClientConfig.MAP_CHUNK_PIXELS.get() : 6;
            zoom = 0;
            for (int i = 0; i < ZOOMS.length; i++)
            {
                if (ZOOMS[i] <= start)
                {
                    zoom = i;
                }
            }
        }
        if (!centred)
        {
            recentre();
        }
    }

    private void recentre()
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player != null)
        {
            centreX = mc.player.getX();
            centreZ = mc.player.getZ();
            centred = true;
        }
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }

    private int ppc()
    {
        return ZOOMS[Math.max(0, Math.min(ZOOMS.length - 1, zoom))];
    }

    private int left()
    {
        return MARGIN + LEGEND_WIDTH;
    }

    private int top()
    {
        return MARGIN + 12;
    }

    private int right()
    {
        return width - MARGIN;
    }

    private int bottom()
    {
        return height - MARGIN - 12;
    }

    /** Chunk x (fractional) at the map's left edge. */
    private double chunkLeft()
    {
        return centreX / 16.0 - (right() - left()) / 2.0 / ppc();
    }

    private double chunkTop()
    {
        return centreZ / 16.0 - (bottom() - top()) / 2.0 / ppc();
    }

    private String dimension()
    {
        final Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? "" : mc.level.dimension().location().toString();
    }

    @Override
    public void render(final GuiGraphics g, final int mouseX, final int mouseY, final float partialTick)
    {
        super.render(g, mouseX, mouseY, partialTick);
        final int x0 = left();
        final int y0 = top();
        final int x1 = right();
        final int y1 = bottom();
        g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, FRAME);
        g.fill(x0, y0, x1, y1, BACKDROP);
        final String dim = dimension();
        g.enableScissor(x0, y0, x1, y1);
        if (TerritoryClient.layerOn())
        {
            drawChunks(g, dim, x0, y0, x1, y1);
            // spec 10 (overhaul design 1.3): region and province lines, then the names of explored, unclaimed regions
            RegionMapScreen.drawLines(g, dim, chunkLeft(), chunkTop(), ppc(), x0, y0, x1, y1);
            RegionMapScreen.drawNames(g, font, dim, chunkLeft(), chunkTop(), ppc(), x0, y0, x1, y1);
        }
        drawMarkers(g, dim, x0, y0, x1, y1);
        drawPlayer(g, x0, y0);
        g.disableScissor();
        if (TerritoryClient.STORE.regionCount(dim) == 0 && RegionMapClient.STORE.blockCount(dim) == 0)
        {
            final Component empty = Component.translatable("colonynations.territory.map.empty");
            final List<net.minecraft.util.FormattedCharSequence> lines = font.split(empty, Math.max(60, x1 - x0 - 20));
            int y = (y0 + y1) / 2 - lines.size() * 5;
            for (final net.minecraft.util.FormattedCharSequence line : lines)
            {
                g.drawString(font, line, (x0 + x1 - font.width(line)) / 2, y, 0xFFBBBBBB);
                y += 10;
            }
        }
        g.drawString(font, title, x0, MARGIN, 0xFFFFFFFF);
        g.drawString(font, Component.translatable("colonynations.territory.map.hint", FactionKeys.TERRITORY_MAP.getTranslatedKeyMessage()), x0, y1 + 4,
            0xFFAAAAAA);
        drawLegend(g, MARGIN, top());
        if (mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1 && (!TerritoryClientConfig.loaded() || TerritoryClientConfig.TOOLTIPS.get()))
        {
            final int cx = (int) Math.floor(chunkLeft() + (mouseX - x0) / (double) ppc());
            final int cz = (int) Math.floor(chunkTop() + (mouseY - y0) / (double) ppc());
            final List<Component> lines = new ArrayList<>();
            final List<Component> tip = TerritoryClient.layerOn() ? TerritoryClient.tooltip(dim, cx, cz) : null;
            if (tip != null)
            {
                lines.addAll(tip);
            }
            if (TerritoryClient.layerOn())
            {
                lines.addAll(RegionMapClient.tooltip(dim, cx, cz));
            }
            lines.add(Component.literal((cx << 4) + ", " + (cz << 4)).withStyle(s -> s.withColor(0x888888)));
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    /** Fills in runs along each row, then outlines the edges between different holders. */
    private void drawChunks(final GuiGraphics g, final String dim, final int x0, final int y0, final int x1, final int y1)
    {
        final ClientTerritoryStore store = TerritoryClient.STORE;
        final TerritoryColors.Style base = TerritoryClient.style();
        final int ppc = ppc();
        // spec 03 section 3.2: the fill fades at extreme zoom-out, the outline stays
        final double fade = Math.min(1.0, ppc / 4.0);
        final TerritoryColors.Style style = new TerritoryColors.Style((int) Math.round(base.fillAlpha() * fade), base.outlineAlpha(), base.stripes(),
            base.overrides());
        final int width = Math.max(1, Math.min(TerritoryClientConfig.loaded() ? TerritoryClientConfig.OUTLINE_WIDTH.get() : 2, ppc / 2));
        final double cl = chunkLeft();
        final double ct = chunkTop();
        final int cxFrom = (int) Math.floor(cl);
        final int czFrom = (int) Math.floor(ct);
        final int cxTo = (int) Math.ceil(cl + (x1 - x0) / (double) ppc);
        final int czTo = (int) Math.ceil(ct + (y1 - y0) / (double) ppc);
        for (int cz = czFrom; cz <= czTo; cz++)
        {
            final int sy = y0 + (int) Math.floor((cz - ct) * ppc);
            int runStart = Integer.MIN_VALUE;
            int runColor = 0;
            for (int cx = cxFrom; cx <= cxTo + 1; cx++)
            {
                final int sx = x0 + (int) Math.floor((cx - cl) * ppc);
                final int color = cx <= cxTo && TerritoryColors.colors(store, dim, cx, cz, style, colors) ? colors[0] : 0;
                if (runStart != Integer.MIN_VALUE && color != runColor)
                {
                    if (runColor != 0)
                    {
                        g.fill(runStart, sy, sx, sy + ppc, runColor);
                    }
                    runStart = Integer.MIN_VALUE;
                }
                if (runStart == Integer.MIN_VALUE)
                {
                    runStart = sx;
                    runColor = color;
                }
            }
        }
        for (int cz = czFrom; cz <= czTo; cz++)
        {
            final int sy = y0 + (int) Math.floor((cz - ct) * ppc);
            for (int cx = cxFrom; cx <= cxTo; cx++)
            {
                final int owner = RegionCodec.owner(store.cell(dim, cx, cz));
                if (owner == 0)
                {
                    continue;
                }
                final ClientTerritoryStore.Faction f = store.faction(owner);
                if (f == null)
                {
                    continue;
                }
                final int edge = TerritoryColors.argb(style.rgb(f), style.outlineAlpha());
                final int sx = x0 + (int) Math.floor((cx - cl) * ppc);
                if (RegionCodec.owner(store.cell(dim, cx, cz - 1)) != owner)
                {
                    g.fill(sx, sy, sx + ppc, sy + width, edge);
                }
                if (RegionCodec.owner(store.cell(dim, cx + 1, cz)) != owner)
                {
                    g.fill(sx + ppc - width, sy, sx + ppc, sy + ppc, edge);
                }
                if (RegionCodec.owner(store.cell(dim, cx, cz + 1)) != owner)
                {
                    g.fill(sx, sy + ppc - width, sx + ppc, sy + ppc, edge);
                }
                if (RegionCodec.owner(store.cell(dim, cx - 1, cz)) != owner)
                {
                    g.fill(sx, sy, sx + width, sy + ppc, edge);
                }
            }
        }
    }

    private void drawMarkers(final GuiGraphics g, final String dim, final int x0, final int y0, final int x1, final int y1)
    {
        if ((TerritoryClientConfig.loaded() && !TerritoryClientConfig.MARKERS.get()) || !dim.equals(TerritoryClient.dimension()))
        {
            return;
        }
        final double cl = chunkLeft();
        final double ct = chunkTop();
        final int ppc = ppc();
        for (final TerritoryPalettePayload.Marker m : TerritoryClient.markers())
        {
            final int sx = x0 + (int) Math.floor((m.x() / 16.0 - cl) * ppc);
            final int sy = y0 + (int) Math.floor((m.z() / 16.0 - ct) * ppc);
            if (sx < x0 - 40 || sx > x1 + 40 || sy < y0 - 10 || sy > y1 + 10)
            {
                continue;
            }
            final int rgb = TerritoryClient.rgbOf(TerritoryClient.STORE.faction(m.faction()));
            if (m.outpost() && !m.capital())
            {
                drawOutpost(g, sx, sy, rgb, m.approx());
                if (ppc >= 3)
                {
                    g.drawString(font, (m.approx() ? "~" : "") + m.name(), sx + 6, sy - 4, 0xFFEEEEEE);
                }
                continue;
            }
            final int r = m.capital() ? 4 : 3;
            final int frame = m.capital() ? 0xFFFFD24A : 0xFF202020;
            g.fill(sx - r, sy - r, sx + r + 1, sy + r + 1, frame);
            if (!m.approx())
            {
                g.fill(sx - r + 1, sy - r + 1, sx + r, sy + r, 0xFF000000 | rgb);
            }
            else
            {
                g.fill(sx - r + 1, sy - r + 1, sx + r, sy + r, BACKDROP);
            }
            if (ppc >= 3 || m.capital())
            {
                final String label = (m.approx() ? "~" : "") + m.name();
                g.drawString(font, label, sx + r + 3, sy - 4, m.capital() ? 0xFFFFE9A0 : 0xFFEEEEEE);
            }
        }
    }

    /**
     * Outposts Phase 3c (design 13): a walled-outpost marker, drawn from fills (original, no texture): a dark wall ring
     * with four corner towers around the faction's colour (the backdrop when the position is rounded).
     */
    private static void drawOutpost(final GuiGraphics g, final int sx, final int sy, final int rgb, final boolean approx)
    {
        final int wall = 0xFF3A3A36;
        final int tower = 0xFFB8B8B0;
        g.fill(sx - 3, sy - 3, sx + 4, sy + 4, wall);
        g.fill(sx - 2, sy - 2, sx + 3, sy + 3, approx ? BACKDROP : 0xFF000000 | rgb);
        g.fill(sx - 4, sy - 4, sx - 2, sy - 2, tower);
        g.fill(sx + 3, sy - 4, sx + 5, sy - 2, tower);
        g.fill(sx - 4, sy + 3, sx - 2, sy + 5, tower);
        g.fill(sx + 3, sy + 3, sx + 5, sy + 5, tower);
    }

    private void drawPlayer(final GuiGraphics g, final int x0, final int y0)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null)
        {
            return;
        }
        final int sx = x0 + (int) Math.floor((mc.player.getX() / 16.0 - chunkLeft()) * ppc());
        final int sy = y0 + (int) Math.floor((mc.player.getZ() / 16.0 - chunkTop()) * ppc());
        g.fill(sx - 3, sy - 3, sx + 4, sy + 4, 0xFF000000);
        g.fill(sx - 2, sy - 2, sx + 3, sy + 3, 0xFFFFFFFF);
    }

    private void drawLegend(final GuiGraphics g, final int x, final int y)
    {
        final List<TerritoryPalettePayload.Entry> entries = TerritoryClient.entries();
        int line = y;
        int shown = 0;
        for (int i = 0; i < entries.size(); i++)
        {
            if (line + 10 > bottom() - 20)
            {
                g.drawString(font, Component.translatable("colonynations.territory.map.legend_more", String.valueOf(entries.size() - shown)), x, line,
                    0xFFAAAAAA);
                break;
            }
            final TerritoryPalettePayload.Entry e = entries.get(i);
            final int rgb = TerritoryClient.rgbOf(TerritoryClient.STORE.faction(i + 1));
            g.fill(x, line, x + 8, line + 8, 0xFF000000 | rgb);
            final String name = font.plainSubstrByWidth(e.name().getString(), LEGEND_WIDTH - 16);
            g.drawString(font, name, x + 11, line, e.own() ? 0xFFFFFFFF : 0xFFDDDDDD);
            line += 11;
            shown++;
        }
        if (line < bottom() - 10)
        {
            final List<net.minecraft.util.FormattedCharSequence> note = font.split(Component.translatable("colonynations.territory.map.approx"),
                LEGEND_WIDTH - 4);
            int ny = bottom() - note.size() * 10;
            for (final net.minecraft.util.FormattedCharSequence l : note)
            {
                g.drawString(font, l, x, ny, 0xFF888888);
                ny += 10;
            }
        }
    }

    @Override
    public boolean mouseClicked(final double mouseX, final double mouseY, final int button)
    {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && mouseX >= left() && mouseX < right() && mouseY >= top() && mouseY < bottom())
        {
            dragging = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(final double mouseX, final double mouseY, final int button)
    {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(final double mouseX, final double mouseY, final int button, final double dragX, final double dragY)
    {
        if (dragging)
        {
            centreX -= dragX * 16.0 / ppc();
            centreZ -= dragY * 16.0 / ppc();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(final double mouseX, final double mouseY, final double scrollX, final double scrollY)
    {
        if (scrollY != 0)
        {
            zoom = Math.max(0, Math.min(ZOOMS.length - 1, zoom + (scrollY > 0 ? 1 : -1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(final int keyCode, final int scanCode, final int modifiers)
    {
        if (keyCode == GLFW.GLFW_KEY_R)
        {
            recentre();
            return true;
        }
        if (FactionKeys.TERRITORY_MAP.matches(keyCode, scanCode))
        {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
