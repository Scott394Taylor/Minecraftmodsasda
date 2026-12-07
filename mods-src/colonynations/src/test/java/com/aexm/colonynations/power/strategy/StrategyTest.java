package com.aexm.colonynations.power.strategy;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.StrategyWeightsDef;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.power.PowerDay;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.PowerSources;
import com.aexm.colonynations.power.threat.ThreatDay;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Balance of Power Phase 3a, strategy choice (spec 04 section 3; docs/power/design.md section 12). */
class StrategyTest
{
    private static final Content C = TestContent.get();
    private static final ThreatDef.StrategySettings S = C.threat().strategy;

    private static Nation gov(final String government, final List<String> traits, final List<String> leader)
    {
        final Nation n = new Nation();
        n.id = government;
        n.government = government;
        n.gov = new GovState();
        n.gov.traits.addAll(traits);
        n.gov.leaderTraits.addAll(leader);
        return n;
    }

    /**
     * Design section 12.2, worked example: A (Clan Chiefdom, BoP 15) next to B (estimated BoP 70, proximity 0.7, mobilized
     * offense 0.8, hostile intent 0.6). Spec 04 test: "a weak faction bandwagons or seeks a protector".
     */
    @Test
    void workedExampleAWeakFactionSeeksAProtectorOrBandwagons()
    {
        final double r = 70.0 / 85;
        final double t = 0.30 * r + 0.25 * 0.7 + 0.20 * 0.8 + 0.25 * 0.6;
        assertEquals(0.732059, t, 1e-6);
        final double w = Strategies.weakness(S, r);
        assertEquals((r - 0.75) / 0.15, w, 1e-12);
        assertEquals(0.490196, w, 1e-6);
        final Nation a = gov("clan_chiefdom", List.of(), List.of());
        // with an ally: Balance 0.732059 x 0.509804 x 1.0 x 1.5 = 0.559810 beats Bandwagon 0.732059 x 0.490196 x 0.85 x 1.5 = 0.457537
        final Map<Strategy, Double> with = Strategies.scores(C, S, a, Strategies.fits(S, situation(t, r, 15, 70, true)), Strategies.candidates(true));
        assertEquals(0.559810, with.get(Strategy.BALANCE), 1e-6);
        assertEquals(0.457537, with.get(Strategy.BANDWAGON), 1e-6);
        assertEquals(0.329412, with.get(Strategy.ACCOMMODATE), 1e-6, "0.823529 x (1 - 0.6), weight 1");
        assertEquals(0.219618, with.get(Strategy.SECLUSION), 1e-6, "0.732059 x 0.3");
        assertEquals(0, with.get(Strategy.BUCK_PASS), 1e-12, "nobody closer feels the threat");
        assertEquals(0, with.get(Strategy.OPPORTUNIST), 1e-12, "B is not distracted");
        assertEquals(0, with.get(Strategy.HEGEMONIC), 1e-12, "A is far weaker");
        assertEquals(Strategy.BALANCE, Strategies.best(with), "seeks a protector");
        // alone: Balance falls to 0.6 of it (0.335886) and Bandwagon wins
        final Map<Strategy, Double> alone = Strategies.scores(C, S, a, Strategies.fits(S, situation(t, r, 15, 70, false)), Strategies.candidates(true));
        assertEquals(0.335886, alone.get(Strategy.BALANCE), 1e-6);
        assertEquals(Strategy.BANDWAGON, Strategies.best(alone));
    }

    private static Strategies.Situation situation(final double t, final double r, final double own, final double perceived, final boolean partners)
    {
        return new Strategies.Situation(t, true, r, 0.7, 0.6, own, perceived, 0, partners, false);
    }

    @Test
    void fitsFollowTheFormulas()
    {
        // an equal neighbour at war elsewhere: opportunist = proximity x distraction x clamp(2 (1 - r))
        final Strategies.Situation x = new Strategies.Situation(0.5, true, 0.4, 0.6, 0.2, 50, 40, 1, false, true);
        final EnumMap<Strategy, Double> f = Strategies.fits(S, x);
        assertEquals(0.6 * 1 * 1, f.get(Strategy.OPPORTUNIST), 1e-12, "2 x 0.6 = 1.2, capped at 1");
        assertEquals(0.5 * (1 - 0.6), f.get(Strategy.BUCK_PASS), 1e-12, "someone closer is exposed");
        assertEquals(0.5 * 1 * 0.6, f.get(Strategy.BALANCE), 1e-12, "not weak, no partner: 0.6");
        assertEquals(0.4 * 0.8, f.get(Strategy.ACCOMMODATE), 1e-12);
        assertEquals(0, f.get(Strategy.HEGEMONIC), 1e-12, "50 / 40 = 1.25 x, below 1.5 x");
        // superiority: 1.5 x starts, 3 x is full
        assertEquals(0, Strategies.superiority(S, 30, 20), 1e-12);
        assertEquals(0.5, Strategies.superiority(S, 45, 20), 1e-12);
        assertEquals(1, Strategies.superiority(S, 60, 20), 1e-12);
        assertEquals(1, Strategies.superiority(S, 10, 0), 1e-12);
        assertEquals(0, Strategies.superiority(S, 0, 10), 1e-12);
        // a low own BoP also pulls toward Bandwagon (half weight): own 10 -> 0.75 x 0.5 = 0.375 > weakness 0
        assertEquals(0.75, Strategies.lowBop(S, 10), 1e-12);
        final Strategies.Situation poor = new Strategies.Situation(0.6, true, 0.5, 1.0, 0.5, 10, 10, 0, false, false);
        assertEquals(0.6 * 0.375 * 1.0, Strategies.fits(S, poor).get(Strategy.BANDWAGON), 1e-12);
        // advantage: 1 while at least as strong, 0 when overwhelmed
        assertEquals(1, Strategies.advantage(0.5), 1e-12);
        assertEquals(0, Strategies.advantage(1), 1e-12);
        // NaN never leaks
        final Strategies.Situation nan = new Strategies.Situation(Double.NaN, true, Double.NaN, 0.5, 0.5, 10, 10, 0, false, false);
        for (final double v : Strategies.fits(S, nan).values())
        {
            assertFalse(Double.isNaN(v));
        }
    }

    @Test
    void everyGovernmentHasWeightsWithABasisOrAnUnverifiedNote()
    {
        assertEquals(13, C.governments.size());
        for (final String g : C.governments.keySet())
        {
            final StrategyWeightsDef d = C.strategyWeights.get(g);
            assertNotNull(d, "strategy_weights/" + g + ".json");
            for (final Map.Entry<String, Double> e : d.weights.entrySet())
            {
                assertNotNull(Strategy.of(e.getKey()), g + ": " + e.getKey());
                final List<String> basis = d.basis.get(e.getKey());
                assertTrue(basis != null && !basis.isEmpty(), g + "." + e.getKey() + " has no Historical Basis citation");
            }
            if (d.weights.isEmpty())
            {
                assertTrue(d.note != null && d.note.contains("UNVERIFIED"), g + ": no weights and no UNVERIFIED note");
            }
            assertEquals(1.0, d.weight(Strategy.BUCK_PASS.id()), 1e-12, "no government favours Buck-pass (design 12.3)");
        }
        assertTrue(C.strategyWeights.get("mining_free_town").weights.isEmpty());
        assertEquals(2.0, C.strategyWeights.get("monarchy").weight("hegemonic"), 1e-12);
        assertEquals(2.0, C.strategyWeights.get("shogunate").weight("seclusion"), 1e-12);
        assertEquals(2.0, C.strategyWeights.get("merchant_republic").weight("accommodate"), 1e-12);
        assertEquals(1.0, Strategies.weight(C, gov("mining_free_town", List.of(), List.of()), Strategy.HEGEMONIC), 1e-12);
        assertEquals(1.0, Strategies.weight(C, null, Strategy.HEGEMONIC), 1e-12);
    }

    @Test
    void traitsShiftWeightsAndLeaderTraitsStayWithinBounds()
    {
        assertEquals(1.3, Strategies.multiplier(C, S, gov("monarchy", List.of("militaristic"), List.of()), Strategy.BALANCE), 1e-12);
        assertEquals(1.2, Strategies.multiplier(C, S, gov("monarchy", List.of(), List.of("wise")), Strategy.BALANCE), 1e-12);
        // leader traits 1.3 (ambitious) x 1.3 (cruel) = 1.69, kept at 1.6; the government trait (expansionist 1.3) is outside the bound
        assertEquals(1.6, Strategies.multiplier(C, S, gov("monarchy", List.of(), List.of("ambitious", "cruel")), Strategy.OPPORTUNIST), 1e-12);
        assertEquals(1.3 * 1.6, Strategies.multiplier(C, S, gov("monarchy", List.of("expansionist"), List.of("ambitious", "cruel")),
            Strategy.OPPORTUNIST), 1e-12);
        // a leader trait listed as a government trait counts nothing (kind mismatch), and so does an unknown trait
        assertEquals(1.0, Strategies.multiplier(C, S, gov("monarchy", List.of("cruel", "no_such_trait"), List.of()), Strategy.OPPORTUNIST), 1e-12);
        assertEquals(1.0, Strategies.multiplier(C, S, new Nation(), Strategy.OPPORTUNIST), 1e-12);
    }

    @Test
    void hysteresisHoldsUnlessTheThreatChangesSharply()
    {
        final Map<Strategy, Double> scores = new EnumMap<>(Strategy.class);
        scores.put(Strategy.BALANCE, 0.50);
        scores.put(Strategy.BANDWAGON, 0.60);
        // held (day 20 of a choice made on day 10): keep Balance though Bandwagon scores 1.2 x
        assertEquals(Strategy.BALANCE, Strategies.keepOrSwitch(S, Strategy.BALANCE, 10, 0.70, scores, 0.72, 20));
        // the threat moved by 0.15 or more (here 0.20): switch at once
        assertEquals(Strategy.BANDWAGON, Strategies.keepOrSwitch(S, Strategy.BALANCE, 10, 0.70, scores, 0.50, 20));
        // after the hold (30 days): switch when the best scores at least 1.10 x the current
        assertEquals(Strategy.BANDWAGON, Strategies.keepOrSwitch(S, Strategy.BALANCE, 10, 0.70, scores, 0.72, 40));
        scores.put(Strategy.BANDWAGON, 0.54); // 1.08 x: below the margin
        assertEquals(Strategy.BALANCE, Strategies.keepOrSwitch(S, Strategy.BALANCE, 10, 0.70, scores, 0.72, 40));
        // the current strategy is no longer a candidate: take the best
        scores.remove(Strategy.BALANCE);
        assertEquals(Strategy.BANDWAGON, Strategies.keepOrSwitch(S, Strategy.BALANCE, 10, 0.70, scores, 0.72, 20));
        // nothing before: the best
        assertEquals(Strategy.BANDWAGON, Strategies.keepOrSwitch(S, null, 10, 0.70, scores, 0.72, 20));
        assertNull(Strategies.best(Map.of()));
        assertEquals(EnumSet.of(Strategy.OPPORTUNIST, Strategy.HEGEMONIC), Strategies.candidates(false));
        assertEquals(EnumSet.allOf(Strategy.class), Strategies.candidates(true));
    }

    // ------------------------------------------------------------------------------------------------ the daily run

    private static Nation nation(final WorldState s, final String id, final String government, final double bop)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.government = government;
        n.culture = "nordic";
        n.gov = new GovState();
        s.nations.put(id, n);
        final PowerRecord p = new PowerRecord();
        p.day = 1;
        p.bop = bop;
        s.power.put(id, p);
        return n;
    }

    private static ThreatRecord threat(final String observer, final String source, final double threat, final int level, final double power,
                                       final double proximity, final double intent, final double perceived)
    {
        final ThreatRecord r = new ThreatRecord();
        r.observer = observer;
        r.source = source;
        r.threat = threat;
        r.level = level;
        r.power = power;
        r.proximity = proximity;
        r.offense = 0.8;
        r.intent = intent;
        r.perceivedBop = perceived;
        r.intel = "envoys";
        return r;
    }

    private static List<StrategyDay.Change> run(final WorldState s, final long day, final ThreatRecord... records)
    {
        final Map<String, List<ThreatRecord>> all = new LinkedHashMap<>();
        for (final ThreatRecord r : records)
        {
            all.computeIfAbsent(r.observer, k -> new ArrayList<>()).add(r);
        }
        return StrategyDay.run(s, C, new ThreatDay.Result(List.of(), all, new ThreatDay.World(s, C, day)), day);
    }

    private static Treaty treaty(final WorldState s, final String type, final String a, final String b)
    {
        final Treaty t = new Treaty();
        t.id = type + a + b;
        t.type = type;
        t.a = a;
        t.b = b;
        t.signedDay = 0;
        s.treaties.add(t);
        return t;
    }

    /** The worked example through the daily run: choice, no events on the first run, hysteresis, a change, an end, the save. */
    @Test
    void theDailyRunChoosesHoldsSwitchesAndEnds()
    {
        final WorldState s = new WorldState();
        nation(s, "a", "clan_chiefdom", 15);
        nation(s, "b", "monarchy", 70);
        nation(s, "c", "polis", 30);
        final double r = 70.0 / 85;
        final double t = 0.30 * r + 0.25 * 0.7 + 0.20 * 0.8 + 0.25 * 0.6;
        assertTrue(run(s, 10, threat("a", "b", t, 2, r, 0.7, 0.6, 70)).isEmpty(), "no events on the very first run");
        StrategyRecord rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertNotNull(rec);
        assertEquals("bandwagon", rec.strategy, "alone, A bandwagons");
        assertEquals(10, rec.sinceDay);
        assertEquals(0.4575, rec.score, 1e-4);
        assertEquals(10, s.strategiesDay);
        // day 20: an alliance with c makes Balance best (0.5598 vs 0.4575, 1.22 x) but the 30-day hold keeps Bandwagon
        treaty(s, "alliance", "a", "c");
        assertTrue(run(s, 20, threat("a", "b", t, 2, r, 0.7, 0.6, 70)).isEmpty());
        rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertEquals("bandwagon", rec.strategy);
        assertEquals(0.5598, rec.scores.get("balance"), 1e-4);
        // day 41: the hold is over, Balance takes over and is reported; A seeks a protector (Balance while very weak)
        final List<StrategyDay.Change> ch = run(s, 41, threat("a", "b", t, 2, r, 0.7, 0.6, 70));
        assertEquals(1, ch.size(), ch.toString());
        assertEquals(Strategy.BANDWAGON, ch.get(0).oldStrategy());
        assertEquals(Strategy.BALANCE, ch.get(0).newStrategy());
        rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertTrue(rec.protector);
        assertEquals(41, rec.sinceDay);
        assertEquals(t, rec.threatAtChoice, 1e-12);
        // the save keeps it
        final WorldState back = WorldStateJson.read(WorldStateJson.write(s), m -> { });
        assertEquals("balance", back.strategies.get(StrategyRecord.key("a", "b")).strategy);
        assertTrue(back.strategies.get(StrategyRecord.key("a", "b")).protector);
        assertEquals(41, back.strategiesDay);
        // day 42: b is no longer a threat or an opportunity: the strategy ends and is reported
        final List<StrategyDay.Change> end = run(s, 42, threat("a", "b", 0.2, 0, 0.5, 0.1, 0, 50));
        assertEquals(1, end.size());
        assertNull(end.get(0).newStrategy());
        assertTrue(s.strategies.isEmpty());
        // a player faction never gets a strategy (it decides for itself)
        s.nation("a").kind = com.aexm.colonynations.nation.NationKind.PLAYER;
        run(s, 43, threat("a", "b", t, 2, r, 0.7, 0.6, 70));
        assertTrue(s.strategies.isEmpty());
    }

    /** Spec 04 test: "Honor-bound factions never break treaties to change strategy". */
    @Test
    void anHonourBoundFactionNeverBreaksATreatyToChangeStrategy()
    {
        // A is overwhelmed (r = 200/215, weakness 1): Bandwagon is its best answer to B
        final double r = 200.0 / 215;
        final double t = 0.30 * r + 0.25 * 0.7 + 0.20 * 0.8 + 0.25 * 0.6;
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a", "clan_chiefdom", 15);
        nation(s, "b", "monarchy", 200);
        nation(s, "c", "polis", 30);
        treaty(s, "alliance", "a", "c");
        final War war = new War();
        war.id = "w1";
        war.attacker = "b";
        war.defender = "c";
        war.startDay = 5;
        s.wars.add(war);
        run(s, 10, threat("a", "b", t, 2, r, 0.7, 0.6, 200));
        assertEquals("bandwagon", s.strategies.get(StrategyRecord.key("a", "b")).strategy, "without honour, A sides with B against its own ally");
        // the same with the Honor-bound government trait: Bandwagon is blocked, A accommodates instead
        a.gov.traits.add("honor_bound");
        s.strategies.clear();
        run(s, 11, threat("a", "b", t, 2, r, 0.7, 0.6, 200));
        final StrategyRecord rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertEquals("accommodate", rec.strategy);
        assertEquals(List.of("bandwagon:honour"), rec.blocked);
        assertFalse(rec.scores.containsKey("bandwagon"));
        // and an honourable leader does the same
        a.gov.traits.clear();
        a.gov.leaderTraits.add("honorable");
        s.strategies.clear();
        run(s, 12, threat("a", "b", t, 2, r, 0.7, 0.6, 200));
        assertEquals("accommodate", s.strategies.get(StrategyRecord.key("a", "b")).strategy);
    }

    /** Reading D-P21: a strong faction eyes a weak neighbour (no threat) as an opportunity, unless a treaty binds an Honor-bound one. */
    @Test
    void opportunitiesNeedANeighbourAnEdgeAndNoTreatyForTheHonourBound()
    {
        final WorldState s = new WorldState();
        final Nation a = nation(s, "a", "monarchy", 90);
        nation(s, "b", "polis", 20);
        // b is no threat (level 0); 90 / 20 = 4.5 x: superiority 1; proximity 0.6: Hegemonic 0.6 x 2.0 (monarchy) = 1.2
        run(s, 10, threat("a", "b", 0.2, 0, 20.0 / 110, 0.6, 0, 20));
        StrategyRecord rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertEquals("hegemonic", rec.strategy);
        assertFalse(rec.threatPair);
        assertEquals(1.2, rec.score, 1e-9);
        assertEquals(List.of("opportunist", "hegemonic"), List.copyOf(rec.scores.keySet()), "only the two offensive strategies");
        // too far away (proximity below 0.30): nothing
        s.strategies.clear();
        run(s, 11, threat("a", "b", 0.2, 0, 20.0 / 110, 0.2, 0, 20));
        assertTrue(s.strategies.isEmpty());
        // close but no edge (equal power, not distracted): nothing
        s.power.get("a").bop = 20;
        run(s, 12, threat("a", "b", 0.2, 0, 0.5, 0.6, 0, 20));
        assertTrue(s.strategies.isEmpty());
        // an edge too small to act on: superiority 0.1 (33 / 20 = 1.65 x), 0.6 x 0.1 x 2.0 = 0.12 < 0.25
        s.power.get("a").bop = 33;
        run(s, 13, threat("a", "b", 0.2, 0, 20.0 / 53, 0.6, 0, 20));
        assertTrue(s.strategies.isEmpty());
        // strong again, but Honor-bound with a trade agreement with b: no offensive strategy toward a treaty partner
        s.power.get("a").bop = 90;
        a.gov.traits.add("honor_bound");
        treaty(s, "trade_agreement", "a", "b");
        run(s, 14, threat("a", "b", 0.2, 0, 20.0 / 110, 0.6, 0, 20));
        assertTrue(s.strategies.isEmpty());
        // a distracted neighbour (at war elsewhere) is an Opportunist target even without superiority
        a.gov.traits.clear();
        s.treaties.clear();
        s.power.get("a").bop = 25;
        nation(s, "c", "polis", 30);
        final War war = new War();
        war.id = "w1";
        war.attacker = "c";
        war.defender = "b";
        war.startDay = 1;
        s.wars.add(war);
        run(s, 15, threat("a", "b", 0.2, 0, 20.0 / 45, 0.6, 0, 20));
        rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertNotNull(rec);
        assertEquals("opportunist", rec.strategy);
        assertEquals(0.6, rec.score, 1e-9, "0.6 x 1 x clamp(2 x (1 - 0.444)) = 0.6, monarchy opportunist weight 1");
    }

    /** D-P40: the runaway factor, 0 below 1.5 x the strongest other faction, 1 from 2.5 x, off at runawayFrom 0. */
    @Test
    void theRunawayFactorGrowsFromOneAndAHalfToTwoAndAHalfTimes()
    {
        assertEquals(1.5, S.runawayFrom, 1e-9);
        assertEquals(2.5, S.runawayFull, 1e-9);
        assertEquals(0, Strategies.runaway(S, 59, 40), 1e-9, "1.475 x");
        assertEquals(0.5, Strategies.runaway(S, 80, 40), 1e-9, "2 x");
        assertEquals(1, Strategies.runaway(S, 120, 40), 1e-9, "3 x");
        assertEquals(1, Strategies.runaway(S, 10, 0), 1e-9, "nobody else has any power");
        assertEquals(0, Strategies.runaway(S, 0, 0), 1e-9);
        // Balance fit toward a leader that is no threat: the runaway factor alone, so the pull grows smoothly from 1.5 x
        assertEquals(0.6, Strategies.fits(S, new Strategies.Situation(0.4, false, 0.75, 0, 0, 30, 90, 0, false, false, 1.0)).get(Strategy.BALANCE),
            1e-9, "1.0 x (1 - 0) x 0.6");
        assertEquals(0.15, Strategies.fits(S, new Strategies.Situation(0.4, false, 0.75, 0, 0, 30, 90, 0, false, false, 0.25)).get(Strategy.BALANCE),
            1e-9, "0.25 x 0.6, not the threat 0.4");
        assertEquals(0, Strategies.fits(S, new Strategies.Situation(0.4, false, 0.75, 0, 0, 30, 90, 0, false, false)).get(Strategy.BALANCE),
            1e-9, "no runaway leader, no threat: no Balance");
        // toward a threat: the larger of the threat and the runaway factor
        assertEquals(0.3, Strategies.fits(S, new Strategies.Situation(0.5, true, 0.75, 0, 0, 30, 90, 0, false, false, 0.25)).get(Strategy.BALANCE),
            1e-9, "0.5 x 0.6");
        assertEquals(0.6, Strategies.fits(S, new Strategies.Situation(0.5, true, 0.75, 0, 0, 30, 90, 0, false, false, 1.0)).get(Strategy.BALANCE),
            1e-9, "1.0 x 0.6");
        final double from = S.runawayFrom;
        try
        {
            S.runawayFrom = 0;
            assertEquals(0, Strategies.runaway(S, 120, 40), 1e-9, "switched off");
        }
        finally
        {
            S.runawayFrom = from;
        }
    }

    /**
     * D-P40 (Scott 2026-12-07, spec 04 section 4 "A runaway leader (BoP far above others): Balancing coalition forms
     * against it"): a far-ahead faction draws Balance even when it is distant and peaceful, its balancers share it as a
     * common threat, and a pact between two of them makes a coalition.
     */
    @Test
    void aRunawayLeaderDrawsBalanceEvenWhenDistantAndPeaceful()
    {
        final WorldState s = new WorldState();
        nation(s, "a", "monarchy", 30);
        final Nation lead = nation(s, "b", "monarchy", 90);
        nation(s, "c", "monarchy", 30);
        // a and c each know b (90: 3 x the strongest other, runaway 1) and each other; b is distant (proximity 0) and
        // peaceful (intent 0): threat 0.30 x 0.75 = 0.225, low
        final ThreatRecord ab = threat("a", "b", 0.225, 0, 0.75, 0, 0, 90);
        final ThreatRecord ac = threat("a", "c", 0.15, 0, 0.5, 0, 0, 30);
        run(s, 10, ab, ac);
        StrategyRecord rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertNotNull(rec, "a balances against the runaway leader");
        assertEquals("balance", rec.strategy);
        assertFalse(rec.threatPair);
        assertEquals(1.0, rec.runaway, 1e-9);
        assertFalse(rec.protector, "power ratio 0.75: not very weak");
        assertEquals(List.of("balance"), List.copyOf(rec.scores.keySet()), "toward a leader that is no threat, Balance is the only candidate");
        assertEquals(1.5 * 1.0 * 0.6, rec.score, 1e-9, "monarchy weight 1.5 x runaway 1 x (1 - 0) x 0.6 (no partners)");
        assertNull(s.strategies.get(StrategyRecord.key("a", "c")), "an equal is neither a threat nor a runaway leader");
        // the save keeps the factor
        final WorldState back = WorldStateJson.read(WorldStateJson.write(s), m -> { });
        assertEquals(1.0, back.strategies.get(StrategyRecord.key("a", "b")).runaway, 1e-9);
        // only the target known: a stronger neighbour, not the leader of a field
        s.strategies.clear();
        run(s, 11, ab);
        assertTrue(s.strategies.isEmpty());
        // 1.4 x the next strongest: not far enough ahead
        s.power.get("c").bop = 64;
        run(s, 12, ab, threat("a", "c", 0.2, 0, 64.0 / 94, 0, 0, 64));
        assertTrue(s.strategies.isEmpty());
        // 2 x: runaway 0.5, Balance 1.5 x 0.5 x 0.6 = 0.45
        s.power.get("c").bop = 45;
        run(s, 13, ab, threat("a", "c", 0.2, 0, 45.0 / 75, 0, 0, 45));
        assertEquals(0.45, s.strategies.get(StrategyRecord.key("a", "b")).score, 1e-9);
        // a contact that also sees b as a runaway leader is a partner: x 1.0
        s.power.get("c").bop = 30;
        s.relationOrCreate("a", "c");
        run(s, 14, ab, ac, threat("c", "b", 0.225, 0, 0.75, 0, 0, 90), threat("c", "a", 0.15, 0, 0.5, 0, 0, 30));
        rec = s.strategies.get(StrategyRecord.key("a", "b"));
        assertEquals(1.5, rec.score, 1e-9, "1.5 x 1 x 1.0 with partners");
        assertEquals("balance", s.strategies.get(StrategyRecord.key("c", "b")).strategy);
        // both balance against b: they share it as a common threat (its threat to each, 0.225), so a pact is worth more
        assertEquals(0.225, StrategyEffects.sharedThreat(s, "a", "c"), 1e-9);
        assertEquals(0.225, StrategyEffects.sharedThreats(s).get(com.aexm.colonynations.diplomacy.Relation.key("a", "c")), 1e-9);
        assertEquals(0, StrategyEffects.sharedThreat(s, "a", "b"), 1e-9, "the leader shares nothing with its balancers");
        // they balance against the same faction, so a defensive pact or an alliance between them needs one standing tier
        // less (Cordial, Friendly); other treaties do not
        assertTrue(StrategyEffects.commonBalance(s, "a", "c"));
        assertFalse(StrategyEffects.commonBalance(s, "a", "b"));
        final com.aexm.colonynations.diplomacy.ProposalEvaluator.Context common = new com.aexm.colonynations.diplomacy.ProposalEvaluator.Context()
        {
            @Override
            public boolean hasTreaty(final String type)
            {
                return false;
            }

            @Override
            public boolean modLoaded(final String modId)
            {
                return true;
            }

            @Override
            public double neediest()
            {
                return 0;
            }

            @Override
            public boolean commonBalance()
            {
                return StrategyEffects.commonBalance(s, "a", "c");
            }
        };
        assertEquals(com.aexm.colonynations.diplomacy.Standing.CORDIAL,
            com.aexm.colonynations.diplomacy.ProposalEvaluator.required(C.treaties.get("defensive_pact"), C, common));
        assertEquals(com.aexm.colonynations.diplomacy.Standing.FRIENDLY,
            com.aexm.colonynations.diplomacy.ProposalEvaluator.required(C.treaties.get("alliance"), C, common));
        assertEquals(com.aexm.colonynations.diplomacy.Standing.NEUTRAL,
            com.aexm.colonynations.diplomacy.ProposalEvaluator.required(C.treaties.get("non_aggression"), C, common), "not a coalition treaty");
        // with a defensive pact between them, they form a coalition against b
        treaty(s, "defensive_pact", "a", "c");
        Coalitions.run(s, C, 14);
        assertEquals(1, Coalitions.against(s, "b").size());
        assertEquals(List.of("a", "c"), Coalitions.against(s, "b").get(0).members);
        // a strong peaceful player is balanced against the same way
        lead.kind = com.aexm.colonynations.nation.NationKind.PLAYER;
        run(s, 15, ab, ac);
        assertEquals("balance", s.strategies.get(StrategyRecord.key("a", "b")).strategy);
        // the rule switched off (runawayFrom 0): nothing toward a distant, peaceful leader
        final double from = S.runawayFrom;
        try
        {
            S.runawayFrom = 0;
            s.strategies.clear();
            run(s, 16, ab, ac);
            assertTrue(s.strategies.isEmpty());
        }
        finally
        {
            S.runawayFrom = from;
        }
    }

    /** Design section 12.5: every AI faction's pairs each dawn, after the threats, for 60 factions. */
    @Test
    void sixtyFactionsCostLittle()
    {
        final WorldState s = new WorldState();
        final java.util.SplittableRandom rnd = new java.util.SplittableRandom(9);
        final List<String> govs = new ArrayList<>(C.governments.keySet());
        for (int i = 0; i < 60; i++)
        {
            final Nation n = new Nation();
            n.id = "f" + i;
            n.name = n.id;
            n.government = govs.get(rnd.nextInt(govs.size()));
            n.culture = "nordic";
            n.gov = new GovState();
            n.gov.influence = 20;
            n.goal = rnd.nextBoolean() ? "territorial_expansion" : "maritime_commerce";
            s.nations.put(n.id, n);
            final Settlement t = new Settlement();
            t.id = n.id + "1";
            t.nation = n.id;
            t.name = t.id;
            t.tier = SettlementTier.VILLAGE;
            t.population = 10 + rnd.nextInt(90);
            t.x = rnd.nextInt(6000);
            t.z = 0;
            s.settlements.put(t.id, t);
            n.settlements.add(t.id);
            n.capital = t.id;
        }
        for (int i = 0; i < 60; i++)
        {
            for (int j = i + 1; j < 60; j++)
            {
                if (rnd.nextInt(3) == 0)
                {
                    final Nation a = s.nation("f" + i);
                    final Nation b = s.nation("f" + j);
                    s.relationOrCreate(a.id, b.id);
                    a.knownBy.add(b.id);
                    b.knownBy.add(a.id);
                }
            }
        }
        PowerDay.run(s, C, PowerSources.Extras.none(), 1);
        for (int d = 1; d < 10; d++)
        {
            StrategyDay.run(s, C, ThreatDay.runFull(s, C, null, ThreatDay.Spies.NONE, d), d); // warm up
        }
        final int days = 50;
        long strategyNanos = 0;
        for (int d = 10; d < 10 + days; d++)
        {
            final ThreatDay.Result res = ThreatDay.runFull(s, C, null, ThreatDay.Spies.NONE, d);
            final long t0 = System.nanoTime();
            StrategyDay.run(s, C, res, d);
            strategyNanos += System.nanoTime() - t0;
        }
        final double ms = strategyNanos / 1e6 / days;
        final Map<String, Integer> byStrategy = new java.util.TreeMap<>();
        for (final StrategyRecord r : s.strategies.values())
        {
            byStrategy.merge(r.strategy, 1, Integer::sum);
        }
        System.out.printf(java.util.Locale.ROOT, "[perf] strategy: 60 factions, %d pairs with a strategy %s: %.3f ms a dawn%n", s.strategies.size(),
            byStrategy, ms);
        assertTrue(ms < 20, "one dawn took " + ms + " ms");
    }
}
