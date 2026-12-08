package com.aexm.colonynations.overhaul;

/**
 * The one clock spec 10's daily rules read (docs/overhaul/design.md 13.1, D-V15, D-V113): the overhaul day is the
 * overworld's day time divided by 24,000, the same count as Colony Nations' own day, so a slept night is a day (Scott's
 * answer to Q-L1 / Q-V5, 2026-12-08). Until then it counted game time (total ticks). The server sets the day time each
 * tick; pure tests set it or pass days directly. A backward {@code /time set} makes the day smaller; the daily rules
 * then wait until it passes the last day they ran (R-V74).
 */
public final class OverhaulClock
{
    public static final long TICKS_PER_DAY = 24_000L;

    /** The overworld's day time (ticks; slept nights and {@code /time} move it), or -1. */
    private static volatile long dayTime = -1;

    private OverhaulClock()
    {
    }

    /** Called by the server each tick with the overworld's day time ({@code Level#getDayTime}). */
    public static void set(final long overworldDayTime)
    {
        dayTime = overworldDayTime;
    }

    /** The overworld day time last seen, or -1 before the first tick. */
    public static long dayTime()
    {
        return dayTime;
    }

    /** Today's overhaul day, or -1 before the first tick. */
    public static long day()
    {
        final long t = dayTime;
        return t < 0 ? -1 : dayOf(t);
    }

    /** The overhaul day of a day time. */
    public static long dayOf(final long overworldDayTime)
    {
        return Math.floorDiv(Math.max(0, overworldDayTime), TICKS_PER_DAY);
    }

    /** Server stop. */
    public static void clear()
    {
        dayTime = -1;
    }
}
