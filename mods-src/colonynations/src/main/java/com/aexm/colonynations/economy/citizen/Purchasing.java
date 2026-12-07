package com.aexm.colonynations.economy.citizen;

import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.EconomyRules;

/**
 * Emerald Economy (docs/economy/design.md 10.3, 10.4): purchasing power, its happiness and morale terms, and sharing.
 * <pre>
 *   PP = I / C       I = income per day, C = sum_k n_k x p_k (the needs basket at local prices)
 *   h  = clamp(beta x ln(PP), -1, +1)                       beta = 1.5
 *   real colonies: happiness factor 1 + 0.5 h;   simulated towns: morale term moraleWeight (10) x h
 *   gift = shareRate x trait x min((PP_g - shareAbove) x C_g, (1 - PP_r) x C_r)
 * </pre>
 * A simulated town's household (D-E23): income = the value of the day's food, goods and luxury output per person at the
 * town's own prices, basket = what one person uses a day of the same three (sim/EconomyRules) at those prices. Wood,
 * stone and ore are the town's building stock, not household income. So a town that makes about what it eats is
 * neutral, one with a surplus lives well, and one that must buy dear is priced out.
 * All numbers are game balance (price_rules/).
 */
public final class Purchasing
{
    private Purchasing()
    {
    }

    public static double h(final double pp, final PriceRulesDef rules)
    {
        if (!(pp > 0))
        {
            return pp == 0 ? -1 : 0;
        }
        return Math.max(-1, Math.min(1, rules.purchasingBeta * Math.log(pp)));
    }

    public static double happinessFactor(final double h)
    {
        return 1 + 0.5 * h;
    }

    public static double moraleTerm(final double h, final PriceRulesDef rules)
    {
        return rules.moraleWeight * h;
    }

    /** Today's price of a resource unit in a town: its value x the dawn's factor (1 before the first dawn). */
    public static double price(final Settlement s, final Resource r, final Valuation table)
    {
        final Double f = s.priceFactor == null ? null : s.priceFactor.get(r.id());
        return table.unitValue(r) * (f == null || f.isNaN() ? 1 : f);
    }

    /** One person's daily basket at the town's prices. */
    public static double basket(final Settlement s, final Valuation table)
    {
        return EconomyRules.FOOD_PER_CITIZEN * price(s, Resource.FOOD, table)
            + EconomyRules.GOODS_PER_CITIZEN * price(s, Resource.GOODS, table)
            + EconomyRules.LUXURY_PER_CITIZEN * price(s, Resource.LUXURY, table);
    }

    /** The resources a household lives on; wood, stone and ore go into the town's building and upkeep (D-E23). */
    public static final Resource[] HOUSEHOLD = {Resource.FOOD, Resource.GOODS, Resource.LUXURY};

    /** One person's daily income: the value of the town's last day of household output, shared by its people. */
    public static double income(final Settlement s, final Valuation table)
    {
        if (s.population <= 0)
        {
            return 0;
        }
        double v = 0;
        for (final Resource r : HOUSEHOLD)
        {
            v += s.output(r) * price(s, r, table);
        }
        return v / s.population;
    }

    /**
     * The town household's purchasing power, or NaN when the town has no people, no basket or no day of output yet
     * (a town founded today is neutral, not destitute).
     */
    public static double town(final Settlement s, final Valuation table)
    {
        final double c = basket(s, table);
        return s.population <= 0 || c <= 0 || s.lastOutput == null || s.lastOutput.isEmpty() ? Double.NaN : income(s, table) / c;
    }

    /**
     * What a giver hands a receiver after a batch (design 10.4): nothing unless the giver is above {@code shareAbove}
     * and the receiver below 1. {@code trait} is 1.5 for a Warm giver, 1.25 for a Gentle one, else 1 (D-E6).
     */
    public static double gift(final double ppGiver, final double basketGiver, final double ppReceiver, final double basketReceiver,
                              final double trait, final PriceRulesDef rules)
    {
        if (!(ppGiver > rules.shareAbove) || !(ppReceiver < 1))
        {
            return 0;
        }
        final double surplus = (ppGiver - rules.shareAbove) * basketGiver;
        final double shortfall = (1 - ppReceiver) * basketReceiver;
        return Math.max(0, rules.shareRate * trait * Math.min(surplus, shortfall));
    }
}
