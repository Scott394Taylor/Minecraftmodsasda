package com.aexm.colonynations.overhaul.client;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.integration.xaero.MinimapRefresh;
import com.aexm.colonynations.network.TerritoryPalettePayload;
import com.aexm.colonynations.overhaul.config.OverhaulClientConfig;
import com.aexm.colonynations.overhaul.map.ClientRegionStore;
import com.aexm.colonynations.overhaul.map.RegionLayer;
import com.aexm.colonynations.overhaul.map.RegionLines;
import com.aexm.colonynations.overhaul.net.RegionLayerPayload;
import com.aexm.colonynations.territory.TerritoryColors;
import com.aexm.colonynations.ui.TerritoryClient;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The client side of the overhaul's map layer (design 1.3): the blocks the server sent, the style from the client
 * config, and the hooks Territory 03's Xaero highlighters and schematic map call to add region and province lines, the
 * owned-region tint and the region names. Read on Xaero's render and writer threads: every field they read is
 * immutable or volatile. Client only.
 */
public final class RegionMapClient
{
    public static final ClientRegionStore STORE = new ClientRegionStore();

    private static volatile RegionLines.Style style;
    private static volatile Owners owners;
    private static int badBlocks;
    private static int ticks;

    /** Faction id to territory palette index, for the palette list it was built from. */
    private record Owners(List<TerritoryPalettePayload.Entry> entries, Map<String, Integer> index)
    {
    }

    private RegionMapClient()
    {
    }

    public static void init(final IEventBus modBus)
    {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> STORE.clear());
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> clientTick());
    }

    public static void onLayer(final RegionLayerPayload p)
    {
        if (p.data().length == 0)
        {
            STORE.put(p.dimension(), p.bx(), p.bz(), null);
        }
        else
        {
            try
            {
                STORE.put(p.dimension(), p.bx(), p.bz(), RegionLayer.decode(p.data()));
            }
            catch (final IllegalArgumentException e)
            {
                if (badBlocks++ < 5)
                {
                    ColonyNations.LOGGER.warn("[colonynations] dropped a malformed region layer block {},{}: {}", p.bx(), p.bz(), e.getMessage());
                }
                return;
            }
        }
        if (TerritoryClient.minimapLoaded())
        {
            // The Minimap draws edges from neighbouring chunks, so the four blocks around a changed one redraw too.
            MinimapRefresh.region(p.dimension(), p.bx(), p.bz());
            MinimapRefresh.region(p.dimension(), p.bx() - 1, p.bz());
            MinimapRefresh.region(p.dimension(), p.bx() + 1, p.bz());
            MinimapRefresh.region(p.dimension(), p.bx(), p.bz() - 1);
            MinimapRefresh.region(p.dimension(), p.bx(), p.bz() + 1);
        }
    }

    /** Once a second: a changed client setting redraws the Minimap. */
    private static void clientTick()
    {
        if (++ticks % 20 != 0)
        {
            return;
        }
        final RegionLines.Style s = OverhaulClientConfig.style();
        if (!s.equals(style))
        {
            final boolean first = style == null;
            style = s;
            if (!first && TerritoryClient.minimapLoaded())
            {
                MinimapRefresh.all();
            }
        }
    }

    public static RegionLines.Style style()
    {
        RegionLines.Style s = style;
        if (s == null)
        {
            s = OverhaulClientConfig.style();
            style = s;
        }
        return s;
    }

    // ------------------------------------------------------------------------------------------------ hooks for 03's map code

    /** The map region has region-layer data to draw. */
    public static boolean hasBlock(final String dimension, final int rx, final int rz)
    {
        return style().on() && STORE.hasBlock(dimension, rx, rz);
    }

    /** The region layer alone draws something on this chunk (a line or the owned-region tint). */
    public static boolean highlit(final String dimension, final int cx, final int cz)
    {
        return RegionLines.drawn(STORE, dimension, cx, cz, style(), RegionMapClient::ownerRgb);
    }

    /** Territory 03's colours plus the region layer, 0xAARRGGBB in {@code out}; false when nothing is drawn. */
    public static boolean colors(final String dimension, final int cx, final int cz, final TerritoryColors.Style territoryStyle, final int[] out)
    {
        final boolean territory = TerritoryColors.colors(TerritoryClient.STORE, dimension, cx, cz, territoryStyle, out);
        return RegionLines.apply(STORE, dimension, cx, cz, style(), territory, RegionMapClient::ownerRgb, out);
    }

    /** {@link #colors} in Xaero's channel order. */
    public static boolean xaeroColors(final String dimension, final int cx, final int cz, final TerritoryColors.Style territoryStyle, final int[] out)
    {
        if (!colors(dimension, cx, cz, territoryStyle, out))
        {
            return false;
        }
        for (int i = 0; i < 5; i++)
        {
            out[i] = TerritoryColors.xaero(out[i] & 0xFFFFFF, out[i] >>> 24);
        }
        return true;
    }

    /** The region layer's part of a map region's repaint hash. */
    public static int hash(final String dimension, final int rx, final int rz)
    {
        return RegionLines.hash(STORE, dimension, rx, rz, style());
    }

    /** A faction's colour as this player draws it, or -1 when the faction is not on the territory palette. */
    static int ownerRgb(final String faction)
    {
        final List<TerritoryPalettePayload.Entry> entries = TerritoryClient.entries();
        Owners o = owners;
        if (o == null || o.entries != entries)
        {
            final Map<String, Integer> index = new HashMap<>();
            for (int i = 0; i < entries.size(); i++)
            {
                index.put(entries.get(i).id(), i + 1);
            }
            o = new Owners(entries, Map.copyOf(index));
            owners = o;
        }
        final Integer i = o.index.get(faction);
        return i == null ? -1 : TerritoryClient.rgbOf(TerritoryClient.STORE.faction(i));
    }

    /** "Region: X" and "Province: Y" for a chunk, when the server sent those names; empty when it did not. */
    public static List<Component> tooltip(final String dimension, final int cx, final int cz)
    {
        final RegionLayer.Entry e = style().on() ? STORE.entry(dimension, cx, cz) : null;
        if (e == null)
        {
            return List.of();
        }
        final List<Component> out = new ArrayList<>(2);
        if (!e.name().isEmpty())
        {
            out.add(Component.translatable(e.island() ? "colonynations.overhaul.map.tooltip.island" : "colonynations.overhaul.map.tooltip.region",
                e.name()));
        }
        if (!e.provinceName().isEmpty())
        {
            out.add(Component.translatable("colonynations.overhaul.map.tooltip.province", e.provinceName()));
        }
        return out;
    }

    /** 03's one-line tooltip with the region's names added (Xaero shows one line per highlighter); null when both are empty. */
    public static Component tooltipLine(final String dimension, final int cx, final int cz, final Component territory)
    {
        final List<Component> region = tooltip(dimension, cx, cz);
        if (region.isEmpty())
        {
            return territory;
        }
        final MutableComponent line = territory == null ? Component.empty() : territory.copy();
        for (int i = 0; i < region.size(); i++)
        {
            if (territory != null || i > 0)
            {
                line.append(Component.literal(" | "));
            }
            line.append(region.get(i));
        }
        return line;
    }
}
