package com.aexm.colonynations.settlement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Where a new building goes when a town wakes (Phase 2 hand-off, {@code Construction}). Pure Java, unit tested
 * (LayoutTest); the world checks (claim, loaded chunks, terrain) come in as a predicate.
 * <pre>
 *   candidates = centres on an 8-block grid within maxRadius of the Town Hall, nearest first
 *   footprint  = the blueprint's size around the centre, plus a 3-block margin (room to walk between buildings)
 *   a centre is taken if its footprint overlaps no existing building (MineColonies corners) and no building placed
 *   earlier in the same batch, and the world check accepts it
 * </pre>
 */
public final class Layout
{
    public static final int STEP = 8;
    public static final int MARGIN = 3;

    /** An axis-aligned rectangle in block coordinates, inclusive. */
    public record Box(int minX, int minZ, int maxX, int maxZ)
    {
        public static Box of(final int x1, final int z1, final int x2, final int z2)
        {
            return new Box(Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2));
        }

        /** The footprint of a sizeX x sizeZ blueprint centred on (cx, cz), grown by {@code margin} on each side. */
        public static Box around(final int cx, final int cz, final int sizeX, final int sizeZ, final int margin)
        {
            final int minX = cx - sizeX / 2 - margin;
            final int minZ = cz - sizeZ / 2 - margin;
            return new Box(minX, minZ, minX + sizeX - 1 + 2 * margin, minZ + sizeZ - 1 + 2 * margin);
        }

        public boolean overlaps(final Box o)
        {
            return minX <= o.maxX && o.minX <= maxX && minZ <= o.maxZ && o.minZ <= maxZ;
        }
    }

    private Layout()
    {
    }

    /** Candidate centres (absolute), nearest to (cx, cz) first; the centre itself is skipped (the Town Hall is there). */
    public static List<int[]> candidates(final int cx, final int cz, final int maxRadius)
    {
        final List<int[]> out = new ArrayList<>();
        for (int dx = -maxRadius; dx <= maxRadius; dx += STEP)
        {
            for (int dz = -maxRadius; dz <= maxRadius; dz += STEP)
            {
                if ((dx != 0 || dz != 0) && dx * dx + dz * dz <= maxRadius * maxRadius)
                {
                    out.add(new int[] {cx + dx, cz + dz});
                }
            }
        }
        out.sort(Comparator.<int[]>comparingInt(o -> (o[0] - cx) * (o[0] - cx) + (o[1] - cz) * (o[1] - cz))
            .thenComparingInt(o -> o[0]).thenComparingInt(o -> o[1]));
        return out;
    }

    /**
     * The first free centre for a sizeX x sizeZ building, or null. {@code taken} is updated with the new footprint
     * when one is found, so a batch can call this repeatedly.
     */
    public static int[] place(final int cx, final int cz, final int maxRadius, final int sizeX, final int sizeZ, final List<Box> taken,
                              final Predicate<int[]> worldAccepts)
    {
        for (final int[] c : candidates(cx, cz, maxRadius))
        {
            final Box box = Box.around(c[0], c[1], sizeX, sizeZ, MARGIN);
            boolean free = true;
            for (final Box t : taken)
            {
                if (box.overlaps(t))
                {
                    free = false;
                    break;
                }
            }
            if (free && worldAccepts.test(c))
            {
                taken.add(Box.around(c[0], c[1], sizeX, sizeZ, 0));
                return c;
            }
        }
        return null;
    }
}
