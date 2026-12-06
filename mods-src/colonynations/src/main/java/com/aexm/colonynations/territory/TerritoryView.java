package com.aexm.colonynations.territory;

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
        for (int i = 0; i < Grid.CELLS; i++)
        {
            final int o = owners[i];
            final int owner = o > 0 && o < byIndex.length ? byIndex[o] : 0;
            if (owner == 0)
            {
                continue;
            }
            int challenger = 0;
            if (flags != null && (flags[i] & TerritoryMap.CONTESTED) != 0 && runners != null)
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
