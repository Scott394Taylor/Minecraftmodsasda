package com.aexm.colonynations.economy.market;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Emerald Economy (docs/economy/design.md 9.1 to 9.3): each dawn, every settlement's price of each resource. The
 * factor goes into {@link Settlement#priceFactor}, which {@code trade/Prices} uses as its market factor, so one price
 * drives the market page and the barter section; the price {@code v_k x factor} goes into a {@code historyDays} history
 * per settlement. A spike is today's price at or above {@code spikeRatio} times the mean of the previous 7 days (only
 * once a week of history exists); it is reported once, and again only after the price fell back below that mean.
 * With the economy off the factors are cleared and {@code Prices} keeps its own need/surplus formula.
 * <p>
 * The dawn runs before the day's settlement simulation, so it prices from the stock and output of the day before.
 */
public final class MarketDay
{
    public static final int SPIKE_WINDOW = 7;

    public record Spike(String settlement, String resource, double mean, double price)
    {
    }

    private MarketDay()
    {
    }

    public static List<Spike> dawn(final WorldState state, final Content content, final long day)
    {
        final EconomyRecord rec = MoneyLedger.record(state);
        final List<Spike> spikes = new ArrayList<>();
        if (!EconomySettings.get().enabled())
        {
            state.settlements.values().forEach(s -> {
                s.priceFactor.clear();
                s.purchasing = 0;
                s.economyMorale = 0;
            });
            rec.priceHistory.clear();
            rec.spiking.clear();
            return spikes;
        }
        if (rec.lastPriceDay == day)
        {
            return spikes;
        }
        rec.lastPriceDay = day;
        final Valuation table = Valuation.current();
        rec.priceHistory.keySet().removeIf(id -> state.settlement(id) == null);
        rec.spiking.removeIf(k -> state.settlement(k.substring(0, Math.max(0, k.lastIndexOf('|')))) == null);
        for (final Settlement s : state.settlements.values())
        {
            final Nation n = s.nation == null ? null : state.nation(s.nation);
            final PriceRulesDef rules = PriceFormula.rules(content, n == null ? null : ExchangeModes.of(content, n));
            s.priceRules = rules.id;
            final Map<String, List<Double>> hist = rec.priceHistory.computeIfAbsent(s.id, k -> new LinkedHashMap<>());
            // Phase 4a part 3 (design 20.10): the capital Exchange (spec 08) damps how far prices drift from the value.
            final double drift = com.aexm.colonynations.economy.tax.Taxes.capital(n, com.aexm.colonynations.economy.tax.Taxes.CAPITAL_PRICE_DRIFT);
            for (final Resource r : Resource.values())
            {
                // Spec 10 Provincial Decrees (docs/overhaul/design.md 7.1, 7.2): every resource x the decrees' price terms,
                // food also x their food price terms, within the rules' floor and ceiling; exactly the old factor with the
                // overhaul off (NaN left as it is).
                final double damped = damp(PriceFormula.factor(s, r, rules), drift);
                final double hook = com.aexm.colonynations.overhaul.OverhaulHooks.priceFactor(state, s, r);
                final double f = hook == 1.0 || Double.isNaN(damped) ? damped
                    : Math.max(rules.floor, Math.min(PriceFormula.ceiling(rules, r), damped * hook));
                s.priceFactor.put(r.id(), round(f, 4));
                final double price = round(table.unitValue(r) * f, 3);
                final List<Double> h = hist.computeIfAbsent(r.id(), k -> new ArrayList<>());
                final Spike spike = check(s.id, r.id(), h, price, rules.spikeRatio, rec);
                if (spike != null)
                {
                    spikes.add(spike);
                }
                h.add(price);
                while (h.size() > Math.max(1, rules.historyDays))
                {
                    h.remove(0);
                }
            }
            // Phase 3a (design 10.3): the household's purchasing power at today's prices, and its morale term.
            final double pp = com.aexm.colonynations.economy.citizen.Purchasing.town(s, table);
            final double hh = com.aexm.colonynations.economy.citizen.Purchasing.h(pp, rules);
            s.purchasing = Double.isNaN(pp) ? 0 : round(pp, 3);
            s.economyMorale = Double.isNaN(pp) ? 0 : round(com.aexm.colonynations.economy.citizen.Purchasing.moraleTerm(hh, rules), 2);
        }
        return spikes;
    }

    /** A factor moved toward 1 by {@code drift} (0 = unchanged, 1 = always the value): 1 + (f - 1) x (1 - drift). */
    public static double damp(final double factor, final double drift)
    {
        if (Double.isNaN(factor) || !(drift > 0))
        {
            return factor;
        }
        return 1 + (factor - 1) * (1 - Math.min(1, drift));
    }

    /** Mean of the last {@link #SPIKE_WINDOW} prices, or NaN with fewer. */
    public static double mean(final List<Double> h)
    {
        if (h == null || h.size() < SPIKE_WINDOW)
        {
            return Double.NaN;
        }
        double sum = 0;
        for (int i = h.size() - SPIKE_WINDOW; i < h.size(); i++)
        {
            sum += h.get(i);
        }
        return sum / SPIKE_WINDOW;
    }

    private static Spike check(final String sid, final String res, final List<Double> h, final double price, final double ratio,
                               final EconomyRecord rec)
    {
        final double mean = mean(h);
        if (Double.isNaN(mean) || mean <= 0)
        {
            return null;
        }
        final String key = sid + "|" + res;
        if (rec.spiking.contains(key))
        {
            if (price < mean)
            {
                rec.spiking.remove(key);
            }
            return null;
        }
        if (price >= ratio * mean)
        {
            rec.spiking.add(key);
            return new Spike(sid, res, round(mean, 3), price);
        }
        return null;
    }

    private static double round(final double v, final int places)
    {
        final double m = Math.pow(10, places);
        return Math.round(v * m) / m;
    }
}
