package com.aexm.colonynations.economy.barter;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExchangeModeDef;
import com.aexm.colonynations.data.PriceRulesDef;

import java.util.Map;

/**
 * Barter between two sides (docs/economy/design.md 3.4, 8.2). A deal of bundle X for bundle Y is fair when
 * <pre>|V(X) - V(Y)| &lt;= f x max(V(X), V(Y))</pre>
 * with friction f from {@code price_rules/default.json}: {@code barterFriction} (0.10) for goods,
 * {@code weighedFriction} (0.02) when one bundle is only emeralds and a side weighs them as goods (Jarldom). The test is
 * symmetric by construction: swapping X and Y, or the two sides, gives the same answer. Pure.
 */
public final class Barter
{
    /** The outcome of a valuation: both values, the gap, the friction used and whether the deal is fair. */
    public record Verdict(double offered, double asked, double gap, double friction, boolean fair)
    {
    }

    private Barter()
    {
    }

    /** The rules in force: {@code price_rules/default}, or the built-in defaults. */
    public static PriceRulesDef rules(final Content content)
    {
        final PriceRulesDef d = content == null ? null : content.priceRules.get(PriceRulesDef.DEFAULT);
        return d != null ? d : new PriceRulesDef();
    }

    /**
     * Values {@code x} (offered by side 1) against {@code y} (offered by side 2). {@code weighed}: a side weighs
     * emeralds as goods; the lower friction then applies when one bundle is only emeralds.
     */
    public static Verdict judge(final Valuation table, final PriceRulesDef rules, final Map<String, Integer> x, final Map<String, Integer> y,
                                final boolean weighed)
    {
        final double vx = table.value(x);
        final double vy = table.value(y);
        final boolean coin = onlyEmeralds(x) || onlyEmeralds(y);
        final double f = weighed && coin ? rules.weighedFriction : rules.barterFriction;
        return judge(vx, vy, f);
    }

    /** The bare test on two values. */
    public static Verdict judge(final double vx, final double vy, final double friction)
    {
        final double gap = Math.abs(vx - vy);
        final double top = Math.max(vx, vy);
        // A tiny tolerance so a gap that equals the bound on paper is not lost to floating point.
        final boolean fair = top > 0 && gap <= friction * top + 1e-9;
        return new Verdict(vx, vy, gap, friction, fair);
    }

    /** Both factions' modes allow barter between them (design 3.4): barter or mixed on both sides. */
    public static boolean allowed(final ExchangeModeDef a, final ExchangeModeDef b)
    {
        return a != null && b != null && a.barters() && b.barters();
    }

    /** Either side weighs emeralds as goods (Jarldom). */
    public static boolean weighed(final ExchangeModeDef a, final ExchangeModeDef b)
    {
        return a != null && a.weighed || b != null && b.weighed;
    }

    /**
     * Fewest items of {@code item} that make a fair deal against a bundle worth {@code value}, or -1 when no count does.
     * Used to suggest a counter-offer.
     */
    public static int fairCount(final Valuation table, final String item, final double value, final double friction)
    {
        final double v = table.item(item);
        if (v <= 0 || value <= 0)
        {
            return -1;
        }
        final int from = Math.max(1, (int) Math.floor(value * (1 - friction) / v));
        final int to = (int) Math.ceil(value / Math.max(1e-9, 1 - friction) / v) + 1;
        for (int n = from; n <= to; n++)
        {
            if (judge(n * v, value, friction).fair())
            {
                return n;
            }
        }
        return -1;
    }

    private static boolean onlyEmeralds(final Map<String, Integer> bundle)
    {
        boolean any = false;
        for (final Map.Entry<String, Integer> e : bundle.entrySet())
        {
            if (e.getValue() == null || e.getValue() <= 0)
            {
                continue;
            }
            if (!Valuation.EMERALD_ID.equals(e.getKey()))
            {
                return false;
            }
            any = true;
        }
        return any;
    }
}
