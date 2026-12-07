package com.aexm.colonynations.power.strategy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.perception.Intel;
import com.aexm.colonynations.power.threat.ThreatDay;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Each dawn, right after the threats (docs/power/design.md section 12.5): every AI faction picks a strategy toward each
 * faction it feels as a significant or severe threat, Opportunist or Hegemonic toward a weaker or distracted
 * neighbour (reading D-P21), and Balance toward a runaway leader however distant and peaceful (D-P40, section 12.6). Saves the choices in {@code WorldState.strategies} and reports changes, which the server
 * posts as {@code StrategyChangedEvent}. Pure.
 */
public final class StrategyDay
{
    /**
     * Treaties that bind their members to each other's side (an Honor-bound faction never breaks them to bandwagon); the
     * vassal treaty (Phase 3c) includes an alliance.
     */
    public static final Set<String> BINDING = Set.of("alliance", "defensive_pact", "vassal_treaty");

    private StrategyDay()
    {
    }

    /** A pair's strategy changed (null: none before, or none any more). */
    public record Change(String observer, String target, Strategy oldStrategy, Strategy newStrategy, double score)
    {
    }

    /** Runs every AI observer over the day's threat pairs ({@link ThreatDay#runFull}) and returns the changes. */
    public static List<Change> run(final WorldState state, final Content content, final ThreatDay.Result threats, final long day)
    {
        final ThreatDay.World w = threats.world();
        final ThreatDef.StrategySettings s = content.threat().strategy;
        final boolean first = state.strategiesDay < 0;
        final Index ix = new Index(state, threats);
        final Map<String, StrategyRecord> next = new LinkedHashMap<>();
        final Set<String> handled = new HashSet<>();
        final List<Change> changes = new ArrayList<>();
        for (final Map.Entry<String, List<ThreatRecord>> e : threats.all().entrySet())
        {
            final Nation a = w.live.get(e.getKey());
            if (a == null || !a.isAi() || a.gov == null)
            {
                continue;
            }
            for (final ThreatRecord r : e.getValue())
            {
                final Nation b = w.live.get(r.source);
                if (b == null)
                {
                    continue;
                }
                handled.add(StrategyRecord.key(a.id, b.id));
                final StrategyRecord old = state.strategies.get(StrategyRecord.key(a.id, b.id));
                final StrategyRecord rec = choose(content, s, w, ix, a, b, r, old, day);
                if (rec != null)
                {
                    next.put(StrategyRecord.key(a.id, b.id), rec);
                }
                final Strategy before = old == null ? null : old.strategy();
                final Strategy after = rec == null ? null : rec.strategy();
                if (before != after && !first)
                {
                    changes.add(new Change(a.id, b.id, before, after, rec == null ? 0 : rec.score));
                }
            }
        }
        for (final Map.Entry<String, StrategyRecord> e : state.strategies.entrySet())
        {
            // a pair no longer worked out (an observer or target ended, or no longer known) ends its strategy
            final StrategyRecord old = e.getValue();
            if (old != null && !handled.contains(e.getKey()) && !first)
            {
                changes.add(new Change(old.observer, old.target, old.strategy(), null, 0));
            }
        }
        state.strategies.clear();
        state.strategies.putAll(next);
        state.strategiesDay = day;
        return changes;
    }

    /** One pair: the situation, the scores, the hysteresis. Null when the pair calls for no strategy. */
    public static StrategyRecord choose(final Content content, final ThreatDef.StrategySettings s, final ThreatDay.World w, final Index ix,
                                        final Nation a, final Nation b, final ThreatRecord r, final StrategyRecord old, final long day)
    {
        final Strategies.Situation x = situation(s, w, ix, a, b, r);
        final boolean opportunity = !x.threatPair() && x.proximity() >= s.neighbour
            && (Strategies.superiority(s, x.ownBop(), x.perceivedBop()) > 0 || x.distraction() > 0);
        final boolean runaway = !x.threatPair() && x.runaway() > 0;
        if (!x.threatPair() && !opportunity && !runaway)
        {
            return null;
        }
        final EnumSet<Strategy> candidates = Strategies.candidates(x.threatPair(), opportunity, runaway);
        final List<String> blocked = new ArrayList<>();
        final boolean keepsWord = Wars.keepsWord(w.content, a);
        if (keepsWord)
        {
            // spec 04 3.1: an Honor-bound faction never breaks a treaty to change strategy (design 12.4)
            if (candidates.contains(Strategy.BANDWAGON) && bindsAgainst(w, ix, a.id, b.id))
            {
                candidates.remove(Strategy.BANDWAGON);
                blocked.add(Strategy.BANDWAGON.id() + ":honour");
            }
            if (!w.between(a.id, b.id).isEmpty())
            {
                for (final Strategy k : List.of(Strategy.OPPORTUNIST, Strategy.HEGEMONIC))
                {
                    if (candidates.remove(k))
                    {
                        blocked.add(k.id() + ":honour");
                    }
                }
            }
        }
        if (candidates.isEmpty())
        {
            return null;
        }
        final EnumMap<Strategy, Double> fits = Strategies.fits(s, x);
        final EnumMap<Strategy, Double> scores = Strategies.scores(content, s, a, fits, candidates);
        final Strategy current = old == null ? null : old.strategy();
        final Strategy chosen = Strategies.keepOrSwitch(s, current, old == null ? day : old.sinceDay, old == null ? r.threat : old.threatAtChoice,
            scores, r.threat, day);
        // a faction that is no threat (an opportunity or a runaway leader) needs the score to be worth acting on
        if (chosen == null || (!x.threatPair() && scores.getOrDefault(chosen, 0.0) < s.opportunityMin))
        {
            return null;
        }
        final StrategyRecord rec = new StrategyRecord();
        rec.observer = a.id;
        rec.target = b.id;
        rec.strategy = chosen.id();
        final boolean kept = chosen == current;
        rec.sinceDay = kept ? old.sinceDay : day;
        rec.threatAtChoice = kept ? old.threatAtChoice : r.threat;
        rec.day = day;
        rec.threat = r.threat;
        rec.score = round(scores.get(chosen));
        rec.threatPair = x.threatPair();
        rec.runaway = round(x.runaway());
        rec.protector = chosen == Strategy.BALANCE && Strategies.weakness(s, x.power()) > 0;
        for (final Map.Entry<Strategy, Double> e : scores.entrySet())
        {
            rec.scores.put(e.getKey().id(), round(e.getValue()));
        }
        for (final Map.Entry<Strategy, Double> e : fits.entrySet())
        {
            rec.fits.put(e.getKey().id(), round(e.getValue()));
        }
        rec.blocked = blocked;
        return rec;
    }

    /** What A knows of the pair today (design 12.2). */
    public static Strategies.Situation situation(final ThreatDef.StrategySettings s, final ThreatDay.World w, final Index ix,
                                                 final Nation a, final Nation b, final ThreatRecord r)
    {
        final PowerRecord own = w.state.power.get(a.id);
        final double ownBop = own == null ? 0 : own.bop;
        double distraction = 0;
        for (final String enemy : w.enemies(b.id))
        {
            if (!enemy.equals(a.id))
            {
                distraction = 1;
                break;
            }
        }
        if (distraction == 0 && knowsTrend(r.intel))
        {
            final PowerRecord pb = w.state.power.get(b.id);
            final double threshold = w.content.bopWeights().trend.threshold;
            if (pb != null && pb.trend(w.content.bopWeights().trend.days) <= -threshold)
            {
                distraction = s.falling;
            }
        }
        return new Strategies.Situation(r.threat, r.level >= 1, r.power, r.proximity, r.intent, ownBop, r.perceivedBop, distraction,
            partners(w, ix, a.id, b.id), othersExposed(ix, a.id, b.id, r.proximity), ix.runaway(a.id, b.id));
    }

    /** The trend shows from traders' reports up (design 10.4, D-P15). */
    static boolean knowsTrend(final String intel)
    {
        return Intel.TRADE.id().equals(intel) || Intel.ALLIANCE.id().equals(intel);
    }

    /**
     * A has an ally or defensive-pact partner (other than B), or a contact that also feels B as a significant threat or
     * sees it as a runaway leader (D-P40).
     */
    static boolean partners(final ThreatDay.World w, final Index ix, final String a, final String b)
    {
        for (final String p : ix.bound.getOrDefault(a, Set.of()))
        {
            if (!p.equals(b))
            {
                return true;
            }
        }
        for (final Index.Felt f : ix.feltBy.getOrDefault(b, List.of()))
        {
            if (!f.observer().equals(a) && w.state.relation(a, f.observer()) != null)
            {
                return true;
            }
        }
        for (final String o : ix.runawayFor.getOrDefault(b, Set.of()))
        {
            if (!o.equals(a) && w.state.relation(a, o) != null)
            {
                return true;
            }
        }
        return false;
    }

    /** Another faction, closer to B than A is, feels B as a significant threat: someone to pass the buck to. */
    static boolean othersExposed(final Index ix, final String a, final String b, final double proximity)
    {
        for (final Index.Felt f : ix.feltBy.getOrDefault(b, List.of()))
        {
            if (!f.observer().equals(a) && f.proximity() > proximity)
            {
                return true;
            }
        }
        return false;
    }

    /** A holds an alliance or defensive pact with someone at war with B: bandwagoning with B would break it. */
    static boolean bindsAgainst(final ThreatDay.World w, final Index ix, final String a, final String b)
    {
        for (final String p : ix.bound.getOrDefault(a, Set.of()))
        {
            if (!p.equals(b) && w.atWar(p, b))
            {
                return true;
            }
        }
        return false;
    }

    /** Indices built once per run. */
    public static final class Index
    {
        /** Who feels a faction as a significant or severe threat, and how close they are to it. */
        public record Felt(String observer, double proximity)
        {
        }

        final Map<String, List<Felt>> feltBy = new HashMap<>();
        /** Alliance and defensive-pact partners per faction. */
        final Map<String, Set<String>> bound = new HashMap<>();
        /** Runaway factor per pair (key {@link StrategyRecord#key}; only pairs above 0) and who sees each target so (D-P40). */
        final Map<String, Double> runaway = new HashMap<>();
        final Map<String, Set<String>> runawayFor = new HashMap<>();

        public Index(final WorldState state, final ThreatDay.Result threats)
        {
            final ThreatDef.StrategySettings s = threats.world().content.threat().strategy;
            for (final Map.Entry<String, List<ThreatRecord>> e : threats.all().entrySet())
            {
                final List<ThreatRecord> list = e.getValue();
                for (final ThreatRecord r : list)
                {
                    if (r.level >= 1)
                    {
                        feltBy.computeIfAbsent(r.source, k -> new ArrayList<>()).add(new Felt(r.observer, r.proximity));
                    }
                }
                runaways(state, s, e.getKey(), list);
            }
            final long day = threats.world().day;
            for (final Treaty t : state.treaties)
            {
                if (t.a != null && t.b != null && BINDING.contains(t.type) && com.aexm.colonynations.diplomacy.Treaties.running(t, day))
                {
                    bound.computeIfAbsent(t.a, k -> new HashSet<>()).add(t.b);
                    bound.computeIfAbsent(t.b, k -> new HashSet<>()).add(t.a);
                }
            }
        }

        /** The runaway factor of {@code target} in {@code observer}'s eyes (0 when it is not a runaway leader). */
        public double runaway(final String observer, final String target)
        {
            return runaway.getOrDefault(StrategyRecord.key(observer, target), 0.0);
        }

        /**
         * D-P40: the faction the observer estimates strongest is a runaway leader when it is at least runawayFrom times the
         * next strongest the observer knows, the observer's own exact BoP included. It needs a third faction: with only
         * the target known, that is a stronger neighbour, not a leader of a field.
         */
        private void runaways(final WorldState state, final ThreatDef.StrategySettings s, final String observer, final List<ThreatRecord> list)
        {
            if (s.runawayFrom <= 0 || list.size() < 2)
            {
                return;
            }
            ThreatRecord top = null;
            double second = 0;
            for (final ThreatRecord r : list)
            {
                if (top == null || r.perceivedBop > top.perceivedBop)
                {
                    if (top != null)
                    {
                        second = Math.max(second, top.perceivedBop);
                    }
                    top = r;
                }
                else
                {
                    second = Math.max(second, r.perceivedBop);
                }
            }
            final PowerRecord own = state.power.get(observer);
            final double v = Strategies.runaway(s, top.perceivedBop, Math.max(second, own == null ? 0 : own.bop));
            if (v > 0)
            {
                runaway.put(StrategyRecord.key(observer, top.source), v);
                runawayFor.computeIfAbsent(top.source, k -> new HashSet<>()).add(observer);
            }
        }
    }

    /** The saved strategies {@code observer} follows, by target. */
    public static List<StrategyRecord> of(final WorldState state, final String observer)
    {
        final List<StrategyRecord> out = new ArrayList<>();
        for (final StrategyRecord r : state.strategies.values())
        {
            if (r != null && observer.equals(r.observer))
            {
                out.add(r);
            }
        }
        out.sort(java.util.Comparator.comparingDouble((StrategyRecord r) -> -r.threat).thenComparing(r -> r.target));
        return out;
    }

    /** The saved strategies other factions follow toward {@code target}. */
    public static List<StrategyRecord> toward(final WorldState state, final String target)
    {
        final List<StrategyRecord> out = new ArrayList<>();
        for (final StrategyRecord r : state.strategies.values())
        {
            if (r != null && target.equals(r.target))
            {
                out.add(r);
            }
        }
        out.sort(java.util.Comparator.comparingDouble((StrategyRecord r) -> -r.threat).thenComparing(r -> r.observer));
        return out;
    }

    static double round(final double v)
    {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
