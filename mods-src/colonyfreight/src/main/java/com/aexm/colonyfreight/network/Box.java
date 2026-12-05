package com.aexm.colonyfreight.network;

/**
 * A map area on the x/z plane, inclusive on both ends. Districts ignore height: a district is a part of the map.
 */
public record Box(int minX, int minZ, int maxX, int maxZ)
{
    public Box
    {
        if (minX > maxX || minZ > maxZ)
        {
            throw new IllegalArgumentException("min corner must not exceed max corner");
        }
    }

    /** A box from any two opposite corners. */
    public static Box of(final int x1, final int z1, final int x2, final int z2)
    {
        return new Box(Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2));
    }

    public boolean contains(final int x, final int z)
    {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    public double centerX()
    {
        return (minX + maxX) / 2.0;
    }

    public double centerZ()
    {
        return (minZ + maxZ) / 2.0;
    }

    public long area()
    {
        return (long) (maxX - minX + 1) * (maxZ - minZ + 1);
    }
}
