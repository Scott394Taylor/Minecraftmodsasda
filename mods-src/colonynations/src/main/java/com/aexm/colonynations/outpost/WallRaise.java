package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlace;
import com.aexm.colonynations.outpost.wall.WallRepair;

/**
 * Outposts Phase 2b part 3 (docs/outposts/design.md 7.6, 7.7): the player's "Raise wall" action on the Government page's
 * Outposts list (pure). The Sovereign or a Lord ({@link Outposts#mayCharter}) pays the level's fee in emerald items
 * (D-O25: the faction has no player treasury yet) and the outpost's builder then builds the level piece by piece through
 * MineColonies work orders, gate first. The materials are what the blueprints hold, requested by the builder as usual.
 * A raise that stopped (its work order was removed or refused, or a blueprint was missing) is resumed without a new fee.
 */
public final class WallRaise
{
    /** Why a raise is refused; {@code OK} when it may go ahead. Lang {@code colonynations.gov.outposts.wall.<id>}. */
    public enum Verdict
    {
        OK,
        RANK,
        AI,
        NO_PLAN,
        CELL,
        BUILDING,
        TOP,
        FUNDS;

        public String id()
        {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private WallRaise()
    {
    }

    /** The level the next raise would reach (the wall's level + 1), or 0 when the wall is at the top. */
    public static int next(final OutpostRecord r)
    {
        if (r == null || r.wall == null)
        {
            return 0;
        }
        final int level = WallBuild.level(r.wall);
        return level >= WallBuild.MAX_LEVEL ? 0 : level + 1;
    }

    /** The fee of the next raise in emerald items (whole emeralds, rounded up as the charter's cost is). */
    public static int fee(final OutpostRulesDef rules, final OutpostRecord r)
    {
        final int next = next(r);
        return next <= 0 ? 0 : Outposts.emeraldItems(rules.wallFee(next));
    }

    /** Whether the player {@code uuid} may raise the wall of the outpost with {@code emeralds} emerald items on hand. */
    public static Verdict check(final Nation n, final String uuid, final OutpostRulesDef rules, final OutpostRecord r, final int emeralds)
    {
        if (n == null || n.isAi())
        {
            return Verdict.AI;
        }
        if (!Outposts.mayCharter(n, uuid))
        {
            return Verdict.RANK;
        }
        if (r == null || r.wall == null || !r.wall.ok() || r.wall.pieces() == 0)
        {
            return Verdict.NO_PLAN;
        }
        if (!WallPlace.fits(r.wall))
        {
            return Verdict.CELL;
        }
        final int level = WallBuild.level(r.wall);
        if (r.wallTarget > level)
        {
            return Verdict.BUILDING;
        }
        final int next = next(r);
        if (next <= 0 || !WallBuild.canRaise(r.wall, next))
        {
            return Verdict.TOP;
        }
        if (emeralds < fee(rules, r))
        {
            return Verdict.FUNDS;
        }
        return Verdict.OK;
    }

    /** Starts the next level (the caller has taken the fee). Returns the level started. */
    public static int raise(final OutpostRecord r)
    {
        final int next = next(r);
        r.wallTarget = next;
        r.wallStop = null;
        return next;
    }

    /** True when a stopped raise or repair may be resumed by this player (no fee). */
    public static boolean mayResume(final Nation n, final String uuid, final OutpostRecord r)
    {
        return n != null && !n.isAi() && Outposts.mayCharter(n, uuid) && r != null && r.wallStop != null && r.wall != null
            && (r.wallTarget > WallBuild.level(r.wall) || !WallPlace.toPlace(r.wall).isEmpty());
    }

    /**
     * Phase 2b part 3b (design 7.9): whether this player may ask for a wall check of a player outpost (the Sovereign or a
     * Lord, a buildable plan with at least one piece standing). The check is free: the builder asks for the blocks of
     * any piece it puts back, as for a raise.
     */
    public static boolean mayCheck(final Nation n, final String uuid, final OutpostRecord r)
    {
        return n != null && !n.isAi() && Outposts.mayCharter(n, uuid) && r != null && r.wall != null && r.wall.ok()
            && WallPlace.fits(r.wall) && WallRepair.standing(r.wall) > 0;
    }

    /**
     * Phase 2b part 3b: the admin line {@code outpost wall <id> raise} (no fee, no rank, AI outposts too): {@code OK},
     * else why not ({@code NO_PLAN}, {@code CELL}, {@code BUILDING}, {@code TOP}).
     */
    public static Verdict adminCheck(final OutpostRecord r)
    {
        if (r == null || r.wall == null || !r.wall.ok() || r.wall.pieces() == 0)
        {
            return Verdict.NO_PLAN;
        }
        if (!WallPlace.fits(r.wall))
        {
            return Verdict.CELL;
        }
        if (r.wallTarget > WallBuild.level(r.wall))
        {
            return Verdict.BUILDING;
        }
        final int next = next(r);
        return next <= 0 || !WallBuild.canRaise(r.wall, next) ? Verdict.TOP : Verdict.OK;
    }

    /** Resumes a stopped raise. */
    public static void resume(final OutpostRecord r)
    {
        r.wallStop = null;
    }
}
