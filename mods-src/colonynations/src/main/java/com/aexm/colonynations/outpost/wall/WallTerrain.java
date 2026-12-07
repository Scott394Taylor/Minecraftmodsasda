package com.aexm.colonynations.outpost.wall;

/**
 * What the wall planner reads, per cell of a square grid of {@code size} x {@code size} cells (docs/outposts/design.md
 * 7.1): the cell's surface height (the median of its columns), its roughness (highest minus lowest surface), the deepest
 * water or other fluid in it, whether it is blocked (a block entity that is not a hut, or outside the colony's claim) and
 * whether a building touches it. Index = z x size + x. Filled by the server from real heightmaps; pure.
 */
public final class WallTerrain
{
    public final int size;
    public final int[] height;
    public final int[] roughness;
    public final int[] water;
    public final boolean[] blocked;
    public final boolean[] building;

    public WallTerrain(final int size)
    {
        this.size = size;
        this.height = new int[size * size];
        this.roughness = new int[size * size];
        this.water = new int[size * size];
        this.blocked = new boolean[size * size];
        this.building = new boolean[size * size];
    }

    public int index(final int x, final int z)
    {
        return z * size + x;
    }

    public boolean inside(final int x, final int z)
    {
        return x >= 0 && z >= 0 && x < size && z < size;
    }

    /** Sets one cell's height (flat ground at {@code h}) for tests and simple callers. */
    public WallTerrain fill(final int h)
    {
        java.util.Arrays.fill(height, h);
        return this;
    }

    /** Marks the cells of a block rectangle (inclusive, in cell units already) as touched by a building. */
    public void building(final int x1, final int z1, final int x2, final int z2)
    {
        for (int z = Math.max(0, Math.min(z1, z2)); z <= Math.min(size - 1, Math.max(z1, z2)); z++)
        {
            for (int x = Math.max(0, Math.min(x1, x2)); x <= Math.min(size - 1, Math.max(x1, x2)); x++)
            {
                building[index(x, z)] = true;
            }
        }
    }
}
