package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.TerritoryClientConfig;
import com.aexm.colonynations.network.TerritoryPalettePayload;
import com.aexm.colonynations.network.TerritoryRegionPayload;
import com.aexm.colonynations.territory.ClientTerritoryStore;
import com.aexm.colonynations.territory.RegionCodec;
import com.aexm.colonynations.territory.TerritoryColors;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * The client side of the territory layer (spec 03 section 3; docs/territory/design.md section 8.3): what the server
 * sent (palette, settlement markers, regions in {@link ClientTerritoryStore}), the layer switch, the colours from the
 * client config and the hover text. Read by Xaero's World Map highlighter (on Xaero's threads, so every field is
 * either immutable or volatile) and by {@link ScreenTerritoryMap}. Client only.
 */
public final class TerritoryClient
{
    public static final ClientTerritoryStore STORE = new ClientTerritoryStore();

    private static volatile List<TerritoryPalettePayload.Entry> entries = List.of();
    private static volatile List<TerritoryPalettePayload.Marker> markers = List.of();
    private static volatile String dimension = "";
    private static volatile Boolean layer;
    private static volatile StyleMemo style;
    private static volatile DimMemo dimMemo;
    private static int badRegions;

    private record StyleMemo(int fill, int border, boolean contested, List<? extends String> overrides, TerritoryColors.Style style)
    {
    }

    private record DimMemo(ResourceKey<Level> key, String id)
    {
    }

    private TerritoryClient()
    {
    }

    // ------------------------------------------------------------------------------------------------ payloads

    public static void onPalette(final TerritoryPalettePayload p)
    {
        final List<ClientTerritoryStore.Faction> factions = new ArrayList<>(p.factions().size());
        for (final TerritoryPalettePayload.Entry e : p.factions())
        {
            factions.add(new ClientTerritoryStore.Faction(e.id(), e.rgb() & 0xFFFFFF, e.name().getString(), e.own()));
        }
        STORE.clear();
        STORE.setPalette(factions);
        entries = List.copyOf(p.factions());
        markers = List.copyOf(p.markers());
        dimension = p.dimension();
    }

    public static void onRegion(final TerritoryRegionPayload p)
    {
        if (p.data().length == 0)
        {
            STORE.putRegion(p.dimension(), p.rx(), p.rz(), null);
            return;
        }
        try
        {
            STORE.putRegion(p.dimension(), p.rx(), p.rz(), RegionCodec.decode(p.data()));
        }
        catch (final IllegalArgumentException e)
        {
            if (badRegions++ < 5)
            {
                ColonyNations.LOGGER.warn("[colonynations] dropped a malformed territory region {},{}: {}", p.rx(), p.rz(), e.getMessage());
            }
        }
    }

    /** Leaving a world: nothing of it stays on the client. */
    public static void clear()
    {
        STORE.clear();
        entries = List.of();
        markers = List.of();
        dimension = "";
    }

    // ------------------------------------------------------------------------------------------------ settings

    public static boolean layerOn()
    {
        Boolean on = layer;
        if (on == null)
        {
            if (!TerritoryClientConfig.loaded())
            {
                return true;
            }
            on = TerritoryClientConfig.LAYER.get();
            layer = on;
        }
        return on;
    }

    /** The territory layer key: switches the layer for this session. */
    public static boolean toggleLayer()
    {
        layer = !layerOn();
        return layer;
    }

    /** Colours from the client config, rebuilt only when a setting changes. */
    public static TerritoryColors.Style style()
    {
        final boolean loaded = TerritoryClientConfig.loaded();
        final int fill = loaded ? TerritoryClientConfig.FILL_OPACITY.get() : 30;
        final int border = loaded ? TerritoryClientConfig.BORDER_OPACITY.get() : 90;
        final boolean contested = !loaded || TerritoryClientConfig.CONTESTED.get();
        final List<? extends String> overrides = loaded ? TerritoryClientConfig.COLOR_OVERRIDES.get() : List.of();
        final StyleMemo m = style;
        if (m != null && m.fill == fill && m.border == border && m.contested == contested && m.overrides.equals(overrides))
        {
            return m.style;
        }
        final TerritoryColors.Style s = new TerritoryColors.Style(TerritoryClientConfig.alpha(fill), TerritoryClientConfig.alpha(border), contested,
            TerritoryClientConfig.overrides());
        style = new StyleMemo(fill, border, contested, List.copyOf(overrides), s);
        return s;
    }

    /** A faction's colour as this player draws it (their colour override, else the server's). */
    public static int rgbOf(final ClientTerritoryStore.Faction f)
    {
        return f == null ? 0x808080 : style().rgb(f);
    }

    /** Xaero passes dimensions as keys; this keeps the last one's string so a region rebuild does not allocate per chunk. */
    public static String dimensionId(final ResourceKey<Level> key)
    {
        final DimMemo m = dimMemo;
        if (m != null && m.key == key)
        {
            return m.id;
        }
        final String id = key.location().toString();
        dimMemo = new DimMemo(key, id);
        return id;
    }

    public static String dimension()
    {
        return dimension;
    }

    public static List<TerritoryPalettePayload.Entry> entries()
    {
        return entries;
    }

    public static List<TerritoryPalettePayload.Marker> markers()
    {
        return markers;
    }

    // ------------------------------------------------------------------------------------------------ hover text

    /**
     * Spec 03 section 3.2 hover tooltip for a chunk: faction name and government, your relation, nearest settlement,
     * "contested with X". Null when this client knows no holder for the chunk.
     */
    public static List<Component> tooltip(final String dim, final int cx, final int cz)
    {
        final int cell = STORE.cell(dim, cx, cz);
        final int owner = RegionCodec.owner(cell);
        final List<TerritoryPalettePayload.Entry> list = entries;
        if (owner <= 0 || owner > list.size())
        {
            return null;
        }
        final TerritoryPalettePayload.Entry e = list.get(owner - 1);
        final List<Component> out = new ArrayList<>(4);
        final int rgb = rgbOf(STORE.faction(owner));
        out.add(Component.translatable("colonynations.territory.tooltip.faction", e.name().copy().withStyle(s -> s.withColor(TextColor.fromRgb(rgb))),
            e.government()));
        out.add(Component.translatable("colonynations.territory.tooltip.relation", e.relation()));
        final TerritoryPalettePayload.Marker near = nearest(owner, dim, (cx << 4) + 8, (cz << 4) + 8);
        if (near != null)
        {
            out.add(Component.translatable(near.approx() ? "colonynations.territory.tooltip.nearest_approx" : "colonynations.territory.tooltip.nearest",
                near.name()));
        }
        final int challenger = RegionCodec.challenger(cell);
        if (challenger > 0 && challenger <= list.size())
        {
            out.add(Component.translatable("colonynations.territory.tooltip.contested", list.get(challenger - 1).name()));
        }
        return out;
    }

    /** The tooltip as one line (Xaero shows one component per highlighter). */
    public static Component tooltipLine(final String dim, final int cx, final int cz)
    {
        final List<Component> lines = tooltip(dim, cx, cz);
        if (lines == null)
        {
            return null;
        }
        final MutableComponent line = Component.empty();
        for (int i = 0; i < lines.size(); i++)
        {
            if (i > 0)
            {
                line.append(Component.literal(" | "));
            }
            line.append(lines.get(i));
        }
        return line;
    }

    /** The faction's settlement nearest to a block in the client's dimension, or null. */
    static TerritoryPalettePayload.Marker nearest(final int faction, final String dim, final int x, final int z)
    {
        if (!dim.equals(dimension))
        {
            return null;
        }
        TerritoryPalettePayload.Marker best = null;
        long bestD = Long.MAX_VALUE;
        for (final TerritoryPalettePayload.Marker m : markers)
        {
            if (m.faction() != faction)
            {
                continue;
            }
            final long dx = m.x() - x;
            final long dz = m.z() - z;
            final long d = dx * dx + dz * dz;
            if (d < bestD)
            {
                bestD = d;
                best = m;
            }
        }
        return best;
    }
}
