package com.aexm.colonynations.diplomacy;

import java.util.Locale;

/**
 * Seven standing tiers derived from Opinion and Trust: three negative, Neutral, three positive (Scott, 2026-12-05).
 * Used between nations and between a settlement and a player. Thresholds are shown in the UI from these constants.
 * A pair whose Opinion qualifies for Friendly or Allied but whose Trust is below the gate is capped lower.
 * <pre>
 *   Hostile    -100 .. -56      Cordial    10 .. 34
 *   Unfriendly  -55 .. -26      Friendly   35 .. 64  (trust 40+)
 *   Cold        -25 .. -11      Allied     65 .. 100 (trust 60+)
 *   Neutral     -10 ..   9
 * </pre>
 */
public enum Standing
{
    HOSTILE(-100, 0),
    UNFRIENDLY(-55, 0),
    COLD(-25, 0),
    NEUTRAL(-10, 0),
    CORDIAL(10, 0),
    FRIENDLY(35, 40),
    ALLIED(65, 60);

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

    /** Negative tiers count -1..-3, Neutral 0, positive tiers 1..3. */
    public int level()
    {
        return ordinal() - NEUTRAL.ordinal();
    }

    public boolean atLeast(final Standing other)
    {
        return ordinal() >= other.ordinal();
    }
}
