package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.data.WallStyleDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * One simulated day of an abstract AI outpost's wall (docs/outposts/design.md 7.6 to 7.8; Phase 2b part 2; pure). Called
 * by {@code WorldSim.catchUp} once per simulated day after the economy:
 * <ol>
 *     <li>the AI rule (D-O54): with nothing being built and the wall below its purpose's highest level, the faction starts
 *     the next level when its funds are at least {@code reserve} x the fee, and pays the fee (category OUTPOST);</li>
 *     <li>building (D-O52, D-O55): up to {@code wallPiecesPerDay} pieces of the target level, paid from the outpost's
 *     stock, then its parent's;</li>
 *     <li>the rating (design 7.8): level, towers built, guards (D-O56), morale from the settlement, readiness from the
 *     record once Phase 3 sets it, else 1. The caller adds it to {@code Settlement.defense}.</li>
 * </ol>
 */
public final class WallDay
{
    private WallDay()
    {
    }

    /** Guards of a simulated outpost (D-O56): 1 per guard tower (MineColonies: one guard each), barracks level, at most its people. */
    public static int guards(final Settlement s)
    {
        int g = 0;
        for (final BuildingRecord b : s.buildings)
        {
            if (b.level <= 0)
            {
                continue;
            }
            if ("guardtower".equals(b.type))
            {
                g += 1;
            }
            else if ("barracks".equals(b.type))
            {
                g += b.level;
            }
        }
        return Math.max(0, Math.min(g, s.population));
    }

    /**
     * Guards for the rating: a real outpost's counted guards ({@code OutpostRecord.guards}, Phase 2b part 3, from
     * {@code IJob#isGuard}) when counted, else {@link #guards(Settlement)}.
     */
    public static int guards(final Settlement s, final OutpostRecord r)
    {
        if (r != null && r.guards >= 0 && s.state == com.aexm.colonynations.settlement.SettlementState.REAL)
        {
            return r.guards;
        }
        return guards(s);
    }

    /** The wall style of the outpost's faction (design 12.2, D-O13). */
    public static WallStyleDef style(final Content content, final Nation n)
    {
        return content.wallStyle(n == null ? null : n.culture, n == null ? null : n.government);
    }

    /**
     * Phase 5b part 2 (design 12.2, D-O105): the style the outpost's wall is built in: the pinned {@code r.wallStyle} while it
     * is loaded, else the faction's (read only; {@link #pin} sets it).
     */
    public static WallStyleDef style(final Content content, final Nation n, final OutpostRecord r)
    {
        if (r != null && r.wallStyle != null)
        {
            final WallStyleDef d = content.wallStyles.get(r.wallStyle);
            if (d != null)
            {
                return d;
            }
        }
        return style(content, n);
    }

    /**
     * Phase 5b part 2 (D-O105): pins {@code r.wallStyle}, so that a new owner or a change of government does not count the
     * standing wall as damaged and rebuild it in another style. When a level is started on a wall with no piece standing
     * ({@code wallTarget} above 0), the faction's style is pinned; while no piece stands and nothing is being raised, the pin
     * is cleared. A standing wall without a pin was built before Phase 5b part 2 (the field is new, design 2.3) and pins its
     * culture's style, the only lookup there was then. Returns the style to build with
     * ({@link #style(Content, Nation, OutpostRecord)}).
     */
    public static WallStyleDef pin(final Content content, final Nation n, final OutpostRecord r)
    {
        if (r == null)
        {
            return style(content, n);
        }
        boolean standing = false;
        if (r.wall != null)
        {
            for (final com.aexm.colonynations.outpost.wall.WallPlan.Cell c : r.wall.loop)
            {
                if (c.built > 0)
                {
                    standing = true;
                    break;
                }
            }
        }
        final boolean known = r.wallStyle != null && content.wallStyles.containsKey(r.wallStyle);
        if (!standing && r.wallTarget <= 0)
        {
            r.wallStyle = null;
        }
        else if (!known)
        {
            final WallStyleDef d = standing ? content.wallStyle(n == null ? null : n.culture, null) : style(content, n);
            r.wallStyle = d == null ? null : d.id;
        }
        return style(content, n, r);
    }

    /**
     * The AI rule (D-O54): starts the next level when nothing is being built, the plan is ok, the level is below the
     * purpose's highest and funds cover reserve x fee. Returns true when a level was started (fee paid).
     */
    public static boolean decide(final WorldState state, final Content content, final Nation n, final OutpostRecord r, final long day)
    {
        if (n == null || !n.isAi() || r == null || r.wall == null || !r.wall.ok())
        {
            return false;
        }
        final OutpostRulesDef rules = content.outpostRules();
        final int level = WallBuild.level(r.wall);
        final int next = level + 1;
        if (r.wallTarget > level || next > rules.wallAi.maxLevel(r.purpose) || !WallBuild.canRaise(r.wall, next))
        {
            return false;
        }
        final double fee = rules.wallFee(next);
        if (Treasury.funds(state, n, day) + 1e-9 < fee * rules.wallAi.reserve(next))
        {
            return false;
        }
        final double paid = fee <= 0 ? 0 : Treasury.spend(state, n, fee, day, Category.OUTPOST);
        if (paid + 1e-9 < fee)
        {
            return false;
        }
        r.wallTarget = next;
        return true;
    }

    /**
     * Builds today's pieces towards {@code r.wallTarget}; returns how many. A player's outpost is never built here: its
     * builder builds the pieces through work orders (Phase 2b part 3). An AI outpost's simulated pieces are pasted in the
     * world once it is a real colony with loaded chunks ({@code WallPlan.Cell.placed}).
     */
    public static int build(final WorldState state, final Content content, final Nation n, final Settlement s, final OutpostRecord r)
    {
        if (s.playerOwned || r.wall == null || r.wallTarget <= WallBuild.level(r.wall))
        {
            return 0;
        }
        final List<Map<String, Double>> stocks = new ArrayList<>();
        stocks.add(s.stock);
        final Settlement parent = r.parent == null ? null : state.settlement(r.parent);
        if (parent != null && parent != s && !parent.playerOwned)
        {
            stocks.add(parent.stock);
        }
        final int built = WallBuild.simulateDay(r.wall, r.wallTarget, content.outpostRules(), pin(content, n, r), stocks);
        if (built > 0)
        {
            for (final Map<String, Double> st : stocks)
            {
                st.replaceAll((k, v) -> MathUtil.round2(v));
            }
        }
        return built;
    }

    /** Sets {@code r.wallLevel} and {@code r.defense} (design 7.8) and returns the rating (no government form). */
    public static double rate(final Content content, final Settlement s, final OutpostRecord r)
    {
        return rate(content, s, r, null);
    }

    /**
     * Same, with the owner's {@code government} (Phase 5b, design 12.1): its outpost form's garrison factor weighs the
     * guards (game balance); null = no form.
     */
    public static double rate(final Content content, final Settlement s, final OutpostRecord r, final String government)
    {
        final WallPlan p = r.wall;
        final int level = WallBuild.level(p);
        r.wallLevel = level;
        final double readiness = r.readiness < 0 ? 1 : r.readiness;
        // Phase 3 (design 8.2, 8.3): the garrison's supply morale once the supply rule ran, else the settlement's.
        final double morale = r.morale >= 0 ? r.morale : s.morale;
        final double garrison = government == null ? 1.0 : content.outpostForm(government).bonus.garrison;
        r.defense = MathUtil.round2(WallBuild.rating(content.outpostRules(), level, WallBuild.towersBuilt(p), guards(s, r), morale, readiness,
            garrison));
        return r.defense;
    }

    /**
     * The rating last recorded for an outpost, or for a settlement chartered from one (design 9.4: its wall stays and
     * keeps its term) ({@code OutpostRecord.defense}); 0 for any other settlement.
     */
    public static double recorded(final WorldState state, final Settlement s)
    {
        OutpostRecord r = Outposts.record(state, s);
        if (r == null)
        {
            r = Outposts.chartered(state, s);
        }
        return r == null ? 0 : r.defense;
    }

    /**
     * The whole day: decide, build, rate. Returns the rating to add to {@code Settlement.defense}; 0 for a non-outpost. A
     * settlement chartered from an outpost (design 9.4) only rates the wall it has: nothing more is raised or built.
     */
    public static double day(final WorldState state, final Content content, final Nation n, final Settlement s, final long day)
    {
        final OutpostRecord r = Outposts.record(state, s);
        if (r == null)
        {
            final OutpostRecord kept = Outposts.chartered(state, s);
            return kept == null ? 0 : rate(content, s, kept, n == null ? null : n.government);
        }
        pin(content, n, r);
        decide(state, content, n, r, day);
        build(state, content, n, s, r);
        return rate(content, s, r, n == null ? null : n.government);
    }
}
