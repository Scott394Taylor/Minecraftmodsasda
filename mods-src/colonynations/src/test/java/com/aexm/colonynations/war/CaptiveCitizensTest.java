package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government Phase 7 part 3 (design section 25): captives as real citizens, the pure rules and their worked examples. */
class CaptiveCitizensTest
{
    private static final Content C = TestContent.get();
    private static final long DAY = WarsTest.DAY;

    @AfterEach
    void switchesBack()
    {
        Captives.active = true;
        Captives.labourActive = true;
        CaptiveCitizens.active = true;
    }

    /** An AI faction whose capital is a real colony (id 7) of {@code population}. */
    private static Nation real(final WorldState state, final String id, final String government, final int population)
    {
        final Nation n = WarsTest.faction(state, id, 2, id.hashCode() % 1000 * 10);
        n.government = government;
        final Settlement cap = state.settlement(n.capital);
        cap.population = population;
        cap.state = SettlementState.REAL;
        cap.colonyId = 7;
        return n;
    }

    private static Map<Integer, CaptiveCitizens.Citizen> citizens(final int... ids)
    {
        final Map<Integer, CaptiveCitizens.Citizen> out = new LinkedHashMap<>();
        for (final int id : ids)
        {
            out.put(id, new CaptiveCitizens.Citizen(id, "u" + id, false));
        }
        return out;
    }

    @Test
    void theSiteIsTheCapitalWhenItIsARealColony()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        assertSame(state.settlement(a.capital), CaptiveCitizens.site(state, a));
        state.settlement(a.capital).state = SettlementState.ABSTRACT;
        assertNull(CaptiveCitizens.site(state, a), "an abstract capital houses nobody: captives stay a count");
        state.settlement(a.capital).state = SettlementState.REAL;
        state.settlement(a.capital).colonyId = -1;
        assertNull(CaptiveCitizens.site(state, a));
    }

    @Test
    void capacityByBeds()
    {
        // AI capital: floor(beds x 0.25); a player's colony: its free beds only; never more than are held.
        assertEquals(5, CaptiveCitizens.capacity(false, 20, 20, 9), "floor(20 x 0.25) = 5 of 9 held");
        assertEquals(3, CaptiveCitizens.capacity(false, 20, 20, 3), "3 held, all fit");
        assertEquals(2, CaptiveCitizens.capacity(false, 11, 0, 9), "floor(11 x 0.25) = floor(2.75) = 2");
        assertEquals(4, CaptiveCitizens.capacity(true, 20, 16, 9), "player: 20 beds - 16 free citizens = 4");
        assertEquals(0, CaptiveCitizens.capacity(true, 20, 21, 9), "a full player colony takes none");
        assertEquals(0, CaptiveCitizens.capacity(false, 20, 0, 0));
    }

    @Test
    void wantedNeedsTheSiteAndTheSwitches()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 20);
        final Settlement cap = state.settlement(a.capital);
        Captives.add(state, a.id, d.id, "w", 9, DAY);
        assertEquals(5, CaptiveCitizens.wanted(state, cap, 20, 20));
        assertEquals(0, CaptiveCitizens.wanted(state, state.settlement(a.settlements.get(1)), 20, 20), "only the capital");
        CaptiveCitizens.active = false;
        assertEquals(0, CaptiveCitizens.wanted(state, cap, 20, 20), "realCitizens off");
        CaptiveCitizens.active = true;
        Captives.active = false;
        assertEquals(0, CaptiveCitizens.wanted(state, cap, 20, 20), "captives off");
    }

    @Test
    void planBringsTheMissingFromTheLargestHomeFirst()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 10);
        final Nation e = real(state, "e", "monarchy", 10);
        Captives.add(state, a.id, d.id, "w1", 2, DAY);
        Captives.add(state, a.id, e.id, "w2", 4, DAY);
        final Settlement cap = state.settlement(a.capital);
        // Wanted 5 of 6 held: e (4) first, then 1 of d. At most 3 arrive per check.
        CaptiveCitizens.Plan p = CaptiveCitizens.plan(state, cap, citizens(1, 2, 3), 5, 3);
        assertEquals(List.of("e", "e", "e"), p.arrive());
        assertTrue(p.gone().isEmpty() && p.leave().isEmpty() && p.drop().isEmpty());
        CaptiveCitizens.add(state, cap, 4, "u4", a.id, "e", DAY);
        CaptiveCitizens.add(state, cap, 5, "u5", a.id, "e", DAY);
        CaptiveCitizens.add(state, cap, 6, "u6", a.id, "e", DAY);
        p = CaptiveCitizens.plan(state, cap, citizens(1, 2, 3, 4, 5, 6), 5, 3);
        assertEquals(List.of("e", "d"), p.arrive(), "the fourth of e, then one of d");
        assertEquals(3, CaptiveCitizens.count(state, cap.id));
        assertEquals(3, CaptiveCitizens.living(state, a.id));
        assertTrue(CaptiveCitizens.isCaptive(state, "u4"));
        assertFalse(CaptiveCitizens.isCaptive(state, "u1"));
    }

    @Test
    void whenTheCountFallsTheNewestLeave()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 10);
        Captives.add(state, a.id, d.id, "w1", 3, DAY);
        final Settlement cap = state.settlement(a.capital);
        CaptiveCitizens.add(state, cap, 4, "u4", a.id, d.id, DAY - 2);
        CaptiveCitizens.add(state, cap, 5, "u5", a.id, d.id, DAY - 1);
        CaptiveCitizens.add(state, cap, 6, "u6", a.id, d.id, DAY);
        // d ransoms 2: the count falls to 1, so the two newest citizens leave the colony.
        Captives.remove(state, a.id, d.id, 2);
        final CaptiveCitizens.Plan p = CaptiveCitizens.plan(state, cap, citizens(4, 5, 6), CaptiveCitizens.wanted(state, cap, 20, 17), 2);
        assertEquals(List.of(6, 5), p.leave().stream().map(m -> m.citizen).toList());
        assertTrue(p.arrive().isEmpty());
        // Everyone goes home: all leave, and the colony wants none.
        Captives.remove(state, a.id, d.id, 1);
        assertEquals(3, CaptiveCitizens.plan(state, cap, citizens(4, 5, 6), CaptiveCitizens.wanted(state, cap, 20, 17), 2).leave().size());
    }

    @Test
    void theRealWorldWins()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 10);
        Captives.add(state, a.id, d.id, "w1", 3, DAY);
        final Settlement cap = state.settlement(a.capital);
        CaptiveCitizens.add(state, cap, 4, "u4", a.id, d.id, DAY);
        CaptiveCitizens.add(state, cap, 5, "u5", a.id, d.id, DAY);
        CaptiveCitizens.add(state, cap, 6, "u6", a.id, d.id, DAY);
        // Citizen 4 died; citizen 5's id now belongs to a newcomer (MineColonies reuses ids); 6 is somehow a child.
        final Map<Integer, CaptiveCitizens.Citizen> now = citizens(1);
        now.put(5, new CaptiveCitizens.Citizen(5, "newcomer", false));
        now.put(6, new CaptiveCitizens.Citizen(6, "u6", true));
        final CaptiveCitizens.Plan p = CaptiveCitizens.plan(state, cap, now, 3, 2);
        assertEquals(List.of(4, 5), p.gone().stream().map(m -> m.citizen).toList(), "gone, by id or by UUID");
        assertEquals(List.of(6), p.drop().stream().map(m -> m.citizen).toList(), "a child is never captive");
        p.gone().forEach(m -> CaptiveCitizens.lost(state, m));
        p.drop().forEach(m -> CaptiveCitizens.unmark(state, m));
        assertEquals(1, Captives.held(state, a.id), "each gone captive is gone from the count; the child's mark only is dropped");
        assertEquals(0, CaptiveCitizens.count(state, cap.id));
        assertFalse(CaptiveCitizens.isCaptive(state, "newcomer"));
    }

    @Test
    void aCapitalThatMovedSendsItsCaptivesAway()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 10);
        Captives.add(state, a.id, d.id, "w1", 2, DAY);
        final Settlement old = state.settlement(a.capital);
        CaptiveCitizens.add(state, old, 4, "u4", a.id, d.id, DAY);
        a.capital = a.settlements.get(1);
        final CaptiveCitizens.Plan p = CaptiveCitizens.plan(state, old, citizens(4), CaptiveCitizens.wanted(state, old, 20, 19), 2);
        assertEquals(1, p.leave().size(), "no longer the site: they leave and arrive at the new capital once it is a real colony");
        assertEquals(2, Captives.held(state, a.id), "the count is unchanged");
    }

    @Test
    void manumittedCitizensStayFree()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 10);
        Captives.add(state, a.id, d.id, "w1", 3, DAY);
        final Settlement cap = state.settlement(a.capital);
        final Settlement other = state.settlement(a.settlements.get(1));
        final int otherBefore = other.population;
        CaptiveCitizens.add(state, cap, 4, "u4", a.id, d.id, DAY);
        CaptiveCitizens.add(state, cap, 5, "u5", a.id, d.id, DAY);
        // Jarldom manumission (S7): the two in the capital stay there, free; the third (a count) joins a simulated town.
        final Captives.News n = Captives.free(state, C, a, d.id, DAY);
        assertEquals(Captives.Kind.FREED, n.kind());
        assertEquals(3, n.count());
        assertEquals(0, CaptiveCitizens.count(state, cap.id), "the marks go, the citizens stay");
        assertEquals(22, cap.population, "20 + the 2 who live there");
        assertEquals(otherBefore + 1, other.population, "the third joins the largest simulated town");
        assertEquals(0, Captives.held(state, a.id));
    }

    @Test
    void orphanMarksAreDroppedWithoutTouchingTheCount()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 10);
        Captives.add(state, a.id, d.id, "w1", 2, DAY);
        final Settlement cap = state.settlement(a.capital);
        CaptiveCitizens.add(state, cap, 4, "u4", a.id, d.id, DAY);
        assertEquals(0, CaptiveCitizens.dropOrphans(state));
        cap.state = SettlementState.RUIN;
        assertEquals(1, CaptiveCitizens.dropOrphans(state));
        assertEquals(2, Captives.held(state, a.id), "they are held as a count again");
    }

    @Test
    void workIsTheDocumentedJobOnlyAndNeverAGuard()
    {
        final WorldState state = WarsTest.world();
        final Nation jarl = real(state, "a", "jarldom", 20);
        final Nation polis = real(state, "p", "polis", 20);
        final Nation king = real(state, "k", "monarchy", 20);
        assertEquals(List.of("farmer"), CaptiveCitizens.jobs(C, jarl), "Jarldom S7: thralls on farms");
        assertEquals(List.of("miner"), CaptiveCitizens.jobs(C, polis), "Polis S7: Laurion mines");
        assertEquals(List.of(), CaptiveCitizens.jobs(C, king), "no documented captive labour");
        assertTrue(CaptiveCitizens.jobAllowed(List.of("farmer"), "farmer", false));
        assertFalse(CaptiveCitizens.jobAllowed(List.of("farmer"), "farmer", true), "never a guard");
        assertFalse(CaptiveCitizens.jobAllowed(List.of("farmer"), "knight", true));
        assertFalse(CaptiveCitizens.jobAllowed(List.of("farmer"), "builder", false));
        assertFalse(CaptiveCitizens.jobAllowed(List.of(), "farmer", false));
        Captives.labourActive = false;
        assertEquals(List.of(), CaptiveCitizens.jobs(C, jarl), "enableCaptiveLabor off: no work at all");
    }

    @Test
    void skillsAreHeldAtHalfTheFreeAverage()
    {
        // cap = max(1, floor(0.5 x average)).
        assertEquals(6, CaptiveCitizens.skillCap(12.0));
        assertEquals(6, CaptiveCitizens.skillCap(13.9), "floor(6.95) = 6");
        assertEquals(1, CaptiveCitizens.skillCap(1.0), "never below level 1");
        assertEquals(1, CaptiveCitizens.skillCap(0.0));
    }

    @Test
    void marksSurviveTheSave()
    {
        final WorldState state = WarsTest.world();
        final Nation a = real(state, "a", "jarldom", 20);
        final Nation d = real(state, "d", "monarchy", 10);
        CaptiveCitizens.add(state, state.settlement(a.capital), 4, "u4", a.id, d.id, DAY);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        assertTrue(CaptiveCitizens.isCaptive(back, "u4"));
        assertEquals(4, back.captiveCitizens.get(0).citizen);
        // A save from before part 3 has no list.
        final WorldState old = WorldStateJson.read(WorldStateJson.write(state).replace("\"captiveCitizens\"", "\"ignored\""), m -> { });
        assertTrue(old.captiveCitizens.isEmpty());
    }
}
