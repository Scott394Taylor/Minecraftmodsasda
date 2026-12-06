package com.aexm.colonyrelations.core.life;

/**
 * The colony's own clock, in in-game hours. Every day-stamped fact in the mod (cooldowns, engagement days, timed
 * moods, event deadlines, the daily drift of Phase 1) is measured on it, not on the world's clock, for two reasons:
 * <ul>
 *     <li>the world's clock can jump: {@code /time set day} puts it back to day 0, and stamps taken on the old count
 *     would then lie years in the future (couples engaged forever, cooldowns that never end);</li>
 *     <li>a colony nobody is playing in is not simulated by MineColonies either, so that time should not count.</li>
 * </ul>
 * The clock starts equal to the world's hour count (so the day stamps written by Phase 1 stay valid), follows it while
 * the colony is active, and ignores backward or very large jumps. Pure arithmetic, unit tested.
 */
public final class LifeClock
{
    /** Mark: the colony clock, hours. */
    public static final String CLOCK = "clock";
    /** Mark: the world hour the clock was last compared with. */
    public static final String SEEN = "seen";
    /** Mark: the last colony-clock hour the life paths have processed. */
    public static final String HOUR = "hour";
    /** A forward jump of more than this many hours (60 in-game days) is treated like a clock change, not lived through. */
    public static final long MAX_JUMP_HOURS = 24L * 60L;

    private LifeClock()
    {
    }

    /** Hours the colony clock moves when the world clock went from {@code seen} to {@code world}. */
    public static long step(final long seen, final long world)
    {
        final long delta = world - seen;
        return delta < 0 || delta > MAX_JUMP_HOURS ? 0 : delta;
    }

    public static long dayOf(final long clockHour)
    {
        return Math.floorDiv(clockHour, 24L);
    }

    /**
     * Time of day (0-23, where 6 is sunrise, as on a Minecraft clock) of a colony-clock hour, given the current
     * colony and world clocks. After a jump the two differ by a constant, so leisure hours still follow the sun.
     */
    public static int timeOfDay(final long clockHour, final long clockNow, final long worldNow)
    {
        final long worldHour = worldNow - (clockNow - clockHour);
        return (int) ((Math.floorMod(worldHour, 24L) + 6L) % 24L);
    }
}
