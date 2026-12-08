package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.overhaul.border.BorderMap;
import com.aexm.colonynations.overhaul.border.BorderRecord;
import com.aexm.colonynations.overhaul.border.ChunkSetCodec;
import com.aexm.colonynations.overhaul.border.Culture;
import com.aexm.colonynations.territory.Grid;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Culture borders (spec 10 Phase 2 part 2; docs/overhaul/design.md sections 2.1, 2.2 and 15). */
class BorderTest
{
    private static final String DIM = "minecraft:overworld";
    private static final Culture.Params P = Culture.Params.defaults();

    /** Regions by x: A for x in [-30, 19], B for [20, 59], C for [60, 99], none beyond; |z| < 60 only. All generated. */
    static final BorderMap.Regions STRIP = new BorderMap.Regions()
    {
        @Override
        public boolean generated(final int x, final int z)
        {
            return true;
        }

        @Override
        public String regionAt(final int x, final int z)
        {
            if (Math.abs(z) >= 60 || x < -30 || x > 99)
            {
                return null;
            }
            return x < 20 ? "A" : x < 60 ? "B" : "C";
        }
    };

    static final BorderMap.Land FLAT = new BorderMap.Land()
    {
        @Override
        public double resource(final int x, final int z)
        {
            return 0.5;
        }

        @Override
        public double cost(final int x, final int z)
        {
            return 0.1;
        }
    };

    static BorderMap.Holding holder(final String id, final String faction, final int x, final int z, final String region, final Long... claims)
    {
        return new BorderMap.Holding(id, faction, x, z, false, region, true, List.of(claims));
    }

    // ------------------------------------------------------------------------------------------------ design 2.2

    @Test
    void cultureWorkedExample()
    {
        // A capital with a level-2 temple, a Monument and happiness 7.4.
        final double c = Culture.perDay(P, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, false));
        assertEquals(10.96, c, 1e-9);
        final double month = 30 * c;
        assertEquals(328.8, month, 1e-9);
        int n = 0;
        while (Culture.needed(P, n + 1) <= month)
        {
            n++;
        }
        assertEquals(125, n);
        assertEquals(327.5, Culture.needed(P, 125), 1e-9);
        assertEquals(3.25, Culture.threshold(P, 125), 1e-9);
        assertEquals(1.3, month - Culture.needed(P, 125), 1e-9);
        // a Culture governor (Phase 3) multiplies it
        assertEquals(10.96 * 1.25, Culture.perDay(P, new Culture.Inputs(2, false, 1, true, 0, 7.4, true, true)), 1e-9);
    }

    @Test
    void scoreWorkedExample()
    {
        final double x = Culture.score(P, 0.6, 0.15, 9, Culture.concave(P, 5));
        final double y = Culture.score(P, 0.2, 0.10, 7, Culture.concave(P, 3));
        assertEquals(0.2675, x, 1e-9);
        assertEquals(-0.2975, y, 1e-9);
        assertTrue(x > y);
    }

    @Test
    void thirtyDaysOfCultureTakeTheWorkedExamplesChunks()
    {
        // The same 10.96 a day, given day by day to a border with room to grow: 125 chunks beyond the first 81.
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        final BorderMap.Holding h = holder("t1", "f", 0, 0, "A");
        for (int day = 1; day <= 30; day++)
        {
            map.update(h, STRIP, FLAT, P, 10.96, BorderMap.Settings.defaults(), day, store);
        }
        final BorderRecord r = map.record("t1");
        assertEquals(125, r.acquired);
        assertEquals(81 + 125, r.inside().size());
        assertEquals(0, r.outside().size());
        assertEquals(1.3, r.points, 1e-6);
        for (final long k : r.inside())
        {
            assertEquals("A", STRIP.regionAt(Grid.x(k), Grid.z(k)), "culture never leaves the region");
        }
    }

    // ------------------------------------------------------------------------------------------------ design 2.1

    @Test
    void theFirstClaimIsNineByNineInsideTheRegion()
    {
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        assertEquals(BorderMap.Result.CHANGED, map.update(holder("t1", "f", 0, 0, "A"), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store));
        final BorderRecord r = map.record("t1");
        assertTrue(r.claimed);
        assertEquals(81, r.inside().size());
        for (int dx = -4; dx <= 4; dx++)
        {
            for (int dz = -4; dz <= 4; dz++)
            {
                assertEquals("f", map.ownerAt(dx, dz));
            }
        }
        assertNull(map.ownerAt(5, 0));
        assertTrue(store.containsKey("t1"), "the record is in the save");
        assertFalse(store.get("t1").chunks.isEmpty(), "and its chunks are encoded");
    }

    @Test
    void aRingCrossingTheRegionEdgeIsMadeUpInsideTheRegion()
    {
        // Town Hall at x 18: ring columns 20, 21 and 22 lie in region B (27 chunks); they are replaced inside A.
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        map.update(holder("t1", "f", 18, 0, "A"), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store);
        final BorderRecord r = map.record("t1");
        assertEquals(81, r.inside().size());
        assertEquals(0, r.outside().size());
        for (final long k : r.inside())
        {
            assertTrue(Grid.x(k) < 20);
        }
        assertNull(map.ownerAt(20, 0));
        // nearest first (squared distance from the Town Hall chunk, then the lower key): 26 chunks up to 37, then 1 of the
        // four at 40, so nothing farther
        assertEquals("f", map.ownerAt(13, 0));
        assertEquals("f", map.ownerAt(18, 5));
        assertEquals("f", map.ownerAt(18, -6));
        assertEquals("f", map.ownerAt(12, 2));
        assertNull(map.ownerAt(12, -2));
        assertNull(map.ownerAt(13, 4));
        for (final long k : r.inside())
        {
            final long dx = Grid.x(k) - 18;
            final long dz = Grid.z(k);
            assertTrue(dx * dx + dz * dz <= 40 || Math.max(Math.abs(dx), Math.abs(dz)) <= 4);
        }
    }

    @Test
    void aColonyClaimOutsideTheRegionIsAnOverflowChunkAndNeverGrownFrom()
    {
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        final long out = Grid.key(25, 0); // region B
        map.update(holder("t1", "f", 18, 0, "A", out), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store);
        final BorderRecord r = map.record("t1");
        assertTrue(r.outside().contains(out));
        assertEquals("f", map.ownerAt(25, 0));
        for (int day = 2; day <= 40; day++)
        {
            map.update(holder("t1", "f", 18, 0, "A", out), STRIP, FLAT, P, 20, BorderMap.Settings.defaults(), day, store);
        }
        for (final long k : r.inside())
        {
            assertEquals("A", STRIP.regionAt(Grid.x(k), Grid.z(k)));
        }
        assertEquals(1, r.outside().size(), "the overflow chunk stays alone");
    }

    @Test
    void aColonyClaimTakesTheChunkFromANeighbour()
    {
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        map.update(holder("t1", "f", 16, 0, "A"), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store);
        assertEquals("f", map.ownerAt(19, 0));
        map.update(holder("t2", "g", 30, 0, "B", Grid.key(19, 0)), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store);
        assertEquals("f", map.ownerAt(19, 1));
        assertEquals("g", map.ownerAt(19, 0), "colony claims always sit inside their settlement's border");
        assertTrue(map.record("t2").outside().contains(Grid.key(19, 0)));
        assertFalse(map.record("t1").inside().contains(Grid.key(19, 0)));
    }

    @Test
    void anOutpostHoldsItsRingAndNeverGrows()
    {
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        final BorderMap.Holding o = new BorderMap.Holding("o1", "f", 70, 0, true, "C", false, List.of());
        for (int day = 1; day <= 10; day++)
        {
            map.update(o, STRIP, FLAT, P, 50, BorderMap.Settings.defaults(), day, store);
        }
        final BorderRecord r = map.record("o1");
        assertEquals(25, r.outside().size());
        assertEquals(0, r.inside().size());
        assertEquals(0, r.acquired);
    }

    @Test
    void aFullRegionTurnsCultureIntoSurplus()
    {
        // A tiny region: x 0..2, z 0..2 (9 chunks), all claimed at once.
        final BorderMap.Regions tiny = new BorderMap.Regions()
        {
            @Override
            public boolean generated(final int x, final int z)
            {
                return true;
            }

            @Override
            public String regionAt(final int x, final int z)
            {
                return x >= 0 && x <= 2 && z >= 0 && z <= 2 ? "T" : null;
            }
        };
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        map.update(holder("t1", "f", 1, 1, "T"), tiny, FLAT, P, 7, BorderMap.Settings.defaults(), 1, store);
        final BorderRecord r = map.record("t1");
        assertEquals(9, r.inside().size());
        assertEquals(7, r.surplus, 1e-9);
        assertEquals(0, r.points, 1e-9);
    }

    @Test
    void aSettlementWaitsForItsCells()
    {
        final Set<Long> asked = new LinkedHashSet<>();
        final BorderMap.Regions none = new BorderMap.Regions()
        {
            @Override
            public boolean generated(final int x, final int z)
            {
                return false;
            }

            @Override
            public String regionAt(final int x, final int z)
            {
                return null;
            }

            @Override
            public void need(final int x, final int z)
            {
                asked.add(Grid.key(x, z));
            }
        };
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        // its own centre is forced in at once, the rest waits
        assertEquals(BorderMap.Result.CHANGED, map.update(holder("t1", "f", 0, 0, null), none, FLAT, P, 5, BorderMap.Settings.defaults(), 1, store));
        assertEquals(BorderMap.Result.WAITING, map.update(holder("t1", "f", 0, 0, null), none, FLAT, P, 5, BorderMap.Settings.defaults(), 1, store));
        assertFalse(map.record("t1").claimed);
        assertEquals(1, map.size());
        assertTrue(asked.contains(Grid.key(0, 0)));
    }

    @Test
    void releaseAndReloadKeepTheMapConsistent()
    {
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        map.update(holder("t1", "f", 0, 0, "A"), STRIP, FLAT, P, 30, BorderMap.Settings.defaults(), 1, store);
        map.update(holder("t2", "g", 40, 0, "B"), STRIP, FLAT, P, 30, BorderMap.Settings.defaults(), 1, store);
        final int before = map.size();
        // reload from the saved records (through their encoded strings)
        final List<BorderRecord> saved = new ArrayList<>();
        for (final BorderRecord r : store.values())
        {
            final BorderRecord copy = new BorderRecord(r.settlement, r.dimension, r.faction, r.originX, r.originZ);
            copy.chunks = r.chunks;
            copy.overflow = r.overflow;
            saved.add(copy);
        }
        final BorderMap again = new BorderMap(DIM, saved);
        assertEquals(before, again.size());
        assertEquals("g", again.ownerAt(40, 0));
        assertTrue(again.release("t2"));
        assertNull(again.ownerAt(40, 0));
        assertEquals("f", again.ownerAt(0, 0));
        assertEquals(List.of("t1"), again.releaseAllBut(Set.of()));
        assertEquals(0, again.size());
    }

    @Test
    void aCapturedSettlementKeepsItsBorderUnderTheNewFaction()
    {
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        map.update(holder("t1", "f", 0, 0, "A"), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store);
        assertEquals(BorderMap.Result.CHANGED, map.update(holder("t1", "g", 0, 0, "A"), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store));
        assertEquals("g", map.ownerAt(3, 3));
        assertEquals(81, map.record("t1").inside().size());
    }

    // ------------------------------------------------------------------------------------------------ design 15

    @Test
    void migrationWorkedExampleKeepsAll412Chunks()
    {
        // F holds 412 chunks under 03: 300 in T1's region A, 95 in T2's region B, 17 in neutral region C (T2 is nearer).
        final Map<Long, String> owners = new HashMap<>();
        for (int x = -10; x <= 9; x++)
        {
            for (int z = 0; z < 15; z++)
            {
                owners.put(Grid.key(x, z), "F");
            }
        }
        for (int x = 20; x <= 38; x++)
        {
            for (int z = 0; z < 5; z++)
            {
                owners.put(Grid.key(x, z), "F");
            }
        }
        for (int z = 0; z < 17; z++)
        {
            owners.put(Grid.key(60, z), "F");
        }
        assertEquals(412, owners.size());
        final BorderMap map = new BorderMap(DIM, List.of());
        final Map<String, BorderRecord> store = new LinkedHashMap<>();
        final BorderMap.Migration m = map.migrate(owners, List.of(holder("t1", "F", 0, 0, "A"), holder("t2", "F", 40, 0, "B")), STRIP, store);
        assertEquals(412, m.before().get("F"));
        assertEquals(412, m.after().get("F"));
        assertEquals(17, m.overflow().get("F"));
        assertTrue(m.missing().isEmpty());
        assertEquals(300, map.record("t1").inside().size());
        assertEquals(95, map.record("t2").inside().size());
        assertEquals(17, map.record("t2").outside().size());
        assertTrue(map.record("t1").claimed && map.record("t2").claimed, "no ring on top of a migrated border");
        // the daily update only adds (claims, centre); it never takes a migrated chunk away
        map.update(holder("t1", "F", 0, 0, "A"), STRIP, FLAT, P, 0, BorderMap.Settings.defaults(), 1, store);
        for (final long k : owners.keySet())
        {
            assertEquals("F", map.ownerAt(Grid.x(k), Grid.z(k)));
        }
    }

    @Test
    void migrationReportsChunksOfAFactionWithNoSettlementHere()
    {
        final Map<Long, String> owners = new HashMap<>();
        owners.put(Grid.key(0, 0), "F");
        owners.put(Grid.key(5, 5), "G");
        final BorderMap map = new BorderMap(DIM, List.of());
        final BorderMap.Migration m = map.migrate(owners, List.of(holder("t1", "F", 0, 0, "A")), STRIP, new LinkedHashMap<>());
        assertEquals(List.of(Grid.key(5, 5)), m.missing());
        assertEquals(1, m.after().get("F"));
        assertNull(m.after().get("G"));
    }

    // ------------------------------------------------------------------------------------------------ design 14.1

    @Test
    void chunkSetsSurviveTheCodec()
    {
        final Random rnd = new Random(7);
        final Set<Long> set = new LinkedHashSet<>();
        for (int i = 0; i < 3000; i++)
        {
            set.add(Grid.key(-500 + rnd.nextInt(80), 1200 + rnd.nextInt(80)));
        }
        set.add(Grid.key(-500 - 30000, 1200));
        final String text = ChunkSetCodec.encode(set, -500, 1200);
        assertEquals(set, new LinkedHashSet<>(ChunkSetCodec.decode(text, -500, 1200)));
        assertTrue(text.length() < set.size() * 2, "about a byte or two per chunk: " + text.length());
        assertTrue(ChunkSetCodec.decode("", 0, 0).isEmpty());
        assertTrue(ChunkSetCodec.decode("!!not base64!!", 0, 0).isEmpty());
        assertEquals("", ChunkSetCodec.encode(Set.of(), 0, 0));
    }
}
