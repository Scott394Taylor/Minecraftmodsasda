package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.overhaul.map.ClientRegionStore;
import com.aexm.colonynations.overhaul.map.RegionLayer;
import com.aexm.colonynations.overhaul.map.RegionLines;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.RegionGenerator;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The region layer of the maps (design 1.3, 14.2): what a viewer is sent for a block (owners only for factions they may
 * see, names only for explored, unclaimed regions), the coding round trip, and the line rules (region lines one side,
 * province lines both sides, none toward no region, territory outlines first, the owned-region tint).
 */
class RegionLayerTest
{
    private static final double[] RICH = {0.8, 0.5, 0.1, 0.0, 0.0, 0.35};

    /**
     * Parcels of 2 chunks, cells of 16 (8 x 8 parcels). Cell (0, 0): west half region A, east half region B; cell (1, 0):
     * region C everywhere. A and C in province P, B in province Q. Block (0, 0) holds chunks 0..31: cells (0, 0) and (1, 0)
     * on its top half, nothing below.
     */
    static RegionStore store()
    {
        final RegionStore s = new RegionStore(2, 16);
        final int[] left = new int[64];
        for (int i = 0; i < 64; i++)
        {
            left[i] = (i % 8) < 4 ? 0 : 1;
        }
        s.apply(new CellResult(0, 0, left, List.of(
            new CellResult.RegionPart("rA", "Ashvale", "pP", false, 3, 3, 0.8, 1L, 0, 32, scaled(RICH, 32)),
            new CellResult.RegionPart("rB", "Elmford", "pQ", true, 12, 3, 0.7, 2L, 0, 32, new double[6])),
            List.of(new CellResult.ProvincePart("pP", "North March", List.of("rA", "rC"), "rA", false),
                new CellResult.ProvincePart("pQ", "Sea Reach", List.of("rB"), "rB", true))), i -> "temperate");
        final int[] all = new int[64];
        s.apply(new CellResult(1, 0, all, List.of(new CellResult.RegionPart("rC", "Ashford", "pP", false, 20, 4, 0.6, 3L, 0, 64, new double[6])),
            List.of()), i -> "temperate");
        return s;
    }

    private static double[] scaled(final double[] v, final int n)
    {
        final double[] out = new double[v.length];
        for (int i = 0; i < v.length; i++)
        {
            out[i] = v[i] * n;
        }
        return out;
    }

    private static int province(final Map<String, Integer> keys, final String id)
    {
        return keys.computeIfAbsent(id, k -> keys.size() + 1);
    }

    @Test
    void aBlockMapsEveryChunkToItsRegionAndSurvivesTheCoding()
    {
        final RegionStore s = store();
        final Map<String, Integer> keys = new HashMap<>();
        final RegionLayer.Block b = RegionLayer.build(s, 0, 0, r -> null, f -> true, null, id -> province(keys, id));
        assertNotNull(b);
        assertEquals(3, b.entries().size());
        for (int cz = 0; cz < 32; cz++)
        {
            for (int cx = 0; cx < 32; cx++)
            {
                final int v = b.cells()[cz * 32 + cx];
                final RegionRecord want = s.regionAt(cx, cz);
                if (want == null)
                {
                    assertEquals(0, v, "chunk " + cx + "," + cz);
                }
                else
                {
                    assertEquals(s.indexOf(want.id), b.entries().get(v - 1).key(), "chunk " + cx + "," + cz);
                }
            }
        }
        final byte[] data = RegionLayer.encode(b);
        final RegionLayer.Block back = RegionLayer.decode(data);
        assertEquals(b.entries(), back.entries());
        assertArrayEquals(b.cells(), back.cells());
        assertTrue(data.length < 300, "a block of three regions codes small: " + data.length + " bytes");
        assertNull(RegionLayer.build(s, 0, 1, r -> null, f -> true, null, id -> province(keys, id)), "no generated cell, no block");
        // A's strongest resources: farmland 0.8, then timber 0.5 (emerald 0.35 is third); B none
        final RegionLayer.Entry a = byName(back, "Ashvale");
        assertEquals(1, a.res1());
        assertEquals(2, a.res2());
        final RegionLayer.Entry bb = byName(back, "Elmford");
        assertEquals(0, bb.res1());
        assertTrue(bb.island());
        assertEquals(a.province(), byName(back, "Ashford").province(), "A and C share a province key");
        assertNotEquals(a.province(), bb.province());
    }

    private static RegionLayer.Entry byName(final RegionLayer.Block b, final String name)
    {
        return b.entries().stream().filter(e -> e.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void ownersOnlyForFactionsTheViewerMaySeeAndNamesOnlyForExploredUnclaimedRegions()
    {
        final RegionStore s = store();
        final RegionRecord a = s.region("rA");
        final RegionRecord c = s.region("rC");
        a.settlement = "s_town";
        a.name = "Kingsbridge";
        c.settlement = "s_other";
        c.name = "Hidden Town";
        final Map<String, String> owners = Map.of("rA", "met", "rC", "unmet");
        final Map<String, Integer> keys = new HashMap<>();
        // explored: only chunk (2, 2), which is in A
        final RegionLayer.Block b = RegionLayer.build(s, 0, 0, r -> owners.get(r.id), Set.of("met")::contains, (x, z) -> x == 2 && z == 2,
            id -> province(keys, id));
        final RegionLayer.Entry ea = entry(b, s, "rA");
        final RegionLayer.Entry eb = entry(b, s, "rB");
        final RegionLayer.Entry ec = entry(b, s, "rC");
        assertEquals("met", ea.owner());
        assertEquals("", ec.owner(), "an unmet faction's ownership is not sent");
        assertEquals("", eb.owner());
        assertEquals("", ea.name(), "a settled region's name is its settlement's: never sent");
        assertTrue(ea.settled());
        assertEquals("North March", ea.provinceName(), "explored: the province's name is sent");
        assertEquals("", eb.name(), "not explored");
        assertEquals("", eb.provinceName());
        assertEquals("", ec.name());
        assertEquals("", ec.provinceName());
        final RegionLayer.Block all = RegionLayer.build(s, 0, 0, r -> owners.get(r.id), f -> false, null, id -> province(keys, id));
        assertEquals("Elmford", entry(all, s, "rB").name(), "visibility everything: every unclaimed region named");
        assertEquals("", entry(all, s, "rA").name());
        assertEquals("", entry(all, s, "rA").owner());
    }

    private static RegionLayer.Entry entry(final RegionLayer.Block b, final RegionStore s, final String id)
    {
        final int key = s.indexOf(id);
        return b.entries().stream().filter(e -> e.key() == key).findFirst().orElseThrow();
    }

    @Test
    void malformedBlocksAreRefused()
    {
        final RegionLayer.Block b = RegionLayer.build(store(), 0, 0, r -> null, f -> true, null, id -> 1);
        final byte[] data = RegionLayer.encode(b);
        assertThrows(IllegalArgumentException.class, () -> RegionLayer.decode(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> RegionLayer.decode(Arrays.copyOf(data, data.length - 1)), "truncated");
        final byte[] extra = Arrays.copyOf(data, data.length + 1);
        assertThrows(IllegalArgumentException.class, () -> RegionLayer.decode(extra), "bytes left over");
        final byte[] version = data.clone();
        version[0] = 9;
        assertThrows(IllegalArgumentException.class, () -> RegionLayer.decode(version), "unknown version");
    }

    // ------------------------------------------------------------------------------------------------ lines

    private static final RegionLines.Style STYLE = new RegionLines.Style(true, 0x73B4B4B4, 0xD9E8D28C, 26);

    private static ClientRegionStore client(final RegionStore s, final Map<String, String> owners)
    {
        final Map<String, Integer> keys = new HashMap<>();
        final ClientRegionStore c = new ClientRegionStore();
        c.put("d", 0, 0, RegionLayer.decode(RegionLayer.encode(RegionLayer.build(s, 0, 0, r -> owners.get(r.id), f -> true, null,
            id -> province(keys, id)))));
        return c;
    }

    @Test
    void regionLinesOneSideProvinceLinesBothSidesNoneTowardNoRegion()
    {
        final RegionStore s = store();
        final ClientRegionStore c = client(s, Map.of());
        final int[] out = new int[5];
        // A | B boundary between chunks 7 and 8 (parcel 3 | 4): different provinces -> both sides
        assertTrue(RegionLines.apply(c, "d", 7, 3, STYLE, false, f -> -1, out));
        assertEquals(STYLE.province(), out[2], "A's east edge");
        assertTrue(RegionLines.apply(c, "d", 8, 3, STYLE, false, f -> -1, out));
        assertEquals(STYLE.province(), out[4], "B's west edge");
        // B | C boundary between chunks 15 and 16: B in Q, C in P -> province line both sides
        RegionLines.apply(c, "d", 15, 3, STYLE, false, f -> -1, out);
        assertEquals(STYLE.province(), out[2]);
        // A inside: no line, nothing drawn
        assertFalse(RegionLines.apply(c, "d", 3, 3, STYLE, false, f -> -1, out));
        assertFalse(RegionLines.drawn(c, "d", 3, 3, STYLE, f -> -1));
        // south edge of the generated cells (chunk z 15 -> 16 has no region): no line
        assertFalse(RegionLines.apply(c, "d", 3, 15, STYLE, false, f -> -1, out));
        // same province, different regions: one side only (the lower key)
        final RegionLayer.Entry a = c.entry("d", 0, 0);
        final RegionLayer.Entry other = new RegionLayer.Entry(a.key() + 1, a.province(), "", "", "", 0, 0, 0, 0, 0);
        assertEquals(STYLE.region(), RegionLines.line(a, other, STYLE));
        assertEquals(0, RegionLines.line(other, a, STYLE));
    }

    @Test
    void territoryOutlinesComeFirstAndOwnedRegionsAreTinted()
    {
        final RegionStore s = store();
        final ClientRegionStore c = client(s, Map.of("rA", "met"));
        final int[] out = new int[5];
        // outside territory: A's chunks carry the owner's colour at the tint alpha
        assertTrue(RegionLines.apply(c, "d", 3, 3, STYLE, false, f -> f.equals("met") ? 0x3366FF : -1, out));
        assertEquals(26 << 24 | 0x3366FF, out[0]);
        assertEquals(out[0], out[1], "no line inside the region");
        assertTrue(RegionLines.drawn(c, "d", 3, 3, STYLE, f -> 0x3366FF));
        // unknown owner colour (not on the palette): no tint
        assertFalse(RegionLines.apply(c, "d", 3, 3, STYLE, false, f -> -1, out));
        // territory with an outline on the east edge: the outline stays; the west edge (no outline) gets nothing (no boundary)
        final int fill = 0x4D3366FF;
        final int outline = 0xE63366FF;
        out[0] = fill;
        out[1] = fill;
        out[2] = outline;
        out[3] = fill;
        out[4] = fill;
        assertTrue(RegionLines.apply(c, "d", 7, 3, STYLE, true, f -> 0x3366FF, out));
        assertEquals(outline, out[2], "the territory outline wins over the province line");
        assertEquals(fill, out[0], "territory keeps its fill: no tint");
        // territory with no outline on the province boundary: the province line is added
        out[2] = fill;
        RegionLines.apply(c, "d", 7, 3, STYLE, true, f -> 0x3366FF, out);
        assertEquals(STYLE.province(), out[2]);
        // layer off: nothing added
        out[2] = fill;
        assertTrue(RegionLines.apply(c, "d", 7, 3, new RegionLines.Style(false, 1, 2, 3), true, f -> 0x3366FF, out));
        assertEquals(fill, out[2]);
    }

    @Test
    void theRepaintHashFollowsTheBlockAndItsNeighboursAndALabelFollowsTheLastBlock()
    {
        final RegionStore s = store();
        final ClientRegionStore c = client(s, Map.of());
        final int h0 = RegionLines.hash(c, "d", 0, 0, STYLE);
        final int far = RegionLines.hash(c, "d", 5, 5, STYLE);
        final RegionLayer.Block b = RegionLayer.build(s, 0, 0, r -> null, f -> true, null, id -> 1);
        c.put("d", 1, 0, b);
        assertNotEquals(h0, RegionLines.hash(c, "d", 0, 0, STYLE), "a neighbour block changed this block's edges");
        assertEquals(far, RegionLines.hash(c, "d", 5, 5, STYLE));
        assertEquals(3, c.named("d").size());
        // the same regions sent again from another block without names (settled or not explored): labels go
        final RegionLayer.Block unnamed = new RegionLayer.Block(b.entries().stream()
            .map(e -> new RegionLayer.Entry(e.key(), e.province(), e.owner(), "", "", e.siteX(), e.siteZ(), e.flags(), e.res1(), e.res2())).toList(),
            b.cells());
        c.put("d", 2, 0, unnamed);
        assertTrue(c.named("d").isEmpty());
        c.put("d", 2, 0, null);
        assertFalse(c.hasBlock("d", 2, 0));
        c.clear();
        assertEquals(0, c.blockCount("d"));
    }

    @Test
    void aGeneratedBlockFitsOnePayload()
    {
        final RegionGenerator g = RegionGeneratorTest.gen(RegionGeneratorTest.SMALL, RegionGeneratorTest::rolling);
        final RegionStore s = new RegionStore(RegionGeneratorTest.SMALL.parcelChunks(), RegionGeneratorTest.SMALL.cellChunks());
        for (int z = -2; z <= 2; z++)
        {
            for (int x = -2; x <= 2; x++)
            {
                s.apply(g.cell(x, z), i -> "temperate");
            }
        }
        final Map<String, Integer> keys = new HashMap<>();
        int worst = 0;
        for (int bz = -1; bz <= 0; bz++)
        {
            for (int bx = -1; bx <= 0; bx++)
            {
                final RegionLayer.Block b = RegionLayer.build(s, bx, bz, r -> "f", f -> true, null, id -> province(keys, id));
                assertNotNull(b);
                final byte[] data = RegionLayer.encode(b);
                worst = Math.max(worst, data.length);
                assertEquals(b.entries(), RegionLayer.decode(data).entries());
            }
        }
        System.out.println("[region-layer] worst generated block " + worst + " bytes");
        assertTrue(worst < RegionLayer.MAX_BYTES / 4, "worst " + worst);
    }
}
