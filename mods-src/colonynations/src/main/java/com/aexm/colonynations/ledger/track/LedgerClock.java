package com.aexm.colonynations.ledger.track;

/**
 * How far the Ledger clock moves in one server tick (docs/ledger/design.md section 24, D-L51). Scott answered Q-L1 on
 * 2026-12-08: a slept night counts as a day for the faction systems. Colony Nations days already follow the sun
 * ({@code dayTime / 24000}), so the Ledger clock follows the overworld's time of day too: a normal tick moves it by one,
 * and when the time of day jumps forward (a slept night, {@code /time add}) it moves by the whole jump, so an alert that
 * lives one realm day is gone after one slept night as well. When the time of day stands still (the daylight cycle off)
 * or goes back ({@code /time set} to an earlier time), the clock still moves by one per tick: it never goes backwards,
 * and a paused game still freezes it (audit fix S09-2). Pure.
 */
public final class LedgerClock
{
    private LedgerClock()
    {
    }

    /**
     * The step for one server tick.
     *
     * @param lastDayTime the overworld's time of day at the previous tick, or a negative number when unknown (the first
     *                    tick after the server started)
     * @param dayTime     the overworld's time of day now
     * @return at least 1
     */
    public static long step(final long lastDayTime, final long dayTime)
    {
        if (lastDayTime < 0 || dayTime <= lastDayTime)
        {
            return 1;
        }
        return dayTime - lastDayTime;
    }
}
