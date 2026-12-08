package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.citizen.Purchasing;
import com.aexm.colonynations.economy.market.MarketDay;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.EconomyRules;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 3a: purchasing power, its happiness and morale terms, and sharing (docs/economy/design.md 10.3, 10.4). */
class PurchasingTest
{
    private Content content;
    private PriceRulesDef rules;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        Valuation.setCurrent(Valuation.of(content));
        PriceFormula.setCurrent(content.priceRules);
        rules = PriceFormula.rules(content, null);
    }

    @AfterEach
    void reset()
    {
        EconomySettings.reset();
        Valuation.setCurrent(Valuation.BUILT_IN);
        PriceFormula.setCurrent(null);
    }

    @Test
    void workedExampleOfDesign103()
    {
        assertEquals(1.5, rules.purchasingBeta, 1e-9);
        assertEquals(10, rules.moraleWeight, 1e-9);
        // Income 0.30, basket 0.12 + 0.10 + 0.08 = 0.30: PP 1, h 0, neutral.
        assertEquals(0, Purchasing.h(0.30 / 0.30, rules), 1e-12);
        assertEquals(1, Purchasing.happinessFactor(0), 1e-12);
        // Prices rise 30%: C 0.39, PP 0.769, h -0.394, factor 0.80, simulated morale -3.9.
        final double h = Purchasing.h(0.30 / 0.39, rules);
        assertEquals(-0.394, h, 5e-4);
        assertEquals(0.80, Purchasing.happinessFactor(h), 5e-3);
        assertEquals(-3.94, Purchasing.moraleTerm(h, rules), 5e-3);
        // h is clamped to [-1, 1]; nothing to spend at all is -1.
        assertEquals(1, Purchasing.h(5, rules), 1e-12);
        assertEquals(-1, Purchasing.h(0.1, rules), 1e-12);
        assertEquals(-1, Purchasing.h(0, rules), 1e-12);
        assertEquals(0.5, Purchasing.happinessFactor(-1), 1e-12);
        assertEquals(1.5, Purchasing.happinessFactor(1), 1e-12);
    }

    @Test
    void workedExampleOfDesign104()
    {
        // Receiver PP 0.8, C 0.30 (shortfall 0.06); Warm giver PP 1.6, C 0.30 (surplus 0.12): 0.5 x 1.5 x 0.06 = 0.045.
        assertEquals(0.045, Purchasing.gift(1.6, 0.30, 0.8, 0.30, 1.5, rules), 1e-9);
        assertEquals(0.030, Purchasing.gift(1.6, 0.30, 0.8, 0.30, 1.0, rules), 1e-9, "an ordinary giver");
        assertEquals(0, Purchasing.gift(1.1, 0.30, 0.8, 0.30, 1.5, rules), 1e-12, "a giver below 1.2 keeps it");
        assertEquals(0, Purchasing.gift(1.6, 0.30, 1.0, 0.30, 1.5, rules), 1e-12, "a receiver at 1 needs nothing");
        assertEquals(0.5 * 0.4 * 0.30, Purchasing.gift(1.6, 0.30, 0.1, 0.30, 1.0, rules), 1e-9, "capped by the giver's surplus");
    }

    @Test
    void aTownsHousehold()
    {
        final Settlement s = new Settlement();
        s.id = "t";
        s.name = "t";
        s.population = 10;
        s.lastOutput.put(Resource.FOOD.id(), 12.0);
        s.lastOutput.put(Resource.WOOD.id(), 4.0);
        final Valuation v = Valuation.current();
        final double food = v.unitValue(Resource.FOOD);
        final double c = EconomyRules.FOOD_PER_CITIZEN * food + EconomyRules.GOODS_PER_CITIZEN * v.unitValue(Resource.GOODS)
            + EconomyRules.LUXURY_PER_CITIZEN * v.unitValue(Resource.LUXURY);
        assertEquals(c, Purchasing.basket(s, v), 1e-9, "before the first dawn every factor is 1");
        final double i = 12 * food / 10;  // wood is building stock, not household income (D-E23)
        assertEquals(i, Purchasing.income(s, v), 1e-9);
        assertEquals(i / c, Purchasing.town(s, v), 1e-9);

        // Dear food: the basket costs more, the town's own food output is worth more too (it sells what it makes).
        s.priceFactor.put(Resource.FOOD.id(), 1.3);
        final double c2 = c + 0.3 * food;
        final double i2 = i + 0.3 * 12 * food / 10;
        assertEquals(i2 / c2, Purchasing.town(s, v), 1e-9);

        s.population = 0;
        assertTrue(Double.isNaN(Purchasing.town(s, v)), "no people, no household");
    }

    @Test
    void theDawnSetsTheMoraleTermAndEconomyOffClearsIt()
    {
        final WorldState state = new WorldState();
        final Settlement rich = new Settlement();
        rich.id = "r";
        rich.name = "r";
        rich.population = 10;
        rich.lastOutput.put(Resource.FOOD.id(), 40.0);
        rich.setStock(Resource.FOOD, 200);
        final Settlement poor = new Settlement();
        poor.id = "p";
        poor.name = "p";
        poor.population = 10;
        poor.lastOutput.put(Resource.FOOD.id(), 4.0);
        state.settlements.put(rich.id, rich);
        state.settlements.put(poor.id, poor);
        MarketDay.dawn(state, content, 1);
        assertTrue(rich.purchasing > 1, "makes more than it eats: " + rich.purchasing);
        assertTrue(rich.economyMorale > 0 && rich.economyMorale <= rules.moraleWeight, "" + rich.economyMorale);
        assertTrue(poor.purchasing < 1, "priced out: " + poor.purchasing);
        assertTrue(poor.economyMorale < 0 && poor.economyMorale >= -rules.moraleWeight, "" + poor.economyMorale);
        assertEquals(Math.round(Purchasing.moraleTerm(Purchasing.h(Purchasing.town(poor, Valuation.current()), rules), rules) * 100) / 100.0,
            poor.economyMorale, 1e-9);

        EconomySettings.set(new EconomySettings(false, 2000, 10, 60, 5, 5, true));
        MarketDay.dawn(state, content, 2);
        assertEquals(0, rich.purchasing, 1e-12);
        assertEquals(0, poor.economyMorale, 1e-12);
    }
}
