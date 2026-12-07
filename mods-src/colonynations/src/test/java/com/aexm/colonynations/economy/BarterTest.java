package com.aexm.colonynations.economy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.PriceRulesDef;
import com.aexm.colonynations.economy.barter.Barter;
import com.aexm.colonynations.economy.barter.Valuation;
import com.aexm.colonynations.economy.mode.ExchangeModes;
import com.aexm.colonynations.settlement.Resource;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Emerald Economy Phase 2a: the shared valuation table and barter (docs/economy/design.md 8.1, 8.2). */
class BarterTest
{
    private static final double EPS = 1e-9;

    private static Map<String, Integer> b(final Object... kv)
    {
        final Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2)
        {
            m.put((String) kv[i], (Integer) kv[i + 1]);
        }
        return m;
    }

    @Test
    void theTableAgreesWithTradeGoodsAndProjects()
    {
        final Content content = TestContent.get();
        final Valuation v = Valuation.of(content);
        content.tradeGoods.values().forEach(g -> assertEquals(g.basePrice, v.item(g.item), EPS, g.item));
        assertEquals(1, v.item("minecraft:emerald"), EPS);
        // D-E15: the reference items are the goods joint projects always used, so unit values are unchanged.
        for (final Resource r : Resource.values())
        {
            assertEquals(Valuation.BUILT_IN.referencePrice(r), v.referencePrice(r), EPS, r.id());
        }
        assertEquals(16 * 0.05, v.unitValue(Resource.FOOD), EPS);
        assertEquals(0, v.item("minecraft:dirt"), EPS, "unknown items are worth nothing in barter");
    }

    @Test
    void goodsForGoodsWithTenPercentFriction()
    {
        final Content content = TestContent.get();
        final Valuation v = Valuation.of(content);
        final PriceRulesDef rules = Barter.rules(content);
        assertEquals(0.10, rules.barterFriction, EPS);
        // Cod 0.10, iron ingot 1.00 (trade goods). 12 cod = 1.20 against 1.00: gap 0.20 > 0.12, not fair.
        assertFalse(Barter.judge(v, rules, b("minecraft:cod", 12), b("minecraft:iron_ingot", 1), false).fair());
        // 11 cod = 1.10: gap 0.10 <= 0.11, fair.
        assertTrue(Barter.judge(v, rules, b("minecraft:cod", 11), b("minecraft:iron_ingot", 1), false).fair());
        assertTrue(Barter.judge(v, rules, b("minecraft:cod", 9), b("minecraft:iron_ingot", 1), false).fair(), "0.90: gap 0.10 <= 0.10");
        assertFalse(Barter.judge(v, rules, b("minecraft:cod", 8), b("minecraft:iron_ingot", 1), false).fair());
        assertEquals(9, Barter.fairCount(v, "minecraft:cod", 1.0, rules.barterFriction), "fewest cod for an iron ingot");
    }

    @Test
    void weighedEmeraldsHaveTwoPercentFriction()
    {
        final Content content = TestContent.get();
        final Valuation v = Valuation.of(content);
        final PriceRulesDef rules = Barter.rules(content);
        assertTrue(Barter.judge(v, rules, b("minecraft:cod", 10), b("minecraft:emerald", 1), true).fair());
        assertFalse(Barter.judge(v, rules, b("minecraft:cod", 11), b("minecraft:emerald", 1), true).fair(), "0.10 > 0.022");
        assertTrue(Barter.judge(v, rules, b("minecraft:cod", 11), b("minecraft:emerald", 1), false).fair(), "goods friction otherwise");
        assertTrue(Barter.weighed(ExchangeModes.of(content, "jarldom"), ExchangeModes.of(content, "clan_chiefdom")));
    }

    /** Spec 06 GameTest "Barter valuation is symmetric", as a unit test over many random bundles. */
    @Test
    void barterValuationIsSymmetric()
    {
        final Content content = TestContent.get();
        final Valuation v = Valuation.of(content);
        final PriceRulesDef rules = Barter.rules(content);
        final List<String> items = List.copyOf(v.items().keySet());
        final SplittableRandom r = new SplittableRandom(6);
        for (int i = 0; i < 2000; i++)
        {
            final Map<String, Integer> x = new LinkedHashMap<>();
            final Map<String, Integer> y = new LinkedHashMap<>();
            for (int k = 0; k < 1 + r.nextInt(3); k++)
            {
                x.merge(items.get(r.nextInt(items.size())), 1 + r.nextInt(64), Integer::sum);
                y.merge(items.get(r.nextInt(items.size())), 1 + r.nextInt(64), Integer::sum);
            }
            final boolean weighed = r.nextBoolean();
            final Barter.Verdict xy = Barter.judge(v, rules, x, y, weighed);
            final Barter.Verdict yx = Barter.judge(v, rules, y, x, weighed);
            assertEquals(xy.fair(), yx.fair(), x + " for " + y);
            assertEquals(xy.gap(), yx.gap(), EPS);
        }
        for (final String i : items)
        {
            for (final String j : items)
            {
                assertEquals(1, v.rate(i, j) * v.rate(j, i), 1e-12, i + " / " + j);
            }
        }
    }

    @Test
    void onlyBarterAndMixedModesBarterBetweenFactions()
    {
        final Content content = TestContent.get();
        assertTrue(Barter.allowed(ExchangeModes.of(content, "jarldom"), ExchangeModes.of(content, "monarchy")));
        assertFalse(Barter.allowed(ExchangeModes.of(content, "polis"), ExchangeModes.of(content, "jarldom")), "coin on one side");
        assertFalse(Barter.allowed(ExchangeModes.of(content, "sapa_empire"), ExchangeModes.of(content, "jarldom")), "redistribution");
    }
}
