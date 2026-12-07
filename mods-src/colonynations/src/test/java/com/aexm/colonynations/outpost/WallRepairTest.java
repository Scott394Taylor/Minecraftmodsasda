package com.aexm.colonynations.outpost;

import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlace;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallPlannerTest;
import com.aexm.colonynations.outpost.wall.WallRepair;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Finding and putting back damaged wall pieces (docs/outposts/design.md 7.9; Phase 2b part 3b). */
public class WallRepairTest
{
    private static final String SOVEREIGN = "00000000-0000-0000-0000-000000000001";
    private static final String MEMBER = "00000000-0000-0000-0000-000000000002";

    private static OutpostRecord record()
    {
        final WallPlanner w = new WallPlanner(WallPlannerTest.example());
        w.run();
        final OutpostRecord r = new OutpostRecord();
        r.wall = w.plan(0, 0, 5, WallPlannerTest.bearing(200), 8);
        return r;
    }

    private static Nation player()
    {
        final Nation n = new Nation();
        n.id = "f1";
        n.kind = NationKind.PLAYER;
        n.ownerUuid = SOVEREIGN;
        n.members.put(SOVEREIGN, FactionRank.SOVEREIGN);
        n.members.put(MEMBER, FactionRank.MEMBER);
        return n;
    }

    @Test
    void aDamagedPieceWaitsAgainAndKeepsItsLevel()
    {
        final OutpostRecord r = record();
        final WallPlan p = r.wall;
        assertTrue(p.ok());
        final List<Integer> order = WallBuild.order(p);
        final int a = order.get(0);
        final int b = order.get(1);
        WallBuild.markBuilt(p, a, 1);
        WallBuild.markBuilt(p, b, 1);
        assertTrue(WallRepair.toCheck(p, -1).isEmpty(), "nothing stands before it is placed");
        WallPlace.placed(p, a, 1);
        WallPlace.placed(p, b, 1);
        assertEquals(List.of(a, b), WallRepair.toCheck(p, -1));
        assertEquals(List.of(b), WallRepair.toCheck(p, a), "the cell a work order has is not checked");
        assertEquals(2, WallRepair.standing(p));
        assertTrue(WallRepair.damage(p, b));
        assertFalse(WallRepair.damage(p, b), "already waiting");
        assertFalse(WallRepair.damage(p, -1));
        assertFalse(WallRepair.damage(p, p.loop.size()));
        assertEquals(1, p.loop.get(b).built, "the level is kept");
        assertEquals(0, p.loop.get(b).placed);
        assertEquals(List.of(b), WallPlace.toPlace(p), "it waits for its order or paste again");
        assertEquals(1, WallRepair.standing(p));
    }

    @Test
    void theSovereignChecksAndResumesAStoppedRepairButAMemberMayNot()
    {
        final OutpostRecord r = record();
        final Nation n = player();
        final WallPlan p = r.wall;
        assertFalse(WallRaise.mayCheck(n, SOVEREIGN, r), "nothing stands yet");
        final int a = WallBuild.order(p).get(0);
        WallBuild.markBuilt(p, a, 1);
        WallPlace.placed(p, a, 1);
        assertTrue(WallRaise.mayCheck(n, SOVEREIGN, r));
        assertFalse(WallRaise.mayCheck(n, MEMBER, r));
        final Nation ai = new Nation();
        ai.id = "f2";
        ai.kind = NationKind.AI;
        assertFalse(WallRaise.mayCheck(ai, SOVEREIGN, r), "AI outposts are checked at dawn");
        WallRepair.damage(p, a);
        r.wallStop = "removed";
        assertTrue(WallRaise.mayResume(n, SOVEREIGN, r), "a repair order removed with nothing put back may resume");
        assertFalse(WallRaise.mayResume(n, MEMBER, r));
        WallPlace.placed(p, a, 1);
        assertFalse(WallRaise.mayResume(n, SOVEREIGN, r), "nothing left to raise or put back");
    }

    @Test
    void theAdminRaiseNeedsNoFeeButOneLevelAtATime()
    {
        final OutpostRecord r = record();
        assertEquals(WallRaise.Verdict.OK, WallRaise.adminCheck(r));
        WallRaise.raise(r);
        assertEquals(WallRaise.Verdict.BUILDING, WallRaise.adminCheck(r));
        for (final int i : WallBuild.todo(r.wall, 1))
        {
            WallBuild.markBuilt(r.wall, i, 1);
        }
        assertEquals(WallRaise.Verdict.OK, WallRaise.adminCheck(r));
        r.wall.cell = 6;
        assertEquals(WallRaise.Verdict.CELL, WallRaise.adminCheck(r));
        r.wall = null;
        assertEquals(WallRaise.Verdict.NO_PLAN, WallRaise.adminCheck(r));
    }

    @Test
    void anOldRecordLoadsUncheckedWithNoRepairOrder()
    {
        final OutpostRecord r = record();
        r.wallDamaged = -7;
        r.wallOrderRepair = true;
        r.repair();
        assertEquals(-1, r.wallDamaged);
        assertFalse(r.wallOrderRepair, "no order, so no repair order");
    }
}
