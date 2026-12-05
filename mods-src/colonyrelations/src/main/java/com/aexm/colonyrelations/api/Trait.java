package com.aexm.colonyrelations.api;

import java.util.Locale;

/**
 * The twelve social traits (spec section 4). Each citizen gets two. Spawn weights and gift tastes are
 * datapack data ({@code data/<ns>/traits}, {@code data/<ns>/gift_tastes}); the effects below are code.
 */
public enum Trait
{
    WARM,
    RESERVED,
    PROUD,
    ROMANTIC,
    PRACTICAL,
    JEALOUS,
    LOYAL,
    AMBITIOUS,
    CHEERFUL,
    STUBBORN,
    GENTLE,
    ADVENTUROUS;

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey()
    {
        return "colonyrelations.trait." + id();
    }

    public static Trait byId(final String id)
    {
        for (final Trait t : values())
        {
            if (t.id().equals(id))
            {
                return t;
            }
        }
        return null;
    }
}
