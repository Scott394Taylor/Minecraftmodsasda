package com.aexm.colonynations.power.strategy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a chosen strategy does and what it costs (spec 04 section 4 "Effects" and Rule 9; docs/power/design.md section
 * 13). Pure. The other systems call in: the war declaration value ({@link #warTerm}), treaty evaluation
 * ({@link #treatyValue}), the war system's strength ({@link #strengthFactor}), simulated towns' defence need
 * ({@link #needFactor}) and the territory drive ({@link #drive}). {@link #day} runs each dawn after the strategies:
 * armament and its upkeep, bandwagon Legitimacy and tribute, and the "Common enemy" opinion drift.
 */
public final class StrategyEffects
{
    /** Opinion modifier reason of the shared-threat drift (one per pair). */
    public static final String COMMON_ENEMY_REASON = "colonynations.modifier.common_enemy";
    /** Stance keys ({@code GovState.stance}). */
    public static final String ARMAMENT = "armament";
    public static final String LEGITIMACY = "legitimacy";
    public static final String STABILITY = "stability";

    /**
     * Set by the server from config {@code power.strategies} and {@code power.strategyEffects} each dawn; off, every
     * hook answers "no effect" (1 or 0). Pure tests leave it on.
     */
    public static volatile boolean enabled = true;

    private StrategyEffects()
    {
    }

    public record Tribute(String payer, String receiver, double amount)
    {
    }

    public record Upkeep(String faction, double armament, double due, double paid)
    {
    }

    /** What one dawn did. */
    public record Day(List<Tribute> tributes, List<Upkeep> upkeep, int drifting)
    {
    }

    // ------------------------------------------------------------------------------------------------ per faction

    /** Armament 0..1 from a faction's strategies: the largest threat it balances against or secludes from, weighted (13.4). */
    public static double armament(final ThreatDef.Effects e, final List<StrategyRecord> recs)
    {
        double a = 0;
        for (final StrategyRecord r : recs)
        {
            final Strategy k = r.strategy();
            if (k == Strategy.BALANCE)
            {
                a = Math.max(a, r.threat * (r.protector ? e.armament.protector : e.armament.balance));
            }
            else if (k == Strategy.SECLUSION)
            {
                a = Math.max(a, r.threat * e.armament.seclusion);
            }
        }
        return Strategies.clamp01(a);
    }

    /** The faction's armament today, as {@link #day} saved it (0 for a player's faction or when switched off). */
    public static double armament(final Nation n)
    {
        return !enabled || n == null || n.gov == null || n.gov.stance == null ? 0 : n.gov.stance.getOrDefault(ARMAMENT, 0.0);
    }

    /** The war system's strength factor: x (1 + strength x armament) (design 13.4, "arms up"). */
    public static double strengthFactor(final Content content, final Nation n)
    {
        final double a = armament(n);
        return a <= 0 ? 1.0 : 1 + content.threat().effects.armament.strength * a;
    }

    /** Simulated towns' defence need weight: x (1 + need x armament) (design 13.4, "guard targets"). */
    public static double needFactor(final Content content, final Nation n)
    {
        final double a = armament(n);
        return a <= 0 ? 1.0 : 1 + content.threat().effects.armament.need * a;
    }

    /**
     * The territory drive hook (13.6): 1 + offensive x the best Opportunist or Hegemonic score (at most 1) + seclusion
     * (when it secludes from anyone) + aligned (when it bandwagons with or accommodates anyone), kept within min..max.
     */
    public static double drive(final ThreatDef.Effects e, final List<StrategyRecord> recs)
    {
        double off = 0;
        boolean secluded = false;
        boolean aligned = false;
        for (final StrategyRecord r : recs)
        {
            final Strategy k = r.strategy();
            if (k == Strategy.OPPORTUNIST || k == Strategy.HEGEMONIC)
            {
                off = Math.max(off, Math.min(1, r.score));
            }
            secluded |= k == Strategy.SECLUSION;
            aligned |= k == Strategy.BANDWAGON || k == Strategy.ACCOMMODATE;
        }
        final double v = 1 + e.drive.offensive * off + (secluded ? e.drive.seclusion : 0) + (aligned ? e.drive.aligned : 0);
        return MathUtil.round2(Math.max(e.drive.min, Math.min(e.drive.max, v)));
    }

    /** Every faction's drive multiplier (factions without a strategy are left out: 1). */
    public static Map<String, Double> drives(final WorldState state, final Content content)
    {
        final Map<String, Double> out = new HashMap<>();
        if (!enabled)
        {
            return out;
        }
        for (final Map.Entry<String, List<StrategyRecord>> e : byObserver(state).entrySet())
        {
            final double d = drive(content.threat().effects, e.getValue());
            if (d != 1.0)
            {
                out.put(e.getKey(), d);
            }
        }
        return out;
    }

    static Map<String, List<StrategyRecord>> byObserver(final WorldState state)
    {
        final Map<String, List<StrategyRecord>> out = new LinkedHashMap<>();
        for (final StrategyRecord r : state.strategies.values())
        {
            if (r != null && r.strategy() != null)
            {
                out.computeIfAbsent(r.observer, k -> new ArrayList<>()).add(r);
            }
        }
        return out;
    }

    /** Phase 3c (design 14.4): {@code observer} follows Hegemonic toward {@code target} while the effects are on. */
    public static boolean hegemonicToward(final WorldState state, final String observer, final String target)
    {
        if (!enabled)
        {
            return false;
        }
        final StrategyRecord r = state.strategies.get(StrategyRecord.key(observer, target));
        return r != null && r.strategy() == Strategy.HEGEMONIC;
    }

    // ------------------------------------------------------------------------------------------------ the dawn

    /**
     * One dawn after the strategies (design 13.4, 13.5, 13.8): every AI faction's stance (armament; Legitimacy while
     * bandwagoning; Stability while armament upkeep goes unpaid), the upkeep paid from its treasury, tribute every
     * {@code tributeDays} to each AI faction it bandwagons with, and the "Common enemy" opinion drift between factions
     * that share a significant threat.
     *
     * <p>Money and opinion move once per day: a second run on the same day (the command {@code power now}) works the
     * stances out again but charges no upkeep, pays no tribute and does not step the drift.
     */
    public static Day day(final WorldState state, final Content content, final long day)
    {
        final ThreatDef.Effects e = content.threat().effects;
        final boolean charge = day != state.effectsDay;
        state.effectsDay = day;
        final Map<String, List<StrategyRecord>> by = byObserver(state);
        final List<Tribute> tributes = new ArrayList<>();
        final List<Upkeep> upkeep = new ArrayList<>();
        for (final Nation n : state.nations.values())
        {
            if (n.gov == null)
            {
                continue;
            }
            if (!enabled || !n.isAi() || n.ended())
            {
                n.gov.stance.clear();
                continue;
            }
            final List<StrategyRecord> recs = by.getOrDefault(n.id, List.of());
            final Map<String, Double> stance = new LinkedHashMap<>();
            final double a = armament(e, recs);
            if (a > 0)
            {
                stance.put(ARMAMENT, MathUtil.round2(a));
                if (charge)
                {
                    final double due = MathUtil.round2(e.armament.upkeep * a * Math.max(1, Factions.holdings(state, n).size()));
                    final double paid = Treasury.upkeep(state, n, due, day, com.aexm.colonynations.economy.treasury.Category.UPKEEP);
                    upkeep.add(new Upkeep(n.id, a, due, paid));
                    if (paid + 1e-6 < due)
                    {
                        stance.put(STABILITY, MathUtil.round2(e.armament.unpaidStability * a));
                    }
                }
                else if (n.gov.stance.containsKey(STABILITY))
                {
                    // already charged today and found short: the penalty stands until tomorrow's bill
                    stance.put(STABILITY, MathUtil.round2(e.armament.unpaidStability * a));
                }
            }
            final List<String> lords = new ArrayList<>();
            for (final StrategyRecord r : recs)
            {
                if (r.strategy() == Strategy.BANDWAGON)
                {
                    lords.add(r.target);
                }
            }
            if (!lords.isEmpty())
            {
                stance.put(LEGITIMACY, e.bandwagon.legitimacy);
                if (charge && (n.gov.tributeDay < 0 || day - n.gov.tributeDay >= e.bandwagon.tributeDays))
                {
                    n.gov.tributeDay = day;
                    for (final String id : lords)
                    {
                        final Nation lord = state.nation(id);
                        // a player's faction receives tribute only under a tribute treaty it signed (Phase 3c, R-P15);
                        // a treaty of submission replaces this standing tribute (design 14.3)
                        if (lord == null || lord.ended() || !lord.isAi()
                            || com.aexm.colonynations.diplomacy.Subordination.pays(state, content, n.id, lord.id, day))
                        {
                            continue;
                        }
                        final double amount = MathUtil.round2(Math.min(e.bandwagon.tributeMax, Treasury.funds(state, n, day) * e.bandwagon.tributeShare));
                        final double paid = Treasury.pay(state, n, com.aexm.colonynations.economy.treasury.Account.faction(lord.id), amount, day,
                            com.aexm.colonynations.economy.treasury.Category.TRIBUTE);
                        if (paid > 0)
                        {
                            tributes.add(new Tribute(n.id, lord.id, MathUtil.round2(paid)));
                        }
                    }
                }
            }
            n.gov.stance.clear();
            n.gov.stance.putAll(stance);
        }
        final int drifting = !charge ? 0 : enabled ? drift(state, e, sharedThreats(state)) : drift(state, e, Map.of());
        return new Day(tributes, upkeep, drifting);
    }

    /**
     * Shared threat per pair of factions (key {@link Relation#key}): the largest min(threat to x, threat to y) over every
     * faction both feel as a significant or severe threat (design 13.3), or that both balance against as a runaway leader
     * (D-P40, design 12.6).
     */
    public static Map<String, Double> sharedThreats(final WorldState state)
    {
        final Map<String, List<ThreatRecord>> bySource = new HashMap<>();
        for (final ThreatRecord r : state.threats.values())
        {
            if (r != null && r.level >= 1)
            {
                bySource.computeIfAbsent(r.source, k -> new ArrayList<>()).add(r);
            }
        }
        final Map<String, Double> out = new HashMap<>();
        for (final Map.Entry<String, List<ThreatRecord>> e : bySource.entrySet())
        {
            final List<ThreatRecord> list = e.getValue();
            for (int i = 0; i < list.size(); i++)
            {
                for (int j = i + 1; j < list.size(); j++)
                {
                    final ThreatRecord x = list.get(i);
                    final ThreatRecord y = list.get(j);
                    out.merge(Relation.key(x.observer, y.observer), Math.min(x.threat, y.threat), Math::max);
                }
            }
        }
        final Map<String, List<StrategyRecord>> byTarget = new HashMap<>();
        for (final StrategyRecord r : state.strategies.values())
        {
            if (balancesRunaway(r))
            {
                byTarget.computeIfAbsent(r.target, k -> new ArrayList<>()).add(r);
            }
        }
        for (final List<StrategyRecord> list : byTarget.values())
        {
            for (int i = 0; i < list.size(); i++)
            {
                for (int j = i + 1; j < list.size(); j++)
                {
                    final StrategyRecord x = list.get(i);
                    final StrategyRecord y = list.get(j);
                    out.merge(Relation.key(x.observer, y.observer), Math.min(x.threat, y.threat), Math::max);
                }
            }
        }
        return out;
    }

    /**
     * D-P40 (spec 04 section 4: "more Defensive Pacts and Alliances among others"): {@code a} and {@code b} both follow
     * Balance toward the same third faction, so a coalition treaty between them needs one standing tier less.
     */
    public static boolean commonBalance(final WorldState state, final String a, final String b)
    {
        if (!enabled || state == null || a == null || b == null)
        {
            return false;
        }
        for (final StrategyRecord r : state.strategies.values())
        {
            if (r != null && a.equals(r.observer) && !b.equals(r.target) && r.strategy() == Strategy.BALANCE)
            {
                final StrategyRecord o = state.strategies.get(StrategyRecord.key(b, r.target));
                if (o != null && o.strategy() == Strategy.BALANCE)
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@code r} is Balance toward a runaway leader (D-P40): its threat counts as shared with the other factions balancing it. */
    static boolean balancesRunaway(final StrategyRecord r)
    {
        return r != null && r.runaway > 0 && r.strategy() == Strategy.BALANCE;
    }

    /** The shared threat of one pair (0 when none). */
    public static double sharedThreat(final WorldState state, final String a, final String b)
    {
        final Map<String, Double> mine = new HashMap<>();
        for (final ThreatRecord r : state.threats.values())
        {
            if (r != null && r.level >= 1 && a.equals(r.observer) && !b.equals(r.source))
            {
                mine.put(r.source, r.threat);
            }
        }
        double best = 0;
        if (!mine.isEmpty())
        {
            for (final ThreatRecord r : state.threats.values())
            {
                if (r != null && r.level >= 1 && b.equals(r.observer) && !a.equals(r.source))
                {
                    final Double t = mine.get(r.source);
                    if (t != null)
                    {
                        best = Math.max(best, Math.min(t, r.threat));
                    }
                }
            }
        }
        // D-P40: both balance against the same runaway leader
        final Map<String, Double> runaway = new HashMap<>();
        for (final StrategyRecord r : state.strategies.values())
        {
            if (balancesRunaway(r) && a.equals(r.observer) && !b.equals(r.target))
            {
                runaway.put(r.target, r.threat);
            }
        }
        if (!runaway.isEmpty())
        {
            for (final StrategyRecord r : state.strategies.values())
            {
                if (balancesRunaway(r) && b.equals(r.observer) && !a.equals(r.target))
                {
                    final Double t = runaway.get(r.target);
                    if (t != null)
                    {
                        best = Math.max(best, Math.min(t, r.threat));
                    }
                }
            }
        }
        return best;
    }

    /** Moves every pair's "Common enemy" modifier toward cap x shared threat by at most rate; returns how many pairs carry one. */
    static int drift(final WorldState state, final ThreatDef.Effects e, final Map<String, Double> shared)
    {
        int count = 0;
        for (final Relation r : state.relations.values())
        {
            final double target = e.opinion.cap * shared.getOrDefault(r.key(), 0.0);
            final OpinionModifier m = modifier(r);
            final double now = m == null ? 0 : m.amount;
            if (m == null && target <= 0)
            {
                continue;
            }
            final double next = MathUtil.round2(now + Math.max(-e.opinion.rate, Math.min(e.opinion.rate, target - now)));
            if (next <= 1e-9)
            {
                if (m != null)
                {
                    r.modifiers.remove(m);
                }
                continue;
            }
            if (m == null)
            {
                r.modifiers.add(new OpinionModifier(COMMON_ENEMY_REASON, next, 0, -1, OpinionModifier.Mode.FIXED));
            }
            else
            {
                m.amount = next;
            }
            count++;
        }
        return count;
    }

    static OpinionModifier modifier(final Relation r)
    {
        for (final OpinionModifier m : r.modifiers)
        {
            if (COMMON_ENEMY_REASON.equals(m.reason))
            {
                return m;
            }
        }
        return null;
    }

    /** The "Common enemy" opinion modifier of a relation now (0 when none). */
    public static double commonEnemy(final Relation r)
    {
        final OpinionModifier m = r == null ? null : modifier(r);
        return m == null ? 0 : m.amount;
    }

    // ------------------------------------------------------------------------------------------------ hooks

    /**
     * Added to the war declaration value D of {@code a} against {@code d} (design 13.2): the war effect of a's strategy
     * toward d (Opportunist and Hegemonic times their score, at most 1), plus the power-transition term when the pair is
     * near parity, one side rising and the side that was ahead falling.
     */
    public static double warTerm(final WorldState state, final Content content, final Nation a, final Nation d)
    {
        if (!enabled || a == null || d == null)
        {
            return 0;
        }
        final ThreatDef.Effects e = content.threat().effects;
        double s = 0;
        final StrategyRecord r = state.strategies.get(StrategyRecord.key(a.id, d.id));
        final Strategy k = r == null ? null : r.strategy();
        if (k != null)
        {
            s += e.war(k.id()) * (k == Strategy.OPPORTUNIST || k == Strategy.HEGEMONIC ? Math.min(1, r.score) : 1);
        }
        if (transition(state, content, a, d))
        {
            s += e.transition;
        }
        return MathUtil.round2(s);
    }

    /**
     * Power transition (spec 04 section 4, design 13.2): a sees d's BoP within transitionLow..transitionHigh of its own,
     * one of them rising and the other falling over the 30-day trend, and the falling one is the one ahead. a needs
     * trade-agreement intelligence to know d's trend (D-P15).
     */
    public static boolean transition(final WorldState state, final Content content, final Nation a, final Nation d)
    {
        final ThreatRecord t = state.threats.get(ThreatRecord.key(a.id, d.id));
        final PowerRecord pa = state.power.get(a.id);
        final PowerRecord pd = state.power.get(d.id);
        if (t == null || pa == null || pd == null || pa.bop <= 0 || t.perceivedBop <= 0 || !StrategyDay.knowsTrend(t.intel))
        {
            return false;
        }
        final ThreatDef.Effects e = content.threat().effects;
        final double ratio = pa.bop / t.perceivedBop;
        if (ratio < e.transitionLow || ratio > e.transitionHigh)
        {
            return false;
        }
        final var trend = content.bopWeights().trend;
        final double ta = pa.trend(trend.days);
        final double td = pd.trend(trend.days);
        final boolean aRises = ta >= trend.threshold && td <= -trend.threshold;
        final boolean dRises = td >= trend.threshold && ta <= -trend.threshold;
        // the falling side must be the one ahead: a rising challenger meets a declining leader
        return aRises && t.perceivedBop >= pa.bop || dRises && pa.bop >= t.perceivedBop;
    }

    /**
     * The war review weighs {@code d} for {@code a} although they are not Unfriendly: {@code a} follows Opportunist or
     * Hegemonic toward it and their standing is at most {@code preyStanding} (design 13.2; spec 04 section 3: an
     * Opportunist "attacks or pressures a weakening or distracted neighbor", a Hegemon uses "superiority to demand
     * vassalage or tribute from weaker neighbors").
     */
    public static boolean preysOn(final WorldState state, final Content content, final String a, final String d, final Standing standing)
    {
        if (!enabled || a == null || d == null || standing == null)
        {
            return false;
        }
        final StrategyRecord r = state.strategies.get(StrategyRecord.key(a, d));
        final Strategy k = r == null ? null : r.strategy();
        return (k == Strategy.OPPORTUNIST || k == Strategy.HEGEMONIC)
            && standing.ordinal() <= Standing.byId(content.threat().effects.preyStanding).ordinal();
    }

    /**
     * Added to the terms of a treaty {@code evaluator} judges with {@code other} (spec 04 section 4 "treaty value up",
     * "the value of allies against a common threat"; design 13.3):
     * <pre>
     *   + security x shared threat x shared
     *   + (peace + trade) x aligned       when the evaluator bandwagons with or accommodates other
     *   + security x threat x protector   when the evaluator seeks a protector against a third faction and other is at least as strong
     *   - security x opposed              when the evaluator balances against (not as a protector seeker) or preys on other
     * </pre>
     */
    public static double treatyValue(final WorldState state, final Content content, final Nation evaluator, final Nation other, final TreatyDef def)
    {
        if (!enabled || evaluator == null || other == null || def == null)
        {
            return 0;
        }
        final ThreatDef.Treaty t = content.threat().effects.treaty;
        final double security = Math.max(0, def.factors.getOrDefault("security", 0.0));
        final double peace = Math.max(0, def.factors.getOrDefault("peace", 0.0));
        final double trade = Math.max(0, def.factors.getOrDefault("trade", 0.0));
        double v = 0;
        if (security > 0)
        {
            v += security * sharedThreat(state, evaluator.id, other.id) * t.shared;
        }
        final StrategyRecord toward = state.strategies.get(StrategyRecord.key(evaluator.id, other.id));
        final Strategy k = toward == null ? null : toward.strategy();
        if (k == Strategy.BANDWAGON || k == Strategy.ACCOMMODATE)
        {
            v += (peace + trade) * t.aligned;
        }
        else if (security > 0 && (k == Strategy.OPPORTUNIST || k == Strategy.HEGEMONIC || k == Strategy.BALANCE && !toward.protector))
        {
            v -= security * t.opposed;
        }
        if (security > 0)
        {
            final PowerRecord own = state.power.get(evaluator.id);
            final PowerRecord theirs = state.power.get(other.id);
            double protector = 0;
            for (final StrategyRecord r : state.strategies.values())
            {
                if (r != null && r.protector && evaluator.id.equals(r.observer) && !other.id.equals(r.target) && own != null && theirs != null
                    && theirs.bop >= own.bop)
                {
                    protector = Math.max(protector, r.threat);
                }
            }
            v += security * protector * t.protector;
        }
        return MathUtil.round2(v);
    }
}
