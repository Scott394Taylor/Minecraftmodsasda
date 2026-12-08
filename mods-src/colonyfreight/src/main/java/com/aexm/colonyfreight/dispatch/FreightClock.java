package com.aexm.colonyfreight.dispatch;

import java.util.ArrayList;
import java.util.List;

/**
 * Colony Freight's one day definition (single-player audit SP-3, Scott's answer to Q-L1 on 2026-12-08: "a slept
 * night is a day"). Days follow the sun: the overworld's time of day ({@code dayTime}), like Colony Nations' days.
 * <p>
 * Everything Colony Freight stores is stamped with {@code gameTime} (elapsed ticks), and durations (lead time, wait
 * time, ETA, intervals) stay in game ticks, so a slept night never makes a courier look late. Only "days" go through
 * this clock: per-day KPIs, 7-day trends, the daily cycle count, and day windows (ledger retention, ABC and dead
 * stock, demand per day, Depot lead days).
 * <p>
 * The clock maps a game tick to "sun time", a counter that moves with {@code dayTime}:
 * <ul>
 *     <li>it runs with the game while the daylight cycle runs;</li>
 *     <li>it jumps forward when the night is slept or {@code /time add} is used;</li>
 *     <li>it stops while {@code doDaylightCycle} is false (the sun stops, so days stop, as in Colony Nations);</li>
 *     <li>it never runs backwards: {@code /time set} to an earlier time is ignored (Colony Nations does the same).</li>
 * </ul>
 * The map is kept as a short list of segments, one added per jump, stop or restart. Before the first segment the
 * clock is assumed to have run with the game, so ledger entries from older builds keep their age.
 * Only touched on the server thread. Pure Java, unit-tested in {@code FreightClockTest}.
 */
public final class FreightClock
{
    public static final long TICKS_PER_DAY = 24000L;
    /** Segments kept; one is added per slept night or clock change, so this covers far more than any day window. */
    static final int MAX_POINTS = 256;
    private static final long UNSET = Long.MIN_VALUE;
    private static final long FORMAT = 1;

    private static final FreightClock NONE = new FreightClock();
    private static FreightClock current = NONE;

    /** Start of a segment: from game tick {@code game}, sun time is {@code sun}, then runs with the game or stands. */
    record Point(long game, long sun, boolean running)
    {
    }

    private final List<Point> points = new ArrayList<>();
    private long lastGame = UNSET;
    private long lastDayTime;
    private long lastSun;

    /** The clock of the running world; with no world it maps every tick to itself (one day = 24000 game ticks). */
    public static FreightClock current()
    {
        return current;
    }

    /** Called by the scheduler with the world's clock; {@code null} on server stop. */
    public static void use(final FreightClock clock)
    {
        current = clock == null ? NONE : clock;
    }

    /**
     * Reads the overworld clock once per server tick.
     *
     * @return true when the map changed (a segment was added), so the save should be marked dirty
     */
    public boolean observe(final long gameTime, final long dayTime)
    {
        if (lastGame == UNSET)
        {
            final long start = points.isEmpty() ? dayTime : sun(gameTime);
            lastGame = gameTime;
            lastDayTime = dayTime;
            lastSun = start;
            if (points.isEmpty())
            {
                points.add(new Point(gameTime, start, true));
                return true;
            }
            return false;
        }
        final long dg = gameTime - lastGame;
        if (dg <= 0)
        {
            if (dg < 0)
            {
                // Game time went back (another save swapped in?): restart the map here, keeping the day count.
                points.clear();
                points.add(new Point(gameTime, lastSun, true));
                lastGame = gameTime;
                lastDayTime = dayTime;
                return true;
            }
            lastDayTime = dayTime;
            return false;
        }
        final long ds = Math.max(0, dayTime - lastDayTime);
        final long sunNow = lastSun + ds;
        final Point cur = points.get(points.size() - 1);
        final long expected = cur.running() ? cur.sun() + (gameTime - cur.game()) : cur.sun();
        boolean changed = false;
        if (sunNow != expected)
        {
            points.add(new Point(gameTime, sunNow, ds > 0));
            while (points.size() > MAX_POINTS)
            {
                points.remove(0);
            }
            changed = true;
        }
        lastGame = gameTime;
        lastDayTime = dayTime;
        lastSun = sunNow;
        return changed;
    }

    /** Sun time at a game tick; never decreases as the tick grows. */
    public long sun(final long game)
    {
        if (points.isEmpty())
        {
            return game;
        }
        final int i = indexAtOrBefore(game);
        if (i < 0)
        {
            final Point first = points.get(0);
            return first.sun() - (first.game() - game);
        }
        final Point p = points.get(i);
        long v = p.running() ? p.sun() + (game - p.game()) : p.sun();
        if (i + 1 < points.size())
        {
            v = Math.min(v, points.get(i + 1).sun());
        }
        return v;
    }

    /** The day a game tick falls in: whole sun days. Days start at sunrise ({@code dayTime} 0, 24000, ...). */
    public long day(final long game)
    {
        return Math.floorDiv(sun(game), TICKS_PER_DAY);
    }

    /** Days between two game ticks, by the sun (fractional). */
    public double daysBetween(final long fromGame, final long toGame)
    {
        return (sun(toGame) - sun(fromGame)) / (double) TICKS_PER_DAY;
    }

    /** The first game tick of the last {@code days} days by the sun, counted back from {@code now} (never after now). */
    public long cutoff(final long now, final double days)
    {
        final long target = sun(now) - Math.round(days * TICKS_PER_DAY);
        if (points.isEmpty())
        {
            return Math.min(now, target);
        }
        // last segment that starts below the target
        int i = points.size() - 1;
        while (i >= 0 && points.get(i).sun() >= target)
        {
            i--;
        }
        final long g;
        if (i < 0)
        {
            final Point first = points.get(0);
            g = first.game() - (first.sun() - target);
        }
        else
        {
            final Point p = points.get(i);
            final long next = i + 1 < points.size() ? points.get(i + 1).game() : Long.MAX_VALUE;
            g = p.running() ? Math.min(p.game() + (target - p.sun()), next) : next;
        }
        return Math.min(g, now);
    }

    /** Game ticks covered by the last {@code days} days by the sun, up to {@code now}; for windows given in ticks. */
    public long span(final long now, final double days)
    {
        return Math.max(0, now - cutoff(now, days));
    }

    private int indexAtOrBefore(final long game)
    {
        int lo = 0;
        int hi = points.size() - 1;
        int found = -1;
        while (lo <= hi)
        {
            final int mid = (lo + hi) >>> 1;
            if (points.get(mid).game() <= game)
            {
                found = mid;
                lo = mid + 1;
            }
            else
            {
                hi = mid - 1;
            }
        }
        return found;
    }

    int size()
    {
        return points.size();
    }

    /** For the save: {@code [format, lastGame, lastDayTime, lastSun, n, (game, sun, running)*n]}. */
    public long[] encode()
    {
        final long[] out = new long[5 + 3 * points.size()];
        out[0] = FORMAT;
        out[1] = lastGame;
        out[2] = lastDayTime;
        out[3] = lastSun;
        out[4] = points.size();
        int k = 5;
        for (final Point p : points)
        {
            out[k++] = p.game();
            out[k++] = p.sun();
            out[k++] = p.running() ? 1 : 0;
        }
        return out;
    }

    /** Reads {@link #encode()}; anything unreadable gives a fresh clock (it starts again from the world's time). */
    public static FreightClock decode(final long[] in)
    {
        final FreightClock c = new FreightClock();
        if (in == null || in.length < 5 || in[0] != FORMAT)
        {
            return c;
        }
        final long n = in[4];
        if (n < 0 || n > MAX_POINTS || in.length != 5 + 3 * n)
        {
            return c;
        }
        for (int k = 0; k < n; k++)
        {
            c.points.add(new Point(in[5 + 3 * k], in[6 + 3 * k], in[7 + 3 * k] != 0));
        }
        c.lastGame = c.points.isEmpty() ? UNSET : in[1];
        c.lastDayTime = in[2];
        c.lastSun = in[3];
        return c;
    }
}
