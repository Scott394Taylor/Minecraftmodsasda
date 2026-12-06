package com.aexm.colonynations.power.perception;

import java.util.Locale;

/**
 * Intelligence one faction has about another (spec 04 section 2.1), worst first. The band of each level is data
 * ({@code threat_coefficients/default.json} "intelligence": 40%, 20%, 15%, 5%). Readings (docs/power/risks D-P12):
 * {@link #ENVOYS} = the two have met (they have a relation: they met in person, by envoy, or as neighbours at
 * founding); {@link #TRADE} = a trade agreement is in force; {@link #ALLIANCE} = an alliance is in force, or another mod
 * reports a spy ({@code INationsApi.registerIntelligenceSource}).
 */
public enum Intel
{
    NONE,
    ENVOYS,
    TRADE,
    ALLIANCE;

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The level of an id; unknown ids are {@link #NONE}. */
    public static Intel byId(final String id)
    {
        for (final Intel i : values())
        {
            if (i.id().equalsIgnoreCase(id))
            {
                return i;
            }
        }
        return NONE;
    }

    public static Intel best(final Intel a, final Intel b)
    {
        return a == null ? b : b == null ? a : a.ordinal() >= b.ordinal() ? a : b;
    }
}
