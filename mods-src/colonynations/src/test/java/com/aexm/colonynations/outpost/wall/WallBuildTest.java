package com.aexm.colonynations.outpost.wall;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.data.WallStyleDef;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Wall levels, order, cost and defense rating (docs/outposts/design.md 7.6 to 7.8). */
public class WallBuildTest
{
    private static WallPlan examplePlan()
    {
        final WallPlanner w = new WallPlanner(WallPlannerTest.example());
        w.run();
        final WallPlan p = w.plan(0, 0, 5, WallPlannerTest.bearing(200), 8);
        assertTrue(p.ok(), p.reason);
        return p;
    }

    private static void raise(final WallPlan p, final int level)
    {
        for (final int i : WallBuild.todo(p, level))
        {
            WallBuild.markBuilt(p, i, level);
        }
    }

    @Test
    void theWorkedExampleOfDesign77()
    {
        final Content content = TestContent.get();
        final OutpostRulesDef rules = content.outpostRules();
        final WallStyleDef style = content.wallStyle("valeborn", "monarchy");
        assertNotNull(style);
        final WallPlan p = examplePlan();
        assertEquals(0, WallBuild.level(p));
        assertTrue(WallBuild.canRaise(p, 1));
        assertFalse(WallBuild.canRaise(p, 2), "one level at a time");

        final WallBuild.Cost palisade = WallBuild.cost(p, 1, rules, style, 0, 100, 1);
        assertEquals(31, palisade.pieces);
        assertEquals(10, palisade.fee, 1e-9);
        assertEquals(Map.of("wood", 186.0), palisade.materials);
        raise(p, 1);
        assertEquals(1, WallBuild.level(p));

        final WallBuild.Cost stone = WallBuild.cost(p, 2, rules, style, 0, 100, 1);
        assertEquals(31, stone.pieces);
        assertEquals(25, stone.fee, 1e-9);
        assertEquals(Map.of("stone", 372.0), stone.materials);
        raise(p, 2);
        assertEquals(2, WallBuild.level(p));

        final WallBuild.Cost towers = WallBuild.cost(p, 3, rules, style, 0, 100, 1);
        assertEquals(6, towers.pieces, "the 6 tower slots of design 7.5");
        assertEquals(40, towers.fee, 1e-9);
        assertEquals(180.0, towers.materials.get("stone"), 1e-9);
        assertEquals(36.0, towers.materials.get("wood"), 1e-9);
        assertEquals(8, towers.ratingBefore, 1e-9);
        assertEquals(8 + 9, towers.ratingAfter, 1e-9);
        raise(p, 3);
        assertEquals(3, WallBuild.level(p));
        assertEquals(6, WallBuild.towersBuilt(p));
        assertFalse(WallBuild.canRaise(p, 4));
    }

    @Test
    void theWorkedExampleOfDesign78()
    {
        final OutpostRulesDef rules = TestContent.get().outpostRules();
        assertEquals(17.1, WallBuild.rating(rules, 3, 6, 4, 80, 1), 1e-9);
        assertEquals(0, WallBuild.rating(rules, 0, 0, 0, 80, 1), 1e-9);
        assertEquals(4 * 0.5, WallBuild.rating(rules, 1, 0, 0, 0, 1), 1e-9, "no morale halves the rating");
        assertEquals(0, WallBuild.rating(rules, 3, 6, 4, 80, 0), 1e-9, "no readiness, no defense");
        assertEquals(19, WallBuild.rating(rules, 3, 6, 4, 150, 2), 1e-9, "morale and readiness are clamped");
    }

    @Test
    void theGateIsBuiltFirstThenOutwardInBothDirections()
    {
        final WallPlan p = examplePlan();
        final List<Integer> order = WallBuild.order(p);
        assertEquals(31, order.size(), "every piece once, no cliff cell");
        assertEquals(p.gates.get(0), order.get(0));
        final WallPlan.Cell gate = p.loop.get(order.get(0));
        final WallPlan.Cell a = p.loop.get(order.get(1));
        final WallPlan.Cell b = p.loop.get(order.get(2));
        assertEquals(1, Math.abs(a.x - gate.x) + Math.abs(a.z - gate.z));
        assertEquals(1, Math.abs(b.x - gate.x) + Math.abs(b.z - gate.z));
        assertNotEquals(a.x, b.x, "one on each side of the gate");
        // every prefix of the order is one arc: each new cell touches a cell built before it (cliffs bridge)
        final java.util.Set<Long> done = new java.util.HashSet<>();
        for (final int i : order)
        {
            final WallPlan.Cell c = p.loop.get(i);
            if (!done.isEmpty())
            {
                boolean touches = false;
                for (final WallPlan.Cell o : p.loop)
                {
                    final boolean near = Math.max(Math.abs(o.x - c.x), Math.abs(o.z - c.z)) == 1;
                    touches |= near && (o.piece == Piece.NONE || done.contains(((long) o.x << 32) | o.z));
                }
                assertTrue(touches, "cell " + c.x + "," + c.z + " starts a second arc");
            }
            done.add(((long) c.x << 32) | c.z);
        }
    }

    @Test
    void aSimulatedOutpostBuildsWhatItsStockPaysFor()
    {
        final Content content = TestContent.get();
        final OutpostRulesDef rules = content.outpostRules();
        final WallStyleDef style = content.wallStyle("northfolk", null);
        final WallPlan p = examplePlan();
        final Map<String, Double> stock = new HashMap<>(Map.of("wood", 20.0));
        assertEquals(2, WallBuild.simulateDay(p, 1, rules, style, stock), "wallPiecesPerDay");
        assertEquals(8.0, stock.get("wood"), 1e-9);
        assertEquals(1, WallBuild.simulateDay(p, 1, rules, style, stock), "6 wood left after one more");
        assertEquals(0, WallBuild.simulateDay(p, 1, rules, style, stock), "2 wood pays for nothing");
        assertEquals(3, WallBuild.builtAt(p, 1));
        assertEquals(0, WallBuild.level(p), "a level needs every piece");
        assertEquals(p.gates.get(0), WallBuild.order(p).get(0));
        assertEquals(1, p.loop.get(p.gates.get(0)).built, "the gate went first");
    }

    @Test
    void onlyTowerSlotsRiseToLevelThree()
    {
        final WallPlan p = examplePlan();
        int plain = -1;
        for (int i = 0; i < p.loop.size(); i++)
        {
            if (p.loop.get(i).piece != Piece.NONE && !p.towers.contains(i))
            {
                plain = i;
                break;
            }
        }
        WallBuild.markBuilt(p, plain, 3);
        assertEquals(2, p.loop.get(plain).built);
        final int tower = p.towers.get(0);
        WallBuild.markBuilt(p, tower, 3);
        assertEquals(3, p.loop.get(tower).built);
        assertEquals("tower", WallBuild.segment(p, tower, 3));
        assertEquals(p.loop.get(tower).piece.id(), WallBuild.segment(p, tower, 2));
        WallBuild.markBuilt(p, tower, 1);
        assertEquals(3, p.loop.get(tower).built, "never lowered");
    }

    @Test
    void theStyleIsTheGovernmentsThenTheCulturesThenGeneric()
    {
        final Content content = TestContent.get();
        assertEquals("valeborn", content.wallStyle("valeborn", "monarchy").id);
        assertEquals("stonehold", content.wallStyle("stonehold", "military_order_state").id);
        assertEquals("northfolk", content.wallStyle("northfolk", null).id);
        assertEquals("polis", content.wallStyle("sunreach", "polis").id, "keyed by government since Phase 5b part 2 (design 12.2)");
        assertEquals("generic", content.wallStyle("sunreach", "pharaonic_throne").id, "Old Kingdom wall material UNVERIFIED (O21)");
        assertEquals("generic", content.wallStyle(null, null).id);
        final List<String> pieces = java.util.Arrays.stream(Piece.values()).filter(x -> x != Piece.NONE).map(Piece::id).toList();
        for (final WallStyleDef s : content.wallStyles.values())
        {
            assertTrue(s.complete(pieces), s.id + " misses a piece");
            assertEquals("Colony Nations Walls", s.pack);
        }
        assertEquals(9, content.wallStyles.size(), "4 culture styles and generic, 5 government styles (Phase 5b part 2)");
    }

    @Test
    void aBlockedPlanHasNoLevelAndNothingToBuild()
    {
        final WallPlan p = examplePlan();
        p.status = "blocked";
        assertEquals(0, WallBuild.level(p));
        assertFalse(WallBuild.canRaise(p, 1));
        assertTrue(WallBuild.todo(p, 1).isEmpty());
        assertEquals(-1, WallBuild.next(p, 1));
    }
}
