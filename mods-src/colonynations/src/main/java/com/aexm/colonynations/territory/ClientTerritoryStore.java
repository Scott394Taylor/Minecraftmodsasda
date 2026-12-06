package com.aexm.colonynations.territory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The client's copy of the territory layer (design.md section 8.3): the palette of factions the server let this player
 * see, and the regions it sent, per dimension. Read by Xaero's render and writer threads and by the schematic map, so
 * every read is lock-free: regions are immutable arrays replaced whole, the palette is an immutable array swapped
 * whole. Pure (no Minecraft classes), so it is unit-tested.
 */
public final class ClientTerritoryStore
{
    /** One palette entry. {@code rgb} is 0xRRGGBB. */
    public record Faction(String id, int rgb, String name, boolean own)
    {
    }

    private record Region(int[] cells, int version)
    {
    }

    private static final Faction[] EMPTY = new Faction[1];

    private volatile Faction[] palette = EMPTY;
    private volatile int paletteVersion;
    private final Map<String, Map<Long, Region>> dims = new ConcurrentHashMap<>();
    private final AtomicInteger versions = new AtomicInteger();

    /** Replaces the palette: entry i of the list is index i + 1 in region cells. */
    public void setPalette(final List<Faction> factions)
    {
        final Faction[] p = new Faction[factions.size() + 1];
        for (int i = 0; i < factions.size(); i++)
        {
            p[i + 1] = factions.get(i);
        }
        palette = p;
        paletteVersion = versions.incrementAndGet();
    }

    /** Stores a region's cells (null or all empty removes it). */
    public void putRegion(final String dimension, final int rx, final int rz, final int[] cells)
    {
        final long key = Grid.key(rx, rz);
        if (cells == null || cells.length != Grid.CELLS)
        {
            final Map<Long, Region> d = dims.get(dimension);
            if (d != null && d.remove(key) != null)
            {
                versions.incrementAndGet();
            }
            return;
        }
        dims.computeIfAbsent(dimension, k -> new ConcurrentHashMap<>()).put(key, new Region(cells.clone(), versions.incrementAndGet()));
    }

    public void clear()
    {
        dims.clear();
        palette = EMPTY;
        paletteVersion = versions.incrementAndGet();
    }

    /** The cell of a chunk (see {@link RegionCodec}); 0 when nothing is known. */
    public int cell(final String dimension, final int cx, final int cz)
    {
        final Map<Long, Region> d = dims.get(dimension);
        if (d == null)
        {
            return 0;
        }
        final Region r = d.get(Grid.regionKey(cx, cz));
        return r == null ? 0 : r.cells[((cz & (Grid.REGION - 1)) << Grid.REGION_SHIFT) | (cx & (Grid.REGION - 1))];
    }

    /** The palette entry of an index, or null. */
    public Faction faction(final int index)
    {
        final Faction[] p = palette;
        return index <= 0 || index >= p.length ? null : p[index];
    }

    /** The faction holding a chunk as this client may see it, or null. */
    public Faction ownerAt(final String dimension, final int cx, final int cz)
    {
        return faction(RegionCodec.owner(cell(dimension, cx, cz)));
    }

    public boolean hasRegion(final String dimension, final int rx, final int rz)
    {
        final Map<Long, Region> d = dims.get(dimension);
        return d != null && d.containsKey(Grid.key(rx, rz));
    }

    /** Changes whenever the region's cells change; 0 when the region is unknown. */
    public int regionVersion(final String dimension, final int rx, final int rz)
    {
        final Map<Long, Region> d = dims.get(dimension);
        final Region r = d == null ? null : d.get(Grid.key(rx, rz));
        return r == null ? 0 : r.version;
    }

    public int paletteVersion()
    {
        return paletteVersion;
    }

    public int paletteSize()
    {
        return palette.length - 1;
    }

    public int regionCount(final String dimension)
    {
        final Map<Long, Region> d = dims.get(dimension);
        return d == null ? 0 : d.size();
    }
}
