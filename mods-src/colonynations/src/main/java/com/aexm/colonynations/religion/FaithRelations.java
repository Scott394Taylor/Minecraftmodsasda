package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.LeaderTraitDef;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Religion Phase 5a part 1 (spec 07 sections 4.4 and 5; docs/religion/design.md sections 8.1, 8.2, 8.4 and 20): what
 * religion does between factions. Pure Java (unit-tested in {@code FrictionTest}).
 * <pre>
 *   shared faith  opinion modifier moving toward +10 by 0.5 a day between factions of one state religion; fades otherwise
 *   friction      f = F_type x (1 + 0.5 x [a mission or congregation between them]) for factions in contact (a shared
 *                 border or a mission or congregation between them); F_type 1.0 for two different universalizing
 *                 religions, 0.4 for a universalizing and an ethnic or mixed one, 0 for two ethnic ones
 *                 opinion modifier moving toward -8 f + the pious leaders' otherFaithOpinion by 0.5 a day
 *   treaty value  +5 between factions of one state religion (AI treaty answers)
 *   incidents     mission_refused, congregation_closed, festival_dispute: opinion -10 both ways (fading over 60 days),
 *                 kept 120 days for the religious casus belli of Phase 5a part 2
 * </pre>
 * The friction of each pair in contact is kept in {@code ReligionRecord.friction} for the threat intent of spec 04
 * ({@code ThreatDay}: min(1, f)).
 */
public final class FaithRelations
{
    public static final String SHARED_FAITH = "colonynations.modifier.shared_faith";
    public static final String FRICTION = "colonynations.modifier.religious_friction";
    public static final String INCIDENT = "colonynations.modifier.religious_incident";
    public static final double SHARED_TARGET = 10;
    public static final double RATE = 0.5;
    public static final double FRICTION_OPINION = -8;
    public static final double F_UNIVERSAL = 1.0;
    public static final double F_MIXED = 0.4;
    public static final double MISSION_EXTRA = 0.5;
    public static final double TREATY_VALUE = 5;
    public static final double INCIDENT_OPINION = -10;
    public static final int INCIDENT_FADE_DAYS = 60;
    public static final int INCIDENT_STACK = 3;
    /** Design 8.3: an incident counts for the religious casus belli this many days. */
    public static final int INCIDENT_MEMORY = 120;
    /** Design 8.4: a festival dispute between border towns of two universalizing religions, chance a festival day. */
    public static final double FESTIVAL_DISPUTE = 0.01;
    /** Leader trait key (government.py: {@code pious_leader} drawback -5) added to the friction target toward other faiths. */
    public static final String OTHER_FAITH_OPINION = "otherFaithOpinion";

    public static final String MISSION_REFUSED = "mission_refused";
    public static final String CONGREGATION_CLOSED = "congregation_closed";
    public static final String FESTIVAL_DISPUTE_KIND = "festival_dispute";
    public static final List<String> KINDS = List.of(MISSION_REFUSED, CONGREGATION_CLOSED, FESTIVAL_DISPUTE_KIND);

    /** {@code enabled}: off, no modifier, friction, treaty value or incident (existing modifiers fade). */
    public record Settings(boolean enabled)
    {
        public static Settings defaults()
        {
            return new Settings(true);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    private FaithRelations()
    {
    }

    public static void reset()
    {
        settings = Settings.defaults();
    }

    /** F_type of design 8.2 for two state religions (0 when either is missing or they are the same). */
    public static double fType(final Content content, final String a, final String b)
    {
        if (a == null || b == null || a.equals(b))
        {
            return 0;
        }
        final TraditionDef ta = content.traditions.get(a);
        final TraditionDef tb = content.traditions.get(b);
        if (ta == null || tb == null)
        {
            return 0;
        }
        final boolean ua = TraditionDef.UNIVERSALIZING.equals(ta.type);
        final boolean ub = TraditionDef.UNIVERSALIZING.equals(tb.type);
        if (ua && ub)
        {
            return F_UNIVERSAL;
        }
        return ua || ub ? F_MIXED : 0;
    }

    /** f of design 8.2 for two factions in contact ({@code missions}: a mission or congregation between them). */
    public static double friction(final Content content, final String a, final String b, final boolean missions)
    {
        return fType(content, a, b) * (1 + (missions ? MISSION_EXTRA : 0));
    }

    /** Whether either faction has a mission or congregation in the other's settlements today. */
    public static boolean missionsBetween(final WorldState state, final String x, final String y, final long day)
    {
        return x != null && y != null && missionPairs(state, day).contains(Relation.key(x, y));
    }

    /** Relation keys of the pairs with a mission or congregation between them today (one pass a day). */
    static Set<String> missionPairs(final WorldState state, final long day)
    {
        final ReligionRecord rec = state.religion;
        final Set<String> out = new HashSet<>();
        for (final ReligionRecord.Mission m : rec.missions)
        {
            if (m.start <= day && day < m.end)
            {
                pair(state, m.faction, m.target, out);
            }
        }
        for (final ReligionRecord.Congregation g : rec.congregations)
        {
            pair(state, g.faction, g.settlement, out);
        }
        return out;
    }

    private static void pair(final WorldState state, final String faction, final String settlement, final Set<String> out)
    {
        final Settlement s = state.settlements.get(settlement);
        if (faction != null && s != null && s.nation != null && !faction.equals(s.nation))
        {
            out.add(Relation.key(faction, s.nation));
        }
    }

    /** The pious leader's {@code otherFaithOpinion} (a drawback, negative), summed over {@code n}'s leader traits. */
    public static double otherFaithOpinion(final Content content, final Nation n)
    {
        double v = 0;
        if (n == null || n.gov == null || n.gov.leaderTraits == null)
        {
            return 0;
        }
        for (final String id : n.gov.leaderTraits)
        {
            final LeaderTraitDef t = content.leaderTraits.get(id);
            if (t != null)
            {
                v += t.benefits.getOrDefault(OTHER_FAITH_OPINION, 0.0) + t.drawbacks.getOrDefault(OTHER_FAITH_OPINION, 0.0);
            }
        }
        return v;
    }

    /** Design 8.1: +5 to a treaty's value between factions of one state religion (0 while relations are off). */
    public static double treatyValue(final WorldState state, final Nation evaluator, final Nation other)
    {
        if (!settings.enabled() || !Religion.settings.enabled() || state == null || evaluator == null || other == null)
        {
            return 0;
        }
        final ReligionRecord.State a = state.religion.state(evaluator.id);
        final ReligionRecord.State b = state.religion.state(other.id);
        return a != null && b != null && a.religion != null && a.religion.equals(b.religion) ? TREATY_VALUE : 0;
    }

    /** Today's f between two factions (0 when not in contact or relations are off), for the threat intent. */
    public static double friction(final WorldState state, final String x, final String y)
    {
        if (!settings.enabled() || state == null || x == null || y == null)
        {
            return 0;
        }
        return state.religion.friction.getOrDefault(Relation.key(x, y), 0.0);
    }

    /** Whether the two factions' state religions are known and differ (Goals' {@code other_religion}). */
    public static boolean differ(final WorldState state, final Nation x, final Nation y)
    {
        if (!Religion.settings.enabled() || x == null || y == null)
        {
            return false;
        }
        final ReligionRecord.State a = state.religion.state(x.id);
        final ReligionRecord.State b = state.religion.state(y.id);
        return a != null && b != null && a.religion != null && b.religion != null && !a.religion.equals(b.religion);
    }

    /**
     * Records an incident (design 8.4): opinion -10 both ways, fading over {@link #INCIDENT_FADE_DAYS} (at most
     * {@link #INCIDENT_STACK} at once), kept {@link #INCIDENT_MEMORY} days. Null while relations are off.
     */
    public static ReligionRecord.Incident incident(final WorldState state, final String kind, final String x, final String y,
                                                   final String settlement, final long day)
    {
        if (!settings.enabled() || x == null || y == null || x.equals(y))
        {
            return null;
        }
        final Relation r = state.relationOrCreate(x, y);
        Relations.stackModifier(r, new OpinionModifier(INCIDENT, INCIDENT_OPINION, day, day + INCIDENT_FADE_DAYS, OpinionModifier.Mode.DECAY),
            INCIDENT_STACK);
        final ReligionRecord.Incident i = new ReligionRecord.Incident();
        i.kind = kind;
        i.a = x;
        i.b = y;
        i.settlement = settlement;
        i.day = day;
        state.religion.incidents.add(i);
        return i;
    }

    /**
     * Design 8.4 {@code mission_refused}: {@code sender}'s missionary was turned away from {@code settlement} of faction
     * {@code holder}. At most one such incident a pair every {@link #INCIDENT_FADE_DAYS} days, so a standing ban does
     * not keep the pair at the incident cap (D-R40). Null when none is recorded.
     */
    public static ReligionRecord.Incident refused(final WorldState state, final String sender, final String holder, final String settlement,
                                                  final long day)
    {
        if (sender == null || holder == null || recent(state, MISSION_REFUSED, sender, holder, day, INCIDENT_FADE_DAYS))
        {
            return null;
        }
        return incident(state, MISSION_REFUSED, sender, holder, settlement, day);
    }

    /** Whether {@code x} and {@code y} had an incident of {@code kind} (null: any) in the last {@code within} days. */
    public static boolean recent(final WorldState state, final String kind, final String x, final String y, final long day, final int within)
    {
        for (final ReligionRecord.Incident i : state.religion.incidents)
        {
            if ((kind == null || kind.equals(i.kind)) && day - i.day < within
                && (x.equals(i.a) && y.equals(i.b) || x.equals(i.b) && y.equals(i.a)))
            {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code x} and {@code y} had a religious incident in the last {@link #INCIDENT_MEMORY} days (design 8.3). */
    public static boolean recentIncident(final WorldState state, final String x, final String y, final long day)
    {
        return recent(state, null, x, y, day, INCIDENT_MEMORY);
    }

    /**
     * One day (after composition and conversion): the shared-faith and friction modifiers on every relation, today's f
     * of each pair in contact, and festival disputes between bordering factions. {@code borders} says whether two factions
     * share a border (null: none known). Returns the incidents rolled today (festival disputes; the missions step adds
     * its own to the record).
     */
    public static List<ReligionRecord.Incident> day(final WorldState state, final Content content, final BiPredicate<String, String> borders,
                                                    final long day)
    {
        return day(state, content, borders, day, Religion.settings.enabled());
    }

    /** {@code religion}: whether the Religion module runs today (off: every modifier fades and nothing is rolled). */
    public static List<ReligionRecord.Incident> day(final WorldState state, final Content content, final BiPredicate<String, String> borders,
                                                    final long day, final boolean religion)
    {
        final ReligionRecord rec = state.religion;
        rec.incidents.removeIf(i -> day - i.day >= INCIDENT_MEMORY);
        rec.friction.clear();
        final List<ReligionRecord.Incident> out = new ArrayList<>();
        final boolean on = settings.enabled() && religion;
        final Set<String> festival = new HashSet<>();
        final Set<String> missionPairs = on ? missionPairs(state, day) : Set.of();
        if (on)
        {
            for (final Map.Entry<String, ReligionRecord.State> e : rec.states.entrySet())
            {
                if (festivalToday(content, e.getValue()))
                {
                    festival.add(e.getKey());
                }
            }
        }
        for (final Relation r : new ArrayList<>(state.relations.values()))
        {
            final Nation x = state.nation(r.a);
            final Nation y = state.nation(r.b);
            final boolean alive = on && x != null && y != null && !x.ended() && !y.ended();
            final ReligionRecord.State sx = alive ? rec.state(x.id) : null;
            final ReligionRecord.State sy = alive ? rec.state(y.id) : null;
            final String ra = sx == null ? null : sx.religion;
            final String rb = sy == null ? null : sy.religion;
            final boolean same = ra != null && ra.equals(rb);
            drift(r, SHARED_FAITH, same ? SHARED_TARGET : 0);
            double target = 0;
            if (ra != null && rb != null && !same)
            {
                final boolean border = borders != null && borders.test(x.id, y.id);
                final boolean missions = missionPairs.contains(r.key());
                // Design 8.2: only factions in contact (a shared border, or a mission or congregation between them).
                final double f = border || missions ? friction(content, ra, rb, missions) : 0;
                if (f > 0)
                {
                    rec.friction.put(r.key(), MathUtil.round2(f));
                }
                // D-R40: the pious leader's otherFaithOpinion (-5, data) adds to the target of a pair in contact.
                target = border || missions ? FRICTION_OPINION * f + otherFaithOpinion(content, x) + otherFaithOpinion(content, y) : 0;
                if (border && (festival.contains(x.id) || festival.contains(y.id)) && fType(content, ra, rb) >= F_UNIVERSAL
                    && Religion.unit(r.key() + "|festival_dispute|" + day) < FESTIVAL_DISPUTE)
                {
                    final ReligionRecord.Incident i = incident(state, FESTIVAL_DISPUTE_KIND, x.id, y.id, null, day);
                    if (i != null)
                    {
                        out.add(i);
                    }
                }
            }
            drift(r, FRICTION, target);
        }
        return out;
    }

    private static boolean festivalToday(final Content content, final ReligionRecord.State st)
    {
        if (st == null || st.today == null)
        {
            return false;
        }
        for (final String id : st.today)
        {
            final com.aexm.colonynations.data.CustomDef c = content.customs.get(id);
            if (c != null && Customs.FESTIVAL.equals(c.kind))
            {
                return true;
            }
        }
        return false;
    }

    /** Moves the modifier {@code reason} toward {@code target} by {@link #RATE}; removes it at 0 with a target of 0. */
    static void drift(final Relation r, final String reason, final double target)
    {
        OpinionModifier m = null;
        for (final OpinionModifier o : r.modifiers)
        {
            if (reason.equals(o.reason))
            {
                m = o;
                break;
            }
        }
        final double now = m == null ? 0 : m.amount;
        if (m == null && target == 0)
        {
            return;
        }
        final double next = MathUtil.round2(now + MathUtil.clamp(target - now, -RATE, RATE));
        if (Math.abs(next) < 1e-9 && target == 0)
        {
            if (m != null)
            {
                r.modifiers.remove(m);
            }
            return;
        }
        if (m == null)
        {
            r.modifiers.add(new OpinionModifier(reason, next, 0, -1, OpinionModifier.Mode.FIXED));
        }
        else
        {
            m.amount = next;
        }
    }

    /** Design 8.1: the bloc input caps here, at the BoP of 3 average co-religionists. */
    public static final double BLOC_MAX = 3;
    /** Design 8.1: a co-religionist counts toward the bloc from this opinion up. */
    public static final double BLOC_OPINION = 25;
    /** Power input id (key {@code diplomacy.latent.ext_religious_bloc}). */
    public static final String BLOC_ID = "religious_bloc";

    /**
     * Design 8.1: the religious bloc of {@code faction}, {@code min(3, sum of BoP_j / 100)} over the other standing factions
     * j of its state religion whose relation's opinion is at least 25 (yesterday's BoP). 0 while relations are off.
     */
    public static double bloc(final WorldState state, final String faction, final long day)
    {
        if (!settings.enabled() || !Religion.settings.enabled() || state == null || faction == null)
        {
            return 0;
        }
        final ReligionRecord.State st = state.religion.state(faction);
        if (st == null || st.religion == null)
        {
            return 0;
        }
        double sum = 0;
        for (final Map.Entry<String, ReligionRecord.State> e : state.religion.states.entrySet())
        {
            final Nation j = state.nation(e.getKey());
            if (j == null || j.ended() || faction.equals(j.id) || !st.religion.equals(e.getValue().religion))
            {
                continue;
            }
            final Relation r = state.relation(faction, j.id);
            final com.aexm.colonynations.power.PowerRecord p = state.power.get(j.id);
            if (r != null && p != null && Relations.opinion(r, day) >= BLOC_OPINION)
            {
                sum += Math.max(0, p.bop);
            }
        }
        return MathUtil.round2(Math.min(BLOC_MAX, sum / 100.0));
    }

    /** Opinion of a modifier (for tests and the command). */
    public static double modifier(final Relation r, final String reason)
    {
        if (r == null)
        {
            return 0;
        }
        double v = 0;
        for (final OpinionModifier o : r.modifiers)
        {
            if (reason.equals(o.reason))
            {
                v += o.amount;
            }
        }
        return v;
    }

    /** Friction per pair, saved for reading; a copy keyed by the relation key. */
    public static Map<String, Double> frictionToday(final WorldState state)
    {
        return new LinkedHashMap<>(state.religion.friction);
    }
}
