package com.aexm.colonyminds.textevent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

/**
 * Weighted random choice that avoids the last N picks of one citizen (docs C5, step 5). Pure Java.
 */
public final class WeightedNoRepeatPicker
{
    private WeightedNoRepeatPicker()
    {
    }

    /** Per-citizen memory of recent keys, oldest first. */
    public static final class Memory
    {
        private final int capacity;
        private final Deque<String> recent = new ArrayDeque<>();

        public Memory(final int capacity)
        {
            this.capacity = Math.max(0, capacity);
        }

        public boolean contains(final String key)
        {
            return recent.contains(key);
        }

        public void remember(final String key)
        {
            if (capacity == 0)
            {
                return;
            }
            recent.remove(key);
            recent.addLast(key);
            while (recent.size() > capacity)
            {
                recent.removeFirst();
            }
        }

        /** Drops the oldest half, used when every option was recently used. */
        public void forgetOldestHalf()
        {
            final int drop = Math.max(1, recent.size() / 2);
            for (int i = 0; i < drop && !recent.isEmpty(); i++)
            {
                recent.removeFirst();
            }
        }

        public List<String> snapshot()
        {
            return List.copyOf(recent);
        }
    }

    /**
     * Picks one option by weight, skipping options whose key is in memory. If every option is excluded, forgets
     * the oldest half of the memory and tries once more. Remembers the result.
     *
     * @return the chosen option, or null if {@code options} is empty or all weights are 0.
     */
    public static <T> T pick(final List<T> options, final ToDoubleFunction<T> weight, final java.util.function.Function<T, String> key,
        final Memory memory, final Random random)
    {
        T chosen = pickExcluding(options, weight, key, memory, random);
        if (chosen == null && !options.isEmpty())
        {
            memory.forgetOldestHalf();
            chosen = pickExcluding(options, weight, key, memory, random);
        }
        if (chosen != null)
        {
            memory.remember(key.apply(chosen));
        }
        return chosen;
    }

    private static <T> T pickExcluding(final List<T> options, final ToDoubleFunction<T> weight, final java.util.function.Function<T, String> key,
        final Memory memory, final Random random)
    {
        final List<T> allowed = new ArrayList<>();
        double total = 0;
        for (final T o : options)
        {
            final double w = weight.applyAsDouble(o);
            if (w > 0 && !memory.contains(key.apply(o)))
            {
                allowed.add(o);
                total += w;
            }
        }
        if (allowed.isEmpty())
        {
            return null;
        }
        double r = random.nextDouble() * total;
        for (final T o : allowed)
        {
            r -= weight.applyAsDouble(o);
            if (r <= 0)
            {
                return o;
            }
        }
        return allowed.get(allowed.size() - 1);
    }
}
