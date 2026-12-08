package com.aexm.colonynations.faction;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GoalDef;
import com.aexm.colonynations.data.GoalInteractionDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Function;

/**
 * Faction goals (spec 02 sections 3 and 4; docs/factions/design.md section 13). Pure logic, unit-tested.
 * <pre>
 *   score(goal) = G(government) x C(climate) x product of T(terrain) x K(culture) x product of L(leader trait)
 *                 x product of P(personality) x product of R(government trait) x J(seed, goal)
 *   J = 0.95 + 0.10 x u,  u in [0, 1) from SplittableRandom(seed xor goal-id hash)
 * </pre>
 * The highest score is the primary goal, the next the secondary. Goals are chosen again when the leader, the
 * government or the capital changes, and reviewed every {@code reviewDays} days, when a new primary must beat the
 * current one by {@code hysteresis} (15 %) so goals do not flip-flop. Only AI factions have goals: a player runs their
 * own faction.
 */
public final class Goals
{
    /**
     * Actions a goal weighs (spec 02 section 4.1). The spec's "build core building" and "fortify" are the build
     * planner's needs ({@link #NEEDS}: prestige and production, defense), so a goal sets them in its needs table.
     * send_missionaries and demand_tribute are hooks: no AI reads them until religions (spec 07) and vassals (spec 04).
     */
    public static final List<String> ACTIONS = List.of("found_settlement", "propose_trade", "send_missionaries", "raid", "demand_tribute",
        "build_road");
    public static final List<String> NEEDS = List.of("food", "housing", "defense", "production", "prestige");
    /** Terrain ids of a capital region (spec 02 section 3.1), measured by the terrain probe (design section 13.2). */
    public static final List<String> TERRAIN = List.of("coastal", "riverine", "island", "mountain", "plains", "forest", "desert", "inland");
    /** How much a secondary goal counts compared with the primary. */
    public static final double SECONDARY = 0.5;
    /** Opinion modifier (a translation key) that carries the goal drift on a relation. */
    public static final String MODIFIER = "colonynations.modifier.goals";
    /** Reasons for a new choice of goals. */
    public static final String FOUNDED = "founded";
    public static final String REVIEW = "review";
    public static final String LEADER = "leader";
    public static final String GOVERNMENT = "government";
    public static final String CAPITAL = "capital";

    /**
     * Emerald Economy Phase 4b part 3 (economy design 5.3): an extra multiplier on a goal's score for a faction (Mineral
     * Wealth with emerald country nearby), 1 until module 06 sets it. A hook, so module 02 does not depend on 06.
     */
    public static volatile java.util.function.ToDoubleBiFunction<Nation, String> goalHook = (n, goal) -> 1.0;
    /** Emerald Economy Phase 4b part 3: an extra multiplier on an action's weight (an emerald-poor faction trades and raids more). */
    public static volatile java.util.function.ToDoubleBiFunction<Nation, String> actionHook = (n, action) -> 1.0;

    private Goals()
    {
    }

    /** Puts both hooks back to 1 (server stop, tests). */
    public static void resetHooks()
    {
        goalHook = (n, goal) -> 1.0;
        actionHook = (n, action) -> 1.0;
    }

    public record Settings(int reviewDays, double hysteresis, double opinionCap, double opinionFade)
    {
        public static Settings defaults()
        {
            return new Settings(30, 0.15, 25, 0.5);
        }
    }

    /** One multiplier of a score: what it is ({@code kind}: government, climate, terrain, culture, ...), which id, value. */
    public record Factor(String kind, String id, double value)
    {
    }

    public record Score(String goal, double score, List<Factor> factors)
    {
    }

    public record Change(String faction, String oldPrimary, String oldSecondary, String primary, String secondary, String reason)
    {
    }

    public record Match(GoalInteractionDef def, double weight)
    {
    }

    // ------------------------------------------------------------------------------------------------ scoring

    /** The seed of a faction's goal rolls: its government's seed, or its id's hash for a faction without one. */
    public static long seed(final Nation n)
    {
        return n.gov != null && n.gov.seed != 0 ? n.gov.seed : n.id.hashCode();
    }

    /** J in the formula: 0.95 to 1.05, fixed for a seed and a goal, so factions with the same inputs still differ. */
    public static double jitter(final long seed, final String goal)
    {
        return 0.95 + 0.10 * new SplittableRandom(seed ^ (goal.hashCode() * 0x9E3779B97F4A7C15L)).nextDouble();
    }

    /** Every goal's score for faction {@code n} with capital terrain {@code terrain}, best first (ties by id). */
    public static List<Score> scores(final Content content, final Nation n, final Collection<String> terrain)
    {
        final long seed = seed(n);
        final List<Score> out = new ArrayList<>();
        for (final GoalDef g : content.goals.values())
        {
            final List<Factor> f = new ArrayList<>();
            add(f, "government", n.government, g.governments);
            add(f, "climate", n.gov == null ? null : n.gov.climate, g.climates);
            if (terrain != null)
            {
                for (final String t : terrain)
                {
                    add(f, "terrain", t, g.terrain);
                }
            }
            add(f, "culture", n.culture, g.cultures);
            if (n.gov != null)
            {
                for (final String t : n.gov.leaderTraits)
                {
                    add(f, "leader_trait", t, g.leaderTraits);
                }
                for (final String t : n.gov.traits)
                {
                    add(f, "government_trait", t, g.govTraits);
                }
            }
            for (final String p : n.personalities)
            {
                add(f, "personality", p, g.personalities);
            }
            final double extra = goalHook.applyAsDouble(n, g.id);
            if (extra != 1.0)
            {
                f.add(new Factor("emerald_country", g.id, extra));
            }
            f.add(new Factor("seed", Long.toString(seed), jitter(seed, g.id)));
            double score = 1;
            for (final Factor x : f)
            {
                score *= x.value();
            }
            out.add(new Score(g.id, score, f));
        }
        out.sort((x, y) -> x.score() != y.score() ? Double.compare(y.score(), x.score()) : x.goal().compareTo(y.goal()));
        return out;
    }

    private static void add(final List<Factor> out, final String kind, final String id, final Map<String, Double> table)
    {
        if (id != null && table.containsKey(id))
        {
            out.add(new Factor(kind, id, table.get(id)));
        }
    }

    /** What the goals are chosen from: leader, government and capital. A change forces a new choice. */
    public static String basis(final Nation n)
    {
        return (n.leaderName == null ? "-" : n.leaderName) + "#" + n.leaderSeed + "|" + n.government + "|" + n.capital;
    }

    private static String why(final Nation n, final String basis)
    {
        if (n.goal == null || n.goalBasis == null)
        {
            return FOUNDED;
        }
        final String[] was = n.goalBasis.split("\\|", -1);
        final String[] now = basis.split("\\|", -1);
        if (was.length == 3 && now.length == 3)
        {
            if (!was[2].equals(now[2]))
            {
                return CAPITAL;
            }
            if (!was[1].equals(now[1]))
            {
                return GOVERNMENT;
            }
        }
        return LEADER;
    }

    /**
     * Chooses or reviews the goals of an AI faction. Returns the change, or null when the goals stay. Records the
     * scores, the day and the basis on the faction, and a history line when the goals change.
     */
    public static Change review(final Content content, final Nation n, final long day, final Collection<String> terrain, final Settings cfg)
    {
        if (!n.isAi() || n.ended() || content.goals.isEmpty())
        {
            return null;
        }
        final String basis = basis(n);
        final boolean known = n.goal != null && content.goals.containsKey(n.goal);
        final String reason;
        if (!known || !basis.equals(n.goalBasis))
        {
            reason = known ? why(n, basis) : FOUNDED;
        }
        else if (n.goalDay < 0 || day - n.goalDay >= cfg.reviewDays())
        {
            reason = REVIEW;
        }
        else
        {
            return null;
        }
        final List<Score> scores = scores(content, n, terrain);
        n.goalScores = new LinkedHashMap<>();
        for (final Score s : scores)
        {
            n.goalScores.put(s.goal(), MathUtil.round2(s.score()));
        }
        n.goalDay = day;
        n.goalBasis = basis;
        if (scores.isEmpty())
        {
            return null;
        }
        final boolean keep = REVIEW.equals(reason);
        final String primary = pick(scores, keep ? n.goal : null, null, cfg.hysteresis());
        final String secondary = scores.size() < 2 ? null : pick(scores, keep ? n.goal2 : null, primary, cfg.hysteresis());
        if (primary.equals(n.goal) && java.util.Objects.equals(secondary, n.goal2))
        {
            return null;
        }
        final Change c = new Change(n.id, n.goal, n.goal2, primary, secondary, reason);
        n.goal = primary;
        n.goal2 = secondary;
        n.goalReason = reason;
        Factions.record(n, day, FactionEvent.GOAL, primary, secondary);
        return c;
    }

    /**
     * The best goal other than {@code exclude}; with a {@code current} goal, the best must beat it by the hysteresis
     * margin to replace it.
     */
    static String pick(final List<Score> scores, final String current, final String exclude, final double hysteresis)
    {
        Score best = null;
        Score cur = null;
        for (final Score s : scores)
        {
            if (s.goal().equals(exclude))
            {
                continue;
            }
            if (best == null)
            {
                best = s;
            }
            if (s.goal().equals(current))
            {
                cur = s;
            }
        }
        if (best == null)
        {
            return null;
        }
        if (cur != null && best != cur && best.score() < cur.score() * (1 + hysteresis))
        {
            return cur.goal();
        }
        return best.goal();
    }

    // ------------------------------------------------------------------------------------------------ effects

    public static GoalDef primary(final Content content, final Nation n)
    {
        return n.goal == null ? null : content.goals.get(n.goal);
    }

    public static GoalDef secondary(final Content content, final Nation n)
    {
        return n.goal2 == null ? null : content.goals.get(n.goal2);
    }

    /** A secondary goal's multiplier counts half: 1 + (m - 1) x 0.5. */
    static double blend(final double m, final double weight)
    {
        return 1 + (m - 1) * weight;
    }

    private static double weight(final Content content, final Nation n, final Function<GoalDef, Map<String, Double>> table, final String key)
    {
        double w = 1.0;
        final GoalDef p = primary(content, n);
        final GoalDef s = secondary(content, n);
        if (p != null)
        {
            w *= table.apply(p).getOrDefault(key, 1.0);
        }
        if (s != null)
        {
            w *= blend(table.apply(s).getOrDefault(key, 1.0), SECONDARY);
        }
        return w;
    }

    /** How much more (more than 1) or less a faction does {@code action} because of its goals; 1 without goals. */
    public static double action(final Content content, final Nation n, final String action)
    {
        return n == null ? 1.0 : weight(content, n, g -> g.actions, action) * actionHook.applyAsDouble(n, action);
    }

    /** Multiplier on a treaty factor tag (trade, peace, security, ...) in the faction's proposal values. */
    public static double factor(final Content content, final Nation n, final String factor)
    {
        return n == null ? 1.0 : weight(content, n, g -> g.factors, factor);
    }

    /** Multipliers on the build planner's needs (food, housing, defense, production, prestige). */
    public static Map<String, Double> needWeights(final Content content, final Nation n)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final String need : NEEDS)
        {
            out.put(need, n == null ? 1.0 : weight(content, n, g -> g.needs, need));
        }
        return out;
    }

    /** The goal behind an action: the faction's goal with the largest multiplier for it, or null if none raises it. */
    public static String driver(final Content content, final Nation n, final String action)
    {
        String best = null;
        double bestW = 1.0;
        for (final GoalDef g : new GoalDef[] {primary(content, n), secondary(content, n)})
        {
            if (g != null && g.actions.getOrDefault(action, 1.0) > bestW)
            {
                best = g.id;
                bestW = g.actions.get(action);
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------------ interactions

    private static List<Map.Entry<String, Double>> held(final Nation n)
    {
        final List<Map.Entry<String, Double>> out = new ArrayList<>();
        if (n.goal != null)
        {
            out.add(Map.entry(n.goal, 1.0));
        }
        if (n.goal2 != null)
        {
            out.add(Map.entry(n.goal2, SECONDARY));
        }
        return out;
    }

    /**
     * Every interaction between the goals of {@code x} and {@code y}, both ways: goal pairs (in either order) and the
     * one-sided entries (weaker neighbour, anyone) of each side toward the other. Weight = product of the goals'
     * weights (primary 1, secondary 0.5).
     */
    public static List<Match> interactions(final WorldState state, final Content content, final Nation x, final Nation y)
    {
        final List<Match> out = new ArrayList<>();
        final List<Map.Entry<String, Double>> gx = held(x);
        final List<Map.Entry<String, Double>> gy = held(y);
        if (gx.isEmpty() && gy.isEmpty())
        {
            return out;
        }
        final int sx = FactionDirectory.strength(state, x);
        final int sy = FactionDirectory.strength(state, y);
        for (final GoalInteractionDef d : content.goalInteractions.values())
        {
            switch (d.target)
            {
                case "goal" -> {
                    for (final Map.Entry<String, Double> a : gx)
                    {
                        for (final Map.Entry<String, Double> b : gy)
                        {
                            if ((a.getKey().equals(d.a) && b.getKey().equals(d.b)) || (a.getKey().equals(d.b) && b.getKey().equals(d.a)))
                            {
                                out.add(new Match(d, a.getValue() * b.getValue()));
                            }
                        }
                    }
                }
                case "weaker" -> {
                    one(out, d, gx, sy <= d.weakerShare * sx && sx > 0);
                    one(out, d, gy, sx <= d.weakerShare * sy && sy > 0);
                }
                case "any" -> {
                    one(out, d, gx, true);
                    one(out, d, gy, true);
                }
                case "other_religion" -> {
                    // Religion Phase 5a (design 8.2): the two factions' state religions differ.
                    final boolean differ = com.aexm.colonynations.religion.FaithRelations.differ(state, x, y);
                    one(out, d, gx, differ);
                    one(out, d, gy, differ);
                }
                default -> {
                    // An unknown target never matches.
                }
            }
        }
        return out;
    }

    private static void one(final List<Match> out, final GoalInteractionDef d, final List<Map.Entry<String, Double>> goals, final boolean applies)
    {
        if (!applies)
        {
            return;
        }
        for (final Map.Entry<String, Double> g : goals)
        {
            if (g.getKey().equals(d.a))
            {
                out.add(new Match(d, g.getValue()));
            }
        }
    }

    /** Sum of opinionPerDay x weight over the matches. */
    public static double opinionPerDay(final List<Match> matches)
    {
        double d = 0;
        for (final Match m : matches)
        {
            d += m.def().opinionPerDay * m.weight();
        }
        return d;
    }

    /** V_goals: sum of treatyValue x weight, added to every treaty and joint project the two factions weigh. */
    public static double treatyValue(final WorldState state, final Content content, final Nation x, final Nation y)
    {
        if (x == null || y == null)
        {
            return 0;
        }
        double v = 0;
        for (final Match m : interactions(state, content, x, y))
        {
            v += m.def().treatyValue * m.weight();
        }
        return MathUtil.round2(v);
    }

    /**
     * One day of goal drift on a relation: the goals modifier moves by the day's drift, within +-{@code opinionCap};
     * without drift it fades toward 0 by {@code opinionFade} a day and is removed at 0. Returns the day's drift.
     */
    public static double drift(final WorldState state, final Content content, final Relation r, final long day, final Settings cfg)
    {
        final Nation x = state.nation(r.a);
        final Nation y = state.nation(r.b);
        if (x == null || y == null)
        {
            return 0;
        }
        final double d = x.ended() || y.ended() ? 0 : opinionPerDay(interactions(state, content, x, y));
        OpinionModifier m = null;
        for (final OpinionModifier o : r.modifiers)
        {
            if (MODIFIER.equals(o.reason))
            {
                m = o;
                break;
            }
        }
        if (m == null)
        {
            if (d == 0)
            {
                return 0;
            }
            m = new OpinionModifier(MODIFIER, 0, day, -1, OpinionModifier.Mode.FIXED);
            r.modifiers.add(m);
        }
        if (d != 0)
        {
            m.amount = MathUtil.round2(MathUtil.clamp(m.amount + d, -cfg.opinionCap(), cfg.opinionCap()));
        }
        else
        {
            m.amount = MathUtil.round2(Math.signum(m.amount) * Math.max(0, Math.abs(m.amount) - cfg.opinionFade()));
        }
        if (m.amount == 0 && d == 0)
        {
            r.modifiers.remove(m);
        }
        return MathUtil.round2(d);
    }

    /** The reach multiplier for a new settlement joining {@code n} (found_settlement weight, 0.5 to 1.5). */
    public static double reach(final Content content, final Nation n)
    {
        return MathUtil.clamp(action(content, n, "found_settlement"), 0.5, 1.5);
    }

    /** The capital's terrain, or an empty list if it is not known yet. */
    public static List<String> terrainOf(final WorldState state, final Nation n)
    {
        final Settlement cap = state.settlement(n.capital);
        return cap == null || cap.terrain == null ? List.of() : cap.terrain;
    }
}
