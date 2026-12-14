package com.aexm.colonyfreight.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepClockTest
{
    @Test
    void unmeasuredStepAlwaysFitsThenAverageDecides()
    {
        final StepClock clock = new StepClock(2);
        assertTrue(clock.fits(0, 900, 1000), "never measured: run it and measure");
        clock.record(0, 400);
        assertEquals(400, clock.estimate(0));
        assertFalse(clock.fits(0, 700, 1000), "700 + 400 is past the deadline");
        assertTrue(clock.fits(0, 600, 1000));
        assertTrue(clock.fits(1, 999, 1000), "kinds are separate");
    }

    @Test
    void movingAverageCountsEachMeasurementAQuarter()
    {
        final StepClock clock = new StepClock(1);
        clock.record(0, 400);
        clock.record(0, 800);
        assertEquals(500, clock.estimate(0));
        clock.record(0, 100);
        assertEquals(400, clock.estimate(0));
        clock.reset();
        assertEquals(0, clock.estimate(0));
    }
}
