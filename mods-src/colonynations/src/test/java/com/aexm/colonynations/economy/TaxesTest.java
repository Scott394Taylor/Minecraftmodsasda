package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.economy.tax.Taxes;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Institutions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Emerald Economy Phase 4a: coin taxes, coin wages and the Mint (docs/economy/design.md 11.1, 11.2, 6); part 2 adds
 * player colonies' taxes on wages and the capital's Treasury and Treasury and Mint (design 20.9).
 */
class TaxesTest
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
        Taxes.playerTaxes = true;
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

    private static Settlement town(final WorldState state, final Nation n, final String id, final int pop, final double food)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.population = pop;
        s.state = SettlementState.ABSTRACT;
        s.lastOutput.put(Resource.FOOD.id(), food);
        s.purse = 100;
        s.purseDay = 1;
        state.settlements.put(id, s);
        n.settlements.add(id);
        return s;
    }

    @Test
    void polisWorkedExampleAndConservation()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "p", "polis");
        final Settlement cap = town(state, n, "cap", 10, 0);
        n.capital = cap.id;
        final Settlement s = town(state, n, "t", 20, 50);
        assertEquals(40, Taxes.outputValue(s, Valuation.current()), 1e-9, "50 food x 0.8");
        assertEquals(1, ExchangeModes.coinShare(state, content, s, 1), 1e-9, "Polis is a coin market");
        n.gov.policies.add(Taxes.HEAVY);
        assertEquals(1.5, Taxes.policy(n), 1e-9);
        final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, n));
        assertEquals(6.0, Taxes.coinTax(rules, Taxes.policy(n), 1, 40), 1e-9, "design 11.1: 0.10 x 1.5 x 1 x 40");
        assertEquals(1.0, Taxes.wages(rules, 20, 1), 1e-9, "0.05 x 20");

        MoneyLedger.credit(state, Account.faction(n.id), 5, Category.ADMIN, 1, null);
        final double drift = MoneySupply.drift(state);
        final List<Taxes.Day> days = Taxes.dawn(state, content, 1);
        assertEquals(1, days.size());
        final Taxes.Day d = days.get(0);
        assertEquals(6.0, d.taxed(), 1e-9, "the capital is not taxed");
        assertEquals(1.0, d.wagesDue(), 1e-9, "the capital is not paid");
        assertEquals(1.0, d.wagesPaid(), 1e-9);
        assertEquals(0, d.minted(), 1e-9, "no ore");
        assertEquals(10.0, n.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0), 1e-9, "5 + 6 - 1");
        assertEquals(95.0, s.purse, 1e-9, "100 - 6 + 1");
        assertEquals(drift, MoneySupply.drift(state), 1e-9, "taxes and wages only move money");
    }

    @Test
    void unpaidMineWagesCostStabilityAndArrears()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "m", "mining_free_town");
        final Settlement cap = town(state, n, "cap", 10, 0);
        n.capital = cap.id;
        final Settlement s = town(state, n, "t", 24, 0);
        s.purse = 0;
        assertTrue(Institutions.has(content, n, Taxes.MINE_WAGES), "mine_wages is a mechanic since 4a");
        final double before = n.gov.stability;
        final Taxes.Day d = Taxes.dawn(state, content, 1).get(0);
        assertEquals(1.2, d.wagesDue(), 1e-9, "design 11.2: 0.05 x 24 x 1");
        assertEquals(0, d.wagesPaid(), 1e-9, "an empty treasury pays nothing");
        assertEquals(before - 2, n.gov.stability, 1e-9, "Mining Free Town S5: wages must be paid on time");
        assertEquals(1.2, state.economy.arrears.getOrDefault(n.id, 0.0), 1e-9, "unpaid wages are arrears");
    }

    @Test
    void mintWorkedExample()
    {
        final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, "mining_free_town"));
        assertEquals(4.0, Taxes.mint(rules, 30, 1, true), 1e-9, "design 6: O = 23, 5.75 capped at 2 x 2");
        assertEquals(2.0, Taxes.mint(rules, 30, 1, false), 1e-9);
        assertEquals(0.5, Taxes.mint(rules, 9, 1, false), 1e-9, "O = 2, 0.25 x 2");

        final WorldState state = new WorldState();
        final Nation n = faction(state, "m", "mining_free_town");
        final Settlement cap = town(state, n, "cap", 10, 0);
        n.capital = cap.id;
        cap.setStock(Resource.ORE, 30);
        cap.lastNeed.put(Resource.ORE.id(), 1.0);
        final double drift = MoneySupply.drift(state);
        final Taxes.Day d = Taxes.dawn(state, content, 1).get(0);
        assertEquals(4.0, d.minted(), 1e-9);
        assertEquals(14.0, cap.stock(Resource.ORE), 1e-9, "16 ore units struck");
        assertEquals(4.0, n.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0), 1e-9);
        assertEquals(drift, MoneySupply.drift(state), 1e-9, "minted money is booked as created");

        final Nation sapa = faction(state, "s", "sapa_empire");
        final Settlement sc = town(state, sapa, "scap", 10, 0);
        sapa.capital = sc.id;
        sc.setStock(Resource.ORE, 30);
        assertEquals(0, Taxes.dawn(state, content, 2).stream().filter(x -> x.faction().equals("s")).findFirst().orElseThrow().minted(), 1e-9,
            "the Sapa Empire has no coinage (section 19)");
    }

    @Test
    void mintCapTakesTheTreasuryAndMintBeforeTheInstitution()
    {
        final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, "mining_free_town"));
        assertEquals(2.0, Taxes.mintCap(rules, false, 0), 1e-9);
        assertEquals(5.6, Taxes.mintCap(rules, true, 0.8), 1e-9, "(2 + 0.4 x 2) x 2");
        assertEquals(5.6, Taxes.mint(rules, 100, 0, true, 0.8), 1e-9, "plenty of ore: the cap");

        final WorldState state = new WorldState();
        final Nation n = faction(state, "m", "mining_free_town");
        final Settlement cap = town(state, n, "cap", 10, 0);
        n.capital = cap.id;
        cap.setStock(Resource.ORE, 100);
        n.gov.capital.put(Taxes.CAPITAL_MINT_CAP, 0.8);
        assertEquals(5.6, Taxes.dawn(state, content, 1).get(0).minted(), 1e-9, "the AI capital's Treasury and Mint raises its cap");
    }

    /** A player faction with one colony whose citizen "w" earned {@code wage} yesterday (day 1). */
    private static Settlement playerColony(final WorldState state, final Nation p, final double wage, final double purse)
    {
        final Settlement s = new Settlement();
        s.id = "pc";
        s.name = "pc";
        s.nation = p.id;
        s.playerOwned = true;
        s.state = SettlementState.REAL;
        state.settlements.put(s.id, s);
        p.settlements.add(s.id);
        p.capital = s.id;
        MoneyLedger.credit(state, Account.household(s.id, "w"), purse, Category.WAGES, 1, null);
        final com.aexm.colonynations.economy.citizen.CitizenTrade.State st =
            com.aexm.colonynations.economy.citizen.CitizenTrade.state(state, s.id, "w");
        st.incomeDay = 1;
        st.income = wage + 0.5;
        st.wage = wage;
        return s;
    }

    @Test
    void playerColoniesPayTaxOnYesterdaysWages()
    {
        final WorldState state = new WorldState();
        final Nation p = faction(state, "pl", "polis");
        p.kind = NationKind.PLAYER;
        final Settlement s = playerColony(state, p, 2.0, 5.0);
        p.gov.policies.add(Taxes.HEAVY);
        p.gov.capital.put(Taxes.CAPITAL_TAX, 0.04);
        final PriceRulesDef rules = PriceFormula.rules(content, ExchangeModes.of(content, p));
        final double c = ExchangeModes.coinShare(state, content, s, 2);
        assertEquals(1, c, 1e-9, "Polis is a coin market");
        assertEquals(0.156, Taxes.playerRate(rules, 1.5, 0.04, c), 1e-9, "0.10 x 1.5 x 1.04 x 1");

        final double drift = MoneySupply.drift(state);
        final List<Taxes.Day> days = Taxes.dawn(state, content, 2);
        final Taxes.Day d = days.stream().filter(x -> x.faction().equals(p.id)).findFirst().orElseThrow();
        assertEquals(0.31, d.taxed(), 1e-9, "0.156 x 2.0 wages, gifts untaxed");
        assertEquals(4.69, MoneyLedger.balance(state, Account.household(s.id, "w"), 2), 1e-9, "from the citizen's purse");
        assertEquals(0.31, state.economy.payouts.getOrDefault(p.id, 0.0), 1e-9, "to the player's treasury, delivered as items");
        assertEquals(2.19, com.aexm.colonynations.economy.citizen.CitizenTrade.state(state, s.id, "w").income, 1e-9,
            "yesterday's income falls by the tax, so purchasing power does");
        assertEquals(drift, MoneySupply.drift(state), 1e-9, "a tax only moves money");

        assertTrue(Taxes.dawn(state, content, 3).stream().noneMatch(x -> x.faction().equals(p.id)), "wages from two days ago are not taxed");
    }

    @Test
    void noPlayerTaxesUnderWarNTaxesOrForAiColonies()
    {
        final WorldState state = new WorldState();
        final Nation p = faction(state, "pl", "polis");
        p.kind = NationKind.PLAYER;
        final Settlement s = playerColony(state, p, 2.0, 5.0);
        Taxes.playerTaxes = false;
        assertTrue(Taxes.dawn(state, content, 2).stream().noneMatch(x -> x.faction().equals(p.id)), "War 'N Taxes taxes player colonies (D-E7)");
        assertEquals(5.0, MoneyLedger.balance(state, Account.household(s.id, "w"), 2), 1e-9);

        Taxes.playerTaxes = true;
        s.playerOwned = false;
        p.kind = NationKind.AI;
        assertEquals(0, Taxes.playerColonies(state, content, 2).size(), "an AI town's citizens are taxed through its purse, not here");
    }

    /**
     * Phase 4b part 2 (design 11.1): the jizya and the metics' tax are tax lines each town's purse pays, not money from
     * nowhere; a purse pays what it holds. With the economy off the treasury gains the total as before 06.
     */
    @Test
    void theJizyaAndTheMeticsTaxAreTownLines()
    {
        final WorldState state = new WorldState();
        final Nation n = faction(state, "su", "sultanate");
        n.kind = NationKind.AI;
        final Settlement cap = town(state, n, "cap", 80, 0);
        n.capital = cap.id;
        cap.purse = 10;
        cap.purseDay = 100;
        final Settlement poor = town(state, n, "poor", 40, 0);
        poor.purse = 0.2;
        poor.purseDay = 100;
        n.gov.janissaries = 0; // no corps to pay today, so the capital purse moves only by the jizya
        MoneyLedger.record(state);
        final double drift = MoneySupply.drift(state);
        // Jizya 80 x 0.3 x 0.25 x 0.15 = 0.9 from the capital; 40 x ... = 0.45 asked of the poor town, which has 0.2.
        com.aexm.colonynations.government.Sultanate.day(state, content, n, 100);
        assertEquals(1.1, n.gov.jizyaToday, 1e-9, "0.9 + 0.2: a purse pays what it holds");
        assertEquals(9.1, cap.purse, 1e-9);
        assertEquals(0, poor.purse, 1e-9);
        assertEquals(drift, MoneySupply.drift(state), 1e-9, "the jizya only moves money");

        // The metics' tax (Polis): 0.002 a person from each simulated town's purse.
        final Nation p = faction(state, "po", "polis");
        final Settlement a = town(state, p, "pa", 50, 0);
        p.capital = a.id;
        a.purse = 5;
        a.purseDay = 100;
        assertEquals(0.1, Taxes.townLine(state, p, List.of(a), t -> t.population * 0.002, 100), 1e-9);
        assertEquals(4.9, a.purse, 1e-9);

        // Economy off: the treasury gains the line from nowhere, purses untouched (the pre-06 rule).
        EconomySettings.set(new EconomySettings(false, 2000, 10, 60, 5, 5, true));
        final double before = p.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0);
        assertEquals(0.1, Taxes.townLine(state, p, List.of(a), t -> t.population * 0.002, 101), 1e-9);
        assertEquals(4.9, a.purse, 1e-9);
        assertEquals(before + 0.1, p.treasury.getOrDefault(MoneyLedger.CURRENCY, 0.0), 1e-9);
    }
}
