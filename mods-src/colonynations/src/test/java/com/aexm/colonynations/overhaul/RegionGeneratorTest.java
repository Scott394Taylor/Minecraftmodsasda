package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.data.TerrainCostDef;
import com.aexm.colonynations.overhaul.region.BiomeProfiles;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.ParcelSample;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionGenerator;
import com.aexm.colonynations.overhaul.region.RegionNames;
import com.aexm.colonynations.overhaul.region.RegionParams;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.region.RegionStoreCodec;
import com.aexm.colonynations.territory.TerrainRules;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Spec 10 Phase 1 (docs/overhaul/design.md section 1.1): the worked examples of site suitability, region growth and
 * provinces, islands and open ocean, determinism whatever the order cells are generated in, the store's save format
 * and region ownership (section 1.2, D-V18).
 */
class RegionGeneratorTest
{
    /** Terrain of one parcel in a synthetic world. */
    record T(Set<String> tags, int surface, int floor)
    {
        static T plains(final int h)
        {
            return new T(Set.of("c:is_plains"), h, h);
        }

        static T ocean()
        {
            return new T(Set.of("c:is_ocean"), 63, 40);
        }
    }

    static TerrainCostDef rule(final String id, final String type, final int priority, final double cost, final String water, final String... tags)
    {
        final TerrainCostDef d = new TerrainCostDef();
        d.id = id;
        d.type = type;
        d.priority = priority;
        d.cost = cost;
        d.water = water;
        d.tags = new ArrayList<>(List.of(tags));
        return d;
    }

    static final TerrainRules RULES = new TerrainRules(List.of(
        rule("ocean", "biome", 10, 20.0, "ocean", "c:is_ocean"),
        rule("river", "biome", 20, 3.0, "river", "c:is_river"),
        rule("lake", "depth", 30, 3.0, "river"),
        rule("ridge", "biome", 40, 4.0, null, "test:ridge"),
        rule("forest", "biome", 80, 1.5, null, "c:is_forest"),
        rule("plain", "biome", 1000, 1.0, null)));

    static final BiomeProfiles PROFILES = new BiomeProfiles(List.of(
        new BiomeProfiles.Profile("ocean", 10, List.of("c:is_ocean"), 0.2, 0, 0, 0, 0, 0.8),
        new BiomeProfiles.Profile("river", 20, List.of("c:is_river"), 0.9, 0.6, 0.2, 0.1, 0, 1.0),
        new BiomeProfiles.Profile("forest", 60, List.of("c:is_forest"), 0.8, 0.2, 1.0, 0.6, 0.4, 0.5),
        new BiomeProfiles.Profile("plains", 70, List.of("c:is_plains"), 1.0, 0.9, 0.3, 0.2, 0, 0.6),
        new BiomeProfiles.Profile("other", 1000, List.of(), 0.5, 0.3, 0.3, 0.3, 0.1, 0.3)));

    static final RegionNames NAMES = new RegionNames(List.of("Ash", "Elm"), List.of("vale", "ford"), List.of("North"), List.of(" March"));

    static RegionGenerator.Sampler sampler(final BiFunction<Integer, Integer, T> world)
    {
        return (px, pz) -> {
            final T t = world.apply(px, pz);
            final int rule = RULES.classify(t.tags(), t.surface(), Math.min(t.surface(), t.floor()));
            return ParcelSample.pack(rule, PROFILES.classify(t.tags()), 0, false, t.surface(), Math.max(0, t.surface() - t.floor()));
        };
    }

    static RegionGenerator gen(final RegionParams p, final BiFunction<Integer, Integer, T> world)
    {
        return new RegionGenerator(p, RULES, PROFILES, NAMES, 12345L, sampler(world));
    }

    // ------------------------------------------------------------------------------------------------ suitability

    @Test
    void suitabilityWorkedExampleOfDesign11()
    {
        final RegionParams p = RegionParams.defaults();
        final double a = RegionGenerator.suit(p, RegionGenerator.flat(p, 2.4), 1.0, 1.0, RegionGenerator.resources(1.4));
        final double b = RegionGenerator.suit(p, RegionGenerator.flat(p, 5.6), 0.5, 0.8, RegionGenerator.resources(2.0));
        assertEquals(0.70, RegionGenerator.flat(p, 2.4), 1e-9);
        assertEquals(0.30, RegionGenerator.flat(p, 5.6), 1e-9);
        assertEquals(0.788, Math.round(a * 1000) / 1000.0, 1e-9, "suit(A)");
        assertEquals(0.523, Math.round(b * 1000) / 1000.0, 1e-9, "suit(B)");
        assertTrue(a > b, "A is the site");
    }

    @Test
    void aFlatPlainBesideARiverScoresTheFormulaAndWaterOrRoughGroundScoresZero()
    {
        final RegionGenerator g = gen(RegionParams.defaults(), (x, z) -> x == 1 && z == 0 ? new T(Set.of("c:is_river"), 64, 60) : T.plains(64));
        // 24 dry plains parcels at 0.9 + 0.3 + 0.2 + 0 = 1.4 each, one river parcel giving fish 1.0: (24 x 1.4 + 1.0) / 25 = 1.384
        final RegionParams p = g.params();
        final double expected = RegionGenerator.suit(p, 1.0, 1.0, 1.0, RegionGenerator.resources(1.384));
        assertEquals(expected, g.score(0, 0), 1e-9);
        assertEquals(0.0, g.score(1, 0), "a candidate standing on water scores 0");
        final RegionGenerator rough = gen(RegionParams.defaults(), (x, z) -> T.plains(64 + ((x + z) % 2 == 0 ? 10 : -10)));
        assertEquals(0.0, rough.score(0, 0), "roughness 10 is above levelledRoughness 7");
    }

    // ------------------------------------------------------------------------------------------------ growth

    /** P = 1 so parcels are chunks as in the worked example; land strip |z| <= 3 in the sea, ridge at x 29..31. */
    static T ridgeWorld(final int x, final int z)
    {
        if (Math.abs(z) > 3 || x < -10 || x > 60)
        {
            return T.ocean();
        }
        if (x >= 29 && x <= 31)
        {
            return new T(Set.of("test:ridge"), 64, 64);
        }
        return T.plains(64);
    }

    @Test
    void ridgeWorkedExampleTheBoundarySitsOnTheRidge()
    {
        final RegionParams p = new RegionParams(1, 30, 8, 6, 24, 3, 16, 7.0, 8.0, 0.35, 0.25, 0.20, 0.20);
        final RegionGenerator g = gen(p, RegionGeneratorTest::ridgeWorld);
        g.pinSite(0, 0, 8, 0, 0.8, 1);
        g.pinSite(1, 0, 42, 0, 0.8, 2);
        final RegionGenerator.Field a = g.field(g.site(0, 0));
        final RegionGenerator.Field b = g.field(g.site(1, 0));
        // X = chunk 28: 20 chunks east of A over plain land; 14 west of B, across the 3-chunk ridge: 11 x 1.0 + 3 x 4.0
        assertEquals(20.0, a.dist(28, 0), 1e-6);
        assertEquals(23.0, b.dist(28, 0), 1e-6);
        final CellResult c0 = g.cell(0, 0);
        final CellResult c1 = g.cell(1, 0);
        assertEquals("r0.0", regionOf(c0, p, 28, 0), "X joins A although B is nearer");
        assertEquals("r1.0", regionOf(c1, p, 32, 0), "east of the ridge is B's");
        assertEquals("r1.0", regionOf(c0, p, 29, 0), "the boundary is on the ridge");
        assertNull(regionOf(c0, p, 20, 20), "open ocean far from land belongs to no region");
        assertEquals("r0.0", regionOf(c0, p, 10, 5), "coastal water within coastReach belongs to the region");
    }

    static String regionOf(final CellResult c, final RegionParams p, final int chunkX, final int chunkZ)
    {
        final int cp = p.cellParcels();
        final int px = Math.floorDiv(chunkX, p.parcelChunks()) - c.cellX() * cp;
        final int pz = Math.floorDiv(chunkZ, p.parcelChunks()) - c.cellZ() * cp;
        assertTrue(px >= 0 && pz >= 0 && px < cp && pz < cp, "chunk in the cell");
        final int v = c.parcels()[pz * cp + px];
        return v < 0 ? null : c.parts().get(v).id();
    }

    // ------------------------------------------------------------------------------------------------ islands

    static T islandWorld(final int x, final int z)
    {
        if (x >= 0 && x <= 20 && z >= 0 && z <= 39)
        {
            return T.plains(64);
        }
        if (x >= 24 && x <= 28 && z >= 8 && z <= 12)
        {
            return T.plains(64); // 25 parcels: an island
        }
        if (x >= 24 && x <= 26 && z >= 20 && z <= 22)
        {
            return T.plains(64); // 9 parcels: an islet
        }
        return T.ocean();
    }

    @Test
    void anIslandBecomesItsOwnRegionAndProvinceAndAnIsletStaysWithTheRegionThatReachedIt()
    {
        final RegionParams p = new RegionParams(1, 40, 8, 6, 30, 3, 16, 7.0, 8.0, 0.35, 0.25, 0.20, 0.20);
        final RegionGenerator g = gen(p, RegionGeneratorTest::islandWorld);
        g.pinSite(0, 0, 10, 10, 0.9, 7);
        final CellResult c = g.cell(0, 0);
        assertEquals("r0.0", regionOf(c, p, 10, 30));
        assertEquals("r0.0.i1", regionOf(c, p, 26, 10), "the 25-parcel island");
        assertEquals("r0.0", regionOf(c, p, 25, 21), "the 9-parcel islet");
        assertEquals("r0.0", regionOf(c, p, 22, 30), "coastal water");
        assertNull(regionOf(c, p, 35, 35), "open ocean");
        final CellResult.RegionPart island = c.parts().stream().filter(x -> x.id().equals("r0.0.i1")).findFirst().orElseThrow();
        assertTrue(island.island());
        assertEquals("p0.0.i1", island.province(), "an island is its own province");
        assertEquals(25, island.count());
        final CellResult.ProvincePart ip = c.provinces().stream().filter(x -> x.id().equals("p0.0.i1")).findFirst().orElseThrow();
        assertEquals(List.of("r0.0.i1"), ip.regions());
        assertEquals("r0.0.i1", ip.capital());
    }

    // ------------------------------------------------------------------------------------------------ provinces

    @Test
    void provinceWorkedExampleTheMostSuitableSiteIsTheCapital()
    {
        final RegionGenerator g = gen(RegionParams.defaults(), (x, z) -> T.ocean());
        // province cell (1, 0) covers site cells (2, 0), (3, 0), (2, 1), (3, 1); (3, 1) is open sea
        g.pinSite(2, 0, 2 * 48 + 20, 20, 0.612, 11);
        g.pinSite(3, 0, 3 * 48 + 20, 20, 0.788, 12);
        g.pinSite(2, 1, 2 * 48 + 20, 48 + 20, 0.540, 13);
        final CellResult.ProvincePart pp = g.province(1, 0);
        assertEquals("p1.0", pp.id());
        assertEquals(List.of("r2.0", "r2.1", "r3.0"), pp.regions());
        assertEquals("r3.0", pp.capital());
    }

    @Test
    void aLoneSiteJoinsTheNeighbourWithFewestSitesAndAFullProvinceTakesNoMore()
    {
        final RegionGenerator g = gen(RegionParams.defaults(), (x, z) -> T.ocean());
        // T = province cell (1, 0) with 3 sites; lone sites in province cells (0, 0) and (2, 0); province cell (1, 1) has 2
        g.pinSite(2, 0, 2 * 48 + 20, 20, 0.6, 21);
        g.pinSite(3, 0, 3 * 48 + 20, 20, 0.7, 22);
        g.pinSite(2, 1, 2 * 48 + 20, 68, 0.5, 23);
        g.pinSite(0, 0, 20, 20, 0.9, 24);
        g.pinSite(4, 0, 4 * 48 + 20, 20, 0.4, 25);
        g.pinSite(2, 2, 2 * 48 + 20, 2 * 48 + 20, 0.5, 26);
        g.pinSite(2, 3, 2 * 48 + 20, 3 * 48 + 20, 0.5, 27);
        final CellResult.ProvincePart t = g.province(1, 0);
        assertEquals(List.of("r0.0", "r2.0", "r2.1", "r3.0"), t.regions(), "the lone site west joins (lower x first) and makes 4");
        assertEquals("r0.0", t.capital(), "its site is the most suitable");
        assertEquals("p1.0", g.province(0, 0).id(), "the joined cell reports the province it joined");
        final CellResult.ProvincePart east = g.province(2, 0);
        assertEquals("p2.0", east.id(), "no room left: the lone site east stays a province of 1");
        assertEquals(List.of("r4.0"), east.regions());
        assertEquals(List.of("r2.2", "r2.3"), g.province(1, 1).regions());
    }

    // ------------------------------------------------------------------------------------------------ determinism

    static T rolling(final int x, final int z)
    {
        if (x * 0.07 + Math.sin(z * 0.05) * 3 > 4)
        {
            return T.ocean();
        }
        if (Math.abs(z - 20 * Math.sin(x * 0.05)) < 1)
        {
            return new T(Set.of("c:is_river"), 62, 57);
        }
        final int h = 64 + (int) Math.round(10 * Math.sin(x * 0.15) * Math.cos(z * 0.11) + 3 * Math.sin(x * 0.5 + z * 0.3));
        return new T(Set.of(((x / 9 + z / 7) & 1) == 0 ? "c:is_forest" : "c:is_plains"), h, h);
    }

    static final RegionParams SMALL = new RegionParams(2, 16, 3, 6, 14, 3, 16, 7.0, 8.0, 0.35, 0.25, 0.20, 0.20);

    @Test
    void cellsAreTheSameWhateverOrderTheyAreGeneratedIn()
    {
        final List<int[]> cells = new ArrayList<>();
        for (int z = -2; z <= 2; z++)
        {
            for (int x = -2; x <= 4; x++)
            {
                cells.add(new int[] {x, z});
            }
        }
        final Map<String, CellResult> forward = run(gen(SMALL, RegionGeneratorTest::rolling), cells);
        final List<int[]> reversed = new ArrayList<>(cells);
        java.util.Collections.reverse(reversed);
        final Map<String, CellResult> backward = run(gen(SMALL, RegionGeneratorTest::rolling), reversed);
        final List<int[]> shuffled = new ArrayList<>(cells);
        java.util.Collections.shuffle(shuffled, new java.util.Random(7));
        final RegionGenerator warm = gen(SMALL, RegionGeneratorTest::rolling);
        warm.cell(40, 40); // unrelated work first
        final Map<String, CellResult> random = run(warm, shuffled);
        int regions = 0;
        int none = 0;
        for (final String k : forward.keySet())
        {
            same(forward.get(k), backward.get(k));
            same(forward.get(k), random.get(k));
            regions += forward.get(k).parts().size();
            for (final int v : forward.get(k).parcels())
            {
                if (v < 0)
                {
                    none++;
                }
            }
        }
        assertTrue(regions > cells.size(), "regions found: " + regions);
        assertTrue(none > 0, "the sea in the east belongs to no region");
    }

    static Map<String, CellResult> run(final RegionGenerator g, final List<int[]> cells)
    {
        final Map<String, CellResult> out = new HashMap<>();
        for (final int[] c : cells)
        {
            out.put(c[0] + "," + c[1], g.cell(c[0], c[1]));
        }
        return out;
    }

    static void same(final CellResult a, final CellResult b)
    {
        assertArrayEquals(a.parcels(), b.parcels(), "parcels of cell " + a.cellX() + "," + a.cellZ());
        assertEquals(a.parts().size(), b.parts().size());
        for (int i = 0; i < a.parts().size(); i++)
        {
            final CellResult.RegionPart x = a.parts().get(i);
            final CellResult.RegionPart y = b.parts().get(i);
            assertEquals(x.id(), y.id());
            assertEquals(x.name(), y.name());
            assertEquals(x.province(), y.province());
            assertEquals(x.siteX(), y.siteX());
            assertEquals(x.siteZ(), y.siteZ());
            assertEquals(x.count(), y.count());
            assertArrayEquals(x.sums(), y.sums(), 1e-12);
        }
        assertEquals(a.provinces(), b.provinces());
    }

    // ------------------------------------------------------------------------------------------------ store

    @Test
    void theStoreSurvivesASaveRoundTripAndKeepsEveryCell() throws Exception
    {
        final RegionGenerator g = gen(SMALL, RegionGeneratorTest::rolling);
        final RegionStore store = new RegionStore(SMALL.parcelChunks(), SMALL.cellChunks());
        store.signature = g.signature();
        for (int z = -1; z <= 1; z++)
        {
            for (int x = -1; x <= 1; x++)
            {
                assertTrue(store.apply(g.cell(x, z), i -> "temperate"));
            }
        }
        assertFalse(store.apply(g.cell(0, 0), i -> "temperate"), "a stored cell is never generated again");
        final RegionStore back = RegionStoreCodec.read(RegionStoreCodec.write(store));
        assertEquals(store.cellCount(), back.cellCount());
        assertEquals(store.signature, back.signature);
        for (final long key : RegionStoreCodec.cells(store).keySet())
        {
            assertArrayEquals(RegionStoreCodec.cells(store).get(key), RegionStoreCodec.cells(back).get(key));
        }
        assertEquals(store.regions().size(), back.regions().size());
        for (int i = 0; i < store.regions().size(); i++)
        {
            final RegionRecord a = store.regions().get(i);
            final RegionRecord b = back.regions().get(i);
            assertEquals(a.id, b.id);
            assertEquals(a.name, b.name);
            assertEquals(a.province, b.province);
            assertEquals(a.parcels, b.parcels);
            assertArrayEquals(a.sums, b.sums, 0);
            assertEquals(a.climate, b.climate);
        }
        assertEquals(store.provinces().size(), back.provinces().size());
        for (int cx = -16; cx < 32; cx += 3)
        {
            for (int cz = -16; cz < 32; cz += 3)
            {
                final RegionRecord a = store.regionAt(cx, cz);
                final RegionRecord b = back.regionAt(cx, cz);
                assertEquals(a == null ? null : a.id, b == null ? null : b.id);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ ownership

    @Test
    void aRegionIsOwnedThroughItsSettlementAndAProvinceOnlyWhenEveryRegionIs()
    {
        final RegionParams p = new RegionParams(1, 30, 8, 6, 24, 3, 16, 7.0, 8.0, 0.35, 0.25, 0.20, 0.20);
        final RegionGenerator g = gen(p, RegionGeneratorTest::ridgeWorld);
        g.pinSite(0, 0, 8, 0, 0.8, 1);
        g.pinSite(1, 0, 42, 0, 0.7, 2);
        final RegionStore store = new RegionStore(1, 30);
        store.apply(g.cell(0, 0), i -> "temperate");
        store.apply(g.cell(1, 0), i -> "temperate");
        final RegionRecord a = store.region("r0.0");
        final RegionRecord b = store.region("r1.0");
        assertEquals(a.province, b.province, "both lone sites' cells fall in province cell (0, 0)");
        final ProvinceRecord prov = store.province(a.province);
        assertEquals("r0.0", prov.capital);
        final Map<String, String> factions = Map.of("s1", "f1", "s2", "f1", "s3", "f2", "o1", "f2");
        final List<RegionStore.Holding> holdings = new ArrayList<>(List.of(
            new RegionStore.Holding("s1", "f1", "Aldmere", 12, 1, 5, false, false),
            new RegionStore.Holding("s3", "f2", "Brask", 14, 0, 9, false, false),
            new RegionStore.Holding("o1", "f2", "Fort", 40, 0, 1, true, false)));
        final List<RegionStore.Claim> claims = store.refreshOwnership(holdings);
        assertEquals(1, claims.size(), "the earliest settlement takes region A; the second town there and the outpost claim nothing");
        assertEquals("s1", a.settlement);
        assertEquals(12, a.siteX, "the site moves to the settlement");
        assertEquals("Aldmere", a.name, "the region takes the settlement's name");
        assertNull(b.settlement, "an outpost is not a region's settlement");
        assertEquals("f1", RegionStore.owner(a, factions::get));
        assertNull(store.provinceOwner(prov, factions::get), "f1 does not own region B");
        holdings.add(new RegionStore.Holding("s2", "f1", "Corby", 45, 1, 20, false, true));
        store.refreshOwnership(holdings);
        assertEquals("s2", b.settlement);
        assertEquals("f1", store.provinceOwner(prov, factions::get), "f1 owns every region of the province");
        assertEquals("r1.0", prov.capital, "D-V18: the faction capital's region is the province capital site");
        holdings.removeIf(h -> h.id().equals("s1"));
        final List<RegionStore.Claim> after = store.refreshOwnership(holdings);
        assertEquals("s3", a.settlement, "the settlement gone, the next one standing in the region takes it");
        assertEquals(14, a.siteX);
        assertEquals(2, after.size());
        holdings.removeIf(h -> h.id().equals("s2"));
        store.refreshOwnership(holdings);
        assertNull(b.settlement);
        assertEquals(42, b.siteX, "a neutral region's site goes back to the generated one");
        assertEquals(b.neutralName, b.name);
        assertEquals("r0.0", prov.capital, "and the province capital site back to the generated one");
    }
}
