package com.aexm.colonynations.overhaul.tier;

import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;

/**
 * Spec 10 Phase 3 part 5 (docs/overhaul/design.md 3.4): the wall of a walled AI capital of either kind, saved in
 * {@code OverhaulRecord.walls} by settlement id (additive, record version 1, schema 2). The plan and its pieces are 05's
 * ({@link WallPlan}, {@link WallBuild}); the fields mirror the wall fields of 05's {@code OutpostRecord}.
 */
public final class CapitalWallRecord
{
    /** The wall plan (05's planner on the town's nominal square, {@link CapitalWalls#plan}). */
    public WallPlan wall;
    /** The level being raised (0 = none); above {@code level} while pieces are being built. */
    public int target;
    /** The level every piece has reached, as last rated. */
    public int level;
    /** The wall style pinned while a piece stands or a level is being raised (05's D-O105), or null. */
    public String style;
    /** The defence rating last added to the settlement's defence (05's design 7.8). */
    public double defense;
    /** The town radius (blocks) the plan was made for. */
    public int radius;
    /** Overhaul day the plan was made. */
    public long planned = -1;

    public void repair()
    {
        if (wall != null)
        {
            wall.repair();
        }
        target = Math.max(0, Math.min(WallBuild.MAX_LEVEL, target));
        level = Math.max(0, Math.min(WallBuild.MAX_LEVEL, level));
        if (!Double.isFinite(defense) || defense < 0)
        {
            defense = 0;
        }
        radius = Math.max(0, radius);
    }
}
