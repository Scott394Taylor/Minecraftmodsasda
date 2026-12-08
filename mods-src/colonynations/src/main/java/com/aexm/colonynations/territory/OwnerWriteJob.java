package com.aexm.colonynations.territory;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Writes owners from an outside {@link TerritoryEngine.OwnerSource} into the {@link TerritoryMap} instead of evaluating
 * the influence fields (spec 10, the Settlement and Diplomacy Overhaul: docs/overhaul/design.md section 2, "the new
 * border writer fills the same TerritoryMap, so every reader of ownerAt keeps working"). A region (32 x 32 chunks) a
 * slice at a time, like {@link OwnershipJob}, and with the same outputs: the chunks that changed hands and the regions
 * whose border adjacency inputs changed. The source decides every chunk at once, so nothing is contested and no
 * challenger is pending: those fields are cleared where they were set. Pure.
 */
public final class OwnerWriteJob
{
    private final TerritoryMap map;
    private final TerritoryEngine.OwnerSource source;
    private final List<Long> regions;
    private final List<OwnershipJob.Change> changes = new ArrayList<>();
    private final java.util.Set<Long> adjacencyRegions = new java.util.LinkedHashSet<>();
    private int cursor;
    private int cellCursor;

    public OwnerWriteJob(final TerritoryMap map, final TerritoryEngine.OwnerSource source)
    {
        this.map = map;
        this.source = source;
        final TreeSet<Long> area = new TreeSet<>(map.regionKeys());
        area.addAll(map.flags.regionKeys());
        area.addAll(source.regionKeys());
        this.regions = new ArrayList<>(area);
    }

    public List<OwnershipJob.Change> changes()
    {
        return changes;
    }

    public java.util.Set<Long> adjacencyRegions()
    {
        return adjacencyRegions;
    }

    /** Runs until done or until {@code deadline} (System.nanoTime) passes; at least one step per call. */
    public boolean run(final long deadline)
    {
        boolean first = true;
        while (cursor < regions.size())
        {
            if (!first && System.nanoTime() > deadline)
            {
                return false;
            }
            first = false;
            final long rk = regions.get(cursor);
            final int to = Math.min(Grid.CELLS, cellCursor + OwnershipJob.CELL_STEP);
            write(rk, cellCursor, to);
            cellCursor = to;
            if (cellCursor >= Grid.CELLS)
            {
                cursor++;
                cellCursor = 0;
            }
        }
        return true;
    }

    private void write(final long rk, final int from, final int to)
    {
        final int rx = Grid.x(rk);
        final int rz = Grid.z(rk);
        for (int i = from; i < to; i++)
        {
            final int x = Grid.cellX(rx, i);
            final int z = Grid.cellZ(rz, i);
            final String faction = source.ownerAt(x, z);
            final int want = faction == null ? 0 : map.index(faction);
            final int held = map.owner.get(x, z);
            if (want != held)
            {
                map.owner.set(x, z, (short) want);
                changes.add(new OwnershipJob.Change(Grid.key(x, z), held, want));
                adjacencyRegions.add(rk);
            }
            if (map.flags.get(x, z) != 0)
            {
                map.flags.set(x, z, (byte) 0);
                adjacencyRegions.add(rk);
            }
            if (map.runnerUp.get(x, z) != 0)
            {
                map.runnerUp.set(x, z, (short) 0);
            }
            if (map.pending.get(x, z) != 0 || map.pendingCount.get(x, z) != 0)
            {
                map.pending.set(x, z, (short) 0);
                map.pendingCount.set(x, z, (byte) 0);
            }
            if (map.top.get(x, z) != 0f)
            {
                map.top.set(x, z, 0f);
            }
            if (map.second.get(x, z) != 0f)
            {
                map.second.set(x, z, 0f);
            }
        }
    }
}
