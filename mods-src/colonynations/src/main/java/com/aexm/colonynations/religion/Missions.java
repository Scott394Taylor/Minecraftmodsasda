package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.faction.Goals;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.util.MathUtil;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Religion Phase 4a (spec 07; docs/religion/design.md sections 6.1, 6.2 and 18): missions and congregations. Pure Java,
 * unit-tested ({@code MissionsTest}).
 * <ul>
 *   <li>Who: a faction whose state religion's data has a missionary (apostle) row for its government (design 6.1, D-R5);
 *       a faction without a government needs a universalizing or mixed state religion. Ethnic traditions have no rows
 *       (validator rule 2), so they never send.</li>
 *   <li>Slots: each temple gives missionary slots 0, 1, 1, 2, 2 and apostle slots 0, 0, 0, 1, 2 by level (design 4.1).
 *       A mission holds one missionary slot of its home town for {@code missionDays}; a faction keeps as many standing
 *       congregations as it has apostle slots (D-R38).</li>
 *   <li>Mission: 5 Influence; the target gets K_m = 1 - 0.5^n for n missions of the tradition there (design 7.1). The
 *       missionary is away: its temple's coverage counts one clergy worker fewer (D-R38, instead of D-R19's pause).</li>
 *   <li>Congregation: 20 Influence and 10 emeralds, where the tradition already has 10%; K_g = 0.5 while it stands.</li>
 *   <li>Refused: at war, toward a Hostile faction, when the host's policy bans the tradition
 *       ({@link Spread#BANNED_UNDER_REGISTRATION} under {@code registration_ban}), or where everybody already holds it.
 *       Ottoman dervishes and lodge founders ({@code scope} {@code own_and_conquered}) work only in their own faction's
 *       towns with a minority (conquered towns: Phase 4b).</li>
 *   <li>AI (design 6.2): on its review day an AI faction sends one mission when the goal weight of
 *       {@code send_missionaries} x free missionary slots passes 1 and a target is within {@code aiRadius} blocks of one
 *       of its towns, nearest first; it founds a congregation the same way with its free apostle slots.</li>
 * </ul>
 */
public final class Missions
{
    public static final String SCOPE_OWN = "own_and_conquered";
    /** Design 6.2: a congregation needs the tradition at 10% in the settlement. */
    public static final double CONGREGATION_SHARE = 0.10;
    /** Design 7.1: a congregation's channel strength. */
    public static final double K_CONGREGATION = 0.5;
    public static final String ACTION = "send_missionaries";

    private static final int[] MISSIONARIES = {0, 0, 1, 1, 2, 2};
    private static final int[] APOSTLES = {0, 0, 0, 0, 1, 2};

    /** Config section {@code religion} (design 9.5), set each server tick by {@code core/ReligionService}. */
    public record Settings(boolean missions, boolean congregations, int missionDays, double missionInfluence,
                           double congregationInfluence, double congregationEmeralds, int reviewDays, double aiRadius)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, 30, 5, 20, 10, 10, 600);
        }

        public Settings withMissions(final boolean on)
        {
            return new Settings(on, congregations, missionDays, missionInfluence, congregationInfluence, congregationEmeralds, reviewDays, aiRadius);
        }

        public Settings withCongregations(final boolean on)
        {
            return new Settings(missions, on, missionDays, missionInfluence, congregationInfluence, congregationEmeralds, reviewDays, aiRadius);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    /** Why a mission or congregation was refused; lang key {@code colonynations.religion.mission.fail.<id>}. */
    public enum Failure
    {
        OFF, ENDED, NO_RELIGION, NO_ROW, NO_SLOT, UNKNOWN_TARGET, OWN_TOWN, SCOPE, AT_WAR, HOSTILE, BANNED, NOTHING_TO_DO,
        INFLUENCE, SHARE, EXISTS, HOST_RELIGION, FUNDS;

        public String id()
        {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** A check's answer: null failure = allowed; {@code from} is the home town whose temple gives the slot. */
    public record Check(Failure failure, String tradition, String from)
    {
        public boolean ok()
        {
            return failure == null;
        }

        static Check no(final Failure f, final String tradition)
        {
            return new Check(f, tradition, null);
        }
    }

    /**
     * What the day's step did, for the server's events and news. {@code incidents}: Phase 5a (design 8.4), the missions
     * refused and congregations closed today.
     */
    public record Day(List<ReligionRecord.Mission> sent, List<ReligionRecord.Congregation> founded, int ended, int closed,
                      List<ReligionRecord.Incident> incidents)
    {
        public static final Day NONE = new Day(List.of(), List.of(), 0, 0, List.of());

        public Day(final List<ReligionRecord.Mission> sent, final List<ReligionRecord.Congregation> founded, final int ended, final int closed)
        {
            this(sent, founded, ended, closed, List.of());
        }
    }

    private Missions()
    {
    }

    public static void reset()
    {
        settings = Settings.defaults();
    }

    public static int missionarySlots(final int level)
    {
        return MISSIONARIES[Math.max(0, Math.min(MISSIONARIES.length - 1, level))];
    }

    public static int apostleSlots(final int level)
    {
        return APOSTLES[Math.max(0, Math.min(APOSTLES.length - 1, level))];
    }

    /** The missionary (or apostle) row of the faction's state religion for its government, or null when it has none. */
    public static TraditionDef.Role row(final Content content, final Nation n, final String tradition, final boolean apostle)
    {
        final TraditionDef t = content == null || tradition == null ? null : content.traditions.get(tradition);
        if (t == null || n == null)
        {
            return null;
        }
        if (apostle && !TraditionDef.UNIVERSALIZING.equals(t.type))
        {
            // Spec 07 section 4.2: apostles belong to universalizing traditions only (D-R38; no mixed tradition has a row).
            return null;
        }
        if (n.government == null || n.government.isBlank())
        {
            // Design 6.1: a player's faction without a government: the tradition's type alone decides.
            if (!t.spreads())
            {
                return null;
            }
            final Map<String, TraditionDef.Role> rows = apostle ? t.apostle : t.missionary;
            return rows.isEmpty() ? null : rows.values().iterator().next();
        }
        return (apostle ? t.apostle : t.missionary).get(n.government);
    }

    /** Whether a faction's state religion lets its government send missionaries (or found congregations) at all. */
    public static boolean sends(final Content content, final WorldState state, final Nation n, final boolean apostle)
    {
        final ReligionRecord.State st = state.religion == null || n == null ? null : state.religion.state(n.id);
        return st != null && row(content, n, st.religion, apostle) != null;
    }

    /** Free missionary slots of each of the faction's towns (temple slots minus missions from there that are still out). */
    public static Map<String, Integer> freeMissionaries(final WorldState state, final Nation n, final Map<String, List<ReligionDay.Temple>> temples,
                                                        final long day)
    {
        final Map<String, Integer> out = new TreeMap<>();
        for (final Settlement s : Factions.holdings(state, n))
        {
            int slots = 0;
            for (final ReligionDay.Temple t : templesOf(s, temples))
            {
                slots += missionarySlots(t.level());
            }
            if (slots > 0)
            {
                out.put(s.id, slots);
            }
        }
        for (final ReligionRecord.Mission m : state.religion.missions)
        {
            if (n.id.equals(m.faction) && m.end > day && out.containsKey(m.from))
            {
                out.merge(m.from, -1, Integer::sum);
            }
        }
        out.values().removeIf(v -> v <= 0);
        return out;
    }

    /** Apostle slots of the faction (over all its temples) minus its standing congregations. */
    public static int freeApostles(final WorldState state, final Nation n, final Map<String, List<ReligionDay.Temple>> temples)
    {
        int slots = 0;
        for (final Settlement s : Factions.holdings(state, n))
        {
            for (final ReligionDay.Temple t : templesOf(s, temples))
            {
                slots += apostleSlots(t.level());
            }
        }
        for (final ReligionRecord.Congregation c : state.religion.congregations)
        {
            if (n.id.equals(c.faction))
            {
                slots--;
            }
        }
        return Math.max(0, slots);
    }

    static List<ReligionDay.Temple> templesOf(final Settlement s, final Map<String, List<ReligionDay.Temple>> temples)
    {
        return temples != null && temples.containsKey(s.id) ? temples.get(s.id) : ReligionDay.recordedTemples(s);
    }

    /** Checks the parts a mission and a congregation share: the sender, its religion, and the target. */
    private static Check common(final WorldState state, final Content content, final Nation sender, final Settlement target,
                                final boolean apostle, final long day)
    {
        if (!Religion.settings.enabled() || !Spread.settings.enabled() || (apostle ? !settings.congregations() : !settings.missions()))
        {
            return Check.no(Failure.OFF, null);
        }
        if (sender == null || sender.ended())
        {
            return Check.no(Failure.ENDED, null);
        }
        final ReligionRecord.State st = state.religion.state(sender.id);
        final String tradition = st == null ? null : st.religion;
        if (tradition == null || !content.traditions.containsKey(tradition))
        {
            return Check.no(Failure.NO_RELIGION, tradition);
        }
        if (row(content, sender, tradition, apostle) == null)
        {
            return Check.no(Failure.NO_ROW, tradition);
        }
        final Nation host = target == null ? null : state.nation(target.nation);
        if (target == null || host == null || host.ended() || !state.settlements.containsKey(target.id) || target.state == SettlementState.RUIN)
        {
            return Check.no(Failure.UNKNOWN_TARGET, tradition);
        }
        final boolean own = sender.id.equals(host.id);
        // Phase 4b (design 19.6): a settlement the sender occupies in a war counts as its own for the scope ("own and newly
        // conquered", 6.1) and for the war, standing and ban checks (the sender holds it; its own policy applies there).
        final boolean held = !own && sender.id.equals(Conquests.holder(state, target));
        final boolean ownScope = SCOPE_OWN.equals(content.traditions.get(tradition).scope);
        if (ownScope && !own && !held)
        {
            return Check.no(Failure.SCOPE, tradition);
        }
        if (!ownScope && own)
        {
            return Check.no(Failure.OWN_TOWN, tradition);
        }
        if (!own && !held)
        {
            if (Wars.atWar(state, sender.id, host.id))
            {
                return Check.no(Failure.AT_WAR, tradition);
            }
            final Relation r = state.relation(sender.id, host.id);
            if (r != null && Relations.standing(r, day) == Standing.HOSTILE)
            {
                return Check.no(Failure.HOSTILE, tradition);
            }
            final ReligionRecord.State hs = state.religion.state(host.id);
            if (hs != null && Spread.policy(hs.policy, hs.religion, tradition, hs.religion) <= 0)
            {
                return Check.no(Failure.BANNED, tradition);
            }
        }
        final ReligionRecord.Town town = state.religion.town(target.id);
        final int people = town == null ? 0 : Composition.total(town.counts);
        final int holders = town == null ? 0 : town.counts.getOrDefault(tradition, 0);
        if (people <= 0 || holders >= people)
        {
            return Check.no(Failure.NOTHING_TO_DO, tradition);
        }
        return new Check(null, tradition, null);
    }

    /** Whether {@code sender} may send a mission to {@code target} today (design 6.2), and from which of its towns. */
    public static Check mission(final WorldState state, final Content content, final Nation sender, final Settlement target,
                                final Map<String, List<ReligionDay.Temple>> temples, final long day)
    {
        final Check c = common(state, content, sender, target, false, day);
        if (!c.ok())
        {
            return c;
        }
        final Map<String, Integer> free = freeMissionaries(state, sender, temples, day);
        if (free.isEmpty())
        {
            return Check.no(Failure.NO_SLOT, c.tradition());
        }
        if (sender.gov != null && sender.gov.influence < settings.missionInfluence())
        {
            return Check.no(Failure.INFLUENCE, c.tradition());
        }
        // The nearest town with a free missionary sends it.
        String from = null;
        double best = Double.MAX_VALUE;
        for (final String id : free.keySet())
        {
            final Settlement s = state.settlements.get(id);
            final double d = s == null ? Double.MAX_VALUE : dist2(s, target);
            if (from == null || d < best)
            {
                from = id;
                best = d;
            }
        }
        return new Check(null, c.tradition(), from);
    }

    /** Sends the mission {@link #mission} allowed: pays the Influence and records it. Null when refused. */
    public static ReligionRecord.Mission send(final WorldState state, final Content content, final Nation sender, final Settlement target,
                                              final Map<String, List<ReligionDay.Temple>> temples, final long day)
    {
        final Check c = mission(state, content, sender, target, temples, day);
        if (!c.ok())
        {
            return null;
        }
        if (sender.gov != null)
        {
            sender.gov.influence = MathUtil.round2(sender.gov.influence - settings.missionInfluence());
        }
        final ReligionRecord.Mission m = new ReligionRecord.Mission();
        m.id = "rm" + state.religion.nextId++;
        m.tradition = c.tradition();
        m.faction = sender.id;
        m.from = c.from();
        m.target = target.id;
        m.start = day;
        m.end = day + Math.max(1, settings.missionDays());
        state.religion.missions.add(m);
        return m;
    }

    /** Whether {@code sender} may found a congregation in {@code target} today (design 6.2). */
    public static Check congregation(final WorldState state, final Content content, final Nation sender, final Settlement target,
                                     final Map<String, List<ReligionDay.Temple>> temples, final long day)
    {
        final Check c = common(state, content, sender, target, true, day);
        if (!c.ok())
        {
            return c;
        }
        for (final ReligionRecord.Congregation g : state.religion.congregations)
        {
            if (target.id.equals(g.settlement) && c.tradition().equals(g.tradition))
            {
                return Check.no(Failure.EXISTS, c.tradition());
            }
        }
        final ReligionRecord.State hostState = state.religion.state(target.nation);
        if (!sender.id.equals(target.nation) && hostState != null && c.tradition().equals(hostState.religion))
        {
            // A congregation is founded abroad among people of another state religion (design 6.2); day() closes one that
            // finds itself under its own tradition.
            return Check.no(Failure.HOST_RELIGION, c.tradition());
        }
        final ReligionRecord.Town town = state.religion.town(target.id);
        final int people = Composition.total(town.counts);
        if (town.counts.getOrDefault(c.tradition(), 0) < CONGREGATION_SHARE * people)
        {
            return Check.no(Failure.SHARE, c.tradition());
        }
        if (freeApostles(state, sender, temples) <= 0)
        {
            return Check.no(Failure.NO_SLOT, c.tradition());
        }
        if (sender.gov != null && sender.gov.influence < settings.congregationInfluence())
        {
            return Check.no(Failure.INFLUENCE, c.tradition());
        }
        if (Treasury.funds(state, sender, day) < settings.congregationEmeralds())
        {
            return Check.no(Failure.FUNDS, c.tradition());
        }
        return c;
    }

    /** Founds the congregation {@link #congregation} allowed: pays Influence and emeralds and records it. Null when refused. */
    public static ReligionRecord.Congregation found(final WorldState state, final Content content, final Nation sender, final Settlement target,
                                                    final Map<String, List<ReligionDay.Temple>> temples, final long day)
    {
        final Check c = congregation(state, content, sender, target, temples, day);
        if (!c.ok())
        {
            return null;
        }
        if (sender.gov != null)
        {
            sender.gov.influence = MathUtil.round2(sender.gov.influence - settings.congregationInfluence());
        }
        Treasury.spend(state, sender, settings.congregationEmeralds(), day, Category.RELIGION);
        final ReligionRecord.Congregation g = new ReligionRecord.Congregation();
        g.id = "rc" + state.religion.nextId++;
        g.tradition = c.tradition();
        g.faction = sender.id;
        g.settlement = target.id;
        g.day = day;
        state.religion.congregations.add(g);
        return g;
    }

    /**
     * Channel strength from missions and congregations (design 7.1), by settlement and tradition: K_m = 1 - 0.5^n for n
     * missions of the tradition there today, plus K_g = 0.5 for its congregation.
     */
    public static Map<String, Map<String, Double>> channels(final ReligionRecord rec, final long day)
    {
        final Settings set = settings;
        final Map<String, Map<String, Integer>> n = new HashMap<>();
        for (final ReligionRecord.Mission m : rec.missions)
        {
            if (set.missions() && m.start <= day && day < m.end)
            {
                n.computeIfAbsent(m.target, k -> new TreeMap<>()).merge(m.tradition, 1, Integer::sum);
            }
        }
        final Map<String, Map<String, Double>> out = new HashMap<>();
        n.forEach((s, byT) -> byT.forEach((t, k) -> out.computeIfAbsent(s, x -> new TreeMap<>()).put(t, 1 - Math.pow(0.5, k))));
        for (final ReligionRecord.Congregation g : rec.congregations)
        {
            if (set.congregations())
            {
                out.computeIfAbsent(g.settlement, x -> new TreeMap<>()).merge(g.tradition, K_CONGREGATION, Double::sum);
            }
        }
        return out;
    }

    /** Missionaries of each settlement who are out today (their temple counts that many clergy fewer, D-R38). */
    public static Map<String, Integer> away(final ReligionRecord rec, final long day)
    {
        final Map<String, Integer> out = new HashMap<>();
        for (final ReligionRecord.Mission m : rec.missions)
        {
            if (settings.missions() && m.start <= day && day < m.end && m.from != null)
            {
                out.merge(m.from, 1, Integer::sum);
            }
        }
        return out;
    }

    /** The temples with {@code away} clergy taken out, from the highest level down (a temple never goes below 0). */
    public static List<ReligionDay.Temple> lessAway(final List<ReligionDay.Temple> temples, final int away)
    {
        if (away <= 0 || temples == null || temples.isEmpty())
        {
            return temples;
        }
        final List<ReligionDay.Temple> sorted = new ArrayList<>(temples);
        sorted.sort((a, b) -> Integer.compare(b.level(), a.level()));
        final List<ReligionDay.Temple> out = new ArrayList<>();
        int left = away;
        for (final ReligionDay.Temple t : sorted)
        {
            final int take = Math.min(left, t.clergy());
            left -= take;
            out.add(new ReligionDay.Temple(t.level(), t.clergy() - take));
        }
        return out;
    }

    /**
     * The daily step, before conversion (D-R38): ends missions whose days are over, closes congregations whose town or
     * founder is gone, whose host bans them or holds their tradition as its state religion, and lets AI factions send
     * missions and found congregations on their review days (once a day: a second run on the same day sends nobody).
     */
    public static Day day(final WorldState state, final Content content, final Map<String, List<ReligionDay.Temple>> temples, final long day)
    {
        final ReligionRecord rec = state.religion;
        final int before = rec.missions.size();
        rec.missions.removeIf(m -> m.end <= day || !state.settlements.containsKey(m.target) || state.nation(m.faction) == null
            || state.nation(m.faction).ended());
        final int ended = before - rec.missions.size();
        final int had = rec.congregations.size();
        final List<ReligionRecord.Incident> incidents = new ArrayList<>();
        rec.congregations.removeIf(g -> {
            final Settlement s = state.settlements.get(g.settlement);
            final Nation founder = state.nation(g.faction);
            if (s == null || founder == null || founder.ended())
            {
                return true;
            }
            // A congregation inside a faction whose state religion it is, is no longer a congregation abroad.
            final ReligionRecord.State host = rec.state(s.nation);
            if (host != null && g.tradition.equals(host.religion) && !g.faction.equals(s.nation))
            {
                return true;
            }
            if (Spread.policy(host == null ? null : host.policy, host == null ? null : host.religion, g.tradition,
                host == null ? null : host.religion) <= 0)
            {
                // Phase 5a (design 8.4): the host's policy closed it: an incident.
                final ReligionRecord.Incident i = FaithRelations.incident(state, FaithRelations.CONGREGATION_CLOSED, g.faction, s.nation,
                    s.id, day);
                if (i != null)
                {
                    incidents.add(i);
                }
                return true;
            }
            return false;
        });
        final int closed = had - rec.congregations.size();
        if (!Religion.settings.enabled() || !Spread.settings.enabled() || rec.missionsDay == day)
        {
            return new Day(List.of(), List.of(), ended, closed, incidents);
        }
        rec.missionsDay = day;
        final List<ReligionRecord.Mission> sent = new ArrayList<>();
        final List<ReligionRecord.Congregation> founded = new ArrayList<>();
        final Settings set = settings;
        for (final Nation n : new TreeMap<>(state.nations).values())
        {
            if (n.ended() || !n.isAi() || !reviewDay(n, day, set))
            {
                continue;
            }
            if (set.missions() && sends(content, state, n, false))
            {
                final Map<String, Integer> free = freeMissionaries(state, n, temples, day);
                int slots = 0;
                for (final int v : free.values())
                {
                    slots += v;
                }
                if (slots > 0 && wants(content, n, slots))
                {
                    boolean refused = false;
                    for (final Settlement target : targets(state, n, set))
                    {
                        // Phase 5a (design 8.4): the first town that turns the missionary away (it bans the religion, or
                        // its holder is Hostile) is an incident, once a review and once in 60 days a pair.
                        final Failure f = mission(state, content, n, target, temples, day).failure();
                        if (f != null)
                        {
                            if (!refused && refuses(f))
                            {
                                refused = true;
                                final ReligionRecord.Incident i = FaithRelations.refused(state, n.id, target.nation, target.id, day);
                                if (i != null)
                                {
                                    incidents.add(i);
                                }
                            }
                            continue;
                        }
                        final ReligionRecord.Mission m = send(state, content, n, target, temples, day);
                        if (m != null)
                        {
                            sent.add(m);
                            break;
                        }
                    }
                }
            }
            if (set.congregations() && sends(content, state, n, true) && wants(content, n, freeApostles(state, n, temples)))
            {
                for (final Settlement target : targets(state, n, set))
                {
                    final ReligionRecord.Congregation g = found(state, content, n, target, temples, day);
                    if (g != null)
                    {
                        founded.add(g);
                        break;
                    }
                }
            }
        }
        return new Day(sent, founded, ended, closed, incidents);
    }

    /** Design 8.4: the failures that mean the target turned the missionary away ({@code mission_refused}). */
    public static boolean refuses(final Failure f)
    {
        return f == Failure.BANNED || f == Failure.HOSTILE;
    }

    /**
     * Design 6.2: an AI faction acts when the goal weight of {@code send_missionaries} times its free slots passes 1 (read
     * as more than 1, D-R38): without a goal it needs two free slots; a faith-spreading goal (weight 2) acts with one.
     */
    static boolean wants(final Content content, final Nation n, final int free)
    {
        return free > 0 && Goals.action(content, n, ACTION) * free > 1;
    }

    /** An AI faction's review day: every {@code reviewDays}, offset by its id so they do not all review at once. */
    static boolean reviewDay(final Nation n, final long day, final Settings set)
    {
        final int every = Math.max(1, set.reviewDays());
        return Math.floorMod(day + n.id.hashCode(), every) == 0;
    }

    /** Settlements within {@code aiRadius} blocks of one of the faction's towns, nearest first (own towns too, for dervishes). */
    static List<Settlement> targets(final WorldState state, final Nation n, final Settings set)
    {
        final List<Settlement> own = Factions.holdings(state, n);
        final double r2 = set.aiRadius() * set.aiRadius();
        final Map<Settlement, Double> near = new LinkedHashMap<>();
        for (final Settlement s : new TreeMap<>(state.settlements).values())
        {
            final Nation host = state.nation(s.nation);
            if (host == null || host.ended() || s.state == SettlementState.RUIN)
            {
                continue;
            }
            // Spec 10 promises (overhaul design 8.10): an AI faction keeps its promise to send no missionaries there.
            if (com.aexm.colonynations.overhaul.diplomacy.Promises.withholds(state, n.id, host.id))
            {
                continue;
            }
            double best = Double.MAX_VALUE;
            for (final Settlement o : own)
            {
                if (o.dimension != null && o.dimension.equals(s.dimension))
                {
                    best = Math.min(best, dist2(o, s));
                }
            }
            if (best <= r2)
            {
                near.put(s, best);
            }
        }
        final List<Settlement> out = new ArrayList<>(near.keySet());
        out.sort((a, b) -> {
            final int c = Double.compare(near.get(a), near.get(b));
            return c != 0 ? c : a.id.compareTo(b.id);
        });
        return out;
    }

    private static double dist2(final Settlement a, final Settlement b)
    {
        final double dx = a.x - b.x;
        final double dz = a.z - b.z;
        return dx * dx + dz * dz;
    }
}
