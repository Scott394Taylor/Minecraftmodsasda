package com.aexm.colonynations.ledger.track;

import com.aexm.colonynations.ledger.book.Chapter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The world's Chronicle (spec 09 section 4.4; design 7.2, D-L9): notable events with their realm day, chapter, the
 * factions involved and a one-line message (translation key and plain arguments, resolved on the client), newest last.
 * Entries older than the retention compress into one summary per chapter and 30-day month, which keeps only a count.
 * At most {@link #MAX_ENTRIES} full entries are kept; past that the oldest are compressed early. Pure.
 */
public final class Chronicle
{
    public static final int MAX_ENTRIES = 4000;
    public static final int MONTH_DAYS = 30;

    /**
     * One entry.
     *
     * @param day      realm day ({@code WorldState.day})
     * @param chapter  chapter tag
     * @param key      translation key of the summary line
     * @param args     plain arguments (names as they were that day)
     * @param factions ids of the factions involved: the page shows an entry only to a player who may see all of them
     * @param link     a page to open from the line, or ""
     */
    public record Entry(long day, Chapter chapter, String key, List<String> args, List<String> factions, String link)
    {
        public Entry
        {
            if (chapter == null || key == null || key.isEmpty())
            {
                throw new IllegalArgumentException("bad Chronicle entry");
            }
            args = args == null ? List.of() : args.stream().limit(Alert.MAX_ARGS)
                .map(a -> a == null ? "" : a.length() > Alert.MAX_ARG ? a.substring(0, Alert.MAX_ARG) : a).toList();
            factions = factions == null ? List.of() : factions.stream().filter(f -> f != null && !f.isEmpty()).distinct().toList();
            link = link == null ? "" : link;
        }
    }

    /** The count of compressed entries of one chapter in one month (month = day / 30). */
    public record Summary(Chapter chapter, long month, int count)
    {
    }

    private final List<Entry> entries = new ArrayList<>();
    /** month -> chapter -> count. */
    private final TreeMap<Long, Map<Chapter, Integer>> months = new TreeMap<>();
    /** How many entries were ever added: the sequence number of the next one ("since you last looked" markers). */
    private long added;

    /** Adds an entry (kept in day order; an older day is inserted in place). */
    public void add(final Entry e)
    {
        int i = entries.size();
        while (i > 0 && entries.get(i - 1).day() > e.day())
        {
            i--;
        }
        entries.add(i, e);
        added++;
        while (entries.size() > MAX_ENTRIES)
        {
            fold(entries.remove(0));
        }
    }

    /** Compresses every entry older than {@code keepDays} before {@code today} into the monthly summaries; returns how many. */
    public int compress(final long today, final int keepDays)
    {
        int n = 0;
        while (!entries.isEmpty() && entries.get(0).day() < today - keepDays)
        {
            fold(entries.remove(0));
            n++;
        }
        return n;
    }

    private void fold(final Entry e)
    {
        months.computeIfAbsent(Math.floorDiv(e.day(), MONTH_DAYS), m -> new java.util.EnumMap<>(Chapter.class)).merge(e.chapter(), 1, Integer::sum);
    }

    /** Full entries, oldest first. */
    /** How many entries were ever added (folded ones included). */
    public long added()
    {
        return added;
    }

    /** Sets the count after a load (never below the entries kept). */
    public void added(final long count)
    {
        added = Math.max(count, entries.size());
    }

    /** The sequence number of the entry at {@code index} of {@link #entries()}. */
    public long seq(final int index)
    {
        return added - entries.size() + index;
    }

    public List<Entry> entries()
    {
        return List.copyOf(entries);
    }

    /** Summaries, newest month first, chapters in book order. */
    public List<Summary> summaries()
    {
        final List<Summary> out = new ArrayList<>();
        for (final Map.Entry<Long, Map<Chapter, Integer>> m : months.descendingMap().entrySet())
        {
            m.getValue().entrySet().stream().sorted(Comparator.comparingInt(x -> x.getKey().ordinal()))
                .forEach(x -> out.add(new Summary(x.getKey(), m.getKey(), x.getValue())));
        }
        return out;
    }

    /** For loading. */
    public void restore(final List<Entry> full, final List<Summary> summaries)
    {
        entries.clear();
        months.clear();
        added = 0;
        for (final Summary s : summaries)
        {
            months.computeIfAbsent(s.month(), m -> new java.util.EnumMap<>(Chapter.class)).merge(s.chapter(), s.count(), Integer::sum);
        }
        for (final Entry e : full)
        {
            add(e);
        }
    }
}
