package com.aexm.colonynations.economy;

import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.Due;
import com.aexm.colonynations.economy.treasury.Dues;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 1b: a player's faction keeps physical emeralds; what it owes and is owed (design 2.5). */
class PlayerTreasuryTest
{
    private static final double EPS = 1e-6;

    private static Nation faction(final WorldState state, final String id, final double money, final boolean ai)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = ai ? NationKind.AI : NationKind.PLAYER;
        n.gov = new GovState();
        n.treasury.put(Treasury.CURRENCY, money);
        state.nations.put(id, n);
        return n;
    }

    private static double money(final Nation n)
    {
        return n.treasury.getOrDefault(Treasury.CURRENCY, 0.0);
    }

    @Test
    void moneyPaidToAPlayerLeavesAsADelivery()
    {
        final WorldState state = new WorldState();
        final Nation ai = faction(state, "ai", 50, true);
        final Nation p = faction(state, "p", 0, false);
        EconomyDay.dawn(state, 1);
        assertEquals(12, Treasury.pay(state, ai, Account.faction("p"), 12, 1, Category.REPARATIONS), EPS);
        assertEquals(38, money(ai), EPS);
        assertEquals(0, money(p), EPS, "a player's faction holds no abstract emeralds");
        assertEquals(12, state.economy.payouts.get("p"), EPS);
        assertEquals(12, state.economy.book("p").total(true, 1, 30).get("reparations"), EPS, "the player's books show it as in");
        assertEquals(0, MoneySupply.drift(state), EPS, "it left the abstract world");
        MoneyLedger.credit(state, Account.faction("p"), 0.5, Category.ADMIN, 1, null);
        assertEquals(12, Dues.takePayout(state, "p"), "whole emeralds are delivered");
        assertEquals(0.5, state.economy.payouts.get("p"), EPS, "the fraction waits");
        assertEquals(0, Dues.takePayout(state, "p"));
    }

    @Test
    void aPlayerOwesWhatItPaysAndPaysByAction()
    {
        final WorldState state = new WorldState();
        final Nation ai = faction(state, "ai", 10, true);
        final Nation p = faction(state, "p", 0, false);
        EconomyDay.dawn(state, 1);
        assertEquals(0, Treasury.pay(state, p, Account.faction("ai"), 7.5, 1, Category.TRIBUTE), EPS, "nothing is paid without the player");
        assertEquals(0, Treasury.pay(state, p, Account.faction("ai"), 2.5, 2, Category.TRIBUTE), EPS);
        assertEquals(0, Treasury.upkeep(state, p, 0.3, 2, Category.UPKEEP), EPS);
        assertEquals(2, Dues.of(state, "p").size(), "one due per creditor and category");
        final Due tribute = Dues.of(state, "p").get(0);
        assertEquals(10, tribute.amount, EPS);
        assertEquals(1, tribute.since);
        assertEquals(10, Dues.payable(tribute));
        assertEquals(1, Dues.payable(Dues.of(state, "p").get(1)), "below one emerald still asks for one");
        assertEquals(0, state.economy.arrears.getOrDefault("p", 0.0), EPS, "a player's upkeep is no arrears");
        // the player hands over 4, then 6
        assertEquals(4, Dues.settle(state, tribute, 4, 3), EPS);
        assertEquals(14, money(ai), EPS);
        assertEquals(6, tribute.amount, EPS);
        Dues.settle(state, tribute, 6, 3);
        assertEquals(20, money(ai), EPS);
        assertNull(Dues.find(state, tribute.id), "a paid due closes");
        final Due upkeep = Dues.of(state, "p").get(0);
        Dues.settle(state, upkeep, 1, 3);
        assertTrue(Dues.of(state, "p").isEmpty(), "paying one emerald for 0.3 closes it");
        assertEquals(10.3, state.economy.book("p").total(false, 3, 30).values().stream().mapToDouble(Double::doubleValue).sum(), EPS);
        assertEquals(0, MoneySupply.drift(state), EPS);
    }

    @Test
    void wealthCountsThePlayersEmeralds()
    {
        final WorldState state = new WorldState();
        final Nation p = faction(state, "p", 0, false);
        assertEquals(0, Treasury.wealth(state, p, 1), EPS);
        MoneyLedger.record(state).counts.put("p", new EconomyRecord.PlayerCount(40, 1, 0));
        assertEquals(40, Treasury.wealth(state, p, 1), EPS);
        assertEquals(0, Treasury.funds(state, p, 1), EPS, "funds stays what can be paid now");
    }

    @Test
    void theOldHiddenTreasuryIsPaidOutOnce()
    {
        final WorldState state = new WorldState();
        final Nation p = faction(state, "p", 23.4, false);
        faction(state, "ai", 5, true);
        EconomyDay.dawn(state, 1);
        assertEquals(0, money(p), EPS);
        assertEquals(23.4, state.economy.payouts.get("p"), EPS);
        assertEquals(5, money(state.nation("ai")), EPS, "AI treasuries stay");
        EconomyDay.dawn(state, 2);
        assertEquals(23.4, state.economy.payouts.get("p"), EPS, "only once");
        assertEquals(0, MoneySupply.drift(state), EPS);
    }

    @Test
    void duesAndPayoutsSurviveASave()
    {
        final WorldState state = new WorldState();
        final Nation p = faction(state, "p", 0, false);
        faction(state, "ai", 10, true);
        Treasury.pay(state, p, Account.faction("ai"), 3, 1, Category.REPARATIONS);
        Dues.payout(state, "p", 2.5);
        MoneyLedger.record(state).counts.put("p", new EconomyRecord.PlayerCount(9, 1, 100));
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        final Due d = Dues.of(back, "p").get(0);
        assertNotNull(d);
        assertEquals(3, d.amount, EPS);
        assertEquals("f:ai", d.creditor);
        assertEquals("reparations", d.category);
        assertEquals(2.5, back.economy.payouts.get("p"), EPS);
        assertEquals(9, back.economy.counts.get("p").emeralds);
        assertEquals(2, back.economy.nextDue);
    }
}
