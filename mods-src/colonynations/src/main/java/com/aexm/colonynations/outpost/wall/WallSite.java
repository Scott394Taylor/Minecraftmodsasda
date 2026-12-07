package com.aexm.colonynations.outpost.wall;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Collects what the server reads around an outpost into a {@link WallTerrain} (docs/outposts/design.md 7.1), pure so it is
 * unit-tested: the footprint is the 5 x 5 chunks around the hub's chunk (80 x 80 blocks), cut into cells of {@code cell}
 * blocks. Columns are fed one at a time (real heightmaps, one chunk per tick) or one chunk at a time (territory
 * estimates); {@link #terrain()} then takes each cell's median ground height and its highest minus lowest ground
 * (roughness), the deepest fluid, and whether any column in it is blocked.
 */
public final class WallSite
{
    /** Chunks on each side of the hub's chunk by default (5 x 5 chunks, design 7.1; config outposts.footprintChunks). */
    public static final int FOOTPRINT_RADIUS_CHUNKS = 2;
    /** Blocks reserved on each side of a building whose corners are not known yet (D-O42). */
    public static final int UNKNOWN_HALF = 7;

    public final int originX;
    public final int originZ;
    public final int cell;
    public final int size;
    private final int[][] heights;
    private final int[] counts;
    private final WallTerrain t;
    private final List<int[]> boxes = new ArrayList<>();

    /** The footprint of {@code radiusChunks} chunks on each side of the hub's chunk {@code hubChunkX}, {@code hubChunkZ}. */
    public static WallSite around(final int hubChunkX, final int hubChunkZ, final int radiusChunks, final int cell)
    {
        final int r = Math.max(1, radiusChunks);
        final int blocks = (2 * r + 1) * 16;
        return new WallSite((hubChunkX - r) * 16, (hubChunkZ - r) * 16, cell, blocks / Math.max(1, cell));
    }

    public WallSite(final int originX, final int originZ, final int cell, final int size)
    {
        this.originX = originX;
        this.originZ = originZ;
        this.cell = Math.max(1, cell);
        this.size = Math.max(3, size);
        this.t = new WallTerrain(this.size);
        this.heights = new int[this.size * this.size][this.cell * this.cell];
        this.counts = new int[this.size * this.size];
    }

    public int minChunkX()
    {
        return originX >> 4;
    }

    public int minChunkZ()
    {
        return originZ >> 4;
    }

    public int maxChunkX()
    {
        return (originX + size * cell - 1) >> 4;
    }

    public int maxChunkZ()
    {
        return (originZ + size * cell - 1) >> 4;
    }

    /** The cell holding block x (or z), possibly outside the grid. */
    public int cellX(final int blockX)
    {
        return Math.floorDiv(blockX - originX, cell);
    }

    public int cellZ(final int blockZ)
    {
        return Math.floorDiv(blockZ - originZ, cell);
    }

    /** A block position in cell units (the planner's gate targets). */
    public double[] toCells(final double blockX, final double blockZ)
    {
        return new double[] {(blockX - originX) / cell, (blockZ - originZ) / cell};
    }

    /** One column: its ground height, the depth of fluid above that ground, and whether it is blocked. */
    public void column(final int blockX, final int blockZ, final int ground, final int water, final boolean blocked)
    {
        final int cx = cellX(blockX);
        final int cz = cellZ(blockZ);
        if (!t.inside(cx, cz))
        {
            return;
        }
        final int i = t.index(cx, cz);
        if (counts[i] < heights[i].length)
        {
            heights[i][counts[i]++] = ground;
        }
        t.water[i] = Math.max(t.water[i], Math.max(0, water));
        t.blocked[i] |= blocked;
    }

    /** One chunk from the territory estimate: every column at {@code height}, fluid {@code water} deep (design 7.1). */
    public void chunk(final int chunkX, final int chunkZ, final int height, final int water)
    {
        for (int z = chunkZ << 4; z < (chunkZ << 4) + 16; z++)
        {
            for (int x = chunkX << 4; x < (chunkX << 4) + 16; x++)
            {
                column(x, z, height, water, false);
            }
        }
    }

    /** Marks a block as blocked (a block entity that is not part of a hut, or a spot outside the colony's claim). */
    public void block(final int blockX, final int blockZ)
    {
        final int cx = cellX(blockX);
        final int cz = cellZ(blockZ);
        if (t.inside(cx, cz))
        {
            t.blocked[t.index(cx, cz)] = true;
        }
    }

    /** A building's footprint in blocks (inclusive corners, any order): every cell it touches is a building cell. */
    public void building(final int x1, final int z1, final int x2, final int z2)
    {
        boxes.add(new int[] {Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2)});
        t.building(cellX(Math.min(x1, x2)), cellZ(Math.min(z1, z2)), cellX(Math.max(x1, x2)), cellZ(Math.max(z1, z2)));
    }

    /** A building whose corners are unknown or collapsed to one block: {@value #UNKNOWN_HALF} blocks each way (D-O42). */
    public void building(final int x, final int z)
    {
        building(x - UNKNOWN_HALF, z - UNKNOWN_HALF, x + UNKNOWN_HALF, z + UNKNOWN_HALF);
    }

    /** Hash of the building footprints fed so far, order-free (a change re-plans a wall that has nothing built). */
    public int buildingsHash()
    {
        final List<int[]> sorted = new ArrayList<>(boxes);
        sorted.sort((a, b) -> Arrays.compare(a, b));
        int h = 1;
        for (final int[] b : sorted)
        {
            h = 31 * h + Arrays.hashCode(b);
        }
        return h;
    }

    /** Cells that got at least one column. */
    public int cellsRead()
    {
        int n = 0;
        for (final int c : counts)
        {
            n += c > 0 ? 1 : 0;
        }
        return n;
    }

    /** Finishes the terrain: median ground and roughness per cell (cells with no column keep height 0, roughness 0). */
    public WallTerrain terrain()
    {
        for (int i = 0; i < counts.length; i++)
        {
            if (counts[i] == 0)
            {
                continue;
            }
            final int[] h = Arrays.copyOf(heights[i], counts[i]);
            Arrays.sort(h);
            t.height[i] = h[(h.length - 1) / 2];
            t.roughness[i] = h[h.length - 1] - h[0];
        }
        return t;
    }

    /**
     * Gate targets (design 7.3), in cell units, from the first source that has any: road blocks found near the site (the
     * nearest to {@code centre}, then the nearest more than 90 degrees from it, for a second gate); else the far ends of the
     * faction's open roads from this outpost; else the parent. All positions are block x, z.
     */
    public List<double[]> targets(final double[] centre, final List<int[]> roadBlocks, final List<double[]> roadEnds, final double[] parent)
    {
        final List<double[]> out = new ArrayList<>();
        if (roadBlocks != null && !roadBlocks.isEmpty())
        {
            int[] first = null;
            double best = Double.MAX_VALUE;
            for (final int[] r : roadBlocks)
            {
                final double d = Math.hypot(r[0] + 0.5 - centre[0], r[1] + 0.5 - centre[1]);
                if (d < best - 1e-9 || (Math.abs(d - best) <= 1e-9 && first != null && Arrays.compare(r, first) < 0))
                {
                    best = d;
                    first = r;
                }
            }
            out.add(toCells(first[0] + 0.5, first[1] + 0.5));
            final double fx = first[0] + 0.5 - centre[0];
            final double fz = first[1] + 0.5 - centre[1];
            int[] second = null;
            best = Double.MAX_VALUE;
            for (final int[] r : roadBlocks)
            {
                final double rx = r[0] + 0.5 - centre[0];
                final double rz = r[1] + 0.5 - centre[1];
                final double d = Math.hypot(rx, rz);
                if (rx * fx + rz * fz < 0 && (d < best - 1e-9 || (Math.abs(d - best) <= 1e-9 && second != null && Arrays.compare(r, second) < 0)))
                {
                    best = d;
                    second = r;
                }
            }
            if (second != null)
            {
                out.add(toCells(second[0] + 0.5, second[1] + 0.5));
            }
            return out;
        }
        if (roadEnds != null && !roadEnds.isEmpty())
        {
            for (final double[] e : roadEnds)
            {
                out.add(toCells(e[0], e[1]));
            }
            return out;
        }
        if (parent != null)
        {
            out.add(toCells(parent[0], parent[1]));
        }
        return out;
    }
}
