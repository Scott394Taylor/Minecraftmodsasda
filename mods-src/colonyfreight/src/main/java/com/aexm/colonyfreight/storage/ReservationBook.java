package com.aexm.colonyfreight.storage;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Reserved quantities per (rack, item) key, rebuilt every Dispatcher pass from the deliveries already sitting in
 * couriers' queues. {@code available = onHand - reserved}. The Dispatcher only hands a courier a delivery out of a
 * rack when the rack still holds enough after every earlier reservation, so two couriers are never sent for the
 * same stack (docs/02 section 6).
 *
 * @param <K> the key; in game a (rack position, MineColonies ItemStorage) pair, the same match the courier AI uses
 */
public final class ReservationBook<K>
{
    private final Map<K, Integer> reserved = new HashMap<>();

    /** Records a reservation that already exists (a delivery already queued for a courier). */
    public void reserve(final K key, final int qty)
    {
        if (qty > 0)
        {
            reserved.merge(key, qty, Integer::sum);
        }
    }

    public int reserved(final K key)
    {
        return reserved.getOrDefault(key, 0);
    }

    public int available(final K key, final int onHand)
    {
        return onHand - reserved(key);
    }

    /**
     * Reserves {@code qty} when the rack can still cover it.
     *
     * @return true when reserved, false when the rack is short (nothing is reserved then)
     */
    public boolean tryReserve(final K key, final int qty, final int onHand)
    {
        if (available(key, onHand) < qty)
        {
            return false;
        }
        reserve(key, qty);
        return true;
    }

    /**
     * Keys where more is reserved than the rack holds (the invariant {@code reserved <= onHand} is broken), with
     * the shortfall. These are reported as discrepancies, never fixed by touching items.
     */
    public Map<K, Integer> overReserved(final ToIntFunction<K> onHand)
    {
        final Map<K, Integer> out = new LinkedHashMap<>();
        for (final Map.Entry<K, Integer> e : reserved.entrySet())
        {
            final int have = onHand.applyAsInt(e.getKey());
            if (e.getValue() > have)
            {
                out.put(e.getKey(), e.getValue() - have);
            }
        }
        return out;
    }
}
