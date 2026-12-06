package com.aexm.colonynations.territory;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.ExpansionDriveDef;
import com.aexm.colonynations.faction.FactionRoad;
import com.aexm.colonynations.government.GovState;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Factions module 03 Phase 1: grid, terrain cost, propagation and the realism passes (docs/territory/design.md). */
class TerritoryTest
{
    static final Content CONTENT = TestContent.get();
    static final TerrainRules RULES = new TerrainRules(CONTENT.terrainCosts.values());
    static final Influence.Params P = Influence.Params.defaults();

    /** A synthetic world: biome tags and surface height per chunk; records every chunk it was asked about. */
    static final class World implements TerritoryEngine.Sampler
    {
        final BiFunction<Integer, Integer, Set<String>> tags;
        final BiFunction<Integer, Integer, Integer> height;
        final Set<Long> asked = new HashSet<>();

        World(final BiFunction<Integer, Integer, Set<String>> tags, final BiFunction<Integer, Integer, Integer> height)
        {
            this.tags = tags;
            this.height = height;
        }

        @Override
        public boolean sample(final int x, final int z, final TerrainCache cache)
        {
            asked.add(Grid.key(x, z));
            final int h = height.apply(x, z);
            cache.put(x, z, RULES.classify(tags.apply(x, z), h, h), h, false);
            return true;
        }
    }

    static World flat()
    {
        return new World((x, z) -> Set.of("c:is_plains"), (x, z) -> 64);
    }

    static Influence.FactionInput faction(final String id, final double s, final boolean naval, final int... xz)
    {
        final Influence.FactionInput f = new Influence.FactionInput(id, Influence.lambda(P, 1.0), naval);
        for (int i = 0; i < xz.length; i += 2)
        {
            f.sources.add(new Influence.Source(id + i, xz[i], xz[i + 1], s));
        }
        return f;
    }

    static TerritoryEngine run(final World w, final Influence.FactionInput... factions)
    {
        final TerritoryEngine e = new TerritoryEngine(RULES, P);
        e.setInputs(List.of(factions));
        runToIdle(e, w);
        return e;
    }

    static void runToIdle(final TerritoryEngine e, final World w)
    {
        for (int i = 0; i < 100000 && !e.step(50_000_000L, w); i++)
        {
            // keep going
        }
        assertTrue(e.idle());
    }

    @Test
    void gridPacksNegativeChunks()
    {
        final long k = Grid.key(-5, 7);
        assertEquals(-5, Grid.x(k));
        assertEquals(7, Grid.z(k));
        final Grid.Floats f = new Grid.Floats(0f);
        f.set(-33, 40, 2.5f);
        assertEquals(2.5f, f.get(-33, 40));
        assertEquals(0f, f.get(-32, 40));
        assertEquals(1, f.regionCount());
    }

    @Test
    void terrainRulesFollowTheSpecTable()
    {
        final int ocean = RULES.classify(Set.of("c:is_ocean"), 62, 40);
        assertEquals(20.0, RULES.cost(ocean, 0, false, false));
        assertEquals(6.0, RULES.cost(ocean, 0, true, false));
        assertEquals(TerrainRules.WATER_OCEAN, RULES.water(ocean));
        assertEquals(3.0, RULES.cost(RULES.classify(Set.of("c:is_river"), 62, 59), 0, false, false));
        assertEquals(1.5, RULES.cost(RULES.classify(Set.of("c:is_forest"), 70, 70), 0, false, false));
        assertEquals(2.5, RULES.cost(RULES.classify(Set.of("c:is_swamp"), 63, 63), 0, false, false));
        assertEquals(2.0, RULES.cost(RULES.classify(Set.of("c:is_desert"), 70, 70), 0, false, false));
        final int plains = RULES.classify(Set.of("c:is_plains"), 64, 64);
        assertEquals(1.0, RULES.cost(plains, 0, false, false));
        assertEquals(0.5, RULES.cost(plains, 0, false, true), "road");
        // An untagged (modded) biome is open land; a lake 3+ deep is crossed like a river.
        assertEquals(plains, RULES.classify(Set.of("terralith:some_biome"), 64, 64));
        assertEquals(3.0, RULES.cost(RULES.classify(Set.of("c:is_plains"), 62, 58), 0, false, false));
        // Slope bands: hills from 0.3, mountains 4 to 8 between 0.6 and 1.5.
        assertEquals(2.0, RULES.cost(plains, 0.4, false, false));
        assertEquals(4.0, RULES.cost(plains, 0.6, false, false));
        assertEquals(6.0, RULES.cost(plains, 1.05, false, false), 1e-9);
        assertEquals(8.0, RULES.cost(plains, 2.0, false, false));
        final int mountain = RULES.classify(Set.of("c:is_mountain"), 120, 120);
        assertEquals(4.0, RULES.cost(mountain, 0, false, false));
        assertEquals(8.0, RULES.cost(mountain, 1.5, false, false));
    }

    @Test
    void strengthFormulaWorkedExample()
    {
        // design.md 3.1: a Sultanate capital town of 40 people at Stability 60.
        final ExpansionDriveDef d = CONTENT.expansionDrives.get("sultanate");
        final double s = Influence.strength(P, 2, true, 40, d.strength, 60);
        // 2.0 x 1.5 x (1 + 0.5 x 0.4) x 1.25 x (0.75 + 0.3) = 2 x 1.5 x 1.2 x 1.25 x 1.05 = 4.725
        assertEquals(4.725, s, 1e-9);
        assertEquals(10.0, Influence.lambda(P, d.reach), 1e-9);
        assertEquals(10.0 * Math.log(4.725 / 0.25), Influence.maxDistance(s, 10.0, 0.25), 1e-9);
    }

    @Test
    void everyGovernmentHasADriveFromTheSpecTable()
    {
        final Map<String, String> spec = Map.ofEntries(Map.entry("military_order_state", "high"), Map.entry("sapa_empire", "high"),
            Map.entry("sultanate", "high"), Map.entry("monarchy", "moderate"), Map.entry("jarldom", "moderate"),
            Map.entry("holy_lordship", "moderate"), Map.entry("merchant_republic", "low_trade"), Map.entry("polis", "low_trade"),
            Map.entry("shogunate", "low_consolidating"), Map.entry("clan_chiefdom", "low_consolidating"),
            Map.entry("ecclesiastical_principality", "low_consolidating"), Map.entry("pharaonic_throne", "low_consolidating"),
            Map.entry("mining_free_town", "low_consolidating"));
        assertEquals(13, CONTENT.expansionDrives.size());
        for (final var e : spec.entrySet())
        {
            final ExpansionDriveDef d = CONTENT.expansionDrives.get(e.getKey());
            assertNotNull(d, e.getKey());
            assertEquals(e.getValue(), d.tier, e.getKey());
            assertFalse(d.basis.isEmpty(), e.getKey() + " cites the Historical Basis");
        }
        assertTrue(CONTENT.expansionDrives.get("jarldom").naval);
        assertFalse(CONTENT.expansionDrives.get("monarchy").naval);
    }

    @Test
    void flatLandSplitsAtTheMidpoint()
    {
        final TerritoryEngine e = run(flat(), faction("a", 8, false, 0, 0), faction("b", 8, false, 40, 0));
        assertEquals("a", e.map.ownerAt(18, 0));
        assertEquals("b", e.map.ownerAt(22, 0));
        assertEquals("a", e.map.ownerAt(0, 0));
        assertTrue(e.map.contested(20, 0), "equal strength at the midpoint is contested");
    }

    /** design.md 6.1: the border lands on the ridge, not at the geometric midpoint (x = 20). */
    @Test
    void bordersFollowAMountainRidge()
    {
        final World ridge = new World((x, z) -> Set.of("c:is_plains"), (x, z) -> switch (x)
        {
            case 26, 28 -> 100;
            case 27 -> 130;
            default -> 64;
        });
        final TerritoryEngine e = run(ridge, faction("a", 8, false, 0, 0), faction("b", 8, false, 40, 0));
        // The slope of a chunk is its largest rise to a side neighbour, so x = 25 and x = 29 (the ridge's feet) are
        // steep too: the ridge band is x = 25..29.
        for (int x = 18; x <= 24; x++)
        {
            assertEquals("a", e.map.ownerAt(x, 0), "x=" + x + " stays with a: b's influence cannot cross the ridge");
        }
        for (int x = 25; x <= 27; x++)
        {
            assertNull(e.map.ownerAt(x, 0), "x=" + x + ": the crest is no one's");
        }
        assertEquals("b", e.map.ownerAt(28, 0));
        assertEquals("b", e.map.ownerAt(30, 0));
        assertFalse(e.map.contested(22, 0));
        assertEquals(8.0, e.cost(27, 0, "a"), 1e-9);
    }

    /** design.md 6.2: an ocean strait stops a faction without naval capacity; naval capacity reaches the far shore. */
    @Test
    void anOceanBlocksExpansionWithoutNavalCapacity()
    {
        final BiFunction<Integer, Integer, Set<String>> sea = (x, z) -> x >= 12 && x <= 14 ? Set.of("c:is_ocean") : Set.of("c:is_plains");
        final BiFunction<Integer, Integer, Integer> h = (x, z) -> x >= 12 && x <= 14 ? 62 : 64;
        final TerritoryEngine landlocked = run(new World(sea, h), faction("a", 20, false, 0, 0));
        assertEquals("a", landlocked.map.ownerAt(11, 0));
        for (int x = 15; x <= 20; x++)
        {
            assertNull(landlocked.map.ownerAt(x, 0), "x=" + x + " across the strait");
        }
        final TerritoryEngine seafaring = run(new World(sea, h), faction("a", 20, true, 0, 0));
        assertEquals("a", seafaring.map.ownerAt(16, 0));
        assertEquals("a", seafaring.map.ownerAt(13, 0));
    }

    @Test
    void bordersSnapToARiverBank()
    {
        final World river = new World((x, z) -> x == 17 ? Set.of("c:is_river") : Set.of("c:is_plains"), (x, z) -> x == 17 ? 62 : 64);
        // a is stronger: without the snap its land would run past the river (design.md 3.3 worked example).
        final TerritoryEngine e = run(river, faction("a", 12, false, 0, 0), faction("b", 6, false, 34, 0));
        assertEquals("a", e.map.ownerAt(15, 0));
        assertEquals("b", e.map.ownerAt(18, 0), "b keeps its own bank");
        final TerritoryEngine flat = run(flat(), faction("a", 12, false, 0, 0), faction("b", 6, false, 34, 0));
        assertEquals("a", flat.map.ownerAt(18, 0), "without the river a wins x = 18");
    }

    @Test
    void hysteresisNeedsThreeEvaluationsAndStopsFlicker()
    {
        final World w = flat();
        final TerritoryEngine e = new TerritoryEngine(RULES, P);
        e.setInputs(List.of(faction("a", 8, false, 0, 0), faction("b", 8, false, 40, 0)));
        runToIdle(e, w);
        assertEquals("a", e.map.ownerAt(19, 0));
        // b grows: x = 19 now favours b by more than 10%.
        e.setInputs(List.of(faction("a", 8, false, 0, 0), faction("b", 12, false, 40, 0)));
        runToIdle(e, w);
        assertEquals("a", e.map.ownerAt(19, 0), "first evaluation: challenger pending");
        assertEquals(1, e.map.pendingCount(19, 0));
        e.requestEvaluation();
        runToIdle(e, w);
        assertEquals("a", e.map.ownerAt(19, 0), "second evaluation");
        e.requestEvaluation();
        runToIdle(e, w);
        assertEquals("b", e.map.ownerAt(19, 0), "third evaluation: changes hands");
        // Flicker: b swings up and down every evaluation; a chunk a holds is never handed over.
        final TerritoryEngine f = new TerritoryEngine(RULES, P);
        f.setInputs(List.of(faction("a", 8, false, 0, 0), faction("b", 8, false, 40, 0)));
        runToIdle(f, w);
        f.drainChanges();
        int changes = 0;
        for (int i = 0; i < 6; i++)
        {
            f.setInputs(List.of(faction("a", 8, false, 0, 0), faction("b", i % 2 == 0 ? 12 : 8, false, 40, 0)));
            runToIdle(f, w);
            changes += (int) f.drainChanges().stream().filter(c -> Grid.x(c.chunk()) == 19 && Grid.z(c.chunk()) == 0).count();
        }
        assertEquals(0, changes);
        assertEquals("a", f.map.ownerAt(19, 0));
    }

    @Test
    void colonyClaimsAlwaysSitInsideTheirOwnTerritory()
    {
        final Influence.FactionInput a = faction("a", 8, false, 0, 0);
        a.colonies.add(7);
        final Influence.FactionInput b = faction("b", 12, false, 20, 0);
        final TerritoryEngine e = new TerritoryEngine(RULES, P);
        // Colony 7 (a's) claims a chunk deep in b's land, next to b's centre.
        e.claims.set(17, 0, 7);
        e.setInputs(List.of(a, b));
        runToIdle(e, flat());
        assertEquals("a", e.map.ownerAt(17, 0));
        assertEquals("b", e.map.ownerAt(20, 0));
        assertEquals("b", e.map.ownerAt(16, 0));
    }

    @Test
    void enclavesWithoutASettlementAreAbsorbedAndSpikesSmoothed()
    {
        final TerrainCache t = new TerrainCache();
        for (int x = -5; x <= 40; x++)
        {
            for (int z = -10; z <= 10; z++)
            {
                t.put(x, z, RULES.classify(Set.of(), 64, 64), 64, false);
            }
        }
        final TerritoryMap map = new TerritoryMap();
        final InfluenceField a = new InfluenceField("a", "x");
        final InfluenceField b = new InfluenceField("b", "y");
        for (int x = -5; x <= 40; x++)
        {
            for (int z = -10; z <= 10; z++)
            {
                b.influence.set(x, z, 1.0f);
                final boolean home = x <= 3;
                final boolean island = x >= 20 && x <= 24 && Math.abs(z) <= 2;
                a.influence.set(x, z, home || island ? 2.0f : (x == 30 && z == 5 ? 1.2f : 0.5f));
            }
        }
        final Grid.Shorts forced = new Grid.Shorts();
        forced.set(0, 0, (short) map.index("a"));
        forced.set(35, 0, (short) map.index("b"));
        final OwnershipJob job = new OwnershipJob(map, t, RULES, P, List.of(a, b), forced);
        assertTrue(job.run(Long.MAX_VALUE));
        assertEquals("a", map.ownerAt(0, 0));
        assertEquals("b", map.ownerAt(22, 0), "a's piece without a settlement goes to the runner-up");
        assertEquals("b", map.ownerAt(30, 5), "a one-chunk spike is smoothed away");
    }

    @Test
    void theAlgorithmOnlyAsksForChunksInTheFootprint()
    {
        final World w = flat();
        final TerritoryEngine e = run(w, faction("a", 8, false, 100, 100));
        final double r = Math.ceil(Influence.maxDistance(8, 8.0, 0.25));
        for (final long k : w.asked)
        {
            final double dx = Grid.x(k) - 100;
            final double dz = Grid.z(k) - 100;
            assertTrue(dx * dx + dz * dz <= r * r, "asked outside the footprint: " + Grid.x(k) + "," + Grid.z(k));
        }
        assertEquals(w.asked.size(), e.terrain.sampledCount());
    }

    @Test
    void timeSlicedRunsGiveTheSameBorders()
    {
        final BiPredicate<TerritoryEngine, TerritoryEngine> same = (x, y) -> {
            for (int cx = -30; cx <= 70; cx++)
            {
                for (int cz = -30; cz <= 30; cz++)
                {
                    if (!java.util.Objects.equals(x.map.ownerAt(cx, cz), y.map.ownerAt(cx, cz)))
                    {
                        return false;
                    }
                }
            }
            return true;
        };
        final World w = new World((x, z) -> (x + z) % 7 == 0 ? Set.of("c:is_forest") : Set.of("c:is_plains"), (x, z) -> 64 + (x * 3 + z) % 5);
        final TerritoryEngine whole = run(w, faction("a", 8, false, 0, 0, 10, 10), faction("b", 6, false, 40, 0));
        final TerritoryEngine sliced = new TerritoryEngine(RULES, P);
        sliced.setInputs(List.of(faction("a", 8, false, 0, 0, 10, 10), faction("b", 6, false, 40, 0)));
        int steps = 0;
        while (!sliced.step(20_000L, w) && steps < 1_000_000)
        {
            steps++;
        }
        assertTrue(steps > 10, "the work was split over many steps");
        assertTrue(same.test(whole, sliced));
    }

    /**
     * Territory 5.1 (design section 11.8): a sampler that hands every chunk to a "worker" (here a queue answered a few
     * chunks per step, out of order) gives the same borders as sampling at once; the engine waits instead of sampling
     * a deferred chunk itself, never asks for one twice, and samples again itself after {@code forgetDeferred}.
     */
    @Test
    void deferredSamplesGiveTheSameBordersAndAreNeverAskedTwice()
    {
        final World w = new World((x, z) -> (x * 5 + z) % 9 == 0 ? Set.of("c:is_mountain") : Set.of("c:is_plains"), (x, z) -> 64 + (x + 2 * z) % 4);
        final TerritoryEngine whole = run(w, faction("a", 8, false, 0, 0), faction("b", 6, false, 30, 5));
        final java.util.ArrayDeque<Long> queue = new java.util.ArrayDeque<>();
        final Set<Long> handed = new HashSet<>();
        final int[] twice = {0};
        final int[] direct = {0};
        final TerritoryEngine.Sampler async = new TerritoryEngine.Sampler()
        {
            @Override
            public boolean sample(final int x, final int z, final TerrainCache cache)
            {
                direct[0]++;
                return w.sample(x, z, cache);
            }

            @Override
            public boolean defer(final int x, final int z)
            {
                if (!handed.add(Grid.key(x, z)))
                {
                    twice[0]++;
                }
                queue.add(Grid.key(x, z));
                return true;
            }
        };
        final TerritoryEngine e = new TerritoryEngine(RULES, P);
        e.setInputs(List.of(faction("a", 8, false, 0, 0), faction("b", 6, false, 30, 5)));
        int steps = 0;
        final java.util.SplittableRandom rnd = new java.util.SplittableRandom(7);
        while (!e.step(200_000L, async) && steps < 1_000_000)
        {
            steps++;
            // The worker answers up to 40 chunks between slices, newest first now and then (order must not matter).
            for (int i = 0; i < 40 && !queue.isEmpty(); i++)
            {
                final long k = rnd.nextInt(4) == 0 ? queue.pollLast() : queue.pollFirst();
                w.sample(Grid.x(k), Grid.z(k), e.terrain);
            }
        }
        assertTrue(e.idle());
        assertEquals(0, direct[0], "no chunk was sampled on the engine's thread");
        assertEquals(0, twice[0], "no chunk was handed to the worker twice");
        assertTrue(e.waits() > 0, "the engine waited for the worker");
        assertEquals(handed.size(), e.deferredTotal());
        assertEquals(0, e.deferredCount());
        for (int cx = -30; cx <= 60; cx++)
        {
            for (int cz = -30; cz <= 35; cz++)
            {
                assertEquals(whole.map.ownerAt(cx, cz), e.map.ownerAt(cx, cz), "owner at " + cx + " " + cz);
            }
        }

        // A worker that stops answering: forgetDeferred hands its chunks back and the engine samples them itself.
        final TerritoryEngine stuck = new TerritoryEngine(RULES, P);
        stuck.setInputs(List.of(faction("a", 8, false, 200, 0)));
        final boolean[] workerUp = {true};
        final TerritoryEngine.Sampler dying = new TerritoryEngine.Sampler()
        {
            @Override
            public boolean sample(final int x, final int z, final TerrainCache cache)
            {
                return w.sample(x, z, cache);
            }

            @Override
            public boolean defer(final int x, final int z)
            {
                return workerUp[0];
            }
        };
        for (int i = 0; i < 50; i++)
        {
            stuck.step(200_000L, dying);
        }
        assertFalse(stuck.idle(), "waiting for answers that never come");
        assertTrue(stuck.deferredCount() > 0);
        workerUp[0] = false;
        stuck.forgetDeferred();
        for (int i = 0; i < 100000 && !stuck.step(50_000_000L, dying); i++)
        {
            // keep going
        }
        assertTrue(stuck.idle());
        assertEquals("a", stuck.map.ownerAt(200, 0));
    }

    @Test
    void saveRoundTripKeepsOwnersTerrainAndClaims() throws Exception
    {
        final Influence.FactionInput a = faction("a", 8, false, 0, 0);
        a.colonies.add(3);
        final TerritoryEngine e = new TerritoryEngine(RULES, P);
        e.claims.set(2, 1, 3);
        e.setInputs(List.of(a, faction("b", 8, false, 40, 0)));
        runToIdle(e, flat());
        final byte[] bytes = TerritoryCodec.write(e);
        final TerritoryEngine back = new TerritoryEngine(RULES, P);
        assertNull(TerritoryCodec.read(back, bytes));
        assertEquals(e.terrain.sampledCount(), back.terrain.sampledCount());
        assertEquals(3, back.claims.get(2, 1));
        assertEquals(e.map.factions, back.map.factions);
        for (int x = -10; x <= 50; x++)
        {
            assertEquals(e.map.ownerAt(x, 0), back.map.ownerAt(x, 0));
            assertEquals(e.map.contested(x, 0), back.map.contested(x, 0));
        }
        assertEquals(e.map.topInfluence(5, 0), back.map.topInfluence(5, 0));
    }

    @Test
    void roadsExtendControl()
    {
        final Influence.FactionInput a = faction("a", 8, false, 0, 0);
        final Influence.FactionInput withRoad = faction("a", 8, false, 0, 0);
        TerritoryInputs.line(0, 0, 40, 0, withRoad.roads);
        final double plain = run(flat(), a).field("a").at(20, 0);
        final double road = run(flat(), withRoad).field("a").at(20, 0);
        assertTrue(road > plain, "a road carries influence further: " + road + " vs " + plain);
    }

    private static Settlement town(final WorldState w, final Nation n, final String id, final int x, final int z)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.x = x;
        s.z = z;
        n.settlements.add(id);
        w.settlements.put(id, s);
        return s;
    }

    /** design.md 3.1: what becomes a source, the strength formula with the faction's data, naval capacity, roads. */
    @Test
    void inputsComeFromTheWorldState()
    {
        final WorldState w = new WorldState();
        w.day = 10;
        final Nation n = new Nation();
        n.id = "m";
        n.government = "monarchy";
        n.gov = new GovState();
        n.gov.stability = 60;
        w.nations.put(n.id, n);
        final Settlement cap = town(w, n, "cap", 100, 100);
        cap.tier = SettlementTier.VILLAGE;
        cap.population = 50;
        cap.colonyId = 7;
        n.capital = cap.id;
        town(w, n, "far", 1000, 100);
        town(w, n, "ruin", 500, 500).state = SettlementState.RUIN;
        town(w, n, "nether", 0, 0).dimension = "minecraft:the_nether";
        n.roads.add(new FactionRoad("cap", "far", 0, 5));
        n.roads.add(new FactionRoad("cap", "ruin", 0, 20));
        final Nation ended = new Nation();
        ended.id = "gone";
        ended.endedDay = 3;
        w.nations.put(ended.id, ended);
        town(w, ended, "old", 0, 0);

        final List<Influence.FactionInput> in = TerritoryInputs.build(w, CONTENT, P, "minecraft:overworld", w.day);
        assertEquals(1, in.size(), "an ended faction projects nothing");
        final Influence.FactionInput f = in.get(0);
        assertEquals(2, f.sources.size(), "ruins and other dimensions are not sources");
        // Village 1.5 x capital 1.5 x (1 + 0.5 x 50/100) x monarchy 1.0 x (0.75 + 0.5 x 0.6) = 1.5 x 1.5 x 1.25 x 1.05.
        assertEquals(1.5 * 1.5 * 1.25 * 1.05, f.sources.get(0).strength(), 1e-9);
        assertEquals(6, f.sources.get(0).x());
        assertEquals(Set.of(7), f.colonies);
        assertFalse(f.naval, "a monarchy without the Seafaring trait has no naval capacity");
        assertTrue(f.roads.contains(Grid.key(30, 6)), "the finished road is drawn");
        assertFalse(f.roads.contains(Grid.key(20, 20)), "the unfinished road is not");

        n.gov.traits.add(TerritoryInputs.SEAFARING);
        assertTrue(TerritoryInputs.build(w, CONTENT, P, "minecraft:overworld", w.day).get(0).naval, "Seafaring gives naval capacity");
    }
}
