package com.aexm.colonyfreight.dispatch;

import java.util.List;
import java.util.Locale;

/**
 * Phase 6: the task board filter of the Dispatch tab. The filter button cycles through the values in order.
 * Kind keys are {@link TaskKind} names in lower case; "deliveries" covers every kind that is not a pickup.
 */
public enum BoardFilter
{
    ALL,
    CRITICAL,
    HIGH,
    NORMAL,
    LOW,
    DELIVERIES,
    PICKUPS;

    public String key()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public BoardFilter next()
    {
        final BoardFilter[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static boolean isPickup(final String kindKey)
    {
        return "pickup".equals(kindKey) || "put_away".equals(kindKey);
    }

    public boolean matches(final String classKey, final String kindKey)
    {
        return switch (this)
        {
            case ALL -> true;
            case CRITICAL, HIGH, NORMAL, LOW -> key().equals(classKey);
            case DELIVERIES -> !isPickup(kindKey);
            case PICKUPS -> isPickup(kindKey);
        };
    }

    /**
     * The next courier for a manual reassign: the first id after {@code current} in ascending order, wrapping
     * around; the first courier when the task is not with a courier ({@code current} < 0); -1 when there is no
     * other courier. Example: roster 4, 7, 9 and current 7 gives 9; current 9 gives 4.
     */
    public static int nextCourier(final List<Integer> roster, final int current)
    {
        final List<Integer> sorted = roster.stream().distinct().sorted().toList();
        if (sorted.isEmpty())
        {
            return -1;
        }
        for (final int id : sorted)
        {
            if (id > current)
            {
                return id;
            }
        }
        final int first = sorted.get(0);
        return first == current ? -1 : first;
    }
}
