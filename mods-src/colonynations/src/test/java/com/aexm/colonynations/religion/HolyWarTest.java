package com.aexm.colonynations.religion;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.government.Council;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.war.Wars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Religion Phase 5a part 2 (docs/religion/design.md sections 8.3, 9.4 and 21): the casus belli {@code holy_war}, the
 * player's state-religion reform and the Jarldom's conversion.
 */
class HolyWarTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = 300;
    private static final Religion.Settings ON = Religion.Settings.defaults().withCustoms(false);
    private static final String LATIN = "latin_christianity";
    private static final String ISLAM = "islam";
    private static final Predicate<Nation> SEATS = HolyWars::aiSeat;

    @AfterEach
    void reset()
    {
        Religion.reset();
    }

    private static Settlement town(final WorldState state, final Nation n, final String id, final int x)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.population = 20;
        s.dimension = "minecraft:overworld";
        s.x = x;
        s.z = 0;
        s.buildings.add(new BuildingRecord("townhall", 1));
        state.settlements.put(s.id, s);
        n.settlements.add(s.id);
        if (n.capital == null)
        {
            n.capital = s.id;
        }
        return s;
    }

    private static Nation faction(final WorldState state, final String id, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.culture = "valeborn";
        n.government = government;
        n.leaderName = "Ruler " + id;
        final CultureDef c = C.cultures.get(n.culture);
        Governments.setUp(n, C, c, "temperate", C.nameLists.get(c.names), 5L, 0, true);
        n.gov.traits.clear();
        n.gov.leaderTraits.clear();
        n.gov.influence = 100;
        n.treasury.put(Treasury.CURRENCY, 100.0);
        n.goal = null;
        n.goal2 = null;
        state.nations.put(id, n);
        return n;
    }

    /** Factions with one town each, every pair related, their state religions set by a religion day. */
    private static WorldState world(final String... idGov)
    {
        final WorldState state = new WorldState();
        state.day = DAY;
        for (int i = 0; i < idGov.length; i += 2)
        {
            town(state, faction(state, idGov[i], idGov[i + 1]), idGov[i] + "0", i * 1000);
        }
        for (int i = 0; i < idGov.length; i += 2)
        {
            for (int j = i + 2; j < idGov.length; j += 2)
            {
                state.relationOrCreate(idGov[i], idGov[j]);
            }
        }
        ReligionDay.run(state, C, ON, Map.of(), DAY);
        return state;
    }

    private static boolean holds(final WorldState state, final String holder, final String target, final long day)
    {
        return Wars.hasCasusBelli(state, holder, target, HolyWars.CB, day);
    }

    /** Sets a town's people: {@code share} of them in {@code tradition}, the rest in the holder's state religion. */
    private static void people(final WorldState state, final String settlement, final String tradition, final double share)
    {
        final Settlement s = state.settlement(settlement);
        final String home = state.religion.state(s.nation).religion;
        final ReligionRecord.Town t = state.religion.towns.computeIfAbsent(settlement, k -> new ReligionRecord.Town());
        t.people = 100;
        t.counts.clear();
        final int n = (int) Math.round(share * 100);
        t.counts.put(tradition, n);
        if (n < 100)
        {
            t.counts.merge(home, 100 - n, Integer::sum);
        }
    }

    // ------------------------------------------------------------------------------------------------ data (8.3)

    @Test
    void holyWarRowsAreTheDocumentedOnes()
    {
        final TraditionDef latin = C.traditions.get(LATIN);
        assertEquals(List.of("monarchy", "merchant_republic", "ecclesiastical_principality", "military_order_state"),
            List.copyOf(latin.holyWar.keySet()), "design 8.3: the mining free town was a target, not a holder (F53)");
        latin.holyWar.values().forEach(r -> assertNull(r.needs));
        assertEquals("basis-religion-latin_christianity F25 F26", latin.holyWar.get("monarchy").basis);
        final TraditionDef islam = C.traditions.get(ISLAM);
        assertEquals(List.of("sultanate"), List.copyOf(islam.holyWar.keySet()));
        assertEquals(HolyWars.SPIRITUAL_SEAT, islam.holyWar.get("sultanate").needs);
        assertEquals("basis-religion-islam F237 F242 F243", islam.holyWar.get("sultanate").basis);
        for (final TraditionDef t : C.traditions.values())
        {
            if (!t.id.equals(LATIN) && !t.id.equals(ISLAM))
            {
                assertTrue(t.holyWar.isEmpty(), t.id + ": none documented (design 8.3, F131, F148, F188, F189)");
            }
        }
        assertNotNull(C.casusBelli.get(HolyWars.CB));
        assertEquals(30, C.casusBelli.get(HolyWars.CB).days);
        assertTrue(C.casusBelli.get(HolyWars.CB).sources.isEmpty(), "granted by religion/HolyWars only");
    }

    // ------------------------------------------------------------------------------------------------ grounds (8.3)

    @Test
    void neverByReligionAlone()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        assertTrue(HolyWars.day(state, C, SEATS, DAY, true).isEmpty());
        assertFalse(holds(state, "mon", "sul", DAY), "differing religions alone give no casus belli (spec section 5)");
        assertFalse(holds(state, "sul", "mon", DAY));
    }

    @Test
    void anIncidentGrantsItBothWaysAndItLapsesAfterOneHundredTwentyDays()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        assertNotNull(FaithRelations.incident(state, FaithRelations.MISSION_REFUSED, "mon", "sul", "sul0", DAY));
        final List<HolyWars.Grant> grants = HolyWars.day(state, C, SEATS, DAY, true);
        assertEquals(2, grants.size(), "an incident counts both ways (D-R41)");
        assertEquals(new HolyWars.Grant("mon", "sul", HolyWars.Grounds.INCIDENT), grants.get(0));
        assertEquals(new HolyWars.Grant("sul", "mon", HolyWars.Grounds.INCIDENT), grants.get(1));
        assertTrue(holds(state, "mon", "sul", DAY));
        assertTrue(holds(state, "sul", "mon", DAY));
        // Renewed each day without a new grant.
        assertTrue(HolyWars.day(state, C, SEATS, DAY + 1, true).isEmpty());
        assertEquals(2, HolyWars.of(state, null, DAY + 1).size());
        assertEquals(DAY + 1 + 30, HolyWars.of(state, "mon", DAY + 1).get(0).until);
        // Day 119 after the incident still counts; day 120 does not, and the grievance goes that day.
        HolyWars.day(state, C, SEATS, DAY + 119, true);
        assertTrue(holds(state, "mon", "sul", DAY + 119));
        HolyWars.day(state, C, SEATS, DAY + 120, true);
        assertFalse(holds(state, "mon", "sul", DAY + 120));
        assertTrue(HolyWars.of(state, null, DAY).isEmpty(), "removed, not left to expire");
    }

    @Test
    void coReligionistsUnderTheTargetCountFromThirtyPercent()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        people(state, "sul0", LATIN, 0.29);
        HolyWars.day(state, C, SEATS, DAY, true);
        assertFalse(holds(state, "mon", "sul", DAY));
        people(state, "sul0", LATIN, 0.30);
        final List<HolyWars.Grant> grants = HolyWars.day(state, C, SEATS, DAY, true);
        assertEquals(List.of(new HolyWars.Grant("mon", "sul", HolyWars.Grounds.CO_RELIGIONISTS)), grants);
        assertFalse(holds(state, "sul", "mon", DAY), "no Muslims under the monarchy");
        people(state, "mon0", ISLAM, 0.5);
        HolyWars.day(state, C, SEATS, DAY, true);
        assertTrue(holds(state, "sul", "mon", DAY));
    }

    @Test
    void theSultanateNeedsItsSpiritualSeat()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        FaithRelations.incident(state, FaithRelations.FESTIVAL_DISPUTE_KIND, "mon", "sul", null, DAY);
        state.nation("sul").gov.council.remove(Council.SPIRITUAL);
        HolyWars.day(state, C, SEATS, DAY, true);
        assertTrue(holds(state, "mon", "sul", DAY), "the monarchy needs no seat");
        assertFalse(holds(state, "sul", "mon", DAY), "no chief mufti, no ruling (F237, F242)");
        state.nation("sul").gov.council.put(Council.SPIRITUAL, "Ebussuud");
        HolyWars.day(state, C, SEATS, DAY + 1, true);
        assertTrue(holds(state, "sul", "mon", DAY + 1));
        // A player Sultanate: the server says whether a citizen holds the seat.
        HolyWars.day(state, C, n -> false, DAY + 2, true);
        assertFalse(holds(state, "sul", "mon", DAY + 2));
    }

    @Test
    void noneWithinOneFaithOrForGovernmentsWithoutARow()
    {
        final WorldState state = world("mon", "monarchy", "rep", "merchant_republic", "jarl", "jarldom", "mft", "mining_free_town");
        for (final String other : List.of("rep", "jarl", "mft"))
        {
            FaithRelations.incident(state, FaithRelations.FESTIVAL_DISPUTE_KIND, "mon", other, null, DAY);
        }
        HolyWars.day(state, C, SEATS, DAY, true);
        assertFalse(holds(state, "mon", "rep", DAY), "one state religion: no holy war");
        assertTrue(holds(state, "mon", "jarl", DAY), "Latin monarchy against Norse jarldom with an incident");
        assertFalse(holds(state, "jarl", "mon", DAY), "Norse: none documented (F131)");
        assertFalse(holds(state, "mft", "mon", DAY), "the mining free town has no row");
        // A target with no relation: no holy war.
        state.relations.remove(com.aexm.colonynations.diplomacy.Relation.key("mon", "jarl"));
        HolyWars.day(state, C, SEATS, DAY + 1, true);
        assertFalse(holds(state, "mon", "jarl", DAY + 1));
    }

    @Test
    void offRemovesEveryHolyWar()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        FaithRelations.incident(state, FaithRelations.MISSION_REFUSED, "mon", "sul", "sul0", DAY);
        HolyWars.day(state, C, SEATS, DAY, true);
        assertEquals(2, HolyWars.of(state, null, DAY).size());
        // Another casus belli stays.
        Wars.addGrievance(state, C, "mon", "sul", "raid", DAY);
        HolyWars.settings = new HolyWars.Settings(false);
        assertTrue(HolyWars.day(state, C, SEATS, DAY + 1, true).isEmpty());
        assertTrue(HolyWars.of(state, null, DAY + 1).isEmpty());
        assertTrue(Wars.hasCasusBelli(state, "mon", "sul", "raid", DAY + 1));
        HolyWars.settings = HolyWars.Settings.defaults();
        HolyWars.day(state, C, SEATS, DAY + 2, true);
        assertEquals(2, HolyWars.of(state, null, DAY + 2).size());
        HolyWars.day(state, C, SEATS, DAY + 3, false);
        assertTrue(HolyWars.of(state, null, DAY + 3).isEmpty(), "Religion off: none held");
    }

    // ------------------------------------------------------------------------------------------------ reform (9.4)

    private static Nation player(final WorldState state, final String id)
    {
        final Nation n = state.nation(id);
        n.kind = NationKind.PLAYER;
        return n;
    }

    @Test
    void aDecreedReformRunsTwentyDaysThenChangesTheStateReligion()
    {
        final WorldState state = world("mon", "monarchy");
        final Nation n = player(state, "mon");
        final ReligionRecord.State st = state.religion.state("mon");
        n.gov.authority = 80;
        n.gov.legitimacy = 50;
        assertEquals(1.0, StateReligions.approval(C, n), "Authority 60 or more: a decree");
        final StateReligions.Result r = StateReligions.reform(C, n, st, ISLAM, DAY, 0.99);
        assertNull(r.failure());
        assertEquals(ReligionPolicies.Outcome.DECREED, r.outcome());
        assertEquals(40, n.gov.influence, 1e-9);
        assertEquals(ISLAM, st.reformTo);
        assertEquals(DAY + 20, st.reformEnd);
        assertEquals(StateReligions.Failure.PENDING, StateReligions.check(C, n, st, "norse", DAY + 1));
        assertEquals(FactionEvent.RELIGION, n.history.get(n.history.size() - 1).type);
        assertEquals(StateReligions.PROPOSED, n.history.get(n.history.size() - 1).b);
        // The transition's Stability term, in GovState.religion through the religion day.
        assertEquals(-20, StateReligions.transitionStability(st, DAY + 5));
        ReligionDay.run(state, C, ON, Map.of(), DAY + 5);
        assertEquals(LATIN, st.religion, "not yet");
        assertEquals(-20 + st.stability, n.gov.religion.get(ReligionDay.STABILITY), 1e-4);
        // Day 20: the change, Legitimacy -10, the policy reset, chosen.
        final ReligionDay.Result day = ReligionDay.run(state, C, ON, Map.of(), DAY + 20);
        assertEquals(List.of(new ReligionDay.Change("mon", LATIN, ISLAM)), day.changes());
        assertEquals(ISLAM, st.religion);
        assertTrue(st.chosen);
        assertNull(st.reformTo);
        assertEquals(0, StateReligions.transitionStability(st, DAY + 20));
        assertEquals(40, n.gov.legitimacy, 1e-9);
        assertEquals(Religion.defaultPolicy("monarchy"), st.policy);
        assertEquals(StateReligions.REFORMED, n.history.get(n.history.size() - 1).b);
        // It no longer follows the government.
        ReligionDay.run(state, C, ON, Map.of(), DAY + 21);
        assertEquals(ISLAM, st.religion);
    }

    @Test
    void aRejectedReformRefundsHalfAndWaitsThirtyDays()
    {
        final WorldState state = world("mon", "monarchy");
        final Nation n = player(state, "mon");
        final ReligionRecord.State st = state.religion.state("mon");
        n.gov.authority = 10;
        n.gov.legitimacy = 50;
        n.gov.stability = 50;
        assertEquals(0.5, StateReligions.approval(C, n), 1e-9, "the council's vote: 0.5 at Legitimacy and Stability 50");
        final StateReligions.Result r = StateReligions.reform(C, n, st, ISLAM, DAY, 0.7);
        assertEquals(ReligionPolicies.Outcome.REJECTED, r.outcome());
        assertFalse(r.passed());
        assertEquals(70, n.gov.influence, 1e-9, "60 paid, 30 back");
        assertNull(st.reformTo);
        assertEquals(StateReligions.Failure.COOLDOWN, StateReligions.check(C, n, st, ISLAM, DAY + 29));
        assertNull(StateReligions.check(C, n, st, ISLAM, DAY + 30));
        assertEquals(StateReligions.REJECTED, n.history.get(n.history.size() - 1).b);
        final StateReligions.Result yes = StateReligions.reform(C, n, st, ISLAM, DAY + 30, 0.3);
        assertEquals(ReligionPolicies.Outcome.ADOPTED, yes.outcome());
    }

    @Test
    void reformChecks()
    {
        final WorldState state = world("mon", "monarchy", "ai", "monarchy");
        final Nation n = player(state, "mon");
        final ReligionRecord.State st = state.religion.state("mon");
        assertEquals(StateReligions.Failure.NOT_PLAYER, StateReligions.check(C, state.nation("ai"), state.religion.state("ai"), ISLAM, DAY));
        assertEquals(StateReligions.Failure.ALREADY, StateReligions.check(C, n, st, LATIN, DAY));
        assertEquals(StateReligions.Failure.UNKNOWN, StateReligions.check(C, n, st, "zoroastrian", DAY));
        n.gov.influence = 59;
        assertEquals(StateReligions.Failure.INFLUENCE, StateReligions.check(C, n, st, ISLAM, DAY));
        n.gov.influence = 60;
        assertNull(StateReligions.check(C, n, st, ISLAM, DAY));
        StateReligions.settings = new StateReligions.Settings(false, true, 60);
        assertEquals(StateReligions.Failure.OFF, StateReligions.check(C, n, st, ISLAM, DAY));
    }

    @Test
    void aReformSwitchedOffIsDropped()
    {
        final WorldState state = world("mon", "monarchy");
        final Nation n = player(state, "mon");
        final ReligionRecord.State st = state.religion.state("mon");
        n.gov.authority = 80;
        StateReligions.reform(C, n, st, ISLAM, DAY, 0);
        StateReligions.settings = new StateReligions.Settings(false, true, 60);
        assertTrue(StateReligions.day(state, C, DAY + 1).isEmpty());
        assertNull(st.reformTo);
        assertEquals(LATIN, st.religion);
        assertEquals(StateReligions.ABANDONED, n.history.get(n.history.size() - 1).b);
    }

    // ------------------------------------------------------------------------------------------------ the Jarldom (9.4)

    @Test
    void theJarldomsChanceNeedsALatinNeighbourAndDoublesWithItsMission()
    {
        final WorldState state = world("jarl", "jarldom", "mon", "monarchy", "sul", "sultanate");
        final Nation j = state.nation("jarl");
        assertEquals(0.02, StateReligions.jarldomChance(state, j, DAY), 1e-12);
        final ReligionRecord.Mission m = new ReligionRecord.Mission();
        m.id = "m1";
        m.tradition = LATIN;
        m.faction = "mon";
        m.from = "mon0";
        m.target = "jarl0";
        m.start = DAY;
        m.end = DAY + 30;
        state.religion.missions.add(m);
        assertEquals(0.04, StateReligions.jarldomChance(state, j, DAY), 1e-12);
        state.relations.remove(com.aexm.colonynations.diplomacy.Relation.key("jarl", "mon"));
        assertEquals(0, StateReligions.jarldomChance(state, j, DAY), "no relation with a Latin faction: no chance");
    }

    @Test
    void theJarldomConvertsOnAReviewDayAndKeepsItsChoice()
    {
        final WorldState state = world("jarl", "jarldom", "mon", "monarchy");
        final Nation j = state.nation("jarl");
        final ReligionRecord.State st = state.religion.state("jarl");
        assertEquals("norse", st.religion);
        long when = -1;
        for (long d = DAY; d < DAY + 20000 && when < 0; d++)
        {
            final List<ReligionDay.Change> c = StateReligions.day(state, C, d);
            if (!c.isEmpty())
            {
                assertEquals(List.of(new ReligionDay.Change("jarl", "norse", LATIN)), c);
                assertTrue(Missions.reviewDay(j, d, Missions.settings), "only on its review day");
                when = d;
            }
        }
        assertTrue(when >= 0, "chance 0.02 on every review day");
        assertEquals(LATIN, st.religion);
        assertTrue(st.chosen);
        assertEquals(Religion.defaultPolicy("jarldom"), st.policy, "private old rites stay tolerated (F74)");
        assertEquals(StateReligions.CONVERTED, j.history.get(j.history.size() - 1).b);
        // Chosen: the religion day keeps it.
        ReligionDay.run(state, C, ON, Map.of(), when + 1);
        assertEquals(LATIN, st.religion);
        // Off, a player Jarldom, or a chosen one: none.
        st.religion = "norse";
        st.chosen = false;
        StateReligions.settings = new StateReligions.Settings(true, false, 60);
        for (long d = when + 1; d < when + 2000; d++)
        {
            assertTrue(StateReligions.day(state, C, d).isEmpty());
        }
    }

    // ------------------------------------------------------------------------------------------------ cost (Rule 5)

    @Test
    void sixtyFactionsCostLittle()
    {
        final String[] idGov = new String[120];
        for (int i = 0; i < 60; i++)
        {
            idGov[2 * i] = String.format(java.util.Locale.ROOT, "f%02d", i);
            idGov[2 * i + 1] = i % 2 == 0 ? "monarchy" : "sultanate";
        }
        final WorldState state = world(idGov);
        // 1,770 related pairs; 300 incidents; every Sultanate town 30% Latin.
        for (int k = 0; k < 300; k++)
        {
            FaithRelations.incident(state, FaithRelations.FESTIVAL_DISPUTE_KIND, idGov[2 * (k % 60)], idGov[2 * ((k * 7 + 1) % 60)], null, DAY);
        }
        for (int i = 1; i < 60; i += 2)
        {
            people(state, idGov[2 * i] + "0", LATIN, 0.3);
        }
        for (int d = 0; d < 20; d++)
        {
            HolyWars.day(state, C, SEATS, DAY + d, true);
        }
        final long t0 = System.nanoTime();
        final int runs = 50;
        for (int d = 0; d < runs; d++)
        {
            HolyWars.day(state, C, SEATS, DAY + 20 + d, true);
        }
        final double ms = (System.nanoTime() - t0) / 1e6 / runs;
        System.out.printf(java.util.Locale.ROOT, "[cost] HolyWars.day, 60 factions, %d holy wars: %.3f ms%n", HolyWars.of(state, null, DAY + 69).size(), ms);
        assertTrue(HolyWars.of(state, null, DAY + 69).size() >= 900, "every monarchy holds one against every sultanate");
        assertTrue(ms < 10, "hard limit 10 ms (budget 1 ms): " + ms);
    }

    // ------------------------------------------------------------------------------------------------ save

    @Test
    void theReformAndTheHolyWarsSurviveASave()
    {
        final WorldState state = world("mon", "monarchy", "sul", "sultanate");
        final Nation n = player(state, "mon");
        n.gov.authority = 80;
        StateReligions.reform(C, n, state.religion.state("mon"), ISLAM, DAY, 0);
        FaithRelations.incident(state, FaithRelations.MISSION_REFUSED, "mon", "sul", "sul0", DAY);
        HolyWars.day(state, C, SEATS, DAY, true);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), w -> { });
        final ReligionRecord.State st = back.religion.state("mon");
        assertEquals(ISLAM, st.reformTo);
        assertEquals(DAY, st.reformStart);
        assertEquals(DAY + 20, st.reformEnd);
        assertEquals(2, HolyWars.of(back, null, DAY).size());
        // A broken reform record is dropped on load.
        st.reformStart = -1;
        back.religion.repair();
        assertNull(st.reformTo);
    }
}
