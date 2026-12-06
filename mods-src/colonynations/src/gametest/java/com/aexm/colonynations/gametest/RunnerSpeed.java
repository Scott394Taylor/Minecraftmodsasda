package com.aexm.colonynations.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * How fast this machine is right now, against the CI runner the in-game time limits were set on.
 *
 * <p>The in-game tests assert wall-clock limits (a territory slice, a new day, a server tick). GitHub's hosted runners
 * differ in speed from run to run: on 2026-12-06 the same Balance of Power ranking of 48 factions took 4.57 ms in one
 * run and 12.23 ms in the next, and two runs failed a time limit that the same code passed minutes earlier or later
 * (docs/claude/ci-and-testing.md). So each limit is multiplied by {@link #factor}: 1 on a runner at least as fast as
 * the reference, more on a slower one, never more than {@link #MAX_FACTOR}. A limit is never tightened, and a change
 * that makes the code itself three times slower still fails on any runner.
 *
 * <p>The measure is the median wall time of a fixed piece of work of the kind the mod does (string keys in a hash map,
 * floating-point math, a sort), run nine times after a warm-up. It does not call the mod, so a slower mod cannot loosen
 * its own limits.
 */
final class RunnerSpeed
{
    /**
     * Median of {@link #once} on the reference runner, microseconds: the speed at which the limits hold as written.
     * Set from CI: PR #56's first run (job 146278212438) logged 2847 us and 2903 us, ranked 48 factions in 9.41 ms and
     * passed every time limit (docs/claude/ci-and-testing.md, "Time limits and runner speed").
     */
    static final double REFERENCE_MICROS = 2900;
    /** A limit is stretched at most this much, however slow the runner. */
    static final double MAX_FACTOR = 3.0;

    private static volatile double sink;
    private static boolean warm;

    private RunnerSpeed()
    {
    }

    /** The calibration now, microseconds (about 30 ms of work; the first call warms the JIT up first). */
    static double micros()
    {
        final int warmUps = warm ? 3 : 40;
        warm = true;
        for (int i = 0; i < warmUps; i++)
        {
            once();
        }
        final long[] t = new long[9];
        for (int i = 0; i < t.length; i++)
        {
            t[i] = once();
        }
        Arrays.sort(t);
        return t[t.length / 2] / 1000.0;
    }

    /** What to multiply a time limit by for a calibration of {@code micros}: 1 to {@link #MAX_FACTOR}. */
    static double factor(final double micros)
    {
        return Math.max(1.0, Math.min(MAX_FACTOR, micros / REFERENCE_MICROS));
    }

    /** For the test log. */
    static String describe(final double micros)
    {
        return String.format(Locale.ROOT, "runner speed: calibration %.0f us against a reference of %.0f us, time limits x %.2f", micros,
            REFERENCE_MICROS, factor(micros));
    }

    private static long once()
    {
        final long t0 = System.nanoTime();
        final Map<String, Double> m = new HashMap<>();
        double acc = 0;
        for (int i = 0; i < 40_000; i++)
        {
            final String k = "n" + (i % 512);
            m.merge(k, Math.sqrt(i + 1.0), Double::sum);
            acc += Math.exp(-(i % 97) / 40.0);
        }
        final List<Double> v = new ArrayList<>(m.values());
        Collections.sort(v);
        sink = acc + v.get(v.size() / 2);
        return System.nanoTime() - t0;
    }
}
