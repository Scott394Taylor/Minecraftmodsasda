package com.aexm.colonynations.overhaul.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GrievanceRuleDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.war.Wars;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Grievances (spec 10 section 6.3; docs/overhaul/design.md 8.4 and 8.8): the score G(A &lt;- B) the victim A holds against
 * the transgressor B. A transgression adds its rule's value (data {@code grievance_rules/}; a treaty broken within
 * {@code earlyBreakDays} of its signing x 1.5). Each overhaul day G x (1 - 0.02), half-life 34 days, or x (1 - 0.005) while
 * a continuing transgression lasts (an occupied capital, a forced conversion). Third parties: C's relation with B gets
 * -0.2 x G(A &lt;- B) x w, w = 1 when C is Friendly with A or allied to it, 0 when Hostile or at war with it, else 0.5; at most
 * -30 in all on one relation (relations are one record per pair, so what B and C each see of the other adds up there).
 * At G &gt;= 60 the victim holds 01's casus belli {@code grievances} (justification 0.9) against the transgressor, and its
 * declaration costs it no Reliability. Deals: V_griev = 0.3 x G(AI &lt;- proposer). Pure.
 * <p>Worked example (design 8.4, {@code DiplomacyTest}): B denounces A (20) and 5 days later breaks their 8-day-old
 * non-aggression pact (30 x 1.5): G = 20 x 0.98^5 + 45 = 63.08; C, Friendly with A, holds -12.6 toward B; after 20 quiet
 * days G = 42.15.
 */
public final class Grievances
{
    public static final double DECAY = 0.02;
    public static final double SLOW_DECAY = 0.005;
    public static final double THIRD_SHARE = 0.2;
    public static final double THIRD_CAP = 30;
    public static final double CASUS_BELLI_AT = 60;
    public static final double V_GRIEV = 0.3;
    /** A score below this with no continuing transgression is forgotten. */
    public static final double FLOOR = 0.5;
    /** No score grows past this (game number: repeated transgressions do not pile up without end). */
    public static final double MAX = 200;
    /** Days a third-party modifier lasts without the daily run renewing it (it fades when the module stops). */
    public static final int MODIFIER_DAYS = 5;

    public static final String DENOUNCE = "denounce";
    public static final String WAR = "war";
    public static final String SURPRISE_WAR = "surprise_war";
    public static final String BROKEN_PROMISE = "broken_promise";
    public static final String REFUSED_PROMISE = "refused_promise";
    public static final String TREATY_BREAK = "treaty_break";
    public static final String CLAIMED_REGION = "claimed_region";
    public static final String CAPITAL_OCCUPIED = "capital_occupied";
    public static final String LOOT = "loot";
    public static final String RAZE = "raze";
    public static final String FORCED_CONVERSION = "forced_conversion";
    /** Phase 6 part 4 (design 10.3): a target that lost a Coalition Crisis, held by each winner. */
    public static final String CRISIS_LOST = "crisis_lost";
    /** Phase 7 part 2 (design 12.1): sacked a town and left it. */
    public static final String SACK = "sack";
    /** The eleven rules of design 8.4, Phase 6's crisis_lost and Phase 7's sack (the validator and the tests check the data has exactly these). */
    public static final List<String> RULES = List.of(DENOUNCE, WAR, SURPRISE_WAR, BROKEN_PROMISE, REFUSED_PROMISE, TREATY_BREAK,
        CLAIMED_REGION, CAPITAL_OCCUPIED, LOOT, RAZE, FORCED_CONVERSION, CRISIS_LOST, SACK);

    /** 01's casus belli a victim holds at G &gt;= 60 (data {@code casus_belli/grievances.json}). */
    public static final String CASUS_BELLI = "grievances";
    public static final String MODIFIER = "colonynations.overhaul.modifier.grievances_seen";
    /** Treaties that make C an ally of A for the third-party weight (01's binding treaties). */
    static final Set<String> ALLIED = Set.of("alliance", "defensive_pact", "vassal_treaty");

    private Grievances()
    {
    }

    public static String key(final String holder, final String target)
    {
        return holder + "<" + target;
    }

    /** G(holder &lt;- target) now, 0 without a score. */
    public static double value(final WorldState state, final String holder, final String target)
    {
        if (holder == null || target == null)
        {
            return 0;
        }
        final GrievanceScore g = state.overhaul.diplomacy.grievances.get(key(holder, target));
        return g == null ? 0 : g.value;
    }

    /**
     * The transgression {@code rule} by {@code target} against {@code holder}: adds the rule's value ({@code early}: x its
     * early multiplier) to G(holder &lt;- target). Returns the amount added (0 for an unknown rule, the same faction, or a
     * faction that is not there).
     */
    public static double add(final WorldState state, final Content content, final String holder, final String target, final String rule,
                             final boolean early, final long day)
    {
        final GrievanceRuleDef def = content.grievanceRules.get(rule);
        if (def == null || holder == null || target == null || holder.equals(target) || state.nation(holder) == null
            || state.nation(target) == null)
        {
            return 0;
        }
        return addAmount(state, holder, target, rule, def.value * (early ? def.early : 1), day);
    }

    static double addAmount(final WorldState state, final String holder, final String target, final String rule, final double amount,
                            final long day)
    {
        if (!(amount > 0))
        {
            return 0;
        }
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        final GrievanceScore g = rec.grievances.computeIfAbsent(key(holder, target), k -> new GrievanceScore(holder, target));
        final double before = g.value;
        g.value = round(Math.min(MAX, g.value + amount));
        g.lastRule = rule;
        g.lastDay = day;
        final double added = round(g.value - before);
        rec.added.add(new DiplomacyRecord.Added(holder, target, rule, added, g.value));
        return added;
    }

    /**
     * One overhaul day of decay: x (1 - 0.005) for a score whose pair has a continuing transgression in {@code continuing}
     * (keys of {@link #key}), else x (1 - 0.02); a forgotten score (below {@link #FLOOR}, nothing continuing) is removed.
     */
    public static void decay(final DiplomacyRecord rec, final Set<String> continuing)
    {
        rec.grievances.entrySet().removeIf(e -> {
            final GrievanceScore g = e.getValue();
            final boolean slow = continuing.contains(e.getKey());
            g.value = round(g.value * (1 - (slow ? SLOW_DECAY : DECAY)));
            return g.value < FLOOR && !slow && g.continuing.isEmpty();
        });
    }

    /**
     * The third-party weight w of C's view of a grievance A holds: 1 when C is Friendly (or better) with A or bound to it by
     * an alliance, defensive pact or vassal treaty; 0 when C has never met A, is Hostile toward it or at war with it; else 0.5.
     */
    public static double weight(final WorldState state, final Content content, final String c, final String a, final long day)
    {
        final Relation r = state.relation(c, a);
        if (r == null || Wars.atWar(state, c, a))
        {
            return 0;
        }
        final Standing s = Relations.standing(r, day);
        if (s.atLeast(Standing.FRIENDLY))
        {
            return 1;
        }
        for (final String t : ALLIED)
        {
            if (Treaties.covers(state, content, c, a, t, day))
            {
                return 1;
            }
        }
        return s == Standing.HOSTILE ? 0 : 0.5;
    }

    /** The third-party opinion term on each existing relation (by {@code Relation.key}), negative, at least -30. */
    public static Map<String, Double> thirdParty(final WorldState state, final Content content, final long day)
    {
        final Map<String, Double> out = new LinkedHashMap<>();
        for (final GrievanceScore g : state.overhaul.diplomacy.grievances.values())
        {
            if (g.value < FLOOR || alive(state, g.holder) == null || alive(state, g.target) == null)
            {
                continue;
            }
            for (final Relation r : state.relations.values())
            {
                if (!r.a.equals(g.target) && !r.b.equals(g.target))
                {
                    continue;
                }
                final String c = r.other(g.target);
                if (c.equals(g.holder) || alive(state, c) == null)
                {
                    continue;
                }
                final double w = weight(state, content, c, g.holder, day);
                if (w > 0)
                {
                    out.merge(r.key(), -THIRD_SHARE * g.value * w, Double::sum);
                }
            }
        }
        out.replaceAll((k, v) -> round(Math.max(-THIRD_CAP, v)));
        return out;
    }

    /** Sets the day's third-party modifiers ({@link #MODIFIER}, FIXED for {@link #MODIFIER_DAYS}); removes yesterday's. */
    public static void applyThirdParty(final WorldState state, final Map<String, Double> terms, final long day)
    {
        for (final Relation r : state.relations.values())
        {
            r.modifiers.removeIf(m -> MODIFIER.equals(m.reason));
            final Double v = terms.get(r.key());
            if (v != null && v < 0)
            {
                Relations.addModifier(r, new OpinionModifier(MODIFIER, v, day, day + MODIFIER_DAYS, OpinionModifier.Mode.FIXED));
            }
        }
    }

    /** Takes every third-party modifier away (grievances switched off). */
    public static void clearThirdParty(final WorldState state)
    {
        for (final Relation r : state.relations.values())
        {
            r.modifiers.removeIf(m -> MODIFIER.equals(m.reason));
        }
    }

    /**
     * 01's casus belli claims {@code grievances}: held by each victim whose G is at least 60 against a standing faction
     * (renewed each run), taken away from every pair below it.
     */
    public static void claims(final WorldState state, final Content content, final long day)
    {
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        state.grievances.removeIf(c -> CASUS_BELLI.equals(c.casusBelli) && !holds(state, rec, c.holder, c.target));
        if (!content.casusBelli.containsKey(CASUS_BELLI))
        {
            return;
        }
        for (final GrievanceScore g : rec.grievances.values())
        {
            if (holds(state, rec, g.holder, g.target))
            {
                Wars.addGrievance(state, content, g.holder, g.target, CASUS_BELLI, day);
            }
        }
    }

    /** Takes away every {@code grievances} claim (grievances switched off). */
    public static void clearClaims(final WorldState state)
    {
        state.grievances.removeIf(c -> CASUS_BELLI.equals(c.casusBelli));
    }

    private static boolean holds(final WorldState state, final DiplomacyRecord rec, final String holder, final String target)
    {
        final GrievanceScore g = rec.grievances.get(key(holder, target));
        return g != null && g.value >= CASUS_BELLI_AT && alive(state, holder) != null && alive(state, target) != null;
    }

    /** A {@code grievances} claim {@code holder} has against {@code target} today (a test and command helper). */
    public static boolean claimHeld(final WorldState state, final String holder, final String target, final long day)
    {
        for (final Grievance c : Wars.grievances(state, holder, target, day))
        {
            if (CASUS_BELLI.equals(c.casusBelli))
            {
                return true;
            }
        }
        return false;
    }

    /** V_griev = 0.3 x G(evaluator &lt;- other), taken from the evaluator's value of a deal with {@code other}. */
    public static double valueTerm(final WorldState state, final String evaluator, final String other)
    {
        return V_GRIEV * value(state, evaluator, other);
    }

    static Nation alive(final WorldState state, final String id)
    {
        final Nation n = id == null ? null : state.nation(id);
        return n == null || n.ended() ? null : n;
    }

    static double round(final double v)
    {
        return Math.round(v * 10000) / 10000.0;
    }
}
