package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CoreBuildingDef;
import com.aexm.colonynations.data.CoreUnlockDef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Capitals Phase 5 part 1 (docs/capitals/design.md 7.1-7.5, 15.13): the frame, the slots, the AI choice and the data. */
class CoreBuildingsTest
{
    private static final Content C = TestContent.get();

    @Test
    void theDataHasFifteenBuildingsAndFiveToSevenUnlocksPerGovernment()
    {
        assertEquals(15, C.coreBuildings.size());
        assertEquals(C.governments.keySet(), C.coreUnlocks.keySet());
        int total = 0;
        for (final CoreUnlockDef u : C.coreUnlocks.values())
        {
            assertTrue(u.unlocks.size() >= 5 && u.unlocks.size() <= 7, u.id + " " + u.unlocks.size());
            for (final CoreUnlockDef.Entry e : u.unlocks)
            {
                assertTrue(C.coreBuildings.containsKey(e.building), e.building);
                assertTrue(CoreUnlockDef.KEPT.contains(e.status), e.status);
                assertFalse(e.basis.isEmpty());
            }
            total += u.unlocks.size();
        }
        assertEquals(77, total);
        // design 7.2: the corrected forms without a state shipyard give no naval reach
        assertEquals(List.of("naval"), C.coreUnlocks.get("jarldom").entry("arsenal").drop);
        assertEquals(List.of("naval"), C.coreUnlocks.get("military_order_state").entry("arsenal").drop);
        assertNull(C.coreUnlocks.get("polis").entry("observatory"));
        assertNull(C.coreUnlocks.get("mining_free_town").entry("craft_quarter"));
    }

    /** Design 7.3 worked example: a level-4 Grand Market with 1 of 2 merchants. */
    @Test
    void theFrameWorkedExample()
    {
        final CoreBuildingDef m = C.coreBuildings.get("grand_market");
        assertEquals(2, m.workers(4));
        final double s = CoreBuildings.share(m, 4, 1);
        assertEquals(0.5, s, 1e-9);
        final double k = CoreBuildings.strength(4, s);
        assertEquals(2.0, k, 1e-9);
        final Map<String, Double> e = CoreBuildings.effects(m, k, null, List.of());
        assertEquals(0.10, e.get("trade"), 1e-9);
        assertEquals(0.16, e.get("priceDrift"), 1e-9);
        assertEquals(0.8, CoreBuildings.upkeep(m, 4), 1e-9);
        assertEquals(4.0, CoreBuildings.pillar(m, k), 1e-9);
        assertEquals(60.0, CoreBuildings.fee(m, 4, 0), 1e-9);
        assertEquals(30.0, CoreBuildings.fee(m, 4, 0.5), 1e-9);
        // the cap (25%) and the floor and from switches
        assertEquals(0.25, CoreBuildings.effects(m, 5, null, List.of()).get("trade"), 1e-9);
        final CoreBuildingDef h = C.coreBuildings.get("merchant_harbor");
        assertEquals(1.0, CoreBuildings.effects(h, 3, null, List.of()).get("caravanCapacity"), 1e-9);
        assertEquals(1.0, CoreBuildings.effects(h, 3, null, List.of()).get("tradingPost"), 1e-9);
        assertNull(CoreBuildings.effects(h, 2, null, List.of()).get("tradingPost"));
        final CoreBuildingDef a = C.coreBuildings.get("arsenal");
        assertTrue(CoreBuildings.effects(a, 2, null, List.of()).containsKey("naval"));
        assertFalse(CoreBuildings.effects(a, 2, null, List.of("naval")).containsKey("naval"));
        // a producing building: out.<choice>, else its first choice
        assertEquals(8.0, CoreBuildings.effects(C.coreBuildings.get("great_mine"), 2, null, List.of()).get("out.ore"), 1e-9);
        assertEquals(8.0, CoreBuildings.effects(C.coreBuildings.get("great_mine"), 2, "stone", List.of()).get("out.stone"), 1e-9);
        assertEquals(8.0, CoreBuildings.effects(C.coreBuildings.get("great_mine"), 2, "wood", List.of()).get("out.ore"), 1e-9);
    }

    /** Design 7.4 worked example: a Merchant Republic AI with maritime_commerce, steward need 0.6, E 0.8, funds 120. */
    @Test
    void theChoiceWorkedExample()
    {
        final Map<String, Double> goals = Map.of("maritime_commerce", 1.0);
        final CoreBuildings.Score harbour = CoreBuildings.score(C.coreBuildings.get("merchant_harbor"), goals, 0.6, 0.8, 120, 15);
        final CoreBuildings.Score market = CoreBuildings.score(C.coreBuildings.get("grand_market"), goals, 0.6, 0.8, 120, 15);
        assertEquals(1.635, harbour.score(), 1e-9);
        assertEquals(1.195, market.score(), 1e-9);
        assertEquals("merchant_harbor", CoreBuildings.rank(List.of(market, harbour)).get(0).type());
        // replacing needs 1.5 x the weakest built one
        assertEquals("grand_market", CoreBuildings.replace(List.of(new CoreBuildings.Score("grand_market", 0, 0, 1, 1.0)), harbour));
        assertNull(CoreBuildings.replace(List.of(new CoreBuildings.Score("grand_market", 0, 0, 1, 1.2)), harbour));
    }

    /** Design 7.1 and 7.5: one of each, the fourth refused, a demolished slot shut for 20 days, the rebuild discount. */
    @Test
    void theFourthIsRefusedAndADemolishedSlotWaits()
    {
        final CapitalRecord rec = new CapitalRecord();
        final CoreUnlockDef mon = C.coreUnlocks.get("monarchy");
        final Set<String> none = Set.of();
        final CoreBuildingDef market = C.coreBuildings.get("grand_market");
        assertEquals(CoreBuildings.Check.NOT_CAPITAL, CoreBuildings.check(rec, "cap", "town", mon, market, 3, 0, 15, 100, none));
        assertEquals(CoreBuildings.Check.LOCKED, CoreBuildings.check(rec, "cap", "cap", mon, C.coreBuildings.get("merchant_harbor"), 3, 0, 15, 100, none));
        assertEquals(CoreBuildings.Check.FUNDS, CoreBuildings.check(rec, "cap", "cap", mon, market, 3, 0, 15, 10, none));
        assertEquals(CoreBuildings.Check.MODULE, CoreBuildings.check(rec, "cap", "cap", mon, C.coreBuildings.get("great_temple"), 3, 0, 15, 100, Set.of("religion")));
        for (final String t : List.of("grand_market", "garrison", "great_temple"))
        {
            assertEquals(CoreBuildings.Check.OK, CoreBuildings.check(rec, "cap", "cap", mon, C.coreBuildings.get(t), 3, 0, 15, 100, none));
            CoreBuildings.build(rec, "cap", t, 3, 0);
        }
        assertEquals(List.of(0, 1, 2), rec.core.stream().map(c -> c.slot).toList());
        assertEquals(CoreBuildings.Check.BUILT, CoreBuildings.check(rec, "cap", "cap", mon, market, 3, 0, 15, 100, none));
        assertEquals(CoreBuildings.Check.NO_SLOT, CoreBuildings.check(rec, "cap", "cap", mon, C.coreBuildings.get("treasury_mint"), 3, 0, 15, 100, none));
        // demolish the garrison on day 5: slot 2 (index 1) is shut until day 25
        CoreBuildings.demolish(rec, rec.core.get(1), 5, 20);
        assertEquals(CoreBuildings.Check.COOLDOWN, CoreBuildings.check(rec, "cap", "cap", mon, C.coreBuildings.get("treasury_mint"), 3, 24, 15, 100, none));
        assertEquals(CoreBuildings.Check.OK, CoreBuildings.check(rec, "cap", "cap", mon, C.coreBuildings.get("treasury_mint"), 3, 25, 15, 100, none));
        assertEquals(1, CoreBuildings.build(rec, "cap", "treasury_mint", 3, 25).slot);
        // the buildings in a former capital no longer fill slots there (design 4.5)
        assertEquals(0, CoreBuildings.inCapital(rec, "newcap").size());
        assertEquals(0, CoreBuildings.freeSlot(rec, "newcap", 3, 25));
        rec.discountLeft = 3;
        rec.discountUntil = 120;
        assertEquals(0.5, CoreBuildings.discount(rec, 30, 0.5), 1e-9);
        assertEquals(0.0, CoreBuildings.discount(rec, 121, 0.5), 1e-9);
    }
}
