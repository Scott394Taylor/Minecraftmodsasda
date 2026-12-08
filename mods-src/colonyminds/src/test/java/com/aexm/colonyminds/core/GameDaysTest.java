package com.aexm.colonyminds.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The day rule: a slept night is a day (Realm Ledger Q-L1, 2026-12-08). */
class GameDaysTest
{
    @Test
    void dayIndexFollowsTheClock()
    {
        assertEquals(0, GameDays.dayOf(0));
        assertEquals(0, GameDays.dayOf(23999));
        assertEquals(1, GameDays.dayOf(24000));
        // Sleeping from 13000 jumps dayTime to the next 24000 boundary: a new day.
        assertEquals(GameDays.dayOf(13000) + 1, GameDays.dayOf(24000));
        assertEquals(-1, GameDays.dayOf(-1));
    }

    @Test
    void sevenDayBudgetWindow()
    {
        assertTrue(GameDays.withinLastDays(10, 10, 7));
        assertTrue(GameDays.withinLastDays(4, 10, 7));
        assertFalse(GameDays.withinLastDays(3, 10, 7));
        // Clock set back with /time: a stamp "in the future" no longer blocks.
        assertFalse(GameDays.withinLastDays(12, 10, 7));
    }

    @Test
    void newDayAlsoAfterTheClockMovesBack()
    {
        assertTrue(GameDays.isNewDay(Long.MIN_VALUE, 0));
        assertFalse(GameDays.isNewDay(5, 5));
        assertTrue(GameDays.isNewDay(5, 6));
        assertTrue(GameDays.isNewDay(5, 2));
    }
}
