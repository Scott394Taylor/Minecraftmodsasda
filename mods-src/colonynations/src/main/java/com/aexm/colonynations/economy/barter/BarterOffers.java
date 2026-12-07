package com.aexm.colonynations.economy.barter;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Barter offers at an AI town's market (docs/economy/design.md 3.4, 8.2; Phase 2a part 2): for each good the town can
 * spare, the good the player can best give for it at a fair count by the shared valuation table. The town keeps a week
 * of its own use (as for a sale) and must have room for what it receives; a good is never bartered for a good of the
 * same resource (the town's stock of that resource would only move in a circle). Pure.
 */
public final class BarterOffers
{
    /** One swap: the player gets {@code wantItems} of {@code want} and gives {@code giveItems} of {@code give}. */
    public record Offer(String want, String wantItem, int wantItems, double wantUnits, String give, String giveItem, int giveItems,
                        double giveUnits, double wantValue, double giveValue)
    {
    }

    private BarterOffers()
    {
    }

    /**
     * Offers for {@code lots} lots of each good the town spares, in {@code order}. {@code have}: trade good id -> items
     * the player keeps in the warehouse.
     */
    public static List<Offer> offers(final Content content, final Valuation table, final PriceRulesDef rules, final Settlement town,
                                     final Map<String, Integer> have, final int lots, final List<String> order)
    {
        final List<Offer> out = new ArrayList<>();
        for (final String want : order)
        {
            Offer best = null;
            for (final String give : order)
            {
                final Offer o = offer(content, table, rules, town, have, lots, want, give);
                if (o != null && (best == null || have.getOrDefault(give, 0) - o.giveItems() > have.getOrDefault(best.give(), 0) - best.giveItems()))
                {
                    best = o;
                }
            }
            if (best != null)
            {
                out.add(best);
            }
        }
        return out;
    }

    /** The swap of {@code lots} lots of {@code want} for {@code give}, or null when the town or the player cannot make it. */
    public static Offer offer(final Content content, final Valuation table, final PriceRulesDef rules, final Settlement town,
                              final Map<String, Integer> have, final int lots, final String want, final String give)
    {
        final TradeGoodDef w = content.tradeGoods.get(want);
        final TradeGoodDef g = content.tradeGoods.get(give);
        if (w == null || g == null || want.equals(give) || lots <= 0)
        {
            return null;
        }
        final Resource rw = Resource.byId(w.resource);
        final Resource rg = Resource.byId(g.resource);
        if (rw == null || rg == null || rw == rg || Market.available(town, rw) < lots)
        {
            return null;
        }
        final int wantItems = lots * Math.max(1, w.perUnit);
        final double wantValue = wantItems * table.item(w.item);
        final int n = Barter.fairCount(table, g.item, wantValue, rules.barterFriction);
        if (n <= 0 || n > have.getOrDefault(give, 0))
        {
            return null;
        }
        final double giveUnits = n / (double) Math.max(1, g.perUnit);
        if (Market.room(town, rg) < Math.ceil(giveUnits - 1e-9))
        {
            return null;
        }
        return new Offer(want, w.item, wantItems, lots, give, g.item, n, giveUnits, wantValue, n * table.item(g.item));
    }

    /**
     * The town's side of a barter: the goods it gives leave its stock at once, the goods it gets arrive with the
     * caravan ({@link Market#received}). No emeralds move.
     */
    public static void townGives(final Settlement town, final Offer o, final Content content)
    {
        final Resource rw = Resource.byId(content.tradeGoods.get(o.want()).resource);
        town.setStock(rw, com.aexm.colonynations.util.MathUtil.round2(Math.max(0, town.stock(rw) - o.wantUnits())));
        Market.refresh(town, rw);
    }
}
