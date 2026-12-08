package com.aexm.colonynations.power;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.BopWeightsDef;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Balance of Power Phase 1 (docs/power/design.md section 2 and 5): inputs from the world state, guards, records. */
class PowerSourcesTest
{
    private static final Content C = TestContent.get();
    private static final BopWeightsDef W = C.bopWeights();

    @Test
    void theShippedWeightsAreTheSpecDefaults()
    {
        assertEquals(0.40, W.weight("military"), 1e-12);
        assertEquals(0.25, W.weight("diplomacy"), 1e-12);
        assertEquals(0.35, W.weight("economics"), 1e-12);
        assertTrue(W.treatyWeight("alliance") > W.treatyWeight("defensive_pact"));
        assertTrue(W.treatyWeight("defensive_pact") > W.treatyWeight("non_aggression"));
        assertTrue(W.treatyWeight("non_aggression") > W.treatyWeight("trade_agreement"));
    }

    @Test
    void guardRatingWorkedExample()
    {
        final BopWeightsDef.Guard g = W.guard;
        // reference: iron armour (3), iron sword (2), level 20: (1 + 0.3 + 0.2) x (1 + 20/99) = 1.5 x 1.20202 = 1.80303
        assertEquals(1.80303, PowerSources.referenceRating(g), 1e-5);
        // diamond (4), diamond sword (3), level 50, 3 research: 1.7 x 1.50505 x 1.06 = 2.71210 -> quality 1.504
        final double r = PowerSources.guardRating(4, 3, 50, 3, g);
        assertEquals(2.71210, r, 1e-5);
        assertEquals(1.50419, PowerSources.quality(List.of(r), g), 1e-5);
        // no guards at all: the minimum; a naked level-0 recruit: 1 / 1.80303 = 0.555
        assertEquals(0.5, PowerSources.quality(List.of(), g), 1e-12);
        assertEquals(0.55462, PowerSources.quality(List.of(PowerSources.guardRating(0, 0, 0, 0, g)), g), 1e-5);
        // netherite everything at level 99 with all 11 research effects is capped at 2
        assertEquals(2.0, PowerSources.quality(List.of(PowerSources.guardRating(5, 4, 99, 11, g)), g), 1e-12);
    }

    private static War war(final String attacker, final String defender, final long end, final String winner)
    {
        final War w = new War();
        w.id = "w" + attacker + defender + end;
        w.attacker = attacker;
        w.defender = defender;
        w.endDay = end;
        w.winner = winner;
        return w;
    }

    @Test
    void warRecordCountsRecentWinsLossesAndHeldTowns()
    {
        final WorldState s = new WorldState();
        s.wars.add(war("a", "b", 150, "a"));       // a won 50 days ago
        s.wars.add(war("c", "a", 120, "c"));       // a lost 80 days ago
        s.wars.add(war("a", "d", 60, "a"));        // too old (140 days)
        s.wars.add(war("a", "e", 190, null));      // white peace
        final War ally = war("f", "g", 180, "f");  // a fought for f, who won
        ally.attackerAllies.add("a");
        s.wars.add(ally);
        final War running = war("a", "h", -1, null);
        running.occupied.add("h1");
        running.occupied.add("h2");
        s.wars.add(running);
        // 1 + 0.1 x 2 - 0.1 x 1 + 0.05 x 2 = 1.2
        assertEquals(1.2, PowerSources.warRecord(s, "a", W.warRecord, 200), 1e-12);
        // the defender of the running war holds nothing: 1 - 0.1 (lost to a at day 150) = 0.9
        assertEquals(0.9, PowerSources.warRecord(s, "b", W.warRecord, 200), 1e-12);
    }

    private static Nation nation(final WorldState s, final String id, final double influence)
    {
        final Nation n = new Nation();
        n.id = id;
        n.government = "monarchy";
        n.culture = s.nations.isEmpty() ? "nordic" : "nordic";
        n.gov = new GovState();
        n.gov.influence = influence;
        s.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState s, final Nation n, final String id, final int population)
    {
        final Settlement t = new Settlement();
        t.id = id;
        t.nation = n.id;
        t.name = id;
        t.tier = SettlementTier.VILLAGE;
        t.population = population;
        t.connectivity = 1;
        s.settlements.put(id, t);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return t;
    }

    @Test
    void aDayStoresRecordsTrendAndIncomeAndRanksChange()
    {
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a", 40);
        final Nation b = nation(s, "b", 10);
        town(s, a, "a1", 30);
        final Settlement b1 = town(s, b, "b1", 10);
        a.treasury.put("currency", 100.0);
        b.treasury.put("currency", 50.0);
        final Treaty t = new Treaty();
        t.id = "t1";
        t.type = "alliance";
        t.a = "a";
        t.b = "b";
        s.treaties.add(t);
        assertTrue(PowerDay.run(s, C, PowerSources.Extras.none(), 10).isEmpty(), "no rank change on the first day");
        final PowerRecord ra = s.power.get("a");
        assertNotNull(ra);
        assertEquals(1, ra.rank);
        assertEquals(2, ra.of);
        assertEquals(PowerDay.round(0.40 * ra.military + 0.25 * ra.diplomacy + 0.35 * ra.economics), ra.bop, 0.02);
        assertEquals("stable", ra.trendId(W.trend.days, W.trend.threshold));
        // b grows past a over 20 days and gains 200 emeralds: its rank changes, its trend rises, its income is 10 a day
        b1.population = 300;
        b.treasury.put("currency", 250.0);
        final List<PowerDay.RankChange> changes = PowerDay.run(s, C, PowerSources.Extras.none(), 30);
        final PowerRecord rb = s.power.get("b");
        assertEquals(1, rb.rank);
        assertTrue(changes.stream().anyMatch(c -> c.faction().equals("b") && c.oldRank() == 2 && c.newRank() == 1), changes.toString());
        assertEquals("rising", rb.trendId(W.trend.days, W.trend.threshold));
        assertEquals(20, rb.trendDays(W.trend.days));
        // income = (funds now - funds on day 10) / 20 days; funds = treasury currency + the capital market's purse
        final double income = (rb.points.get(1).funds - rb.points.get(0).funds) / 20.0;
        // Emerald Economy Phase 4b part 2 (D-E34): the capital's purse no longer refills by itself, so exactly 10 a day
        assertTrue(income >= 10 - 1e-9, "200 emeralds in 20 days, plus any purse refill: " + income);
        assertEquals(PowerDay.round(income), rb.raw.get(PowerInputs.INCOME.name()), 0.011);
        // history keeps 30 days: after day 45 the day-10 point is gone
        PowerDay.run(s, C, PowerSources.Extras.none(), 45);
        assertEquals(30, s.power.get("b").points.get(0).day);
        // a faction that ends leaves the ranking
        a.endedDay = 46;
        PowerDay.run(s, C, PowerSources.Extras.none(), 46);
        assertTrue(!s.power.containsKey("a"));
        assertEquals(1, s.power.get("b").of);
        // records survive a save round trip
        final WorldState back = WorldStateJson.read(WorldStateJson.write(s), m -> { });
        assertEquals(s.power.get("b").bop, back.power.get("b").bop, 1e-12);
        assertEquals(s.power.get("b").points.size(), back.power.get("b").points.size());
        assertEquals(s.power.get("b").raw, back.power.get("b").raw);
    }

    /** Design section 5: one dawn for 60 factions with 180 settlements and 120 treaties stays far under a server tick. */
    @Test
    void sixtyFactionsCostLittle()
    {
        final WorldState s = new WorldState();
        final java.util.SplittableRandom rnd = new java.util.SplittableRandom(4);
        for (int i = 0; i < 60; i++)
        {
            final Nation n = nation(s, "f" + i, rnd.nextInt(100));
            n.treasury.put("currency", (double) rnd.nextInt(1000));
            for (int j = 0; j < 3; j++)
            {
                town(s, n, "f" + i + "s" + j, 5 + rnd.nextInt(80));
            }
        }
        final String[] types = {"alliance", "defensive_pact", "trade_agreement", "non_aggression"};
        for (int i = 0; i < 120; i++)
        {
            final Treaty t = new Treaty();
            t.id = "t" + i;
            t.type = types[rnd.nextInt(types.length)];
            t.a = "f" + rnd.nextInt(60);
            t.b = "f" + rnd.nextInt(60);
            s.treaties.add(t);
        }
        for (int d = 0; d < 20; d++)
        {
            PowerDay.run(s, C, PowerSources.Extras.none(), d); // warm up
        }
        final int days = 100;
        final long t0 = System.nanoTime();
        for (int d = 20; d < 20 + days; d++)
        {
            PowerDay.run(s, C, PowerSources.Extras.none(), d);
        }
        final double ms = (System.nanoTime() - t0) / 1e6 / days;
        System.out.printf(java.util.Locale.ROOT, "[perf] power: 60 factions, 180 settlements, 120 treaties: %.3f ms a dawn%n", ms);
        assertEquals(60, s.power.size());
        assertTrue(ms < 25, "one dawn took " + ms + " ms");
    }

    @Test
    void realGuardsAndProvidersEnterTheHostAndTheirPillar()
    {
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a", 10);
        final Nation b = nation(s, "b", 10);
        town(s, a, "a1", 30);
        town(s, b, "b1", 30);
        final double plain = PowerSources.host(s, C, W, PowerSources.Extras.none(), a, 1);
        final PowerSources.Extras guards = new PowerSources.Extras(Map.of("a1", 1.5), Map.of(), List.of(), (id, e) -> { });
        assertEquals(plain * 1.5, PowerSources.host(s, C, W, guards, a, 1), 1e-9, "one real colony with 1.5x guards");
        final PowerInputs.Provider broken = new PowerInputs.Provider()
        {
            public String id() { return "broken"; }
            public Pillar pillar() { return Pillar.MILITARY; }
            public boolean latent() { return false; }
            public double value(final String f) { throw new IllegalStateException("boom"); }
        };
        final PowerInputs.Provider ships = new PowerInputs.Provider()
        {
            public String id() { return "ships"; }
            public Pillar pillar() { return Pillar.MILITARY; }
            public boolean latent() { return false; }
            public double value(final String f) { return "a".equals(f) ? 10 : 0; }
        };
        final java.util.List<String> errors = new java.util.ArrayList<>();
        final List<PowerInputs.Faction> in = PowerSources.gather(s, C, W,
            new PowerSources.Extras(Map.of(), Map.of(), List.of(broken, ships), (id, e) -> errors.add(id)), 1);
        assertEquals(List.of("broken", "broken"), errors);
        assertEquals(10, in.get(0).get(new PowerInputs.Key(Pillar.MILITARY, false, "ext_ships")), 1e-12);
        final Map<String, PowerIndex.Result> res = PowerIndex.compute(in, List.of(), PowerIndex.Params.of(W));
        assertTrue(res.get("a").pillar(Pillar.MILITARY) > res.get("b").pillar(Pillar.MILITARY));
    }
}
