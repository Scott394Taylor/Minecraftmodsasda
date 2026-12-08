package com.aexm.colonynations.ledger.track;

import com.aexm.colonynations.ledger.book.Chapter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackTest
{
    private static Alert alert(final Alert.Priority p, final Chapter c, final String group, final String key, final String arg, final long life)
    {
        return new Alert(0, p, c, "test", group, key, List.of(arg), "", 0, life, 1);
    }

    @Test
    void alertsExpireInLedgerTicksOnly()
    {
        final Alerts a = new Alerts();
        a.add(alert(Alert.Priority.INFO, Chapter.ECONOMY, "", "k", "x", 100), 1000);
        a.add(alert(Alert.Priority.CRITICAL, Chapter.WAR, "", "k", "y", -1), 1000);
        assertEquals(0, a.expire(1099));
        assertEquals(1, a.all().get(0).left(1099));
        assertEquals(1, a.expire(1100));
        assertEquals(1, a.all().size());
        assertEquals(0, a.expire(Long.MAX_VALUE - 1), "an alert without expiry stays");
    }

    @Test
    void sameMessageRefreshesAndGroupsCollapseWithTheirHighestPriority()
    {
        final Alerts a = new Alerts();
        final Alert first = a.add(alert(Alert.Priority.INFO, Chapter.LOGISTICS, "caravan", "late", "A", 50), 10);
        final Alert again = a.add(alert(Alert.Priority.INFO, Chapter.LOGISTICS, "caravan", "late", "A", 50), 40);
        assertEquals(first.id(), again.id());
        assertEquals(90, again.expiresTick());
        assertEquals(1, a.all().size());
        a.add(alert(Alert.Priority.DECISION, Chapter.LOGISTICS, "caravan", "late", "B", 50), 41);
        a.add(alert(Alert.Priority.INFO, Chapter.LOGISTICS, "caravan", "late", "C", 50), 42);
        a.add(alert(Alert.Priority.CRITICAL, Chapter.WAR, "", "war", "D", -1), 5);
        final List<Alerts.Line> lines = a.lines();
        assertEquals(2, lines.size());
        assertEquals(Alert.Priority.CRITICAL, lines.get(0).priority());
        assertEquals(3, lines.get(1).count());
        assertEquals(Alert.Priority.DECISION, lines.get(1).priority());
        assertEquals("C", lines.get(1).newest().args().get(0));
    }

    @Test
    void mutedChaptersAreHiddenAndTheCapDropsTheLeastImportantOldest()
    {
        final Alerts a = new Alerts();
        a.add(alert(Alert.Priority.CRITICAL, Chapter.WAR, "", "keep", "w", -1), 0);
        for (int i = 0; i < Alerts.MAX; i++)
        {
            a.add(alert(Alert.Priority.INFO, Chapter.ECONOMY, "", "k", "n" + i, -1), i + 1);
        }
        assertEquals(Alerts.MAX, a.all().size());
        assertTrue(a.all().stream().anyMatch(x -> x.key().equals("keep")));
        assertFalse(a.all().stream().anyMatch(x -> x.args().equals(List.of("n0"))));
        a.mute(Chapter.ECONOMY, true);
        assertEquals(1, a.lines().size());
        final Alerts b = new Alerts();
        b.restore(a.all(), a.muted());
        assertEquals(Set.of(Chapter.ECONOMY), b.muted());
        final Alert next = b.add(alert(Alert.Priority.INFO, Chapter.TODAY, "", "new", "z", -1), 99);
        assertTrue(a.all().stream().allMatch(x -> x.id() < next.id()), "ids continue after a reload");
    }

    @Test
    void chronicleKeepsDayOrderAndCompressesOldDaysIntoMonths()
    {
        final Chronicle c = new Chronicle();
        c.add(new Chronicle.Entry(5, Chapter.WAR, "w", List.of(), List.of("a", "a", ""), ""));
        c.add(new Chronicle.Entry(40, Chapter.WAR, "w", List.of(), List.of(), ""));
        c.add(new Chronicle.Entry(2, Chapter.ECONOMY, "e", List.of(), List.of(), ""));
        c.add(new Chronicle.Entry(200, Chapter.FAITH, "f", List.of(), List.of(), ""));
        assertEquals(List.of(2L, 5L, 40L, 200L), c.entries().stream().map(Chronicle.Entry::day).toList());
        assertEquals(List.of("a"), c.entries().get(1).factions());
        assertEquals(3, c.compress(200, 120));
        assertEquals(1, c.entries().size());
        final List<Chronicle.Summary> s = c.summaries();
        assertEquals(3, s.size());
        assertEquals(new Chronicle.Summary(Chapter.WAR, 1, 1), s.get(0));
        assertEquals(new Chronicle.Summary(Chapter.WAR, 0, 1), s.get(1), "book order within a month");
        assertEquals(new Chronicle.Summary(Chapter.ECONOMY, 0, 1), s.get(2));
        final Chronicle r = new Chronicle();
        r.restore(c.entries(), c.summaries());
        assertEquals(c.summaries(), r.summaries());
        assertEquals(c.entries(), r.entries());
    }
}
