package com.aexm.colonynations.outpost.wall;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Outposts Phase 2a (docs/outposts/design.md 7.1 to 7.5): the pure wall planner. */
public class WallPlannerTest
{
    private static final int N = 16;

    /**
     * Design 7.5: buildings touch cells x 4..10, z 5..9 (7 x 5), so with the margin R starts as x 3..11, z 4..10 (9 x 7).
     * East of the loop (x 13 and beyond) the ground drops 6 blocks beside 5 of the 7 east loop cells (z 5..9). The north
     * loop row (z 3) climbs 64, 65, 66 in two 1-block steps at x 7 and x 10. Otherwise flat at 64 and smooth.
     */
    public static WallTerrain example()
    {
        final WallTerrain t = new WallTerrain(N).fill(64);
        for (int z = 0; z < N; z++)
        {
            for (int x = 0; x < N; x++)
            {
                int h = 64;
                if (z <= 4)
                {
                    h = x <= 6 ? 64 : x <= 9 ? 65 : 66;
                }
                else if (x >= 13 && z <= 9)
                {
                    h = 58;
                }
                t.height[t.index(x, z)] = h;
            }
        }
        t.building(4, 5, 10, 9);
        return t;
    }

    /** A target in cell units from R's centre (7.5, 7.5) at a compass bearing (0 north, 90 east, 180 south). */
    public static List<double[]> bearing(final double degrees)
    {
        final double a = Math.toRadians(degrees);
        final List<double[]> l = new ArrayList<>();
        l.add(new double[] {7.5 + 20 * Math.sin(a), 7.5 - 20 * Math.cos(a)});
        return l;
    }

    @Test
    void theWorkedExampleOfDesign75()
    {
        final WallPlanner w = new WallPlanner(example());
        assertEquals(35.15, w.cost(), 1e-9, "starting cost");
        w.run();
        assertEquals(0, w.changes(), "the start is the result");
        final WallPlan p = w.plan(0, 0, 5, bearing(200), 8);
        assertTrue(p.ok(), p.reason);
        assertEquals(35.15, p.cost, 1e-9);
        assertEquals(63, p.region);
        assertEquals(3, p.minX);
        assertEquals(11, p.maxX);
        assertEquals(4, p.minZ);
        assertEquals(10, p.maxZ);
        assertEquals(36, p.loop.size());
        assertEquals(5, p.count(Piece.NONE), "cliff cells");
        assertEquals(31, p.pieces());
        assertEquals(4, p.count(Piece.CORNER));
        assertEquals(2, p.count(Piece.SLOPE1));
        assertEquals(24, p.count(Piece.STRAIGHT));
        assertEquals(1, p.count(Piece.GATE));
        assertEquals(0, p.count(Piece.INNER_CORNER));
        for (final WallPlan.Cell c : p.loop)
        {
            if (c.piece == Piece.NONE)
            {
                assertEquals(12, c.x, "cliff cells are on the east side");
                assertTrue(c.z >= 5 && c.z <= 9);
            }
        }
        // Gate: south run (faces 180, cos 20 = 0.940 beats the west run's cos 70 = 0.342), at the cell nearest the ray.
        assertEquals(1, p.gates.size());
        final WallPlan.Cell gate = p.loop.get(p.gates.get(0));
        assertEquals(Piece.GATE, gate.piece);
        assertEquals(2, gate.facing, "faces south");
        assertEquals(11, gate.z);
        assertEquals(6, gate.x);
        // Towers: 4 corners plus one in each 9-cell run (north and south).
        assertEquals(6, p.towers.size());
        int corners = 0;
        final List<String> runs = new ArrayList<>();
        for (final int k : p.towers)
        {
            final WallPlan.Cell c = p.loop.get(k);
            if (c.piece == Piece.CORNER)
            {
                corners++;
            }
            else
            {
                runs.add(c.x + "," + c.z);
            }
        }
        assertEquals(4, corners);
        assertEquals(List.of("6,3", "7,11"), runs);
        // Size: 36 cells x 5 = 180 blocks of loop, walled area 45 x 35 blocks.
        assertEquals(180, p.loop.size() * p.cell);
        assertEquals(45, (p.maxX - p.minX + 1) * p.cell);
        assertEquals(35, (p.maxZ - p.minZ + 1) * p.cell);
    }

    @Test
    void theSlopesFaceOutwardOnTheNorthRun()
    {
        final WallPlan p = new WallPlanner(example()).run().plan(0, 0, 5, bearing(200), 8);
        for (final WallPlan.Cell c : p.loop)
        {
            if (c.piece == Piece.SLOPE1)
            {
                assertEquals(3, c.z);
                assertEquals(0, c.facing);
                assertTrue(c.x == 7 || c.x == 10, "slope at the step: " + c.x);
            }
        }
    }

    @Test
    void cliffsAreUsedAsWall()
    {
        final WallTerrain flat = example();
        for (int i = 0; i < flat.height.length; i++)
        {
            flat.height[i] = 64;
        }
        final double flatCost = new WallPlanner(flat).run().cost();
        final double cliffCost = new WallPlanner(example()).run().cost();
        assertTrue(cliffCost < flatCost, cliffCost + " < " + flatCost);
    }

    @Test
    void deepWaterOnTheLoopIsAvoided()
    {
        final WallTerrain t = example();
        for (int z = 6; z <= 8; z++)
        {
            t.water[t.index(2, z)] = 3; // a pond where the west run would stand
        }
        final WallPlanner w = new WallPlanner(t);
        assertTrue(w.cost() > WallPlanner.PENALTY, "the start crosses the pond");
        final WallPlan p = w.run().plan(0, 0, 5, bearing(200), 8);
        assertTrue(p.ok(), p.reason);
        assertTrue(p.cost < WallPlanner.PENALTY);
        for (final WallPlan.Cell c : p.loop)
        {
            assertTrue(t.water[t.index(c.x, c.z)] <= 1, "loop on water at " + c.x + "," + c.z);
        }
        final boolean[] r = w.region();
        assertTrue(r[t.index(2, 7)], "the pond is inside the wall");
    }

    @Test
    void aWidePondAndAStackOfChestsAreTakenInWhole()
    {
        // One cell at a time cannot cross these: each added cell puts the loop on the next forbidden cell (D-O47).
        final WallTerrain t = example();
        for (int z = 6; z <= 8; z++)
        {
            t.water[t.index(1, z)] = 3;
            t.water[t.index(2, z)] = 3;
        }
        t.blocked[t.index(7, 11)] = true;
        t.blocked[t.index(7, 12)] = true;
        final WallPlanner w = new WallPlanner(t);
        assertTrue(w.cost() > 4 * WallPlanner.PENALTY, "the start crosses the pond and a chest");
        final WallPlan p = w.run().plan(0, 0, 5, bearing(200), 8);
        assertTrue(p.ok(), p.reason + " cost " + p.cost);
        assertTrue(p.cost < WallPlanner.PENALTY);
        final boolean[] r = w.region();
        for (final int[] c : new int[][] {{1, 6}, {2, 8}, {7, 11}, {7, 12}})
        {
            assertTrue(r[t.index(c[0], c[1])], "taken in: " + c[0] + "," + c[1]);
        }
        for (final WallPlan.Cell c : p.loop)
        {
            assertFalse(w.forbidden(t.index(c.x, c.z)), "loop on a forbidden cell at " + c.x + "," + c.z);
        }
        assertTrue(w.valid(r));
    }

    @Test
    void shallowWaterIsAllowed()
    {
        final WallTerrain t = example();
        t.water[t.index(2, 7)] = 1;
        final WallPlanner w = new WallPlanner(t).run();
        assertEquals(0, w.changes());
        assertTrue(w.plan(0, 0, 5, bearing(200), 8).ok());
    }

    @Test
    void aBlockEntityOnTheLoopIsAvoided()
    {
        final WallTerrain t = example();
        t.blocked[t.index(7, 11)] = true; // a player's chest where the south run would stand
        final WallPlanner w = new WallPlanner(t).run();
        final WallPlan p = w.plan(0, 0, 5, bearing(200), 8);
        assertTrue(p.ok(), p.reason);
        for (final WallPlan.Cell c : p.loop)
        {
            assertFalse(t.blocked[t.index(c.x, c.z)], "loop on a block entity at " + c.x + "," + c.z);
        }
    }

    @Test
    void theWallNeverCutsABuilding()
    {
        // Two buildings far apart on rough, stepped ground: R must hold both, with margin, and stay one piece.
        final WallTerrain t = new WallTerrain(N);
        for (int z = 0; z < N; z++)
        {
            for (int x = 0; x < N; x++)
            {
                t.height[t.index(x, z)] = 64 + (x / 3) % 2 + (z / 4) % 2;
                t.roughness[t.index(x, z)] = (x * 7 + z * 3) % 3;
            }
        }
        t.building(3, 3, 5, 4);
        t.building(10, 10, 12, 12);
        final WallPlanner w = new WallPlanner(t).run();
        final WallPlan p = w.plan(0, 0, 5, null, 8);
        assertTrue(p.ok(), p.reason);
        final boolean[] r = w.region();
        assertTrue(w.valid(r), "4-connected without holes");
        for (int z = 0; z < N; z++)
        {
            for (int x = 0; x < N; x++)
            {
                if (!t.building[t.index(x, z)])
                {
                    continue;
                }
                for (int dz = -1; dz <= 1; dz++)
                {
                    for (int dx = -1; dx <= 1; dx++)
                    {
                        assertTrue(r[t.index(x + dx, z + dz)], "building cell or margin outside the wall at " + (x + dx) + "," + (z + dz));
                    }
                }
            }
        }
        for (final WallPlan.Cell c : p.loop)
        {
            assertFalse(r[t.index(c.x, c.z)]);
            assertFalse(t.building[t.index(c.x, c.z)]);
        }
        assertEquals(1, p.gates.size(), "no target: one gate, facing south");
        assertEquals(2, p.loop.get(p.gates.get(0)).facing);
    }

    @Test
    void theLoopIsClosedAndEveryCellTouchesTheRegion()
    {
        final WallPlanner w = new WallPlanner(example()).run();
        final WallPlan p = w.plan(0, 0, 5, bearing(200), 8);
        final boolean[] r = w.region();
        final WallTerrain t = example();
        for (final WallPlan.Cell c : p.loop)
        {
            boolean touches = false;
            int loopNeighbours = 0;
            for (int dz = -1; dz <= 1; dz++)
            {
                for (int dx = -1; dx <= 1; dx++)
                {
                    if ((dx != 0 || dz != 0) && t.inside(c.x + dx, c.z + dz))
                    {
                        touches |= r[t.index(c.x + dx, c.z + dz)];
                    }
                }
            }
            for (final WallPlan.Cell o : p.loop)
            {
                if (Math.abs(o.x - c.x) + Math.abs(o.z - c.z) == 1)
                {
                    loopNeighbours++;
                }
            }
            assertTrue(touches);
            assertEquals(2, loopNeighbours, "a simple closed loop at " + c.x + "," + c.z);
        }
    }

    @Test
    void theInsideIsRebuiltFromTheLoop()
    {
        final WallTerrain t = example();
        t.water[t.index(2, 6)] = 4;
        final WallPlanner w = new WallPlanner(t).run();
        final WallPlan p = w.plan(100, -40, 5, bearing(200), 8);
        assertArrayEquals(w.region(), p.inside());
        assertEquals(p.region, count(p.inside()));
        assertTrue(p.inside(100 + 7 * 5, -40 + 7 * 5));
        assertFalse(p.inside(100, -40));
        assertNotNull(p.cellAt(100 + 12 * 5 + 4, -40 + 3 * 5));
        assertNull(p.cellAt(100 + 7 * 5, -40 + 7 * 5));
    }

    private static int count(final boolean[] b)
    {
        int n = 0;
        for (final boolean v : b)
        {
            n += v ? 1 : 0;
        }
        return n;
    }

    @Test
    void theSameTerrainGivesTheSamePlan()
    {
        final Gson gson = new Gson();
        final WallTerrain t = example();
        t.water[t.index(2, 7)] = 4;
        final String a = gson.toJson(new WallPlanner(t).run().plan(100, -40, 5, bearing(200), 8));
        final String b = gson.toJson(new WallPlanner(t).run().plan(100, -40, 5, bearing(200), 8));
        assertEquals(a, b);
    }

    @Test
    void stepsOneAtATimeGiveTheSamePlanAsOneRun()
    {
        final Gson gson = new Gson();
        final WallTerrain t = example();
        t.water[t.index(2, 6)] = 4;
        t.water[t.index(2, 7)] = 4;
        final WallPlanner sliced = new WallPlanner(t);
        int steps = 0;
        while (!sliced.step())
        {
            steps++;
        }
        assertEquals(sliced.changes(), steps);
        assertTrue(sliced.done());
        assertTrue(sliced.step(), "a finished climb stays finished");
        assertEquals(gson.toJson(new WallPlanner(t).run().plan(0, 0, 5, null, 8)), gson.toJson(sliced.plan(0, 0, 5, null, 8)));
    }

    @Test
    void anyTimeBudgetGivesTheSamePlan()
    {
        final Gson gson = new Gson();
        final WallTerrain t = example();
        t.water[t.index(2, 6)] = 4;
        t.water[t.index(2, 7)] = 4;
        t.blocked[t.index(7, 11)] = true;
        final WallPlanner sliced = new WallPlanner(t);
        int calls = 0;
        while (!sliced.done())
        {
            sliced.work(0L); // a deadline already past: one candidate per call
            calls++;
        }
        assertTrue(calls > sliced.changes() * 10, "the work was cut into small pieces: " + calls);
        final WallPlanner whole = new WallPlanner(t).run();
        assertEquals(whole.changes(), sliced.changes());
        assertEquals(gson.toJson(whole.plan(0, 0, 5, bearing(200), 8)), gson.toJson(sliced.plan(0, 0, 5, bearing(200), 8)));
    }

    @Test
    void eachChangeLowersTheCost()
    {
        final WallTerrain t = example();
        t.water[t.index(2, 6)] = 4;
        t.water[t.index(2, 8)] = 4;
        final WallPlanner w = new WallPlanner(t);
        double last = w.cost();
        while (!w.step())
        {
            assertTrue(w.cost() < last);
            assertEquals(w.cost(), w.cost(w.region()), 1e-9);
            last = w.cost();
        }
    }

    @Test
    void aBuildingAtTheGridEdgeBlocksThePlan()
    {
        final WallTerrain t = new WallTerrain(N).fill(64);
        t.building(0, 6, 3, 8);
        final WallPlan p = new WallPlanner(t).run().plan(0, 0, 5, null, 8);
        assertFalse(p.ok());
        assertEquals("building_edge", p.reason);
    }

    @Test
    void waterAllAroundBlocksThePlan()
    {
        final WallTerrain t = new WallTerrain(N).fill(64);
        for (int i = 0; i < t.water.length; i++)
        {
            t.water[i] = 5;
        }
        t.building(6, 6, 9, 9);
        for (int z = 5; z <= 10; z++)
        {
            for (int x = 5; x <= 10; x++)
            {
                t.water[t.index(x, z)] = 0; // an island just big enough for the buildings and their margin
            }
        }
        final WallPlanner w = new WallPlanner(t).run();
        final WallPlan p = w.plan(0, 0, 5, null, 8);
        assertFalse(p.ok());
        assertEquals("forbidden", p.reason);
        assertTrue(w.changes() <= WallPlanner.MAX_CHANGES);
    }

    @Test
    void aStepOfFourBlocksBlocksThePlan()
    {
        // A wall of terrain 4 blocks high crossing the whole grid at x 8: every loop must step over it.
        final WallTerrain t = new WallTerrain(N).fill(64);
        for (int z = 0; z < N; z++)
        {
            for (int x = 8; x < N; x++)
            {
                t.height[t.index(x, z)] = 60; // 4 lower east of x 8; cliff cells only where the drop is outward
            }
        }
        t.building(4, 4, 11, 11);
        final WallPlan p = new WallPlanner(t, 0).run().plan(0, 0, 5, null, 8);
        assertFalse(p.ok());
        assertEquals("forbidden", p.reason);
    }

    @Test
    void noBuildingsStartsFromACentreSquare()
    {
        final WallPlanner w = new WallPlanner(new WallTerrain(N).fill(64)).run();
        final WallPlan p = w.plan(0, 0, 5, null, 8);
        assertTrue(p.ok());
        assertTrue(p.region >= 1);
        assertEquals(1, p.gates.size());
    }

    @Test
    void aSecondRoadMoreThan90DegreesAwayGetsASecondGate()
    {
        final List<double[]> targets = new ArrayList<>(bearing(180));
        targets.add(bearing(0).get(0)); // north, 180 degrees from the first
        final WallPlan p = new WallPlanner(example()).run().plan(0, 0, 5, targets, 8);
        assertEquals(2, p.gates.size());
        assertEquals(2, p.loop.get(p.gates.get(0)).facing);
        assertEquals(0, p.loop.get(p.gates.get(1)).facing);
        final List<double[]> near = new ArrayList<>(bearing(180));
        near.add(bearing(240).get(0)); // 60 degrees away: one gate serves both
        assertEquals(1, new WallPlanner(example()).run().plan(0, 0, 5, near, 8).gates.size());
    }

    @Test
    void cornersFaceTheirOuterDiagonal()
    {
        final WallPlan p = new WallPlanner(example()).run().plan(0, 0, 5, null, 8);
        for (final WallPlan.Cell c : p.loop)
        {
            if (c.piece != Piece.CORNER)
            {
                continue;
            }
            final int expected = c.x == 12 ? (c.z == 3 ? 0 : 1) : (c.z == 11 ? 2 : 3);
            assertEquals(expected, c.facing, "corner at " + c.x + "," + c.z);
        }
    }

    @Test
    void aRepairedPlanDropsBadIndices()
    {
        final WallPlan p = new WallPlanner(example()).run().plan(0, 0, 5, null, 8);
        p.gates.add(999);
        p.towers.add(-1);
        p.loop.get(0).piece = null;
        p.loop.get(1).facing = 7;
        p.status = null;
        p.repair();
        assertEquals(1, p.gates.size());
        assertEquals(6, p.towers.size());
        assertEquals(Piece.STRAIGHT, p.loop.get(0).piece);
        assertEquals(3, p.loop.get(1).facing);
        assertTrue(p.ok());
        final WallPlan back = new Gson().fromJson(new Gson().toJson(p), WallPlan.class);
        back.repair();
        assertEquals(p.loop.size(), back.loop.size());
        assertEquals(p.loop.get(5).piece, back.loop.get(5).piece);
    }
}
