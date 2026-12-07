package com.aexm.colonynations.outpost.wall;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Outposts Phase 2a (docs/outposts/design.md 7.1, 7.3): what the server reads, turned into the planner's grid. */
class WallSiteTest
{
    @Test
    void theFootprintIsFiveByFiveChunksAroundTheHub()
    {
        final WallSite s = WallSite.around(10, -3, 2, 5);
        assertEquals(128, s.originX);
        assertEquals(-80, s.originZ);
        assertEquals(16, s.size, "80 blocks of 5-block cells");
        assertEquals(8, s.minChunkX());
        assertEquals(12, s.maxChunkX());
        assertEquals(-5, s.minChunkZ());
        assertEquals(-1, s.maxChunkZ());
        assertEquals(0, s.cellX(128));
        assertEquals(15, s.cellX(207));
        assertEquals(-1, s.cellX(127));
        assertEquals(20, WallSite.around(0, 0, 2, 4).size, "a 4-block cell gives 20 cells");
    }

    @Test
    void aCellTakesTheMedianGroundAndItsSpreadAsRoughness()
    {
        final WallSite s = new WallSite(0, 0, 5, 4);
        for (int z = 0; z < 5; z++)
        {
            for (int x = 0; x < 5; x++)
            {
                s.column(x, z, 64 + (x == 0 && z == 0 ? 6 : 0) + (x == 4 && z == 4 ? -2 : 0), 0, false);
            }
        }
        s.column(5, 0, 70, 3, false); // cell (1, 0): deep fluid
        s.column(10, 0, 70, 0, true); // cell (2, 0): blocked
        s.column(-1, 0, 99, 9, true); // outside the grid: ignored
        final WallTerrain t = s.terrain();
        assertEquals(64, t.height[t.index(0, 0)], "a tree stump does not move the median");
        assertEquals(8, t.roughness[t.index(0, 0)], "highest minus lowest");
        assertEquals(3, t.water[t.index(1, 0)]);
        assertTrue(t.blocked[t.index(2, 0)]);
        assertEquals(0, t.water[t.index(0, 0)]);
        assertEquals(3, s.cellsRead());
    }

    @Test
    void anEstimatedChunkFillsItsCellsFlat()
    {
        final WallSite s = WallSite.around(0, 0, 2, 5);
        s.chunk(-2, -2, 70, 0);
        s.chunk(-1, -2, 60, 2);
        final WallTerrain t = s.terrain();
        // Chunk -2 covers blocks -32..-17, cells 0..3 (cell 3 holds blocks -17..-13, so it mixes both chunks).
        assertEquals(70, t.height[t.index(0, 0)]);
        assertEquals(0, t.roughness[t.index(0, 0)]);
        assertEquals(2, t.water[t.index(4, 0)]);
        assertEquals(10, t.roughness[t.index(3, 0)], "the cell across the chunk edge sees both heights");
    }

    @Test
    void buildingsMarkCellsAndUnknownCornersReserveSevenBlocks()
    {
        final WallSite s = new WallSite(0, 0, 5, 16);
        s.building(12, 20, 21, 31); // cells 2..4, 4..6
        s.building(50, 50); // blocks 43..57 -> cells 8..11
        final WallTerrain t = s.terrain();
        assertTrue(t.building[t.index(2, 4)]);
        assertTrue(t.building[t.index(4, 6)]);
        assertFalse(t.building[t.index(5, 6)]);
        assertTrue(t.building[t.index(8, 8)]);
        assertTrue(t.building[t.index(11, 11)]);
        assertFalse(t.building[t.index(12, 11)]);
        assertFalse(t.building[t.index(7, 8)]);
    }

    @Test
    void theBuildingsHashIgnoresOrderButNotPlace()
    {
        final WallSite a = new WallSite(0, 0, 5, 16);
        a.building(10, 10, 20, 20);
        a.building(40, 40);
        final WallSite b = new WallSite(0, 0, 5, 16);
        b.building(40, 40);
        b.building(20, 20, 10, 10);
        assertEquals(a.buildingsHash(), b.buildingsHash());
        final WallSite c = new WallSite(0, 0, 5, 16);
        c.building(10, 10, 20, 20);
        c.building(41, 40);
        assertNotEquals(a.buildingsHash(), c.buildingsHash());
    }

    @Test
    void gateTargetsComeFromRoadsThenFactionRoadsThenTheParent()
    {
        final WallSite s = new WallSite(0, 0, 5, 16);
        final double[] centre = {40, 40};
        final List<int[]> roads = new ArrayList<>();
        roads.add(new int[] {40, 100});
        roads.add(new int[] {40, 70}); // nearest, south
        roads.add(new int[] {70, 40}); // east: 90 degrees, not opposite
        roads.add(new int[] {40, -5}); // north: opposite, the second gate
        List<double[]> t = s.targets(centre, roads, List.of(new double[] {500, 40}), new double[] {-500, 40});
        assertEquals(2, t.size());
        assertArrayEquals(new double[] {40.5 / 5, 70.5 / 5}, t.get(0), 1e-9);
        assertArrayEquals(new double[] {40.5 / 5, -4.5 / 5}, t.get(1), 1e-9);
        t = s.targets(centre, List.of(), List.of(new double[] {500, 40}), new double[] {-500, 40});
        assertEquals(1, t.size());
        assertArrayEquals(new double[] {100, 8}, t.get(0), 1e-9);
        t = s.targets(centre, null, null, new double[] {-500, 40});
        assertArrayEquals(new double[] {-100, 8}, t.get(0), 1e-9);
        assertTrue(s.targets(centre, null, null, null).isEmpty());
    }

    @Test
    void theGateAlignsWithTheNearestRoad()
    {
        // Flat footprint, a 3 x 3 building block in the middle; a road comes in from the west.
        final WallSite s = WallSite.around(0, 0, 2, 5);
        for (int z = s.originZ; z < s.originZ + 80; z++)
        {
            for (int x = s.originX; x < s.originX + 80; x++)
            {
                s.column(x, z, 64, 0, false);
            }
        }
        s.building(0, 0, 14, 14);
        final List<int[]> roads = List.of(new int[] {-60, 6}, new int[] {-62, 8});
        final WallPlanner w = new WallPlanner(s.terrain()).run();
        final WallPlan p = w.plan(s.originX, s.originZ, s.cell, s.targets(new double[] {7, 7}, roads, null, null), 8);
        assertTrue(p.ok(), p.reason);
        assertEquals(1, p.gates.size());
        final WallPlan.Cell g = p.loop.get(p.gates.get(0));
        assertEquals(3, g.facing, "faces west, toward the road");
        final int gz = p.blockZ(g);
        assertTrue(gz <= 6 && gz + p.cell > 0, "the gate's row meets the road's line: z " + gz);
    }
}
