package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.market.PriceLevel;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 5: the price level (docs/economy/design.md 4.4, as built 20.16). */
class PriceLevelTest
{
    @Test
    void workedExampleOfDesign44()
    {
        // food 0.77 (v 0.8), goods 4.4 (v 4.0), luxury 8.0 (v 8.0), wood 0.5 and stone 0.3 at their values;
        // weights 1.0, 0.2, 0.05 and wood/stone 0.05 x 20 levels = 1.0 each: 2.85 / 2.80 = 1.018.
        final Map<Resource, Double> w = new EnumMap<>(Resource.class);
        final Map<Resource, Double> p = new EnumMap<>(Resource.class);
        final Map<Resource, Double> v = new EnumMap<>(Resource.class);
        put(w, p, v, Resource.FOOD, 1.0, 0.77, 0.8);
        put(w, p, v, Resource.GOODS, 0.2, 4.4, 4.0);
        put(w, p, v, Resource.LUXURY, 0.05, 8.0, 8.0);
        put(w, p, v, Resource.WOOD, 1.0, 0.5, 0.5);
        put(w, p, v, Resource.STONE, 1.0, 0.3, 0.3);
        assertEquals(2.85 / 2.80, PriceLevel.ratio(w, p, v), 1e-12);
        assertEquals(1.018, PriceLevel.ratio(w, p, v), 5e-4);
    }

    private static void put(final Map<Resource, Double> w, final Map<Resource, Double> p, final Map<Resource, Double> v, final Resource r,
                            final double wk, final double pk, final double vk)
    {
        w.put(r, wk);
        p.put(r, pk);
        v.put(r, vk);
    }

    @Test
    void aTownAtItsReferencePricesIsOne()
    {
        final Content content = TestContent.get();
        final Valuation table = Valuation.of(content);
        final Settlement s = town("a", 10, 20);
        assertEquals(0.05 * 20, PriceLevel.weight(s, Resource.WOOD), 1e-12);
        assertEquals(0, PriceLevel.weight(s, Resource.ORE), 1e-12);
        assertEquals(1, PriceLevel.of(s, table), 1e-12, "no dawn yet: every factor 1");
        s.priceFactor = new HashMap<>();
        for (final Resource r : Resource.values())
        {
            s.priceFactor.put(r.id(), 1.25);
        }
        assertEquals(1.25, PriceLevel.of(s, table), 1e-12, "every price 25% up: P 1.25");
        s.priceFactor.put(Resource.ORE.id(), 9.0);
        assertEquals(1.25, PriceLevel.of(s, table), 1e-12, "ore has no weight");
        s.priceFactor.put(Resource.FOOD.id(), Double.NaN);
        assertTrue(PriceLevel.of(s, table) < 1.25 && PriceLevel.of(s, table) > 1, "a NaN factor counts as 1");
    }

    @Test
    void theMeanIsWeightedByPeopleAndSkipsRuinsAndEmptyTowns()
    {
        final Valuation table = Valuation.of(TestContent.get());
        final Settlement a = town("a", 30, 10);
        final Settlement b = town("b", 10, 10);
        final Settlement ruin = town("r", 50, 10);
        ruin.state = SettlementState.RUIN;
        final Settlement empty = town("e", 0, 10);
        for (final Settlement s : List.of(a, b, ruin, empty))
        {
            s.priceFactor = new HashMap<>();
        }
        for (final Resource r : Resource.values())
        {
            a.priceFactor.put(r.id(), 1.2);
            b.priceFactor.put(r.id(), 0.8);
            ruin.priceFactor.put(r.id(), 5.0);
            empty.priceFactor.put(r.id(), 5.0);
        }
        // (30 x 1.2 + 10 x 0.8) / 40 = 1.1
        assertEquals(1.1, PriceLevel.mean(List.of(a, b, ruin, empty), table), 1e-12);
        assertTrue(Double.isNaN(PriceLevel.mean(List.of(ruin, empty), table)), "no standing town with people: NaN");
    }

    private static Settlement town(final String id, final int population, final int levels)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.population = population;
        s.state = SettlementState.ABSTRACT;
        final BuildingRecord b = new BuildingRecord();
        b.level = levels;
        s.buildings.add(b);
        return s;
    }
}
