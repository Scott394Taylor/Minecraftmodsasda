package com.aexm.colonynations.territory;

import java.util.Collection;
import java.util.Map;

/**
 * What one viewer may see of one region (spec 03 sections 3.3 and 3.4; design.md section 8.1). Only factions in the
 * viewer's palette (the factions they know, and their own) appear; a chunk held by anyone else reads as empty, and a
 * chunk is shown as contested only when the viewer knows both the holder and the challenger, so the layer never
 * reveals an unmet faction. Pure.
 */
public final class TerritoryView
{
    private TerritoryView()
    {
    }

    /**
     * Cells of region {@code regionKey} for a viewer whose palette maps faction ids to indices 1..n. Returns null when
     * the viewer sees nothing in the region.
     */
    public static int[] cells(final TerritoryMap map, final long regionKey, final Map<String, Integer> palette)
    {
        return cells(map, regionKey, palette, null);
    }

    /**
     * As {@link #cells(TerritoryMap, long, Map)}, and with {@code explored} given (visibility mode "explored only",
     * spec 03 section 3.3), a chunk the viewer has not explored reads as empty too.
     */
    public static int[] cells(final TerritoryMap map, final long regionKey, final Map<String, Integer> palette, final ExploredSet explored)
    {
        return cells(map, regionKey, palette, explored, null);
    }

    /**
     * As above; {@code unseen}, when given, collects the factions that hold (or contest) an explored chunk of the region
     * but are not in the palette yet. In mode "explored" the service adds them to the viewer's palette (design.md
     * section 9.3), so a faction reaches the client only once the viewer has been near its land.
     */
    public static int[] cells(final TerritoryMap map, final long regionKey, final Map<String, Integer> palette, final ExploredSet explored,
                              final Collection<String> unseen)
    {
        final short[] owners = map.owner.region(regionKey);
        if (owners == null)
        {
            return null;
        }
        final short[] runners = map.runnerUp.region(regionKey);
        final byte[] flags = map.flags.region(regionKey);
        final int[] byIndex = new int[map.factions.size() + 1];
        for (int i = 1; i <= map.factions.size(); i++)
        {
            final Integer p = palette.get(map.factions.get(i - 1));
            byIndex[i] = p == null ? 0 : p;
        }
        final int[] cells = new int[Grid.CELLS];
        boolean any = false;
        final int rx = Grid.x(regionKey);
        final int rz = Grid.z(regionKey);
        for (int i = 0; i < Grid.CELLS; i++)
        {
            if (explored != null && !explored.has(Grid.cellX(rx, i), Grid.cellZ(rz, i)))
            {
                continue;
            }
            final int o = owners[i];
            final int owner = o > 0 && o < byIndex.length ? byIndex[o] : 0;
            final boolean contested = flags != null && (flags[i] & TerritoryMap.CONTESTED) != 0 && runners != null;
            if (unseen != null)
            {
                if (o > 0 && o < byIndex.length && owner == 0)
                {
                    unseen.add(map.factions.get(o - 1));
                }
                if (contested && runners[i] > 0 && runners[i] < byIndex.length && byIndex[runners[i]] == 0)
                {
                    unseen.add(map.factions.get(runners[i] - 1));
                }
            }
            if (owner == 0)
            {
                continue;
            }
            int challenger = 0;
            if (contested)
            {
                final int r = runners[i];
                challenger = r > 0 && r < byIndex.length ? byIndex[r] : 0;
            }
            cells[i] = RegionCodec.cell(owner, challenger);
            any = true;
        }
        return any ? cells : null;
    }
}
