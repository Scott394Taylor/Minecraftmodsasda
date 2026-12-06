package com.aexm.colonyrelations.api;

import java.util.Locale;

/**
 * Platonic tiers, computed from stats (spec section 3). Never stored.
 */
public enum Tier
{
    STRANGER(false, 0x808080),
    ACQUAINTANCE(false, 0x3060C0),
    FRIEND(false, 0x2E8B2E),
    CLOSE_FRIEND(false, 0xC89B00),
    CONFIDANT(false, 0xC89B00),
    DISLIKED(true, 0xB03030),
    RIVAL(true, 0xB03030),
    ENEMY(true, 0x8B0000);

    private final boolean negative;
    private final int color;

    Tier(final boolean negative, final int color)
    {
        this.negative = negative;
        this.color = color;
    }

    public boolean negative()
    {
        return negative;
    }

    /** RGB colour of the tier icon/label (grey, blue, green, gold, red). */
    public int color()
    {
        return color;
    }

    public boolean atLeast(final Tier other)
    {
        return !negative && !other.negative && ordinal() >= other.ordinal();
    }

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey()
    {
        return "colonyrelations.tier." + id();
    }

    public static Tier byId(final String id)
    {
        for (final Tier t : values())
        {
            if (t.id().equals(id))
            {
                return t;
            }
        }
        return STRANGER;
    }
}
