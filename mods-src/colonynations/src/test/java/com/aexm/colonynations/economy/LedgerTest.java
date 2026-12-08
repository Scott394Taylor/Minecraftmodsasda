package com.aexm.colonynations.economy;

import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Bankruptcy;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.GovStats;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 1a: the ledger, conservation, bankruptcy and the ledger income (docs/economy/design.md 2.2-2.8). */
class LedgerTest
{
    private static final double EPS = 1e-6;

    @AfterEach
    void reset()
    {
        EconomySettings.reset();
    }

    private static Nation faction(final WorldState state, final String id, final double money)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.gov = new GovState();
        n.treasury.put(Treasury.CURRENCY, money);
        state.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int people, final boolean capital)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.population = people;
        state.settlements.put(id, s);
        n.settlements.add(id);
        if (capital)
        {
            n.capital = id;
        }
        return s;
    }

    private static double money(final Nation n)
    {
        return n.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
    }

    @Test
    void theWorkedTransferExampleConservesMoney()
    {
        final WorldState state = new WorldState();
        final Nation a = faction(state, "a", 50);
        final Nation b = faction(state, "b", 10);
        EconomyDay.dawn(state, 1);
        assertEquals(60, MoneySupply.total(state), EPS);
        assertEquals(MoneyLedger.Result.OK, MoneyLedger.transfer(state, Account.faction("a"), Account.faction("b"), 24, Category.GIFT, 1, null));
        assertEquals(MoneyLedger.Result.OK, MoneyLedger.debit(state, Account.faction("a"), 2, Category.UPKEEP, 1, null));
        assertEquals(MoneyLedger.Result.OK, MoneyLedger.credit(state, Account.faction("a"), 0.6, Category.MINED, 1, null));
        assertEquals(24.6, money(a), EPS);
        assertEquals(34, money(b), EPS);
        assertEquals(58.6, MoneySupply.total(state), EPS);
        assertEquals(0, MoneySupply.drift(state), EPS, "total = baseline + created - destroyed");
        assertEquals(MoneyLedger.Result.INSUFFICIENT, MoneyLedger.transfer(state, Account.faction("a"), Account.faction("b"), 30, Category.GIFT, 1, null));
        assertEquals(24.6, money(a), EPS, "a refused transfer moves nothing");
        assertEquals(MoneyLedger.Result.INVALID, MoneyLedger.transfer(state, Account.faction("a"), Account.faction("b"), -1, Category.GIFT, 1, null));
        assertEquals(MoneyLedger.Result.INVALID, MoneyLedger.transfer(state, Account.faction("a"), Account.faction("nobody"), 1, Category.GIFT, 1, null));
        assertEquals(3, state.economy.log.size(), "every move is logged, refused ones are not");
        assertEquals(24, state.economy.book("a").total(false, 1, 30).get("gift"), EPS);
        assertEquals(24, state.economy.book("b").total(true, 1, 30).get("gift"), EPS);
    }

    @Test
    void purseRefillsAreBookedAndTradesKeepTheIdentity()
    {
        final WorldState state = new WorldState();
        final Nation a = faction(state, "a", 5);
        final Settlement cap = town(state, a, "a0", 8, true);
        final Settlement other = town(state, a, "a1", 4, false);
        final Nation b = faction(state, "b", 0);
        town(state, b, "b0", 6, true);
        for (long day = 1; day <= 40; day++)
        {
            EconomyDay.dawn(state, day);
            if (day % 3 == 0)
            {
                Treasury.pay(state, a, Account.faction("b"), 7, day, Category.TRIBUTE);
            }
            if (day % 5 == 0)
            {
                MoneyLedger.credit(state, Account.town(other.id), 3, Category.TRADE, day, null);
                MoneyLedger.transferUpTo(state, Account.town(cap.id), Account.WORLD, 4, Category.TRADE, day, null);
            }
            Market.purse(cap, day + 1); // a read on its own refills before the next dawn: it must stay explained
            assertEquals(0, MoneySupply.drift(state), 0.01, "day " + day);
        }
        assertTrue(EconomyRecord.sum(state.economy.created) > 0);
        assertTrue(state.economy.created.containsKey("town_income"));
    }

    @Test
    void theWorkedBankruptcyExample()
    {
        final WorldState state = new WorldState();
        final Nation c = faction(state, "c", 3.0);
        EconomyDay.dawn(state, 10);
        final double paid = Treasury.upkeep(state, c, 4.4, 10, Category.UPKEEP);
        assertEquals(3.0, paid, EPS);
        assertEquals(1.4, Bankruptcy.arrears(state, "c"), EPS);
        assertTrue(c.gov.bankrupt);
        assertEquals(1, state.economy.notices.size());
        assertEquals(1.4, state.economy.notices.get(0).shortfall(), EPS);
        // next day it mines 0.6: the arrears are paid first
        MoneyLedger.credit(state, Account.faction("c"), 0.6, Category.MINED, 11, null);
        EconomyDay.dawn(state, 11);
        assertEquals(0.8, Bankruptcy.arrears(state, "c"), EPS);
        assertEquals(0, money(c), EPS);
        assertEquals(0, MoneySupply.drift(state), EPS);
    }

    @Test
    void bankruptcyLowersTheStabilityTargetAndClearsWhenSolvent()
    {
        final WorldState state = new WorldState();
        final Nation c = faction(state, "c", 1.0);
        EconomyDay.dawn(state, 1);
        Treasury.upkeep(state, c, 2.0, 1, Category.UPKEEP);
        assertTrue(c.gov.bankrupt);
        MoneyLedger.credit(state, Account.faction("c"), 5, Category.ADMIN, 1, null);
        EconomyDay.dawn(state, 2);
        assertEquals(0, Bankruptcy.arrears(state, "c"), EPS, "arrears paid from the new money");
        assertFalse(c.gov.bankrupt, "solvent again");
        assertEquals(4, money(c), EPS);
        // a second bankruptcy within 10 days posts no new event
        Treasury.upkeep(state, c, 10, 3, Category.UPKEEP);
        assertTrue(c.gov.bankrupt);
        assertEquals(1, state.economy.notices.size(), "no second event within solventDays");
        // off: no effects
        EconomySettings.set(new EconomySettings(false, 2000, 10, 60, 5, 5, true));
        EconomyDay.dawn(state, 4);
        assertFalse(c.gov.bankrupt);
    }

    @Test
    void oldArrearsAreWrittenOffAtALegitimacyCost()
    {
        final WorldState state = new WorldState();
        final Nation c = faction(state, "c", 0);
        c.gov.legitimacy = 50;
        EconomyDay.dawn(state, 1);
        Treasury.upkeep(state, c, 3, 1, Category.UPKEEP);
        for (long d = 2; d < 61; d++)
        {
            EconomyDay.dawn(state, d);
        }
        assertEquals(3, Bankruptcy.arrears(state, "c"), EPS);
        final EconomyDay.Result r = EconomyDay.dawn(state, 61);
        assertEquals(java.util.List.of("c"), r.writtenOff());
        assertEquals(0, Bankruptcy.arrears(state, "c"), EPS);
        assertEquals(45, GovStats.get(c.gov, "legitimacy"), EPS);
        assertEquals(3, state.economy.writtenOff, EPS);
    }

    @Test
    void ledgerIncomeFollowsTheWorkedExample()
    {
        final WorldState state = new WorldState();
        final Nation f = faction(state, "f", 100);
        final Nation g = faction(state, "g", 100);
        EconomyDay.dawn(state, 0);
        for (long d = 1; d <= 30; d++)
        {
            EconomyDay.dawn(state, d);
            MoneyLedger.credit(state, Account.faction("f"), 0.6, Category.MINED, d, null);
            MoneyLedger.credit(state, Account.faction("f"), 2, Category.TAX, d, null);
            MoneyLedger.debit(state, Account.faction("f"), 1, Category.UPKEEP, d, null); // spending is not lower income
        }
        MoneyLedger.transfer(state, Account.faction("g"), Account.faction("f"), 20, Category.TRIBUTE, 30, null);
        MoneyLedger.transfer(state, Account.faction("f"), Account.faction("g"), 12, Category.RANSOM, 30, null);
        // (18 + 60 + 20 - 12) / 30 = 2.87
        assertEquals(2.87, EconomyDay.income(state, f, 30), EPS);
        assertTrue(Double.isNaN(EconomyDay.income(state, f, 0)), "no full day of books yet");
    }

    @Test
    void theRecordSurvivesASaveAndAnOldSaveGetsOne()
    {
        final WorldState state = new WorldState();
        final Nation c = faction(state, "c", 1);
        EconomyDay.dawn(state, 1);
        Treasury.upkeep(state, c, 2, 1, Category.UPKEEP);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        assertEquals(1, back.economy.arrears.get("c"), EPS);
        assertEquals(state.economy.baseline, back.economy.baseline, EPS);
        assertEquals(state.economy.log.size(), back.economy.log.size());
        assertTrue(back.nation("c").gov.bankrupt);
        final String old = WorldStateJson.write(new WorldState()).replaceAll(",?\"economy\":\\{[^{}]*(\\{[^{}]*\\}[^{}]*)*\\}", "");
        final WorldState fromOld = WorldStateJson.read(old, w -> { });
        assertEquals(-1, fromOld.economy.baseline, EPS);
        assertNull(fromOld.economy.arrears.get("c"));
    }

    /** Phase 4b part 2 (design 4.1): attrition takes 0.2% of AI town purses and citizen purses, booked as destroyed. */
    @Test
    void attritionTakesItsShareOfPursesAndIsBookedAsDestroyed()
    {
        final WorldState state = new WorldState();
        final com.aexm.colonynations.nation.Nation n = new com.aexm.colonynations.nation.Nation();
        n.id = "ai";
        n.kind = com.aexm.colonynations.nation.NationKind.AI;
        state.nations.put(n.id, n);
        final com.aexm.colonynations.settlement.Settlement rich = new com.aexm.colonynations.settlement.Settlement();
        rich.id = "rich";
        rich.nation = n.id;
        rich.purse = 100;
        rich.purseDay = 5;
        state.settlements.put(rich.id, rich);
        final com.aexm.colonynations.settlement.Settlement small = new com.aexm.colonynations.settlement.Settlement();
        small.id = "small";
        small.nation = n.id;
        small.purse = 2;
        small.purseDay = 5;
        state.settlements.put(small.id, small);
        final com.aexm.colonynations.economy.EconomyRecord rec = MoneyLedger.record(state);
        rec.households.put("rich|7", 50.0);
        final double drift = com.aexm.colonynations.economy.treasury.MoneySupply.drift(state);

        assertEquals(0.3, MoneyLedger.attrition(state, EconomySettings.ATTRITION, 5), 1e-9, "0.2 + 0.1; 2 x 0.002 rounds to nothing");
        assertEquals(99.8, rich.purse, 1e-9);
        assertEquals(2, small.purse, 1e-9);
        assertEquals(49.9, rec.households.get("rich|7"), 1e-9);
        assertEquals(0.3, rec.destroyed.get(Category.ATTRITION.id()), 1e-9);
        assertEquals(drift, com.aexm.colonynations.economy.treasury.MoneySupply.drift(state), 1e-9, "attrition is booked");
        assertEquals(0, MoneyLedger.attrition(state, 0, 6), 1e-9, "rate 0: nothing");
    }
}
