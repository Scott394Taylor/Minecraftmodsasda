package com.aexm.colonynations.integration.xaero;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.TerritoryClientConfig;
import com.aexm.colonynations.overhaul.client.RegionMapClient;
import com.aexm.colonynations.territory.RegionCodec;
import com.aexm.colonynations.territory.TerritoryColors;
import com.aexm.colonynations.ui.TerritoryClient;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.common.minimap.highlight.ChunkHighlighter;
import xaero.hud.minimap.info.render.compile.InfoDisplayCompiler;

/**
 * The territory layer on Xaero's Minimap (spec 03 section 3.5: "the same layer at minimap scale"; docs/territory/design.md
 * section 9.1). Same colours as the World Map layer ({@link TerritoryColors}), registered by
 * {@code mixin/minimap/MinimapHighlighterRegistryMixin}, the second and last Xaero Mixin Scott allowed (D-T1). The
 * Minimap's highlighter class is its own copy of the World Map's (package {@code xaero.common.minimap.highlight}), as
 * read from an addon built against Minimap 26.6.0 (ground-truth.md section 1). It redraws when
 * {@link MinimapRefresh} asks it to, after the client store changes. {@code super(false)}: explored chunks only. Errors
 * are logged once and leave the chunk undrawn.
 */
public final class MinimapTerritoryHighlighter extends ChunkHighlighter
{
    private static final ThreadLocal<int[]> COLORS = ThreadLocal.withInitial(() -> new int[5]);
    private static volatile boolean failed;

    public MinimapTerritoryHighlighter()
    {
        super(false);
        ColonyNations.LOGGER.info("[colonynations] territory layer registered in Xaero's Minimap");
    }

    private static boolean on()
    {
        return TerritoryClient.layerOn() && (!TerritoryClientConfig.loaded() || TerritoryClientConfig.MINIMAP.get());
    }

    private static void fail(final RuntimeException e)
    {
        if (!failed)
        {
            failed = true;
            ColonyNations.LOGGER.error("[colonynations] territory layer on Xaero's Minimap failed; it stays undrawn where it fails", e);
        }
    }

    @Override
    public boolean regionHasHighlights(final ResourceKey<Level> dimension, final int regionX, final int regionZ)
    {
        try
        {
            final String dim = TerritoryClient.dimensionId(dimension);
            // spec 10 (overhaul design 1.3): region and province lines are drawn with the territory layer
            return on() && (TerritoryClient.STORE.hasRegion(dim, regionX, regionZ) || RegionMapClient.hasBlock(dim, regionX, regionZ));
        }
        catch (final RuntimeException e)
        {
            fail(e);
            return false;
        }
    }

    @Override
    public boolean chunkIsHighlit(final ResourceKey<Level> dimension, final int chunkX, final int chunkZ)
    {
        try
        {
            final String dim = TerritoryClient.dimensionId(dimension);
            return on() && (RegionCodec.owner(TerritoryClient.STORE.cell(dim, chunkX, chunkZ)) != 0 || RegionMapClient.highlit(dim, chunkX, chunkZ));
        }
        catch (final RuntimeException e)
        {
            fail(e);
            return false;
        }
    }

    @Override
    protected int[] getColors(final ResourceKey<Level> dimension, final int chunkX, final int chunkZ)
    {
        try
        {
            if (!on())
            {
                return null;
            }
            final int[] out = COLORS.get();
            // 03's colours (TerritoryColors.colors) with the region layer added where territory draws no edge
            return RegionMapClient.xaeroColors(TerritoryClient.dimensionId(dimension), chunkX, chunkZ, TerritoryClient.style(), out) ? out : null;
        }
        catch (final RuntimeException e)
        {
            fail(e);
            return null;
        }
    }

    @Override
    public void addChunkHighlightTooltips(final InfoDisplayCompiler compiler, final ResourceKey<Level> dimension, final int chunkX, final int chunkZ,
                                          final int width)
    {
        // No minimap readout: the "You are entering" toast says where you are (spec 03 section 3.5).
    }

    @Override
    public void addBlockHighlightTooltips(final InfoDisplayCompiler compiler, final ResourceKey<Level> dimension, final int blockX, final int blockZ,
                                          final int width)
    {
        // As above.
    }
}
