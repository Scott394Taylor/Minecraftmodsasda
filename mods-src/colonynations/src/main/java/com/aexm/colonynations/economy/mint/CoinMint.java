package com.aexm.colonynations.economy.mint;

import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * The player's Coin Mint (Emerald Economy Phase 4a part 2, docs/economy/design.md 6 and 20.9), pure. A player faction
 * whose government strikes coin ({@code exchange_modes} {@code mint}) turns raw ore from the player's inventory into
 * emeralds, up to the same daily cap as an AI capital's Mint. The minted emeralds are booked to the faction (MINTED) and
 * reach its treasury as items with the next delivery (design 2.5).
 * <pre>
 *   per item = mintPerOreUnit x item value / ore unit value      ore unit value = 16 x the reference ore item's value
 *   cap      = (mintCap + the Treasury and Mint's mintCap) x 2 with the mint institution
 * </pre>
 * The AI Mint pays {@code mintPerOreUnit} for an ore unit of the reference item (16 coal, 1.12 emeralds of value), so a
 * player is paid the same share of the ore's value: one raw iron (valued as the iron ingot it smelts into, 1.0) gives
 * 0.25 x 1.0 / 1.12 = 0.22 emeralds; one raw copper (0.25) gives 0.06. Which items count is the item tag
 * {@code colonynations:mint_ore}; their values are in {@code valuations/}.
 */
public final class CoinMint
{
    private CoinMint()
    {
    }

    /** Emeralds one item gives: the AI Mint's share of the ore's value. 0 when either value is unknown. */
    public static double perItem(final PriceRulesDef rules, final double itemValue, final double oreUnitValue)
    {
        if (!(itemValue > 0) || !(oreUnitValue > 0))
        {
            return 0;
        }
        return rules.mintPerOreUnit * itemValue / oreUnitValue;
    }

    /** {@link #perItem} with the reference ore unit of {@code table}. */
    public static double perItem(final PriceRulesDef rules, final Valuation table, final String itemId)
    {
        return perItem(rules, table.item(itemId), table.unitValue(Resource.ORE));
    }

    /** What the faction's mint has struck today. */
    public static double struck(final EconomyRecord rec, final String faction, final long day)
    {
        return rec.mintDay == day ? rec.minted.getOrDefault(faction, 0.0) : 0;
    }

    /** What is left of today's cap. */
    public static double left(final EconomyRecord rec, final String faction, final double cap, final long day)
    {
        return Math.max(0, MathUtil.round2(cap - struck(rec, faction, day)));
    }

    /** Books what the faction struck today (a new day starts every faction at 0). */
    public static void record(final EconomyRecord rec, final String faction, final double amount, final long day)
    {
        if (rec.mintDay != day)
        {
            rec.minted.clear();
            rec.mintDay = day;
        }
        if (amount > 0)
        {
            rec.minted.merge(faction, MathUtil.round2(amount), (a, b) -> MathUtil.round2(a + b));
        }
    }

    /** One kind of ore the player carries: how many and what one gives. */
    public record Lot(String item, int count, double perItem)
    {
    }

    /** How many of each lot to take (same order as given) and the emeralds they give. */
    public record Plan(int[] take, double minted)
    {
        public int items()
        {
            int n = 0;
            for (final int t : take)
            {
                n += t;
            }
            return n;
        }
    }

    /**
     * Takes whole items, lot by lot in the order given, while the next item still fits in what is left of the cap. An
     * item worth more than what is left is not taken (no ore is used up for nothing).
     */
    public static Plan plan(final List<Lot> lots, final double left)
    {
        final int[] take = new int[lots.size()];
        double minted = 0;
        for (int i = 0; i < lots.size(); i++)
        {
            final Lot l = lots.get(i);
            if (!(l.perItem() > 0) || l.count() <= 0)
            {
                continue;
            }
            final int fit = (int) Math.floor((left - minted) / l.perItem() + 1e-9);
            final int n = Math.max(0, Math.min(l.count(), fit));
            take[i] = n;
            minted += n * l.perItem();
        }
        return new Plan(take, MathUtil.round2(minted));
    }

    /** The lots of {@code items} (item id, count) that are worth something, in the order given. */
    public static List<Lot> lots(final PriceRulesDef rules, final Valuation table, final List<java.util.Map.Entry<String, Integer>> items)
    {
        final List<Lot> out = new ArrayList<>();
        for (final java.util.Map.Entry<String, Integer> e : items)
        {
            final double p = perItem(rules, table, e.getKey());
            if (p > 0 && e.getValue() != null && e.getValue() > 0)
            {
                out.add(new Lot(e.getKey(), e.getValue(), p));
            }
        }
        return out;
    }
}
