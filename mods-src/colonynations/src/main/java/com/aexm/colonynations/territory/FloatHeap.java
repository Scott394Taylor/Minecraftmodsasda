package com.aexm.colonynations.territory;

import java.util.Arrays;

/** A binary min-heap of (float priority, long chunk key) pairs, without boxing. Pure. */
final class FloatHeap
{
    private float[] keys = new float[256];
    private long[] values = new long[256];
    private int size;

    boolean isEmpty()
    {
        return size == 0;
    }

    int size()
    {
        return size;
    }

    void push(final float key, final long value)
    {
        if (size == keys.length)
        {
            keys = Arrays.copyOf(keys, size * 2);
            values = Arrays.copyOf(values, size * 2);
        }
        int i = size++;
        while (i > 0)
        {
            final int parent = (i - 1) >>> 1;
            if (keys[parent] <= key)
            {
                break;
            }
            keys[i] = keys[parent];
            values[i] = values[parent];
            i = parent;
        }
        keys[i] = key;
        values[i] = value;
    }

    float peekKey()
    {
        return keys[0];
    }

    long peekValue()
    {
        return values[0];
    }

    void pop()
    {
        final float key = keys[--size];
        final long value = values[size];
        int i = 0;
        while (true)
        {
            int child = 2 * i + 1;
            if (child >= size)
            {
                break;
            }
            if (child + 1 < size && keys[child + 1] < keys[child])
            {
                child++;
            }
            if (keys[child] >= key)
            {
                break;
            }
            keys[i] = keys[child];
            values[i] = values[child];
            i = child;
        }
        if (size > 0)
        {
            keys[i] = key;
            values[i] = value;
        }
    }
}
