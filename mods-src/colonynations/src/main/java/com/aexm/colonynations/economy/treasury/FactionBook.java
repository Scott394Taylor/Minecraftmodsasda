package com.aexm.colonynations.economy.treasury;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A faction's income and expense by category, one row per day, the last {@link #DAYS} days (docs/economy/design.md
 * sections 2.2 and 2.8). "In" is money that entered the faction's funds (its treasury and, for an AI faction, its
 * capital's purse) from anywhere else; "out" is money that left them. {@link #toFactions} is the part of "out" that
 * went to another faction's funds (a move, not spending).
 */
public final class FactionBook
{
    public static final int DAYS = 30;

    public static final class DayRow
    {
        public long day;
        public Map<String, Double> in = new LinkedHashMap<>();
        public Map<String, Double> out = new LinkedHashMap<>();
        public double toFactions;

        public DayRow()
        {
        }

        DayRow(final long day)
        {
            this.day = day;
        }

        void repair()
        {
            if (in == null) in = new LinkedHashMap<>();
            if (out == null) out = new LinkedHashMap<>();
        }
    }

    public List<DayRow> days = new ArrayList<>();

    DayRow row(final long day)
    {
        final DayRow last = days.isEmpty() ? null : days.get(days.size() - 1);
        if (last != null && last.day == day)
        {
            return last;
        }
        final DayRow r = new DayRow(day);
        days.add(r);
        days.removeIf(x -> x.day <= day - DAYS);
        return r;
    }

    /** Totals by category over the days in the window ending on {@code day} (inclusive). */
    public Map<String, Double> total(final boolean income, final long day, final int window)
    {
        final Map<String, Double> t = new LinkedHashMap<>();
        for (final DayRow r : days)
        {
            if (r.day > day - window && r.day <= day)
            {
                (income ? r.in : r.out).forEach((k, v) -> t.merge(k, v, Double::sum));
            }
        }
        return t;
    }

    /**
     * Design 2.8: (money in - money moved to other factions) / window, over the last {@code window} days ending on
     * {@code day}. Spending (upkeep, sinks) is not subtracted.
     */
    public double income(final long day, final int window)
    {
        double in = 0;
        double moved = 0;
        for (final DayRow r : days)
        {
            if (r.day > day - window && r.day <= day)
            {
                for (final double v : r.in.values())
                {
                    in += v;
                }
                moved += r.toFactions;
            }
        }
        return window <= 0 ? 0 : (in - moved) / window;
    }

    public void repair()
    {
        if (days == null) days = new ArrayList<>();
        days.removeIf(java.util.Objects::isNull);
        days.forEach(DayRow::repair);
    }
}
