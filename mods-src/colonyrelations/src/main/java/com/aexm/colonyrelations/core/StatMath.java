package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;

import java.util.Collection;

/**
 * Pure stat arithmetic (spec section 12), unit-tested without Minecraft.
 */
public final class StatMath
{
    private StatMath()
    {
    }

    /**
     * Diminishing gain: Δapplied = Δbase × m_trait × (1 − |s| / s_max)^0.5, applied only when the change pushes the stat
     * further from zero. Changes toward zero are not diminished (so losing a friendship is never "softened").
     * Example from the spec: +8 loved gift at Affinity 64 for a Warm citizen = 8 × 1.25 × 0.6 = 6.
     */
    public static float applied(final float base, final float traitMultiplier, final float current, final Stat stat)
    {
        if (base == 0f)
        {
            return 0f;
        }
        final float scaled = base * traitMultiplier;
        final boolean away = (base > 0 && current >= 0) || (base < 0 && current <= 0);
        if (!away)
        {
            return scaled;
        }
        final float sMax = Math.max(Math.abs(stat.min()), Math.abs(stat.max()));
        final float ratio = Math.min(1f, Math.abs(current) / sMax);
        return (float) (scaled * Math.sqrt(1.0 - ratio));
    }

    /**
     * Trait multipliers on changes to a record owned by a citizen with these traits (spec section 4):
     * Warm affinity gains ×1.25; Reserved familiarity gains ×0.75 and trust gains ×1.25; Proud respect changes ×1.5
     * ("large swings"); Romantic romance changes ×1.3 (gains, and heartbreak hits harder); Loyal loyalty gains ×1.2.
     * Multipliers of both traits multiply.
     */
    public static float traitMultiplier(final Collection<Trait> owner, final Stat stat, final float base)
    {
        float m = 1f;
        final boolean gain = base > 0;
        for (final Trait t : owner)
        {
            switch (t)
            {
                case WARM -> m *= (stat == Stat.AFFINITY && gain) ? 1.25f : 1f;
                case RESERVED ->
                {
                    if (stat == Stat.FAMILIARITY && gain)
                    {
                        m *= 0.75f;
                    }
                    else if (stat == Stat.TRUST && gain)
                    {
                        m *= 1.25f;
                    }
                }
                case PROUD -> m *= stat == Stat.RESPECT ? 1.5f : 1f;
                case ROMANTIC -> m *= stat == Stat.ROMANCE ? 1.3f : 1f;
                case LOYAL -> m *= (stat == Stat.LOYALTY && gain) ? 1.2f : 1f;
                default ->
                {
                }
            }
        }
        return m;
    }
}
