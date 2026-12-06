package com.aexm.colonynations.power;

import com.aexm.colonynations.data.BopWeightsDef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Balance of Power Phase 1 (docs/power/design.md sections 3 and 4): normalization, pillars, composite, rank. */
class PowerIndexTest
{
    private static final PowerIndex.Params P = PowerIndex.Params.defaults();

    /** Design section 4: a trade republic against a military order (numbers worked by hand in the design). */
    static List<PowerInputs.Faction> republicAndOrder()
    {
        final PowerInputs.Faction r = new PowerInputs.Faction("republic")
            .put(PowerInputs.LEVY, 120).put(PowerInputs.HOST, 66)
            .put(PowerInputs.INFLUENCE, 70).put(PowerInputs.TRUST, 65)
            .put(PowerInputs.POPULATION, 120).put(PowerInputs.TERRITORY, 900).put(PowerInputs.CONNECTIVITY, 0.9)
            .put(PowerInputs.FUNDS, 900).put(PowerInputs.INCOME, 10).put(PowerInputs.PRODUCTION, 150).put(PowerInputs.TRADE, 400);
        final PowerInputs.Faction o = new PowerInputs.Faction("order")
            .put(PowerInputs.LEVY, 80).put(PowerInputs.HOST, 168)
            .put(PowerInputs.INFLUENCE, 30).put(PowerInputs.TRUST, 40)
            .put(PowerInputs.POPULATION, 80).put(PowerInputs.TERRITORY, 1100).put(PowerInputs.CONNECTIVITY, 0.6)
            .put(PowerInputs.FUNDS, 200).put(PowerInputs.INCOME, -2).put(PowerInputs.PRODUCTION, 90).put(PowerInputs.TRADE, 400);
        return List.of(r, o);
    }

    @Test
    void theWorkedExampleOfDesignSection4()
    {
        final Map<String, PowerIndex.Result> res = PowerIndex.compute(republicAndOrder(), List.of(new PowerInputs.Link("republic", "order", 0.2)), P);
        final PowerIndex.Result r = res.get("republic");
        final PowerIndex.Result o = res.get("order");
        // Military: levy 100 / 66.67, host 66/168 = 39.29 / 100
        assertEquals(69.6429, r.pillar(Pillar.MILITARY), 1e-4);
        assertEquals(83.3333, o.pillar(Pillar.MILITARY), 1e-4);
        // Economics: latent (100 + 81.82 + 100) / 3 = 93.94 and 77.78; mobilized 100 and (22.22 + 0 + 60 + 100) / 4 = 45.56
        assertEquals(93.9394, r.latent(Pillar.ECONOMICS), 1e-4);
        assertEquals(45.5556, o.mobilized(Pillar.ECONOMICS), 1e-4);
        assertEquals(96.9697, r.pillar(Pillar.ECONOMICS), 1e-4);
        assertEquals(61.6667, o.pillar(Pillar.ECONOMICS), 1e-4);
        // income: lo = min(0, -2) = -2, so the order's -2 is 0 and the republic's +10 is 100
        assertEquals(0.0, o.normalized.get(PowerInputs.INCOME), 1e-9);
        // Diplomacy: allies = 0.2 x the partner's hard power (82.40 and 73.22): 14.64 and 16.48 -> 88.87 and 100
        assertEquals(14.6444, r.raw.get(PowerInputs.ALLIES), 1e-4);
        assertEquals(16.4791, o.raw.get(PowerInputs.ALLIES), 1e-4);
        assertEquals(94.4335, r.pillar(Pillar.DIPLOMACY), 1e-4);
        assertEquals(76.0989, o.pillar(Pillar.DIPLOMACY), 1e-4);
        // BoP = 0.40 M + 0.25 D + 0.35 E
        assertEquals(85.4049, r.bop, 1e-4);
        assertEquals(73.9414, o.bop, 1e-4);
        assertEquals(1, r.rank);
        assertEquals(2, o.rank);
    }

    @Test
    void anInputThatIsZeroForEveryoneIsLeftOutAndEqualWeightsDoNotNeedToAddUp()
    {
        final List<PowerInputs.Faction> fs = List.of(
            new PowerInputs.Faction("a").put(PowerInputs.LEVY, 10).put(PowerInputs.HOST, 0).put(PowerInputs.FUNDS, 50),
            new PowerInputs.Faction("b").put(PowerInputs.LEVY, 5).put(PowerInputs.HOST, 0).put(PowerInputs.FUNDS, 100));
        final Map<String, PowerIndex.Result> res = PowerIndex.compute(fs, List.of(), P);
        assertFalse(res.get("a").normalized.containsKey(PowerInputs.HOST), "every host is 0: no information");
        assertEquals(100, res.get("a").pillar(Pillar.MILITARY), 1e-9, "military is the levy alone");
        assertTrue(Double.isNaN(res.get("a").mobilized(Pillar.MILITARY)));
        assertEquals(0, res.get("a").pillar(Pillar.DIPLOMACY), 1e-9, "no diplomacy input at all");
        // weights 4 : 2.5 : 3.5 give the same BoP as 0.40 : 0.25 : 0.35
        final Map<String, PowerIndex.Result> scaled = PowerIndex.compute(fs, List.of(), new PowerIndex.Params(4, 2.5, 3.5, 0.5));
        assertEquals(res.get("b").bop, scaled.get("b").bop, 1e-9);
    }

    @Test
    void ranksBreakTiesByIdAndLinksToUnknownFactionsAreIgnored()
    {
        final List<PowerInputs.Faction> fs = List.of(
            new PowerInputs.Faction("z").put(PowerInputs.LEVY, 10),
            new PowerInputs.Faction("m").put(PowerInputs.LEVY, 10),
            new PowerInputs.Faction("a").put(PowerInputs.LEVY, 5));
        final Map<String, PowerIndex.Result> res = PowerIndex.compute(fs, List.of(new PowerInputs.Link("a", "gone", 1.0)), P);
        assertEquals(1, res.get("m").rank);
        assertEquals(2, res.get("z").rank);
        assertEquals(3, res.get("a").rank);
        assertEquals(0.0, res.get("a").raw.get(PowerInputs.ALLIES), 1e-9);
    }

    @Test
    void anAllyRaisesDiplomacyByItsHardPower()
    {
        final List<PowerInputs.Faction> fs = List.of(
            new PowerInputs.Faction("big").put(PowerInputs.LEVY, 100).put(PowerInputs.FUNDS, 100).put(PowerInputs.INFLUENCE, 10),
            new PowerInputs.Faction("small").put(PowerInputs.LEVY, 10).put(PowerInputs.FUNDS, 10).put(PowerInputs.INFLUENCE, 10),
            new PowerInputs.Faction("alone").put(PowerInputs.LEVY, 10).put(PowerInputs.FUNDS, 10).put(PowerInputs.INFLUENCE, 10));
        final BopWeightsDef w = BopWeightsDef.defaults();
        final Map<String, PowerIndex.Result> res = PowerIndex.compute(fs,
            List.of(new PowerInputs.Link("big", "small", w.treatyWeight("alliance"))), PowerIndex.Params.of(w));
        assertTrue(res.get("small").pillar(Pillar.DIPLOMACY) > res.get("alone").pillar(Pillar.DIPLOMACY));
        assertEquals(100, res.get("small").normalized.get(PowerInputs.ALLIES), 1e-9, "the small ally of the big faction has the most allied power");
        assertTrue(res.get("small").bop > res.get("alone").bop);
    }
}
