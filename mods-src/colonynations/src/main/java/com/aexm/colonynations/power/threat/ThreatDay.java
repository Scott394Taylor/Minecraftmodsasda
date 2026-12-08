package com.aexm.colonynations.power.threat;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GoalInteractionDef;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.perception.Estimate;
import com.aexm.colonynations.power.perception.Intel;
import com.aexm.colonynations.power.perception.Perception;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.Demand;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.war.War;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Each dawn, after the Power Index (docs/power/design.md section 11.4): for every live faction A and every live faction B
 * that A knows, A's estimate of B (section 10), the four threat terms, the score and its level. Saves the pairs worth
 * keeping in {@code WorldState.threats} and reports level changes, which the server posts as
 * {@code ThreatThresholdCrossedEvent}. Pure: proximity and spies come from the server through the two interfaces.
 */
public final class ThreatDay
{
    private ThreatDay()
    {
    }

    /** How close {@code source} is to {@code observer}, 0..1 (the territory module's figure, or {@link #fallbackProximity}). */
    @FunctionalInterface
    public interface Proximity
    {
        double of(String observer, String source);
    }

    /** Another mod reports that {@code observer} has a spy with {@code target} (alliance-level intelligence). */
    @FunctionalInterface
    public interface Spies
    {
        boolean spy(String observer, String target);

        Spies NONE = (a, b) -> false;
    }

    /** A pair's level changed (0 low, 1 significant, 2 severe). */
    public record Crossing(String observer, String source, int oldLevel, int newLevel, double threat)
    {
    }

    /** Indices built once per run, so each pair costs a few map lookups. */
    public static final class World
    {
        public final WorldState state;
        public final Content content;
        public final ThreatDef def;
        public final long day;
        /** Factions with a Balance of Power record that have not ended. */
        public final Map<String, Nation> live = new LinkedHashMap<>();
        final Map<String, Integer> strength = new HashMap<>();
        final Map<String, List<Treaty>> treaties = new HashMap<>();
        final Map<String, Integer> warsBetween = new HashMap<>();
        final Map<String, Integer> warsStarted = new HashMap<>();
        final Map<String, Integer> grievances = new HashMap<>();
        final Set<String> ultimatums = new HashSet<>();
        final Set<String> atWar = new HashSet<>();
        final Map<String, Set<String>> enemies = new HashMap<>();
        final Map<String, Double> weakerShare = new HashMap<>();
        /** Phase 3b: "b>a" when b follows Opportunist or Hegemonic toward a (yesterday's strategies), and how many targets b has. */
        final Set<String> predatory = new HashSet<>();
        final Map<String, Integer> predatoryCount = new HashMap<>();

        public World(final WorldState state, final Content content, final long day)
        {
            this.state = state;
            this.content = content;
            this.def = content.threat();
            this.day = day;
            for (final Map.Entry<String, PowerRecord> e : state.power.entrySet())
            {
                final Nation n = state.nation(e.getKey());
                if (n != null && !n.ended() && e.getValue() != null && e.getValue().day >= 0)
                {
                    live.put(n.id, n);
                    strength.put(n.id, FactionDirectory.strength(state, n));
                }
            }
            for (final Treaty t : state.treaties)
            {
                if (t.a != null && t.b != null && Treaties.running(t, day))
                {
                    treaties.computeIfAbsent(pair(t.a, t.b), k -> new ArrayList<>()).add(t);
                }
            }
            final long from = day - def.intent.aggressionDays;
            for (final War w : state.wars)
            {
                if (w.running())
                {
                    atWar.add(pair(w.attacker, w.defender));
                    if (w.attacker != null && w.defender != null)
                    {
                        enemies.computeIfAbsent(w.attacker, k -> new HashSet<>()).add(w.defender);
                        enemies.computeIfAbsent(w.defender, k -> new HashSet<>()).add(w.attacker);
                    }
                }
                if (w.attacker != null && w.startDay >= from)
                {
                    warsBetween.merge(w.attacker + ">" + w.defender, 1, Integer::sum);
                    warsStarted.merge(w.attacker, 1, Integer::sum);
                }
            }
            for (final Grievance g : state.grievances)
            {
                if (g.holder != null && g.target != null && (g.until < 0 || g.until >= day))
                {
                    grievances.merge(g.holder + ">" + g.target, 1, Integer::sum);
                }
            }
            for (final Demand d : state.demands)
            {
                if (d.from != null && d.to != null && (d.until < 0 || d.until >= day))
                {
                    ultimatums.add(d.from + ">" + d.to);
                }
            }
            for (final GoalInteractionDef d : content.goalInteractions.values())
            {
                if ("weaker".equals(d.target) && d.a != null)
                {
                    weakerShare.put(d.a, d.weakerShare);
                }
            }
            for (final com.aexm.colonynations.power.strategy.StrategyRecord r : state.strategies.values())
            {
                final com.aexm.colonynations.power.strategy.Strategy k = r == null ? null : r.strategy();
                if (k == com.aexm.colonynations.power.strategy.Strategy.OPPORTUNIST || k == com.aexm.colonynations.power.strategy.Strategy.HEGEMONIC)
                {
                    predatory.add(r.observer + ">" + r.target);
                    predatoryCount.merge(r.observer, 1, Integer::sum);
                }
            }
        }

        /** Treaties in force between {@code a} and {@code b}. */
        public List<Treaty> between(final String a, final String b)
        {
            return treaties.getOrDefault(pair(a, b), List.of());
        }

        /** {@code a} and {@code b} are at war with each other. */
        public boolean atWar(final String a, final String b)
        {
            return atWar.contains(pair(a, b));
        }

        /** Factions {@code id} is at war with (Phase 3: a faction at war elsewhere is distracted). */
        public Set<String> enemies(final String id)
        {
            return enemies.getOrDefault(id, Set.of());
        }

        static String pair(final String a, final String b)
        {
            return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
        }
    }

    /**
     * One day's run: the level changes, every pair worked out (with its level, saved or not, by observer) and the
     * world index, which the strategy run (Phase 3, {@code power/strategy/StrategyDay}) reuses.
     */
    public record Result(List<Crossing> crossings, Map<String, List<ThreatRecord>> all, World world)
    {
    }

    /** Runs every pair, saves what is worth keeping and returns the level changes (none on the very first run). */
    public static List<Crossing> run(final WorldState state, final Content content, final Proximity proximity, final Spies spies, final long day)
    {
        return runFull(state, content, proximity, spies, day).crossings();
    }

    /** {@link #run}, also returning every pair worked out and the world index. */
    public static Result runFull(final WorldState state, final Content content, final Proximity proximity, final Spies spies, final long day)
    {
        final World w = new World(state, content, day);
        final boolean first = state.threats.isEmpty();
        final Map<String, List<ThreatRecord>> byObserver = new LinkedHashMap<>();
        for (final Nation a : w.live.values())
        {
            final List<ThreatRecord> list = new ArrayList<>();
            for (final Nation b : w.live.values())
            {
                if (a != b && knows(state, a, b))
                {
                    list.add(pair(w, proximity, spies, a, b));
                }
            }
            byObserver.put(a.id, list);
        }
        final List<Crossing> crossings = new ArrayList<>();
        final Map<String, ThreatRecord> keep = new LinkedHashMap<>();
        for (final Map.Entry<String, List<ThreatRecord>> e : byObserver.entrySet())
        {
            final List<ThreatRecord> list = e.getValue();
            list.sort(Comparator.comparingDouble((ThreatRecord r) -> -r.threat).thenComparing(r -> r.source));
            for (int i = 0; i < list.size(); i++)
            {
                final ThreatRecord r = list.get(i);
                final ThreatRecord old = state.threats.get(ThreatRecord.key(r.observer, r.source));
                final int oldLevel = old == null ? 0 : old.level;
                r.level = Threat.level(w.def, oldLevel, r.threat);
                r.levelDay = old != null && old.level == r.level ? old.levelDay : day;
                if (r.level != oldLevel && !first)
                {
                    crossings.add(new Crossing(r.observer, r.source, oldLevel, r.level, r.threat));
                }
                if (i < w.def.store.top || r.threat >= w.def.store.min || r.level > 0)
                {
                    keep.put(ThreatRecord.key(r.observer, r.source), r);
                }
            }
        }
        state.threats.clear();
        state.threats.putAll(keep);
        return new Result(crossings, byObserver, w);
    }

    /** A's view of B today: estimate, terms, threat and reasons (level not set). */
    public static ThreatRecord pair(final World w, final Proximity proximity, final Spies spies, final Nation a, final Nation b)
    {
        final Estimate est = perceive(w, spies, a, b.id);
        final PowerRecord own = w.state.power.get(a.id);
        final double ownBop = own == null ? 0 : own.bop;
        final double perceived = est == null ? 0 : est.bop().mid();
        final Threat.Intent intent = Threat.intent(w.def, facts(w, a, b, est));
        final double prox = Threat.clamp01(proximity == null ? fallbackProximity(w.state, w.def, a, b) : proximity.of(a.id, b.id));
        final Threat.Terms terms = new Threat.Terms(Threat.powerRatio(ownBop, perceived), prox,
            Threat.offense(w.def, est == null ? Double.NaN : est.mobilized(),
                com.aexm.colonynations.outpost.Pressure.near(w.state, w.content, b.id, a.id)), intent.value());
        final ThreatRecord r = new ThreatRecord();
        r.observer = a.id;
        r.source = b.id;
        r.day = w.day;
        r.intel = est == null ? Intel.NONE.id() : est.intel().id();
        r.band = est == null ? 0 : est.band();
        r.bias = est == null ? 0 : est.bias();
        r.perceivedBop = round(perceived);
        r.power = round(terms.power());
        r.proximity = round(terms.proximity());
        r.offense = round(terms.offense());
        r.intent = round(terms.intent());
        r.threat = round(Threat.score(w.def, terms));
        r.reasons = new ArrayList<>(intent.reasons());
        return r;
    }

    /** {@code observer}'s estimate of {@code target}'s Balance of Power (null if the target has no record). */
    public static Estimate perceive(final World w, final Spies spies, final Nation observer, final String target)
    {
        final PowerRecord r = w.state.power.get(target);
        if (r == null || r.day < 0)
        {
            return null;
        }
        if (observer != null && observer.id.equals(target))
        {
            return Perception.exact(r, observer.id, target);
        }
        if (observer == null)
        {
            return Perception.estimate(w.def, r, null, target, Intel.NONE, 0, w.day);
        }
        final List<Treaty> between = w.between(observer.id, target);
        final boolean spy = spies != null && spies.spy(observer.id, target);
        // spec 10 Phase 5 part 2: the visibility level sets the band while it runs (Visibility.intelFor; off = 04's rule)
        final Intel intel = com.aexm.colonynations.overhaul.diplomacy.Visibility.intelFor(w.state, w.def, observer.id, target, w.day, between, spy);
        final double bias = Perception.bias(w.content, observer, Perception.allied(between));
        return Perception.estimate(w.def, r, observer.id, target, intel, bias, w.day);
    }

    /** What A knows of B's intentions (spec 04 2.2). */
    static Threat.Facts facts(final World w, final Nation a, final Nation b)
    {
        return facts(w, a, b, null);
    }

    /**
     * Same, with A's estimate of B: a player's faction learns B's designs on it (Phase 3b, Opportunist or Hegemonic toward
     * it) only from trade-agreement intelligence up, as the panel names strategies (D-P22); AI factions always know.
     */
    static Threat.Facts facts(final World w, final Nation a, final Nation b, final Estimate est)
    {
        final boolean atWar = w.atWar.contains(World.pair(a.id, b.id));
        final List<Threat.Goal> goals = new ArrayList<>();
        if (b.isAi() && goalsKnown(w.state, a, b))
        {
            addGoal(w, goals, a, b, b.goal, 1.0);
            addGoal(w, goals, a, b, b.goal2, Goals.SECONDARY);
        }
        final int onYou = w.warsBetween.getOrDefault(b.id + ">" + a.id, 0);
        final int started = w.warsStarted.getOrDefault(b.id, 0);
        final Relation rel = w.state.relation(a.id, b.id);
        // Phase 3b (design 13.7): B's offensive strategies as of yesterday's dawn; toward A known from met on, toward
        // others counted like its wars on others
        final boolean knowsDesigns = a.isAi() || est != null && est.intel().ordinal() >= Intel.TRADE.ordinal();
        final boolean designs = w.predatory.contains(b.id + ">" + a.id);
        final boolean predatory = com.aexm.colonynations.power.strategy.StrategyEffects.enabled && knowsDesigns && designs;
        // "others" never counts A itself, known or not: an unknown design on A must not show up as "preys on others"
        final int others = com.aexm.colonynations.power.strategy.StrategyEffects.enabled
            ? w.predatoryCount.getOrDefault(b.id, 0) - (designs ? 1 : 0) : 0;
        return new Threat.Facts(atWar, goals, onYou, Math.max(0, started - onYou), w.grievances.getOrDefault(a.id + ">" + b.id, 0),
            rel == null ? 50 : rel.trust, rel == null ? 0 : Relations.opinion(rel, w.day), w.ultimatums.contains(b.id + ">" + a.id),
            // Religion Phase 5a (docs/religion/design.md 8.2): today's religious friction f (Threat takes min(1, f)).
            com.aexm.colonynations.religion.FaithRelations.friction(w.state, a.id, b.id), predatory, Math.max(0, others));
    }

    private static void addGoal(final World w, final List<Threat.Goal> goals, final Nation a, final Nation b, final String goal, final double weight)
    {
        if (goal == null || goal.isEmpty() || "none".equals(goal))
        {
            return;
        }
        final Double share = w.weakerShare.get(goal);
        final int sa = w.strength.getOrDefault(a.id, 0);
        final int sb = w.strength.getOrDefault(b.id, 0);
        final boolean weaker = share != null && sb > 0 && sa <= share * sb;
        goals.add(new Threat.Goal(goal, weight, weaker));
    }

    /** A knows B: they have met, B is known to A's faction, or (a player faction) one of A's members knows B. */
    public static boolean knows(final WorldState state, final Nation a, final Nation b)
    {
        if (state.relation(a.id, b.id) != null || b.knownBy.contains(a.id))
        {
            return true;
        }
        if (!a.isAi())
        {
            for (final String uuid : a.members.keySet())
            {
                if (Diplomacy.knows(b, uuid))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * B's goals are known to A: always between AI factions (the simulation's rulers read each other), and for a player
     * faction once a member has dealt with B (insight Dealt, as the Faction panel reveals goals; spec 02).
     */
    public static boolean goalsKnown(final WorldState state, final Nation a, final Nation b)
    {
        if (a.isAi())
        {
            return true;
        }
        for (final String uuid : a.members.keySet())
        {
            if (Diplomacy.insight(b, uuid) >= Diplomacy.DEALT)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Proximity when the territory module is off (design 11.2): only the capital term, from the straight distance
     * between the capitals in chunks, capitalWeight x exp(-d / capitalScale); 0 in different dimensions.
     */
    public static double fallbackProximity(final WorldState state, final ThreatDef def, final Nation a, final Nation b)
    {
        final Settlement ca = state.settlement(a.capital);
        final Settlement cb = state.settlement(b.capital);
        if (ca == null || cb == null || ca.dimension == null || !ca.dimension.equals(cb.dimension))
        {
            return 0;
        }
        final double dx = (ca.x - cb.x) / 16.0;
        final double dz = (ca.z - cb.z) / 16.0;
        final double d = Math.sqrt(dx * dx + dz * dz);
        return def.proximityFallback.capitalWeight * Math.exp(-d / Math.max(1e-9, def.proximityFallback.capitalScale));
    }

    /** The saved threats {@code observer} perceives, highest first. */
    public static List<ThreatRecord> of(final WorldState state, final String observer)
    {
        final List<ThreatRecord> out = new ArrayList<>();
        for (final ThreatRecord r : state.threats.values())
        {
            if (r != null && observer.equals(r.observer))
            {
                out.add(r);
            }
        }
        out.sort(Comparator.comparingDouble((ThreatRecord r) -> -r.threat).thenComparing(r -> r.source));
        return out;
    }

    static double round(final double v)
    {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
