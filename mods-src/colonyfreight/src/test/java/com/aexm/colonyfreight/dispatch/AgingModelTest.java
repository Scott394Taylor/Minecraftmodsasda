package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgingModelTest
{
    private final AgingModel m = AgingModel.DEFAULT;

    @Test
    void docsWorkedExample()
    {
        // docs/03 section 2: a Low pickup waiting 7 minutes (8400 ticks) = 14 steps = 700
        assertEquals(700, m.effective(PriorityClass.LOW, 8400));
        // a Normal delivery waiting 2.5 minutes (3000 ticks) = 5 steps = 1250
        assertEquals(1250, m.effective(PriorityClass.NORMAL, 3000));
        // a High builder delivery that just arrived
        assertEquals(2000, m.effective(PriorityClass.HIGH, 0));
    }

    @Test
    void partialStepsDoNotCount()
    {
        assertEquals(0, m.agingBonus(599));
        assertEquals(50, m.agingBonus(600));
        assertEquals(0, m.agingBonus(-50));
    }

    @Test
    void capStopsAging()
    {
        assertEquals(1500, m.agingBonus(10_000_000L));
    }

    @Test
    void lowOvertakesFreshNormalAfterTenMinutes()
    {
        assertTrue(m.effective(PriorityClass.LOW, 11_400) < PriorityClass.NORMAL.base());
        assertEquals(PriorityClass.NORMAL.base(), m.effective(PriorityClass.LOW, 12_000));
    }

    @Test
    void nothingAgesPastCritical()
    {
        assertTrue(m.effective(PriorityClass.NORMAL, Long.MAX_VALUE / 2) < PriorityClass.CRITICAL.base());
        assertTrue(m.effective(PriorityClass.LOW, Long.MAX_VALUE / 2) < PriorityClass.HIGH.base());
    }

    @Test
    void rejectsBadSettings()
    {
        assertThrows(IllegalArgumentException.class, () -> new AgingModel(0, 50, 100));
        assertThrows(IllegalArgumentException.class, () -> new AgingModel(10, -1, 100));
    }
}
