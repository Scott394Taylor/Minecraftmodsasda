package com.aexm.colonynations.ledger.track;

import com.aexm.colonynations.ledger.book.Chapter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class UnreadTest
{
    private static Alert at(final Chapter c, final long tick)
    {
        return new Alert(1, Alert.Priority.INFO, c, "test", "", "k", List.of(), "", tick, -1, 1);
    }

    @Test
    void countsAlertsRaisedAfterTheChapterWasLastLeftExceptMuted()
    {
        final List<Alert> alerts = List.of(at(Chapter.WAR, 10), at(Chapter.WAR, 30), at(Chapter.DIPLOMACY, 5), at(Chapter.ECONOMY, 50));
        final int[] never = Unread.counts(alerts, Set.of(), Map.of());
        assertEquals(2, never[Chapter.WAR.ordinal()]);
        assertEquals(1, never[Chapter.DIPLOMACY.ordinal()]);
        final int[] after = Unread.counts(alerts, Set.of(Chapter.ECONOMY), Map.of(Chapter.WAR, 10L, Chapter.DIPLOMACY, 5L));
        assertEquals(1, after[Chapter.WAR.ordinal()], "the alert raised in the tick the chapter was left counts as seen");
        assertEquals(0, after[Chapter.DIPLOMACY.ordinal()]);
        assertEquals(0, after[Chapter.ECONOMY.ordinal()], "a muted chapter counts nothing");
        assertEquals(Chapter.values().length, after.length);
    }

    @Test
    void markersRoundTripAndBadOnesAreDropped()
    {
        assertEquals(Map.entry(Chapter.WAR, 42L), Unread.decode(Unread.encode(Chapter.WAR, 42)));
        assertNull(Unread.decode("nowhere|3"));
        assertNull(Unread.decode("war|x"));
        assertNull(Unread.decode("war"));
        assertNull(Unread.decode(null));
    }

    @Test
    void aCountStopsAtTheCap()
    {
        final java.util.ArrayList<Alert> many = new java.util.ArrayList<>();
        for (int i = 0; i < 150; i++)
        {
            many.add(at(Chapter.FAITH, i));
        }
        assertEquals(Unread.CAP, Unread.counts(many, Set.of(), Map.of())[Chapter.FAITH.ordinal()]);
    }
}
