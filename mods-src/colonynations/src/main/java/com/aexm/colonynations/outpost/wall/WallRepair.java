package com.aexm.colonynations.outpost.wall;

import java.util.ArrayList;
import java.util.List;

/**
 * Outposts Phase 2b part 3b (docs/outposts/design.md 7.9): finding and putting back damaged wall pieces (pure).
 * <p>
 * A check reads each piece that stands in the world ({@code placed} above 0) and counts its blueprint's blocks the way
 * a finished work order is checked ({@link WallPlace#standing}, 90%). A piece below that is damaged: it is no longer
 * placed, so it waits again in {@link WallPlace#toPlace}. A player's outpost then gets a builder work order for it
 * (the builder asks for the blocks as for any order); an AI outpost's piece is pasted again. Its built level is kept: a
 * damaged piece is not a lower wall, only one that must be put back (a simplification: the rating does not drop while
 * a piece waits, R-O6).
 */
public final class WallRepair
{
    private WallRepair()
    {
    }

    /** Cells that stand in the world, in build order, except {@code skip} (the cell a work order has, or -1). */
    public static List<Integer> toCheck(final WallPlan p, final int skip)
    {
        final List<Integer> out = new ArrayList<>();
        if (p == null || !p.ok())
        {
            return out;
        }
        for (final int i : WallBuild.order(p))
        {
            if (i != skip && p.loop.get(i).placed > 0)
            {
                out.add(i);
            }
        }
        return out;
    }

    /** Pieces that stand in the world (what a check would read). */
    public static int standing(final WallPlan p)
    {
        return toCheck(p, -1).size();
    }

    /**
     * Marks cell {@code i} damaged: it no longer counts as standing, so it waits for its builder order or paste again.
     * Returns true when it was standing.
     */
    public static boolean damage(final WallPlan p, final int i)
    {
        if (p == null || i < 0 || i >= p.loop.size())
        {
            return false;
        }
        final WallPlan.Cell c = p.loop.get(i);
        if (c.placed <= 0)
        {
            return false;
        }
        c.placed = 0;
        return true;
    }
}
