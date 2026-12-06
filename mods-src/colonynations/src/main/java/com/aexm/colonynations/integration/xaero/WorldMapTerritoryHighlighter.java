package com.aexm.colonynations.integration.xaero;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.TerritoryClientConfig;
import com.aexm.colonynations.territory.RegionCodec;
import com.aexm.colonynations.territory.TerritoryColors;
import com.aexm.colonynations.ui.TerritoryClient;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.map.highlight.ChunkHighlighter;

import java.util.List;

/**
 * The territory layer on Xaero's World Map (spec 03 sections 3.1 and 3.2; docs/territory/design.md section 8.4).
 * Registered by {@code mixin/worldmap/WorldMapHighlighterRegistryMixin}, the one Mixin Scott allowed for this map
 * (D-T1). Xaero's contract, as read from two addons built against World Map 1.47.0 (ground-truth.md section 1):
 * <ul>
 *   <li>{@code super(false)}: Xaero never asks about, colours or tooltips a chunk the player has not explored, so the
 *       layer shows nothing beyond what the player has mapped (fog of war comes free).</li>
 *   <li>{@code getColors} returns five colours (centre, then the north, east, south and west edges) packed
 *       {@code blue << 24 | green << 16 | red << 8 | alpha}; an edge in the fill colour draws no line.</li>
 *   <li>A region repaints when {@code calculateRegionHash} changes: the hash covers the region, its four neighbours
 *       (their cells decide this region's outer edges), the palette, the style and the layer switch.</li>
 * </ul>
 * Runs on Xaero's render and writer threads: it only reads {@link TerritoryClient} (immutable or volatile state) and
 * writes a per-thread array. Any error is logged once and the chunk is left undrawn; the map itself never breaks.
 */
public final class WorldMapTerritoryHighlighter extends ChunkHighlighter
{
    private static final ThreadLocal<int[]> COLORS = ThreadLocal.withInitial(() -> new int[5]);
    private static volatile boolean failed;

    public WorldMapTerritoryHighlighter()
    {
        super(false);
        ColonyNations.LOGGER.info("[colonynations] territory layer registered in Xaero's World Map");
    }

    private static void fail(final RuntimeException e)
    {
        if (!failed)
        {
            failed = true;
            ColonyNations.LOGGER.error("[colonynations] territory layer on Xaero's World Map failed; it stays undrawn where it fails", e);
        }
    }

    @Override
    public boolean regionHasHighlights(final ResourceKey<Level> dimension, final int regionX, final int regionZ)
    {
        try
        {
            return TerritoryClient.layerOn() && TerritoryClient.STORE.hasRegion(TerritoryClient.dimensionId(dimension), regionX, regionZ);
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
            return TerritoryClient.layerOn()
                && RegionCodec.owner(TerritoryClient.STORE.cell(TerritoryClient.dimensionId(dimension), chunkX, chunkZ)) != 0;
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
            if (!TerritoryClient.layerOn())
            {
                return null;
            }
            final int[] out = COLORS.get();
            return TerritoryColors.xaeroColors(TerritoryClient.STORE, TerritoryClient.dimensionId(dimension), chunkX, chunkZ, TerritoryClient.style(), out)
                ? out : null;
        }
        catch (final RuntimeException e)
        {
            fail(e);
            return null;
        }
    }

    @Override
    public int calculateRegionHash(final ResourceKey<Level> dimension, final int regionX, final int regionZ)
    {
        try
        {
            final int h = TerritoryColors.regionHash(TerritoryClient.STORE, TerritoryClient.dimensionId(dimension), regionX, regionZ,
                TerritoryClient.style());
            return h * 31 + (TerritoryClient.layerOn() ? 1 : 2);
        }
        catch (final RuntimeException e)
        {
            fail(e);
            return 0;
        }
    }

    @Override
    public Component getChunkHighlightSubtleTooltip(final ResourceKey<Level> dimension, final int chunkX, final int chunkZ)
    {
        return null;
    }

    @Override
    public Component getChunkHighlightBluntTooltip(final ResourceKey<Level> dimension, final int chunkX, final int chunkZ)
    {
        try
        {
            if (!TerritoryClient.layerOn() || (TerritoryClientConfig.loaded() && !TerritoryClientConfig.TOOLTIPS.get()))
            {
                return null;
            }
            return TerritoryClient.tooltipLine(TerritoryClient.dimensionId(dimension), chunkX, chunkZ);
        }
        catch (final RuntimeException e)
        {
            fail(e);
            return null;
        }
    }

    @Override
    public void addMinimapBlockHighlightTooltips(final List<Component> tooltips, final ResourceKey<Level> dimension, final int blockX, final int blockZ,
                                                 final int width)
    {
        // The minimap layer is Phase 3 (its own highlighter class in Xaero's Minimap).
    }
}
