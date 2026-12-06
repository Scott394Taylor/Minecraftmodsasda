package com.aexm.colonynations.territory;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.AiDiplomacy;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Ledger;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.diplomacy.Treaties;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.war.Wars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Once a day, what borders do to relations (spec 03 section 4.1; docs/territory/design.md section 10.3): the border
 * opinion modifier of every pair of factions that have met moves by {@link BorderEffects#drift}, and contested chunks
 * may cause a Border Dispute between two AI factions, which is the existing "border skirmish" incident (opinion -20 for
 * 60 days, stacking twice, and the victim's casus belli "border_dispute" through {@link Wars#onIncident}); with a
 * player faction, contested chunks instead make the player event "A Line in the Grass" possible
 * ({@code Events.contestedWith}). Only pairs with a relation (they have met) are touched; borders never create a
 * relation. Pure.
 */
public final class BorderDay
{
    public static final String BORDER_REASON = "colonynations.modifier.border";
    public static final String DISPUTE_INCIDENT = "border_skirmish";
    /** The opinion of a border skirmish, the same as AiDiplomacy's incident of that id. */
    public static final double DISPUTE_OPINION = -20;

    /** A Border Dispute that happened: {@code actor} pressed into {@code victim}'s land. */
    public record Dispute(String actor, String victim, int contested)
    {
    }

    private BorderDay()
    {
    }

    /** Pair key of two faction ids, order-free. */
    public static String key(final String a, final String b)
    {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /**
     * Runs the day.
     *
     * @param counts adjacency per pair (key {@link #key}), summed over dimensions, with counts oriented to the key's
     *               order (first id = a)
     */
    public static List<Dispute> run(final WorldState state, final Content content, final long day, final BorderEffects.Params p,
                                    final Map<String, Adjacency.Counts> counts, final Diplomacy.Hostility hostility, final SplittableRandom rng,
                                    final int ledgerCap)
    {
        final List<Dispute> out = new ArrayList<>();
        // pairs that touch, then pairs whose border modifier must fade
        final Map<String, Adjacency.Counts> todo = new LinkedHashMap<>(counts);
        for (final Relation r : state.relations.values())
        {
            if (modifier(r) != null)
            {
                todo.putIfAbsent(key(r.a, r.b), Adjacency.Counts.NONE);
            }
        }
        for (final Map.Entry<String, Adjacency.Counts> e : todo.entrySet())
        {
            final int bar = e.getKey().indexOf('|');
            final String a = e.getKey().substring(0, bar);
            final String b = e.getKey().substring(bar + 1);
            final Relation r = state.relation(a, b);
            final Nation na = state.nation(a);
            final Nation nb = state.nation(b);
            if (r == null || na == null || nb == null)
            {
                continue;
            }
            final Adjacency.Counts c = na.ended() || nb.ended() ? Adjacency.Counts.NONE : e.getValue();
            final boolean friendly = Treaties.covers(state, content, a, b, "open_borders", day) || Treaties.covers(state, content, a, b, "alliance", day);
            setModifier(r, BorderEffects.nextModifier(p, current(r), c, friendly));
            // a player's border disputes are the player event "A Line in the Grass" (Events, trigger border_dispute)
            if (c.contested() <= 0 || !na.isAi() || !nb.isAi() || Wars.atWar(state, a, b) || Wars.truce(state, a, b, day)
                || Treaties.covers(state, content, a, b, "alliance", day))
            {
                continue;
            }
            if (rng.nextDouble() >= BorderEffects.disputeChance(p, c.contested()))
            {
                continue;
            }
            // the side contesting more of the other's land is the one pressing (a tie: either)
            final boolean bPresses = c.aContested() > c.bContested() || c.aContested() == c.bContested() && rng.nextBoolean();
            final String actor = bPresses ? b : a;
            final String victim = bPresses ? a : b;
            if (hostility != null && !hostility.allow("border_dispute", actor, victim))
            {
                continue;
            }
            Relations.stackModifier(r, new OpinionModifier(AiDiplomacy.INCIDENT_REASON + DISPUTE_INCIDENT, DISPUTE_OPINION, day,
                day + AiDiplomacy.INCIDENT_DAYS, OpinionModifier.Mode.DECAY), AiDiplomacy.INCIDENT_STACK);
            Wars.onIncident(state, content, actor, victim, DISPUTE_INCIDENT, day);
            state.log(new LedgerEntry(day, actor, victim, "colonynations.ledger.border_dispute",
                List.of(Ledger.nation(actor), Ledger.nation(victim), String.valueOf(c.contested()))), ledgerCap);
            out.add(new Dispute(actor, victim, c.contested()));
        }
        return out;
    }

    static OpinionModifier modifier(final Relation r)
    {
        for (final OpinionModifier m : r.modifiers)
        {
            if (BORDER_REASON.equals(m.reason))
            {
                return m;
            }
        }
        return null;
    }

    /** The border opinion modifier of a relation now (0 when it has none, or for no relation). */
    public static double current(final Relation r)
    {
        final OpinionModifier m = r == null ? null : modifier(r);
        return m == null ? 0 : m.amount;
    }

    private static void setModifier(final Relation r, final double value)
    {
        final OpinionModifier m = modifier(r);
        if (Math.abs(value) < 1e-9)
        {
            if (m != null)
            {
                r.modifiers.remove(m);
            }
            return;
        }
        if (m != null)
        {
            m.amount = value;
            return;
        }
        r.modifiers.add(new OpinionModifier(BORDER_REASON, value, 0, -1, OpinionModifier.Mode.FIXED));
    }
}
