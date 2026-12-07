package com.aexm.colonynations.trade;

import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.EconomyRules;
import com.aexm.colonynations.util.MathUtil;

/**
 * Settlement market prices (spec B4, docs/03 "Prices", worked example there).
 * <pre>
 *   surplusShare = min(1, surplus_r / (14 * consumption_r + 1))
 *   market       = clamp(1 + e * need_r - e * surplusShare, 0.5, 2.0)
 *   relation     = Cold 1.25, Neutral 1.10, Cordial 1.00, Friendly 0.95, Allied 0.90 (Hostile: no trade)
 *   agreement    = 0.95 with a Trade Agreement, else 1
 *   thirdParty   = 1.15 if the buyer is allied with a nation this settlement's nation embargoes
 *   buy price    = base * market * relation * agreement * thirdParty   (what the player pays)
 *   sell price   = buy price * 0.8                                       (what the settlement pays the player)
 * </pre>
 */
public final class Prices
{
    public static final double SPREAD = 0.8;

    private Prices()
    {
    }

    public static double relationMultiplier(final Standing s)
    {
        return switch (s)
        {
            case HOSTILE -> Double.NaN;
            case UNFRIENDLY -> 1.40;
            case COLD -> 1.25;
            case NEUTRAL -> 1.10;
            case CORDIAL -> 1.00;
            case FRIENDLY -> 0.95;
            case ALLIED -> 0.90;
        };
    }

    /**
     * The market factor. With the Emerald Economy on, today's factor from its price formula (design 9.3, set each dawn
     * in {@link Settlement#priceFactor}); otherwise, or before the first dawn, the need/surplus formula above.
     */
    public static double marketMultiplier(final Settlement s, final Resource r, final double elasticity)
    {
        final Double f = s.priceFactor == null ? null : s.priceFactor.get(r.id());
        if (f != null && !f.isNaN())
        {
            return f;
        }
        final double use = consumption(s, r);
        final double surplusShare = Math.min(1, s.surplus(r) / (EconomyRules.SURPLUS_DAYS * use + 1));
        return MathUtil.clamp(1 + elasticity * s.need(r) - elasticity * surplusShare, 0.5, 2.0);
    }

    /** The town's own daily use of a resource (citizens eat food, goods, luxury; buildings wear wood and stone). */
    public static double consumption(final Settlement s, final Resource r)
    {
        return switch (r)
        {
            case FOOD -> s.population * EconomyRules.FOOD_PER_CITIZEN;
            case GOODS -> s.population * EconomyRules.GOODS_PER_CITIZEN;
            case LUXURY -> s.population * EconomyRules.LUXURY_PER_CITIZEN;
            case WOOD -> s.totalLevels() * EconomyRules.WOOD_UPKEEP_PER_LEVEL;
            case STONE -> s.totalLevels() * EconomyRules.STONE_UPKEEP_PER_LEVEL;
            case ORE -> 0;
        };
    }

    /** Price the player pays per item, or NaN if trade is impossible (hostile or embargo). */
    public static double buyPrice(final TradeGoodDef good, final Settlement s, final Standing standing,
                                  final boolean tradeAgreement, final boolean thirdPartyPenalty, final boolean embargo)
    {
        if (embargo || standing == Standing.HOSTILE)
        {
            return Double.NaN;
        }
        final Resource r = Resource.byId(good.resource);
        final double market = r == null ? 1.0 : marketMultiplier(s, r, good.elasticity);
        double p = good.basePrice * market * relationMultiplier(standing);
        if (tradeAgreement)
        {
            p *= 0.95;
        }
        if (thirdPartyPenalty)
        {
            p *= 1.15;
        }
        return MathUtil.round2(p);
    }

    public static double sellPrice(final double buyPrice)
    {
        return Double.isNaN(buyPrice) ? Double.NaN : MathUtil.round2(buyPrice * SPREAD);
    }
}
