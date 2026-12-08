package com.aexm.colonynations.ledger.track;

import com.aexm.colonynations.ledger.book.Chapter;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ledger Phase 5 part 3 (docs/ledger/design.md section 21, D-L41): what is new in each chapter "since you last looked".
 * A chapter's count is its alerts raised after the tick the player last left that chapter (muted chapters count 0);
 * the Chronicle's count is its own "since you last looked" (D-L39), which the server adds. Pure.
 */
public final class Unread
{
    /** The most a count says (the book shows "99+" above). */
    public static final int CAP = 99;

    private Unread()
    {
    }

    /** One count per chapter, in chapter order. */
    public static int[] counts(final List<Alert> alerts, final Set<Chapter> muted, final Map<Chapter, Long> looked)
    {
        final int[] out = new int[Chapter.values().length];
        for (final Alert a : alerts)
        {
            final Chapter c = a.chapter();
            if (muted.contains(c) || a.raisedTick() <= looked.getOrDefault(c, -1L))
            {
                continue;
            }
            out[c.ordinal()] = Math.min(CAP, out[c.ordinal()] + 1);
        }
        return out;
    }

    /** A saved marker: "chapter|tick", or null. */
    public static String encode(final Chapter c, final long tick)
    {
        return c.id() + "|" + tick;
    }

    /** The marker in {@code s} as a map entry, or null when it is not one. */
    public static Map.Entry<Chapter, Long> decode(final String s)
    {
        if (s == null)
        {
            return null;
        }
        final int bar = s.indexOf('|');
        if (bar <= 0)
        {
            return null;
        }
        final Chapter c = Chapter.byId(s.substring(0, bar));
        if (c == null)
        {
            return null;
        }
        try
        {
            return Map.entry(c, Math.max(-1L, Long.parseLong(s.substring(bar + 1))));
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }
}
