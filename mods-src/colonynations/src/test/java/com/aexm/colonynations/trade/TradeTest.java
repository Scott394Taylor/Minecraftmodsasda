package com.aexm.colonynations.trade;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/03 ("Prices", "Caravans"). */
class TradeTest
{
    @Test
    void scarcityRaisesPrices()
    {
        final TradeGoodDef bread = TestContent.get().tradeGoods.get("bread");
        final Settlement s = new Settlement();
        s.population = 10;
        s.lastNeed.put(Resource.FOOD.id(), 0.5);
        final double buy = Prices.buyPrice(bread, s, Standing.CORDIAL, false, false, false);
        assertEquals(0.33, buy, 1e-9);
        assertEquals(0.26, Prices.sellPrice(buy), 1e-9);
    }

    @Test
    void surplusAlliesAndAgreementsLowerPrices()
    {
        final TradeGoodDef bread = TestContent.get().tradeGoods.get("bread");
        final Settlement s = new Settlement();
        s.population = 10;
        s.lastSurplus.put(Resource.FOOD.id(), 70.0);
        assertEquals(0.15, Prices.buyPrice(bread, s, Standing.ALLIED, true, false, false), 1e-9);
    }

    @Test
    void noTradeWhenHostileOrEmbargoed()
    {
        final TradeGoodDef bread = TestContent.get().tradeGoods.get("bread");
        final Settlement s = new Settlement();
        assertTrue(Double.isNaN(Prices.buyPrice(bread, s, Standing.HOSTILE, false, false, false)));
        assertTrue(Double.isNaN(Prices.buyPrice(bread, s, Standing.ALLIED, false, false, true)));
    }

    @Test
    void caravanTimeAndRisk()
    {
        assertEquals(2.5, Caravans.travelDays(2500, 1000, false, 0.05), 1e-9);
        assertEquals(2500 / 1500.0, Caravans.travelDays(2500, 1000, true, 0.05), 1e-9);
        assertEquals(0.05, Caravans.risk(2500, 0.02, false, false, false), 1e-9);
        assertEquals(0.01, Caravans.risk(2500, 0.02, true, false, false), 1e-9);
        assertEquals(0.05, Caravans.risk(2500, 0.02, false, true, true), 1e-9);
        assertEquals(0.5, Caravans.risk(100000, 0.02, false, true, false), 1e-9, "capped");
    }
}
