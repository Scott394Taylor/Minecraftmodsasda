package com.aexm.colonynations.ledger.book;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchIndexTest
{
    private static SearchIndex.Entry e(final String words, final Chapter c, final String link)
    {
        return new SearchIndex.Entry(words, c, link, "");
    }

    @Test
    void normalizeDropsAccentsCaseAndPunctuation()
    {
        assertEquals("frostholm s jarl", SearchIndex.normalize("  Frostholm's   JARL! "));
        assertEquals("asgard hof", SearchIndex.normalize("Ásgard-Hóf"));
        assertEquals("latin_christianity", SearchIndex.toEntity("Latin Christianity"));
        assertEquals("latin christianity", SearchIndex.fromEntity("latin_christianity"));
        assertEquals(32, SearchIndex.toEntity("a".repeat(60)).length());
        assertEquals("index/search/frost_jarl", SearchIndex.link(" Frost, JARL ").toString());
        assertEquals(null, SearchIndex.link(" ?! "));
    }

    @Test
    void everyTermMustStartAWord()
    {
        final SearchIndex.Entry f = e("Frostholm Jarl Sigrid", Chapter.DIPLOMACY, "diplomacy/faction/f1");
        assertTrue(SearchIndex.matches(f, "frost"));
        assertTrue(SearchIndex.matches(f, "sig frost"));
        assertFalse(SearchIndex.matches(f, "holm"));
        assertFalse(SearchIndex.matches(f, "frost karl"));
        assertFalse(SearchIndex.matches(f, "  "));
    }

    @Test
    void resultsByChapterThenWordsWithoutRepeatsAndLetters()
    {
        final List<SearchIndex.Entry> all = List.of(
            e("jarldom government", Chapter.CODEX, "codex/government/jarldom"),
            e("Jarnvik", Chapter.DIPLOMACY, "diplomacy/faction/j2"),
            e("Jarnvik", Chapter.DIPLOMACY, "diplomacy/faction/j2"),
            e("9th legion", Chapter.WAR, "war/cover"));
        assertEquals(List.of("diplomacy/faction/j2", "codex/government/jarldom"), SearchIndex.search(all, "jar").stream().map(SearchIndex.Entry::link).toList());
        final Map<String, List<SearchIndex.Entry>> letters = SearchIndex.byLetter(all);
        assertEquals(List.of("#", "J"), List.copyOf(letters.keySet()));
        assertEquals("jarldom government", letters.get("J").get(0).words());
    }
}
