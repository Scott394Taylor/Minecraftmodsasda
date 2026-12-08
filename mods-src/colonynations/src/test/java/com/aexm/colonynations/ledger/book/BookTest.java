package com.aexm.colonynations.ledger.book;

import com.aexm.colonynations.ledger.data.LedgerMemory;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Realm Ledger Phase 1 (docs/ledger/design.md sections 5 and 6): links, history, layout and the saved memory. */
class BookTest
{
    @Test
    void linksParseAndPrintTheSameWay()
    {
        final LinkId a = LinkId.parse("diplomacy/faction/12");
        assertEquals(Chapter.DIPLOMACY, a.chapter());
        assertEquals("faction", a.page());
        assertEquals("12", a.entity());
        assertEquals("diplomacy/faction/12", a.toString());
        assertEquals(LinkId.cover(Chapter.REALM), LinkId.parse("realm"));
        assertTrue(LinkId.parse("realm/cover").isCover());
        assertEquals("today/contents", LinkId.CONTENTS.toString());
    }

    @Test
    void badLinksAreRefusedWithoutThrowing()
    {
        for (final String s : new String[] {null, "", "nowhere/cover", "realm/Cover", "realm/a b", "realm/x/a|b", "realm/x/" + "e".repeat(65)})
        {
            assertNull(LinkId.parse(s), String.valueOf(s));
        }
        // More than three parts: the entity would hold a slash, so the link is refused.
        assertNull(LinkId.parse("realm/b/c/d"));
    }

    @Test
    void chaptersHaveUniqueIdsAndNumeralsAndWrapAround()
    {
        final Set<String> ids = new HashSet<>();
        final Set<String> numerals = new HashSet<>();
        for (final Chapter c : Chapter.values())
        {
            assertTrue(ids.add(c.id()));
            assertTrue(c.numeral().isEmpty() || numerals.add(c.numeral()));
            assertEquals(c, Chapter.byId(c.id()));
            assertTrue(c.phase().matches("[1-6][a-c]?"), c.phase());
        }
        assertEquals(12, numerals.size());
        assertEquals(Chapter.SETTINGS, Chapter.TODAY.step(-1));
        assertEquals(Chapter.TODAY, Chapter.SETTINGS.step(1));
    }

    @Test
    void historyWorksLikeABrowser()
    {
        final History h = new History(LinkId.CONTENTS);
        assertFalse(h.canGoBack());
        h.open(LinkId.cover(Chapter.REALM));
        h.open(LinkId.cover(Chapter.WAR));
        h.open(LinkId.cover(Chapter.WAR)); // the open page again: nothing
        assertTrue(h.back());
        assertEquals(LinkId.cover(Chapter.REALM), h.current());
        assertTrue(h.canGoForward());
        h.open(LinkId.cover(Chapter.FAITH)); // a new page clears forward
        assertFalse(h.canGoForward());
        assertFalse(h.forward());
        assertTrue(h.back());
        assertTrue(h.back());
        assertEquals(LinkId.CONTENTS, h.current());
        assertFalse(h.back());
    }

    @Test
    void historyKeepsTheNewestSixtyFourAndEachChaptersPlace()
    {
        final History h = new History(null);
        for (int i = 0; i < 100; i++)
        {
            h.open(new LinkId(Chapter.CHRONICLE, "page", Integer.toString(i)));
        }
        int backs = 0;
        while (h.back())
        {
            backs++;
        }
        assertEquals(History.LIMIT, backs);
        assertEquals(new LinkId(Chapter.CHRONICLE, "page", "35"), h.current());

        assertEquals(LinkId.cover(Chapter.ECONOMY), h.placeOf(Chapter.ECONOMY).link());
        assertEquals(LinkId.cover(Chapter.TODAY), h.placeOf(Chapter.TODAY).link());
        h.remember(40);
        assertEquals(40, h.placeOf(Chapter.CHRONICLE).scroll());
        h.place(Chapter.WAR, new History.Place(LinkId.cover(Chapter.REALM), 5)); // wrong chapter: ignored
        assertEquals(LinkId.cover(Chapter.WAR), h.placeOf(Chapter.WAR).link());
    }

    @Test
    void layoutFallsBackToOnePageWhenTheSpreadWouldShrink()
    {
        // 1920 x 1080: fs = min(1920/392, 1080/243) = 4.44; spread at GUI scale 1 to 4.
        assertTrue(BookLayout.spread(BookLayout.Choice.AUTO, 1920, 1080));
        assertEquals(3.0, BookLayout.scale(1920, 1080, BookLayout.SPREAD_WIDTH, BookLayout.SPREAD_HEIGHT, 3), 1e-9);
        // 640 x 480: fs = min(640/392, 480/243) = 1.63: still the spread, drawn at scale 1.
        assertTrue(BookLayout.spread(BookLayout.Choice.AUTO, 640, 480));
        // 360 x 300: fs = min(360/392, 300/243) = 0.918 < 1: one page.
        assertFalse(BookLayout.spread(BookLayout.Choice.AUTO, 360, 300));
        assertTrue(BookLayout.scale(360, 300, BookLayout.SPREAD_WIDTH, BookLayout.SPREAD_HEIGHT, 2) < 1);
        // A screen below 320 x 240 counts as 320 x 240.
        assertEquals(BookLayout.fit(320, 240, 392, 243), BookLayout.fit(100, 100, 392, 243), 1e-12);
        assertTrue(BookLayout.spread(BookLayout.Choice.SPREAD, 100, 100));
        assertFalse(BookLayout.spread(BookLayout.Choice.SINGLE, 4000, 4000));
    }

    @Test
    void memoryRoundTripsAndDropsBadPlaces()
    {
        final LedgerMemory m = new LedgerMemory();
        m.places(List.of("realm/cover|12", "war/cover|-5", "nowhere/cover|1", "economy/cover|x", "realm/cover|30", "faith/cover|999999"));
        assertEquals(List.of("realm/cover|30", "war/cover|0", "faith/cover|100000"), m.encodedPlaces());
        final LedgerMemory back = new LedgerMemory();
        back.places(m.encodedPlaces());
        assertEquals(m.places(), back.places());
        m.last(null);
        assertEquals(LinkId.CONTENTS, m.last());
        assertNull(LedgerMemory.decode("|3"));
        assertNull(LedgerMemory.decode("realm/cover"));
    }
}
