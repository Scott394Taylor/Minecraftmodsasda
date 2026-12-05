package com.aexm.colonynations.diplomacy;

import java.util.Locale;

/**
 * Standing tiers derived from Opinion and Trust (spec B2). Thresholds are shown in the UI from these constants.
 * A pair whose Opinion qualifies for Friendly or Allied but whose Trust is below the gate is capped one tier lower.
 */
public enum Standing
{
    HOSTILE(-100, 0),
    COLD(-49, 0),
    NEUTRAL(-14, 0),
    CORDIAL(15, 0),
    FRIENDLY(40, 40),
    ALLIED(70, 60);

    /** Lowest Opinion for this tier. */
    public final int minOpinion;
    /** Lowest Trust for this tier. */
    public final int minTrust;

    Standing(final int minOpinion, final int minTrust)
    {
        this.minOpinion = minOpinion;
        this.minTrust = minTrust;
    }

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public String translationKey()
    {
        return "colonynations.standing." + id();
    }

    public static Standing byId(final String id)
    {
        for (final Standing s : values())
        {
            if (s.id().equalsIgnoreCase(id))
            {
                return s;
            }
        }
        return NEUTRAL;
    }

    public static Standing of(final double opinion, final double trust)
    {
        Standing byOpinion = HOSTILE;
        for (final Standing s : values())
        {
            if (opinion >= s.minOpinion)
            {
                byOpinion = s;
            }
        }
        Standing s = byOpinion;
        while (s.minTrust > trust && s.ordinal() > 0)
        {
            s = values()[s.ordinal() - 1];
        }
        return s;
    }

    public boolean atLeast(final Standing other)
    {
        return ordinal() >= other.ordinal();
    }
}
