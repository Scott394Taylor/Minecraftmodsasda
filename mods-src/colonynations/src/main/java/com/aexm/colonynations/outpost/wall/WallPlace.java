package com.aexm.colonynations.outpost.wall;

import com.aexm.colonynations.data.WallStyleDef;

import java.util.ArrayList;
import java.util.List;

/**
 * Outposts Phase 2b part 3 (docs/outposts/design.md 7.6): where and how a wall piece stands in the world. Pure (no
 * Minecraft classes), so the arithmetic is tested without a server.
 * <ul>
 *   <li>Anchor: the cell's north-west block + ({@value #OFFSET}, h + 1, {@value #OFFSET}), which is the blueprint's
 *       primary offset (2, footing rows, 2) written by {@code tools/blueprints/gen_walls.py}: the footing rows go into
 *       the ground at the cell's median ground top {@code h}, the wall starts one block above it.</li>
 *   <li>Rotation: the planner's facing (straight 0 N, 1 E, 2 S, 3 W; corner 0 NE, 1 SE, 2 SW, 3 NW) is the index into
 *       Structurize's {@code RotationMirror.NOT_MIRRORED} = {NONE, R90, R180, R270}, clockwise
 *       (Structurize 1.0.840 {@code api/RotationMirror.java:22-35}); the blueprints are drawn facing north.</li>
 *   <li>The blueprint at a level: the style's segment for {@link WallBuild#segment}, so a tower slot on the towers level
 *       is the {@code tower} blueprint.</li>
 * </ul>
 * The blueprints are one {@value #CELL} x {@value #CELL} cell; a plan with another cell size is not built (the config's
 * {@code wallCell} is 5 by default).
 */
public final class WallPlace
{
    /**
     * {@code WallPlan.reason} of a simulated plan kept for a real colony because no plan on its real ground holds the wall's
     * level: it is never planned again and never pasted (its heights are estimates).
     */
    public static final String KEPT = "estimate_kept";

    /** The blueprints' cell size. */
    public static final int CELL = 5;
    /** The blueprints' primary offset in x and z. */
    public static final int OFFSET = 2;

    private WallPlace()
    {
    }

    /** True when the plan's cells are the size of the blueprints. */
    public static boolean fits(final WallPlan p)
    {
        return p != null && p.cell == CELL;
    }

    /** The anchor of cell {@code i}: x, y, z. */
    public static int[] anchor(final WallPlan p, final int i)
    {
        final WallPlan.Cell c = p.loop.get(i);
        return new int[] {p.blockX(c) + OFFSET, c.h + 1, p.blockZ(c) + OFFSET};
    }

    /** The cell's rotation: an index into {@code RotationMirror.NOT_MIRRORED}. */
    public static int rotation(final WallPlan p, final int i)
    {
        return Math.floorMod(p.loop.get(i).facing, 4);
    }

    /** The blueprint path of cell {@code i} at {@code level} in the style's pack, or null when the style has none. */
    public static String path(final WallStyleDef style, final WallPlan p, final int i, final int level)
    {
        if (style == null || level <= 0 || p.loop.get(i).piece == Piece.NONE)
        {
            return null;
        }
        return style.segment(level, WallBuild.segment(p, i, level));
    }

    /** Cells built but not yet standing in the world (a simulated piece waiting for its paste), in build order. */
    public static List<Integer> toPlace(final WallPlan p)
    {
        final List<Integer> out = new ArrayList<>();
        if (p == null || !p.ok())
        {
            return out;
        }
        for (final int i : WallBuild.order(p))
        {
            final WallPlan.Cell c = p.loop.get(i);
            if (c.built > c.placed)
            {
                out.add(i);
            }
        }
        return out;
    }

    /** Records that cell {@code i}'s blueprint at {@code level} stands in the world (never lowers it). */
    public static void placed(final WallPlan p, final int i, final int level)
    {
        final WallPlan.Cell c = p.loop.get(i);
        c.placed = Math.max(c.placed, Math.min(level, c.built));
    }

    /**
     * A new plan made on real terrain for an outpost whose wall was built in the simulation on estimated heights (an
     * outpost that became a real colony): the new plan keeps the old wall's level, every piece built at it and nothing
     * placed, so the pieces are pasted on the real ground. Returns the level carried.
     */
    public static int carry(final WallPlan old, final WallPlan fresh)
    {
        final int level = WallBuild.level(old);
        if (level <= 0 || fresh == null || !fresh.ok())
        {
            return 0;
        }
        for (int i = 0; i < fresh.loop.size(); i++)
        {
            final WallPlan.Cell c = fresh.loop.get(i);
            c.built = WallBuild.need(fresh, i, level);
            c.placed = 0;
        }
        return WallBuild.level(fresh);
    }

    /**
     * Whether a piece counts as built from what stands in the world: {@code matched} of the blueprint's {@code solid}
     * blocks (those that are not air or a Structurize placeholder) are in place. At least {@value #MATCH_PERCENT}%, so a
     * block or two a raider broke or a player changed does not undo a finished piece.
     */
    public static boolean standing(final int matched, final int solid)
    {
        return solid > 0 && matched * 100 >= solid * MATCH_PERCENT;
    }

    /** Share of a blueprint's blocks that must be in place for {@link #standing}. */
    public static final int MATCH_PERCENT = 90;
}
