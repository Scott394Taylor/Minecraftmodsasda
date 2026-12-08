package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.FactionEvent;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.government.Treasury;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.sim.BuildPlanner;
import com.aexm.colonynations.sim.Economy;
import com.aexm.colonynations.war.War;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Outposts Phase 1a (docs/outposts/design.md sections 2, 3, 5.1, 5.6, 6): every worked example and the save rules. */
class OutpostsTest
{
    private static final String DIM = "minecraft:overworld";

    @AfterEach
    void resetSettings()
    {
        Outposts.settings = Outposts.Settings.defaults();
        com.aexm.colonynations.territory.ExpansionBorder.settings = com.aexm.colonynations.territory.ExpansionBorder.Settings.defaults();
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static Content content()
    {
        return TestContent.get();
    }

    private static Nation faction(final WorldState st, final String id, final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = id;
        n.name = id;
        n.kind = kind;
        n.culture = content().cultures.keySet().iterator().next();
        n.government = "monarchy";
        st.nations.put(id, n);
        return n;
    }

    /** A simulated settlement of {@code n} at chunk (cx, cz) (block centre of the chunk), with people and full stores. */
    private static Settlement town(final WorldState st, final Nation n, final String id, final int cx, final int cz, final int people)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.name = id;
        s.nation = n.id;
        s.dimension = DIM;
        s.x = cx * 16 + 8;
        s.z = cz * 16 + 8;
        s.tier = SettlementTier.VILLAGE;
        s.state = SettlementState.ABSTRACT;
        s.population = people;
        s.buildings.add(new BuildingRecord("townhall", 2));
        s.setStock(Resource.FOOD, 200);
        s.setStock(Resource.WOOD, 100);
        s.setStock(Resource.STONE, 100);
        s.purse = 0;
        s.purseDay = 0;
        st.settlements.put(id, s);
        n.settlements.add(id);
        if (n.capital == null)
        {
            n.capital = id;
        }
        return s;
    }

    /** An outpost record and settlement, as {@link Outposts#found} leaves them, without the checks. */
    private static Settlement outpost(final WorldState st, final Nation n, final String id, final int cx, final int cz, final String parent)
    {
        final Settlement s = town(st, n, id, cx, cz, 3);
        s.kind = Outposts.KIND;
        s.role = Outposts.ROLE;
        s.tier = SettlementTier.HAMLET;
        s.buildings.clear();
        s.buildings.add(new BuildingRecord("townhall", 1));
        final OutpostRecord r = new OutpostRecord();
        r.parent = parent;
        st.outposts.put(id, r);
        return s;
    }

    /** Terrain bands by chunk x, as design 3.2's example: plains, then {@code middle} for chunks 13 to 18, then hills. */
    private static double band(final int x, final int z, final double middle)
    {
        if (Math.abs(z) > 10 || x < -2 || x > 22)
        {
            return -1; // never sampled: the search stays in the corridor
        }
        return x <= 12 ? 1.0 : x <= 18 ? middle : 2.0;
    }

    private static Outposts.World terrain(final double middle)
    {
        return new Outposts.World()
        {
            @Override
            public double costDistance(final Settlement from, final int chunkX, final int chunkZ)
            {
                return Outposts.pathCost(from.x >> 4, from.z >> 4, chunkX, chunkZ, (x, z) -> band(x, z, middle), 1.0);
            }
        };
    }

    private static Outposts.Site site(final int cx, final int cz)
    {
        return new Outposts.Site(DIM, cx * 16 + 8, 64, cz * 16 + 8);
    }

    // ------------------------------------------------------------------------------------------------ design 3.2

    @Test
    void theMaximumDistanceIsACostDistanceOverTheTerrain()
    {
        // Design 3.2: 20 chunks east; 12 x 1.0 plains steps, the plains/forest step 1.25, 5 x 1.5 forest, the forest/hills
        // step 1.75 and one hills step 2.0 (each step costs the mean of its two chunks) = 24.5, within 30.
        assertEquals(24.5, Outposts.pathCost(0, 0, 20, 0, (x, z) -> band(x, z, 1.5), 1.0), 1e-6);
        // The same 20 chunks with mountains (4.0) instead of forest: 12 + 2.5 + 20 + 3 + 2 = 39.5, refused.
        assertEquals(39.5, Outposts.pathCost(0, 0, 20, 0, (x, z) -> band(x, z, 4.0), 1.0), 1e-6);

        // Spec 05's 30-chunk cap holds while the expansion border does not replace it (ExpansionBorderTest).
        com.aexm.colonynations.territory.ExpansionBorder.settings =
            com.aexm.colonynations.territory.ExpansionBorder.settings.withReplacesOutpostDistance(false);
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        n.treasury.put(Treasury.CURRENCY, 500.0);
        final Settlement home = town(st, n, "s1", 0, 0, 20);
        final Outposts.Check forest = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, terrain(1.5), 0);
        assertTrue(forest.ok(), "allowed over forest: " + forest.failures());
        assertSame(home, forest.parent());
        assertEquals(24.5, forest.distance(), 1e-6);
        assertFalse(forest.straight());
        final Outposts.Check mountain = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, terrain(4.0), 0);
        assertEquals(List.of(Outposts.Failure.TOO_FAR), mountain.failures());

        // Never sampled: the straight distance in chunks is used instead (a simplification, D-O11).
        final Outposts.Check unknown = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, new Outposts.World() { }, 0);
        assertTrue(unknown.ok());
        assertTrue(unknown.straight());
        assertEquals(20.0, unknown.distance(), 1e-9);
    }

    @Test
    void anotherFactionsSettlementCloserThanTwelveChunksRefusesTheSite()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        n.treasury.put(Treasury.CURRENCY, 500.0);
        town(st, n, "s1", 0, 0, 20);
        final Nation other = faction(st, "f2", NationKind.AI);
        final Settlement village = town(st, other, "s2", 20, -11, 20);
        // Design 3.2: a foreign village 11 chunks north of the site refuses it (11 < 12).
        assertEquals(List.of(Outposts.Failure.TOO_CLOSE), Outposts.check(st, content(), n, site(20, 0), Outposts.settings, terrain(1.5), 0).failures());
        village.z = -12 * 16 + 8;
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, terrain(1.5), 0).ok(), "12 chunks is far enough");
        village.state = SettlementState.RUIN;
        village.z = -2 * 16 + 8;
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, terrain(1.5), 0).ok(), "a ruin does not count");
    }

    // ------------------------------------------------------------------------------------------------ design 3.3

    @Test
    void theMaximumIsOnePerFullSettlementPlusOneAndOutpostsDoNotRaiseIt()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        n.treasury.put(Treasury.CURRENCY, 5000.0);
        town(st, n, "s1", 0, 0, 40);
        town(st, n, "s2", 0, 40, 20);
        town(st, n, "s3", 0, -40, 20);
        // Design 3.3: a capital and two settlements, N_full 3, maxOutposts 1 x 3 + 1 = 4.
        assertEquals(4, Outposts.maxOutposts(Outposts.settings, Outposts.full(st, n).size()));
        for (int i = 0; i < 4; i++)
        {
            outpost(st, n, "o" + i, 100 + 20 * i, 100, "s1");
        }
        assertEquals(3, Outposts.full(st, n).size(), "outposts are left out of N_full");
        final Outposts.Check fifth = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, terrain(1.5), 0);
        assertTrue(fifth.failures().contains(Outposts.Failure.LIMIT));
        assertEquals(4, fifth.held());
        assertEquals(4, fifth.max());
        // Chartering one (Phase 5a) makes it a settlement: N_full 4, so 3 outposts of 5 allowed.
        st.settlement("o0").kind = null;
        st.settlement("o0").role = null;
        assertEquals(3, Outposts.outposts(st, n).size());
        assertEquals(5, Outposts.maxOutposts(Outposts.settings, Outposts.full(st, n).size()));
        assertFalse(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, terrain(1.5), 0).failures().contains(Outposts.Failure.LIMIT));
    }

    // ------------------------------------------------------------------------------------------------ design 3.4

    @Test
    void theCostWorkedExample()
    {
        // Design 3.4: an AI faction holding 1 outpost founds a second at cost distance 22: 40 + 1.0 x 22 + 20 x 1 = 82.
        assertEquals(82.0, Outposts.cost(content().outpostRules(), 22, 1), 1e-9);
        // 5 days x 3 settlers x 1.0 food = 15 food.
        assertEquals(15.0, Outposts.food(content().outpostRules()), 1e-9);

        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        final Settlement home = town(st, n, "s1", 0, 0, 7);
        n.treasury.put(Treasury.CURRENCY, 61.0);
        // Distance 20 (straight), no outposts: 40 + 20 = 60. The parent needs 8 people (3 leave, 5 stay).
        Outposts.Check c = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, new Outposts.World() { }, 0);
        assertEquals(60.0, c.cost(), 1e-9);
        assertEquals(List.of(Outposts.Failure.SETTLERS), c.failures());
        home.population = 8;
        home.setStock(Resource.FOOD, 14.9);
        assertEquals(List.of(Outposts.Failure.MATERIALS), Outposts.check(st, content(), n, site(20, 0), Outposts.settings, new Outposts.World() { }, 0).failures());
        home.setStock(Resource.FOOD, 15);
        n.treasury.put(Treasury.CURRENCY, 59.0);
        assertEquals(List.of(Outposts.Failure.FUNDS), Outposts.check(st, content(), n, site(20, 0), Outposts.settings, new Outposts.World() { }, 0).failures());
        n.treasury.put(Treasury.CURRENCY, 60.0);
        c = Outposts.check(st, content(), n, site(20, 0), Outposts.settings, new Outposts.World() { }, 0);
        assertTrue(c.ok(), c.failures().toString());

        final Settlement o = Outposts.found(st, content(), n, c, site(20, 0), "resource", 7);
        assertNotNull(o);
        assertEquals(0.0, n.treasury.get(Treasury.CURRENCY), 1e-9, "paid 60 from the treasury");
        assertEquals(5, home.population);
        assertEquals(0.0, home.stock(Resource.FOOD), 1e-9);
        assertEquals(70.0, home.stock(Resource.WOOD), 1e-9);
        assertEquals(80.0, home.stock(Resource.STONE), 1e-9);
        assertTrue(Outposts.isOutpost(o));
        assertEquals(Outposts.ROLE, o.role);
        assertEquals(3, o.population);
        assertEquals(SettlementTier.HAMLET, o.tier);
        assertEquals(SettlementState.ABSTRACT, o.state);
        assertEquals(1, o.levelOf("townhall"));
        assertEquals(15.0, o.stock(Resource.FOOD), 1e-9);
        assertEquals(40, o.radius, "the 5 x 5-chunk footprint");
        assertTrue(n.settlements.contains(o.id));
        final OutpostRecord r = st.outposts.get(o.id);
        assertEquals("s1", r.parent);
        assertEquals(7, r.foundedDay);
        assertEquals(7, r.heldSince);
        assertEquals("resource", r.purpose);
        assertEquals(60.0, r.paid, 1e-9);
        assertEquals(FactionEvent.OUTPOST, n.history.get(n.history.size() - 1).type);
    }

    // ------------------------------------------------------------------------------------------------ design 3.1

    @Test
    void territoryOfAnotherFactionNeedsAWarOrATreatyThatAllowsIt()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        n.treasury.put(Treasury.CURRENCY, 500.0);
        town(st, n, "s1", 0, 0, 20);
        faction(st, "f2", NationKind.AI);
        final boolean[] contested = {false};
        final Outposts.World held = new Outposts.World()
        {
            @Override
            public String owner(final String dimension, final int chunkX, final int chunkZ)
            {
                return chunkX == 22 && chunkZ == 2 ? "f2" : chunkX == 20 && chunkZ == 0 ? "f1" : null; // a corner of the 5 x 5 footprint
            }

            @Override
            public boolean contested(final String dimension, final int chunkX, final int chunkZ)
            {
                return contested[0];
            }
        };
        assertEquals(List.of(Outposts.Failure.FOREIGN_TERRITORY), Outposts.check(st, content(), n, site(20, 0), Outposts.settings, held, 0).failures());
        contested[0] = true;
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, held, 0).ok(), "contested land is open");
        contested[0] = false;

        final Treaty vassal = new Treaty();
        vassal.id = "t1";
        vassal.type = "vassal_treaty";
        vassal.a = "f1";
        vassal.b = "f2";
        vassal.lord = "f2";
        st.treaties.add(vassal);
        assertFalse(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, held, 0).ok(), "a vassal may not settle in its lord's land (D-O11)");
        vassal.lord = "f1";
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, held, 0).ok(), "a lord may settle in its vassal's land");
        st.treaties.clear();

        final Treaty alliance = new Treaty();
        alliance.id = "t2";
        alliance.type = "alliance";
        alliance.a = "f2";
        alliance.b = "f1";
        st.treaties.add(alliance);
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, held, 0).ok(), "an alliance allows it");
        alliance.expiresDay = 5;
        assertFalse(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, held, 6).ok(), "an expired one does not");
        st.treaties.clear();

        final War w = new War();
        w.id = "w1";
        w.attacker = "f1";
        w.defender = "f2";
        st.wars.add(w);
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, held, 0).ok(), "at war");
    }

    @Test
    void mineColoniesClaimsAnywhereInTheClaimSquareRefuseTheSite()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        n.treasury.put(Treasury.CURRENCY, 500.0);
        town(st, n, "s1", 0, 0, 20);
        final int[] claimed = {24, 4};
        final Outposts.World w = new Outposts.World()
        {
            @Override
            public boolean claimed(final String dimension, final int chunkX, final int chunkZ)
            {
                return chunkX == claimed[0] && chunkZ == claimed[1];
            }
        };
        // Design 3.1 rule 6 (D-O1 keeps MineColonies' normal claim): radius initialColonySize 4, so 9 x 9 chunks.
        assertEquals(List.of(Outposts.Failure.CLAIMED), Outposts.check(st, content(), n, site(20, 0), Outposts.settings, w, 0).failures());
        claimed[0] = 25;
        assertTrue(Outposts.check(st, content(), n, site(20, 0), Outposts.settings, w, 0).ok());
    }

    @Test
    void phaseOneAFoundsOnlyAnAiFactionsSimulatedOutposts()
    {
        final WorldState st = new WorldState();
        final Nation player = faction(st, "f1", NationKind.PLAYER);
        town(st, player, "s1", 0, 0, 20);
        assertTrue(Outposts.check(st, content(), player, site(20, 0), Outposts.settings, new Outposts.World() { }, 0).failures()
            .contains(Outposts.Failure.PLAYER_FACTION));

        final WorldState st2 = new WorldState();
        final Nation ai = faction(st2, "f1", NationKind.AI);
        ai.treasury.put(Treasury.CURRENCY, 500.0);
        town(st2, ai, "s1", 0, 0, 20).state = SettlementState.REAL;
        assertEquals(List.of(Outposts.Failure.PARENT_REAL), Outposts.check(st2, content(), ai, site(20, 0), Outposts.settings, new Outposts.World() { }, 0).failures());
        assertEquals(List.of(Outposts.Failure.NO_PARENT), Outposts.check(st2, content(), ai, new Outposts.Site("minecraft:the_nether", 328, 64, 8),
            Outposts.settings, new Outposts.World() { }, 0).failures());
    }

    // ------------------------------------------------------------------------------------------------ design 5.1, 5.6, 6

    @Test
    void theCountingRuleWorkedExample()
    {
        // Design 5.1: Town Hall, Builder's Hut, a Barracks with 2 Barracks Towers and a post box hold 2 counted huts.
        final List<Outposts.Hut> huts = List.of(new Outposts.Hut("townhall", false), new Outposts.Hut("builder", false),
            new Outposts.Hut("barracks", false), new Outposts.Hut("barrackstower", true), new Outposts.Hut("barrackstower", true),
            new Outposts.Hut("postbox", false));
        assertEquals(2, Outposts.countedHuts(huts));
        assertEquals(3, Outposts.countedHuts(List.of(new Outposts.Hut("builder", false), new Outposts.Hut("barracks", false),
            new Outposts.Hut("stash", false), new Outposts.Hut("guardtower", false), new Outposts.Hut("townhall", false))));
    }

    /** Phase 5b part 3 (D-O109): the economy leaves a depopulated outpost to Fates while the module runs, else ruins it. */
    @Test
    void theEconomyLeavesADepopulatedOutpostToItsFateWhileTheModuleRuns()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        town(st, n, "s1", 0, 0, 30);
        final Settlement o = outpost(st, n, "o1", 20, 0, "s1");
        o.population = 1;
        Economy.simulateDay(o, content(), null, null, 0);
        assertTrue(o.state != SettlementState.RUIN, "abandoned by Fates.dawn, not ruined here");
        Outposts.settings = Outposts.Settings.defaults().withEnabled(false);
        o.population = 1;
        Economy.simulateDay(o, content(), null, null, 0);
        assertEquals(SettlementState.RUIN, o.state, "with the module off the economy's rule holds");
    }

    @Test
    void aSimulatedOutpostBuildsAtMostThreeAllowedHutsAndKeepsEightPeople()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        town(st, n, "s1", 0, 0, 30);
        final Settlement o = outpost(st, n, "o1", 20, 0, "s1");
        o.population = 8;
        final BuildPlanner planner = new BuildPlanner(content(), List.of()).government(n.government);
        final Set<String> allowed = Set.of("townhall", "guardtower", "barracks", "warehouse", "cook", "miner", "lumberjack", "fisherman", "builder");
        for (int day = 0; day < 600; day++)
        {
            for (final Resource r : Resource.values())
            {
                o.setStock(r, 50); // plenty of everything, so only the caps stop it
            }
            o.morale = 90;
            Economy.simulateDay(o, content(), null, planner, 20);
            assertTrue(Outposts.countedHuts(o) <= 3, "day " + day + ": " + o.buildings.size());
            assertTrue(o.population <= 8, "day " + day + ": " + o.population);
            for (final BuildingRecord b : o.buildings)
            {
                assertTrue(allowed.contains(b.type), "never builds " + b.type);
                assertTrue(b.level <= 3, b.type + " level " + b.level);
            }
        }
        assertEquals(3, Outposts.countedHuts(o), "it fills its three places");
        assertEquals(SettlementTier.HAMLET, o.tier);
        final BuildPlanner.Choice next = planner.choose(o);
        assertTrue(next == null || next.targetLevel() > 1 || !Outposts.counts(next.type(), false), "no fourth hut is chosen: " + next);

        // The same town as an ordinary settlement grows past the outpost caps.
        final Settlement free = town(st, n, "s9", 60, 0, 8);
        free.buildings.clear();
        free.buildings.add(new BuildingRecord("townhall", 1));
        free.tier = SettlementTier.HAMLET;
        final BuildPlanner p2 = new BuildPlanner(content(), List.of());
        for (int day = 0; day < 600; day++)
        {
            for (final Resource r : Resource.values())
            {
                free.setStock(r, 50);
            }
            free.morale = 90;
            Economy.simulateDay(free, content(), null, p2, 20);
        }
        assertTrue(free.population > 8 || Outposts.countedHuts(free) > 3, "an ordinary settlement is not capped: " + free.population + " people, "
            + free.buildings.size() + " buildings");
    }

    @Test
    void anOutpostStopsGrowingAtItsPopulationCap()
    {
        // Design section 6 (spec default 8): with room in its houses and food, an outpost stops at 8; a settlement does not.
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        town(st, n, "s1", 0, 0, 30);
        final Settlement o = outpost(st, n, "o1", 20, 0, "s1");
        final Settlement free = town(st, n, "s2", 40, 0, 3);
        for (final Settlement s : List.of(o, free))
        {
            s.population = 6;
            s.tier = SettlementTier.HAMLET;
            s.buildings.clear();
            s.buildings.add(new BuildingRecord("townhall", 1));
            for (int i = 0; i < 15; i++)
            {
                s.buildings.add(new BuildingRecord("residence", 1)); // housing 16, set by hand: an outpost may not build them
            }
        }
        for (int day = 0; day < 400; day++)
        {
            for (final Settlement s : List.of(o, free))
            {
                for (final Resource r : Resource.values())
                {
                    s.setStock(r, 200);
                }
                s.morale = 90;
                Economy.simulateDay(s, content(), null, null, 20);
            }
            assertTrue(o.population <= 8, "day " + day + ": " + o.population);
        }
        assertEquals(8, o.population);
        assertTrue(free.population > 8, "an ordinary settlement grows on: " + free.population);
        Outposts.settings = new Outposts.Settings(true, 3, 7, 2, 3, 30, 12, 1, 1);
        assertEquals(7, Outposts.populationCap(o), "the cap is the config's");
        assertEquals(Integer.MAX_VALUE, Outposts.populationCap(free));
    }

    @Test
    void theNextCapitalIsAnOutpostOnlyWhenNoFullSettlementRemains()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        final Settlement cap = town(st, n, "s1", 0, 0, 40);
        final Settlement small = town(st, n, "s2", 40, 0, 4);
        small.tier = SettlementTier.HAMLET;
        final Settlement o = outpost(st, n, "o1", 5, 0, "s1");
        o.tier = SettlementTier.VILLAGE;
        o.population = 30; // bigger and nearer than s2, but an outpost
        assertSame(small, Factions.nextCapital(st, n, cap));
        small.state = SettlementState.RUIN;
        assertSame(o, Factions.nextCapital(st, n, cap));
    }

    // ------------------------------------------------------------------------------------------------ design 2.3

    @Test
    void outpostsSurviveASaveRoundTrip()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        town(st, n, "s1", 0, 0, 20);
        final Settlement o = outpost(st, n, "o1", 20, 0, "s1");
        final OutpostRecord r = st.outposts.get("o1");
        r.foundedDay = 12;
        r.heldSince = 12;
        r.purpose = "defense";
        r.distance = 24.5;
        r.paid = 64.5;
        final List<String> warnings = new ArrayList<>();
        final WorldState back = WorldStateJson.read(WorldStateJson.write(st), warnings::add);
        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(Outposts.KIND, back.settlement("o1").kind);
        final OutpostRecord b = back.outposts.get("o1");
        assertEquals(OutpostRecord.VERSION, b.version);
        assertEquals("s1", b.parent);
        assertEquals(12, b.foundedDay);
        assertEquals("defense", b.purpose);
        assertEquals(24.5, b.distance, 1e-9);
        assertEquals(64.5, b.paid, 1e-9);
        assertFalse(b.rebuilt);
        assertEquals(WorldState.SCHEMA_VERSION, back.schema, "schema stays 2");
        assertEquals(WorldStateJson.write(st), WorldStateJson.write(back), "nothing changes on a reload");
        assertNotNull(o);
    }

    @Test
    void aWallPlanSurvivesASaveRoundTrip()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        town(st, n, "s1", 0, 0, 20);
        outpost(st, n, "o1", 20, 0, "s1");
        final OutpostRecord r = st.outposts.get("o1");
        r.purpose = "defense";
        final com.aexm.colonynations.outpost.wall.WallPlan p = new com.aexm.colonynations.outpost.wall.WallPlanner(
            com.aexm.colonynations.outpost.wall.WallPlannerTest.example()).run().plan(-40, 80, 5,
            com.aexm.colonynations.outpost.wall.WallPlannerTest.bearing(200), 8);
        p.day = 7;
        p.buildingsHash = 1234;
        p.real = true;
        p.gateTarget = "road";
        r.wall = p;
        final String json = WorldStateJson.write(st);
        final WorldState back = WorldStateJson.read(json, w -> { });
        final com.aexm.colonynations.outpost.wall.WallPlan b = back.outposts.get("o1").wall;
        assertNotNull(b);
        assertEquals(36, b.loop.size());
        assertEquals(5, b.count(com.aexm.colonynations.outpost.wall.Piece.NONE));
        assertEquals(1, b.gates.size());
        assertEquals(6, b.towers.size());
        assertEquals("road", b.gateTarget);
        assertEquals(1234, b.buildingsHash);
        assertEquals(json, WorldStateJson.write(back), "nothing changes on a reload");
        final OutpostRecord old = new OutpostRecord();
        old.repair();
        assertNull(old.wall, "an older record loads without a plan");
    }

    @Test
    void aSaveFromAnOlderBuildRebuildsTheRecordFromTheRole()
    {
        // An older build drops Settlement.kind and WorldState.outposts but keeps the role (design 2.3 "Downgrade").
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        town(st, n, "s1", 0, 0, 20);
        town(st, n, "s2", 100, 0, 20);
        final Settlement o = outpost(st, n, "o1", 90, 0, "s1");
        o.foundedDay = 30;
        final com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(WorldStateJson.write(st)).getAsJsonObject();
        json.remove("outposts");
        json.getAsJsonObject("settlements").getAsJsonObject("o1").remove("kind");
        final WorldState back = WorldStateJson.read(json.toString(), w -> { });
        final Settlement b = back.settlement("o1");
        assertEquals(Outposts.KIND, b.kind);
        assertEquals(Outposts.ROLE, b.role);
        final OutpostRecord r = back.outposts.get("o1");
        assertNotNull(r);
        assertTrue(r.rebuilt);
        assertEquals("s2", r.parent, "the nearest own settlement that is not an outpost");
        assertEquals(30, r.foundedDay);
        assertEquals("unknown", r.purpose);

        // A record whose settlement is gone is dropped; a parent lost to another faction is replaced.
        back.outposts.put("ghost", new OutpostRecord());
        back.settlement("s2").nation = "f9";
        back.nation("f1").settlements.remove("s2");
        assertEquals(0, Outposts.refresh(back));
        assertFalse(back.outposts.containsKey("ghost"));
        assertEquals("s1", back.outposts.get("o1").parent);
    }

    // ------------------------------------------------------------------------------------------------ module off

    @Test
    void withTheModuleOffNothingIsFoundedAndASimulationWithoutOutpostsIsUnchanged()
    {
        final WorldState st = new WorldState();
        final Nation n = faction(st, "f1", NationKind.AI);
        n.treasury.put(Treasury.CURRENCY, 500.0);
        town(st, n, "s1", 0, 0, 20);
        final String before = WorldStateJson.write(st);
        final Outposts.Settings off = Outposts.settings.withEnabled(false);
        final Outposts.Check c = Outposts.check(st, content(), n, site(20, 0), off, terrain(1.5), 0);
        assertEquals(List.of(Outposts.Failure.DISABLED), c.failures());
        assertNull(Outposts.found(st, content(), n, c, site(20, 0), null, 0));
        assertEquals(before, WorldStateJson.write(st), "a refused founding changes nothing");

        // A world without outposts simulates the same with the module on and off.
        final Map<Boolean, String> runs = new java.util.HashMap<>();
        for (final boolean on : new boolean[] {true, false})
        {
            Outposts.settings = Outposts.Settings.defaults().withEnabled(on);
            final WorldState w = WorldStateJson.read(before, x -> { });
            final BuildPlanner planner = new BuildPlanner(content(), List.of()).government(n.government);
            for (int day = 0; day < 60; day++)
            {
                Economy.simulateDay(w.settlement("s1"), content(), null, planner, 0);
            }
            runs.put(on, WorldStateJson.write(w));
        }
        assertEquals(runs.get(true), runs.get(false));
    }

    /**
     * Design 6 step 3 worked example (Phase 3c): three huts with 4 jobs, 3 settlers fill 3 of them; the empty miner's job
     * pulls one person from the parent (4 people, room for 4 more); nobody comes while an idle person could take the job,
     * at the cap, or when the parent would fall below the 5 it keeps.
     */
    @Test
    void oneFromTheParentPerEmptyJob()
    {
        assertTrue(Outposts.wantsPerson(3, 8, 1, 0), "the empty miner's job pulls one person");
        assertFalse(Outposts.wantsPerson(4, 8, 0, 0), "every job filled");
        assertFalse(Outposts.wantsPerson(4, 8, 1, 1), "an idle person here can take it");
        assertTrue(Outposts.wantsPerson(4, 8, 2, 1), "two empty jobs, one idle person");
        assertFalse(Outposts.wantsPerson(8, 8, 3, 0), "at the population cap");
        assertTrue(Outposts.parentCanSend(content(), 6));
        assertFalse(Outposts.parentCanSend(content(), 5), "the parent keeps 5");
    }

    /**
     * Phase 3c part 2 (design 13): the Outpost bookmark list holds only the player's own faction's real outposts, as
     * "dimension|colonyId", sorted; nothing for a stranger, an AI faction's outposts, simulated outposts or the module off.
     */
    @Test
    void bookmarkListIsOwnRealOutpostsOnly()
    {
        final WorldState st = new WorldState();
        final Nation mine = faction(st, "pf", NationKind.PLAYER);
        mine.members.put("u1", com.aexm.colonynations.faction.FactionRank.SOVEREIGN);
        mine.members.put("u2", com.aexm.colonynations.faction.FactionRank.MEMBER);
        final Nation ai = faction(st, "ai", NationKind.AI);
        town(st, mine, "home", 0, 0, 20);
        town(st, ai, "aihome", 100, 0, 20);
        final Settlement real2 = outpost(st, mine, "o2", 10, 0, "home");
        real2.state = SettlementState.REAL;
        real2.colonyId = 7;
        final Settlement real1 = outpost(st, mine, "o1", 0, 10, "home");
        real1.state = SettlementState.REAL;
        real1.colonyId = 12;
        outpost(st, mine, "o3", -10, 0, "home"); // simulated: no colony to open
        final Settlement aiReal = outpost(st, ai, "o4", 110, 0, "aihome");
        aiReal.state = SettlementState.REAL;
        aiReal.colonyId = 9;

        assertEquals(List.of(DIM + "|12", DIM + "|7"), Outposts.colonyKeys(st, "u1"));
        assertEquals(List.of(DIM + "|12", DIM + "|7"), Outposts.colonyKeys(st, "u2"), "every member sees the bookmark");
        assertTrue(Outposts.colonyKeys(st, "stranger").isEmpty());
        assertTrue(Outposts.colonyKeys(st, null).isEmpty());
        Outposts.settings = Outposts.Settings.defaults().withEnabled(false);
        assertTrue(Outposts.colonyKeys(st, "u1").isEmpty(), "module off");
    }
}
