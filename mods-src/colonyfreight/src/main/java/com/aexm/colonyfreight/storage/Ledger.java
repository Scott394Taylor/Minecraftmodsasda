package com.aexm.colonyfreight.storage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Movement ledger per colony: a bounded ring buffer (count and age). Only movements whose items MineColonies
 * reports are logged: finished deliveries (item, quantity, from, to, task, courier) and cycle-count adjustments.
 * Pickups carry no item list in MineColonies, so what they bring shows up in the cycle count as "arrived".
 */
public final class Ledger
{
    public enum Kind
    {
        /** A finished delivery out of a Warehouse rack (a "pick" for velocity slotting). */
        OUT,
        /** A finished delivery between other buildings. */
        MOVE,
        /** Cycle count: unexplained change found by the daily count (signed quantity). */
        COUNT,
        /** Phase 5: freight received at a Freight Dock ({@code task} holds the source, {@code to} the Dock). */
        IN
    }

    public record Entry(long tick, Kind kind, String item, int qty, long from, long to, String task, int courier)
    {
    }

    private final Deque<Entry> entries = new ArrayDeque<>();
    private int capacity;

    public Ledger(final int capacity)
    {
        this.capacity = Math.max(1, capacity);
    }

    public void setCapacity(final int capacity)
    {
        this.capacity = Math.max(1, capacity);
        trim();
    }

    public void add(final Entry e)
    {
        entries.addLast(e);
        trim();
    }

    /** Drops entries older than {@code maxAgeTicks}. */
    public void prune(final long now, final long maxAgeTicks)
    {
        while (!entries.isEmpty() && now - entries.peekFirst().tick() > maxAgeTicks)
        {
            entries.removeFirst();
        }
    }

    private void trim()
    {
        while (entries.size() > capacity)
        {
            entries.removeFirst();
        }
    }

    public Collection<Entry> entries()
    {
        return entries;
    }

    public int size()
    {
        return entries.size();
    }

    /** Newest first, at most {@code n}. */
    public List<Entry> latest(final int n)
    {
        final List<Entry> out = new ArrayList<>();
        final Iterator<Entry> it = entries.descendingIterator();
        while (it.hasNext() && out.size() < n)
        {
            out.add(it.next());
        }
        return out;
    }

    /** Quantity per item delivered out of Warehouse racks since {@code sinceTick} (exclusive). */
    public Map<String, Integer> outQtySince(final long sinceTick)
    {
        final Map<String, Integer> out = new HashMap<>();
        for (final Entry e : entries)
        {
            if (e.kind() == Kind.OUT && e.tick() > sinceTick)
            {
                out.merge(e.item(), e.qty(), Integer::sum);
            }
        }
        return out;
    }

    /** Number of picks (finished deliveries out of Warehouse racks) per item since {@code sinceTick} (exclusive). */
    public Map<String, Integer> picksSince(final long sinceTick)
    {
        final Map<String, Integer> out = new HashMap<>();
        for (final Entry e : entries)
        {
            if (e.kind() == Kind.OUT && e.tick() > sinceTick)
            {
                out.merge(e.item(), 1, Integer::sum);
            }
        }
        return out;
    }
}
