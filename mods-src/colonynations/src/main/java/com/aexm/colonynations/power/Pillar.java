package com.aexm.colonynations.power;

import java.util.Locale;

/** The three pillars of the Power Index (spec 04 section 1.1). */
public enum Pillar
{
    MILITARY,
    DIPLOMACY,
    ECONOMICS;

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Pillar byId(final String id)
    {
        for (final Pillar p : values())
        {
            if (p.id().equals(id))
            {
                return p;
            }
        }
        return null;
    }
}
