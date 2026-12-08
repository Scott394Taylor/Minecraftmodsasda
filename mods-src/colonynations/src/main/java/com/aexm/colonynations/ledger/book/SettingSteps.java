package com.aexm.colonynations.ledger.book;

import java.util.List;

/**
 * How World Settings (spec 09 "Index and Settings"; docs/ledger/design.md section 24) change a number or a choice with
 * one button: free of Minecraft classes so it is tested without a game. A number moves by a round step (1, 2 or 5 times
 * a power of ten) of about a fiftieth of its range and stays inside the range; a choice moves to the next allowed one.
 */
public final class SettingSteps
{
    /** A range wider than this is treated as open (Integer.MAX_VALUE and the like): the step follows the value instead. */
    private static final double OPEN_RANGE = 1_000_000;

    private SettingSteps()
    {
    }

    /** The largest of 1, 2, 5 x 10^k that is at most {@code x} (x > 0), else the smallest step, 1e-6. */
    public static double nice(final double x)
    {
        if (!(x > 0) || Double.isInfinite(x))
        {
            return 1e-6;
        }
        final double p = Math.pow(10, Math.floor(Math.log10(x)));
        final double m = x / p;
        final double base = m >= 5 ? 5 : m >= 2 ? 2 : 1;
        return Math.max(1e-6, base * p);
    }

    /** The step for a value in [min, max] (either may be null for no bound); whole numbers step by at least 1. */
    public static double step(final double current, final Double min, final Double max, final boolean whole)
    {
        final double raw;
        if (min != null && max != null && max - min > 0 && max - min <= OPEN_RANGE)
        {
            raw = (max - min) / 50.0;
        }
        else
        {
            raw = Math.max(Math.abs(current), whole ? 10 : 1) / 10.0;
        }
        final double s = nice(raw);
        return whole ? Math.max(1, Math.round(s)) : s;
    }

    /** {@code current} moved one step up ({@code dir} > 0) or down, kept in [min, max], and rounded to 6 decimals. */
    public static double move(final double current, final Double min, final Double max, final boolean whole, final int dir)
    {
        double v = current + (dir > 0 ? 1 : -1) * step(current, min, max, whole);
        if (min != null)
        {
            v = Math.max(min, v);
        }
        if (max != null)
        {
            v = Math.min(max, v);
        }
        return whole ? Math.round(v) : Math.round(v * 1e6) / 1e6;
    }

    /** The choice after {@code current} among {@code allowed}, wrapping round; the first when current is not allowed. */
    public static <T> T next(final List<T> allowed, final T current)
    {
        if (allowed.isEmpty())
        {
            return current;
        }
        final int i = allowed.indexOf(current);
        return allowed.get(i < 0 ? 0 : (i + 1) % allowed.size());
    }

    /** One line of a long config comment: its lines joined with spaces and cut at {@code max} characters. */
    public static String shortComment(final String comment, final int max)
    {
        if (comment == null)
        {
            return "";
        }
        final String joined = comment.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").strip();
        return joined.length() <= max ? joined : joined.substring(0, Math.max(0, max - 3)).stripTrailing() + "...";
    }
}
