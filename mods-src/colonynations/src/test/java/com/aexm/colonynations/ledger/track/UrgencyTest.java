package com.aexm.colonynations.ledger.track;

import com.aexm.colonynations.ledger.book.Chapter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UrgencyTest
{
    @Test
    void designWorkedExampleOrdersByPriorityOverTimeLeft()
    {
        // docs/ledger/design.md section 7.1: 40, 4.0, 1.0, 0.6.
        final Urgency.Pending twoDays = new Urgency.Pending("a", Alert.Priority.DECISION, 2, 1);
        final Urgency.Pending critical = new Urgency.Pending("b", Alert.Priority.CRITICAL, 5, 1);
        final Urgency.Pending half = new Urgency.Pending("c", Alert.Priority.DECISION, 0.5, 1);
        final Urgency.Pending now = new Urgency.Pending("d", Alert.Priority.DECISION, 0.01, 1);
        assertEquals(1.0, Urgency.score(twoDays), 1e-9);
        assertEquals(0.6, Urgency.score(critical), 1e-9);
        assertEquals(4.0, Urgency.score(half), 1e-9);
        assertEquals(40.0, Urgency.score(now), 1e-9);
        assertEquals(List.of("d", "c", "a", "b"), Urgency.order(List.of(twoDays, critical, half, now)).stream().map(Urgency.Pending::id).toList());
    }

    @Test
    void noDeadlineSortsLastOldestFirst()
    {
        final Urgency.Pending later = new Urgency.Pending("late", Alert.Priority.CRITICAL, -1, 9);
        final Urgency.Pending older = new Urgency.Pending("old", Alert.Priority.INFO, -1, 3);
        final Urgency.Pending far = new Urgency.Pending("far", Alert.Priority.INFO, 300, 20);
        assertEquals(List.of("far", "old", "late"), Urgency.order(List.of(later, older, far)).stream().map(Urgency.Pending::id).toList());
    }

    @Test
    void chronicleSequenceSurvivesFoldingAndReload()
    {
        final Chronicle c = new Chronicle();
        for (int d = 1; d <= 5; d++)
        {
            c.add(new Chronicle.Entry(d, Chapter.WAR, "k", List.of(), List.of(), ""));
        }
        assertEquals(5, c.added());
        assertEquals(4, c.seq(4));
        c.compress(5, 2); // days 1 and 2 fold into the month
        assertEquals(3, c.entries().size());
        assertEquals(5, c.added());
        assertEquals(2, c.seq(0));
        final Chronicle back = new Chronicle();
        back.restore(c.entries(), c.summaries());
        back.added(c.added());
        assertEquals(4, back.seq(2));
        back.added(1); // never below what is kept
        assertEquals(3, back.added());
    }
}
