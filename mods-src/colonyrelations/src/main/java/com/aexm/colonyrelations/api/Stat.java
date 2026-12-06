package com.aexm.colonyrelations.api;

import java.util.Locale;

/**
 * Relationship stats (spec section 3). Every record is directed: A→B holds A's view of B.
 * Loyalty only exists on citizen→player records (it is the citizen's loyalty to that player).
 */
public enum Stat
{
    FAMILIARITY(0, 100),
    AFFINITY(-100, 100),
    TRUST(0, 100),
    RESPECT(0, 100),
    ROMANCE(0, 100),
    TENSION(0, 100),
    LOYALTY(0, 100);

    private final float min;
    private final float max;

    Stat(final float min, final float max)
    {
        this.min = min;
        this.max = max;
    }

    public float min()
    {
        return min;
    }

    public float max()
    {
        return max;
    }

    public float clamp(final float value)
    {
        return Math.max(min, Math.min(max, value));
    }

    /** Lower-case id used in JSON, NBT, commands and translation keys. */
    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey()
    {
        return "colonyrelations.stat." + id();
    }

    public static Stat byId(final String id)
    {
        for (final Stat s : values())
        {
            if (s.id().equals(id))
            {
                return s;
            }
        }
        return null;
    }
}
