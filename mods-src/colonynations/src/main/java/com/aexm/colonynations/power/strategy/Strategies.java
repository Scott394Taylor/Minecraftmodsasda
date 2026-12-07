package com.aexm.colonynations.power.strategy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.StrategyWeightsDef;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.data.TraitModifierDef;
import com.aexm.colonynations.nation.Nation;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The math of strategy choice (spec 04 section 3; docs/power/design.md section 12). Pure:
 *
 * <pre>
 * score(k) = W(government, k) x M(traits, k) x fit(k, situation)
 * </pre>
 *
 * W is the government's weight ({@code strategy_weights/}, Historical Basis section 16), M the product of its government
 * traits' multipliers times the product of its leader traits' multipliers kept within bounds ({@code trait_modifiers/}),
 * and fit how well the strategy suits the situation, 0..1, from the day's threat terms (section 12.2).
 */
public final class Strategies
{
    private Strategies()
    {
    }

    /** What the observer knows about one pair today (all 0..1 unless said). */
    public record Situation(
        /* the threat score and whether it is significant or severe */
        double threat, boolean threatPair,
        /* the threat terms: power ratio P / (P + own), proximity, hostile intent */
        double power, double proximity, double intent,
        /* own Balance of Power (exact) and the target's as estimated, 0..100 */
        double ownBop, double perceivedBop,
        /* the target is at war with a third faction (1) or its trend falls (0.5), else 0 */
        double distraction,
        /* the observer has an ally or defensive-pact partner, or a contact that also feels this threat */
        boolean partners,
        /* another faction, closer to the target, also feels it as a significant threat */
        boolean othersExposed,
        /* how far the target runs ahead of every other faction the observer knows, 0..1 (D-P40; {@link #runaway}) */
        double runaway)
    {
        /** A situation without a runaway leader (Phase 3a's terms). */
        public Situation(final double threat, final boolean threatPair, final double power, final double proximity, final double intent,
                         final double ownBop, final double perceivedBop, final double distraction, final boolean partners,
                         final boolean othersExposed)
        {
            this(threat, threatPair, power, proximity, intent, ownBop, perceivedBop, distraction, partners, othersExposed, 0);
        }
    }

    /** "Very weak" (Walt: very weak states bandwagon): 0 below weakFrom, 1 from weakFull, linear between. */
    public static double weakness(final ThreatDef.StrategySettings s, final double power)
    {
        return clamp01((power - s.weakFrom) / (s.weakFull - s.weakFrom));
    }

    /** How far the observer outweighs the target: 0 below hegemonyFrom x, 1 from hegemonyFull x. */
    public static double superiority(final ThreatDef.StrategySettings s, final double ownBop, final double perceivedBop)
    {
        if (ownBop <= 0)
        {
            return 0;
        }
        if (perceivedBop <= 0)
        {
            return 1;
        }
        return clamp01((ownBop / perceivedBop - s.hegemonyFrom) / (s.hegemonyFull - s.hegemonyFrom));
    }

    /**
     * Runaway leader (D-P40; spec 04 section 4 "A runaway leader (BoP far above others)"): how far the target, at
     * {@code perceivedBop}, runs ahead of {@code rival}, the strongest other faction the observer knows (itself included):
     * 0 below runawayFrom x, 1 from runawayFull x. 0 when the rule is off (runawayFrom 0).
     */
    public static double runaway(final ThreatDef.StrategySettings s, final double perceivedBop, final double rival)
    {
        if (s.runawayFrom <= 0 || perceivedBop <= 0)
        {
            return 0;
        }
        if (rival <= 0)
        {
            return 1;
        }
        return clamp01((perceivedBop / rival - s.runawayFrom) / (s.runawayFull - s.runawayFrom));
    }

    /** Own BoP low: 1 at 0, 0 from lowBop. */
    public static double lowBop(final ThreatDef.StrategySettings s, final double ownBop)
    {
        return s.lowBop <= 0 ? 0 : clamp01(1 - ownBop / s.lowBop);
    }

    /** Room to attack: 1 while the observer is at least as strong (power ratio 0.5 or less), 0 when the target overwhelms it. */
    public static double advantage(final double power)
    {
        return clamp01(2 * (1 - power));
    }

    /** Each strategy's fit, 0..1 (design 12.2). */
    public static EnumMap<Strategy, Double> fits(final ThreatDef.StrategySettings s, final Situation x)
    {
        final double t = x.threat();
        final double w = weakness(s, x.power());
        final double p = x.proximity();
        final EnumMap<Strategy, Double> f = new EnumMap<>(Strategy.class);
        // D-P40: a runaway leader is balanced against by its runaway factor (the larger of it and the threat toward a threat)
        final double pull = x.threatPair() ? Math.max(t, x.runaway()) : x.runaway();
        f.put(Strategy.BALANCE, pull * (1 - w) * ((1 - s.partnerShare) + s.partnerShare * (x.partners() ? 1 : 0)));
        f.put(Strategy.BANDWAGON, t * Math.max(w, 0.5 * lowBop(s, x.ownBop())) * (0.5 + 0.5 * p));
        f.put(Strategy.BUCK_PASS, x.othersExposed() ? t * (1 - p) : 0.0);
        f.put(Strategy.OPPORTUNIST, p * clamp01(x.distraction()) * advantage(x.power()));
        f.put(Strategy.HEGEMONIC, p * superiority(s, x.ownBop(), x.perceivedBop()));
        f.put(Strategy.SECLUSION, t * (1 - p));
        f.put(Strategy.ACCOMMODATE, x.power() * (1 - x.intent()));
        for (final Map.Entry<Strategy, Double> e : f.entrySet())
        {
            e.setValue(clamp01(e.getValue()));
        }
        return f;
    }

    /** The government's weight W (1 when the government has no file or leaves the strategy out). */
    public static double weight(final Content content, final Nation n, final Strategy k)
    {
        final StrategyWeightsDef d = n == null || n.government == null ? null : content.strategyWeights.get(n.government);
        return d == null ? 1.0 : d.weight(k.id());
    }

    /**
     * M: government traits' multipliers times leader traits' multipliers (their product kept within leaderMin..leaderMax),
     * times the goals' multipliers (Phase 3b; a secondary goal counts half: 1 + (m - 1) x 0.5).
     */
    public static double multiplier(final Content content, final ThreatDef.StrategySettings s, final Nation n, final Strategy k)
    {
        if (n == null || n.gov == null)
        {
            return 1.0;
        }
        double gov = goalMultiplier(s, n.goal, 1.0, k) * goalMultiplier(s, n.goal2, com.aexm.colonynations.faction.Goals.SECONDARY, k);
        for (final String t : n.gov.traits)
        {
            gov *= traitMultiplier(content, t, "government", k);
        }
        double leader = 1.0;
        for (final String t : n.gov.leaderTraits)
        {
            leader *= traitMultiplier(content, t, "leader", k);
        }
        return gov * Math.max(s.leaderMin, Math.min(s.leaderMax, leader));
    }

    /** A goal's multiplier for {@code k} (spec 04 section 3 "typical drivers": Raiding goal, Hegemony goal), weighted. */
    static double goalMultiplier(final ThreatDef.StrategySettings s, final String goal, final double weight, final Strategy k)
    {
        final Map<String, Double> m = goal == null || s.goals == null ? null : s.goals.get(goal);
        final Double v = m == null ? null : m.get(k.id());
        return v == null || v <= 0 ? 1.0 : 1 + (v - 1) * weight;
    }

    private static double traitMultiplier(final Content content, final String trait, final String kind, final Strategy k)
    {
        final TraitModifierDef d = content.traitModifiers.get(trait);
        return d == null || !kind.equals(d.kind) ? 1.0 : d.strategy(k.id());
    }

    /** score(k) = W x M x fit for every candidate (others are left out). */
    public static EnumMap<Strategy, Double> scores(final Content content, final ThreatDef.StrategySettings s, final Nation n,
                                                   final Map<Strategy, Double> fits, final Set<Strategy> candidates)
    {
        final EnumMap<Strategy, Double> out = new EnumMap<>(Strategy.class);
        for (final Strategy k : candidates)
        {
            out.put(k, weight(content, n, k) * multiplier(content, s, n, k) * fits.getOrDefault(k, 0.0));
        }
        return out;
    }

    /** The candidates of a pair: every strategy toward a threat, only Opportunist and Hegemonic toward an opportunity. */
    public static EnumSet<Strategy> candidates(final boolean threatPair)
    {
        return threatPair ? EnumSet.allOf(Strategy.class) : EnumSet.of(Strategy.OPPORTUNIST, Strategy.HEGEMONIC);
    }

    /**
     * The candidates of a pair: every strategy toward a threat; toward a faction that is no threat, Opportunist and
     * Hegemonic when it is an opportunity and Balance when it is a runaway leader (D-P40).
     */
    public static EnumSet<Strategy> candidates(final boolean threatPair, final boolean opportunity, final boolean runaway)
    {
        if (threatPair)
        {
            return EnumSet.allOf(Strategy.class);
        }
        final EnumSet<Strategy> out = opportunity ? EnumSet.of(Strategy.OPPORTUNIST, Strategy.HEGEMONIC) : EnumSet.noneOf(Strategy.class);
        if (runaway)
        {
            out.add(Strategy.BALANCE);
        }
        return out;
    }

    /** The highest score (ties: the earlier strategy in {@link Strategy} order); null when there is no candidate. */
    public static Strategy best(final Map<Strategy, Double> scores)
    {
        Strategy best = null;
        double top = Double.NEGATIVE_INFINITY;
        for (final Strategy k : Strategy.values())
        {
            final Double v = scores.get(k);
            if (v != null && v > top)
            {
                best = k;
                top = v;
            }
        }
        return best;
    }

    /**
     * Hysteresis (spec 04 3.1; design 12.4): keep {@code current} unless it is no longer a candidate, the threat moved by
     * sharpChange or more since the choice, or the hold has passed and the best scores at least switchMargin times
     * {@code current}. Returns the strategy to follow (null: none).
     */
    public static Strategy keepOrSwitch(final ThreatDef.StrategySettings s, final Strategy current, final long sinceDay,
                                        final double threatAtChoice, final Map<Strategy, Double> scores, final double threat, final long day)
    {
        final Strategy best = best(scores);
        if (current == null || best == null || best == current || !scores.containsKey(current))
        {
            return best;
        }
        if (Math.abs(threat - threatAtChoice) >= s.sharpChange)
        {
            return best;
        }
        final boolean held = day - sinceDay < s.holdDays;
        if (!held && scores.get(best) >= s.switchMargin * scores.get(current))
        {
            return best;
        }
        return current;
    }

    static double clamp01(final double v)
    {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }
}
