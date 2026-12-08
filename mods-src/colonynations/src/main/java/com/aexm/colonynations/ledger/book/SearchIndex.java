package com.aexm.colonynations.ledger.book;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The Ledger's search and A-Z index (Phase 5 part 2, docs/ledger/design.md section 20): matching and ordering of index
 * entries. An entry has searchable words (a name as the world stores it, or an id's words for a translated title,
 * D-L43), its chapter, the link it opens and a key that tells the server how to show it. Pure.
 */
public final class SearchIndex
{
    public static final int MAX_QUERY = 32;
    public static final int MAX_RESULTS = 100;

    public record Entry(String words, Chapter chapter, String link, String show)
    {
        public Entry
        {
            words = normalize(words);
            if (words.isEmpty() || chapter == null || link == null)
            {
                throw new IllegalArgumentException("bad index entry");
            }
            show = show == null ? "" : show;
        }

        /** The index letter: A to Z, or "#" for anything else. */
        public String letter()
        {
            final char c = Character.toUpperCase(words.charAt(0));
            return c >= 'A' && c <= 'Z' ? String.valueOf(c) : "#";
        }
    }

    private SearchIndex()
    {
    }

    /** Lower case; letters and digits kept (accents dropped to their base letter), anything else one space; at most 32. */
    public static String normalize(final String text)
    {
        if (text == null)
        {
            return "";
        }
        final String plain = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        final String s = plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        return s.length() > MAX_QUERY * 4 ? s.substring(0, MAX_QUERY * 4).trim() : s;
    }

    /** The query as it travels in a link entity: normalized, at most 32 characters, spaces as underscores. */
    public static String toEntity(final String query)
    {
        String q = normalize(query);
        if (q.length() > MAX_QUERY)
        {
            q = q.substring(0, MAX_QUERY).trim();
        }
        return q.replace(' ', '_');
    }

    /** The search page's id in the Index chapter. */
    public static final String SEARCH_PAGE = "search";

    /** The link of a search for {@code query}, or null when nothing searchable is left of it. */
    public static LinkId link(final String query)
    {
        final String entity = toEntity(query);
        return entity.isEmpty() ? null : new LinkId(Chapter.INDEX, SEARCH_PAGE, entity);
    }

    public static String fromEntity(final String entity)
    {
        return normalize(entity == null ? "" : entity.replace('_', ' '));
    }

    /** True when every word of the query starts a word of the entry. */
    public static boolean matches(final Entry e, final String query)
    {
        final String q = normalize(query);
        if (q.isEmpty())
        {
            return false;
        }
        final String[] words = e.words().split(" ");
        outer:
        for (final String term : q.split(" "))
        {
            for (final String w : words)
            {
                if (w.startsWith(term))
                {
                    continue outer;
                }
            }
            return false;
        }
        return true;
    }

    private static final Comparator<Entry> ORDER = Comparator.comparing((Entry e) -> e.chapter().ordinal()).thenComparing(Entry::words).thenComparing(Entry::link);

    /** The matching entries, by chapter in book order then by words, without repeated links; at most {@link #MAX_RESULTS}. */
    public static List<Entry> search(final Collection<Entry> entries, final String query)
    {
        final List<Entry> out = new ArrayList<>();
        for (final Entry e : entries)
        {
            if (matches(e, query))
            {
                out.add(e);
            }
        }
        out.sort(ORDER);
        return dedupe(out);
    }

    /** Entries per index letter, each letter's entries by words. */
    public static Map<String, List<Entry>> byLetter(final Collection<Entry> entries)
    {
        final Map<String, List<Entry>> out = new TreeMap<>();
        for (final Entry e : entries)
        {
            out.computeIfAbsent(e.letter(), k -> new ArrayList<>()).add(e);
        }
        out.values().forEach(l -> l.sort(Comparator.comparing(Entry::words).thenComparing(Entry::link)));
        return out;
    }

    private static List<Entry> dedupe(final List<Entry> in)
    {
        final List<Entry> out = new ArrayList<>();
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (final Entry e : in)
        {
            if (seen.add(e.link() + "|" + e.words()) && out.size() < MAX_RESULTS)
            {
                out.add(e);
            }
        }
        return out;
    }
}
