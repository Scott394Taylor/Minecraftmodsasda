package com.aexm.colonynations.capital;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.war.Cession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Capitals Phase 2 part 2 (docs/capitals/design.md 15.4, D-C18): the Sapa Empire's mitma after a cession. */
class MitmaTest
{
    private static final Content C = TestContent.get();

    @AfterEach
    void reset()
    {
        Mitma.settings = Mitma.Settings.defaults();
        Capitals.reset();
        Cession.reset();
    }

    private static Nation faction(final WorldState st, final String id, final String government)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.government = government;
        n.gov = new GovState();
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final int x, final String climate, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.x = x;
        s.climate = climate;
        s.population = people;
        s.state = SettlementState.ABSTRACT;
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    /** The worked example of design 15.4. */
    @Test
    void aQuarterLeavesForTheSameClimateFarthestFirstAndAsManyComeFromTheMostPopulous()
    {
        final WorldState st = new WorldState();
        final Nation inca = faction(st, "inca", "sapa_empire");
        final Settlement cuzco = town(st, inca, "cuzco", 0, "highland", 60);
        final Settlement far = town(st, inca, "far", 2000, "highland", 12);
        final Settlement coast = town(st, inca, "coast", 900, "temperate", 30);
        final Settlement gained = town(st, inca, "gained", 500, "highland", 40);
        final Cession.Result r = new Cession.Result("gained", "chimu", "inca", Cession.CAPTURE_CAPITAL, 7);
        final Mitma.Moved m = Mitma.apply(st, C, r);
        assertNotNull(m);
        // k = floor(40 x 0.25) = 10 out: highland towns only, farthest first in turn: far 5, cuzco 5.
        assertEquals(10, m.out());
        assertEquals(List.of("far", "cuzco"), m.destinations());
        assertEquals(17, far.population);
        assertEquals(30, coast.population, "another climate takes nobody while a highland town exists");
        // 10 in, one at a time from the most populous: cuzco 65 gives all 10.
        assertEquals(10, m.in());
        assertEquals(List.of("cuzco"), m.donors());
        assertEquals(55, cuzco.population);
        assertEquals(40, gained.population, "the town's population stays constant");
        assertEquals(142, cuzco.population + far.population + coast.population + gained.population, "nobody is lost or made");
        assertTrue(inca.history.stream().anyMatch(e -> FactionEvent.INSTITUTION.equals(e.type) && Mitma.ID.equals(e.a) && "gained".equals(e.b)));
    }

    @Test
    void anotherClimateWhenNoneSharesItAndDonorsKeepTheirFloor()
    {
        final WorldState st = new WorldState();
        final Nation inca = faction(st, "inca", "sapa_empire");
        final Settlement home = town(st, inca, "home", 0, "temperate", 3);
        final Settlement gained = town(st, inca, "gained", 500, "highland", 20);
        final Mitma.Moved m = Mitma.apply(st, C, new Cession.Result("gained", "x", "inca", Cession.CAPTURE_CAPITAL, 3));
        assertEquals(5, m.out());
        assertEquals(List.of("home"), m.destinations(), "no highland town: they go where they can");
        assertEquals(8 - Mitma.DONOR_FLOOR, m.in(), "home (3 + 5) keeps 5, so only 3 of 5 come");
        assertEquals(Mitma.DONOR_FLOOR, home.population);
        assertEquals(18, gained.population);
        assertEquals(23, home.population + gained.population, "nobody is lost or made");
    }

    @Test
    void onlyAiFactionsWithTheInstitutionAndOnlySimulatedTowns()
    {
        final WorldState st = new WorldState();
        final Nation kingdom = faction(st, "k", "monarchy");
        town(st, kingdom, "k0", 0, "highland", 30);
        final Settlement kt = town(st, kingdom, "kt", 500, "highland", 40);
        assertNull(Mitma.apply(st, C, new Cession.Result("kt", "x", "k", Cession.CAPTURE_CAPITAL, 1)), "a monarchy has no mitma");
        assertEquals(40, kt.population);

        final Nation inca = faction(st, "inca", "sapa_empire");
        town(st, inca, "cuzco", 0, "highland", 60);
        final Settlement gained = town(st, inca, "gained", 500, "highland", 40);
        final Cession.Result r = new Cession.Result("gained", "x", "inca", Cession.CAPTURE_CAPITAL, 1);
        gained.state = SettlementState.REAL;
        assertNull(Mitma.apply(st, C, r), "a real colony's people are its citizens");
        gained.state = SettlementState.ABSTRACT;
        Mitma.settings = new Mitma.Settings(false, 0.25);
        assertNull(Mitma.apply(st, C, r), "capitals.mitma off");
        Mitma.settings = Mitma.Settings.defaults();
        Capitals.settings = Capitals.Settings.defaults().withEnabled(false);
        assertNull(Mitma.apply(st, C, r), "capitals.enabled off");
        Capitals.settings = Capitals.Settings.defaults();
        inca.kind = NationKind.PLAYER;
        assertNull(Mitma.apply(st, C, r), "a player's faction");
        inca.kind = NationKind.AI;
        assertEquals(40, gained.population);
    }

    @Test
    void aCessionToTheSapaEmpireRunsItThroughTheListener()
    {
        final WorldState st = new WorldState();
        final Nation inca = faction(st, "inca", "sapa_empire");
        final Settlement cuzco = town(st, inca, "cuzco", 0, "highland", 60);
        final Nation chimu = faction(st, "chimu", "monarchy");
        final Settlement chan = town(st, chimu, "chan", 800, "highland", 40);
        town(st, chimu, "other", 1600, "highland", 20);
        final Cession.Listener l = Mitma.listener(() -> C);
        Cession.LISTENERS.add(l);
        try
        {
            final Cession.Result r = Cession.atUltimatum(st, Cession.CAPTURE_CAPITAL, inca, chimu, 9);
            assertNotNull(r);
            assertEquals("inca", chan.nation);
            assertEquals(40, chan.population, "10 out to Cuzco, 10 settlers in from Cuzco");
            assertEquals(60, cuzco.population);
            assertTrue(inca.history.stream().anyMatch(e -> FactionEvent.INSTITUTION.equals(e.type) && Mitma.ID.equals(e.a)));
        }
        finally
        {
            Cession.LISTENERS.remove(l);
        }
    }
}
