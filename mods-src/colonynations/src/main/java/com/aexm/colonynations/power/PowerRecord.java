package com.aexm.colonynations.power;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One faction's saved Balance of Power (spec 04 "BoP snapshots per faction (daily) ... versioned"; WorldState.power).
 * Plain data so it saves as JSON with the rest of the world state. {@code points} keeps the daily BoP and emerald funds
 * of the last {@code trend.days} days (oldest first) for the trend and the income input.
 */
public final class PowerRecord
{
    public static final int VERSION = 1;

    public int version = VERSION;
    /** Day of the last computation; -1 before the first. */
    public long day = -1;
    public double bop;
    public int rank;
    /** Factions ranked that day. */
    public int of;
    public double military;
    public double militaryLatent;
    public double militaryMobilized;
    public double diplomacy;
    public double diplomacyLatent;
    public double diplomacyMobilized;
    public double economics;
    public double economicsLatent;
    public double economicsMobilized;
    /** Raw and normalized inputs of the last computation, by key name ("military.mobilized.host"). */
    public Map<String, Double> raw = new LinkedHashMap<>();
    public Map<String, Double> normalized = new LinkedHashMap<>();
    public List<Point> points = new ArrayList<>();

    /** One day of history. */
    public static final class Point
    {
        public long day;
        public double bop;
        public double funds;

        public Point()
        {
        }

        public Point(final long day, final double bop, final double funds)
        {
            this.day = day;
            this.bop = bop;
            this.funds = funds;
        }
    }

    public double pillar(final Pillar p)
    {
        return switch (p)
        {
            case MILITARY -> military;
            case DIPLOMACY -> diplomacy;
            case ECONOMICS -> economics;
        };
    }

    public double latent(final Pillar p)
    {
        return switch (p)
        {
            case MILITARY -> militaryLatent;
            case DIPLOMACY -> diplomacyLatent;
            case ECONOMICS -> economicsLatent;
        };
    }

    public double mobilized(final Pillar p)
    {
        return switch (p)
        {
            case MILITARY -> militaryMobilized;
            case DIPLOMACY -> diplomacyMobilized;
            case ECONOMICS -> economicsMobilized;
        };
    }

    /** The oldest stored point within {@code days} of {@code day}, or null. */
    public Point oldest(final long day, final int days)
    {
        for (final Point p : points)
        {
            if (p.day >= day - days && p.day <= day)
            {
                return p;
            }
        }
        return null;
    }

    /** BoP change from the oldest point within {@code days} to the last computation (0 with one point). */
    public double trend(final int days)
    {
        final Point first = oldest(day, days);
        return first == null ? 0 : bop - first.bop;
    }

    /** Days the trend spans. */
    public long trendDays(final int days)
    {
        final Point first = oldest(day, days);
        return first == null ? 0 : day - first.day;
    }

    /** "rising", "falling" or "stable" (spec 04 1.2), by the threshold in BoP points. */
    public String trendId(final int days, final double threshold)
    {
        final double t = trend(days);
        return t >= threshold ? "rising" : t <= -threshold ? "falling" : "stable";
    }

    /** Emeralds gained per day since the oldest point within {@code days} (spec 04 1.1 "income"; 0 without history). */
    public static double income(final PowerRecord r, final long day, final int days, final double fundsNow)
    {
        if (r == null)
        {
            return 0;
        }
        final Point first = r.oldest(day, days);
        if (first == null || first.day >= day)
        {
            return 0;
        }
        return (fundsNow - first.funds) / (day - first.day);
    }

    /** Records today's numbers and keeps only the last {@code days} days of points (replacing today's if recomputed). */
    public void record(final long today, final double funds, final int days)
    {
        if (!points.isEmpty() && points.get(points.size() - 1).day == today)
        {
            points.remove(points.size() - 1);
        }
        points.add(new Point(today, bop, funds));
        points.removeIf(p -> p.day < today - days || p.day > today);
    }

    public void repair()
    {
        if (raw == null) raw = new LinkedHashMap<>();
        if (normalized == null) normalized = new LinkedHashMap<>();
        if (points == null) points = new ArrayList<>();
    }
}
