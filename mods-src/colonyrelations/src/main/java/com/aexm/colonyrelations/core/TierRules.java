package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Tier;

/**
 * Platonic tier from stats (spec section 3). Negative tiers are checked first, worst first.
 * Gentle owners need Affinity ≤ −60 (instead of −40) to see someone as a Rival.
 */
public final class TierRules
{
    private TierRules()
    {
    }

    public static Tier compute(final float familiarity, final float affinity, final float trust, final float respect, final boolean gentle)
    {
        if (affinity <= -70)
        {
            return Tier.ENEMY;
        }
        if (affinity <= (gentle ? -60 : -40) && respect >= 30)
        {
            return Tier.RIVAL;
        }
        if (affinity <= -20)
        {
            return Tier.DISLIKED;
        }
        if (affinity >= 80 && trust >= 75)
        {
            return Tier.CONFIDANT;
        }
        if (affinity >= 60 && trust >= 50)
        {
            return Tier.CLOSE_FRIEND;
        }
        if (familiarity >= 30 && affinity >= 30)
        {
            return Tier.FRIEND;
        }
        if (familiarity >= 10)
        {
            return Tier.ACQUAINTANCE;
        }
        return Tier.STRANGER;
    }
}
