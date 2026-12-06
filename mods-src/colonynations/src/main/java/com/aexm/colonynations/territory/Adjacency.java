package com.aexm.colonynations.territory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Border adjacency between the factions of one dimension (spec 03 section 4; docs/territory/design.md section 10.1),
 * kept up to date region by region as the map changes. Two counts per pair of factions:
 * <ul>
 *     <li><b>border</b>: chunk edges between a chunk of one and a chunk of the other (4-neighbours; 1 edge = 16
 *     blocks of border);</li>
 *     <li><b>contested</b>: chunks of one that the other contests (the map's contested flag with the other as
 *     runner-up).</li>
 * </ul>
 * Each region keeps its own counts, made of its cells' east and south edges (so an edge on a region boundary belongs to
 * the region west or north of it) and its contested cells. When a region changes, it and its west and north neighbours
 * are counted again and the totals adjusted: the work is proportional to what changed, never to the whole map. Pure.
 */
public final class Adjacency
{
    /**
     * Counts of one pair (a, b) as asked: {@code border} chunk edges, {@code aContested} chunks of a that b contests,
     * {@code bContested} chunks of b that a contests.
     */
    public record Counts(int border, int aContested, int bContested)
    {
        public static final Counts NONE = new Counts(0, 0, 0);

        public int contested()
        {
            return aContested + bContested;
        }

        public boolean any()
        {
            return border > 0 || contested() > 0;
        }

        public Counts flip()
        {
            return new Counts(border, bContested, aContested);
        }
    }

    /** Per region: pair key (i &lt; j) to {border, chunks of i contested by j, chunks of j contested by i}. */
    private final Map<Long, Map<Integer, int[]>> byRegion = new HashMap<>();
    private final Map<Integer, int[]> totals = new HashMap<>();
    private long recounts;

    /** Pair key of two map indices (1..32767), order-free. */
    static int pair(final int i, final int j)
    {
        return i < j ? (i << 16) | j : (j << 16) | i;
    }

    /** Counts every region of the map again (after a load or for tests). */
    public void rebuild(final TerritoryMap map)
    {
        byRegion.clear();
        totals.clear();
        for (final long rk : map.owner.regionKeys())
        {
            count(map, rk);
        }
    }

    /** The map changed these regions: count them and their west and north neighbours again. */
    public void update(final TerritoryMap map, final Iterable<Long> changedRegions)
    {
        final java.util.Set<Long> todo = new java.util.LinkedHashSet<>();
        for (final long rk : changedRegions)
        {
            final int rx = Grid.x(rk);
            final int rz = Grid.z(rk);
            todo.add(rk);
            todo.add(Grid.key(rx - 1, rz));
            todo.add(Grid.key(rx, rz - 1));
        }
        for (final long rk : todo)
        {
            count(map, rk);
        }
    }

    private void count(final TerritoryMap map, final long rk)
    {
        recounts++;
        final Map<Integer, int[]> old = byRegion.remove(rk);
        if (old != null)
        {
            for (final Map.Entry<Integer, int[]> e : old.entrySet())
            {
                add(e.getKey(), -e.getValue()[0], -e.getValue()[1], -e.getValue()[2]);
            }
        }
        final short[] owners = map.owner.region(rk);
        if (owners == null)
        {
            return;
        }
        final int rx = Grid.x(rk);
        final int rz = Grid.z(rk);
        final short[] east = map.owner.region(Grid.key(rx + 1, rz));
        final short[] south = map.owner.region(Grid.key(rx, rz + 1));
        final short[] runners = map.runnerUp.region(rk);
        final byte[] flags = map.flags.region(rk);
        final Map<Integer, int[]> mine = new HashMap<>();
        for (int i = 0; i < Grid.CELLS; i++)
        {
            final int o = owners[i];
            if (o <= 0)
            {
                continue;
            }
            final int cx = i & (Grid.REGION - 1);
            final int cz = i >> Grid.REGION_SHIFT;
            final int e = cx < Grid.REGION - 1 ? owners[i + 1] : east == null ? 0 : east[cz << Grid.REGION_SHIFT];
            if (e > 0 && e != o)
            {
                mine.computeIfAbsent(pair(o, e), k -> new int[3])[0]++;
            }
            final int s = cz < Grid.REGION - 1 ? owners[i + Grid.REGION] : south == null ? 0 : south[cx];
            if (s > 0 && s != o)
            {
                mine.computeIfAbsent(pair(o, s), k -> new int[3])[0]++;
            }
            if (flags != null && runners != null && (flags[i] & TerritoryMap.CONTESTED) != 0 && runners[i] > 0 && runners[i] != o)
            {
                mine.computeIfAbsent(pair(o, runners[i]), k -> new int[3])[o < runners[i] ? 1 : 2]++;
            }
        }
        if (mine.isEmpty())
        {
            return;
        }
        byRegion.put(rk, mine);
        for (final Map.Entry<Integer, int[]> e : mine.entrySet())
        {
            add(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]);
        }
    }

    private void add(final int key, final int border, final int lowContested, final int highContested)
    {
        final int[] t = totals.computeIfAbsent(key, k -> new int[3]);
        t[0] += border;
        t[1] += lowContested;
        t[2] += highContested;
        if (t[0] == 0 && t[1] == 0 && t[2] == 0)
        {
            totals.remove(key);
        }
    }

    /** The counts between two factions of this map (order-free; NONE when they do not touch). */
    public Counts between(final TerritoryMap map, final String a, final String b)
    {
        final int i = map.factions.indexOf(a) + 1;
        final int j = map.factions.indexOf(b) + 1;
        if (i <= 0 || j <= 0 || i == j)
        {
            return Counts.NONE;
        }
        final int[] t = totals.get(pair(i, j));
        if (t == null)
        {
            return Counts.NONE;
        }
        return i < j ? new Counts(t[0], t[1], t[2]) : new Counts(t[0], t[2], t[1]);
    }

    /** Every pair that touches: [faction a, faction b] with their counts. */
    public List<Map.Entry<String[], Counts>> pairs(final TerritoryMap map)
    {
        final List<Map.Entry<String[], Counts>> out = new ArrayList<>();
        for (final Map.Entry<Integer, int[]> e : totals.entrySet())
        {
            final String a = map.faction(e.getKey() >>> 16);
            final String b = map.faction(e.getKey() & 0xFFFF);
            if (a != null && b != null)
            {
                out.add(Map.entry(new String[] {a, b}, new Counts(e.getValue()[0], e.getValue()[1], e.getValue()[2])));
            }
        }
        return out;
    }

    /** Regions counted since this object was made (for the performance log). */
    public long recounts()
    {
        return recounts;
    }
}
