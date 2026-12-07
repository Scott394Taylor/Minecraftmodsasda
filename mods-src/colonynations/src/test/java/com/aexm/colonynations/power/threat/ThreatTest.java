package com.aexm.colonynations.power.threat;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.PowerDay;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.PowerSources;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.war.Demand;
import com.aexm.colonynations.war.Grievance;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Balance of Power Phase 2, threat (spec 04 section 2.2; docs/power/design.md section 11). */
class ThreatTest
{
    private static final Content C = TestContent.get();
    private static final ThreatDef D = C.threat();

    /**
     * Spec 04 section 2.2: "a strong but distant faction is less threatening than a weaker neighbor with expansionist
     * intent" (design section 11.3). A has BoP 50.
     */
    @Test
    void workedExampleAStrongDistantFactionThreatensLessThanAWeakerExpansionistNeighbour()
    {
        // B1: estimated BoP 80, far away (proximity 0.02), mobilized military 85, a maritime trader, trust 60, opinion +10
        final Threat.Intent i1 = Threat.intent(D, new Threat.Facts(false, List.of(new Threat.Goal("maritime_commerce", 1, false)), 0, 0, 0,
            60, 10, false, 0));
        assertEquals(0, i1.value(), 1e-12);
        final Threat.Terms t1 = new Threat.Terms(Threat.powerRatio(50, 80), 0.02, Threat.offense(D, 85, 0), i1.value());
        assertEquals(80.0 / 130, t1.power(), 1e-12);
        assertEquals(0.765, t1.offense(), 1e-12);
        // 0.30 x 0.61538 + 0.25 x 0.02 + 0.20 x 0.765 + 0.25 x 0 = 0.34262
        assertEquals(0.34262, Threat.score(D, t1), 1e-5);
        // B2: estimated BoP 40, next door (proximity 0.70), mobilized 45, Territorial Expansion, trust 40, opinion -20
        final Threat.Intent i2 = Threat.intent(D, new Threat.Facts(false, List.of(new Threat.Goal("territorial_expansion", 1, false)), 0, 0, 0,
            40, -20, false, 0));
        // 0.5 (goal) + 0.3 x 10/50 (distrust) + 0.3 x 20/100 (opinion) = 0.62
        assertEquals(0.62, i2.value(), 1e-12);
        assertEquals(List.of("goal:territorial_expansion", "distrust"), i2.reasons());
        final Threat.Terms t2 = new Threat.Terms(Threat.powerRatio(50, 40), 0.70, Threat.offense(D, 45, 0), i2.value());
        // 0.30 x 0.44444 + 0.25 x 0.70 + 0.20 x 0.405 + 0.25 x 0.62 = 0.54433
        assertEquals(0.54433, Threat.score(D, t2), 1e-5);
        assertTrue(Threat.score(D, t2) > Threat.score(D, t1));
        assertEquals(1, Threat.level(D, 0, Threat.score(D, t2)), "the neighbour is a significant threat");
        assertEquals(0, Threat.level(D, 0, Threat.score(D, t1)), "the distant power is not");
    }

    @Test
    void intentCountsEachHostileSign()
    {
        // at war: intent 1 whatever else
        final Threat.Intent war = Threat.intent(D, new Threat.Facts(true, List.of(), 0, 0, 0, 90, 50, false, 0));
        assertEquals(1, war.value(), 1e-12);
        assertEquals(List.of("at_war"), war.reasons());
        // raiding counts 0.6 against a weaker observer, 0.2 otherwise; a secondary goal counts half
        assertEquals(0.6, Threat.intent(D, facts(new Threat.Goal("raiding_and_tribute", 1, true))).value(), 1e-12);
        assertEquals(0.2, Threat.intent(D, facts(new Threat.Goal("raiding_and_tribute", 1, false))).value(), 1e-12);
        assertEquals(0.25, Threat.intent(D, facts(new Threat.Goal("territorial_expansion", 0.5, false))).value(), 1e-12);
        // past aggression is capped: 3 wars on you 0.6, 5 on others 0.2; grievances 0.3; an ultimatum 0.4; capped at 1
        final Threat.Intent many = Threat.intent(D, new Threat.Facts(false, List.of(), 3, 5, 9, 50, 0, false, 0));
        assertEquals(1.0, many.value(), 1e-12, "0.6 + 0.2 + 0.3 = 1.1, capped at 1");
        assertEquals(List.of("wars_on_you", "wars_on_others", "grievance"), many.reasons());
        assertEquals(0.4, Threat.intent(D, new Threat.Facts(false, List.of(), 0, 0, 0, 50, 0, true, 0)).value(), 1e-12);
        // trust 0 and opinion -100: 0.3 + 0.3
        final Threat.Intent hate = Threat.intent(D, new Threat.Facts(false, List.of(), 0, 0, 0, 0, -100, false, 0));
        assertEquals(0.6, hate.value(), 1e-12);
        assertEquals(List.of("distrust", "hostile_opinion"), hate.reasons());
        // nothing hostile
        assertEquals(0, Threat.intent(D, Threat.Facts.none()).value(), 1e-12);
        // religion: Religion Phase 5a ships intent.religion 0.10 (religion design 8.2), times min(1, friction f)
        assertEquals(0.10, Threat.intent(D, new Threat.Facts(false, List.of(), 0, 0, 0, 50, 0, false, 1)).value(), 1e-12);
        assertEquals(0.10, Threat.intent(D, new Threat.Facts(false, List.of(), 0, 0, 0, 50, 0, false, 1.5)).value(), 1e-12);
        assertEquals(0.04, Threat.intent(D, new Threat.Facts(false, List.of(), 0, 0, 0, 50, 0, false, 0.4)).value(), 1e-12);
    }

    private static Threat.Facts facts(final Threat.Goal g)
    {
        return new Threat.Facts(false, List.of(g), 0, 0, 0, 50, 0, false, 0);
    }

    @Test
    void levelsKeepTheirPlaceWithinTheHysteresis()
    {
        assertEquals(0, Threat.level(D, 0, 0.449));
        assertEquals(1, Threat.level(D, 0, 0.45));
        assertEquals(2, Threat.level(D, 0, 0.65));
        assertEquals(2, Threat.level(D, 2, 0.63), "severe holds down to 0.62");
        assertEquals(1, Threat.level(D, 2, 0.61));
        assertEquals(1, Threat.level(D, 1, 0.43), "significant holds down to 0.42");
        assertEquals(0, Threat.level(D, 1, 0.41));
        assertEquals(0, Threat.level(D, 2, 0.30), "a big fall drops both levels");
        assertEquals(0.5, Threat.powerRatio(0, 0), 1e-12);
        assertEquals(0.5, Threat.powerRatio(40, 40), 1e-12);
        assertEquals(0, Threat.offense(D, Double.NaN, 0), 1e-12);
        assertEquals(0.1, Threat.offense(D, 0, 4), 1e-12);
    }

    // ------------------------------------------------------------------------------------------------ the daily run

    private static Nation nation(final WorldState s, final String id, final int population, final int x)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.government = "monarchy";
        n.culture = "nordic";
        n.gov = new GovState();
        n.gov.influence = 20;
        s.nations.put(id, n);
        final Settlement t = new Settlement();
        t.id = id + "1";
        t.nation = id;
        t.name = t.id;
        t.tier = SettlementTier.VILLAGE;
        t.population = population;
        t.x = x;
        t.z = 0;
        s.settlements.put(t.id, t);
        n.settlements.add(t.id);
        n.capital = t.id;
        return n;
    }

    private static void meet(final WorldState s, final Nation a, final Nation b)
    {
        s.relationOrCreate(a.id, b.id);
        a.knownBy.add(b.id);
        b.knownBy.add(a.id);
    }

    @Test
    void theDailyRunSavesThreatsAndReportsLevelChanges()
    {
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a", 40, 0);
        final Nation b = nation(s, "b", 60, 300);       // a close neighbour
        final Nation far = nation(s, "far", 90, 30000); // strong but far
        nation(s, "stranger", 50, 600);                 // nobody has met it
        meet(s, a, b);
        meet(s, a, far);
        PowerDay.run(s, C, PowerSources.Extras.none(), 10);
        assertTrue(ThreatDay.run(s, C, null, ThreatDay.Spies.NONE, 10).isEmpty(), "no events on the first run");
        final ThreatRecord ab = s.threats.get(ThreatRecord.key("a", "b"));
        final ThreatRecord af = s.threats.get(ThreatRecord.key("a", "far"));
        assertNotNull(ab);
        assertNotNull(af);
        assertFalse(s.threats.containsKey(ThreatRecord.key("a", "stranger")), "no threat from a faction never met");
        assertEquals("envoys", ab.intel);
        assertEquals(0.20, ab.band, 1e-12);
        // fallback proximity (territory off): 0.30 x exp(-(300/16)/40) for b, about 0 for a capital 30,000 blocks away
        assertEquals(0.30 * Math.exp(-300.0 / 16 / 40), ab.proximity, 1e-4);
        assertTrue(af.proximity < 1e-6);
        assertTrue(ab.threat > af.threat, "the neighbour threatens more than the far power: " + ab.threat + " vs " + af.threat);
        // b turns hostile: at war with a. The next run reports a level change for (a, b) and (b, a)
        final War w = new War();
        w.id = "w1";
        w.attacker = "b";
        w.defender = "a";
        w.startDay = 11;
        s.wars.add(w);
        final List<ThreatDay.Crossing> crossings = ThreatDay.run(s, C, (x, y) -> 0.9, ThreatDay.Spies.NONE, 11);
        final ThreatRecord ab2 = s.threats.get(ThreatRecord.key("a", "b"));
        assertEquals(1, ab2.intent, 1e-12);
        assertEquals(List.of("at_war"), ab2.reasons);
        assertTrue(ab2.level >= 1, "at war and next door: " + ab2.threat);
        assertTrue(crossings.stream().anyMatch(c -> c.observer().equals("a") && c.source().equals("b") && c.oldLevel() == ab.level
            && c.newLevel() == ab2.level), crossings.toString());
        // records survive a save round trip
        final WorldState back = WorldStateJson.read(WorldStateJson.write(s), m -> { });
        assertEquals(ab2.threat, back.threats.get(ThreatRecord.key("a", "b")).threat, 1e-12);
        assertEquals(ab2.reasons, back.threats.get(ThreatRecord.key("a", "b")).reasons);
        // ThreatDay.of lists an observer's threats, highest first
        final List<ThreatRecord> list = ThreatDay.of(s, "a");
        assertEquals("b", list.get(0).source);
    }

    @Test
    void aPlayerFactionSeesGoalsOnlyAfterDealingWithThem()
    {
        final WorldState s = new WorldState();
        final Nation p = nation(s, "p", 40, 0);
        p.kind = NationKind.PLAYER;
        p.members.put("uuid-1", com.aexm.colonynations.faction.FactionRank.SOVEREIGN);
        final Nation b = nation(s, "b", 40, 200);
        b.goal = "territorial_expansion";
        s.relationOrCreate(p.id, b.id);
        Diplomacy.learn(b, "uuid-1", Diplomacy.MET);
        PowerDay.run(s, C, PowerSources.Extras.none(), 5);
        final ThreatDay.World w = new ThreatDay.World(s, C, 5);
        assertEquals(0, ThreatDay.pair(w, null, ThreatDay.Spies.NONE, p, b).intent, 1e-12, "goal unknown while only met");
        Diplomacy.learn(b, "uuid-1", Diplomacy.DEALT);
        final ThreatRecord dealt = ThreatDay.pair(new ThreatDay.World(s, C, 5), null, ThreatDay.Spies.NONE, p, b);
        assertEquals(0.5, dealt.intent, 1e-12);
        assertEquals(List.of("goal:territorial_expansion"), dealt.reasons);
        // an AI observer reads the goal at once
        final Nation ai = nation(s, "ai", 40, 400);
        s.relationOrCreate(ai.id, b.id);
        PowerDay.run(s, C, PowerSources.Extras.none(), 6);
        assertEquals(0.5, ThreatDay.pair(new ThreatDay.World(s, C, 6), null, ThreatDay.Spies.NONE, ai, b).intent, 1e-12);
    }

    @Test
    void grievancesUltimatumsAndPastWarsComeFromTheWorld()
    {
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a", 40, 0);
        final Nation b = nation(s, "b", 40, 100);
        nation(s, "c", 40, 900);
        meet(s, a, b);
        s.grievances.add(new Grievance("a", "b", "border_dispute", 1, 200));
        s.grievances.add(new Grievance("a", "b", "insult", 1, 5)); // expired by day 50
        s.demands.add(new Demand("d1", "b", "a", "border_dispute", "conquest", "cede", 49, 52));
        final War old = new War();
        old.id = "w0";
        old.attacker = "b";
        old.defender = "c";
        old.startDay = 20;
        old.endDay = 30;
        s.wars.add(old);
        final Relation r = s.relation("a", "b");
        r.trust = 50;
        PowerDay.run(s, C, PowerSources.Extras.none(), 50);
        final ThreatRecord t = ThreatDay.pair(new ThreatDay.World(s, C, 50), null, ThreatDay.Spies.NONE, a, b);
        // 0.1 (one live grievance) + 0.4 (open ultimatum) + 0.1 (one war on others in 100 days)
        assertEquals(0.6, t.intent, 1e-9);
        assertEquals(List.of("wars_on_others", "grievance", "ultimatum"), t.reasons);
    }

    /** Design section 11.4: every pair of 60 factions each dawn. */
    @Test
    void sixtyFactionsCostLittle()
    {
        final WorldState s = new WorldState();
        final java.util.SplittableRandom rnd = new java.util.SplittableRandom(9);
        for (int i = 0; i < 60; i++)
        {
            final Nation n = nation(s, "f" + i, 10 + rnd.nextInt(90), rnd.nextInt(20000));
            n.goal = rnd.nextBoolean() ? "territorial_expansion" : "maritime_commerce";
        }
        for (int i = 0; i < 60; i++)
        {
            for (int j = i + 1; j < 60; j++)
            {
                if (rnd.nextInt(3) == 0)
                {
                    meet(s, s.nation("f" + i), s.nation("f" + j));
                }
            }
        }
        PowerDay.run(s, C, PowerSources.Extras.none(), 1);
        for (int d = 1; d < 10; d++)
        {
            ThreatDay.run(s, C, null, ThreatDay.Spies.NONE, d); // warm up
        }
        final int days = 50;
        final long t0 = System.nanoTime();
        for (int d = 10; d < 10 + days; d++)
        {
            ThreatDay.run(s, C, null, ThreatDay.Spies.NONE, d);
        }
        final double ms = (System.nanoTime() - t0) / 1e6 / days;
        long pairs = 0;
        for (final Nation a : s.nations.values())
        {
            for (final Nation b : s.nations.values())
            {
                if (a != b && ThreatDay.knows(s, a, b))
                {
                    pairs++;
                }
            }
        }
        System.out.printf(java.util.Locale.ROOT, "[perf] threat: 60 factions, %d known pairs, %d saved: %.3f ms a dawn%n", pairs, s.threats.size(), ms);
        assertTrue(ms < 50, "one dawn took " + ms + " ms");
        for (final PowerRecord r : s.power.values())
        {
            assertTrue(r.day >= 0);
        }
    }
}
