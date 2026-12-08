package com.aexm.colonynations.economy.market;

import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.citizen.Purchasing;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.EconomyRules;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

/**
 * Emerald Economy Phase 5 (docs/economy/design.md 4.4, as built 20.16): the price level. Pure.
 * <pre>
 *   P(s) = sum_k w_k x p_k(s) / sum_k w_k x v_k
 *   w: food 1.0, goods 0.2, luxury 0.05 (a person's day), wood and stone 0.05 x the town's building levels, ore 0
 *   p_k(s) = v_k x the town's dawn price factor (1 before its first dawn)
 *   P = population-weighted mean of P(s) over standing towns with people
 * </pre>
 * P = 1 means prices at their reference values. Measurement only: nothing in play reads it.
 */
public final class PriceLevel
{
    private PriceLevel()
    {
    }

    public static double weight(final Settlement s, final Resource r)
    {
        return switch (r)
        {
            case FOOD -> EconomyRules.FOOD_PER_CITIZEN;
            case GOODS -> EconomyRules.GOODS_PER_CITIZEN;
            case LUXURY -> EconomyRules.LUXURY_PER_CITIZEN;
            case WOOD -> EconomyRules.WOOD_UPKEEP_PER_LEVEL * s.totalLevels();
            case STONE -> EconomyRules.STONE_UPKEEP_PER_LEVEL * s.totalLevels();
            default -> 0;
        };
    }

    /** P(s) for one town; 1 when no weighted resource has a value. */
    public static double of(final Settlement s, final Valuation table)
    {
        final Map<Resource, Double> w = new EnumMap<>(Resource.class);
        final Map<Resource, Double> p = new EnumMap<>(Resource.class);
        final Map<Resource, Double> v = new EnumMap<>(Resource.class);
        for (final Resource r : Resource.values())
        {
            w.put(r, weight(s, r));
            p.put(r, Purchasing.price(s, r, table));
            v.put(r, table.unitValue(r));
        }
        return ratio(w, p, v);
    }

    /** sum w_k x p_k / sum w_k x v_k over the resources with a weight and a value; 1 when there are none. */
    public static double ratio(final Map<Resource, Double> w, final Map<Resource, Double> p, final Map<Resource, Double> v)
    {
        double num = 0;
        double den = 0;
        for (final Map.Entry<Resource, Double> e : w.entrySet())
        {
            final double wk = e.getValue();
            final double vk = v.getOrDefault(e.getKey(), 0.0);
            if (wk <= 0 || vk <= 0)
            {
                continue;
            }
            num += wk * p.getOrDefault(e.getKey(), vk);
            den += wk * vk;
        }
        return den <= 0 ? 1 : num / den;
    }

    /** Population-weighted mean of P(s) over standing towns with people; NaN when there are none. */
    public static double mean(final Collection<Settlement> towns, final Valuation table)
    {
        double sum = 0;
        double people = 0;
        for (final Settlement s : towns)
        {
            if (s.population <= 0 || s.state == SettlementState.RUIN)
            {
                continue;
            }
            sum += s.population * of(s, table);
            people += s.population;
        }
        return people <= 0 ? Double.NaN : sum / people;
    }
}
