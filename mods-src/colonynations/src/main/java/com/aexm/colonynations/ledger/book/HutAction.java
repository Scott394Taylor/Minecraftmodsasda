package com.aexm.colonynations.ledger.book;

/**
 * The book's hut button (Phase 3c part 2, D-L2, D-L33): a client action {@code client:hut:<colony>,<x>,<y>,<z>,<dimension>}
 * on a building's row. The client decides when it draws the page: within {@link #RANGE} blocks of the hut, in the same
 * dimension, the button opens MineColonies' own hut window; farther away it locates the building. The server only puts
 * the button on rows of colonies where the player has MineColonies' {@code ACCESS_HUTS}. Pure.
 *
 * @param colony    the MineColonies colony id
 * @param x         the building's position (its hut block)
 * @param y         the building's position
 * @param z         the building's position
 * @param dimension the colony's dimension id, for example {@code minecraft:overworld}
 */
public record HutAction(int colony, int x, int y, int z, String dimension)
{
    /** The client action prefix ("client:" is the book's own, LedgerBlock.CLIENT). */
    public static final String PREFIX = "client:hut:";
    /** MineColonies drops a building window's actions from a player farther than this (D-L2, ground truth GT 2). */
    public static final int RANGE = 15;

    public HutAction
    {
        dimension = dimension == null ? "" : dimension;
    }

    /** The action string for this hut. */
    public String encode()
    {
        return PREFIX + colony + "," + x + "," + y + "," + z + "," + dimension;
    }

    /** The hut an action names, or null when the action is not a well-formed hut action. */
    public static HutAction parse(final String action)
    {
        if (action == null || !action.startsWith(PREFIX))
        {
            return null;
        }
        final String[] p = action.substring(PREFIX.length()).split(",", 5);
        if (p.length != 5 || p[4].isEmpty() || p[4].indexOf(',') >= 0)
        {
            return null;
        }
        try
        {
            return new HutAction(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), p[4]);
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }

    /** True when a player at (px, py, pz) in {@code playerDimension} may use this hut's window (distance to the hut block). */
    public boolean inRange(final String playerDimension, final double px, final double py, final double pz)
    {
        if (!dimension.equals(playerDimension))
        {
            return false;
        }
        final double dx = px - (x + 0.5);
        final double dy = py - (y + 0.5);
        final double dz = pz - (z + 0.5);
        return dx * dx + dy * dy + dz * dz <= (double) RANGE * RANGE;
    }

    /** Whole blocks from (px, pz) to the hut on the ground plane, for the "Locate building" message. */
    public int distance(final double px, final double pz)
    {
        final double dx = px - (x + 0.5);
        final double dz = pz - (z + 0.5);
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    /**
     * The compass direction from (px, pz) to the hut, one of n, ne, e, se, s, sw, w, nw (Minecraft: north is -Z, east
     * is +X), or "here" when the hut is less than one block away.
     */
    public String direction(final double px, final double pz)
    {
        final double dx = (x + 0.5) - px;
        final double dz = (z + 0.5) - pz;
        if (dx * dx + dz * dz < 1)
        {
            return "here";
        }
        // Angle clockwise from north (-Z).
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        if (deg < 0)
        {
            deg += 360;
        }
        final String[] names = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
        return names[(int) Math.round(deg / 45.0) % 8];
    }
}
