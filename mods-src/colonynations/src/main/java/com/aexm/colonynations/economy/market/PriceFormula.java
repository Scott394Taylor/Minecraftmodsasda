package com.aexm.colonynations.economy.market;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Barter;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Prices;

/**
 * Emerald Economy (docs/economy/design.md 9.1): the price of a resource in a settlement.
 * <pre>
 *   p_k = v_k x clamp((D_k / S_k) ^ epsilon, floor, ceiling)
 *   D_k = max(0.1, daily use)                      (citizens eat food, goods, luxury; buildings wear wood and stone)
 *   S_k = max(0.1, daily output + stock / coverDays)
 * </pre>
 * {@code v_k} is the resource unit's value from the valuation table (16 of its reference item, D-E15). The numbers
 * come from {@code price_rules/}: {@code default}, or {@code controlled} for a government whose exchange mode has
 * {@code priceRules} (food capped at {@code foodCeiling}). All of it is game balance.
 * <p>
 * Two readings (D-E18): D has the same 0.1 floor as S, so a town that neither uses nor holds a good prices it at its
 * value (factor 1) and a town that holds a good it does not use prices it low; and "open orders" in 9.1 count as
 * nothing for now, because a simulated town's building costs are build points, not goods.
 */
public final class PriceFormula
{
    public static final double MIN = 0.1;

    private static volatile java.util.Map<String, PriceRulesDef> current = java.util.Map.of();

    private PriceFormula()
    {
    }

    /** The loaded {@code price_rules/}, so a trade during the day can re-price a town (set by the data loader). */
    public static void setCurrent(final java.util.Map<String, PriceRulesDef> rules)
    {
        current = rules == null ? java.util.Map.of() : java.util.Map.copyOf(rules);
    }

    /** Rules by id from the loaded data, else {@code default}, else the built-in numbers. */
    public static PriceRulesDef current(final String id)
    {
        final PriceRulesDef r = id == null ? null : current.get(id);
        if (r != null)
        {
            return r;
        }
        final PriceRulesDef d = current.get(PriceRulesDef.DEFAULT);
        return d != null ? d : new PriceRulesDef();
    }

    /**
     * After a trade changed a town's stock during the day: re-price that resource if the economy priced the town at
     * dawn (a sale or barter moves the price at once, as the need/surplus formula did).
     */
    public static void refresh(final Settlement s, final Resource r)
    {
        if (s.priceFactor == null || s.priceFactor.isEmpty())
        {
            return;
        }
        final double f = factor(s, r, current(s.priceRules));
        s.priceFactor.put(r.id(), Math.round(f * 10000.0) / 10000.0);
    }

    public static double demand(final Settlement s, final Resource r)
    {
        return Math.max(MIN, Prices.consumption(s, r));
    }

    public static double supply(final Settlement s, final Resource r, final PriceRulesDef rules)
    {
        return Math.max(MIN, s.output(r) + s.stock(r) / Math.max(1, rules.coverDays));
    }

    public static double ceiling(final PriceRulesDef rules, final Resource r)
    {
        return r == Resource.FOOD && rules.foodCeiling > 0 ? Math.max(rules.floor, rules.foodCeiling) : rules.ceiling;
    }

    /** clamp((D / S) ^ epsilon, floor, ceiling). */
    public static double factor(final double demand, final double supply, final PriceRulesDef rules, final Resource r)
    {
        final double ratio = Math.max(MIN, demand) / Math.max(MIN, supply);
        final double f = Math.pow(ratio, rules.epsilon);
        return Math.max(rules.floor, Math.min(ceiling(rules, r), f));
    }

    public static double factor(final Settlement s, final Resource r, final PriceRulesDef rules)
    {
        return factor(demand(s, r), supply(s, r, rules), rules, r);
    }

    /** The rules a faction in this exchange mode prices by: {@code controlled} if its mode has price rules. */
    public static PriceRulesDef rules(final Content content, final ExchangeModeDef mode)
    {
        if (mode != null && mode.priceRules && content != null)
        {
            final PriceRulesDef c = content.priceRules.get(PriceRulesDef.CONTROLLED);
            if (c != null)
            {
                return c;
            }
        }
        return Barter.rules(content);
    }
}
