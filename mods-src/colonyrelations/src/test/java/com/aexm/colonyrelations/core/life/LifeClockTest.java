package com.aexm.colonyrelations.core.life;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The colony clock: follows the world clock forward, ignores jumps, and still knows the time of day. */
class LifeClockTest
{
    @Test
    void followsTheWorldClockForward()
    {
        assertEquals(3, LifeClock.step(5, 8));
        assertEquals(0, LifeClock.step(8, 8));
        // Sleeping through a night is a normal forward step.
        assertEquals(10, LifeClock.step(1000, 1010));
        assertEquals(LifeClock.MAX_JUMP_HOURS, LifeClock.step(0, LifeClock.MAX_JUMP_HOURS));
    }

    @Test
    void ignoresAClockSetBackOrFarAhead()
    {
        // "/time set day" on day 200: the world count drops to hour 1; the colony clock does not move.
        assertEquals(0, LifeClock.step(200 * 24, 1));
        assertEquals(0, LifeClock.step(0, LifeClock.MAX_JUMP_HOURS + 1));
    }

    @Test
    void daysCountInWholeTwentyFourHours()
    {
        assertEquals(0, LifeClock.dayOf(0));
        assertEquals(0, LifeClock.dayOf(23));
        assertEquals(1, LifeClock.dayOf(24));
        assertEquals(-1, LifeClock.dayOf(-1));
    }

    @Test
    void timeOfDayFollowsTheSunEvenAfterAJump()
    {
        // No jump yet: both clocks agree. World hour 0 of a day is sunrise, 6 o'clock.
        assertEquals(6, LifeClock.timeOfDay(48, 48, 48));
        assertEquals(12, LifeClock.timeOfDay(54, 54, 54));
        assertEquals(5, LifeClock.timeOfDay(47, 47, 47));
        // After "/time set day" the colony clock reads 4800 while the world reads 1 (7 o'clock).
        assertEquals(7, LifeClock.timeOfDay(4800, 4800, 1));
        // An hour still being caught up, two hours behind now, was at 5 o'clock.
        assertEquals(5, LifeClock.timeOfDay(4798, 4800, 1));
    }

    @Test
    void aSleptNightIsADayLikeColonyNations()
    {
        // Q-L1 (Scott, 2026-12-08): a slept night counts as a day, as Colony Nations' dayTime / 24000 does.
        // Day 5, going to bed at dayTime 12,542 (world hour 12, 18 o'clock); vanilla wakes the world at the next
        // multiple of 24,000 ticks, the start of day 6 (world hour 0 of that day, sunrise).
        final long bed = Math.floorDiv(5L * 24000L + 12542L, 1000L);
        final long wake = Math.floorDiv(6L * 24000L, 1000L);
        final long step = LifeClock.step(bed, wake);
        assertEquals(12, step);
        // The colony clock, started equal to the world's hour count, crosses into the same day number Nations uses.
        assertEquals(Math.floorDiv(5L * 24000L + 12542L, 24000L), LifeClock.dayOf(bed));
        assertEquals(Math.floorDiv(6L * 24000L, 24000L), LifeClock.dayOf(bed + step));
        assertEquals(6, LifeClock.timeOfDay(bed + step, bed + step, wake));
    }
}
