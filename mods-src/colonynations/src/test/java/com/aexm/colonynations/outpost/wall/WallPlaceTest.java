package com.aexm.colonynations.outpost.wall;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.WallStyleDef;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Where a wall piece stands and which blueprint it is (docs/outposts/design.md 7.6; Phase 2b part 3). */
public class WallPlaceTest
{
    private static final Content CONTENT = TestContent.get();

    private static WallPlan plan()
    {
        final WallPlanner w = new WallPlanner(WallPlannerTest.example());
        w.run();
        return w.plan(1000, -2000, 5, WallPlannerTest.bearing(200), 8);
    }

    @Test
    void theAnchorIsTheBlueprintsPrimaryOffsetOneAboveTheGround()
    {
        final WallPlan p = plan();
        assertTrue(p.ok());
        assertTrue(WallPlace.fits(p));
        for (int i = 0; i < p.loop.size(); i++)
        {
            final WallPlan.Cell c = p.loop.get(i);
            final int[] a = WallPlace.anchor(p, i);
            assertEquals(1000 + c.x * 5 + 2, a[0]);
            assertEquals(c.h + 1, a[1]);
            assertEquals(-2000 + c.z * 5 + 2, a[2]);
            assertEquals(c.facing, WallPlace.rotation(p, i), "facing is the index into NOT_MIRRORED");
        }
        p.cell = 6;
        assertFalse(WallPlace.fits(p), "the blueprints are one 5 x 5 cell");
    }

    @Test
    void theBlueprintFollowsThePieceAndATowerSlotTakesTheTowerOnLevelThree()
    {
        final WallPlan p = plan();
        final WallStyleDef style = CONTENT.wallStyles.get("valeborn");
        assertNotNull(style);
        final int gate = p.gates.get(0);
        assertEquals("valeborn/palisade/gate.blueprint", WallPlace.path(style, p, gate, 1));
        assertEquals("valeborn/stone/gate.blueprint", WallPlace.path(style, p, gate, 2));
        final int tower = p.towers.get(0);
        assertEquals(style.segment(3, WallStyleDef.TOWER), WallPlace.path(style, p, tower, 3));
        assertNotNull(WallPlace.path(style, p, tower, 3));
        assertNull(WallPlace.path(style, p, gate, 0));
        assertNull(WallPlace.path(null, p, gate, 1));
    }

    @Test
    void builtPiecesWaitForTheirPasteInBuildOrder()
    {
        final WallPlan p = plan();
        assertTrue(WallPlace.toPlace(p).isEmpty());
        final List<Integer> order = WallBuild.order(p);
        WallBuild.markBuilt(p, order.get(0), 1);
        WallBuild.markBuilt(p, order.get(1), 1);
        assertEquals(List.of(order.get(0), order.get(1)), WallPlace.toPlace(p));
        WallPlace.placed(p, order.get(0), 1);
        assertEquals(List.of(order.get(1)), WallPlace.toPlace(p));
        WallPlace.placed(p, order.get(1), 3);
        assertEquals(1, p.loop.get(order.get(1)).placed, "never above what is built");
        assertTrue(WallPlace.toPlace(p).isEmpty());
        WallBuild.markBuilt(p, order.get(0), 2);
        assertEquals(List.of(order.get(0)), WallPlace.toPlace(p), "a stone piece replaces the palisade");
    }

    @Test
    void aRealPlanKeepsTheLevelOfTheSimulatedWall()
    {
        final WallPlan old = plan();
        for (final int i : WallBuild.todo(old, 1))
        {
            WallBuild.markBuilt(old, i, 1);
        }
        for (final int i : WallBuild.todo(old, 2))
        {
            WallBuild.markBuilt(old, i, 2);
        }
        WallBuild.markBuilt(old, WallBuild.todo(old, 3).get(0), 3); // one tower: the level stays 2
        assertEquals(2, WallBuild.level(old));
        final WallPlan fresh = plan();
        assertEquals(2, WallPlace.carry(old, fresh));
        assertEquals(fresh.pieces(), WallPlace.toPlace(fresh).size(), "every piece is pasted on the real ground");
        assertEquals(0, WallBuild.towersBuilt(fresh), "only whole levels carry over");
        assertEquals(0, WallPlace.carry(plan(), plan()), "nothing built, nothing carried");
    }

    @Test
    void aPieceStandsWhenNineTenthsOfItsBlocksAreThere()
    {
        assertTrue(WallPlace.standing(36, 40));
        assertFalse(WallPlace.standing(35, 40));
        assertFalse(WallPlace.standing(0, 0));
    }
}
