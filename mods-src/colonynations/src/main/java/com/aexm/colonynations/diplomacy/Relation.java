package com.aexm.colonynations.diplomacy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    /** Treaty type to the day its last proposal was answered (Phase 3: the same proposal is not heard again at once). */
    public Map<String, Long> proposals = new LinkedHashMap<>();
    /** Phase 4: trade between the two, in currency, halving every 15 days (trade/Market "trade opinion"). */
    public double tradeVolume;
    public long tradeDay = -1;
    /** Phase 6: an embargo set by an event lasts at least until this day (-1: only the standing decides). */
    public long embargoUntil = -1;
    /** Phase 6: event type to the day it last started between these two (the same event is not repeated soon). */
    public Map<String, Long> events = new LinkedHashMap<>();
    /** Government Phase 4: no war between the two may be declared before this day (-1: no truce). */
    public long truceUntil = -1;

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
