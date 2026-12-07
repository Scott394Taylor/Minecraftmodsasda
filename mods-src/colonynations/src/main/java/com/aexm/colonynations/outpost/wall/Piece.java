package com.aexm.colonynations.outpost.wall;

/**
 * The piece standing on one loop cell of an outpost wall (docs/outposts/design.md 7.1). {@code NONE} is a cliff cell: the
 * cliff is the wall. Towers are slots on corner and straight cells ({@link WallPlan#towers}), filled at wall level 3.
 */
public enum Piece
{
    NONE,
    STRAIGHT,
    CORNER,
    INNER_CORNER,
    GATE,
    SLOPE1,
    SLOPE2,
    SLOPE3;

    public String id()
    {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Straight-like pieces that form a run along one side. */
    public boolean run()
    {
        return this == STRAIGHT || this == GATE || this == SLOPE1 || this == SLOPE2 || this == SLOPE3;
    }
}
