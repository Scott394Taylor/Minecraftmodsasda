package com.aexm.colonynations.religion;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Policies;
import com.aexm.colonynations.government.Reforms;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Religion Phase 5a part 2 (spec 07 section 4.1; docs/religion/design.md sections 9.4 and 21): how a faction's state
 * religion changes besides its government. Pure Java (unit-tested in {@code HolyWarTest}).
 * <ul>
 *   <li><b>Player reform</b> (9.4): {@link Settings#reformInfluence} (60) Influence, put to the leader or council as a
 *       reform ({@code Policies.approval(content, n, null)}); turned down, half comes back and no reform is heard for
 *       {@link Reforms#PLAYER_COOLDOWN} days. Passed: a {@link Reforms#TRANSITION_DAYS} (20) day transition with
 *       {@link #TRANSITION_STABILITY} (-20) on the Stability target, then the new state religion, Legitimacy
 *       {@link Reforms#NEW_ORDER_LEGITIMACY} (-10) and the policy reset to the government's default.</li>
 *   <li><b>The Jarldom's conversion</b> (9.4; F74, F87, F88): an AI Jarldom that still holds its government's religion and
 *       has a relation with a standing Latin Christian faction converts on its review day with chance
 *       {@link #JARLDOM_CHANCE} (0.02), twice that while such a faction has a mission or congregation in its towns. The
 *       ruler leads it; private old rites stay tolerated (toleration, F74). Other AI factions do not change religion.</li>
 * </ul>
 * The people do not change faith with the ruler: they convert over time (section 7), and the Stability term of section
 * 3.3 falls with the share that follows the new state religion.
 */
public final class StateReligions
{
    public static final double TRANSITION_STABILITY = -20;
    public static final int TRANSITION_DAYS = Reforms.TRANSITION_DAYS;
    public static final double NEW_ORDER_LEGITIMACY = Reforms.NEW_ORDER_LEGITIMACY;
    public static final int REJECT_COOLDOWN = Reforms.PLAYER_COOLDOWN;
    public static final String JARLDOM = "jarldom";
    public static final String NORSE = "norse";
    public static final String LATIN = "latin_christianity";
    public static final double JARLDOM_CHANCE = 0.02;
    public static final double MISSION_FACTOR = 2;
    /** Faction history {@code colonynations.faction.history.religion} kinds ({@code colonynations.religion.change.<kind>}). */
    public static final String PROPOSED = "proposed";
    public static final String REJECTED = "rejected";
    public static final String REFORMED = "reformed";
    public static final String CONVERTED = "converted";
    public static final String ABANDONED = "abandoned";

    /** {@code reform}: the player's reform; {@code jarldom}: the Jarldom's conversion event; {@code reformInfluence}: its cost. */
    public record Settings(boolean reform, boolean jarldom, double reformInfluence)
    {
        public static Settings defaults()
        {
            return new Settings(true, true, 60);
        }
    }

    public static volatile Settings settings = Settings.defaults();

    public enum Failure
    {
        OFF,
        ENDED,
        NOT_PLAYER,
        NO_GOVERNMENT,
        UNKNOWN,
        ALREADY,
        PENDING,
        COOLDOWN,
        INFLUENCE;

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** {@code failure} null when the reform was put; then {@code outcome} is decreed, adopted or rejected. */
    public record Result(Failure failure, ReligionPolicies.Outcome outcome, double approval)
    {
        static Result no(final Failure f)
        {
            return new Result(f, null, 0);
        }

        public boolean passed()
        {
            return outcome == ReligionPolicies.Outcome.DECREED || outcome == ReligionPolicies.Outcome.ADOPTED;
        }
    }

    private StateReligions()
    {
    }

    public static void reset()
    {
        settings = Settings.defaults();
    }

    /** Why {@code n} may not put a reform to {@code tradition} today, or null. */
    public static Failure check(final Content content, final Nation n, final ReligionRecord.State st, final String tradition, final long day)
    {
        if (!settings.reform() || !Religion.settings.enabled())
        {
            return Failure.OFF;
        }
        if (n == null || n.ended() || st == null)
        {
            return Failure.ENDED;
        }
        if (n.isAi())
        {
            return Failure.NOT_PLAYER;
        }
        if (n.gov == null)
        {
            return Failure.NO_GOVERNMENT;
        }
        if (tradition == null || !content.traditions.containsKey(tradition))
        {
            return Failure.UNKNOWN;
        }
        if (tradition.equals(st.religion))
        {
            return Failure.ALREADY;
        }
        if (st.reformTo != null)
        {
            return Failure.PENDING;
        }
        if (st.reformCooldown > day)
        {
            return Failure.COOLDOWN;
        }
        if (n.gov.influence < settings.reformInfluence())
        {
            return Failure.INFLUENCE;
        }
        return null;
    }

    /** The leader's or council's chance to pass a reform (1 = a decree). */
    public static double approval(final Content content, final Nation n)
    {
        return n == null || n.gov == null ? 0 : Policies.approval(content, n, null);
    }

    /**
     * Puts the reform to the leader or council: pays, then {@code draw} (0..1) below the approval passes it and the
     * transition starts. Turned down, half the Influence comes back and the cooldown starts.
     */
    public static Result reform(final Content content, final Nation n, final ReligionRecord.State st, final String tradition, final long day,
                                final double draw)
    {
        final Failure f = check(content, n, st, tradition, day);
        if (f != null)
        {
            return Result.no(f);
        }
        final double cost = settings.reformInfluence();
        final double approval = approval(content, n);
        n.gov.influence = MathUtil.round2(n.gov.influence - cost);
        if (approval < 1 && draw >= approval)
        {
            n.gov.influence = MathUtil.round2(n.gov.influence + cost / 2);
            st.reformCooldown = day + REJECT_COOLDOWN;
            Factions.record(n, day, FactionEvent.RELIGION, tradition, REJECTED);
            return new Result(null, ReligionPolicies.Outcome.REJECTED, approval);
        }
        st.reformTo = tradition;
        st.reformStart = day;
        st.reformEnd = day + TRANSITION_DAYS;
        st.reformCooldown = -1;
        Factions.record(n, day, FactionEvent.RELIGION, tradition, PROPOSED);
        return new Result(null, approval >= 1 ? ReligionPolicies.Outcome.DECREED : ReligionPolicies.Outcome.ADOPTED, approval);
    }

    /** The Stability target term of a running transition (design 9.4), 0 otherwise. */
    public static double transitionStability(final ReligionRecord.State st, final long day)
    {
        return st != null && st.reformTo != null && st.reformStart <= day && day < st.reformEnd ? TRANSITION_STABILITY : 0;
    }

    /**
     * One day, after the state religions follow their governments: finishes the transitions that end today and rolls the
     * Jarldom's conversion. Returns the state religions that changed.
     */
    public static List<ReligionDay.Change> day(final WorldState state, final Content content, final long day)
    {
        final List<ReligionDay.Change> out = new ArrayList<>();
        final ReligionRecord rec = state.religion;
        for (final Nation n : new TreeMap<>(state.nations).values())
        {
            final ReligionRecord.State st = rec.state(n.id);
            if (st == null)
            {
                continue;
            }
            if (st.reformTo != null)
            {
                final ReligionDay.Change c = finish(content, n, st, day);
                if (c != null)
                {
                    out.add(c);
                }
                continue;
            }
            if (!n.ended() && n.isAi() && JARLDOM.equals(n.government) && settings.jarldom())
            {
                final ReligionDay.Change c = jarldom(state, content, n, st, day);
                if (c != null)
                {
                    out.add(c);
                }
            }
        }
        return out;
    }

    private static ReligionDay.Change finish(final Content content, final Nation n, final ReligionRecord.State st, final long day)
    {
        if (n.ended() || !settings.reform() || !content.traditions.containsKey(st.reformTo))
        {
            // Off, ended, or the tradition left the data: the reform is dropped.
            if (!n.ended())
            {
                Factions.record(n, day, FactionEvent.RELIGION, st.reformTo, ABANDONED);
            }
            clearReform(st);
            return null;
        }
        if (day < st.reformEnd)
        {
            return null;
        }
        final String from = st.religion;
        final String to = st.reformTo;
        clearReform(st);
        if (to.equals(from))
        {
            return null;
        }
        change(n, st, to, day);
        if (n.gov != null)
        {
            GovStats.shock(n.gov, "legitimacy", NEW_ORDER_LEGITIMACY);
        }
        Factions.record(n, day, FactionEvent.RELIGION, to, REFORMED);
        return new ReligionDay.Change(n.id, from, to);
    }

    private static void clearReform(final ReligionRecord.State st)
    {
        st.reformTo = null;
        st.reformStart = -1;
        st.reformEnd = -1;
    }

    /** The Jarldom's ruler-led conversion (design 9.4): review day, contact with a Latin faction, chance 0.02 (x2 with its mission). */
    static ReligionDay.Change jarldom(final WorldState state, final Content content, final Nation n, final ReligionRecord.State st, final long day)
    {
        if (!NORSE.equals(st.religion) || st.chosen || !content.traditions.containsKey(LATIN) || !Missions.reviewDay(n, day, Missions.settings))
        {
            return null;
        }
        final double p = jarldomChance(state, n, day);
        if (p <= 0 || Religion.unit(n.id + "|jarldom_conversion|" + day) >= p)
        {
            return null;
        }
        final String from = st.religion;
        change(n, st, LATIN, day);
        Factions.record(n, day, FactionEvent.RELIGION, LATIN, CONVERTED);
        return new ReligionDay.Change(n.id, from, LATIN);
    }

    /** Today's chance of the Jarldom's conversion: 0 without a relation with a standing Latin faction. */
    public static double jarldomChance(final WorldState state, final Nation n, final long day)
    {
        double p = 0;
        for (final Nation j : state.nations.values())
        {
            if (j == n || j.ended() || state.relation(n.id, j.id) == null)
            {
                continue;
            }
            final ReligionRecord.State sj = state.religion.state(j.id);
            if (sj == null || !LATIN.equals(sj.religion))
            {
                continue;
            }
            p = Math.max(p, missionIn(state, j.id, n.id, day) ? JARLDOM_CHANCE * MISSION_FACTOR : JARLDOM_CHANCE);
        }
        return p;
    }

    /** Whether {@code sender} has a mission or congregation of Latin Christianity in a settlement of {@code host} today. */
    private static boolean missionIn(final WorldState state, final String sender, final String host, final long day)
    {
        for (final ReligionRecord.Mission m : state.religion.missions)
        {
            if (sender.equals(m.faction) && LATIN.equals(m.tradition) && m.start <= day && day < m.end && heldBy(state, m.target, host))
            {
                return true;
            }
        }
        for (final ReligionRecord.Congregation g : state.religion.congregations)
        {
            if (sender.equals(g.faction) && LATIN.equals(g.tradition) && heldBy(state, g.settlement, host))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean heldBy(final WorldState state, final String settlement, final String faction)
    {
        final Settlement s = state.settlements.get(settlement);
        return s != null && faction.equals(s.nation);
    }

    /** The state religion becomes {@code to}: chosen (it no longer follows the government), the policy reset (design 9.4). */
    private static void change(final Nation n, final ReligionRecord.State st, final String to, final long day)
    {
        st.religion = to;
        st.chosen = true;
        st.policy = Religion.defaultPolicy(n.government);
        st.changedDay = day;
    }
}
