package com.aexm.colonynations.trade;

import com.aexm.colonynations.util.MathUtil;

/**
 * Caravan travel time and risk (spec B4, docs/03 "Caravans", worked example there).
 * Speed matches Colony Trade's supply caravans (1000 blocks per in-game day, Scott's setting there) so both mods
 * feel the same.
 * <pre>
 *   days  = max(minDays, distance / (blocksPerDay * (road ? 1.5 : 1)))
 *   risk  = clamp(baseRiskPer1000 * distance / 1000 * (road ? 0.25 : 1) * (hostileTerritory ? 1.5 : 1) * (escort ? 0.7 : 1), 0, 0.5)
 * </pre>
 * A lost caravan's cargo is gone; the contract counts it as undelivered (not a broken agreement) when the loss
 * was the route's fault.
 */
public final class Caravans
{
    private Caravans()
    {
    }

    public static double travelDays(final double distance, final double blocksPerDay, final boolean road, final double minDays)
    {
        return Math.max(minDays, distance / (blocksPerDay * (road ? 1.5 : 1.0)));
    }

    public static double risk(final double distance, final double baseRiskPer1000, final boolean road,
                              final boolean hostileTerritory, final boolean escort)
    {
        double r = baseRiskPer1000 * distance / 1000.0;
        if (road)
        {
            r *= 0.25;
        }
        if (hostileTerritory)
        {
            r *= 1.5;
        }
        if (escort)
        {
            r *= 0.7;
        }
        return MathUtil.round2(MathUtil.clamp(r, 0, 0.5));
    }
}
