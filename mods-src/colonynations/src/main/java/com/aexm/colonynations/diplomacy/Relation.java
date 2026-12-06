package com.aexm.colonynations.diplomacy;

import java.util.ArrayList;
import java.util.List;

/**
 * Relation between two nations. Opinion is not stored: it is the base (personality and culture fit, docs/03)
 * plus the current value of every modifier, so every point has a visible reason. Relations are symmetric in this
 * build (one record per pair); per-side asymmetry is an open question (docs/09).
 */
public final class Relation
{
    /** Nation ids, a &lt; b lexicographically. */
    public String a;
    public String b;
    public double base;
    public List<OpinionModifier> modifiers = new ArrayList<>();
    public double trust = 50;
    public boolean embargo;
    /** Lowest standing reached this "episode", used by protest/hostility hooks. */
    public long lastContactDay = -1;

    public static String key(final String x, final String y)
    {
        return x.compareTo(y) <= 0 ? x + "|" + y : y + "|" + x;
    }

    public String key()
    {
        return key(a, b);
    }

    public String other(final String self)
    {
        return self.equals(a) ? b : a;
    }
}
