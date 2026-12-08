package com.aexm.colonynations.overhaul.tier;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.data.SettlementTierDef;
import com.aexm.colonynations.data.WallStyleDef;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.outpost.WallDay;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallTerrain;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Spec 10 Phase 3 part 5 (docs/overhaul/design.md 3.1 and 3.4): AI capitals of either kind get a wall from Outposts'
 * wall code once they reach Town size, in their government's 05 wall style. Pure; {@code WorldSim} calls {@link #day}
 * once a simulated day for a settlement Colony Nations simulates.
 * <ul>
 *   <li><b>Who</b> ({@link #applies}): a standing settlement of an AI faction (Free Cities too) that is not an outpost
 *   and not player-owned, of size Town or City, whose site tier's {@code settlement_tiers/} file has {@code walls} and a
 *   {@code wallMaxLevel} above 0 (faction capital 3, province capital 2).</li>
 *   <li><b>Plan</b> ({@link #plan}): 05's planner on flat ground over a grid of 5-block cells around the town's nominal
 *   square of side 2 x radius (the simulated town's buildings have no positions), one cell of margin and the loop
 *   outside it; the gate faces the faction capital, else south (05's default). Made once, when walls first apply.</li>
 *   <li><b>Raising</b> ({@link #decide}): 05's AI rule (D-O54) with the tier's highest level: the next level when nothing
 *   is being raised and the funds cover 05's reserve x the fee; the fee is 05's fee for that level scaled by the loop
 *   length against 05's worked-example outpost (36 loop cells), paid from the treasury as {@code Category.CONSTRUCTION}.</li>
 *   <li><b>Building</b> ({@link #build}): {@code wallPiecesPerDay} of the tier a day, materials of the pinned style's
 *   level from the town's stock (05's {@code WallBuild.simulateDay}).</li>
 *   <li><b>Rating</b> ({@link #rate}): 05's rating (design 7.8) with the town's guards and morale, readiness 1, added
 *   to {@code Settlement.defense}. A town that stops being a walled capital keeps its wall and its rating; nothing more is
 *   raised.</li>
 * </ul>
 * Simulated only (D-V54): a capital that becomes a real colony shows no wall blocks until part 5b.
 */
public final class CapitalWalls
{
    /** Cell size in blocks (05's {@code wallCell}, design 7.2). */
    public static final int CELL = 5;
    /** Smallest and largest grid side in cells. */
    public static final int MIN_SIDE = 8;
    public static final int MAX_SIDE = 40;
    /** Loop cells of 05's worked-example outpost (outposts design 7.5): the fee scale's reference. */
    public static final double REFERENCE_LOOP = 36;

    /** Config {@code overhaul.tiers.capitalWalls}, set each tick by the server; true in pure tests. */
    public static volatile boolean enabled = true;
    /**
     * New plans still allowed this tick: the server sets 1 each tick (a plan takes a few milliseconds on the server thread,
     * R-V44), so capitals that first qualify in the same tick are planned on later days; -1 (pure tests) = no limit.
     */
    public static volatile int planBudget = -1;

    private CapitalWalls()
    {
    }

    /** The tier's highest wall level for {@code s} now, 0 when no wall is raised there (see the class comment). */
    public static int maxLevel(final WorldState state, final Content content, final Settlement s, final SiteTiers.Tier tier)
    {
        if (!enabled || !SiteTiers.settings.enabled() || s == null || tier == null || tier == SiteTiers.Tier.OUTPOST || s.state == SettlementState.RUIN || s.playerOwned
            || Outposts.isOutpost(s) || state.outposts.containsKey(s.id) || s.tier == null || s.tier.ordinal() < SettlementTier.TOWN.ordinal())
        {
            return 0;
        }
        final Nation n = s.nation == null ? null : state.nation(s.nation);
        if (n == null || !n.isAi() || n.ended())
        {
            return 0;
        }
        final SettlementTierDef d = SiteTiers.def(content, tier);
        if (d != null && d.walls)
        {
            return d.wallMaxLevel;
        }
        // Provincial Decrees (design 7.1): Public Works unlocks a palisade (level 1) for minor settlements.
        return tier == SiteTiers.Tier.MINOR && com.aexm.colonynations.overhaul.decree.Decrees.effect(state, s,
            com.aexm.colonynations.overhaul.decree.Decrees.WALLS_MINOR) > 0 ? 1 : 0;
    }

    /** True when {@code s} raises walls now. */
    public static boolean applies(final WorldState state, final Content content, final Settlement s, final SiteTiers.Tier tier)
    {
        return maxLevel(state, content, s, tier) > 0;
    }

    /**
     * 05's planner on flat ground around the town's nominal square (side 2 x radius, at least {@link #MIN_SIDE} - 4 and at
     * most {@link #MAX_SIDE} - 4 cells), gate towards {@code gateX}, {@code gateZ} (block coordinates; null for none).
     */
    public static WallPlan plan(final Settlement s, final OutpostRulesDef rules, final Integer gateX, final Integer gateZ)
    {
        final int inner = Math.max(MIN_SIDE - 4, Math.min(MAX_SIDE - 4, 2 * (int) Math.ceil(Math.max(1, s.radius) / (double) CELL)));
        final int n = inner + 4;
        final WallTerrain t = new WallTerrain(n).fill(Math.max(0, s.y));
        t.building(2, 2, n - 3, n - 3);
        final int originX = s.x - n * CELL / 2;
        final int originZ = s.z - n * CELL / 2;
        final List<double[]> targets = new ArrayList<>();
        if (gateX != null && gateZ != null && (gateX != s.x || gateZ != s.z))
        {
            targets.add(new double[] {(gateX - originX) / (double) CELL, (gateZ - originZ) / (double) CELL});
        }
        final WallPlan p = new WallPlanner(t).run().plan(originX, originZ, CELL, targets, rules.towerSpacing);
        p.gateTarget = targets.isEmpty() ? "none" : "capital";
        return p;
    }

    /** 05's fee for {@code level} scaled by the loop's length against 05's worked-example outpost (at least 1 x). */
    public static double fee(final OutpostRulesDef rules, final WallPlan p, final int level)
    {
        final double scale = p == null ? 1 : Math.max(1, p.loop.size() / REFERENCE_LOOP);
        return MathUtil.round2(rules.wallFee(level) * scale);
    }

    /**
     * The style to build with: the pinned one while known, else the faction's (05's {@code WallDay.style}); pins it
     * while a level is being raised or a piece stands, clears it otherwise (05's D-O105).
     */
    public static WallStyleDef pin(final Content content, final Nation n, final CapitalWallRecord r)
    {
        final boolean standing = r.wall != null && r.wall.loop.stream().anyMatch(c -> c.built > 0);
        final boolean known = r.style != null && content.wallStyles.containsKey(r.style);
        if (!standing && r.target <= 0)
        {
            r.style = null;
        }
        else if (!known)
        {
            final WallStyleDef d = WallDay.style(content, n);
            r.style = d == null ? null : d.id;
        }
        final WallStyleDef pinned = r.style == null ? null : content.wallStyles.get(r.style);
        return pinned != null ? pinned : WallDay.style(content, n);
    }

    /** 05's AI rule (D-O54) up to {@code max}; true when a level was started (fee paid). */
    public static boolean decide(final WorldState state, final Content content, final Nation n, final CapitalWallRecord r, final int max,
                                 final long day)
    {
        if (n == null || !n.isAi() || r.wall == null || !r.wall.ok())
        {
            return false;
        }
        final OutpostRulesDef rules = content.outpostRules();
        final int level = WallBuild.level(r.wall);
        final int next = level + 1;
        if (r.target > level || next > max || !WallBuild.canRaise(r.wall, next))
        {
            return false;
        }
        final double fee = fee(rules, r.wall, next);
        if (Treasury.funds(state, n, day) + 1e-9 < fee * rules.wallAi.reserve(next))
        {
            return false;
        }
        final double paid = fee <= 0 ? 0 : Treasury.spend(state, n, fee, day, Category.CONSTRUCTION);
        if (paid + 1e-9 < fee)
        {
            return false;
        }
        r.target = next;
        return true;
    }

    /** Today's pieces towards {@code r.target}: up to {@code perDay}, from the town's stock. Returns how many. */
    public static int build(final Content content, final Nation n, final Settlement s, final CapitalWallRecord r, final int perDay)
    {
        if (s.playerOwned || r.wall == null || r.target <= WallBuild.level(r.wall) || perDay <= 0)
        {
            return 0;
        }
        final OutpostRulesDef rules = content.outpostRules();
        final WallStyleDef style = pin(content, n, r);
        int built = 0;
        while (built < perDay)
        {
            // 05's simulateDay builds at most its own pieces a day (2): repeat until the tier's number or nothing more.
            final int b = WallBuild.simulateDay(r.wall, r.target, rules, style, List.of(s.stock));
            built += b;
            if (b < Math.max(1, rules.wallPiecesPerDay) || r.target <= WallBuild.level(r.wall))
            {
                break;
            }
        }
        if (built > 0)
        {
            s.stock.replaceAll((k, v) -> MathUtil.round2(v));
        }
        return built;
    }

    /** Sets {@code r.level} and {@code r.defense} from 05's rating (design 7.8) and returns the rating. */
    public static double rate(final Content content, final Settlement s, final CapitalWallRecord r)
    {
        r.level = WallBuild.level(r.wall);
        if (r.wall == null || r.level <= 0 && WallBuild.towersBuilt(r.wall) <= 0)
        {
            r.defense = 0;
            return 0;
        }
        r.defense = MathUtil.round2(WallBuild.rating(content.outpostRules(), r.level, WallBuild.towersBuilt(r.wall), WallDay.guards(s),
            s.morale, 1));
        return r.defense;
    }

    /**
     * One simulated day for {@code s} with site tier {@code tier} (read once per catch-up by the caller): plan when walls
     * first apply, decide, build, rate. Returns the rating to add to {@code Settlement.defense}; 0 for a settlement with no
     * wall record that does not raise walls.
     */
    public static double day(final WorldState state, final Content content, final Nation n, final Settlement s, final SiteTiers.Tier tier,
                             final long day, final long overhaulDay)
    {
        CapitalWallRecord r = state.overhaul.walls.get(s.id);
        final int max = maxLevel(state, content, s, tier);
        if (max <= 0)
        {
            return r == null ? 0 : rate(content, s, r);
        }
        if (r == null)
        {
            final int budget = planBudget;
            if (budget == 0)
            {
                return 0;
            }
            if (budget > 0)
            {
                planBudget = budget - 1;
            }
            r = new CapitalWallRecord();
            final Settlement cap = n == null ? null : state.settlement(n.capital);
            final boolean gate = cap != null && cap != s && s.dimension != null && s.dimension.equals(cap.dimension);
            r.wall = plan(s, content.outpostRules(), gate ? cap.x : null, gate ? cap.z : null);
            r.radius = s.radius;
            r.planned = overhaulDay;
            state.overhaul.walls.put(s.id, r);
        }
        pin(content, n, r);
        decide(state, content, n, r, max, day);
        final SettlementTierDef d = SiteTiers.def(content, tier);
        build(content, n, s, r, d == null ? 0 : d.wallPiecesPerDay);
        return rate(content, s, r);
    }

    /**
     * Pieces of the plan that level {@code level} raises (built higher for it than for the level below) and how many of
     * them stand at it: {total, built}. Level 3 raises the towers only.
     */
    public static int[] pieces(final WallPlan p, final int level)
    {
        if (p == null || !p.ok() || level <= 0)
        {
            return new int[] {0, 0};
        }
        int total = 0;
        int built = 0;
        for (int i = 0; i < p.loop.size(); i++)
        {
            final int need = WallBuild.need(p, i, level);
            if (need > WallBuild.need(p, i, level - 1))
            {
                total++;
                if (p.loop.get(i).built >= need)
                {
                    built++;
                }
            }
        }
        return new int[] {total, built};
    }

    /** The style the wall is shown in: the pinned one while known, else the faction's (read only). */
    public static WallStyleDef style(final Content content, final Nation n, final CapitalWallRecord r)
    {
        final WallStyleDef pinned = r == null || r.style == null ? null : content.wallStyles.get(r.style);
        return pinned != null ? pinned : WallDay.style(content, n);
    }

    /** The rating last recorded for {@code s} ({@code CapitalWallRecord.defense}), 0 without a wall. */
    public static double recorded(final WorldState state, final Settlement s)
    {
        final CapitalWallRecord r = s == null || state.overhaul == null ? null : state.overhaul.walls.get(s.id);
        return r == null ? 0 : r.defense;
    }
}
