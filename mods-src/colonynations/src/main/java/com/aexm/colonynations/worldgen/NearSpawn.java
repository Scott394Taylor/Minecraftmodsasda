package com.aexm.colonynations.worldgen;

import com.aexm.colonynations.util.Rng;

/**
 * The near-spawn settlement (docs/17-founding-sites.md section 17.6; Scott, 2026-12-08: "Have the factions to spawn
 * between 300 - 1200 blocks of at least 1 cardinal direction"). One AI settlement per world is planned due north, east,
 * south or west of world spawn, between {@code min} and {@code max} blocks from it. The four directions are tried in an
 * order taken from the world seed; in each, the site screen starts half-way along the band and may move the site
 * anywhere inside the direction's cone ({@link #inCone}). Pure Java, unit tested.
 */
public final class NearSpawn
{
    /** North, east, south, west as (dx, dz) unit steps (Minecraft: north is -z, east is +x). */
    public static final int[][] DIRECTIONS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    public static final String[] NAMES = {"north", "east", "south", "west"};

    private NearSpawn()
    {
    }

    /** The order in which the four directions are tried for this seed: a rotation of N, E, S, W. */
    public static int[] order(final long seed)
    {
        final int start = (int) Math.floorMod(Rng.hash(seed, 0, 0, "colonynations:near_spawn"), 4L);
        return new int[] {start, (start + 1) % 4, (start + 2) % 4, (start + 3) % 4};
    }

    /** The first spot tried in a direction: half-way along the band. */
    public static int[] planned(final int spawnX, final int spawnZ, final int dir, final int min, final int max)
    {
        final int d = (min + max) / 2;
        return new int[] {spawnX + DIRECTIONS[dir][0] * d, spawnZ + DIRECTIONS[dir][1] * d};
    }

    /** How far the screen may move the planned spot: enough to reach both ends of the band. */
    public static int shift(final int min, final int max)
    {
        return Math.max(0, (max - min + 1) / 2);
    }

    /**
     * True if (x, z) lies in the direction's band and cone: its distance along the direction is within [min, max] and
     * its sideways offset at most half of that (about 26.6 degrees either side), so the town is clearly "north of spawn"
     * and not north-east.
     */
    public static boolean inCone(final int spawnX, final int spawnZ, final int dir, final int min, final int max, final int x, final int z)
    {
        final long dx = x - spawnX;
        final long dz = z - spawnZ;
        final long along = dx * DIRECTIONS[dir][0] + dz * DIRECTIONS[dir][1];
        final long side = Math.abs(dx * DIRECTIONS[dir][1] - dz * DIRECTIONS[dir][0]);
        return along >= min && along <= max && 2 * side <= along;
    }

    /** The roll of the near-spawn site in a direction (seeds culture, names and the rest, like a region's site roll). */
    public static long roll(final long seed, final int dir)
    {
        return Rng.hash(seed, dir, 1, "colonynations:near_spawn_roll");
    }
}
