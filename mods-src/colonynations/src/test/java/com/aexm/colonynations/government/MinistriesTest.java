package com.aexm.colonynations.government;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Relation;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.sim.WorldSim;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Worked examples of docs/government/design.md section 16 (ministries drive the simulation). */
class MinistriesTest
{
    private static final Content C = TestContent.get();

    @AfterEach
    void reset()
    {
        Ministries.active = true;
    }

    private static Nation ai(final String government)
    {
        final Nation n = GovTestNations.ai(C, government);
        n.goal = null;
        n.goal2 = null;
        n.gov.leaderTraits.clear();
        return n;
    }

    /** The docs/02 hamlet (as EconomyTest): population 3, six level-1 buildings, strength 3. */
    private static Settlement hamlet()
    {
        final Settlement s = new Settlement();
        s.morale = 60;
        s.population = 3;
        for (final String b : List.of("townhall", "residence", "residence", "farmer", "builder", "lumberjack"))
        {
            s.buildings.add(new BuildingRecord(b, 1));
        }
        s.setStock(Resource.FOOD, 21);
        s.setStock(Resource.WOOD, 20);
        s.setStock(Resource.STONE, 20);
        s.setStock(Resource.GOODS, 6);
        return s;
    }

    /** A faction holding {@code towns} copies of the docs/02 hamlet, ids {@code <prefix>0..}. */
    private static Nation withTowns(final WorldState state, final String id, final int towns)
    {
        final Nation n = ai("monarchy");
        n.id = id;
        n.settlements.clear();
        for (int i = 0; i < towns; i++)
        {
            final Settlement s = hamlet();
            s.id = id + i;
            s.nation = id;
            state.settlements.put(s.id, s);
            n.settlements.add(s.id);
        }
        state.nations.put(n.id, n);
        return n;
    }

    // ------------------------------------------------------------------------------------------------ E

    @Test
    void aiMinisterSkillsAreFixedForTheSameMinisterAndStayInRange()
    {
        for (int i = 0; i < 200; i++)
        {
            final int[] a = Ministries.aiSkills(42L, Council.STEWARD, "Minister " + i);
            final int[] b = Ministries.aiSkills(42L, Council.STEWARD, "Minister " + i);
            assertArrayEquals(a, b);
            for (final int skill : a)
            {
                assertTrue(skill >= Ministries.SKILL_MIN && skill <= Ministries.SKILL_MAX, "skill " + skill);
            }
        }
        // E = 0.5 + (2p + s) / 297, so skills 15..75 give 0.5 + 45/297 = 0.65 .. 0.5 + 225/297 = 1.26.
        assertEquals(0.6515, Council.effectiveness(15, 15), 1e-4);
        assertEquals(1.2576, Council.effectiveness(75, 75), 1e-4);
        // Worked example: primary 60, secondary 40 -> 0.5 + 160 / 297 = 1.0387.
        assertEquals(1.0387, Council.effectiveness(60, 40), 1e-4);
    }

    @Test
    void closedSeatsCountOneVacantSeatsHalfAndWiseAddsATenth()
    {
        final Nation n = ai("monarchy");
        // Town Hall 1: no ministry is open, so every E is 1 and nothing changes.
        for (final String m : Council.MINISTRIES)
        {
            assertEquals(1.0, Ministries.aiEffectiveness(C, n, m, 1), 1e-9, m);
        }
        final String steward = n.gov.council.get(Council.STEWARD);
        assertNotNull(steward, "Governments.setUp names the whole council");
        final int[] skills = Ministries.aiSkills(n.gov.seed, Council.STEWARD, steward);
        final double base = Council.effectiveness(skills[0], skills[1]);
        assertEquals(base, Ministries.aiEffectiveness(C, n, Council.STEWARD, 2), 1e-9);
        n.gov.leaderTraits.add("wise");
        assertEquals(0.1, Ministries.seatBonus(C, n.gov), 1e-9);
        assertEquals(base + 0.1, Ministries.aiEffectiveness(C, n, Council.STEWARD, 2), 1e-9);
        n.gov.council.remove(Council.STEWARD);
        assertEquals(Council.VACANT, Ministries.aiEffectiveness(C, n, Council.STEWARD, 2), 1e-9);
    }

    @Test
    void aPlayersSeatsUseTheSeatHolderOrCountHalfWhenVacant()
    {
        final Nation n = GovTestNations.player(C, "monarchy");
        // Town Hall 3 opens the steward (level 2) and the envoy (level 3).
        Ministries.updatePlayer(n, new Delegation.Context(3, Set.of(Council.STEWARD), true, Map.of(Council.STEWARD, 1.2)));
        assertEquals(1.2, Ministries.e(n.gov, Council.STEWARD), 1e-9);
        assertEquals(0.5, Ministries.e(n.gov, Council.ENVOY), 1e-9, "open and vacant");
        assertEquals(1.0, Ministries.e(n.gov, Council.MARSHAL), 1e-9, "opens at level 4");
        // Envoy E 0.5: Influence 0.3 x (0.5 - 1) = -0.15 a day.
        assertEquals(-0.15, Ministries.effect(n.gov, "influence"), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ needs

    @Test
    void stewardNeedIsTheFamineShareOrTheMeanFoodNeed()
    {
        final WorldState state = new WorldState();
        final Nation n = withTowns(state, "a", 2);
        state.settlement("a0").lastNeed.put(Resource.FOOD.id(), 0.4);
        state.settlement("a1").lastNeed.put(Resource.FOOD.id(), 0.2);
        Ministries.Need need = Ministries.need(state, C, n, Council.STEWARD, 0);
        assertEquals("food", need.reason());
        assertEquals(0.3, need.value(), 1e-9, "(0.4 + 0.2) / 2");
        state.settlement("a1").famineDays = 3;
        need = Ministries.need(state, C, n, Council.STEWARD, 0);
        assertEquals("famine", need.reason());
        assertEquals(0.5, need.value(), 1e-9, "one town of two is starving");
    }

    @Test
    void worksNeedIsTheShareOfCrowdedTowns()
    {
        final WorldState state = new WorldState();
        final Nation n = withTowns(state, "a", 2);
        final Settlement full = state.settlement("a0");
        full.population = (int) Math.ceil(Economy.housing(full, C));
        state.settlement("a1").population = 0;
        assertEquals(0.5, Ministries.need(state, C, n, Council.WORKS, 0).value(), 1e-9);
    }

    @Test
    void marshalNeedComesFromTheStrongestUnfriendlyNeighbour()
    {
        final WorldState state = new WorldState();
        final Nation a = withTowns(state, "a", 1);
        withTowns(state, "b", 1);
        final Relation r = state.relationOrCreate("a", "b");
        r.base = -20; // Cold: not a threat
        assertEquals(0, Ministries.need(state, C, a, Council.MARSHAL, 0).value(), 1e-9);
        r.base = -40; // Unfriendly, equal strength (3 each): 3 / 3 - 0.5 = 0.5
        assertEquals(0.5, Ministries.need(state, C, a, Council.MARSHAL, 0).value(), 1e-9);
        state.settlement("b0").population = 6; // strength 6: 6 / 3 - 0.5 = 1.5, capped at 1
        assertEquals(1.0, Ministries.need(state, C, a, Council.MARSHAL, 0).value(), 1e-9);
    }

    @Test
    void envoyNeedIsTheShareOfKnownFactionsWithoutATreaty()
    {
        final WorldState state = new WorldState();
        final Nation a = withTowns(state, "a", 1);
        withTowns(state, "b", 1);
        withTowns(state, "c", 1);
        state.relationOrCreate("a", "b");
        state.relationOrCreate("a", "c");
        assertEquals(1.0, Ministries.need(state, C, a, Council.ENVOY, 0).value(), 1e-9);
        final Treaty t = new Treaty();
        t.id = "t1";
        t.type = "trade_agreement";
        t.a = "a";
        t.b = "b";
        state.treaties.add(t);
        assertEquals(0.5, Ministries.need(state, C, a, Council.ENVOY, 0).value(), 1e-9);
    }

    @Test
    void spiritualNeedIsLowMoraleOrLowLegitimacyWhicheverIsWorse()
    {
        final WorldState state = new WorldState();
        final Nation n = withTowns(state, "a", 1);
        state.settlement("a0").morale = 40;
        n.gov.legitimacy = 40;
        // Morale: (60 - 40) / 40 = 0.5; Legitimacy: (50 - 40) / 50 = 0.2.
        Ministries.Need need = Ministries.need(state, C, n, Council.SPIRITUAL, 0);
        assertEquals("morale", need.reason());
        assertEquals(0.5, need.value(), 1e-9);
        state.settlement("a0").morale = 60;
        need = Ministries.need(state, C, n, Council.SPIRITUAL, 0);
        assertEquals("legitimacy", need.reason());
        assertEquals(0.2, need.value(), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ council

    @Test
    void leaderTraitsWeighTheirMinistries()
    {
        final Nation n = ai("monarchy");
        assertEquals(1.0, Ministries.leaderWeight(C, n.gov, Council.MARSHAL), 1e-9);
        n.gov.leaderTraits.add("brave");
        n.gov.leaderTraits.add("ambitious");
        // Brave marshal 1.3 x Ambitious marshal 1.1 = 1.43.
        assertEquals(1.43, Ministries.leaderWeight(C, n.gov, Council.MARSHAL), 1e-9);
        assertEquals(1.3, Ministries.leaderWeight(C, n.gov, Council.WORKS), 1e-9);
        assertEquals(1.0, Ministries.govWeight(C, n, Council.STEWARD), 1e-9, "no goals: weight 1");
    }

    @Test
    void scoreIsNeedTimesWeightsTimesEMinusCost()
    {
        final WorldState state = new WorldState();
        final Nation n = withTowns(state, "a", 2);
        state.settlement("a0").lastNeed.put(Resource.FOOD.id(), 0.4);
        state.settlement("a1").lastNeed.put(Resource.FOOD.id(), 0.4);
        state.settlement("a0").morale = 20;
        state.settlement("a1").morale = 20;
        n.gov.legitimacy = 80;
        final List<Ministries.Plan> plans = Ministries.plans(state, C, n, 5, 0);
        assertEquals(5, plans.size(), "Town Hall 5 opens all five ministries");
        final Ministries.Plan steward = plans.stream().filter(p -> p.ministry().equals(Council.STEWARD)).findFirst().orElseThrow();
        final Ministries.Plan spiritual = plans.stream().filter(p -> p.ministry().equals(Council.SPIRITUAL)).findFirst().orElseThrow();
        // Steward: need 0.4 x 1 x 1 x E_steward - 0 x 0.4.
        assertEquals(0.4 * steward.e(), steward.score(), 1e-9);
        // Spiritual: morale (60 - 20) / 40 = 1; cost 0.4 x steward need 0.4 = 0.16.
        assertEquals(1.0, spiritual.need().value(), 1e-9);
        assertEquals(0.16, spiritual.cost(), 1e-9);
        assertEquals(spiritual.e() - 0.16, spiritual.score(), 1e-9);
        // Envoy and marshal: no other faction, so no need and score 0.
        plans.stream().filter(p -> p.ministry().equals(Council.ENVOY) || p.ministry().equals(Council.MARSHAL))
            .forEach(p -> assertEquals(0, p.score(), 1e-9, p.ministry()));
    }

    @Test
    void arbitrationPicksTheBestScoreAndBreaksTiesByTheLeader()
    {
        final Ministries.Need need = new Ministries.Need("x", 0.5, "food");
        final Ministries.Plan a = new Ministries.Plan(Council.STEWARD, need, 1, 1.0, 1, 0, 0.5);
        final Ministries.Plan b = new Ministries.Plan(Council.WORKS, need, 1, 1.3, 1, 0, 0.5);
        final Ministries.Plan c = new Ministries.Plan(Council.ENVOY, need, 1, 1, 1, 0, 0.3);
        assertEquals(Council.WORKS, Ministries.arbitrate(List.of(a, b, c)).ministry(), "tie: the leader favours works");
        assertEquals(Council.STEWARD, Ministries.arbitrate(List.of(a, c)).ministry());
        assertNull(Ministries.arbitrate(List.of(new Ministries.Plan(Council.STEWARD, need, 1, 1, 1, 0, 0))), "nothing pressing");
    }

    @Test
    void theCouncilRecordsAChangeOfCourseOnce()
    {
        final WorldState state = new WorldState();
        final Nation n = withTowns(state, "a", 1);
        state.settlement("a0").population = 2; // below its housing: the Overseer of Works has nothing to do
        state.settlement("a0").famineDays = 2;
        final Ministries.Plan p = Ministries.council(state, C, n, 10, 5);
        assertNotNull(p);
        assertEquals(Council.STEWARD, n.gov.focus);
        assertEquals("famine", n.gov.focusReason);
        assertEquals(10, n.gov.focusDay);
        Ministries.council(state, C, n, 20, 5);
        assertEquals(1, n.history.stream().filter(e -> FactionEvent.COUNCIL.equals(e.type)).count(), "same course: no new entry");
        state.settlement("a0").famineDays = 0;
        Ministries.council(state, C, n, 30, 5);
        assertNull(n.gov.focus, "nothing pressing: no course");
        state.settlement("a0").famineDays = 2;
        Ministries.council(state, C, n, 40, 5);
        assertEquals(1, n.history.stream().filter(e -> FactionEvent.COUNCIL.equals(e.type)).count(), "a pause is not news");
    }

    @Test
    void councilsComeEveryTenDaysStaggeredByFaction()
    {
        final Nation n = ai("monarchy");
        int due = 0;
        for (long day = 0; day < 100; day++)
        {
            due += Ministries.councilDay(n, day) ? 1 : 0;
        }
        assertEquals(10, due);
    }

    // ------------------------------------------------------------------------------------------------ effects

    @Test
    void effectsFollowTheTable()
    {
        final GovState st = new GovState();
        st.effectiveness.putAll(Map.of(Council.STEWARD, 1.2, Council.WORKS, 0.8, Council.MARSHAL, 1.1, Council.ENVOY, 0.9, Council.SPIRITUAL, 1.25));
        assertEquals(0.02, Ministries.effect(st, "production"), 1e-9, "0.10 x 0.2");
        assertEquals(-0.04, Ministries.effect(st, "build"), 1e-9, "0.20 x -0.2");
        assertEquals(1.0, Ministries.effect(st, "morale"), 1e-9, "4 x 0.25");
        assertEquals(1.0, Ministries.effect(st, "legitimacy"), 1e-9);
        assertEquals(0.6, Ministries.effect(st, "warSupport"), 1e-9, "6 x 0.1");
        assertEquals(-0.03, Ministries.effect(st, "influence"), 1e-9, "0.3 x -0.1");
        st.focus = Council.WORKS;
        assertEquals(-0.04 + 0.25 * 0.8, Ministries.effect(st, "build"), 1e-9);
        st.focus = Council.SPIRITUAL;
        assertEquals(1.0 + 6 * 1.25, Ministries.effect(st, "morale"), 1e-9);
        assertEquals(0.05, Ministries.effect(st, "consumption"), 1e-9, "feasts cost the same whoever holds the seat");
        st.focus = Council.STEWARD;
        assertEquals(-0.05 * 1.2, Ministries.effect(st, "consumption"), 1e-9);
        st.focus = Council.MARSHAL;
        assertEquals(0.5 * 1.1, Ministries.effect(st, "defense"), 1e-9);
        Ministries.active = false;
        assertEquals(0, Ministries.effect(st, "defense"), 1e-9, "switched off in the config");
    }

    @Test
    void theEnvoyScalesProposals()
    {
        final GovState st = new GovState();
        assertEquals(1.0, Ministries.proposeMultiplier(st), 1e-9, "E 1 before the first update");
        st.effectiveness.put(Council.ENVOY, 1.2);
        assertEquals(1.1, Ministries.proposeMultiplier(st), 1e-9, "0.5 + 0.5 x 1.2");
        st.focus = Council.ENVOY;
        assertEquals(1.1 * 2.2, Ministries.proposeMultiplier(st), 1e-9, "x (1 + 1.2) under an envoy course");
    }

    @Test
    void aBetterOverseerOfWorksBuildsFaster()
    {
        final double fast = buildPoints(1.25);
        final double slow = buildPoints(0.75);
        // build 0.20 (E - 1) + 0.25 E under the works course: 0.05 + 0.3125 = +36.25% against -0.05 + 0.1875 = +13.75%,
        // so the better overseer gathers 1.3625 / 1.1375 = 1.198 times the build points.
        assertTrue(fast > slow, fast + " vs " + slow);
        assertEquals((1 + 0.05 + 0.25 * 1.25) / (1 - 0.05 + 0.25 * 0.75), fast / slow, 1e-6);
    }

    /** Build points one hamlet gathers in one simulated day with the given works E and a works course. */
    private static double buildPoints(final double works)
    {
        final WorldState state = new WorldState();
        final Nation n = withTowns(state, "a", 1);
        n.gov.effectiveness.put(Council.WORKS, works);
        n.gov.focus = Council.WORKS;
        final Settlement s = state.settlement("a0");
        s.building = "residence";
        s.buildProgress = 0;
        s.lastSimDay = 0;
        state.day = 1;
        WorldSim.catchUp(state, C, s, 10);
        return s.buildProgress;
    }
}
