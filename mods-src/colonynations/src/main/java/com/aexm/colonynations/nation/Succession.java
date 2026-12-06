package com.aexm.colonynations.nation;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.NameList;
import com.aexm.colonynations.data.TreatyDef;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.GovernmentDay;
import com.aexm.colonynations.government.Successions;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Leader changes (spec B5 #12, Phase 6; docs/15-phase-6.md): "a nation's leader changes (new personality roll;
 * treaties reviewed)".
 * <pre>
 *   chance per day = government.successionChance / government.decisionIntervalDays
 *                    (monarchy 0.008 / 2 = 0.004 a day, one change in 250 days on average; council 0.004 / 5)
 *   new ruler      : a new name from the culture's list, two new personality traits (same roll as at founding)
 *   relations      : every base opinion of the nation is worked out again from the new traits
 *   insight        : what players knew of the old ruler's character is gone (insight above "met" drops to "met")
 *   AI treaties    : the new ruler keeps a treaty with another AI nation only if it would renew it (utility >= -3),
 *                    otherwise it withdraws (no penalty). Treaties with players are reviewed through the
 *                    leader_change event (its default, "wait and see", reviews them), or at once when events are off
 * </pre>
 */
public final class Succession
{
    public static final double KEEP_UTILITY = -3;

    /**
     * A succession: who ruled before, the traits before and after, treaties the new ruler ended, and the outcome of
     * the government's succession rule (Government Phase 2; null for a nation without a government).
     */
    public record Change(Nation nation, String oldLeader, List<String> oldTraits, List<Treaties.Change> ended, String outcome)
    {
    }

    private static final long OUTCOME_SALT = 0x5ECC5L;
    private static final long ELECTION_SALT = 0xE1EC7L;

    private Succession()
    {
    }

    public static double dailyChance(final GovernmentDef gov)
    {
        if (gov == null)
        {
            return 0.01 / 3;
        }
        return Math.max(0, gov.successionChance) / Math.max(1, gov.decisionIntervalDays);
    }

    /** One day: every AI nation rolls; returns the changes. Polis elections every 120 days (the default). */
    public static List<Change> day(final WorldState state, final Content content, final long day, final SplittableRandom rng,
                                   final AiDiplomacy.Settings s)
    {
        return day(state, content, day, rng, s, com.aexm.colonynations.government.GovernmentDay.Settings.defaults().electionDays());
    }

    /**
     * One day: every AI nation rolls for a leader change; a Polis whose generals are due for election holds one
     * (the incumbent is re-elected with {@code Successions.reelection}, otherwise a new leader is elected).
     */
    public static List<Change> day(final WorldState state, final Content content, final long day, final SplittableRandom rng,
                                   final AiDiplomacy.Settings s, final int electionDays)
    {
        final List<Change> out = new ArrayList<>();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (!n.isAi() || n.ended())
            {
                continue;
            }
            if (rng.nextDouble() < dailyChance(content.governments.get(n.government)))
            {
                out.add(succeed(state, content, n, day, rng, s));
            }
            else if (Successions.electionDue(content, n, day, electionDays))
            {
                if (GovernmentDay.rng(n, day, ELECTION_SALT).nextDouble() < Successions.reelection(n.gov))
                {
                    Successions.reelected(n, day);
                }
                else
                {
                    out.add(succeed(state, content, n, day, rng, s));
                }
            }
        }
        return out;
    }

    /** {@code n} gets a new ruler today (also the command {@code /colonynations leader <nation>}). */
    public static Change succeed(final WorldState state, final Content content, final Nation n, final long day, final SplittableRandom rng,
                                 final AiDiplomacy.Settings s)
    {
        return succeed(state, content, n, day, rng, s, null);
    }

    /**
     * As above; {@code forced} (Government Phase 6: a revolution or a coup) replaces the succession rule's outcome,
     * so the new ruler is brought in by force whatever the rule says.
     */
    public static Change succeed(final WorldState state, final Content content, final Nation n, final long day, final SplittableRandom rng,
                                 final AiDiplomacy.Settings s, final Successions.Outcome forced)
    {
        final String old = n.leaderName;
        final List<String> oldTraits = List.copyOf(n.personalities);
        final CultureDef culture = content.cultures.get(n.culture);
        final NameList names = culture == null ? null : content.nameLists.get(culture.names);
        // Government Phase 2: the succession rule decides first (own seed, so the shared rolls below stay the same).
        final Successions.Outcome outcome = forced != null ? forced : n.gov == null || n.government == null ? null
            : Successions.decide(content, n, day, GovernmentDay.rng(n, day, OUTCOME_SALT));
        if (names != null)
        {
            String name = Names.leader(names, rng);
            for (int i = 0; i < 4 && name != null && name.equals(old); i++)
            {
                name = Names.leader(names, rng);
            }
            n.leaderName = name;
        }
        if (outcome != null && outcome.heirName() != null)
        {
            // The heir (or the heir who won the contest) takes the throne; the roll above still happens, so the
            // shared random sequence is the same as before Phase 2.
            n.leaderName = outcome.heirName();
        }
        n.leaderSeed = rng.nextLong();
        n.leaderSince = day;
        n.successions++;
        if (culture != null)
        {
            n.personalities = Founding.twoPersonalities(content, culture, rng);
        }
        // Government v2: the new ruler's personal traits follow from the new leader seed (no extra roll here).
        com.aexm.colonynations.government.Governments.newLeader(n, content);
        if (outcome != null)
        {
            Successions.apply(n, outcome, day);
        }
        final Settlement capital = state.settlement(n.capital);
        if (capital != null)
        {
            capital.leaderName = n.leaderName;
        }
        for (final Relation r : state.relations.values())
        {
            if (r.a.equals(n.id) || r.b.equals(n.id))
            {
                final Nation other = state.nation(r.other(n.id));
                if (other != null)
                {
                    r.base = Relations.base(n, other, content);
                }
            }
        }
        for (final Map.Entry<String, Integer> e : n.insight.entrySet())
        {
            if (e.getValue() > Diplomacy.MET)
            {
                e.setValue(Diplomacy.MET);
            }
        }
        state.log(new LedgerEntry(day, n.id, null, "colonynations.ledger.leader_changed",
            List.of(Ledger.nation(n.id), old == null ? "-" : old, n.leaderName == null ? "-" : n.leaderName)), s.ledgerCap());
        final List<Treaties.Change> ended = new ArrayList<>();
        for (final Treaty t : List.copyOf(state.treaties))
        {
            if (!t.involves(n.id) || !state.treaties.contains(t) || !Treaties.running(t, day))
            {
                continue;
            }
            final Nation other = state.nation(t.a.equals(n.id) ? t.b : t.a);
            final TreatyDef def = content.treaties.get(t.type);
            if (other == null || !other.isAi() || def == null || def.permanent)
            {
                continue;
            }
            if (AiDiplomacy.value(state, content, n, other, def, t, day, s).utility() < KEEP_UTILITY)
            {
                ended.addAll(Treaties.withdraw(state, content, t, n.id, day, s.ledgerCap()));
            }
        }
        return new Change(n, old, oldTraits, ended, outcome == null ? null : outcome.id());
    }
}
