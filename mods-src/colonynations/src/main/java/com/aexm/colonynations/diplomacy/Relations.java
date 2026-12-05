package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PersonalityDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.MathUtil;

/**
 * Opinion and Trust math (spec B2, docs/03 "Relations", with worked examples).
 * <pre>
 *   base      = 10 * sameCulture + 3 * sameGovernment + sum over personality pairs (+5 like, -5 dislike)
 *   opinion   = clamp(base + sum of modifier values today, -100, 100)
 *   trust     : starts 50; kept agreement  trust += 5 * (1 - trust/100)
 *                          broken agreement trust += breakTrust (negative, from the treaty)
 *                          daily drift      +0.1 toward 50 when below 50 (slow to rebuild), none above
 * </pre>
 * Expired modifiers are dropped by {@link #prune}.
 */
public final class Relations
{
    public static final double SAME_CULTURE = 10;
    public static final double SAME_GOVERNMENT = 3;
    public static final double LIKE = 5;
    public static final double DISLIKE = -5;
    public static final double TRUST_DRIFT = 0.1;
    public static final double TRUST_KEPT = 5;

    private Relations()
    {
    }

    public static double base(final Nation x, final Nation y, final Content content)
    {
        double base = 0;
        if (x.culture != null && x.culture.equals(y.culture))
        {
            base += SAME_CULTURE;
        }
        if (x.government != null && x.government.equals(y.government))
        {
            base += SAME_GOVERNMENT;
        }
        for (final String px : x.personalities)
        {
            for (final String py : y.personalities)
            {
                base += pair(content.personalities.get(px), py) + pair(content.personalities.get(py), px);
            }
        }
        return base;
    }

    /** Half of a pair's score: how {@code p} feels about trait {@code other}. Summed both ways. */
    private static double pair(final PersonalityDef p, final String other)
    {
        if (p == null)
        {
            return 0;
        }
        if (p.likes.contains(other))
        {
            return LIKE / 2;
        }
        if (p.dislikes.contains(other))
        {
            return DISLIKE / 2;
        }
        return 0;
    }

    public static double opinion(final Relation r, final long day)
    {
        double sum = r.base;
        for (final OpinionModifier m : r.modifiers)
        {
            sum += m.valueAt(day);
        }
        return MathUtil.clamp(sum, -100, 100);
    }

    public static Standing standing(final Relation r, final long day)
    {
        return Standing.of(opinion(r, day), r.trust);
    }

    public static void prune(final Relation r, final long day)
    {
        r.modifiers.removeIf(m -> m.expired(day));
    }

    /** Adds a modifier, replacing an existing one with the same reason (so repeated gifts refresh, not stack). */
    public static void addModifier(final Relation r, final OpinionModifier m)
    {
        r.modifiers.removeIf(old -> old.reason.equals(m.reason));
        r.modifiers.add(m);
    }

    /** Adds a modifier that stacks with others of the same reason up to {@code maxStack} copies. */
    public static void stackModifier(final Relation r, final OpinionModifier m, final int maxStack)
    {
        final long same = r.modifiers.stream().filter(old -> old.reason.equals(m.reason)).count();
        if (same >= maxStack)
        {
            r.modifiers.stream().filter(old -> old.reason.equals(m.reason)).findFirst().ifPresent(r.modifiers::remove);
        }
        r.modifiers.add(m);
    }

    public static void agreementKept(final Relation r)
    {
        r.trust = MathUtil.clamp(r.trust + TRUST_KEPT * (1 - r.trust / 100.0), 0, 100);
    }

    public static void agreementBroken(final Relation r, final double penalty)
    {
        r.trust = MathUtil.clamp(r.trust + Math.min(0, penalty), 0, 100);
    }

    public static void dailyDrift(final Relation r)
    {
        if (r.trust < 50)
        {
            r.trust = Math.min(50, r.trust + TRUST_DRIFT);
        }
    }
}
