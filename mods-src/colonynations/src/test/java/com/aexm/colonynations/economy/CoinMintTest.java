package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.market.PriceFormula;
import com.aexm.colonynations.economy.mint.CoinMint;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 4a part 2: the player's Coin Mint (docs/economy/design.md 6, 20.9). */
class CoinMintTest
{
    private Content content;
    private PriceRulesDef rules;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        Valuation.setCurrent(Valuation.of(content));
        PriceFormula.setCurrent(content.priceRules);
        rules = PriceFormula.rules(content, ExchangeModes.of(content, "mining_free_town"));
    }

    @AfterEach
    void reset()
    {
        Valuation.setCurrent(Valuation.BUILT_IN);
        PriceFormula.setCurrent(null);
    }

    @Test
    void anItemGivesTheAiMintsShareOfItsValue()
    {
        final Valuation table = Valuation.current();
        assertEquals(1.12, table.unitValue(com.aexm.colonynations.settlement.Resource.ORE), 1e-9, "16 coal x 0.07");
        assertEquals(1.0, table.item("minecraft:raw_iron"), 1e-9, "valued as the iron ingot it smelts into");
        assertEquals(0.25 / 16, CoinMint.perItem(rules, table, "minecraft:coal"), 1e-9, "design 6: r / 16 for the reference ore item");
        assertEquals(0.25 / 1.12, CoinMint.perItem(rules, table, "minecraft:raw_iron"), 1e-9, "0.22");
        assertEquals(0.25 * 0.25 / 1.12, CoinMint.perItem(rules, table, "minecraft:raw_copper"), 1e-9, "0.06");
        assertEquals(0, CoinMint.perItem(rules, table, "minecraft:raw_gold"), 1e-9, "no value, nothing minted");
    }

    @Test
    void thePlanStaysWithinTheCapAndWastesNoOre()
    {
        final List<CoinMint.Lot> lots = CoinMint.lots(rules, Valuation.current(),
            List.of(Map.entry("minecraft:raw_iron", 20), Map.entry("minecraft:raw_gold", 5), Map.entry("minecraft:raw_copper", 10)));
        assertEquals(2, lots.size(), "raw gold has no value");
        final CoinMint.Plan plan = CoinMint.plan(lots, 2.0);
        assertArrayEquals(new int[]{8, 3}, plan.take(), "8 x 0.223 = 1.786 (a 9th would pass 2.0), then 3 copper x 0.056");
        assertEquals(1.95, plan.minted(), 1e-9);
        final CoinMint.Plan more = CoinMint.plan(lots, 2.1);
        assertArrayEquals(new int[]{9, 1}, more.take());
        assertEquals(2.06, more.minted(), 1e-9);
        assertTrue(CoinMint.plan(lots, 0.01).minted() == 0, "too little left for any item");
    }

    @Test
    void theDayResetsWhatWasStruck()
    {
        final EconomyRecord rec = new EconomyRecord();
        CoinMint.record(rec, "p", 1.5, 4);
        CoinMint.record(rec, "p", 0.3, 4);
        assertEquals(1.8, CoinMint.struck(rec, "p", 4), 1e-9);
        assertEquals(0.2, CoinMint.left(rec, "p", 2.0, 4), 1e-9);
        assertEquals(0, CoinMint.struck(rec, "p", 5), 1e-9, "a new day");
        assertEquals(2.0, CoinMint.left(rec, "p", 2.0, 5), 1e-9);
        CoinMint.record(rec, "q", 1.0, 5);
        assertEquals(0, CoinMint.struck(rec, "p", 5), 1e-9);
        assertEquals(1.0, CoinMint.struck(rec, "q", 5), 1e-9);
    }
}
