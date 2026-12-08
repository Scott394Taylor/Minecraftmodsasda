package com.aexm.colonynations.ledger.track;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LedgerClockTest
{
    @Test
    void normalTickMovesByOne()
    {
        assertEquals(1, LedgerClock.step(1000, 1001));
    }

    @Test
    void sleptNightMovesByTheWholeJump()
    {
        // sleeping at 12542 wakes at the next dawn, 24000 later in total
        assertEquals(24000 - 12542, LedgerClock.step(12542, 24000));
    }

    @Test
    void unknownStandingStillOrBackwardsMovesByOne()
    {
        assertEquals(1, LedgerClock.step(-1, 5000));
        assertEquals(1, LedgerClock.step(5000, 5000));
        assertEquals(1, LedgerClock.step(30000, 1000));
    }
}
