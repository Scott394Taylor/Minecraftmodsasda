package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.economy.barter.Barter;
import com.aexm.colonynations.economy.barter.BarterOffers;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.trade.Market;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 2a part 2: barter offers at an AI town's market (docs/economy/design.md 3.4, 8.2). */
class BarterOffersTest
{
    private static Settlement town()
    {
        final Settlement s = new Settlement();
        s.id = "s3";
        s.nation = "n2";
        s.name = "Wickwick";
        s.population = 8;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.buildings.add(new BuildingRecord("residence", 6));
        s.buildings.add(new BuildingRecord("farmer", 8));
        s.buildings.add(new BuildingRecord("warehouse", 1));
        s.setStock(Resource.FOOD, 100);
        s.setStock(Resource.ORE, 40);
        for (final Resource r : Resource.values())
        {
            Market.refresh(s, r);
        }
        return s;
    }

    @Test
    void aFairSwapForEachGoodTheTownSpares()
    {
        final Content content = TestContent.get();
        final Valuation v = Valuation.of(content);
        final Settlement s = town();
        // The player keeps 200 cod (food) and 64 coal (ore).
        final Map<String, Integer> have = Map.of("cod", 200, "coal", 64);
        final BarterOffers.Offer iron = BarterOffers.offer(content, v, Barter.rules(content), s, have, 1, "iron_ingot", "cod");
        assertNotNull(iron);
        // 16 iron ingots = 16.00 emeralds of value; cod 0.10: the fewest fair count is 144 (14.40, gap 1.60 = 10% of 16).
        assertEquals(16, iron.wantItems());
        assertEquals(144, iron.giveItems());
        assertTrue(Barter.judge(iron.giveValue(), iron.wantValue(), 0.10).fair());
        assertEquals(144 / 16.0, iron.giveUnits(), 1e-9);
        assertNull(BarterOffers.offer(content, v, Barter.rules(content), s, have, 1, "iron_ingot", "coal"), "never ore for ore");
        assertNull(BarterOffers.offer(content, v, Barter.rules(content), s, Map.of("cod", 100), 1, "iron_ingot", "cod"), "not enough cod");
        final List<BarterOffers.Offer> all = BarterOffers.offers(content, v, Barter.rules(content), s, have, 1, List.copyOf(content.tradeGoods.keySet()));
        assertTrue(all.stream().allMatch(o -> !o.want().equals(o.give())));
        assertTrue(all.stream().anyMatch(o -> o.want().equals("iron_ingot")));
        assertTrue(all.stream().noneMatch(o -> o.want().equals("oak_log")), "the town has no wood to spare");
    }

    @Test
    void theTownGivesFromItsStockAndTakesNoEmeralds()
    {
        final Content content = TestContent.get();
        final Settlement s = town();
        final double purse = s.purse;
        final double ore = s.stock(Resource.ORE);
        final BarterOffers.Offer o = BarterOffers.offer(content, Valuation.of(content), Barter.rules(content), s, Map.of("cod", 200), 1, "iron_ingot", "cod");
        BarterOffers.townGives(s, o, content);
        assertEquals(ore - 1, s.stock(Resource.ORE), 1e-9);
        assertEquals(purse, s.purse, 1e-9);
    }
}
