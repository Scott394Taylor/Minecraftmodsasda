package com.aexm.colonynations.overhaul.map;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The client's copy of the region layer (design 1.3): the blocks the server sent, per dimension, and the latest named
 * entry of each region for the schematic map's labels. Read by Xaero's render and writer threads and by the schematic
 * map, so every read is lock-free: blocks are immutable and replaced whole. Pure.
 */
public final class ClientRegionStore
{
    private record Held(RegionLayer.Entry[] cells, int version)
    {
    }

    private final Map<String, Map<Long, Held>> dims = new ConcurrentHashMap<>();
    private final Map<String, Map<Integer, RegionLayer.Entry>> names = new ConcurrentHashMap<>();
    private final AtomicInteger versions = new AtomicInteger();

    private static long key(final int bx, final int bz)
    {
        return ((long) bx << 32) | (bz & 0xFFFFFFFFL);
    }

    /** Stores a block (null forgets it). A region's label follows the block put last that holds the region. */
    public void put(final String dimension, final int bx, final int bz, final RegionLayer.Block block)
    {
        if (block == null)
        {
            final Map<Long, Held> d = dims.get(dimension);
            if (d != null && d.remove(key(bx, bz)) != null)
            {
                versions.incrementAndGet();
            }
            return;
        }
        final List<RegionLayer.Entry> entries = block.entries();
        final RegionLayer.Entry[] cells = new RegionLayer.Entry[RegionLayer.CELLS];
        for (int i = 0; i < RegionLayer.CELLS; i++)
        {
            final int v = block.cells()[i];
            cells[i] = v <= 0 || v > entries.size() ? null : entries.get(v - 1);
        }
        dims.computeIfAbsent(dimension, k -> new ConcurrentHashMap<>()).put(key(bx, bz), new Held(cells, versions.incrementAndGet()));
        final Map<Integer, RegionLayer.Entry> n = names.computeIfAbsent(dimension, k -> new ConcurrentHashMap<>());
        for (final RegionLayer.Entry e : entries)
        {
            if (e.name().isEmpty())
            {
                n.remove(e.key());
            }
            else
            {
                n.put(e.key(), e);
            }
        }
    }

    public void clear()
    {
        dims.clear();
        names.clear();
        versions.incrementAndGet();
    }

    /** The region of a chunk as last sent, or null. */
    public RegionLayer.Entry entry(final String dimension, final int cx, final int cz)
    {
        final Map<Long, Held> d = dims.get(dimension);
        if (d == null)
        {
            return null;
        }
        final Held h = d.get(key(cx >> RegionLayer.SHIFT, cz >> RegionLayer.SHIFT));
        return h == null ? null : h.cells[((cz & (RegionLayer.SIDE - 1)) << RegionLayer.SHIFT) | (cx & (RegionLayer.SIDE - 1))];
    }

    public boolean hasBlock(final String dimension, final int bx, final int bz)
    {
        final Map<Long, Held> d = dims.get(dimension);
        return d != null && d.containsKey(key(bx, bz));
    }

    /** Changes whenever the block is put or forgotten; 0 when unknown. */
    public int version(final String dimension, final int bx, final int bz)
    {
        final Map<Long, Held> d = dims.get(dimension);
        if (d == null)
        {
            return 0;
        }
        final Held h = d.get(key(bx, bz));
        return h == null ? 0 : h.version;
    }

    public int blockCount(final String dimension)
    {
        final Map<Long, Held> d = dims.get(dimension);
        return d == null ? 0 : d.size();
    }

    /** Regions with a label (unclaimed, explored) in a dimension. */
    public Collection<RegionLayer.Entry> named(final String dimension)
    {
        final Map<Integer, RegionLayer.Entry> n = names.get(dimension);
        return n == null ? List.of() : new ArrayList<>(n.values());
    }
}
