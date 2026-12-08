package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.market.MarketDay;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import com.aexm.colonynations.trade.Prices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 2b: the price formula, history and spikes (docs/economy/design.md 9.1 to 9.3). */
class PricesTest
{
    private Content content;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        Valuation.setCurrent(Valuation.of(content));
        PriceFormula.setCurrent(content.priceRules);
    }

    @AfterEach
    void reset()
    {
        EconomySettings.reset();
        Valuation.setCurrent(Valuation.BUILT_IN);
        PriceFormula.setCurrent(null);
    }

    private static Settlement town(final String id, final String nation, final int pop, final double output, final double stock)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = nation;
        s.population = pop;
        s.lastOutput.put(Resource.FOOD.id(), output);
        s.setStock(Resource.FOOD, stock);
        return s;
    }

    private static Nation faction(final WorldState state, final String id, final String gov)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.government = gov;
        n.gov = new GovState();
        state.nations.put(id, n);
        return n;
    }

    @Test
    void workedExample()
    {
        final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, "polis"));
        assertEquals(PriceRulesDef.CONTROLLED, rules.id, "Polis has price rules (section 19)");
        final PriceRulesDef free = PriceFormula.rules(content, ExchangeModes.of(content, "mining_free_town"));
        assertEquals(PriceRulesDef.DEFAULT, free.id);
        assertEquals(0.8, Valuation.current().unitValue(Resource.FOOD), 1e-9, "16 x 0.05");

        // A town of 30 needs 30 food a day, produces 24 and holds 56: S = 32, D/S = 0.9375, ^0.6 = 0.962, p = 0.77.
        final Settlement s = town("t", null, 30, 24, 56);
        assertEquals(30, PriceFormula.demand(s, Resource.FOOD), 1e-9);
        assertEquals(32, PriceFormula.supply(s, Resource.FOOD, free), 1e-9);
        final double f = PriceFormula.factor(s, Resource.FOOD, free);
        assertEquals(0.962, f, 5e-4);
        assertEquals(0.77, 0.8 * f, 5e-3);

        // A famine week (output 10, stock 7): S = 11, D/S = 2.73, ^0.6 = 1.83, p = 1.46; controlled caps at 1.00.
        final Settlement famine = town("f", null, 30, 10, 7);
        assertEquals(1.826, PriceFormula.factor(famine, Resource.FOOD, free), 5e-3);
        assertEquals(1.46, 0.8 * PriceFormula.factor(famine, Resource.FOOD, free), 5e-3);
        assertEquals(1.00, 0.8 * PriceFormula.factor(famine, Resource.FOOD, rules), 1e-9, "the narh ceiling, 0.8 x 1.25");
        assertEquals(2.0, PriceFormula.ceiling(rules, Resource.WOOD), 1e-9, "only food is capped lower");
    }

    @Test
    void goodsATownDoesNotUse()
    {
        final PriceRulesDef rules = PriceFormula.rules(content, null);
        final Settlement s = town("t", null, 30, 24, 56);
        assertEquals(1.0, PriceFormula.factor(s, Resource.ORE, rules), 1e-9, "none used, none held: priced at its value (D-E18)");
        s.setStock(Resource.ORE, 40);
        assertEquals(rules.floor, PriceFormula.factor(s, Resource.ORE, rules), 1e-9, "held but not used: the floor");
    }

    @Test
    void anExchangeDampsPriceDrift()
    {
        // Emerald Economy Phase 4a part 3 (docs/economy/design.md 20.10): the capital Exchange's priceDrift (spec 08).
        assertEquals(1.2, MarketDay.damp(1.5, 0.6), 1e-9, "1 + 0.5 x 0.4");
        assertEquals(0.9, MarketDay.damp(0.75, 0.6), 1e-9, "1 - 0.25 x 0.4");
        assertEquals(1.5, MarketDay.damp(1.5, 0), 1e-9);
        assertEquals(1.0, MarketDay.damp(1.5, 2), 1e-9, "at most all the way to the value");

        final WorldState state = new WorldState();
        faction(state, "a", "monarchy");
        final Settlement free = town("free", "a", 10, 7, 0);
        state.settlements.put(free.id, free);
        MarketDay.dawn(state, content, 1);
        final double raw = free.priceFactor.get("food");
        assertTrue(raw > 1.05, "a short town pays more than the value: " + raw);
        state.nation("a").gov.capital.put(com.aexm.colonynations.economy.tax.Taxes.CAPITAL_PRICE_DRIFT, 0.24);
        MarketDay.dawn(state, content, 2);
        assertEquals(1 + (raw - 1) * 0.76, free.priceFactor.get("food"), 1e-3, "24% less drift (a level-3 Exchange, staffed)");
    }

    @Test
    void dawnPricesHistoryAndSpikes()
    {
        final WorldState state = new WorldState();
        faction(state, "sul", "sultanate");
        final Settlement s = town("s", "sul", 30, 24, 56);
        state.settlements.put(s.id, s);
        long day = 1;
        for (; day <= 7; day++)
        {
            assertTrue(MarketDay.dawn(state, content, day).isEmpty(), "no spike while the price is steady");
        }
        assertEquals(PriceRulesDef.CONTROLLED, s.priceRules, "a Sultanate prices by the controlled rules");
        assertEquals(s.priceFactor.get("food"), Prices.marketMultiplier(s, Resource.FOOD, 0.6), 1e-9, "Prices reads the factor");
        assertEquals(0.77, state.economy.priceHistory.get("s").get("food").get(6), 5e-3);
        assertTrue(MarketDay.dawn(state, content, 7).isEmpty(), "a dawn runs once a day");
        assertEquals(7, state.economy.priceHistory.get("s").get("food").size());

        // Famine: 0.77 -> 1.00 (capped) is not a spike (1.30 < 1.5).
        s.lastOutput.put("food", 10.0);
        s.setStock(Resource.FOOD, 7);
        assertTrue(MarketDay.dawn(state, content, day++).isEmpty(), "the narh cap keeps 1.00 below 1.5 x 0.77");
        assertEquals(1.0, state.economy.priceHistory.get("s").get("food").get(7), 1e-9);

        final WorldState free = new WorldState();
        faction(free, "mf", "mining_free_town");
        final Settlement t = town("t", "mf", 30, 24, 56);
        free.settlements.put(t.id, t);
        for (long d = 1; d <= 7; d++)
        {
            MarketDay.dawn(free, content, d);
        }
        t.lastOutput.put("food", 10.0);
        t.setStock(Resource.FOOD, 7);
        final List<MarketDay.Spike> spikes = MarketDay.dawn(free, content, 8);
        assertEquals(1, spikes.size());
        assertEquals("food", spikes.get(0).resource());
        assertEquals(0.77, spikes.get(0).mean(), 5e-3);
        assertEquals(1.46, spikes.get(0).price(), 5e-3);
        assertTrue(MarketDay.dawn(free, content, 9).isEmpty(), "reported once while it stays high");
        t.lastOutput.put("food", 24.0);
        t.setStock(Resource.FOOD, 56);
        MarketDay.dawn(free, content, 10);
        assertFalse(free.economy.spiking.contains("t|food"), "re-armed once below the mean");

        for (long d = 11; d <= 40; d++)
        {
            MarketDay.dawn(free, content, d);
        }
        assertEquals(30, free.economy.priceHistory.get("t").get("food").size(), "historyDays");

        free.settlements.remove("t");
        MarketDay.dawn(free, content, 41);
        assertFalse(free.economy.priceHistory.containsKey("t"), "a gone town's history is dropped");

        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(state.economy.priceHistory, back.economy.priceHistory, "history saves");
        assertEquals(s.priceFactor, back.settlements.get("s").priceFactor);
    }

    @Test
    void aTradeRepricesAtOnce()
    {
        final WorldState state = new WorldState();
        faction(state, "mf", "mining_free_town");
        final Settlement s = town("s", "mf", 30, 24, 56);
        state.settlements.put(s.id, s);
        MarketDay.dawn(state, content, 1);
        final double before = Prices.marketMultiplier(s, Resource.FOOD, 0.6);
        s.setStock(Resource.FOOD, 0);
        Market.refresh(s, Resource.FOOD);
        assertTrue(Prices.marketMultiplier(s, Resource.FOOD, 0.6) > before, "selling the stock off raises the price");
    }

    @Test
    void economyOffKeepsTheOldFormula()
    {
        EconomySettings.set(new EconomySettings(false, 2000, 10, 60, 5, 5, true));
        final WorldState state = new WorldState();
        final Settlement s = town("s", null, 30, 24, 56);
        s.priceFactor.put("food", 1.7);
        state.settlements.put(s.id, s);
        MarketDay.dawn(state, content, 1);
        assertTrue(s.priceFactor.isEmpty());
        assertTrue(state.economy.priceHistory.isEmpty());
        Market.refresh(s, Resource.FOOD);
        assertTrue(s.priceFactor.isEmpty(), "no re-pricing with the economy off");
    }
}
