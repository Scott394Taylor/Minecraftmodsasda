package com.aexm.colonynations.core;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.market.MarketDay;
import com.aexm.colonynations.economy.market.MarketHut;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.markethut.BuildingMarket;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Markets page of the Government bookmark (Emerald Economy Phase 2b part 2, docs/economy/design.md 9 and 13; D-E21):
 * whether the faction's Markets trade (or why they are closed), and for each of its towns the best Market hut with its
 * stalls, and today's price of each resource against its 7-day mean, a spike marked. Server side; the rows travel in
 * {@link NationsViewPayload}.
 */
public final class MarketPages
{
    public static final String PAGE = "markets";

    private MarketPages()
    {
    }

    public static Row menuRow(final WorldState state, final Nation self)
    {
        return Row.button(Component.translatable("colonynations.market.menu", String.valueOf(towns(state, self).size())), "gov:" + PAGE,
            Component.translatable("colonynations.gov.open"));
    }

    static List<Settlement> towns(final WorldState state, final Nation self)
    {
        return state.settlements.values().stream().filter(s -> self.id.equals(s.nation)).toList();
    }

    /** The highest Market hut level in a town's colony (0 = none, or no colony). */
    public static int marketLevel(final Settlement s)
    {
        final IColony colony = RealColonies.colony(s);
        if (colony == null)
        {
            return 0;
        }
        int best = 0;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b instanceof BuildingMarket)
            {
                best = Math.max(best, b.getBuildingLevel());
            }
        }
        return best;
    }

    public static void page(final List<Row> rows, final WorldState state, final Content content, final Nation self)
    {
        final String closed = MarketHut.closedReason(content, self);
        rows.add(Row.line(closed == null ? Component.translatable("colonynations.market.open") : Component.translatable(closed),
            closed == null ? NationsViewPayload.HEADER : NationsViewPayload.WARN));
        final EconomyRecord rec = MoneyLedger.record(state);
        final Valuation table = Valuation.current();
        for (final Settlement s : towns(state, self))
        {
            final int level = marketLevel(s);
            rows.add(Row.line(level > 0
                ? Component.translatable("colonynations.market.town", s.name, String.valueOf(level), String.valueOf(MarketHut.stalls(level)))
                : Component.translatable("colonynations.market.town_none", s.name), NationsViewPayload.HEADER));
            citizenRows(rows, rec, s, level);
            final Map<String, List<Double>> hist = rec.priceHistory.get(s.id);
            if (hist == null || hist.isEmpty())
            {
                rows.add(Row.line(Component.translatable("colonynations.market.unpriced")));
                continue;
            }
            for (final Resource r : Resource.values())
            {
                final List<Double> h = hist.get(r.id());
                if (h == null || h.isEmpty())
                {
                    continue;
                }
                final double today = h.get(h.size() - 1);
                final double mean = MarketDay.mean(h.subList(0, h.size() - 1));
                final boolean spike = rec.spiking.contains(s.id + "|" + r.id());
                final Component name = Component.translatable("colonynations.resource." + r.id());
                rows.add(Row.line(Double.isNaN(mean)
                    ? Component.translatable("colonynations.market.price_new", name, fmt(today), fmt(table.unitValue(r)))
                    : Component.translatable(spike ? "colonynations.market.price_spike" : "colonynations.market.price", name, fmt(today), fmt(mean)),
                    spike ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
            }
        }
    }

    /** Phase 3b (design 10.2, 10.3): the town's payroll, its citizens' purchasing power, and the wage deposit. */
    static void citizenRows(final List<Row> rows, final EconomyRecord rec, final Settlement s, final int level)
    {
        if (level <= 0)
        {
            return;
        }
        final String prefix = s.id + "|";
        double sum = 0;
        int n = 0;
        int priced = 0;
        for (final Map.Entry<String, com.aexm.colonynations.economy.citizen.CitizenTrade.State> e : rec.citizens.entrySet())
        {
            if (e.getKey().startsWith(prefix) && !Double.isNaN(e.getValue().pp))
            {
                sum += e.getValue().pp;
                n++;
                if (e.getValue().pp < 1)
                {
                    priced++;
                }
            }
        }
        rows.add(Row.line(n == 0
            ? Component.translatable("colonynations.market.citizens_none")
            : Component.translatable("colonynations.market.citizens", fmt(sum / n), String.valueOf(priced), String.valueOf(n)),
            priced * 2 > n ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        final double payroll = rec.payroll.getOrDefault(s.id, 0.0);
        if (s.playerOwned)
        {
            rows.add(Row.button(Component.translatable("colonynations.market.payroll", fmt(payroll)), "gov:market_pay:" + s.id,
                Component.translatable("colonynations.market.payroll.button", String.valueOf(CitizenTradeService.DEPOSIT))));
        }
        else
        {
            rows.add(Row.line(Component.translatable("colonynations.market.payroll", fmt(payroll))));
        }
    }

    private static String fmt(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
