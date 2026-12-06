package com.aexm.colonynations.faction;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GoalDef;
import com.aexm.colonynations.diplomacy.OpinionModifier;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Faction goals: selection, review, effects and the interaction matrix (docs/factions/design.md section 13). */
class GoalsTest
{
    private static final Goals.Settings CFG = Goals.Settings.defaults();
    private static final double EPS = 1e-9;

    private Content content;
    private WorldState st;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        st = new WorldState();
    }

    private Nation nation(final String id, final String government, final String climate, final String culture, final long seed)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = "Faction " + id;
        n.government = government;
        n.culture = culture;
        n.leaderName = "Leader " + id;
        n.leaderSeed = 7;
        n.gov = new GovState();
        n.gov.climate = climate;
        n.gov.seed = seed;
        st.nations.put(id, n);
        final Settlement s = new Settlement();
        s.id = id + "_cap";
        s.name = "Capital " + id;
        s.nation = id;
        s.population = 20;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(s.id);
        n.capital = s.id;
        st.settlements.put(s.id, s);
        return n;
    }

    /** Score without the seed jitter J, for checking a worked example. */
    private static double bare(final List<Goals.Score> scores, final String goal, final Nation n)
    {
        for (final Goals.Score s : scores)
        {
            if (s.goal().equals(goal))
            {
                return s.score() / Goals.jitter(Goals.seed(n), goal);
            }
        }
        throw new AssertionError("no score for " + goal);
    }

    // ------------------------------------------------------------------------------------------------ content

    @Test
    void elevenGoalsEveryGovernmentPursuesOneAndEveryWeightCitesItsBasis()
    {
        assertTrue(content.goals.size() >= 10, "spec 02: at least 10 goals");
        assertTrue(content.goalInteractions.size() >= 10, "spec 02 section 4.2: ten matrix rows");
        final Set<String> raised = new HashSet<>();
        for (final GoalDef g : content.goals.values())
        {
            for (final Map.Entry<String, Double> e : g.governments.entrySet())
            {
                assertTrue(content.governments.containsKey(e.getKey()), g.id + ": " + e.getKey());
                if (e.getValue() != 1.0)
                {
                    final String cite = g.basis.get(e.getKey());
                    assertNotNull(cite, g.id + "/" + e.getKey() + ": a weight other than 1 needs a Historical Basis source (spec 00 Rule 1)");
                    assertTrue(cite.matches("basis-[a-z_]+ [SG]\\d+(; basis-[a-z_]+ [SG]\\d+)*"), cite);
                }
                if (e.getValue() > 1.0)
                {
                    raised.add(e.getKey());
                }
            }
            for (final String t : g.terrain.keySet())
            {
                assertTrue(Goals.TERRAIN.contains(t), g.id + ": terrain " + t);
            }
            for (final String a : g.actions.keySet())
            {
                assertTrue(Goals.ACTIONS.contains(a), g.id + ": action " + a);
            }
            for (final String need : g.needs.keySet())
            {
                assertTrue(Goals.NEEDS.contains(need), g.id + ": need " + need);
            }
        }
        assertEquals(content.governments.keySet(), raised, "every government has a goal it pursues");
        assertTrue(content.problems.isEmpty(), content.problems.toString());
    }

    // ------------------------------------------------------------------------------------------------ worked examples

    @Test
    void workedExampleCoastalJarldomRaidsAndTrades()
    {
        final Nation n = nation("j", "jarldom", "cold", "northfolk", 11);
        final List<Goals.Score> s = Goals.scores(content, n, List.of("coastal"));
        assertEquals(2.0 * 1.1 * 1.15 * 1.15, bare(s, "raiding_and_tribute", n), EPS, "G 2.0 x cold 1.1 x coastal 1.15 x northfolk 1.15 = 2.9095");
        assertEquals(1.5 * 1.5, bare(s, "maritime_commerce", n), EPS, "G 1.5 x coastal 1.5 = 2.25");
        assertEquals(1.1 * 1.1, bare(s, "homeland_defense", n), EPS, "cold 1.1 x northfolk 1.1 = 1.21");
        final Goals.Change c = Goals.review(content, n, 0, List.of("coastal"), CFG);
        assertNotNull(c);
        assertEquals("raiding_and_tribute", n.goal);
        assertEquals("maritime_commerce", n.goal2);
        assertEquals(Goals.FOUNDED, c.reason());
        assertEquals(FactionEvent.GOAL, n.history.get(n.history.size() - 1).type);
    }

    @Test
    void anInlandJarldomTurnsToHomelandDefense()
    {
        final Nation n = nation("j", "jarldom", "cold", "northfolk", 11);
        final List<Goals.Score> s = Goals.scores(content, n, List.of("forest", "inland"));
        assertEquals(1.1 * 1.2 * 1.2 * 1.1, bare(s, "homeland_defense", n), EPS, "cold x forest x inland x northfolk = 1.7424");
        assertEquals(1.5 * 0.75, bare(s, "maritime_commerce", n), EPS, "G 1.5 x inland 0.75 = 1.125");
        Goals.review(content, n, 0, List.of("forest", "inland"), CFG);
        assertEquals("raiding_and_tribute", n.goal);
        assertEquals("homeland_defense", n.goal2);
    }

    @Test
    void workedExampleSapaEmpireProvisions()
    {
        final Nation n = nation("s", "sapa_empire", "highland", "valeborn", 23);
        n.gov.traits = new ArrayList<>(List.of("agrarian", "bureaucratic"));
        n.gov.leaderTraits = new ArrayList<>(List.of("wise"));
        n.personalities = new ArrayList<>(List.of("peaceful"));
        final List<String> terrain = List.of("mountain", "inland");
        final List<Goals.Score> s = Goals.scores(content, n, terrain);
        assertEquals(2.0 * 1.15 * 1.1 * 1.15 * 1.15 * 1.4 * 1.3 * 1.1, bare(s, "provisioning_and_infrastructure", n), EPS, "6.6985");
        assertEquals(1.15 * 1.2 * 1.2 * 1.15, bare(s, "homeland_defense", n), EPS, "1.9044");
        assertEquals(2.0 * 0.9 * 1.1 * 0.8, bare(s, "territorial_expansion", n), EPS, "1.584: a peaceful mountain empire expands less");
        Goals.review(content, n, 0, terrain, CFG);
        assertEquals("provisioning_and_infrastructure", n.goal);
        assertEquals("homeland_defense", n.goal2);
    }

    @Test
    void workedExampleMerchantRepublicTrades()
    {
        final Nation n = nation("v", "merchant_republic", "maritime", "jadecourt", 5);
        n.gov.traits = new ArrayList<>(List.of("mercantile"));
        n.gov.leaderTraits = new ArrayList<>(List.of("cunning"));
        n.personalities = new ArrayList<>(List.of("mercantile", "scholarly"));
        final List<String> terrain = List.of("coastal", "riverine");
        final List<Goals.Score> s = Goals.scores(content, n, terrain);
        assertEquals(2.0 * 1.3 * 1.5 * 1.15 * 1.1 * 1.1 * 1.4 * 1.4, bare(s, "maritime_commerce", n), EPS, "10.6366");
        assertEquals(1.5 * 1.05 * 1.1 * 1.5, bare(s, "civic_prestige", n), EPS, "2.5988");
        Goals.review(content, n, 0, terrain, CFG);
        assertEquals("maritime_commerce", n.goal);
        assertEquals("civic_prestige", n.goal2);
    }

    // ------------------------------------------------------------------------------------------------ determinism, review

    @Test
    void goalSelectionIsDeterministicForASeed()
    {
        final Nation a = nation("a", "polis", "temperate", "valeborn", 99);
        final Nation b = nation("b", "polis", "temperate", "valeborn", 99);
        final List<Goals.Score> sa = Goals.scores(content, a, List.of("plains"));
        final List<Goals.Score> sb = Goals.scores(content, b, List.of("plains"));
        for (int i = 0; i < sa.size(); i++)
        {
            assertEquals(sa.get(i).goal(), sb.get(i).goal());
            assertEquals(sa.get(i).score(), sb.get(i).score(), 0.0);
        }
        Goals.review(content, a, 0, List.of("plains"), CFG);
        Goals.review(content, b, 0, List.of("plains"), CFG);
        assertEquals(a.goal, b.goal);
        assertEquals(a.goal2, b.goal2);
        for (long seed = 1; seed < 200; seed++)
        {
            final double j = Goals.jitter(seed, "hegemony");
            assertTrue(j >= 0.95 && j < 1.05, "J in [0.95, 1.05): " + j);
        }
        assertNotEquals(Goals.jitter(1, "hegemony"), Goals.jitter(2, "hegemony"));
    }

    @Test
    void hysteresisKeepsTheCurrentGoalUnlessTheBestBeatsItBy15Percent()
    {
        final List<Goals.Score> close = List.of(new Goals.Score("x", 1.14, List.of()), new Goals.Score("y", 1.0, List.of()));
        assertEquals("y", Goals.pick(close, "y", null, 0.15), "1.14 < 1.0 x 1.15: keep");
        final List<Goals.Score> far = List.of(new Goals.Score("x", 1.16, List.of()), new Goals.Score("y", 1.0, List.of()));
        assertEquals("x", Goals.pick(far, "y", null, 0.15), "1.16 > 1.15: switch");
        assertEquals("x", Goals.pick(close, null, null, 0.15), "no current goal: the best");
        assertEquals("y", Goals.pick(close, null, "x", 0.15), "the secondary excludes the primary");
    }

    @Test
    void reviewsComeEvery30DaysAndANewLeaderOrGovernmentForcesANewChoice()
    {
        final Nation n = nation("j", "jarldom", "cold", "northfolk", 11);
        final List<String> coast = List.of("coastal");
        assertNotNull(Goals.review(content, n, 0, coast, CFG));
        assertNull(Goals.review(content, n, 10, coast, CFG), "not due before day 30");
        assertEquals(0, n.goalDay);
        assertNull(Goals.review(content, n, 30, coast, CFG), "due, but the same goals: no change");
        assertEquals(30, n.goalDay);

        // A weaker goal held from before stays at a review (hysteresis) ...
        n.goal = "homeland_defense";
        n.goal2 = "maritime_commerce";
        final Goals.Change kept = Goals.review(content, n, 60, coast, CFG);
        assertNotNull(kept, "raiding 2.91 beats homeland 1.21 by far more than 15%");
        assertEquals(Goals.REVIEW, kept.reason());
        assertEquals("raiding_and_tribute", n.goal);

        // ... but a new leader chooses from scratch.
        n.goal = "civic_prestige";
        n.leaderName = "New Jarl";
        n.leaderSeed = 8;
        final Goals.Change led = Goals.review(content, n, 61, coast, CFG);
        assertNotNull(led);
        assertEquals(Goals.LEADER, led.reason());
        assertEquals("raiding_and_tribute", n.goal);

        n.government = "merchant_republic";
        final Goals.Change gov = Goals.review(content, n, 62, coast, CFG);
        assertEquals(Goals.GOVERNMENT, gov.reason());
        assertEquals("maritime_commerce", n.goal);

        n.capital = "elsewhere";
        n.goal = "hegemony";
        final Goals.Change cap = Goals.review(content, n, 63, coast, CFG);
        assertEquals(Goals.CAPITAL, cap.reason());
    }

    @Test
    void playerFactionsHaveNoGoals()
    {
        final Nation p = nation("p", "monarchy", "temperate", "valeborn", 3);
        p.kind = NationKind.PLAYER;
        assertNull(Goals.review(content, p, 0, List.of(), CFG));
        assertNull(p.goal);
        assertEquals(1.0, Goals.action(content, p, "raid"));
    }

    // ------------------------------------------------------------------------------------------------ effects

    @Test
    void actionsFactorsAndNeedsBlendThePrimaryAndHalfTheSecondary()
    {
        final Nation n = nation("j", "jarldom", "cold", "northfolk", 11);
        n.goal = "raiding_and_tribute";
        n.goal2 = "maritime_commerce";
        assertEquals(2.0, Goals.action(content, n, "raid"), EPS, "raid 2.0 x (secondary 1)");
        assertEquals(0.8 * (1 + 0.6 * 0.5), Goals.action(content, n, "propose_trade"), EPS, "0.8 x (1 + (1.6 - 1) x 0.5) = 1.04");
        assertEquals(1 + 0.6 * 0.5, Goals.factor(content, n, "trade"), EPS, "trade: primary none, secondary 1.6 at half = 1.3");
        assertEquals(1.3, Goals.needWeights(content, n).get("defense"), EPS, "defense 1.3 from raiding; commerce has none");
        assertEquals(1 + 0.2 * 0.5, Goals.needWeights(content, n).get("production"), EPS, "production 1.2 from commerce, at half");
        assertEquals("raiding_and_tribute", Goals.driver(content, n, "raid"));
        assertNull(Goals.driver(content, n, "send_missionaries"));
    }

    @Test
    void reachFollowsTheFoundSettlementWeightWithin05And15()
    {
        final Nation n = nation("m", "military_order_state", "temperate", "valeborn", 1);
        n.goal = "territorial_expansion";
        n.goal2 = "faith_propagation";
        assertEquals(1.5, Goals.reach(content, n), EPS, "1.5 x 1.05 = 1.575, capped at 1.5");
        assertEquals("territorial_expansion", Goals.driver(content, n, "found_settlement"));
        n.goal = "self_sufficient_seclusion";
        n.goal2 = null;
        assertEquals(0.7, Goals.reach(content, n), EPS);
        assertNull(Goals.driver(content, n, "found_settlement"));
    }

    // ------------------------------------------------------------------------------------------------ interactions

    private void strength(final Nation n, final int population)
    {
        st.settlement(n.capital).population = population;
    }

    @Test
    void expansionAgainstDefenseIsAConflictScaledBySecondaryGoals()
    {
        final Nation x = nation("x", "sultanate", "arid", "sunreach", 1);
        final Nation y = nation("y", "clan_chiefdom", "cold", "northfolk", 2);
        x.goal = "territorial_expansion";
        y.goal = "homeland_defense";
        List<Goals.Match> m = Goals.interactions(st, content, x, y);
        assertEquals(1, m.size());
        assertEquals("expansion_vs_defense", m.get(0).def().id);
        assertEquals(-0.3, Goals.opinionPerDay(m), EPS);
        assertEquals(-2.0, Goals.treatyValue(st, content, x, y), EPS);
        assertEquals(-2.0, Goals.treatyValue(st, content, y, x), EPS, "either order");
        y.goal = "raiding_and_tribute";
        y.goal2 = "homeland_defense";
        strength(y, 20);
        m = Goals.interactions(st, content, x, y);
        assertEquals(-0.15, Goals.opinionPerDay(m), EPS, "defense is the secondary goal: weight 0.5");
    }

    @Test
    void raidersAndOverlordsPressOnlyWeakerNeighbours()
    {
        final Nation raider = nation("r", "jarldom", "cold", "northfolk", 1);
        final Nation weak = nation("w", "polis", "temperate", "valeborn", 2);
        raider.goal = "raiding_and_tribute";
        strength(raider, 40);
        strength(weak, 32);
        assertTrue(Goals.interactions(st, content, raider, weak).isEmpty(), "strength 16 > 0.75 x 20: not weaker");
        strength(weak, 20);
        final List<Goals.Match> m = Goals.interactions(st, content, raider, weak);
        assertEquals(1, m.size());
        assertEquals("raiding_weaker", m.get(0).def().id);
        assertEquals(m.size(), Goals.interactions(st, content, weak, raider).size(), "found from either side");
        raider.goal2 = "hegemony";
        assertEquals(-0.3 - 0.15 * 0.5, Goals.opinionPerDay(Goals.interactions(st, content, raider, weak)), EPS);
    }

    @Test
    void raidersTurnIncidentsBadMoreOftenAgainstTheWeak()
    {
        final Nation raider = nation("r", "jarldom", "cold", "northfolk", 1);
        final Nation other = nation("o", "polis", "temperate", "valeborn", 2);
        raider.goal = "raiding_and_tribute";
        strength(raider, 40);
        strength(other, 40);
        final double base = com.aexm.colonynations.diplomacy.AiDiplomacy.badChance(raider, other);
        assertEquals(base, com.aexm.colonynations.diplomacy.AiDiplomacy.raidChance(st, content, raider, other), EPS, "equal strength: no change");
        strength(other, 20);
        assertEquals(Math.max(0.2, Math.min(0.9, base * 2.0)), com.aexm.colonynations.diplomacy.AiDiplomacy.raidChance(st, content, raider, other), EPS,
            "weaker: base x raid weight 2.0, within 0.2 to 0.9");
        assertEquals(0.5 * 0.8, com.aexm.colonynations.diplomacy.AiDiplomacy.proposeChance(content, raider), EPS, "raiders propose less (0.8)");
        other.goal = "self_sufficient_seclusion";
        assertEquals(0.5 * 0.4, com.aexm.colonynations.diplomacy.AiDiplomacy.proposeChance(content, other), EPS, "seclusion: 0.4");
        other.goal = "maritime_commerce";
        assertEquals(0.5 * 1.6, com.aexm.colonynations.diplomacy.AiDiplomacy.proposeChance(content, other), EPS, "commerce: 1.6");
    }

    @Test
    void solutionsRaiseTreatyValueAndSeclusionLowersItForAnyone()
    {
        final Nation trader = nation("t", "merchant_republic", "maritime", "jadecourt", 1);
        final Nation miner = nation("m", "mining_free_town", "highland", "stonehold", 2);
        trader.goal = "maritime_commerce";
        miner.goal = "mineral_wealth";
        assertEquals(3.0, Goals.treatyValue(st, content, trader, miner), EPS);
        assertEquals(0.25, Goals.opinionPerDay(Goals.interactions(st, content, trader, miner)), EPS);
        final Nation recluse = nation("s", "shogunate", "temperate", "jadecourt", 3);
        recluse.goal = "self_sufficient_seclusion";
        assertEquals(-3.0, Goals.treatyValue(st, content, recluse, trader), EPS);
        assertEquals(0.0, Goals.opinionPerDay(Goals.interactions(st, content, recluse, trader)), EPS, "low friction unless pushed");
        final Nation faith = nation("f", "military_order_state", "cold", "valeborn", 4);
        faith.goal = "faith_propagation";
        assertTrue(Goals.interactions(st, content, faith, trader).isEmpty(), "other_religion waits for spec 07");
    }

    @Test
    void driftBuildsUpToTheCapAndFadesAwayWhenGoalsNoLongerMeet()
    {
        final Nation x = nation("x", "sultanate", "arid", "sunreach", 1);
        final Nation y = nation("y", "clan_chiefdom", "cold", "northfolk", 2);
        x.goal = "territorial_expansion";
        y.goal = "homeland_defense";
        final Relation r = st.relationOrCreate(x.id, y.id);
        for (int day = 0; day < 100; day++)
        {
            assertEquals(-0.3, Goals.drift(st, content, r, day, CFG), EPS);
        }
        final OpinionModifier m = r.modifiers.stream().filter(o -> Goals.MODIFIER.equals(o.reason)).findFirst().orElseThrow();
        assertEquals(-25.0, m.amount, EPS, "100 x -0.3 = -30, capped at -25");
        y.goal = "civic_prestige";
        for (int day = 100; day < 149; day++)
        {
            Goals.drift(st, content, r, day, CFG);
        }
        assertEquals(-0.5, m.amount, EPS, "49 days x 0.5 fade");
        Goals.drift(st, content, r, 149, CFG);
        assertTrue(r.modifiers.stream().noneMatch(o -> Goals.MODIFIER.equals(o.reason)), "removed at 0");
    }

    // ------------------------------------------------------------------------------------------------ terrain, save

    private static final Map<String, Set<String>> GROUND = Map.of("ocean", Set.of("minecraft:is_ocean"), "beach", Set.of("minecraft:is_beach"),
        "river", Set.of("minecraft:is_river"), "mountain", Set.of("minecraft:is_mountain"), "plains", Set.of("c:is_plains"),
        "forest", Set.of("minecraft:is_forest"), "desert", Set.of("c:is_desert"));

    private static List<Set<String>> samples(final String centre, final String near, final String far)
    {
        final List<Set<String>> out = new ArrayList<>();
        out.add(Set.of(centre));
        for (int i = 0; i < Terrain.POINTS; i++)
        {
            out.add(Set.of(near));
        }
        for (int i = 0; i < Terrain.POINTS; i++)
        {
            out.add(Set.of(far));
        }
        return out;
    }

    @Test
    void terrainProfileFromBiomeSamples()
    {
        assertEquals(17, Terrain.points(0, 0).size());
        assertArrayEquals(new int[] {Terrain.FAR, 0}, Terrain.points(0, 0).get(1 + Terrain.POINTS));
        assertEquals(List.of("plains", "forest", "inland"), Terrain.classify(samples("c:is_plains", "c:is_plains", "minecraft:is_forest"), GROUND),
            "forest on 8 of 17 samples (0.47 >= 0.35) also counts");
        final List<Set<String>> few = samples("c:is_plains", "c:is_plains", "minecraft:is_forest");
        few.set(16, Set.of("c:is_plains"));
        few.set(15, Set.of("c:is_plains"));
        few.set(14, Set.of("c:is_plains"));
        assertEquals(List.of("plains", "inland"), Terrain.classify(few, GROUND), "forest on 5 of 17 (0.29): not enough");
        final List<Set<String>> coast = samples("minecraft:is_forest", "minecraft:is_forest", "minecraft:is_forest");
        coast.set(12, Set.of("minecraft:is_beach"));
        coast.set(3, Set.of("minecraft:is_river"));
        assertEquals(List.of("coastal", "riverine", "forest"), Terrain.classify(coast, GROUND));
        assertEquals(List.of("coastal", "island", "plains"), Terrain.classify(samples("c:is_plains", "minecraft:is_beach", "minecraft:is_ocean"), GROUND));
        assertTrue(Terrain.classify(List.of(), GROUND).isEmpty());
    }

    @Test
    void goalsAndTerrainSurviveASave()
    {
        final Nation n = nation("j", "jarldom", "cold", "northfolk", 11);
        st.settlement(n.capital).terrain = new ArrayList<>(List.of("coastal"));
        Goals.review(content, n, 3, Goals.terrainOf(st, n), CFG);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(st), w -> { });
        final Nation b = back.nation("j");
        assertEquals("raiding_and_tribute", b.goal);
        assertEquals("maritime_commerce", b.goal2);
        assertEquals(3, b.goalDay);
        assertEquals(n.goalBasis, b.goalBasis);
        assertEquals(Goals.FOUNDED, b.goalReason);
        assertEquals(n.goalScores, b.goalScores);
        assertEquals(List.of("coastal"), back.settlement(n.capital).terrain);
    }
}
