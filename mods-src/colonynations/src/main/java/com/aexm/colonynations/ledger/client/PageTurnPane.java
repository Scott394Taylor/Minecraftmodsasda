package com.aexm.colonynations.ledger.client;

import com.ldtteam.blockui.BOGuiGraphics;
import com.ldtteam.blockui.Pane;

/**
 * The page-turn animation (docs/ledger/ground-truth.md section 1.6): a leaf of parchment sweeps across the page in
 * {@link #MILLIS} milliseconds, timed from the clock because BlockUI passes no partial tick to panes. Render timing only;
 * it changes no game state (audit fix S09-2). Never takes a click, so the page under it stays usable; any click on the
 * book stops it.
 */
public class PageTurnPane extends Pane
{
    static final long MILLIS = 180;

    private static final int LEAF = 0xE0E9DDBF;
    private static final int SHADOW = 0x50000000;

    private long start = -1;
    private boolean forward = true;

    public void start(final boolean forward)
    {
        this.forward = forward;
        this.start = System.nanoTime();
    }

    public void stop()
    {
        start = -1;
    }

    @Override
    public boolean canHandleClick(final double mx, final double my)
    {
        return false;
    }

    /** Never "under the mouse", so the wheel and hover reach the page beneath it (BlockUI picks the topmost pane). */
    @Override
    public boolean isPointInPane(final double mx, final double my)
    {
        return false;
    }

    @Override
    public void drawSelf(final BOGuiGraphics g, final double mx, final double my)
    {
        if (start < 0)
        {
            return;
        }
        final double t = (System.nanoTime() - start) / 1_000_000.0 / MILLIS;
        if (t >= 1)
        {
            start = -1;
            return;
        }
        // Forward: the leaf's edge travels from the right edge to the left; back: from left to right.
        final int edge = forward ? x + (int) Math.round(width * (1 - t)) : x + (int) Math.round(width * t);
        if (forward)
        {
            g.fill(x, y, edge, y + height, LEAF);
            g.fill(edge, y, Math.min(x + width, edge + 2), y + height, SHADOW);
        }
        else
        {
            g.fill(edge, y, x + width, y + height, LEAF);
            g.fill(Math.max(x, edge - 2), y, edge, y + height, SHADOW);
        }
    }
}
