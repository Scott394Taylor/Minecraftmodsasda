package com.aexm.colonynations.capital.gen;

import java.util.Arrays;
import java.util.Objects;

/**
 * Capitals Phase 7 (docs/capitals/design.md 15.21): a block state of the generator, a name and its properties sorted
 * by key, the same as {@code tools/capitalgen/model.py}'s {@code state(name, **props)} tuple. {@link #compareTo}
 * orders states as Python orders those tuples (name, then the property pairs one by one, a shorter list first), so the
 * blueprint palette comes out in the same order as the Python generator's.
 */
public final class GenBlock implements Comparable<GenBlock>
{
    public static final GenBlock AIR = new GenBlock("minecraft:air");

    public final String name;
    /** Property keys, sorted; {@link #values} holds each key's value at the same index. */
    private final String[] keys;
    private final String[] values;
    private final int hash;

    private GenBlock(final String name, final String[] keys, final String[] values)
    {
        this.name = name;
        this.keys = keys;
        this.values = values;
        this.hash = Objects.hash(name, Arrays.hashCode(keys), Arrays.hashCode(values));
    }

    /** {@code state(name, k1=v1, k2=v2, ...)}: pairs given as key, value, key, value. */
    public GenBlock(final String name, final String... pairs)
    {
        this(name, sortedKeys(pairs), sortedValues(pairs));
    }

    private static Integer[] order(final String[] pairs)
    {
        if (pairs.length % 2 != 0)
        {
            throw new IllegalArgumentException("properties come in key, value pairs");
        }
        final Integer[] idx = new Integer[pairs.length / 2];
        for (int i = 0; i < idx.length; i++)
        {
            idx[i] = i;
        }
        Arrays.sort(idx, (a, b) -> pairs[a * 2].compareTo(pairs[b * 2]));
        return idx;
    }

    private static String[] sortedKeys(final String[] pairs)
    {
        final Integer[] idx = order(pairs);
        final String[] out = new String[idx.length];
        for (int i = 0; i < idx.length; i++)
        {
            out[i] = pairs[idx[i] * 2];
        }
        return out;
    }

    private static String[] sortedValues(final String[] pairs)
    {
        final Integer[] idx = order(pairs);
        final String[] out = new String[idx.length];
        for (int i = 0; i < idx.length; i++)
        {
            out[i] = pairs[idx[i] * 2 + 1];
        }
        return out;
    }

    public int size()
    {
        return keys.length;
    }

    public String key(final int i)
    {
        return keys[i];
    }

    public String value(final int i)
    {
        return values[i];
    }

    /** The value of property {@code key}, or null. */
    public String prop(final String key)
    {
        for (int i = 0; i < keys.length; i++)
        {
            if (keys[i].equals(key))
            {
                return values[i];
            }
        }
        return null;
    }

    public boolean isAir()
    {
        return isAir(this);
    }

    /** {@code model.is_air}: null, air or cave air. */
    public static boolean isAir(final GenBlock st)
    {
        return st == null || "minecraft:air".equals(st.name) || "minecraft:cave_air".equals(st.name);
    }

    @Override
    public int compareTo(final GenBlock o)
    {
        int c = name.compareTo(o.name);
        if (c != 0)
        {
            return c;
        }
        final int n = Math.min(keys.length, o.keys.length);
        for (int i = 0; i < n; i++)
        {
            c = keys[i].compareTo(o.keys[i]);
            if (c != 0)
            {
                return c;
            }
            c = values[i].compareTo(o.values[i]);
            if (c != 0)
            {
                return c;
            }
        }
        return Integer.compare(keys.length, o.keys.length);
    }

    @Override
    public boolean equals(final Object o)
    {
        return o instanceof GenBlock b && name.equals(b.name) && Arrays.equals(keys, b.keys) && Arrays.equals(values, b.values);
    }

    @Override
    public int hashCode()
    {
        return hash;
    }

    @Override
    public String toString()
    {
        final StringBuilder sb = new StringBuilder(name);
        if (keys.length > 0)
        {
            sb.append('[');
            for (int i = 0; i < keys.length; i++)
            {
                sb.append(i == 0 ? "" : ",").append(keys[i]).append('=').append(values[i]);
            }
            sb.append(']');
        }
        return sb.toString();
    }
}
