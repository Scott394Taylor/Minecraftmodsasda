package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.economy.tax.Storehouse;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Emerald Economy Phase 4b part 5: taxes in kind and labour, the storehouse, the ration issue and adequacy
 * (docs/economy/design.md 11.1, 12.1, 12.2, as built 20.15).
 */
class StorehouseTest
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
        Storehouse.active = true;
        EconomySettings.reset();
        Valuation.setCurrent(Valuation.BUILT_IN);
        PriceFormula.setCurrent(null);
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

    private static Settlement town(final WorldState state, final Nation n, final String id, final int pop, final double output, final double food)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.population = pop;
        s.state = SettlementState.ABSTRACT;
        s.lastOutput.put(Resource.FOOD.id(), output);
        s.setStock(Resource.FOOD, food);
        s.purse = 100;
        s.purseDay = 1;
        state.settlements.put(id, s);
        n.settlements.add(id);
        return s;
    }

    @Test
    void kindTaxWorkedExample()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "m", "monarchy");
        final Settlement s = town(state, n, "t", 20, 20, 0);
        s.tier = SettlementTier.VILLAGE;
        final double c = ExchangeModes.coinShare(state, content, s, 1);
        assertEquals(0.6, c, 1e-9, "a Monarchy village trades 60 % in coin");
        final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, n));
        final double kind = Storehouse.kindShare(rules, ExchangeModes.of(content, n), 1, c);
        assertEquals(0.04, kind, 1e-9, "design 11.1: 0.10 x 1 x (1 - 0.6)");
        assertEquals(0.8, kind * 20, 1e-9, "0.8 food of 20");
        assertEquals(0, Storehouse.labourShare(rules, ExchangeModes.of(content, n), 1), 1e-9, "the Monarchy levies no labour");
        assertEquals(0, Storehouse.kindShare(rules, ExchangeModes.of(content, "polis"), 1, 1), 1e-9, "the Polis taxes in coin only");
        assertEquals(0, Storehouse.kindShare(rules, ExchangeModes.of(content, "mining_free_town"), 1, 1), 1e-9,
            "Mining Free Town: kind is listed but its coin share is 1");
    }

    @Test
    void adequacyWorkedExample()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "x", "sapa_empire");
        final Settlement s = town(state, n, "t", 20, 0, 16.4);
        s.setStock(Resource.GOODS, 8);
        s.setStock(Resource.LUXURY, 0.328);
        final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, n));
        // (3 x 0.82 + 1 x 1 + 0.5 x 0.328) / 4.5 = 3.624 / 4.5
        final double a = Storehouse.adequacy(rules, s);
        assertEquals(3.624 / 4.5, a, 1e-9);
        assertEquals((3.624 / 4.5 - 0.8) / 0.2, Storehouse.h(a, 0.8), 1e-9, "just above the floor A0 = 0.8");
        assertEquals(-1, Storehouse.h(0, 0.8), 1e-9, "an empty town is at -1");
        assertEquals(1, Storehouse.h(1, 0.8), 1e-9);
        final Settlement empty = town(state, n, "e", 0, 0, 0);
        assertEquals(1, Storehouse.adequacy(rules, empty), 1e-9, "nobody to feed");
    }

    @Test
    void shortfallsAreSharedByNeed()
    {
        assertArrayEquals(new double[]{4, 6}, Storehouse.share(10, new double[]{6, 9}), 1e-9, "10 of 15: two thirds each");
        assertArrayEquals(new double[]{6, 9}, Storehouse.share(100, new double[]{6, 9}), 1e-9, "enough for all");
        assertArrayEquals(new double[]{0, 0}, Storehouse.share(0, new double[]{6, 9}), 1e-9);
        assertArrayEquals(new double[]{0, 5}, Storehouse.share(10, new double[]{-3, 5}), 1e-9, "no negative shortfall");
    }

    @Test
    void sapaLabourFillsTheStorehouseAndIsIssuedToTheShort()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "s", "sapa_empire");
        final Settlement cap = town(state, n, "cap", 10, 0, 0);
        n.capital = cap.id;
        final Settlement t = town(state, n, "t", 20, 50, 50);
        final Settlement u = town(state, n, "u", 10, 0, 2);
        final Settlement o = town(state, n, "o", 0, 30, 30);
        o.kind = Outposts.KIND;
        final double drift = MoneySupply.drift(state);
        final List<Storehouse.Day> days = Storehouse.dawn(state, content, 1);
        assertEquals(1, days.size());
        final Storehouse.Day d = days.get(0);
        assertEquals(10, d.collected().get(Resource.FOOD.id()), 1e-9, "labour share 0.20 x 50 food");
        assertEquals(40, t.stock(Resource.FOOD), 1e-9);
        assertEquals(8, d.issued().get(Resource.FOOD.id()), 1e-9, "u needs 10 and holds 2");
        assertEquals(10, u.stock(Resource.FOOD), 1e-9);
        assertEquals(2, cap.stock(Resource.FOOD), 1e-9, "10 in, 8 out");
        assertEquals(30, o.stock(Resource.FOOD), 1e-9, "an outpost is fed by its parent's supply, never levied");
        assertFalse(d.issued().containsKey(Resource.GOODS.id()), "an empty storehouse issues nothing");
        // t and u: food covered, no goods or luxury: 3 / 4.5; the capital: 2 of 10 food: 0.6 / 4.5
        assertEquals(3 / 4.5, Storehouse.adequacy(PriceFormula.rules(content, ExchangeModes.of(content, n)), t), 1e-9);
        assertEquals(Math.round((3 / 4.5 * 2 + 1 + 0.6 / 4.5) / 4 * 1000) / 1000.0, d.adequacy(), 1e-9, "t, u, the empty outpost (1) and the capital");
        assertEquals(-6.67, t.economyMorale, 1e-9, "10 x (0.667 - 0.8) / 0.2");
        assertEquals(drift, MoneySupply.drift(state), 1e-9, "the storehouse moves goods, never money");
        assertEquals(t.purse, 100, 1e-9);
    }

    @Test
    void theStorehouseIsBoundedByTheCapitalsStorage()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "p", "pharaonic_throne");
        final Settlement cap = town(state, n, "cap", 0, 0, 45);
        n.capital = cap.id;
        final Settlement t = town(state, n, "t", 0, 100, 100);
        final Storehouse.Day d = Storehouse.dawn(state, content, 1).get(0);
        assertEquals(50, com.aexm.colonynations.sim.Economy.storageCap(cap), 1e-9);
        assertEquals(5, d.collected().get(Resource.FOOD.id()), 1e-9, "room for 5 more in a storage of 50");
        assertEquals(95, t.stock(Resource.FOOD), 1e-9);
        assertEquals(50, cap.stock(Resource.FOOD), 1e-9);
    }

    @Test
    void coinFactionsAndTheSwitchTakeNothing()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "c", "polis");
        final Settlement cap = town(state, n, "cap", 10, 0, 0);
        n.capital = cap.id;
        final Settlement t = town(state, n, "t", 20, 50, 50);
        t.economyMorale = 3;
        final Storehouse.Day d = Storehouse.dawn(state, content, 1).get(0);
        assertTrue(d.collected().isEmpty(), "the Polis taxes in coin");
        assertTrue(Double.isNaN(d.adequacy()), "and keeps no storehouse");
        assertEquals(3, t.economyMorale, 1e-9, "purchasing power stays its morale term");

        final Nation s = faction(state, "s", "sapa_empire");
        final Settlement sc = town(state, s, "scap", 10, 0, 0);
        s.capital = sc.id;
        final Settlement st = town(state, s, "st", 20, 50, 50);
        Storehouse.active = false;
        assertTrue(Storehouse.dawn(state, content, 1).isEmpty(), "economy.storehouse off");
        assertEquals(50, st.stock(Resource.FOOD), 1e-9);
    }
}
