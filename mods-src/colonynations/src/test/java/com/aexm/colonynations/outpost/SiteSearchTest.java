package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.BuildPlanner;
import com.aexm.colonynations.territory.Grid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Outposts Phase 4 (docs/outposts/design.md 11): site terms, the seats' score, the roll, the search and the first hut. */
class SiteSearchTest
{
    private static final Content C = TestContent.get();
    private static final OutpostRulesDef.Sites P = C.outpostRules().sites;

    @AfterEach
    void reset()
    {
        Outposts.settings = Outposts.Settings.defaults();
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /** A map of chunks: rule, height, slope and water per chunk; unset chunks are not sampled. */
    static final class Map2 implements SiteSearch.Terrain
    {
        final Map<Long, String> rule = new HashMap<>();
        final Map<Long, Integer> height = new HashMap<>();
        final Map<Long, Double> slope = new HashMap<>();

        void put(final int x, final int z, final String r, final int h, final double s)
        {
            rule.put(Grid.key(x, z), r);
            height.put(Grid.key(x, z), h);
            slope.put(Grid.key(x, z), s);
        }

        @Override
        public boolean sampled(final int x, final int z)
        {
            return rule.containsKey(Grid.key(x, z));
        }

        @Override
        public String rule(final int x, final int z)
        {
            return rule.get(Grid.key(x, z));
        }

        @Override
        public int height(final int x, final int z)
        {
            return height.getOrDefault(Grid.key(x, z), 0);
        }

        @Override
        public double slope(final int x, final int z)
        {
            return slope.getOrDefault(Grid.key(x, z), 0.0);
        }

        @Override
        public boolean water(final int x, final int z)
        {
            final String r = rule(x, z);
            return "river".equals(r) || "lake".equals(r) || "ocean".equals(r);
        }
    }

    private static Nation faction(final WorldState st, final String id)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = NationKind.AI;
        n.culture = C.cultures.keySet().iterator().next();
        n.government = "monarchy";
        st.nations.put(id, n);
        return n;
    }

    private static Settlement town(final WorldState st, final Nation n, final String id, final int cx, final int cz, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = "minecraft:overworld";
        s.x = cx * 16 + 8;
        s.z = cz * 16 + 8;
        s.tier = SettlementTier.VILLAGE;
        s.state = SettlementState.ABSTRACT;
        s.population = people;
        s.buildings.add(new BuildingRecord("townhall", 2));
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    // ------------------------------------------------------------------------------------------------ 11.5

    /** Design 11.5 exactly: R 0.588, B 0.533, L 0.833, D 0.538; Score 0.618 (0.611 at E = 1); a resource outpost; chances. */
    @Test
    void workedExample()
    {
        assertEquals(0.588, SiteScore.resource(18 / 49.0, 0.6), 0.001);
        assertEquals(0.533, SiteScore.border(P, SiteScore.rel(Standing.UNFRIENDLY, false, false), 8), 0.001);
        assertEquals(0.833, SiteScore.link(P, 400, true), 0.001);
        assertEquals(0.5375, SiteScore.defense(P, 8, 3, 2), 1e-9);
        final SiteScore.Terms t = new SiteScore.Terms(0.588, 0.533, 0.833, 0.538, "ore");
        final SiteScore.Result r = SiteScore.score(P, t, 1.1, 0.9);
        assertEquals(0.618, r.score(), 0.0005);
        assertEquals(0.377, r.works(), 0.0005);
        assertEquals(0.241, r.marshal(), 0.0005);
        assertEquals("resource", r.purpose());
        assertEquals(0.611, SiteScore.score(P, t, 1, 1).score(), 0.0005);
        assertEquals(0.45, SiteScore.chance(P, Math.max(0.4, Math.min(1.6, 1.2 * 1.25))), 1e-9);
        assertEquals(0.18, SiteScore.chance(P, 0.6), 1e-9);
        assertEquals(0.6, SiteScore.chance(P, 2.5), 1e-9, "at most 0.6");
        // rel table (11.2)
        assertEquals(1.0, SiteScore.rel(Standing.FRIENDLY, true, false));
        assertEquals(1.0, SiteScore.rel(Standing.HOSTILE, false, false));
        assertEquals(0.6, SiteScore.rel(Standing.COLD, false, false));
        assertEquals(0.4, SiteScore.rel(null, false, false), "not met: Neutral");
        assertEquals(0.2, SiteScore.rel(Standing.CORDIAL, false, false));
        assertEquals(0.0, SiteScore.rel(Standing.FRIENDLY, false, false));
        assertEquals(0.0, SiteScore.rel(Standing.HOSTILE, false, true), "a tie");
    }

    /** The same site read from terrain: 18 hill chunks of 49, ring 8 blocks lower, 3 water neighbours, slope 2 blocks. */
    @Test
    void theWorkedExampleFromTerrain()
    {
        final Map2 t = new Map2();
        final int sx = 20;
        final int sz = 0;
        int hills = 0;
        for (int dz = -3; dz <= 3; dz++)
        {
            for (int dx = -3; dx <= 3; dx++)
            {
                final boolean ring = Math.max(Math.abs(dx), Math.abs(dz)) == 3;
                final boolean water = (dx == -1 && dz == -1) || (dx == 0 && dz == -1) || (dx == 1 && dz == -1);
                final boolean near = Math.max(Math.abs(dx), Math.abs(dz)) <= 1;
                String rule = "plains";
                if (water)
                {
                    rule = "river";
                }
                else if (!near && hills < 18)
                {
                    rule = "hills";
                    hills++;
                }
                t.put(sx + dx, sz + dz, rule, ring ? 72 : 80, 2 / 16.0);
            }
        }
        assertEquals(18, hills);
        final SiteSearch.Home home = new SiteSearch.Home("p", 0, 0, sx * 16 + 8 - 400, sz * 16 + 8);
        final SiteSearch.Context c = new SiteSearch.Context(List.of(home), List.of(home), Set.of(Grid.key(sx + 1, sz)),
            Map.of("ore", 0.6, "stone", 0.2, "wood", 0.5, "food", 0.1), List.of(new SiteSearch.Foreign("f", 0.8, new int[] {sx + 8}, new int[] {sz})), 2,
            null);
        final SiteScore.Terms terms = SiteSearch.terms(P, t, c, home, sx, sz);
        assertNotNull(terms);
        assertEquals(0.588, terms.r(), 0.001);
        assertEquals("ore", terms.resource());
        assertEquals(0.533, terms.b(), 0.001);
        assertEquals(0.833, terms.l(), 0.001);
        assertEquals(0.5375, terms.d(), 1e-9);
        // Without the road, the link is 1000 / 1400.
        final SiteSearch.Context noRoad = new SiteSearch.Context(c.rings(), c.homes(), Set.of(), c.need(), c.foreign(), 2, null);
        assertEquals(1000 / 1400.0, SiteSearch.terms(P, t, noRoad, home, sx, sz).l(), 1e-9);
        // Too little sampled terrain: no site.
        final Map2 sparse = new Map2();
        sparse.put(sx, sz, "plains", 64, 0);
        assertNull(SiteSearch.terms(P, sparse, c, home, sx, sz));
    }

    /** 11.1: the ring 12 to 30 chunks on a 4-chunk grid holds 152 points (the design's estimate: about 148). */
    @Test
    void ringHoldsAboutOneHundredFiftyPoints()
    {
        final List<int[]> r = SiteSearch.ring(P, 0, 0);
        assertEquals(152, r.size());
        for (final int[] pt : r)
        {
            final double d = Math.sqrt(pt[0] * pt[0] + pt[1] * pt[1]);
            assertTrue(d >= 12 && d <= 30, "point at " + d);
            assertEquals(0, Math.floorMod(pt[0], 4));
            assertEquals(0, Math.floorMod(pt[1], 4));
        }
    }

    /** The search gives the same ranking whatever the slice size, skips filtered points and never sites inside ringMin. */
    @Test
    void theSearchIsTheSameInAnySliceSize()
    {
        final Map2 t = new Map2();
        for (int z = -40; z <= 40; z++)
        {
            for (int x = -40; x <= 40; x++)
            {
                final String rule = x > 15 ? "forest" : z > 15 ? "hills" : "plains";
                t.put(x, z, rule, 64 + Math.max(0, x - 20) / 2, 0.05);
            }
        }
        final SiteSearch.Home home = new SiteSearch.Home("p", 0, 0, 8, 8);
        final SiteSearch.Context c = new SiteSearch.Context(List.of(home), List.of(home), Set.of(), Map.of(), List.of(), 2, (x, z) -> z > -20);
        final SiteSearch.Job all = new SiteSearch.Job(P, t, c, 1, 1);
        assertTrue(all.step(Long.MAX_VALUE));
        final SiteSearch.Job sliced = new SiteSearch.Job(P, t, c, 1, 1);
        int slices = 0;
        while (!sliced.step(0))
        {
            slices++;
        }
        assertTrue(slices > 3, "it ran in slices: " + slices);
        final List<SiteSearch.Candidate> a = all.ranked();
        final List<SiteSearch.Candidate> b = sliced.ranked();
        assertEquals(a.size(), b.size());
        for (int i = 0; i < a.size(); i++)
        {
            assertEquals(a.get(i).chunkX(), b.get(i).chunkX());
            assertEquals(a.get(i).chunkZ(), b.get(i).chunkZ());
            assertEquals(a.get(i).result().score(), b.get(i).result().score(), 0);
        }
        assertEquals(152, all.points());
        assertTrue(all.scored() < 152, "the filter removed the southern points");
        for (final SiteSearch.Candidate k : a)
        {
            assertTrue(k.chunkZ() > -20);
        }
        for (int i = 1; i < a.size(); i++)
        {
            assertTrue(a.get(i - 1).result().score() >= a.get(i).result().score());
        }
        // A second home 16 chunks east: no point closer than 12 chunks to either, shared points counted once.
        final SiteSearch.Home east = new SiteSearch.Home("q", 16, 0, 16 * 16 + 8, 8);
        final SiteSearch.Job two = new SiteSearch.Job(P, t, new SiteSearch.Context(List.of(home, east), List.of(home, east), Set.of(), Map.of(),
            List.of(), 2, null), 1, 1);
        two.step(Long.MAX_VALUE);
        assertTrue(two.points() < 2 * 152);
        for (final SiteSearch.Candidate k : two.ranked())
        {
            assertTrue(Math.hypot(k.chunkX(), k.chunkZ()) >= 12 && Math.hypot(k.chunkX() - 16, k.chunkZ()) >= 12);
            final double d0 = Math.hypot(k.chunkX(), k.chunkZ());
            final double d1 = Math.hypot(k.chunkX() - 16, k.chunkZ());
            assertEquals(d0 <= d1 ? "p" : "q", k.home().id(), "the nearest home is the parent");
        }
    }

    // ------------------------------------------------------------------------------------------------ 11.1, 11.4

    /** Who looks: an AI faction with a capital, room under its maximum, 1.5 x the cost and a home that can send settlers. */
    @Test
    void theGateAndTheRoll()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "a");
        final Settlement cap = town(st, n, "cap", 0, 0, 30);
        final Outposts.Settings set = Outposts.Settings.defaults();
        assertEquals(AiSites.Skip.FUNDS, AiSites.gate(st, C, n, set, 1));
        Treasury.income(st, n, 200, 1, com.aexm.colonynations.economy.treasury.Category.OTHER);
        assertEquals(AiSites.Skip.NO_HOME, AiSites.gate(st, C, n, set, 1), "D-O88: no wood, stone or food to send");
        cap.setStock(Resource.WOOD, 30);
        cap.setStock(Resource.STONE, 20);
        cap.setStock(Resource.FOOD, Outposts.food(C.outpostRules()));
        assertNull(AiSites.gate(st, C, n, set, 1), "funds 200 >= 1.5 x (40 + 12) = 78; 30 wood, 20 stone and the food");
        cap.setStock(Resource.STONE, 19);
        assertEquals(AiSites.Skip.NO_HOME, AiSites.gate(st, C, n, set, 1), "19 stone < 20");
        cap.setStock(Resource.STONE, 20);
        cap.population = 7;
        assertEquals(AiSites.Skip.NO_HOME, AiSites.gate(st, C, n, set, 1), "7 - 3 < 5");
        cap.population = 30;
        final Settlement o1 = town(st, n, "o1", 20, 0, 3);
        o1.kind = Outposts.KIND;
        st.outposts.put("o1", new OutpostRecord());
        final Settlement o2 = town(st, n, "o2", -20, 0, 3);
        o2.kind = Outposts.KIND;
        st.outposts.put("o2", new OutpostRecord());
        assertEquals(AiSites.Skip.LIMIT, AiSites.gate(st, C, n, set, 1), "1 x 1 + 1 = 2 held");
        assertEquals(AiSites.Skip.OFF, AiSites.gate(st, C, n, set.withEnabled(false), 1));
        n.kind = NationKind.PLAYER;
        assertEquals(AiSites.Skip.NOT_AI, AiSites.gate(st, C, n, set, 1));

        // The roll: fixed per faction and day; over many days it lands near the chance.
        assertEquals(AiSites.roll(P, 1.5, "a", 7), AiSites.roll(P, 1.5, "a", 7));
        int hits = 0;
        for (int day = 0; day < 4000; day++)
        {
            hits += AiSites.roll(P, 1.5, "a", day) ? 1 : 0;
        }
        assertEquals(0.45, hits / 4000.0, 0.03, "hits " + hits);
        // Needs: the mean lastNeed of the simulated settlements, 0.5 when none.
        cap.lastNeed.put("ore", 0.8);
        final Map<String, Double> need = AiSites.need(st, n);
        assertEquals(0.8, need.get("ore"), 1e-9);
        assertEquals(0.0, need.get("wood"), 1e-9);
        assertEquals(0.5, AiSites.need(new WorldState(), faction(new WorldState(), "z")).get("ore"), 1e-9);
    }

    // ------------------------------------------------------------------------------------------------ 5.6

    /** Design 5.6: a defense outpost builds a guard tower first; a resource outpost the resource's hut (ore: the miner). */
    @Test
    void theFirstHutFollowsThePurpose()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "a");
        town(st, n, "cap", 0, 0, 30);
        final Settlement o = town(st, n, "o", 20, 0, 3);
        o.kind = Outposts.KIND;
        o.role = Outposts.ROLE;
        o.tier = SettlementTier.HAMLET;
        o.buildings.clear();
        o.buildings.add(new BuildingRecord("townhall", 1));
        final OutpostRecord r = new OutpostRecord();
        r.parent = "cap";
        st.outposts.put("o", r);
        for (final Resource res : Resource.values())
        {
            o.setStock(res, 50);
        }
        r.purpose = "defense";
        assertEquals("guardtower", Outposts.firstHut(st, C, o, n.government));
        assertEquals("guardtower", new BuildPlanner(C, List.of()).government(n.government).firstHut("guardtower").choose(o).type());
        r.purpose = "resource";
        r.resource = "ore";
        assertEquals("miner", Outposts.firstHut(st, C, o, n.government));
        r.resource = "food";
        assertEquals("fisherman", Outposts.firstHut(st, C, o, n.government));
        r.resource = null;
        assertNull(Outposts.firstHut(st, C, o, n.government), "a resource outpost with no recorded resource keeps the usual choice");
        r.resource = "wood";
        o.buildings.add(new BuildingRecord("guardtower", 1));
        assertNull(Outposts.firstHut(st, C, o, n.government), "only the first counted hut");
    }
}
