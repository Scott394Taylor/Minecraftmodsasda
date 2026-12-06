package com.aexm.colonynations.faction;

import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Faction panel's discovery filter and what it may show (spec 02 section 5.2; docs/factions/design.md section 11). */
class FactionDirectoryTest
{
    private static final String DIM = "minecraft:overworld";

    private WorldState st;
    private Nation mine;
    private Nation north;
    private Nation south;
    private Nation hidden;

    @BeforeEach
    void setUp()
    {
        st = new WorldState();
        final List<Factions.Change> ch = new ArrayList<>();
        final Settlement home = PlayerNations.register(st, DIM, 1, "Oakvale", 0, 64, 0, "p1", true, ch);
        mine = st.nation(home.nation);
        north = ai("n10", "Northmark", "s10", 1000, -2600, 20);
        south = ai("n11", "Aldford", "s11", 240, 380, 33);
        hidden = ai("n12", "Zarbek", "s12", -5000, 0, 50);
    }

    private Nation ai(final String id, final String name, final String sid, final int x, final int z, final int pop)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        final Settlement s = new Settlement();
        s.id = sid;
        s.nation = id;
        s.name = name + " Town";
        s.x = x;
        s.z = z;
        s.population = pop;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(sid);
        n.capital = sid;
        st.nations.put(id, n);
        st.settlements.put(sid, s);
        return n;
    }

    @Test
    void unmetFactionsNeverAppear()
    {
        assertTrue(FactionDirectory.visible(st, "p1").isEmpty(), "nothing met yet");
        Diplomacy.learn(north, "p1", Diplomacy.MET);
        final List<Nation> seen = FactionDirectory.visible(st, "p1");
        assertEquals(List.of(north), seen);
        assertFalse(FactionDirectory.mayView(st, hidden, "p1"), "a detail request for an unmet faction is refused");
        assertEquals(-1, FactionDirectory.insight(st, hidden, "p1"));
    }

    @Test
    void theOwnFactionIsNotListedButMayBeViewedAsTrusted()
    {
        assertFalse(FactionDirectory.visible(st, "p1").contains(mine));
        assertTrue(FactionDirectory.mayView(st, mine, "p1"));
        assertEquals(Diplomacy.TRUSTED, FactionDirectory.insight(st, mine, "p1"));
    }

    @Test
    void membersShareWhatTheirFactionKnows()
    {
        final List<Factions.Change> ch = new ArrayList<>();
        Factions.invite(st, mine, "p1", "p2", 0);
        Factions.accept(st, mine, "p2", 1, 7, ch);
        Diplomacy.learn(south, "p2", Diplomacy.DEALT);
        Diplomacy.learn(north, mine.id, Diplomacy.HEARD);
        assertEquals(Diplomacy.DEALT, FactionDirectory.insight(st, south, "p1"), "p1 knows what fellow member p2 learned");
        assertEquals(Diplomacy.HEARD, FactionDirectory.insight(st, north, "p1"), "and what the faction itself heard of");
        assertEquals(List.of(south, north), FactionDirectory.visible(st, "p1"), "sorted by name: Aldford, Northmark");
        assertTrue(FactionDirectory.visible(st, "stranger").isEmpty(), "a player outside the faction learns nothing from it");
    }

    @Test
    void endedFactionsDropOutOfTheList()
    {
        Diplomacy.learn(north, "p1", Diplomacy.MET);
        north.endedDay = 12;
        assertTrue(FactionDirectory.visible(st, "p1").isEmpty());
        assertFalse(FactionDirectory.mayView(st, north, "p1"));
    }

    @Test
    void locationsAreApproximateUntilVisited()
    {
        final Settlement s = st.settlement("s10");
        // 1000 / 250 = 4 -> 1000; -2600 / 250 = -10.4 -> -10 -> -2500
        assertEquals(1000, FactionDirectory.approx(s.x));
        assertEquals(-2500, FactionDirectory.approx(s.z));
        assertEquals(250, FactionDirectory.approx(130), "130 / 250 = 0.52 rounds to 1");
        assertFalse(FactionDirectory.visited(st, s, "p1"));
        s.visitedBy.add("p1");
        assertTrue(FactionDirectory.visited(st, s, "p1"));
        assertTrue(FactionDirectory.visited(st, st.settlement(mine.capital), "p1"), "own settlements are always exact");
    }

    @Test
    void aFellowMembersVisitCounts()
    {
        final List<Factions.Change> ch = new ArrayList<>();
        Factions.invite(st, mine, "p1", "p2", 0);
        Factions.accept(st, mine, "p2", 1, 7, ch);
        st.settlement("s11").visitedBy.add("p2");
        assertTrue(FactionDirectory.visited(st, st.settlement("s11"), "p1"));
    }

    @Test
    void distanceIsFromTheViewersCapital()
    {
        // Oakvale (0, 0) to Aldford Town (240, 380): sqrt(240^2 + 380^2) = sqrt(57600 + 144400) = sqrt(202000) = 449.44
        assertEquals(449.44, FactionDirectory.distance(FactionDirectory.home(st, "p1"), st.settlement("s11")), 0.01);
        assertEquals(-1, FactionDirectory.distance(null, st.settlement("s11")));
        final Settlement nether = st.settlement("s12");
        nether.dimension = "minecraft:the_nether";
        assertEquals(-1, FactionDirectory.distance(FactionDirectory.home(st, "p1"), nether), "other dimension: unknown");
    }

    @Test
    void populationIsRoundedForOthers()
    {
        assertEquals(35, FactionDirectory.shownPopulation(33, false), "33 / 5 = 6.6 -> 7 -> 35");
        assertEquals(20, FactionDirectory.shownPopulation(22, false), "22 / 5 = 4.4 -> 4 -> 20");
        assertEquals(33, FactionDirectory.shownPopulation(33, true));
        assertEquals(33, FactionDirectory.population(st, south));
        st.settlement("s11").state = SettlementState.RUIN;
        assertEquals(0, FactionDirectory.population(st, south), "ruins are not holdings");
    }

    @Test
    void pinsAreKeptPerPlayerAndSurviveASaveRoundTrip()
    {
        assertTrue(FactionDirectory.togglePin(st, "p1", north.id));
        assertTrue(FactionDirectory.pinned(st, "p1", north.id));
        assertFalse(FactionDirectory.pinned(st, "p2", north.id));
        final WorldState back = WorldStateJson.read(WorldStateJson.write(st), w -> { });
        assertTrue(FactionDirectory.pinned(back, "p1", north.id));
        assertFalse(FactionDirectory.togglePin(back, "p1", north.id));
        assertFalse(back.factionPins.containsKey("p1"), "an empty pin list is removed");
    }

    @Test
    void visitsSurviveASaveRoundTrip()
    {
        st.settlement("s10").visitedBy.add("p1");
        final WorldState back = WorldStateJson.read(WorldStateJson.write(st), w -> { });
        assertTrue(back.settlement("s10").visitedBy.contains("p1"));
    }
}
