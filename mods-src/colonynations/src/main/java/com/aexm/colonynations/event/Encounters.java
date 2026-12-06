package com.aexm.colonynations.event;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.EncounterDef;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Culture-dependent conversations (Scott, 2026-12-05: "a correct dialogue choice depending on culture of town").
 * <pre>
 *   score(answer) = sum over the answer's virtues of culture.virtues[v]        (each -1..1)
 *   delta         = round(clamp(6 x score, -8, 8))                            opinion, decays over 30 days
 *   reaction      = good if delta >= 2, bad if delta <= -2, else indifferent;  trust +1 / -1 / 0
 * </pre>
 * One conversation per town per player per in-game day. Every encounter has, for every culture, at least one answer
 * the culture likes and one it dislikes (checked by tools/validate_data.py), so the right answer really depends on
 * the culture. Worked example (EncounterTest): at the market a Sunreach trader respects hard haggling
 * (thrift 1.0: +6), a Valeborn one is hurt by it (thrift -0.4: -2) and likes being paid in full and thanked
 * (generosity 1.0 + humility 0.8 = 1.8, x6 = 10.8, capped at +8).
 */
public final class Encounters
{
    public static final String REASON = "colonynations.modifier.conversation";
    public static final int DAYS = 30;
    private static final int RECENT = 6;

    public enum Reaction
    {
        GOOD,
        NEUTRAL,
        BAD
    }

    public record Outcome(int delta, Reaction reaction)
    {
    }

    private Encounters()
    {
    }

    public static boolean canTalk(final Reputation r, final long day)
    {
        return r.lastTalkDay < 0 || day > r.lastTalkDay;
    }

    public static int delta(final CultureDef culture, final EncounterDef.Option option)
    {
        double score = 0;
        if (culture != null)
        {
            for (final String v : option.virtues)
            {
                score += culture.virtues.getOrDefault(v, 0.0);
            }
        }
        return (int) Math.round(MathUtil.clamp(6 * score, -8, 8));
    }

    public static Reaction reaction(final int delta)
    {
        return delta >= 2 ? Reaction.GOOD : delta <= -2 ? Reaction.BAD : Reaction.NEUTRAL;
    }

    /** A conversation for this standing, avoiding the last few used with this player; null if none fits. */
    public static EncounterDef pick(final Content content, final Reputation r, final Standing standing, final SplittableRandom rng)
    {
        final List<EncounterDef> fit = new ArrayList<>();
        final List<EncounterDef> fresh = new ArrayList<>();
        for (final EncounterDef e : content.encounters.values())
        {
            if (!standing.atLeast(Standing.byId(e.minStanding)) || e.options.size() < 2)
            {
                continue;
            }
            fit.add(e);
            if (!r.recentEncounters.contains(e.id))
            {
                fresh.add(e);
            }
        }
        final List<EncounterDef> pool = fresh.isEmpty() ? fit : fresh;
        if (pool.isEmpty())
        {
            return null;
        }
        pool.sort((a, b) -> a.id.compareTo(b.id));
        double total = 0;
        for (final EncounterDef e : pool)
        {
            total += Math.max(0.01, e.weight);
        }
        double roll = rng.nextDouble() * total;
        for (final EncounterDef e : pool)
        {
            roll -= Math.max(0.01, e.weight);
            if (roll <= 0)
            {
                return e;
            }
        }
        return pool.get(pool.size() - 1);
    }

    /**
     * The virtue that weighed most in the town's reaction, shown as a hint ("The Northfolk frown on flattery."), or
     * null when the town did not care either way.
     */
    public static String lesson(final CultureDef culture, final EncounterDef.Option option, final Reaction reaction)
    {
        if (culture == null || reaction == Reaction.NEUTRAL)
        {
            return null;
        }
        String best = null;
        double bestWeight = 0;
        for (final String v : option.virtues)
        {
            final double w = culture.virtues.getOrDefault(v, 0.0);
            final double signed = reaction == Reaction.GOOD ? w : -w;
            if (signed > bestWeight)
            {
                bestWeight = signed;
                best = v;
            }
        }
        return best;
    }

    /** Applies the player's answer. */
    public static Outcome answer(final Reputation r, final CultureDef culture, final EncounterDef encounter, final EncounterDef.Option option,
                                 final long day)
    {
        final int delta = delta(culture, option);
        final Reaction reaction = reaction(delta);
        if (delta != 0)
        {
            Reputations.add(r, REASON, delta, DAYS, day);
        }
        if (reaction == Reaction.GOOD)
        {
            r.trust = MathUtil.clamp(r.trust + 1, 0, 100);
        }
        else if (reaction == Reaction.BAD)
        {
            r.trust = MathUtil.clamp(r.trust - 1, 0, 100);
        }
        r.lastTalkDay = day;
        r.recentEncounters.remove(encounter.id);
        r.recentEncounters.add(encounter.id);
        while (r.recentEncounters.size() > RECENT)
        {
            r.recentEncounters.remove(0);
        }
        return new Outcome(delta, reaction);
    }
}
