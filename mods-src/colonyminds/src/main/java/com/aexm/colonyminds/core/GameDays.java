package com.aexm.colonyminds.core;

/**
 * One day rule for Colony Minds, matching the faction modules (Scott, 2026-12-08, Realm Ledger Q-L1:
 * "a slept night is a day"): a day is {@code floor(dayTime / 24000)} of the overworld clock. Sleeping moves the
 * clock to morning, so it starts a new day; {@code /time set} can move it either way, which callers must tolerate.
 * <p>
 * Durations that are not "days" (hazard half-life, dwell times, cooldowns) stay in elapsed game ticks.
 * Pure Java so it is unit-tested without Minecraft.
 */
public final class GameDays
{
    public static final long TICKS_PER_DAY = 24000L;

    private GameDays()
    {
    }

    /** Day index for a {@code Level#getDayTime()} value. */
    public static long dayOf(final long dayTime)
    {
        return Math.floorDiv(dayTime, TICKS_PER_DAY);
    }

    /**
     * Whether something recorded on {@code stampDay} falls inside the last {@code days} days ending {@code today}
     * (today counts). A stamp after today (the clock was set back) is treated as outside, so it never blocks forever.
     */
    public static boolean withinLastDays(final long stampDay, final long today, final int days)
    {
        return stampDay <= today && today - stampDay < days;
    }

    /** True once per new day index; also true when the clock moved backwards to a different day. */
    public static boolean isNewDay(final long lastDay, final long today)
    {
        return lastDay != today;
    }
}
