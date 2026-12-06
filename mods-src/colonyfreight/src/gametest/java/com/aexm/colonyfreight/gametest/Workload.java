package com.aexm.colonyfreight.gametest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * The benchmark's request schedule, fixed by a seed so the vanilla and the dispatch run get exactly the same orders.
 * <p>
 * Every consumer hut places {@code perHutPerDay} orders a day on average (Poisson arrivals) during the working
 * window, for a random item and size ({@link #NORMAL_LOAD} or {@link #HEAVY_LOAD}). On {@link #BUILDER_DAYS} the first consumer hut (the builder) also places one
 * large order of {@link #BUILDER_ORDER} stacks at once, which is what a builder does when it starts a new building.
 */
final class Workload
{
    static final long DAY = 24000;
    /** Working window: MineColonies citizens wake around tick 0 and go to bed around 12500. */
    static final long WINDOW_START = 1000;
    static final long WINDOW_END = 10000;
    /**
     * Orders per consumer hut per day. Heavy (6) was the first design; the first valid 10-day runs showed 8 level-1
     * couriers finish about 65 orders a day, so heavy (about 81 a day with builder orders) never catches up and lead
     * time is mostly backlog. Normal (3, about 45 a day) keeps couriers at roughly 70% of that capacity.
     */
    static final double NORMAL_LOAD = 3.0;
    static final double HEAVY_LOAD = 6.0;
    static final int[] SIZES = {8, 16, 32, 64};
    static final int[] BUILDER_DAYS = {1, 4, 7};
    static final long BUILDER_TIME = 2000;
    static final int BUILDER_ORDER = 30;

    /** One request: when (ticks after the run starts), which consumer hut, which item, how many. */
    record Order(long tick, int hut, int item, int count, boolean builder)
    {
    }

    private Workload()
    {
    }

    static List<Order> schedule(final long seed, final int days, final int huts, final int items, final double perHutPerDay)
    {
        final Random rng = new Random(seed);
        final List<Order> out = new ArrayList<>();
        for (int day = 0; day < days; day++)
        {
            for (int hut = 0; hut < huts; hut++)
            {
                final int n = poisson(rng, perHutPerDay);
                for (int i = 0; i < n; i++)
                {
                    final long t = day * DAY + WINDOW_START + (long) (rng.nextDouble() * (WINDOW_END - WINDOW_START));
                    out.add(new Order(t, hut, rng.nextInt(items), SIZES[rng.nextInt(SIZES.length)], false));
                }
            }
            for (final int b : BUILDER_DAYS)
            {
                if (b == day)
                {
                    for (int i = 0; i < BUILDER_ORDER; i++)
                    {
                        out.add(new Order(day * DAY + BUILDER_TIME, 0, rng.nextInt(items), 64, true));
                    }
                }
            }
        }
        out.sort(Comparator.comparingLong(Order::tick));
        return out;
    }

    /** Knuth's method; fine for small means. */
    static int poisson(final Random rng, final double mean)
    {
        final double l = Math.exp(-mean);
        int k = 0;
        double p = 1.0;
        do
        {
            k++;
            p *= rng.nextDouble();
        }
        while (p > l);
        return k - 1;
    }
}
