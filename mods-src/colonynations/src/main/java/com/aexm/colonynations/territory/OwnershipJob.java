package com.aexm.colonynations.territory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Turns the factions' influence fields into owners (spec 03 sections 2.3 and 2.4; docs/territory/design.md section
 * 3.3 to 3.7), a region (32 x 32 chunks) or one enclave at a time. Pure. Stages:
 * <ol>
 *   <li>RAW: the faction with the highest I owns a chunk if I &gt;= I_min; contested if the runner-up has at least
 *       (1 - margin) x I. Snap: if the winner's cheapest path crossed water and the runner-up's did not, and the
 *       runner-up has at least snapShare x I and I_min, the runner-up keeps its own bank. Forced chunks (settlement
 *       centres and MineColonies colony claims) always belong to their faction.</li>
 *   <li>SMOOTH: a majority filter. A chunk that is neither forced nor a barrier (water, or land costing barrierCost or
 *       more) takes the owner (or nobody) that holds at least {@code smoothingMajority} of its non-barrier neighbours,
 *       if that faction reaches it at all. Barriers are never smoothed and never count as neighbours.</li>
 *   <li>ENCLAVE: each 4-connected piece of one faction's land that holds no forced chunk goes to the runner-up at each
 *       chunk (if it reaches I_min there), else to nobody.</li>
 *   <li>COMMIT: hysteresis against the stored holder. Corrections (forced, snap, smoothing, enclave) and land the
 *       holder no longer reaches (I below I_min) change at once; otherwise the challenger must have
 *       I &gt;= (1 + hysteresisMargin) x I_holder on {@code hysteresisEvaluations} evaluations in a row.</li>
 * </ol>
 */
public final class OwnershipJob
{
    /** A chunk that changed hands; faction indices are those of {@link TerritoryMap} (0 = nobody). */
    public record Change(long chunk, int from, int to)
    {
    }

    private enum Stage
    {
        RAW, SMOOTH, ENCLAVE, COMMIT, DONE
    }

    private final TerritoryMap map;
    private final TerrainCache terrain;
    private final TerrainRules rules;
    private final Influence.Params params;
    private final List<InfluenceField> fields = new ArrayList<>();
    private final int[] fieldIndex;
    private final Map<Integer, InfluenceField> byIndex = new HashMap<>();
    private final Grid.Shorts forced;
    private final List<Long> regions;
    private final Grid.Shorts raw = new Grid.Shorts();
    private final Grid.Shorts runner = new Grid.Shorts();
    private final Grid.Floats topI = new Grid.Floats(0f);
    private final Grid.Floats secondI = new Grid.Floats(0f);
    private final Grid.Bytes contested = new Grid.Bytes();
    private final Grid.Bytes corrected = new Grid.Bytes();
    private final Grid.Shorts smooth = new Grid.Shorts();
    private final Grid.Bytes visited = new Grid.Bytes();
    private final List<Change> changes = new ArrayList<>();
    private final List<Long> newlyContested = new ArrayList<>();
    /** Regions where an owner, a contested flag or a contested chunk's runner-up changed (border adjacency, Phase 4). */
    private final java.util.Set<Long> adjacencyRegions = new java.util.LinkedHashSet<>();
    /** Indices into {@link #fields} of the fields that reach each region, so a region only looks at those. */
    private final Map<Long, int[]> regionFields = new HashMap<>();
    private Stage stage = Stage.RAW;
    private int cursor;
    private int cellCursor;
    private static final int[] NONE = new int[0];
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    /** Cells per step between deadline checks (a region is 1024 cells). */
    static final int CELL_STEP = 128;

    /**
     * @param forced faction index (plus one) a chunk must belong to: settlement centres and colony claims
     */
    public OwnershipJob(final TerritoryMap map, final TerrainCache terrain, final TerrainRules rules, final Influence.Params params,
                        final List<InfluenceField> fields, final Grid.Shorts forced)
    {
        this.map = map;
        this.terrain = terrain;
        this.rules = rules;
        this.params = params;
        this.fields.addAll(fields);
        this.fieldIndex = new int[fields.size()];
        for (int i = 0; i < fields.size(); i++)
        {
            fieldIndex[i] = map.index(fields.get(i).faction);
            byIndex.put(fieldIndex[i], fields.get(i));
        }
        this.forced = forced;
        final TreeSet<Long> area = new TreeSet<>(map.regionKeys());
        for (final InfluenceField f : fields)
        {
            area.addAll(f.regionKeys());
        }
        area.addAll(forced.regionKeys());
        this.regions = new ArrayList<>(area);
        final Map<Long, List<Integer>> reach = new HashMap<>();
        for (int f = 0; f < fields.size(); f++)
        {
            for (final long rk : fields.get(f).regionKeys())
            {
                reach.computeIfAbsent(rk, k -> new ArrayList<>()).add(f);
            }
        }
        reach.forEach((rk, list) -> regionFields.put(rk, list.stream().mapToInt(Integer::intValue).toArray()));
    }

    public List<Change> changes()
    {
        return changes;
    }

    public List<Long> newlyContested()
    {
        return newlyContested;
    }

    /** Regions whose border adjacency counts may have changed ({@link Adjacency#update}). */
    public java.util.Set<Long> adjacencyRegions()
    {
        return adjacencyRegions;
    }

    public boolean done()
    {
        return stage == Stage.DONE;
    }

    /** Runs until done or until {@code deadline} (System.nanoTime) passes; at least one region per call. */
    public boolean run(final long deadline)
    {
        boolean first = true;
        while (stage != Stage.DONE)
        {
            if (!first && System.nanoTime() > deadline)
            {
                return false;
            }
            first = false;
            if (cursor >= regions.size())
            {
                stage = Stage.values()[stage.ordinal() + 1];
                cursor = 0;
                cellCursor = 0;
                continue;
            }
            final long rk = regions.get(cursor);
            final int to = Math.min(Grid.CELLS, cellCursor + CELL_STEP);
            switch (stage)
            {
                case RAW -> { raw(rk, cellCursor, to); step(to); }
                case SMOOTH -> { smooth(rk, cellCursor, to); step(to); }
                case ENCLAVE -> { if (enclaves(rk, deadline)) { cursor++; cellCursor = 0; } }
                case COMMIT -> { commit(rk, cellCursor, to); step(to); }
                default -> { }
            }
        }
        return true;
    }

    /** Moves the cell cursor to {@code to}, and to the next region once the region is done. */
    private void step(final int to)
    {
        cellCursor = to;
        if (cellCursor >= Grid.CELLS)
        {
            cursor++;
            cellCursor = 0;
        }
    }

    private void raw(final long rk, final int from, final int to)
    {
        final int rx = Grid.x(rk);
        final int rz = Grid.z(rk);
        final int[] here = regionFields.getOrDefault(rk, NONE);
        final float[][] inf = new float[here.length][];
        final byte[][] wet = new byte[here.length][];
        for (int j = 0; j < here.length; j++)
        {
            inf[j] = fields.get(here[j]).region(rk);
            wet[j] = fields.get(here[j]).wetRegion(rk);
        }
        final double iMin = params.minInfluence();
        for (int i = from; i < to; i++)
        {
            final int x = Grid.cellX(rx, i);
            final int z = Grid.cellZ(rz, i);
            // best and next are positions in "here"; fieldIndex[here[best]] is the faction's map index.
            int best = -1;
            int next = -1;
            float bI = 0;
            float nI = 0;
            for (int f = 0; f < here.length; f++)
            {
                final float v = inf[f] == null ? 0f : inf[f][i];
                if (v > bI)
                {
                    next = best;
                    nI = bI;
                    best = f;
                    bI = v;
                }
                else if (v > nI)
                {
                    next = f;
                    nI = v;
                }
            }
            int owner = best >= 0 && bI >= iMin ? fieldIndex[here[best]] : 0;
            boolean fix = false;
            if (owner != 0 && next >= 0 && nI >= iMin && nI >= params.snapShare() * bI
                && wet[best] != null && wet[best][i] != 0 && (wet[next] == null || wet[next][i] == 0))
            {
                owner = fieldIndex[here[next]];
                fix = true;
            }
            final int f0 = forced.get(x, z);
            if (f0 != 0)
            {
                fix = owner != f0;
                owner = f0;
            }
            if (owner != 0)
            {
                raw.set(x, z, (short) owner);
            }
            if (bI > 0)
            {
                topI.set(x, z, bI);
            }
            if (next >= 0 && nI > 0)
            {
                secondI.set(x, z, nI);
                runner.set(x, z, (short) fieldIndex[here[next]]);
            }
            if (f0 == 0 && owner != 0 && next >= 0 && nI >= iMin && nI >= (1 - params.contestedMargin()) * bI)
            {
                contested.set(x, z, (byte) 1);
            }
            if (fix)
            {
                corrected.set(x, z, (byte) 1);
            }
        }
    }

    private boolean barrier(final int x, final int z)
    {
        final int rule = terrain.rule(x, z);
        if (rule < 0)
        {
            return false;
        }
        return rules.water(rule) != TerrainRules.WATER_NONE || rules.cost(rule, terrain.slope(x, z), false, false) >= params.barrierCost();
    }

    private void smooth(final long rk, final int from, final int to)
    {
        final int rx = Grid.x(rk);
        final int rz = Grid.z(rk);
        final int[] ids = new int[8];
        final int[] counts = new int[8];
        for (int i = from; i < to; i++)
        {
            final int x = Grid.cellX(rx, i);
            final int z = Grid.cellZ(rz, i);
            final int own = raw.get(x, z);
            int result = own;
            if (forced.get(x, z) == 0 && !barrier(x, z))
            {
                int kinds = 0;
                for (int dx = -1; dx <= 1; dx++)
                {
                    for (int dz = -1; dz <= 1; dz++)
                    {
                        if ((dx == 0 && dz == 0) || barrier(x + dx, z + dz))
                        {
                            continue;
                        }
                        final int o = raw.get(x + dx, z + dz);
                        int k = 0;
                        while (k < kinds && ids[k] != o) k++;
                        if (k == kinds)
                        {
                            ids[kinds] = o;
                            counts[kinds++] = 0;
                        }
                        counts[k]++;
                    }
                }
                for (int k = 0; k < kinds; k++)
                {
                    if (counts[k] >= params.smoothingMajority() && ids[k] != own)
                    {
                        final InfluenceField f = byIndex.get(ids[k]);
                        if (ids[k] == 0 || (f != null && f.at(x, z) > 0))
                        {
                            result = ids[k];
                            corrected.set(x, z, (byte) 1);
                        }
                    }
                }
            }
            if (result != 0)
            {
                smooth.set(x, z, (short) result);
            }
        }
    }

    /** Finds and settles the enclaves that start in this region; false if the deadline stopped it part way. */
    private boolean enclaves(final long rk, final long deadline)
    {
        final int rx = Grid.x(rk);
        final int rz = Grid.z(rk);
        for (; cellCursor < Grid.CELLS; cellCursor++)
        {
            final int x = Grid.cellX(rx, cellCursor);
            final int z = Grid.cellZ(rz, cellCursor);
            final int o = smooth.get(x, z);
            if (o == 0 || visited.get(x, z) != 0)
            {
                continue;
            }
            final List<Long> piece = new ArrayList<>();
            boolean anchored = false;
            final ArrayDeque<Long> queue = new ArrayDeque<>();
            queue.add(Grid.key(x, z));
            visited.set(x, z, (byte) 1);
            while (!queue.isEmpty())
            {
                final long k = queue.poll();
                piece.add(k);
                final int cx = Grid.x(k);
                final int cz = Grid.z(k);
                if (forced.get(cx, cz) == o)
                {
                    anchored = true;
                }
                for (final int[] d : SIDES)
                {
                    final int nx = cx + d[0];
                    final int nz = cz + d[1];
                    if (visited.get(nx, nz) == 0 && smooth.get(nx, nz) == o)
                    {
                        visited.set(nx, nz, (byte) 1);
                        queue.add(Grid.key(nx, nz));
                    }
                }
            }
            if (!anchored)
            {
                for (final long k : piece)
                {
                    final int cx = Grid.x(k);
                    final int cz = Grid.z(k);
                    final int r = runner.get(cx, cz);
                    final int to = r != 0 && r != o && secondI.get(cx, cz) >= params.minInfluence() ? r : 0;
                    smooth.set(cx, cz, (short) to);
                    corrected.set(cx, cz, (byte) 1);
                }
            }
            if (System.nanoTime() > deadline)
            {
                cellCursor++;
                return cellCursor >= Grid.CELLS;
            }
        }
        return true;
    }

    private void commit(final long rk, final int from, final int to)
    {
        final int rx = Grid.x(rk);
        final int rz = Grid.z(rk);
        final double margin = 1 + params.hysteresisMargin();
        for (int i = from; i < to; i++)
        {
            final int x = Grid.cellX(rx, i);
            final int z = Grid.cellZ(rz, i);
            final int want = smooth.get(x, z);
            final int held = map.owner.get(x, z);
            int now = held;
            if (want == held)
            {
                clearPending(x, z);
            }
            else
            {
                final InfluenceField holder = byIndex.get(held);
                final float heldI = holder == null ? 0f : holder.at(x, z);
                if (held == 0 || corrected.get(x, z) != 0 || heldI < params.minInfluence() || want == 0)
                {
                    now = want;
                    clearPending(x, z);
                }
                else
                {
                    final InfluenceField challenger = byIndex.get(want);
                    final float wantI = challenger == null ? 0f : challenger.at(x, z);
                    if (wantI >= margin * heldI)
                    {
                        final int count = map.pending.get(x, z) == want ? map.pendingCount.get(x, z) + 1 : 1;
                        if (count >= params.hysteresisEvaluations())
                        {
                            now = want;
                            clearPending(x, z);
                        }
                        else
                        {
                            map.pending.set(x, z, (short) want);
                            map.pendingCount.set(x, z, (byte) count);
                        }
                    }
                    else
                    {
                        clearPending(x, z);
                    }
                }
            }
            if (now != held)
            {
                map.owner.set(x, z, (short) now);
                changes.add(new Change(Grid.key(x, z), held, now));
            }
            final boolean wasContested = map.contested(x, z);
            final boolean isContested = now != 0 && contested.get(x, z) != 0;
            if (isContested && !wasContested)
            {
                newlyContested.add(Grid.key(x, z));
            }
            final short runnerNow = runner.get(x, z);
            if (now != held || isContested != wasContested || isContested && runnerNow != map.runnerUp.get(x, z))
            {
                adjacencyRegions.add(Grid.regionKey(x, z));
            }
            map.flags.set(x, z, (byte) (isContested ? TerritoryMap.CONTESTED : 0));
            map.top.set(x, z, topI.get(x, z));
            map.second.set(x, z, secondI.get(x, z));
            map.runnerUp.set(x, z, runnerNow);
        }
    }

    private void clearPending(final int x, final int z)
    {
        map.pending.set(x, z, (short) 0);
        map.pendingCount.set(x, z, (byte) 0);
    }
}
