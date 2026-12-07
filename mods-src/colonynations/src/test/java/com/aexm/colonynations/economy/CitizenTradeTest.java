package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.citizen.CitizenTrade;
import com.aexm.colonynations.economy.citizen.CitizenTrade.Need;
import com.aexm.colonynations.economy.citizen.CitizenTrade.Offer;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 3b: citizen purses, payroll, batches and sharing (docs/economy/design.md 10.2 to 10.4). */
class CitizenTradeTest
{
    private Content content;
    private PriceRulesDef rules;
    private Valuation table;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        table = Valuation.of(content);
        Valuation.setCurrent(table);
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

    private static WorldState world(final Settlement s)
    {
        final WorldState state = new WorldState();
        state.settlements.put(s.id, s);
        return state;
    }

    private static Settlement colony()
    {
        final Settlement s = new Settlement();
        s.id = "c";
        s.name = "c";
        s.population = 4;
        s.playerOwned = true;
        return s;
    }

    @Test
    void basketIsOneItemOfEachNeedPerInterval()
    {
        final Settlement s = colony();
        final double c = table.referencePrice(Resource.FOOD) + table.referencePrice(Resource.GOODS) / 10 * 2
            + table.referencePrice(Resource.LUXURY) / 5;
        assertEquals(c, CitizenTrade.basket(s, table), 1e-12);
        s.priceFactor.put("luxury", 2.0);
        assertEquals(c + table.referencePrice(Resource.LUXURY) / 5, CitizenTrade.basket(s, table), 1e-12, "dear luxury, dearer basket");
    }

    @Test
    void paydayBatchAndSharingMoveMoneyOnlyThroughTheLedger()
    {
        final Settlement s = colony();
        final WorldState state = world(s);
        EconomyDay.dawn(state, 1);
        final double before = MoneySupply.total(state);
        // The player deposits 10 emeralds into the payroll: money comes from the world.
        assertEquals(MoneyLedger.Result.OK, MoneyLedger.credit(state, Account.payroll(s.id), 10, Category.WAGES, 1, "player_in"));
        assertEquals(before + 10, MoneySupply.total(state), 1e-9);
        assertEquals(0, MoneySupply.drift(state), 1e-9);

        final double c = CitizenTrade.basket(s, table);
        final double paid = CitizenTrade.payday(state, s, List.of("a", "b", "x"), 1.0, table, 1);
        assertEquals(Math.round(c * 100) / 100.0 * 3, paid, 1e-9);
        assertEquals(paid, state.economy.households.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);

        // Day 2: yesterday's wage was one basket, so PP is about 1; each shopper buys the cheapest of each due need.
        CitizenTrade.payday(state, s, List.of("a", "b", "x"), 1.0, table, 2);
        assertEquals(1.0, CitizenTrade.state(state, s.id, "a").pp, 0.05);
        final List<Offer> offers = new ArrayList<>(List.of(
            new Offer("minecraft:leather_tunic", Need.CLOTHING, 0.05, 5),
            new Offer("minecraft:leather_boots", Need.CLOTHING, 0.03, 1),
            new Offer("minecraft:iron_shovel", Need.TOOLS, 50, 5),
            new Offer("minecraft:bread", Need.FOOD, 0.01, 10)));
        final List<CitizenTrade.Purchase> bought = CitizenTrade.batch(state, s, List.of("a", "b"), offers, Account.payroll(s.id), table, 2);
        assertEquals("minecraft:leather_boots", bought.stream().filter(p -> p.citizen().equals("a") && p.need() == Need.CLOTHING).findFirst()
            .orElseThrow().item(), "the cheapest");
        assertEquals("minecraft:leather_tunic", bought.stream().filter(p -> p.citizen().equals("b") && p.need() == Need.CLOTHING).findFirst()
            .orElseThrow().item(), "the boots were gone");
        assertTrue(bought.stream().noneMatch(p -> p.need() == Need.TOOLS), "nobody can pay 50");
        assertEquals(0, offers.get(1).count);
        assertTrue(CitizenTrade.batch(state, s, List.of("a"), offers, Account.payroll(s.id), table, 3).stream().noneMatch(p -> p.need() == Need.CLOTHING),
            "clothing lasts 10 days");

        // Sharing: a poor citizen with no wage, linked to a rich one.
        state.economy.citizens.get("c|a").pp = 1.8;
        CitizenTrade.state(state, s.id, "p").pp = 0.4;
        MoneyLedger.credit(state, Account.household(s.id, "a"), 2, Category.WAGES, 3, null);
        final List<CitizenTrade.Gift> gifts = CitizenTrade.share(state, s, List.of(new CitizenTrade.Link("a", "p", 1.5)), rules, table, 3);
        assertEquals(1, gifts.size());
        assertEquals(Math.round(0.5 * 1.5 * Math.min(0.6 * c, 0.6 * c) * 100) / 100.0, gifts.get(0).amount(), 1e-9);
        assertEquals(gifts.get(0).amount(), CitizenTrade.state(state, s.id, "p").income, 1e-9, "a gift is the receiver's income");

        // x leaves the colony: its purse goes back to the payroll. Then the settlement is gone: all of it leaves.
        CitizenTrade.forget(state, s, Set.of("a", "b", "p"), 3);
        assertFalse(state.economy.households.containsKey("c|x"));
        assertFalse(state.economy.citizens.containsKey("c|x"));
        assertEquals(0, MoneySupply.drift(state), 1e-9);
        state.settlements.clear();
        CitizenTrade.dropGone(state, 4);
        assertTrue(state.economy.households.isEmpty() && state.economy.payroll.isEmpty() && state.economy.citizens.isEmpty());
        assertEquals(0, MoneySupply.drift(state), 1e-9, "every emerald accounted for");
    }

    @Test
    void foodVarietyOnlyForThoseWhoCanAffordIt()
    {
        final Settlement s = colony();
        final WorldState state = world(s);
        MoneyLedger.credit(state, Account.household(s.id, "poor"), 5, Category.WAGES, 1, null);
        CitizenTrade.state(state, s.id, "poor").pp = 0.5;
        final List<Offer> food = new ArrayList<>(List.of(new Offer("minecraft:bread", Need.FOOD, 0.05, 3)));
        assertTrue(CitizenTrade.batch(state, s, List.of("poor"), food, Account.town(s.id), table, 1).isEmpty());
        CitizenTrade.state(state, s.id, "poor").pp = 1.2;
        final double p0 = MoneyLedger.balance(state, Account.town(s.id), 1);
        assertEquals(1, CitizenTrade.batch(state, s, List.of("poor"), food, Account.town(s.id), table, 1).size());
        assertEquals(p0 + 0.05, s.purse, 1e-9, "an AI town's stall pays its purse");
    }

    @Test
    void happinessIsNeutralUntilADayPassedAndSavesRoundTrip()
    {
        final Settlement s = colony();
        final WorldState state = world(s);
        assertEquals(1, CitizenTrade.happiness(CitizenTrade.state(state, s.id, "n"), rules), 1e-12);
        CitizenTrade.state(state, s.id, "n").pp = 0.769;
        assertEquals(0.80, CitizenTrade.happiness(CitizenTrade.state(state, s.id, "n"), rules), 5e-3, "design 10.3");
        MoneyLedger.credit(state, Account.payroll(s.id), 3, Category.WAGES, 1, null);
        MoneyLedger.credit(state, Account.household(s.id, "n"), 1, Category.WAGES, 1, null);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(state.economy.households, back.economy.households);
        assertEquals(state.economy.payroll, back.economy.payroll);
        assertEquals(0.769, back.economy.citizens.get("c|n").pp, 1e-9);
        assertEquals(Account.household("c", "n"), Account.parse(Account.household("c", "n").key()));
        assertEquals(Account.payroll("c"), Account.parse(Account.payroll("c").key()));
        assertEquals("c", Account.household("c", "n").settlementId());
    }

    @Test
    void aLevelLMarketRunsLBatchesOfEightAMinuteAtItsOwnPhase()
    {
        for (final String id : List.of("s9", "aExampleTown", "x"))
        {
            for (int level = 1; level <= com.aexm.colonynations.economy.market.MarketHut.MAX_LEVEL; level++)
            {
                int runs = 0;
                for (long t = 0; t < 10 * CitizenTrade.BATCH_TICKS; t++)
                {
                    if (CitizenTrade.due(id, level, t))
                    {
                        runs++;
                        assertTrue(CitizenTrade.slot(id, t), "due only on a slot tick");
                        assertEquals(CitizenTrade.phase(id), Math.floorMod(t, CitizenTrade.SLOT_TICKS));
                    }
                }
                assertEquals(10 * level, runs, id + " level " + level);
                assertEquals(com.aexm.colonynations.economy.market.MarketHut.served(level), level * CitizenTrade.PER_BATCH,
                    "8 L citizens a minute, 8 a batch");
            }
        }
        assertEquals(0, java.util.stream.LongStream.range(0, CitizenTrade.BATCH_TICKS).filter(t -> CitizenTrade.due("s9", 0, t)).count(),
            "an unbuilt Market never trades");
    }
}
