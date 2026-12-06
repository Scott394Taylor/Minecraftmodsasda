package com.aexm.colonyrelations.api;

import java.util.Locale;

/**
 * Romantic states (spec section 3). States marked {@link #romantic()} can only be entered when
 * RomanceGate allows the pair (both adults, not related, romance enabled); that check cannot be overridden.
 * Family is not a state here: it is read live from MineColonies' parent/child/sibling data.
 */
public enum RomanticState
{
    NONE(false),
    INTERESTED(true),
    COURTING(true),
    ENGAGED(true),
    MARRIED(true),
    SEPARATED(true),
    DIVORCED(false),
    WIDOWED(false);

    private final boolean romantic;

    RomanticState(final boolean romantic)
    {
        this.romantic = romantic;
    }

    public boolean romantic()
    {
        return romantic;
    }

    /** True for states that bind the pair to each other (one partner at a time). */
    public boolean exclusive()
    {
        return this == COURTING || this == ENGAGED || this == MARRIED || this == SEPARATED;
    }

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey()
    {
        return "colonyrelations.state." + id();
    }

    public static RomanticState byId(final String id)
    {
        for (final RomanticState s : values())
        {
            if (s.id().equals(id))
            {
                return s;
            }
        }
        return NONE;
    }
}
