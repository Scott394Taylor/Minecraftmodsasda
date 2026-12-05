package com.aexm.colonyfreight.storage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Velocity classes (docs/02 section 5): items sorted by picks, descending (ties by item id). A = top 20% of the
 * picked items, B = next 30%, both rounded up; C = the rest. Items with no picks are always C.
 */
public final class Abc
{
    private Abc()
    {
    }

    public static Map<String, Character> classify(final Map<String, Integer> picks)
    {
        final List<Map.Entry<String, Integer>> picked = new ArrayList<>();
        final Map<String, Character> out = new HashMap<>();
        for (final Map.Entry<String, Integer> e : picks.entrySet())
        {
            if (e.getValue() > 0)
            {
                picked.add(e);
            }
            else
            {
                out.put(e.getKey(), 'C');
            }
        }
        picked.sort(Comparator.comparingInt((Map.Entry<String, Integer> e) -> -e.getValue()).thenComparing(Map.Entry::getKey));
        final int n = picked.size();
        final int a = (int) Math.ceil(n * 0.2);
        final int b = (int) Math.ceil(n * 0.3);
        for (int i = 0; i < n; i++)
        {
            out.put(picked.get(i).getKey(), i < a ? 'A' : i < a + b ? 'B' : 'C');
        }
        return out;
    }
}
