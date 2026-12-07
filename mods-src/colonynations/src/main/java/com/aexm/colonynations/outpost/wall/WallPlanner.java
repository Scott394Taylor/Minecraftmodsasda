package com.aexm.colonynations.outpost.wall;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The outpost wall planner (docs/outposts/design.md 7.2 to 7.4), pure and time-sliced: each {@link #step()} makes at most
 * one change, so the server runs it inside a time budget per tick.
 *
 * <pre>
 *   R      = the cells inside the wall; the loop is the ring of cells just outside R (8-neighbourhood)
 *   cost   = sum over loop cells of piece(c) + sum over 4-adjacent loop pairs of step(a, b) + 0.05 x |R| + 0.5 x innerCorners(R)
 *   piece  = 0 for a cliff cell (a 4-neighbour outside the wall lies 4 or more blocks lower); PENALTY when forbidden
 *            (water deeper than 1 block, a block entity, outside the claim); else 1 + 0.5 x roughness
 *   step   = 0.5 x |h(a) - h(b)|, PENALTY for 4 blocks or more; no step to or from a cliff cell
 * </pre>
 * The design charges each loop cell's step to "the previous loop cell"; counting every 4-adjacent pair of loop cells once
 * is the same for a simple loop and needs no loop order (a reading, D-O41). Forbidden cells cost {@link #PENALTY} instead of
 * infinity so the climb can leave them; a plan that still holds one is {@code blocked}.
 * <p>
 * Start: the bounding rectangle of the building cells (every cell a building touches, plus one cell of margin; the
 * design's "grown by one cell" is that margin, as its worked example 7.5 reads it, D-O41). Improve: the single change
 * (add a cell next to R, remove a cell of R that is not a building cell, or take in a whole patch of forbidden cells that
 * touches the loop, D-O47) that lowers the cost most, keeping R 4-connected, without holes and with its loop inside the
 * grid; stop when none does or after {@code maxChanges}.
 * <p>
 * Facing: a straight piece faces away from R, 0 north, 1 east, 2 south, 3 west; a corner faces its outer diagonal, 0
 * north-east, 1 south-east, 2 south-west, 3 north-west.
 */
public final class WallPlanner
{
    public static final double PENALTY = 1000.0;
    public static final int MAX_CHANGES = 200;
    /** A loop cell whose outward neighbour lies this many blocks lower is a cliff cell (design 7.1). */
    public static final int CLIFF_DROP = 4;
    /** A height step of this many blocks or more between two loop cells is not allowed (design 7.2). */
    public static final int MAX_STEP = 4;
    static final int[] DX = {0, 1, 0, -1};
    static final int[] DZ = {-1, 0, 1, 0};

    private final WallTerrain t;
    private final int n;
    private final boolean[] need;
    private final int maxChanges;
    private boolean[] r;
    private double cost;
    private int changes;
    private boolean done;
    private boolean edge;
    /** The scan in progress: next candidate cell, the best one so far and its cost, the trial region. */
    private int scan;
    private int scanBest = -1;
    private double scanBestCost;
    private boolean[] trial;
    /** The best multi-cell candidate of the scan (a swallowed patch), or null; and the loop of R at the scan's start. */
    private boolean[] scanBestRegion;
    private boolean[] scanLoop;

    public WallPlanner(final WallTerrain terrain)
    {
        this(terrain, MAX_CHANGES);
    }

    public WallPlanner(final WallTerrain terrain, final int maxChanges)
    {
        this.t = terrain;
        this.n = terrain.size;
        this.maxChanges = maxChanges;
        this.need = new boolean[n * n];
        int minX = n;
        int minZ = n;
        int maxX = -1;
        int maxZ = -1;
        for (int z = 0; z < n; z++)
        {
            for (int x = 0; x < n; x++)
            {
                if (!terrain.building[t.index(x, z)])
                {
                    continue;
                }
                for (int dz = -1; dz <= 1; dz++)
                {
                    for (int dx = -1; dx <= 1; dx++)
                    {
                        final int ax = x + dx;
                        final int az = z + dz;
                        if (!t.inside(ax, az))
                        {
                            continue;
                        }
                        if (ax < 1 || az < 1 || ax > n - 2 || az > n - 2)
                        {
                            edge = true; // the loop cannot go round it inside the grid
                            continue;
                        }
                        need[t.index(ax, az)] = true;
                        minX = Math.min(minX, ax);
                        minZ = Math.min(minZ, az);
                        maxX = Math.max(maxX, ax);
                        maxZ = Math.max(maxZ, az);
                    }
                }
            }
        }
        if (maxX < 0)
        {
            final int c = n / 2;
            minX = Math.max(1, c - 1);
            minZ = Math.max(1, c - 1);
            maxX = Math.min(n - 2, c + 1);
            maxZ = Math.min(n - 2, c + 1);
        }
        r = new boolean[n * n];
        for (int z = minZ; z <= maxZ; z++)
        {
            for (int x = minX; x <= maxX; x++)
            {
                r[t.index(x, z)] = true;
            }
        }
        cost = cost(r);
    }

    public boolean done()
    {
        return done;
    }

    public double cost()
    {
        return cost;
    }

    public int changes()
    {
        return changes;
    }

    public boolean[] region()
    {
        return r.clone();
    }

    /** Runs to the end (tests, small grids). */
    public WallPlanner run()
    {
        while (!step())
        {
            // one change per step
        }
        return this;
    }

    /** One hill-climbing change (design 7.2 step 2). Returns true once the climb has ended. */
    public boolean step()
    {
        return work(Long.MAX_VALUE) && done;
    }

    /**
     * Works until {@code deadlineNanos} ({@link System#nanoTime()}): scans candidate changes in grid order, resuming where
     * the last call stopped, and applies the best one when a scan completes. The candidate order is fixed, so the plan
     * does not depend on how the work is sliced. Returns true when a scan completed in this call (a change was made or the
     * climb ended); {@link #done()} says which.
     */
    public boolean work(final long deadlineNanos)
    {
        if (done)
        {
            return true;
        }
        if (changes >= maxChanges)
        {
            done = true;
            return true;
        }
        if (scan == 0)
        {
            scanBest = -1;
            scanBestRegion = null;
            scanBestCost = cost - 1e-9;
            trial = r.clone();
            scanLoop = loop(r);
        }
        final int all = 2 * n * n;
        while (scan < all)
        {
            final int k = scan++;
            if (k < n * n)
            {
                single(k);
            }
            else
            {
                swallow(k - n * n);
            }
            if (scan < all && System.nanoTime() >= deadlineNanos)
            {
                return false;
            }
        }
        scan = 0;
        if (scanBest < 0 && scanBestRegion == null)
        {
            done = true;
            return true;
        }
        if (scanBestRegion != null)
        {
            r = scanBestRegion;
        }
        else
        {
            r[scanBest] = !r[scanBest];
        }
        cost = scanBestCost;
        changes++;
        return true;
    }

    /** Candidate: add or remove the single cell {@code i}. */
    private void single(final int i)
    {
        final int x = i % n;
        final int z = i / n;
        if (r[i])
        {
            if (need[i])
            {
                return;
            }
            trial[i] = false;
        }
        else
        {
            if (x < 1 || z < 1 || x > n - 2 || z > n - 2 || !touches(r, x, z))
            {
                return;
            }
            trial[i] = true;
        }
        if (valid(trial))
        {
            final double c = cost(trial);
            if (c < scanBestCost)
            {
                scanBestCost = c;
                scanBest = i;
                scanBestRegion = null;
            }
        }
        trial[i] = r[i];
    }

    /**
     * Candidate for a forbidden loop cell {@code i}: take in the whole patch of forbidden cells 4-connected to it (a pond, a
     * row of chests) and any hole that leaves. One cell at a time cannot cross such a patch, because each added cell puts
     * the loop on the next forbidden cell (D-O47).
     */
    private void swallow(final int i)
    {
        if (!scanLoop[i] || !forbidden(i) || cliff(i, r, scanLoop))
        {
            return;
        }
        final boolean[] grown = r.clone();
        final int[] queue = new int[n * n];
        int head = 0;
        int tail = 0;
        queue[tail++] = i;
        final boolean[] seen = new boolean[n * n];
        seen[i] = true;
        while (head < tail)
        {
            final int j = queue[head++];
            final int x = j % n;
            final int z = j / n;
            if (x < 1 || z < 1 || x > n - 2 || z > n - 2)
            {
                continue; // R stays off the grid's border
            }
            grown[j] = true;
            for (int d = 0; d < 4; d++)
            {
                final int ax = x + DX[d];
                final int az = z + DZ[d];
                if (t.inside(ax, az) && !seen[t.index(ax, az)] && !r[t.index(ax, az)] && forbidden(t.index(ax, az)))
                {
                    seen[t.index(ax, az)] = true;
                    queue[tail++] = t.index(ax, az);
                }
            }
        }
        fillHoles(grown);
        if (java.util.Arrays.equals(grown, r) || !valid(grown))
        {
            return;
        }
        final double c = cost(grown);
        if (c < scanBestCost)
        {
            scanBestCost = c;
            scanBest = -1;
            scanBestRegion = grown;
        }
    }

    /** Adds to {@code region} every cell outside it that cannot reach the grid's border through cells outside it. */
    private void fillHoles(final boolean[] region)
    {
        final boolean[] out = new boolean[region.length];
        final int[] queue = new int[region.length];
        int head = 0;
        int tail = 0;
        for (int j = 0; j < region.length; j++)
        {
            final int x = j % n;
            final int z = j / n;
            if (!region[j] && (x == 0 || z == 0 || x == n - 1 || z == n - 1))
            {
                out[j] = true;
                queue[tail++] = j;
            }
        }
        while (head < tail)
        {
            final int j = queue[head++];
            for (int d = 0; d < 4; d++)
            {
                final int ax = j % n + DX[d];
                final int az = j / n + DZ[d];
                if (t.inside(ax, az) && !region[t.index(ax, az)] && !out[t.index(ax, az)])
                {
                    out[t.index(ax, az)] = true;
                    queue[tail++] = t.index(ax, az);
                }
            }
        }
        for (int j = 0; j < region.length; j++)
        {
            region[j] |= !out[j];
        }
    }

    private boolean touches(final boolean[] region, final int x, final int z)
    {
        for (int d = 0; d < 4; d++)
        {
            final int ax = x + DX[d];
            final int az = z + DZ[d];
            if (t.inside(ax, az) && region[t.index(ax, az)])
            {
                return true;
            }
        }
        return false;
    }

    /** R is not empty, 4-connected and has no hole. */
    boolean valid(final boolean[] region)
    {
        int first = -1;
        int count = 0;
        for (int i = 0; i < region.length; i++)
        {
            if (region[i])
            {
                count++;
                if (first < 0)
                {
                    first = i;
                }
            }
        }
        if (count == 0)
        {
            return false;
        }
        if (flood(region, true, new int[] {first}) != count)
        {
            return false;
        }
        // No hole: every cell outside R reaches the grid's border through cells outside R.
        final List<Integer> border = new ArrayList<>();
        for (int i = 0; i < region.length; i++)
        {
            final int x = i % n;
            final int z = i / n;
            if (!region[i] && (x == 0 || z == 0 || x == n - 1 || z == n - 1))
            {
                border.add(i);
            }
        }
        final int[] starts = border.stream().mapToInt(Integer::intValue).toArray();
        return flood(region, false, starts) == region.length - count;
    }

    private int flood(final boolean[] region, final boolean value, final int[] starts)
    {
        final boolean[] seen = new boolean[region.length];
        final int[] queue = new int[region.length];
        int head = 0;
        int tail = 0;
        for (final int s : starts)
        {
            if (region[s] == value && !seen[s])
            {
                seen[s] = true;
                queue[tail++] = s;
            }
        }
        while (head < tail)
        {
            final int i = queue[head++];
            final int x = i % n;
            final int z = i / n;
            for (int d = 0; d < 4; d++)
            {
                final int ax = x + DX[d];
                final int az = z + DZ[d];
                if (!t.inside(ax, az))
                {
                    continue;
                }
                final int j = t.index(ax, az);
                if (!seen[j] && region[j] == value)
                {
                    seen[j] = true;
                    queue[tail++] = j;
                }
            }
        }
        return tail;
    }

    /** The loop: cells outside R with an 8-neighbour in R. */
    boolean[] loop(final boolean[] region)
    {
        final boolean[] loop = new boolean[region.length];
        for (int i = 0; i < region.length; i++)
        {
            if (!region[i])
            {
                continue;
            }
            final int x = i % n;
            final int z = i / n;
            for (int dz = -1; dz <= 1; dz++)
            {
                for (int dx = -1; dx <= 1; dx++)
                {
                    if (t.inside(x + dx, z + dz) && !region[t.index(x + dx, z + dz)])
                    {
                        loop[t.index(x + dx, z + dz)] = true;
                    }
                }
            }
        }
        return loop;
    }

    boolean cliff(final int i, final boolean[] region, final boolean[] loop)
    {
        final int x = i % n;
        final int z = i / n;
        for (int d = 0; d < 4; d++)
        {
            final int ax = x + DX[d];
            final int az = z + DZ[d];
            if (!t.inside(ax, az))
            {
                continue;
            }
            final int j = t.index(ax, az);
            if (!region[j] && !loop[j] && t.height[j] <= t.height[i] - CLIFF_DROP)
            {
                return true;
            }
        }
        return false;
    }

    boolean forbidden(final int i)
    {
        return t.water[i] > 1 || t.blocked[i] || t.building[i];
    }

    /** Design 7.2's cost of a region. */
    public double cost(final boolean[] region)
    {
        final boolean[] loop = loop(region);
        final boolean[] cliff = new boolean[region.length];
        double c = 0;
        int area = 0;
        for (int i = 0; i < region.length; i++)
        {
            if (region[i])
            {
                area++;
            }
            if (!loop[i])
            {
                continue;
            }
            cliff[i] = cliff(i, region, loop);
            if (cliff[i])
            {
                continue;
            }
            c += forbidden(i) ? PENALTY : 1.0 + 0.5 * t.roughness[i];
        }
        for (int i = 0; i < region.length; i++)
        {
            if (!loop[i] || cliff[i])
            {
                continue;
            }
            final int x = i % n;
            final int z = i / n;
            for (int d = 1; d <= 2; d++) // east and south: each pair once
            {
                final int ax = x + DX[d];
                final int az = z + DZ[d];
                if (!t.inside(ax, az))
                {
                    continue;
                }
                final int j = t.index(ax, az);
                if (loop[j] && !cliff[j])
                {
                    final int step = Math.abs(t.height[i] - t.height[j]);
                    c += step >= MAX_STEP ? PENALTY : 0.5 * step;
                }
            }
        }
        int inner = 0;
        for (int z = 0; z < n - 1; z++)
        {
            for (int x = 0; x < n - 1; x++)
            {
                final int k = (region[t.index(x, z)] ? 1 : 0) + (region[t.index(x + 1, z)] ? 1 : 0) + (region[t.index(x, z + 1)] ? 1 : 0)
                    + (region[t.index(x + 1, z + 1)] ? 1 : 0);
                if (k == 3)
                {
                    inner++;
                }
            }
        }
        return c + 0.05 * area + 0.5 * inner;
    }

    // ------------------------------------------------------------------------------------------------ the plan

    /**
     * Design 7.1 step 3, 7.3 and 7.4: pieces, gates and tower slots for the region found. {@code targets} are gate targets
     * in cell units (x, z), the first the main one; a further target more than 90 degrees from it gets a second gate.
     */
    public WallPlan plan(final int originX, final int originZ, final int cell, final List<double[]> targets, final int towerSpacing)
    {
        final WallPlan p = new WallPlan();
        p.originX = originX;
        p.originZ = originZ;
        p.cell = cell;
        p.size = n;
        p.cost = Math.round(cost * 100.0) / 100.0;
        p.changes = changes;
        final boolean[] loop = loop(r);
        p.minX = n;
        p.minZ = n;
        p.maxX = -1;
        p.maxZ = -1;
        for (int i = 0; i < r.length; i++)
        {
            if (r[i])
            {
                p.region++;
                p.minX = Math.min(p.minX, i % n);
                p.minZ = Math.min(p.minZ, i / n);
                p.maxX = Math.max(p.maxX, i % n);
                p.maxZ = Math.max(p.maxZ, i / n);
            }
        }
        final int[] at = new int[r.length];
        java.util.Arrays.fill(at, -1);
        boolean forbiddenLeft = false;
        for (int i = 0; i < r.length; i++)
        {
            if (!loop[i])
            {
                continue;
            }
            at[i] = p.loop.size();
            final boolean isCliff = cliff(i, r, loop);
            forbiddenLeft |= !isCliff && forbidden(i);
            p.loop.add(piece(i, isCliff));
        }
        // Steps of 4 or more between loop pieces also block the plan.
        for (int i = 0; i < r.length; i++)
        {
            if (at[i] < 0 || p.loop.get(at[i]).piece == Piece.NONE)
            {
                continue;
            }
            for (int d = 1; d <= 2; d++)
            {
                final int ax = i % n + DX[d];
                final int az = i / n + DZ[d];
                if (t.inside(ax, az) && at[t.index(ax, az)] >= 0 && p.loop.get(at[t.index(ax, az)]).piece != Piece.NONE
                    && Math.abs(t.height[i] - t.height[t.index(ax, az)]) >= MAX_STEP)
                {
                    forbiddenLeft = true;
                }
            }
        }
        if (edge)
        {
            p.status = "blocked";
            p.reason = "building_edge";
        }
        else if (forbiddenLeft)
        {
            p.status = "blocked";
            p.reason = "forbidden";
        }
        gates(p, at, targets);
        towers(p, towerSpacing);
        return p;
    }

    private WallPlan.Cell piece(final int i, final boolean isCliff)
    {
        final int x = i % n;
        final int z = i / n;
        final int h = t.height[i];
        final List<Integer> rn = new ArrayList<>();
        for (int d = 0; d < 4; d++)
        {
            final int ax = x + DX[d];
            final int az = z + DZ[d];
            if (t.inside(ax, az) && r[t.index(ax, az)])
            {
                rn.add(d);
            }
        }
        if (isCliff)
        {
            return new WallPlan.Cell(x, z, Piece.NONE, rn.isEmpty() ? 0 : (rn.get(0) + 2) % 4, h);
        }
        if (rn.isEmpty())
        {
            for (int dz = -1; dz <= 1; dz += 2)
            {
                for (int dx = -1; dx <= 1; dx += 2)
                {
                    if (t.inside(x + dx, z + dz) && r[t.index(x + dx, z + dz)])
                    {
                        return new WallPlan.Cell(x, z, Piece.CORNER, diagonal(-dx, -dz), h);
                    }
                }
            }
            return new WallPlan.Cell(x, z, Piece.STRAIGHT, 0, h);
        }
        for (final int a : rn)
        {
            for (final int b : rn)
            {
                if ((a + 1) % 4 == b)
                {
                    return new WallPlan.Cell(x, z, Piece.INNER_CORNER, diagonal(-(DX[a] + DX[b]), -(DZ[a] + DZ[b])), h);
                }
            }
        }
        final int facing = (rn.get(0) + 2) % 4;
        int rise = 0;
        final boolean[] loop = loop(r);
        for (int d = 0; d < 4; d++)
        {
            final int ax = x + DX[d];
            final int az = z + DZ[d];
            if (t.inside(ax, az) && loop[t.index(ax, az)] && !cliff(t.index(ax, az), r, loop))
            {
                rise = Math.max(rise, h - t.height[t.index(ax, az)]);
            }
        }
        final Piece p = rise == 1 ? Piece.SLOPE1 : rise == 2 ? Piece.SLOPE2 : rise == 3 ? Piece.SLOPE3 : Piece.STRAIGHT;
        return new WallPlan.Cell(x, z, p, facing, h);
    }

    /** 0 north-east, 1 south-east, 2 south-west, 3 north-west. */
    static int diagonal(final int dx, final int dz)
    {
        if (dx > 0)
        {
            return dz < 0 ? 0 : 1;
        }
        return dz > 0 ? 2 : 3;
    }

    private int maxStep(final WallPlan p, final int[] at, final WallPlan.Cell c)
    {
        int m = 0;
        for (int d = 0; d < 4; d++)
        {
            final int ax = c.x + DX[d];
            final int az = c.z + DZ[d];
            if (t.inside(ax, az) && at[t.index(ax, az)] >= 0)
            {
                final WallPlan.Cell o = p.loop.get(at[t.index(ax, az)]);
                if (o.piece != Piece.NONE)
                {
                    m = Math.max(m, Math.abs(c.h - o.h));
                }
            }
        }
        return m;
    }

    /** Design 7.3: the gate on the straight cell facing the target best, ties nearest the ray from R's centre. */
    private void gates(final WallPlan p, final int[] at, final List<double[]> targets)
    {
        final double cx = (p.minX + p.maxX + 1) / 2.0;
        final double cz = (p.minZ + p.maxZ + 1) / 2.0;
        final List<double[]> dirs = new ArrayList<>();
        if (targets != null)
        {
            for (final double[] tg : targets)
            {
                final double dx = tg[0] - cx;
                final double dz = tg[1] - cz;
                final double len = Math.hypot(dx, dz);
                if (len > 1e-9)
                {
                    dirs.add(new double[] {dx / len, dz / len});
                }
            }
        }
        if (dirs.isEmpty())
        {
            dirs.add(new double[] {0, 1}); // no target: south
        }
        addGate(p, at, dirs.get(0), cx, cz);
        for (int k = 1; k < dirs.size(); k++)
        {
            if (dirs.get(k)[0] * dirs.get(0)[0] + dirs.get(k)[1] * dirs.get(0)[1] < 0)
            {
                addGate(p, at, dirs.get(k), cx, cz); // more than 90 degrees from the first: a second gate
                break;
            }
        }
    }

    private void addGate(final WallPlan p, final int[] at, final double[] dir, final double cx, final double cz)
    {
        int best = -1;
        double bestScore = Double.NEGATIVE_INFINITY;
        double bestRay = Double.MAX_VALUE;
        for (int k = 0; k < p.loop.size(); k++)
        {
            final WallPlan.Cell c = p.loop.get(k);
            if (c.piece != Piece.STRAIGHT)
            {
                continue;
            }
            final double score = DX[c.facing] * dir[0] + DZ[c.facing] * dir[1] - 0.2 * maxStep(p, at, c);
            final double vx = c.x + 0.5 - cx;
            final double vz = c.z + 0.5 - cz;
            final double along = vx * dir[0] + vz * dir[1];
            final double ray = along < 0 ? Math.hypot(vx, vz) : Math.hypot(vx - along * dir[0], vz - along * dir[1]);
            if (score > bestScore + 1e-9 || (Math.abs(score - bestScore) <= 1e-9 && ray < bestRay - 1e-9))
            {
                best = k;
                bestScore = score;
                bestRay = ray;
            }
        }
        if (best >= 0)
        {
            p.loop.get(best).piece = Piece.GATE;
            p.gates.add(best);
        }
    }

    /** Design 7.4: every outer corner, and one straight cell in every {@code spacing} along a run longer than it. */
    private void towers(final WallPlan p, final int spacing)
    {
        for (int k = 0; k < p.loop.size(); k++)
        {
            if (p.loop.get(k).piece == Piece.CORNER)
            {
                p.towers.add(k);
            }
        }
        if (spacing <= 0)
        {
            return;
        }
        // Runs: straight-like cells with the same facing on one line, contiguous along it.
        final Map<Long, TreeMap<Integer, Integer>> lines = new TreeMap<>();
        for (int k = 0; k < p.loop.size(); k++)
        {
            final WallPlan.Cell c = p.loop.get(k);
            if (!c.piece.run())
            {
                continue;
            }
            final boolean ns = c.facing == 0 || c.facing == 2;
            final long key = ((long) c.facing << 32) | ((ns ? c.z : c.x) & 0xffffffffL);
            lines.computeIfAbsent(key, x -> new TreeMap<>()).put(ns ? c.x : c.z, k);
        }
        for (final TreeMap<Integer, Integer> line : lines.values())
        {
            final List<Integer> run = new ArrayList<>();
            Integer prev = null;
            for (final Map.Entry<Integer, Integer> e : line.entrySet())
            {
                if (prev != null && e.getKey() != prev + 1)
                {
                    runTowers(p, run, spacing);
                    run.clear();
                }
                run.add(e.getValue());
                prev = e.getKey();
            }
            runTowers(p, run, spacing);
        }
        p.towers.sort(Integer::compare);
    }

    private static void runTowers(final WallPlan p, final List<Integer> run, final int spacing)
    {
        final int len = run.size();
        if (len <= spacing)
        {
            return;
        }
        final int count = len / spacing;
        for (int k = 0; k < count; k++)
        {
            final int ideal = Math.max(0, Math.min(len - 1, (int) Math.round((k + 1) * len / (double) (count + 1)) - 1));
            for (int off = 0; off < len; off++)
            {
                final int a = ideal - off;
                final int b = ideal + off;
                if (a >= 0 && p.loop.get(run.get(a)).piece == Piece.STRAIGHT && !p.towers.contains(run.get(a)))
                {
                    p.towers.add(run.get(a));
                    break;
                }
                if (b < len && p.loop.get(run.get(b)).piece == Piece.STRAIGHT && !p.towers.contains(run.get(b)))
                {
                    p.towers.add(run.get(b));
                    break;
                }
            }
        }
    }
}
