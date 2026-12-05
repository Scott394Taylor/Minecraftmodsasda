package com.aexm.colonyfreight.dispatch;

import java.util.Locale;

/**
 * Priority classes of the task board (spec B3). The base value is the starting effective priority;
 * aging adds to it (see {@link AgingModel}). The gaps between bases are larger than any aging bonus a
 * lower class can earn on top of the next class, except where the docs say otherwise:
 * aging lets Low and Normal overtake fresh work one class up, never Critical.
 */
public enum PriorityClass
{
    CRITICAL(3000),
    HIGH(2000),
    NORMAL(1000),
    LOW(0);

    private final int base;

    PriorityClass(final int base)
    {
        this.base = base;
    }

    public int base()
    {
        return base;
    }

    public String key()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Parses "critical", "HIGH", etc. Returns null for unknown names so data files can report the bad value. */
    public static PriorityClass parse(final String name)
    {
        if (name == null)
        {
            return null;
        }
        for (final PriorityClass c : values())
        {
            if (c.name().equalsIgnoreCase(name.trim()))
            {
                return c;
            }
        }
        return null;
    }
}
