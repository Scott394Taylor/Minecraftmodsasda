package com.aexm.colonynations.overhaul;

/**
 * The one clock spec 10's daily rules read (docs/overhaul/design.md 13.1, D-V15): the overhaul day is the overworld's
 * game time (total ticks, which sleeping and {@code /time} do not move) divided by 24,000. If Scott answers Q-L1 / Q-V5
 * that a slept night counts, only this class changes. The server sets the game time each tick; pure tests set it or
 * pass days directly.
 */
public final class OverhaulClock
{
    public static final long TICKS_PER_DAY = 24_000L;

    private static volatile long gameTime = -1;

    private OverhaulClock()
    {
    }

    /** Called by the server each tick with the overworld's game time. */
    public static void set(final long overworldGameTime)
    {
        gameTime = overworldGameTime;
    }

    /** The overworld game time last seen, or -1 before the first tick. */
    public static long gameTime()
    {
        return gameTime;
    }

    /** Today's overhaul day, or -1 before the first tick. */
    public static long day()
    {
        final long t = gameTime;
        return t < 0 ? -1 : dayOf(t);
    }

    /** The overhaul day of a game time. */
    public static long dayOf(final long overworldGameTime)
    {
        return Math.floorDiv(Math.max(0, overworldGameTime), TICKS_PER_DAY);
    }

    /** Server stop. */
    public static void clear()
    {
        gameTime = -1;
    }
}
