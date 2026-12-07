package com.aexm.colonynations.religion;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.util.MathUtil;

/**
 * Devotion (docs/religion/design.md section 3.2), per real citizen or per tradition in a simulated town, once a day:
 * <pre>
 * T = clamp(20 + 35 c + 3 L + B_customs + B_traits, 0, 100)
 * d = d + clamp(rate (T - d), -2, +2)
 * c = min(1, clergy (8 + 4 L) / A)
 * </pre>
 * Game numbers, not historical claims. Since Phase 2a the clergy of a settlement's temples give c and L to its state
 * religion's adherents ({@link #capacity}); customs (Phase 2b) are still 0.
 */
public final class Devotion
{
    public static final double BASE = 20;
    public static final double CLERGY = 35;
    public static final double PER_LEVEL = 3;
    public static final double MAX_STEP = 2;
    /** Devotion of the first run and of new citizens (design 3.4), of converts (design 3.2), and a child's drop. */
    public static final double START = 50;
    public static final double CONVERT = 30;
    public static final double CHILD_DROP = 10;
    /** Trait bonuses: leader trait {@code pious_leader}, government trait {@code pious} (design 3.2 "existing trait keys"). */
    public static final double PIOUS_LEADER = 5;
    public static final double PIOUS = 3;

    private Devotion()
    {
    }

    /** Adherents one temple's clergy serve: each worker {@code 8 + 4 L} (design 3.2). */
    public static double capacity(final int clergy, final int level)
    {
        return clergy <= 0 ? 0 : clergy * (8.0 + 4.0 * Math.max(0, level));
    }

    /** {@code c = min(1, capacity / A)}: 0 without clergy, 1 for a settlement with clergy and no adherents. */
    public static double coverage(final double capacity, final int adherents)
    {
        if (capacity <= 0)
        {
            return 0;
        }
        if (adherents <= 0)
        {
            return 1;
        }
        return Math.min(1.0, capacity / adherents);
    }

    public static double coverage(final int clergy, final int level, final int adherents)
    {
        if (clergy <= 0)
        {
            return 0;
        }
        if (adherents <= 0)
        {
            return 1;
        }
        return Math.min(1.0, clergy * (8.0 + 4.0 * level) / adherents);
    }

    public static double target(final double coverage, final int level, final double customs, final double traits)
    {
        return MathUtil.clamp(BASE + CLERGY * coverage + PER_LEVEL * level + customs + traits, 0, 100);
    }

    public static double step(final double devotion, final double target, final double rate)
    {
        return MathUtil.clamp(devotion + MathUtil.clamp(rate * (target - devotion), -MAX_STEP, MAX_STEP), 0, 100);
    }

    /** B_traits of a faction's own state religion. */
    public static double traits(final Nation n)
    {
        if (n == null || n.gov == null)
        {
            return 0;
        }
        double b = 0;
        if (n.gov.leaderTraits != null && n.gov.leaderTraits.contains("pious_leader"))
        {
            b += PIOUS_LEADER;
        }
        if (n.gov.traits != null && n.gov.traits.contains("pious"))
        {
            b += PIOUS;
        }
        return b;
    }
}
