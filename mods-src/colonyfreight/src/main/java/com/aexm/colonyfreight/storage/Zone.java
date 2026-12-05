package com.aexm.colonyfreight.storage;

import java.util.Locale;

/** Storage zones a player can give a Warehouse rack (docs/02 section 4). */
public enum Zone
{
    BULK,
    PICK,
    TOOLS,
    FOOD,
    INTERMEDIATES,
    OVERFLOW;

    public String key()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Zone parse(final String s)
    {
        if (s == null)
        {
            return null;
        }
        for (final Zone z : values())
        {
            if (z.name().equalsIgnoreCase(s.trim()))
            {
                return z;
            }
        }
        return null;
    }
}
