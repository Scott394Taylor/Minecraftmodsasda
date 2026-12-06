package com.aexm.colonynations.integration.xaero;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.client.Minecraft;
import xaero.common.minimap.MinimapProcessor;
import xaero.common.minimap.write.MinimapWriter;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.module.MinimapSession;

/**
 * Tells Xaero's Minimap to redraw territory after the client store changed (docs/territory/design.md section 9.1).
 * Unlike the World Map, the Minimap does not compare region hashes every frame; its writer redraws a region when the
 * highlighter handler's {@code requestRefresh} is called (ground-truth.md section 1, from an addon built against
 * Minimap 26.6.0). Only called when Xaero's Minimap is loaded (see {@code TerritoryClient}), so this class, the only
 * one that imports Minimap internals besides the highlighter, never loads without it. Client thread only.
 */
public final class MinimapRefresh
{
    private static boolean failed;

    private MinimapRefresh()
    {
    }

    /** Redraw one region (and its edges) of the dimension the player is in. */
    public static void region(final String dimension, final int rx, final int rz)
    {
        try
        {
            final Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || !mc.level.dimension().location().toString().equals(dimension))
            {
                return;
            }
            final MinimapWriter w = writer();
            if (w != null && w.getDimensionHighlightHandler() != null)
            {
                w.getDimensionHighlightHandler().requestRefresh(rx, rz);
            }
        }
        catch (final RuntimeException | LinkageError e)
        {
            fail(e);
        }
    }

    /** Redraw everything (palette or settings changed). */
    public static void all()
    {
        try
        {
            final MinimapWriter w = writer();
            if (w != null && w.getDimensionHighlightHandler() != null)
            {
                w.getDimensionHighlightHandler().requestRefresh();
            }
        }
        catch (final RuntimeException | LinkageError e)
        {
            fail(e);
        }
    }

    private static MinimapWriter writer()
    {
        final MinimapSession session = BuiltInHudModules.MINIMAP.getCurrentSession();
        if (session == null)
        {
            return null;
        }
        final MinimapProcessor processor = session.getProcessor();
        return processor == null ? null : processor.getMinimapWriter();
    }

    private static void fail(final Throwable e)
    {
        if (!failed)
        {
            failed = true;
            ColonyNations.LOGGER.error("[colonynations] could not ask Xaero's Minimap to redraw territory", e);
        }
    }
}
