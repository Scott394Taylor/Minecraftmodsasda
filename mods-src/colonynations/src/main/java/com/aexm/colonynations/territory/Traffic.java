package com.aexm.colonynations.territory;

import java.util.HashMap;
import java.util.Map;

/**
 * Crossing traffic between factions (spec 03 section 4: "caravans, missionaries, and citizens crossing per day";
 * docs/territory/design.md section 10.1): how many crossings each pair had over the last {@link #DAYS} days, as a mean
 * per day. The service records caravans sent between two factions and players who step from one faction's land straight
 * into another's. Missionaries wait for module 07, and MineColonies citizens do not travel between colonies, so neither
 * is counted. Kept in memory only (a restart starts from zero). Pure.
 */
public final class Traffic
{
    public static final int DAYS = 7;

    /** Pair key to counts per day of the ring (index day mod DAYS) and the day each slot holds. */
    private final Map<String, long[]> counts = new HashMap<>();
    private final Map<String, long[]> slotDays = new HashMap<>();

    /** One crossing between {@code a} and {@code b} on {@code day} (order-free). */
    public void record(final String a, final String b, final long day)
    {
        if (a == null || b == null || a.equals(b))
        {
            return;
        }
        final String k = BorderDay.key(a, b);
        final long[] c = counts.computeIfAbsent(k, x -> new long[DAYS]);
        final long[] d = slotDays.computeIfAbsent(k, x -> filled(-1));
        final int slot = (int) Math.floorMod(day, DAYS);
        if (d[slot] != day)
        {
            d[slot] = day;
            c[slot] = 0;
        }
        c[slot]++;
    }

    private static long[] filled(final long v)
    {
        final long[] a = new long[DAYS];
        java.util.Arrays.fill(a, v);
        return a;
    }

    /** Mean crossings per day over the {@link #DAYS} days before {@code day} (today not yet complete is left out). */
    public double perDay(final String a, final String b, final long day)
    {
        final String k = BorderDay.key(a, b);
        final long[] c = counts.get(k);
        final long[] d = slotDays.get(k);
        if (c == null)
        {
            return 0;
        }
        long sum = 0;
        for (int i = 0; i < DAYS; i++)
        {
            if (d[i] >= day - DAYS && d[i] < day)
            {
                sum += c[i];
            }
        }
        return sum / (double) DAYS;
    }

    public void clear()
    {
        counts.clear();
        slotDays.clear();
    }
}
