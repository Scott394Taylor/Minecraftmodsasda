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
 *     <li><b>emerald</b> (Emerald Economy Phase 4b part 4, economy design 5.3): of the two chunks on each border edge,
 *     how many are emerald country (0, 1 or 2 per edge), counted only while an {@link Emerald} test is set; a chunk
 *     the test does not know yet counts as 0 and is queued ({@link #drainUnknownEmerald}) so its region can be counted
 *     again once it is known.</li>
 * </ul>
 * Each region keeps its own counts, made of its cells' east and south edges (so an edge on a region boundary belongs to
 * the region west or north of it) and its contested cells. When a region changes, it and its west and north neighbours
 * are counted again and the totals adjusted: the work is proportional to what changed, never to the whole map. Pure.
 */
public final class Adjacency
{
    /**
     * Counts of one pair (a, b) as asked: {@code border} chunk edges, {@code aContested} chunks of a that b contests,
     * {@code bContested} chunks of b that a contests, {@code emerald} emerald-country chunk sides of the border edges
     * (0 to 2 per edge; 0 without an {@link Emerald} test).
     */
    public record Counts(int border, int aContested, int bContested, int emerald)
    {
        public static final Counts NONE = new Counts(0, 0, 0, 0);

        /** Counts without the emerald count (Territory alone). */
        public Counts(final int border, final int aContested, final int bContested)
        {
            this(border, aContested, bContested, 0);
        }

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
            return new Counts(border, bContested, aContested, emerald);
        }

        /** The two pairs' counts added (one pair over several dimensions). */
        public Counts plus(final Counts o)
        {
            return new Counts(border + o.border, aContested + o.aContested, bContested + o.bContested, emerald + o.emerald);
        }
    }

    /**
     * Whether a chunk is emerald country (Emerald Economy design 5.3): 1 yes, 0 no, -1 not known yet. Set by the economy;
     * the territory itself never asks for biomes.
     */
    public interface Emerald
    {
        int at(int chunkX, int chunkZ);
    }

    /**
     * Per region: pair key (i &lt; j) to {border, chunks of i contested by j, chunks of j contested by i, emerald chunk
     * sides of the border edges}.
     */
    private final Map<Long, Map<Integer, int[]>> byRegion = new HashMap<>();
    private final Map<Integer, int[]> totals = new HashMap<>();
    private long recounts;
    private Emerald emerald;
    private final java.util.LinkedHashSet<Long> unknownEmerald = new java.util.LinkedHashSet<>();

    /**
     * Sets (or with null removes) the emerald test. The caller counts the map again ({@link #rebuild}) so the totals
     * follow the new test.
     */
    public void emerald(final Emerald test)
    {
        this.emerald = test;
        unknownEmerald.clear();
    }

    public Emerald emerald()
    {
        return emerald;
    }

    /**
     * Up to {@code max} border chunks the emerald test did not know when they were counted (chunk keys, {@link Grid#key}),
     * oldest first, taken off the queue. Once the test knows them, {@link #update} their regions.
     */
    public List<Long> drainUnknownEmerald(final int max)
    {
        final List<Long> out = new ArrayList<>();
        final java.util.Iterator<Long> it = unknownEmerald.iterator();
        while (it.hasNext() && out.size() < max)
        {
            out.add(it.next());
            it.remove();
        }
        return out;
    }

    /** Border chunks waiting for the emerald test. */
    public int unknownEmerald()
    {
        return unknownEmerald.size();
    }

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
                add(e.getKey(), -e.getValue()[0], -e.getValue()[1], -e.getValue()[2], -e.getValue()[3]);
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
                final int[] t = mine.computeIfAbsent(pair(o, e), k -> new int[4]);
                t[0]++;
                if (emerald != null)
                {
                    final int wx = (rx << Grid.REGION_SHIFT) + cx;
                    final int wz = (rz << Grid.REGION_SHIFT) + cz;
                    t[3] += emeraldAt(wx, wz) + emeraldAt(wx + 1, wz);
                }
            }
            final int s = cz < Grid.REGION - 1 ? owners[i + Grid.REGION] : south == null ? 0 : south[cx];
            if (s > 0 && s != o)
            {
                final int[] t = mine.computeIfAbsent(pair(o, s), k -> new int[4]);
                t[0]++;
                if (emerald != null)
                {
                    final int wx = (rx << Grid.REGION_SHIFT) + cx;
                    final int wz = (rz << Grid.REGION_SHIFT) + cz;
                    t[3] += emeraldAt(wx, wz) + emeraldAt(wx, wz + 1);
                }
            }
            if (flags != null && runners != null && (flags[i] & TerritoryMap.CONTESTED) != 0 && runners[i] > 0 && runners[i] != o)
            {
                mine.computeIfAbsent(pair(o, runners[i]), k -> new int[4])[o < runners[i] ? 1 : 2]++;
            }
        }
        if (mine.isEmpty())
        {
            return;
        }
        byRegion.put(rk, mine);
        for (final Map.Entry<Integer, int[]> e : mine.entrySet())
        {
            add(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3]);
        }
    }

    /** 1 if the chunk is emerald country, else 0; a chunk the test does not know yet is queued and counts 0 for now. */
    private int emeraldAt(final int x, final int z)
    {
        final int v = emerald.at(x, z);
        if (v < 0)
        {
            unknownEmerald.add(Grid.key(x, z));
            return 0;
        }
        return v > 0 ? 1 : 0;
    }

    private void add(final int key, final int border, final int lowContested, final int highContested, final int emeraldSides)
    {
        final int[] t = totals.computeIfAbsent(key, k -> new int[4]);
        t[0] += border;
        t[1] += lowContested;
        t[2] += highContested;
        t[3] += emeraldSides;
        if (t[0] == 0 && t[1] == 0 && t[2] == 0 && t[3] == 0)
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
        return i < j ? new Counts(t[0], t[1], t[2], t[3]) : new Counts(t[0], t[2], t[1], t[3]);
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
                out.add(Map.entry(new String[] {a, b}, new Counts(e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3])));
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
