package com.aexm.colonynations.settlement;

import java.util.Locale;

/** Abstract resource categories of the settlement economy (docs/02, section "Economy"). */
public enum Resource
{
    FOOD,
    WOOD,
    STONE,
    ORE,
    GOODS,
    LUXURY;

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Resource byId(final String id)
    {
        for (final Resource r : values())
        {
            if (r.id().equalsIgnoreCase(id))
            {
                return r;
            }
        }
        return null;
    }
}
