package com.aexm.colonynations.religion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Religious composition of a simulated town: whole people per tradition (docs/religion/design.md section 3.1). When the
 * town grows or shrinks, every group changes in proportion (largest remainder, ties to the larger group, then the key
 * order), so the counts always add up to the population.
 */
public final class Composition
{
    private Composition()
    {
    }

    public static int total(final Map<String, Integer> counts)
    {
        int t = 0;
        for (final Integer v : counts.values())
        {
            t += v == null ? 0 : Math.max(0, v);
        }
        return t;
    }

    /** The counts scaled to {@code people} (an empty map stays empty). */
    public static Map<String, Integer> scale(final Map<String, Integer> counts, final int people)
    {
        final int total = total(counts);
        final Map<String, Integer> out = new LinkedHashMap<>();
        if (total <= 0 || people <= 0)
        {
            return out;
        }
        if (total == people)
        {
            counts.forEach((k, v) -> {
                if (v != null && v > 0)
                {
                    out.put(k, v);
                }
            });
            return out;
        }
        final List<String> keys = new ArrayList<>();
        final List<Double> rest = new ArrayList<>();
        int given = 0;
        for (final Map.Entry<String, Integer> e : counts.entrySet())
        {
            final int v = e.getValue() == null ? 0 : Math.max(0, e.getValue());
            if (v == 0)
            {
                continue;
            }
            final double exact = (double) v * people / total;
            final int whole = (int) Math.floor(exact);
            out.put(e.getKey(), whole);
            given += whole;
            keys.add(e.getKey());
            rest.add(exact - whole);
        }
        final List<Integer> order = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++)
        {
            order.add(i);
        }
        order.sort((a, b) -> {
            final int r = Double.compare(rest.get(b), rest.get(a));
            if (r != 0)
            {
                return r;
            }
            return Integer.compare(counts.get(keys.get(b)), counts.get(keys.get(a)));
        });
        for (int i = 0; given < people && i < order.size(); i++, given++)
        {
            final String k = keys.get(order.get(i));
            out.put(k, out.get(k) + 1);
        }
        out.values().removeIf(v -> v <= 0);
        return out;
    }

    /** The largest group (ties: the first in the map's order), or null for an empty map. */
    public static String majority(final Map<String, Integer> counts)
    {
        String best = null;
        int most = 0;
        for (final Map.Entry<String, Integer> e : counts.entrySet())
        {
            if (e.getValue() != null && e.getValue() > most)
            {
                best = e.getKey();
                most = e.getValue();
            }
        }
        return best;
    }

    /** Split of a new town of {@code people}: {@code share} of them in {@code minority}, the rest in {@code religion}. */
    public static Map<String, Integer> split(final String religion, final String minority, final double share, final int people)
    {
        final Map<String, Integer> out = new LinkedHashMap<>();
        if (religion == null || people <= 0)
        {
            return out;
        }
        final int m = minority == null ? 0 : (int) Math.round(people * Math.max(0, Math.min(1, share)));
        if (people - m > 0)
        {
            out.put(religion, people - m);
        }
        if (m > 0)
        {
            out.merge(minority, m, Integer::sum);
        }
        return out;
    }
}
