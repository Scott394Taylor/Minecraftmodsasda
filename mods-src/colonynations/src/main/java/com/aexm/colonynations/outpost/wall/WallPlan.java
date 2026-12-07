package com.aexm.colonynations.outpost.wall;

import java.util.ArrayList;
import java.util.List;

/**
 * An outpost's wall plan (docs/outposts/design.md 2.2 field {@code wall}, 7.1 to 7.4), saved in {@code OutpostRecord.wall}:
 * the grid (block origin of cell 0,0, cell size in blocks, cells per side), the loop cells in order of the grid with their
 * piece, facing and height, the gate cells and tower slots (indices into {@link #loop}), the planner's cost and how many
 * changes it made. {@code status} is {@code ok}, or {@code blocked} when no loop avoids every forbidden cell (then
 * {@code reason} says why). {@code built} per cell is for Phase 2b (0 = not built).
 */
public final class WallPlan
{
    public static final int VERSION = 1;

    public int version = VERSION;
    public String status = "ok";
    public String reason;
    public int originX;
    public int originZ;
    public int cell;
    public int size;
    /** Day planned, and a hash of the buildings it was planned around (a change re-plans while nothing is built). */
    public long day;
    public int buildingsHash;
    /** True when planned on real heightmaps (a loaded outpost). */
    public boolean real;
    /** What the gate was aimed at (design 7.3): {@code road}, {@code faction_road}, {@code parent} or {@code none}. */
    public String gateTarget;
    public double cost;
    public int changes;
    /** Cells inside the wall, and their bounds in cells. */
    public int region;
    public int minX;
    public int minZ;
    public int maxX;
    public int maxZ;
    public List<Cell> loop = new ArrayList<>();
    public List<Integer> gates = new ArrayList<>();
    public List<Integer> towers = new ArrayList<>();

    /** One loop cell: grid position, piece, facing (0 to 3, see {@link WallPlanner}), surface height, built level. */
    public static final class Cell
    {
        public int x;
        public int z;
        public Piece piece;
        public int facing;
        public int h;
        public int built;
        /**
         * Phase 2b part 3 (design 7.6): the level whose blueprint stands in the world at this cell; below {@link #built}
         * while the paste of a simulated piece waits for a loaded chunk. 0 = nothing placed.
         */
        public int placed;

        public Cell()
        {
        }

        public Cell(final int x, final int z, final Piece piece, final int facing, final int h)
        {
            this.x = x;
            this.z = z;
            this.piece = piece;
            this.facing = facing;
            this.h = h;
        }
    }

    public boolean ok()
    {
        return "ok".equals(status);
    }

    /** Loop cells holding {@code p}. */
    public int count(final Piece p)
    {
        int n = 0;
        for (final Cell c : loop)
        {
            n += c.piece == p ? 1 : 0;
        }
        return n;
    }

    /** Loop cells that hold a piece (every cell but cliffs). */
    public int pieces()
    {
        return loop.size() - count(Piece.NONE);
    }

    /** Block x and z of a cell's north-west corner. */
    public int blockX(final Cell c)
    {
        return originX + c.x * cell;
    }

    public int blockZ(final Cell c)
    {
        return originZ + c.z * cell;
    }

    /**
     * The cells inside the wall, rebuilt from the loop (index z x size + x): every cell that is not a loop cell and cannot
     * reach the grid's border through non-loop cells. The loop holds every 8-neighbour of the region, so a 4-step path
     * from outside cannot slip between two loop cells.
     */
    public boolean[] inside()
    {
        final int n = Math.max(0, size);
        final boolean[] wall = new boolean[n * n];
        for (final Cell c : loop)
        {
            if (c.x >= 0 && c.z >= 0 && c.x < n && c.z < n)
            {
                wall[c.z * n + c.x] = true;
            }
        }
        final boolean[] out = new boolean[n * n];
        final java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        for (int i = 0; i < n * n; i++)
        {
            final int x = i % n;
            final int z = i / n;
            if (!wall[i] && (x == 0 || z == 0 || x == n - 1 || z == n - 1))
            {
                out[i] = true;
                queue.add(i);
            }
        }
        while (!queue.isEmpty())
        {
            final int i = queue.poll();
            final int x = i % n;
            final int z = i / n;
            for (int d = 0; d < 4; d++)
            {
                final int ax = x + WallPlanner.DX[d];
                final int az = z + WallPlanner.DZ[d];
                if (ax >= 0 && az >= 0 && ax < n && az < n && !wall[az * n + ax] && !out[az * n + ax])
                {
                    out[az * n + ax] = true;
                    queue.add(az * n + ax);
                }
            }
        }
        final boolean[] in = new boolean[n * n];
        for (int i = 0; i < n * n; i++)
        {
            in[i] = !wall[i] && !out[i];
        }
        return in;
    }

    /** True when block x, z lies in a cell inside the wall. */
    public boolean inside(final int blockX, final int blockZ)
    {
        final int x = Math.floorDiv(blockX - originX, Math.max(1, cell));
        final int z = Math.floorDiv(blockZ - originZ, Math.max(1, cell));
        return x >= 0 && z >= 0 && x < size && z < size && inside()[z * size + x];
    }

    /** The loop cell holding block x, z, or null. */
    public Cell cellAt(final int blockX, final int blockZ)
    {
        final int x = Math.floorDiv(blockX - originX, Math.max(1, cell));
        final int z = Math.floorDiv(blockZ - originZ, Math.max(1, cell));
        for (final Cell c : loop)
        {
            if (c.x == x && c.z == z)
            {
                return c;
            }
        }
        return null;
    }

    /** Fixes what an older or hand-edited save may hold. */
    public void repair()
    {
        if (loop == null)
        {
            loop = new ArrayList<>();
        }
        loop.removeIf(java.util.Objects::isNull);
        for (final Cell c : loop)
        {
            if (c.piece == null)
            {
                c.piece = Piece.STRAIGHT;
            }
            c.facing = Math.floorMod(c.facing, 4);
            c.built = Math.max(0, c.built);
            c.placed = Math.max(0, Math.min(c.placed, c.built));
        }
        if (gates == null)
        {
            gates = new ArrayList<>();
        }
        if (towers == null)
        {
            towers = new ArrayList<>();
        }
        gates.removeIf(i -> i == null || i < 0 || i >= loop.size());
        towers.removeIf(i -> i == null || i < 0 || i >= loop.size());
        if (status == null)
        {
            status = "ok";
        }
    }
}
