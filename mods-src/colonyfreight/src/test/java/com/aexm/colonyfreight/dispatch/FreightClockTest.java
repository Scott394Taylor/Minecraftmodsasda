package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreightClockTest
{
    private static final long DAY = FreightClock.TICKS_PER_DAY;

    @AfterEach
    void reset()
    {
        FreightClock.use(null);
    }

    /** Runs the game for {@code ticks} ticks with the daylight cycle on (or off), one observation per tick. */
    private static long[] run(final FreightClock c, final long game, final long dayTime, final int ticks, final boolean daylight)
    {
        long g = game;
        long d = dayTime;
        for (int i = 0; i < ticks; i++)
        {
            g++;
            if (daylight)
            {
                d++;
            }
            c.observe(g, d);
        }
        return new long[] {g, d};
    }

    @Test
    void noWorldMeansOneDayPer24000GameTicks()
    {
        final FreightClock c = FreightClock.current();
        assertEquals(0, c.day(23999));
        assertEquals(1, c.day(24000));
        assertEquals(-1, c.day(-1));
        assertEquals(3 * DAY, c.span(10 * DAY, 3));
        assertEquals(1, KpiDays.dayOf(DAY));
    }

    @Test
    void sleptNightIsADay()
    {
        final FreightClock c = new FreightClock();
        c.observe(1000, 1000);
        long[] t = run(c, 1000, 1000, 12000, true); // to dusk: game 13000, day time 13000
        assertEquals(0, c.day(t[0]));
        // sleep: the time of day jumps to the next morning in one tick
        final long wake = t[0] + 1;
        assertTrue(c.observe(wake, DAY));
        assertEquals(1, c.day(wake));
        assertEquals(0, c.day(t[0]));
        t = run(c, wake, DAY, 100, true);
        assertEquals(DAY + 100, c.sun(t[0]));
        // one day back from now reaches back past the slept night to before the jump
        final long cut = c.cutoff(t[0], 1);
        assertTrue(cut <= t[0] - 100, "cutoff " + cut);
        assertEquals(100, cut, "100 ticks after waking, a day back is 100 ticks into the previous day");
        assertEquals(1.0, c.daysBetween(cut, t[0]), 1e-4);
    }

    @Test
    void stoppedSunStopsDays()
    {
        final FreightClock c = new FreightClock();
        c.observe(0, 0);
        long[] t = run(c, 0, 0, 2000, true);
        t = run(c, t[0], t[1], 50000, false); // doDaylightCycle false: more than two game days pass
        assertEquals(2000, c.sun(t[0]));
        assertEquals(0, c.day(t[0]));
        assertTrue(c.size() <= 3, "a long stop is one segment, size " + c.size());
        t = run(c, t[0], t[1], 23000, true);
        assertEquals(1, c.day(t[0]));
    }

    @Test
    void timeSetBackwardsNeverRewinds()
    {
        final FreightClock c = new FreightClock();
        c.observe(0, 5 * DAY + 100);
        assertEquals(5, c.day(0));
        c.observe(1, 1000); // /time set 1000
        assertEquals(5 * DAY + 100, c.sun(1));
        final long[] t = run(c, 1, 1000, 10, true);
        assertEquals(5 * DAY + 110, c.sun(t[0]));
        assertTrue(c.sun(t[0]) >= c.sun(0));
    }

    @Test
    void ticksBeforeTheFirstReadingKeepTheirAge()
    {
        final FreightClock c = new FreightClock();
        c.observe(10 * DAY, 3 * DAY);
        assertEquals(DAY, c.sun(8 * DAY));
        assertEquals(10 * DAY - 2 * DAY, c.cutoff(10 * DAY, 2));
    }

    @Test
    void sunNeverDecreasesAcrossAJump()
    {
        final FreightClock c = new FreightClock();
        c.observe(0, 0);
        run(c, 0, 0, 10, true);
        c.observe(20, 50_000); // skipped observations, then a jump
        long prev = Long.MIN_VALUE;
        for (long g = -5; g <= 30; g++)
        {
            final long s = c.sun(g);
            assertTrue(s >= prev, "at " + g);
            prev = s;
        }
        assertEquals(50_000, c.sun(20));
    }

    @Test
    void saveAndLoad()
    {
        final FreightClock c = new FreightClock();
        c.observe(100, 100);
        run(c, 100, 100, 50, true);
        c.observe(151, 2 * DAY);
        final FreightClock back = FreightClock.decode(c.encode());
        assertEquals(c.sun(151), back.sun(151));
        assertEquals(c.sun(120), back.sun(120));
        // continues where it stopped: the next tick is not a jump
        assertFalse(back.observe(152, 2 * DAY + 1));
        assertEquals(2 * DAY + 1, back.sun(152));
        assertEquals(0, FreightClock.decode(new long[] {9, 1, 2}).size());
        assertEquals(0, FreightClock.decode(null).size());
    }

    @Test
    void kpiDaysUseTheCurrentClock()
    {
        final FreightClock c = new FreightClock();
        c.observe(0, 0);
        c.observe(1, DAY); // slept straight away
        FreightClock.use(c);
        final KpiDays days = new KpiDays();
        days.addStacks(0, 1);
        days.addStacks(1, 2);
        assertEquals(1, days.get(0L).stacks);
        assertEquals(2, days.get(1L).stacks);
    }
}
