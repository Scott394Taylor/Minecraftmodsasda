package com.aexm.colonynations.faction;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.sim.Economy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The faction network: connectivity, roads, cut-off and the network effects (docs/factions/design.md section 12). */
class NetworkTest
{
    private static final Network.Settings CFG = Network.Settings.defaults();

    private Content content;
    private WorldState st;
    private Nation f;
    private Settlement a;
    private Settlement b;
    private Settlement c;
    private Settlement d;

    @BeforeEach
    void setUp()
    {
        content = TestContent.get();
        st = new WorldState();
        f = nation("n1", "Ostmark");
        a = settlement(f, "a", "Arden", 0, 0);
        b = settlement(f, "b", "Brook", 800, 0);
        c = settlement(f, "c", "Crag", 2000, 0);
        d = settlement(f, "d", "Dun", 0, 3000);
        f.capital = "a";
        f.roads.add(new FactionRoad("a", "b", 0, 0));
    }

    private Nation nation(final String id, final String name)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = name;
        st.nations.put(id, n);
        return n;
    }

    private Settlement settlement(final Nation n, final String id, final String name, final int x, final int z)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = name;
        s.nation = n.id;
        s.x = x;
        s.z = z;
        s.population = 10;
        s.state = SettlementState.ABSTRACT;
        n.settlements.add(id);
        st.settlements.put(id, s);
        return s;
    }

    /** A settlement of another faction whose standing toward Ostmark has opinion {@code opinion}. */
    private void neighbour(final String id, final int x, final int z, final double opinion)
    {
        final Nation o = nation("n_" + id, "Other " + id);
        settlement(o, id, "Camp " + id, x, z);
        o.capital = id;
        st.relationOrCreate(f.id, o.id).base = opinion;
    }

    @Test
    void workedExampleWithARoad()
    {
        final Map<String, Double> conn = Network.connectivity(st, f, CFG, 1);
        assertEquals(100.0, conn.get("a"));
        assertEquals(71.43, conn.get("b"), "road A-B: e = 800 x 0.5 = 400, q = 1000 / 1400 = 0.7143");
        assertEquals(33.33, conn.get("c"), "direct 1000 / 3000 = 0.3333 beats via B 0.7143 x 1000 / 2200 = 0.3247");
        assertEquals(25.0, conn.get("d"), "1000 / 4000");
    }

    @Test
    void cuttingTheRoadRecomputes()
    {
        Network.recompute(st, f, CFG, 1);
        final List<Network.Change> out = new ArrayList<>();
        assertTrue(Network.cutRoad(st, f, "b", "a", CFG, 2, out));
        assertEquals(55.56, b.connectivity, "without the road: 1000 / 1800");
        assertTrue(f.roads.isEmpty());
        assertEquals(Network.ChangeType.ROAD_CUT, out.get(0).type());
        assertEquals(FactionEvent.ROAD_CUT, f.history.get(f.history.size() - 1).type);
        assertFalse(Network.cutRoad(st, f, "a", "b", CFG, 2, out), "no road left to cut");
    }

    @Test
    void unfriendlyLandHalvesALinkAndNeutralLandCostsAFifth()
    {
        neighbour("x", 0, 1500, -40);
        assertEquals(17.4, Network.connectivity(st, f, CFG, 1).get("d"), "A-D halved to 0.125; via B: 0.7143 x 0.2436 = 0.1740");
        st.relation(f.id, "n_x").base = 0;
        assertEquals(20.0, Network.connectivity(st, f, CFG, 1).get("d"), "neutral: 0.25 x 0.8");
    }

    @Test
    void hostileCampsCutASettlementOff()
    {
        neighbour("y", 100, 2850, -60);
        Network.recompute(st, f, CFG, 1);
        assertTrue(d.cutOff, "every link to D passes within 248 blocks of the hostile camp");
        assertEquals(0.0, d.connectivity);
        assertEquals(FactionEvent.CUT_OFF, f.history.get(f.history.size() - 1).type);
        st.relation(f.id, "n_y").base = 0;
        final List<Network.Change> back = Network.recompute(st, f, CFG, 2);
        assertFalse(d.cutOff);
        assertEquals(Network.ChangeType.RECONNECTED, back.get(0).type());
    }

    @Test
    void cutOffSettlementsLoseMoraleAndTheFactionStability()
    {
        neighbour("y", 100, 2850, -60);
        f.gov = new GovState();
        f.gov.stability = 50;
        d.morale = 60;
        Network.day(st, content, f, CFG, 1, s -> true);
        assertEquals(59.0, d.morale);
        assertEquals(49.75, f.gov.stability);
        assertEquals(1, d.cutOffDays);
        assertEquals(1, f.network.cutOff);
        assertEquals(0, d.knowledgeBonus);
        assertEquals(1.0, Network.roleMultiplier(content, d, Resource.FOOD), "a cut-off settlement loses its role bonus");
    }

    @Test
    void anAiFactionBuildsItsNextRoadFromTheCapital()
    {
        a.setStock(Resource.STONE, 500);
        a.setStock(Resource.WOOD, 500);
        final List<Network.Change> out = Network.day(st, content, f, CFG, 10, s -> true);
        // On the network: A, B. Links leaving it: A-C 2000, B-C 1200, A-D 3000 (too long), B-D 3105 (too long).
        final FactionRoad r = Network.road(f, "b", "c");
        assertNotNull(r, "the shortest link from the road network, B-C (1200 blocks)");
        assertEquals(16, r.doneDay, "ceil(1200 / 200) = 6 days");
        assertEquals(440.0, a.stock(Resource.STONE), "5 per 100 blocks = 60 stone");
        assertEquals(476.0, a.stock(Resource.WOOD), "2 per 100 blocks = 24 wood");
        assertTrue(out.stream().anyMatch(ch -> ch.type() == Network.ChangeType.ROAD_STARTED));
        assertNull(Network.road(f, "a", "c"), "one road at a time");
        Network.day(st, content, f, CFG, 11, s -> true);
        assertEquals(1, f.roads.stream().filter(x -> !x.open(11)).count());
        final List<Network.Change> done = Network.day(st, content, f, CFG, 16, s -> true);
        assertTrue(done.stream().anyMatch(ch -> ch.type() == Network.ChangeType.ROAD_BUILT && "b".equals(ch.a())));
        assertEquals(44.64, c.connectivity, "via B on roads: 0.7143 x 1000 / 1600 = 0.4464");
    }

    @Test
    void freightMovesSurplusToShortages()
    {
        // B has 100 food of surplus; C has none and eats 10 a day, so it is 70 short of a 7-day buffer.
        b.setStock(Resource.FOOD, 300);
        b.lastSurplus.put("food", 100.0);
        c.setStock(Resource.FOOD, 0);
        Network.recompute(st, f, CFG, 1);
        final double moved = Network.freight(Network.nodes(st, f), CFG, s -> true);
        // offer = 0.25 x min(300, 100) x 71.43 / 100 = 17.86; wanted = 70 (C) + 70 (A) + 70 (D) = 210
        assertEquals(17.86, moved, 0.01);
        assertEquals(300 - 17.86, b.stock(Resource.FOOD), 0.01);
        assertEquals(17.86 / 3, c.stock(Resource.FOOD), 0.01, "a third each to A, C and D");
    }

    @Test
    void migrationMovesOneCitizenToRoom()
    {
        a.buildings.add(new BuildingRecord("residence", 3));
        a.population = (int) Economy.housing(a, content) - 2;
        final int capitalBefore = a.population;
        b.morale = 20;
        a.morale = 70;
        Network.recompute(st, f, CFG, 1);
        final Network.Settings sure = new Network.Settings(1000, 0.5, 0.5, 0.8, 200, 0.25, 1.0, 0.02, 0.2, 0.25, 1, 0.25, true, 5, 2, 200, 2000);
        final double room = Economy.housing(a, content) - a.population;
        assertTrue(room >= 1, "the capital has room");
        final Network.Change ch = Network.migrate(st, content, f, Network.nodes(st, f), sure, 1, s -> true);
        // chance = 1.0 x 71.43 / 100 x 100 / 100 = 0.714
        if (ch != null)
        {
            assertEquals("b", ch.a());
            assertEquals("a", ch.b());
            assertEquals(9, b.population);
            assertEquals(capitalBefore + 1, a.population);
        }
        int moves = 0;
        for (int day = 2; day < 40; day++)
        {
            if (Network.migrate(st, content, f, Network.nodes(st, f), sure, day, s -> true) != null)
            {
                moves++;
            }
        }
        assertTrue(moves > 0, "with a 71% chance a day someone moves");
        assertTrue(b.population >= 3 - 1);
    }

    @Test
    void knowledgeSpreadsByConnectivity()
    {
        c.buildings.add(new BuildingRecord("library", 2));
        c.buildings.add(new BuildingRecord("school", 1));
        Network.recompute(st, f, CFG, 1);
        assertEquals(3, Network.knowledge(Network.nodes(st, f), CFG));
        assertEquals(0.06, a.knowledgeBonus, "0.02 x 3 x 100 / 100");
        assertEquals(0.04, b.knowledgeBonus, "0.02 x 3 x 71.43 / 100 = 0.0429 -> 0.04");
    }

    @Test
    void rolesComeFromBuildingsAndScaleWithConnectivity()
    {
        b.buildings.add(new BuildingRecord("farmer", 2));
        c.buildings.add(new BuildingRecord("miner", 1));
        d.buildings.add(new BuildingRecord("guardtower", 1));
        Network.recompute(st, f, CFG, 1);
        Network.assignRoles(content, f, Network.nodes(st, f));
        assertEquals("capital", a.role);
        assertEquals("breadbasket", b.role);
        assertEquals("mining_town", c.role);
        assertEquals("fortress", d.role);
        assertEquals(1 + 0.15 * 0.7143, Network.roleMultiplier(content, b, Resource.FOOD), 1e-9);
        assertEquals(1.0, Network.roleMultiplier(content, b, Resource.STONE), 1e-9);
        final double plain = 3 * 2;
        assertEquals(plain * (1 + 0.15 * 0.7143), Economy.production(b, content, null).get(Resource.FOOD), 1e-9,
            "farmer 3 food per level x 2 levels, times the role");
    }

    @Test
    void reinforcementWeighsGuardsByLinkAndRole()
    {
        a.defense = 20;
        Network.recompute(st, f, CFG, 1);
        assertEquals(3.57, Network.reinforcement(st, content, f, b, CFG, 1), "0.25 x 20 x 0.7143");
        a.role = "fortress";
        assertEquals(5.36, Network.reinforcement(st, content, f, b, CFG, 1), "x 1.5");
    }

    @Test
    void networkStateSurvivesASave()
    {
        Network.day(st, content, f, CFG, 1, s -> true);
        final WorldState back = WorldStateJson.read(WorldStateJson.write(st), w -> { });
        assertEquals(71.43, back.settlement("b").connectivity);
        assertEquals(1, back.nation("n1").roads.size());
        assertEquals(1, back.nation("n1").network.day);
    }

    @Test
    void roadsToLostSettlementsAreDropped()
    {
        b.state = SettlementState.RUIN;
        Network.pruneRoads(st, f);
        assertTrue(f.roads.isEmpty());
    }

    @Test
    void settlementsThatLeaveLoseTheirNetworkValues()
    {
        Network.day(st, content, f, CFG, 1, s -> true);
        assertTrue(c.connectivity > 0);
        f.settlements.remove("c");
        c.nation = null;
        b.state = SettlementState.RUIN;
        assertEquals(2, Network.clearOrphans(st), "c left, b is a ruin");
        assertEquals(-1, c.connectivity);
        assertNull(b.role);
        assertEquals(100.0, a.connectivity, "the capital keeps its values");
    }

    @Test
    void segmentDistance()
    {
        assertEquals(386.5, Network.segmentDistance(0, 1500, 800, 0, 0, 3000), 0.05);
        assertEquals(5.0, Network.segmentDistance(3, 4, 0, 0, 0, 0), 1e-9, "a point segment");
        assertEquals(10.0, Network.segmentDistance(-10, 0, 0, 0, 100, 0), 1e-9, "before the start");
    }
}
