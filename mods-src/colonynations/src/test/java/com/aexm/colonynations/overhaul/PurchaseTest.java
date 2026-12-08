package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.data.RegionGenDef;
import com.aexm.colonynations.economy.EconomyDay;
import com.aexm.colonynations.economy.EconomySettings;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.economy.treasury.MoneySupply;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.border.BorderMap;
import com.aexm.colonynations.overhaul.border.BorderRecord;
import com.aexm.colonynations.overhaul.border.Culture;
import com.aexm.colonynations.overhaul.border.Purchase;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.territory.Grid;
import com.google.gson.Gson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Buying chunks (spec 10 Phase 2 part 3; docs/overhaul/design.md sections 2.3 and 2.5). */
class PurchaseTest
{
    private static final String DIM = "minecraft:overworld";
    private static final Culture.Params CP = Culture.Params.defaults();
    private static final Purchase.Params P = Purchase.Params.defaults();
    private static final double EPS = 1e-6;

    /** Rich land: every frontier chunk at 5 chunks from the hall scores 1 - 5/16 = 0.6875, above the AI's 0.5. */
    private static final BorderMap.Land RICH = new BorderMap.Land()
    {
        @Override
        public double resource(final int x, final int z)
        {
            return 1.0;
        }

        @Override
        public double cost(final int x, final int z)
        {
            return 0.0;
        }
    };

    @AfterEach
    void reset()
    {
        EconomySettings.reset();
    }

    private static BorderMap claimed(final BorderMap.Holding h)
    {
        final BorderMap map = new BorderMap(DIM, List.of());
        map.update(h, BorderTest.STRIP, BorderTest.FLAT, CP, 0, BorderMap.Settings.defaults(), 1, new LinkedHashMap<>());
        assertTrue(map.record(h.id()).claimed);
        return map;
    }

    private static long k(final int x, final int z)
    {
        return Grid.key(x, z);
    }

    // ------------------------------------------------------------------------------------------------ the price

    @Test
    void thePriceMatchesTheWorkedExamples()
    {
        // design 2.3: d = 5 with N = 200 costs 2 x 2.25^2 x 1.5 = 15.19 -> 16; d = 6 with N = 500 costs 28.13 -> 29
        assertEquals(16, Purchase.price(P, 5, 200));
        assertEquals(29, Purchase.price(P, 6, 500));
        // just outside a 9 x 9 first claim: 2 x 2.25^2 x 1.2025 = 12.18 -> 13
        assertEquals(13, Purchase.price(P, 5, 81));
        assertEquals(2, Purchase.price(P, 0, 0), "the base price next to the hall with nothing held");
        assertEquals(5, Purchase.distance(5, -3, 0, 0));
    }

    @Test
    void theShippedCultureFileHoldsTheDefaultPurchaseNumbers() throws Exception
    {
        try (Reader in = new InputStreamReader(PurchaseTest.class.getResourceAsStream("/data/colonynations/colonynations/region_gen/culture.json"),
            StandardCharsets.UTF_8))
        {
            final RegionGenDef d = new Gson().fromJson(in, RegionGenDef.class);
            d.repair();
            assertEquals(P, RegionGenDef.purchase(List.of(d)));
        }
        assertEquals(P, RegionGenDef.purchase(List.of()), "no culture file: the defaults");
    }

    // ------------------------------------------------------------------------------------------------ which chunks

    @Test
    void eachVerdict()
    {
        final BorderMap.Holding h = BorderTest.holder("t1", "f", 0, 0, "A");
        final BorderMap fresh = new BorderMap(DIM, List.of());
        assertEquals(Purchase.Verdict.NO_BORDER, fresh.canBuy(h, BorderTest.STRIP, k(5, 0), P));

        final BorderMap map = claimed(h);
        assertEquals(Purchase.Verdict.OK, map.canBuy(h, BorderTest.STRIP, k(5, 0), P));
        assertEquals(13, map.price(h, k(5, 0), P));
        assertEquals(Purchase.Verdict.HELD, map.canBuy(h, BorderTest.STRIP, k(0, 0), P));
        assertEquals(Purchase.Verdict.NOT_TOUCHING, map.canBuy(h, BorderTest.STRIP, k(6, 6), P), "corner chunk with no side on the border");
        assertTrue(map.buy(h, BorderTest.STRIP, k(5, 0), P));
        assertTrue(map.buy(h, BorderTest.STRIP, k(6, 0), P), "d = 6 is within the radius");
        assertEquals(Purchase.Verdict.TOO_FAR, map.canBuy(h, BorderTest.STRIP, k(7, 0), P));

        // a settlement at the edge of region A (x < 20): the chunk across the line is another region's
        final BorderMap.Holding edge = BorderTest.holder("t2", "f", 15, 0, "A");
        final BorderMap em = claimed(edge);
        assertEquals("f", em.ownerAt(19, 0));
        assertEquals(Purchase.Verdict.OTHER_REGION, em.canBuy(edge, BorderTest.STRIP, k(20, 0), P));

        // a second town in a region (not its holder) and an outpost never grow, so they cannot buy (D-V26)
        final BorderMap.Holding second = new BorderMap.Holding("t3", "f", 0, 0, false, "A", false, List.of());
        assertEquals(Purchase.Verdict.NOT_HOLDER, claimed(second).canBuy(second, BorderTest.STRIP, k(3, 0), P));
        final BorderMap.Holding outpost = new BorderMap.Holding("o1", "f", 0, 0, true, "A", false, List.of());
        assertEquals(Purchase.Verdict.NOT_HOLDER, claimed(outpost).canBuy(outpost, BorderTest.STRIP, k(3, 0), P));
    }

    @Test
    void aChunkWhoseRegionIsUnknownIsAskedFor()
    {
        final BorderMap.Holding h = BorderTest.holder("t1", "f", 0, 0, "A");
        final BorderMap map = claimed(h);
        final Set<Long> asked = new java.util.HashSet<>();
        final BorderMap.Regions gap = new BorderMap.Regions()
        {
            @Override
            public boolean generated(final int x, final int z)
            {
                return x != 5;
            }

            @Override
            public String regionAt(final int x, final int z)
            {
                return BorderTest.STRIP.regionAt(x, z);
            }

            @Override
            public void need(final int x, final int z)
            {
                asked.add(Grid.key(x, z));
            }
        };
        assertEquals(Purchase.Verdict.NOT_GENERATED, map.canBuy(h, gap, k(5, 0), P));
        assertTrue(asked.contains(k(5, 0)));
        assertFalse(map.buy(h, gap, k(5, 0), P));
        assertNull(map.ownerAt(5, 0));
    }

    @Test
    void aBoughtChunkCountsInTheHeldChunksButNotInTheCultureThresholds()
    {
        final BorderMap.Holding h = BorderTest.holder("t1", "f", 0, 0, "A");
        final BorderMap bought = claimed(h);
        final BorderMap plain = claimed(h);
        assertFalse(bought.buy(h, BorderTest.STRIP, k(0, 0), P), "a refused buy changes nothing");
        assertEquals(0, bought.record("t1").bought);

        assertTrue(bought.buy(h, BorderTest.STRIP, k(5, 0), P));
        final BorderRecord r = bought.record("t1");
        assertEquals(1, r.bought);
        assertEquals(0, r.acquired, "bought, not acquired by culture");
        assertEquals(82, r.size());
        assertEquals("f", bought.ownerAt(5, 0));
        assertEquals(Purchase.price(P, 5, 82), bought.price(h, k(0, 5), P), "the next price counts it in N");

        // the same culture takes the same number of chunks with or without the bought one: n is unchanged
        final Map<String, BorderRecord> s1 = new LinkedHashMap<>();
        final Map<String, BorderRecord> s2 = new LinkedHashMap<>();
        for (int day = 2; day <= 6; day++)
        {
            bought.update(h, BorderTest.STRIP, BorderTest.FLAT, CP, 10.96, BorderMap.Settings.defaults(), day, s1);
            plain.update(h, BorderTest.STRIP, BorderTest.FLAT, CP, 10.96, BorderMap.Settings.defaults(), day, s2);
        }
        assertEquals(plain.record("t1").acquired, bought.record("t1").acquired);
        assertTrue(bought.record("t1").acquired > 0);
        assertEquals(plain.record("t1").size() + 1, bought.record("t1").size());

        // kept through the saved strings and the count
        final BorderMap reloaded = new BorderMap(DIM, List.of(bought.record("t1")));
        assertEquals("f", reloaded.ownerAt(5, 0));
        assertEquals(1, reloaded.record("t1").bought);
    }

    // ------------------------------------------------------------------------------------------------ AI factions

    @Test
    void theAiRuleNeedsAGoodChunkAndATenthOfTheFunds()
    {
        assertTrue(Purchase.aiWants(P, 0.51, 13, 131));
        assertFalse(Purchase.aiWants(P, 0.5, 13, 1000), "score must be above 0.5");
        assertFalse(Purchase.aiWants(P, 0.9, 13, 130), "price must be under 10% of the funds");
        assertFalse(Purchase.aiWants(P, 0.9, 13, 0));
    }

    @Test
    void anAiFactionPicksTheBestChunkItCanAfford()
    {
        final BorderMap.Holding h = BorderTest.holder("t1", "f", 0, 0, "A");
        final BorderMap map = claimed(h);
        assertNull(map.offer(h, BorderTest.STRIP, BorderTest.FLAT, CP, P, 1_000_000), "poor land scores 0.13: never bought");
        assertNull(map.offer(h, BorderTest.STRIP, RICH, CP, P, 130), "13 is not under a tenth of 130");
        final Purchase.Offer o = map.offer(h, BorderTest.STRIP, RICH, CP, P, 131);
        assertNotNull(o);
        assertEquals(1 - 5 / 16.0, o.score(), EPS);
        assertEquals(13, o.price());
        // the four side centres tie on score: the lowest chunk key wins, here (-5, 0)
        assertEquals(k(-5, 0), o.chunk());
        assertEquals(Purchase.Verdict.OK, map.canBuy(h, BorderTest.STRIP, o.chunk(), P));
        // a settlement that cannot buy gets no offer
        final BorderMap.Holding second = new BorderMap.Holding("t3", "f", 0, 0, false, "A", false, List.of());
        assertNull(claimed(second).offer(second, BorderTest.STRIP, RICH, CP, P, 1_000_000));
    }

    // ------------------------------------------------------------------------------------------------ the money

    @Test
    void aPlayerPurchaseKeepsTheMoneySupplyExplainedAndShowsInTheBooks()
    {
        final WorldState state = new WorldState();
        final Nation n = new Nation();
        n.id = "p";
        n.name = "p";
        n.gov = new GovState();
        n.treasury.put(Treasury.CURRENCY, 50.0);
        state.nations.put("p", n);
        EconomyDay.dawn(state, 1);
        final double total = MoneySupply.total(state);

        MoneyLedger.playerSpent(state, "p", 13, Category.LAND, 1, "chunk 5,0");
        assertEquals(0, MoneySupply.drift(state), EPS, "items paid to nobody: created and destroyed at once");
        assertEquals(total, MoneySupply.total(state), EPS);
        assertEquals(50.0, n.treasury.get(Treasury.CURRENCY), EPS, "the faction's balance is not touched");
        assertEquals(13, state.economy.book("p").total(false, 1, 30).get("land"), EPS);
        assertEquals(13, state.economy.created.get("land"), EPS);
        assertEquals(13, state.economy.destroyed.get("land"), EPS);

        MoneyLedger.playerSpent(state, "p", 0, Category.LAND, 1, null);
        MoneyLedger.playerSpent(state, null, 5, Category.LAND, 1, null);
        assertEquals(13, state.economy.created.get("land"), EPS, "nothing for zero or no faction");
        assertEquals(Category.LAND, Category.of("land"));
    }

    @Test
    void anAiPurchaseIsAnOrdinaryTreasurySpend()
    {
        final WorldState state = new WorldState();
        final Nation n = new Nation();
        n.id = "a";
        n.name = "a";
        n.gov = new GovState();
        n.treasury.put(Treasury.CURRENCY, 200.0);
        state.nations.put("a", n);
        EconomyDay.dawn(state, 1);
        assertTrue(Treasury.funds(state, n, 1) >= 13);
        assertEquals(13, Treasury.spend(state, n, 13, 1, Category.LAND), EPS);
        assertEquals(187, n.treasury.get(Treasury.CURRENCY), EPS);
        assertEquals(0, MoneySupply.drift(state), EPS);
        assertEquals(13, state.economy.book("a").total(false, 1, 30).get("land"), EPS);
    }
}
