package com.aexm.colonynations.outpost;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.faction.FactionRank;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;
import com.aexm.colonynations.outpost.wall.WallPlanner;
import com.aexm.colonynations.outpost.wall.WallPlannerTest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The player's "Raise wall" action (docs/outposts/design.md 7.6, 7.7; Phase 2b part 3). */
public class WallRaiseTest
{
    private static final Content CONTENT = TestContent.get();
    private static final String SOVEREIGN = "00000000-0000-0000-0000-000000000001";
    private static final String MEMBER = "00000000-0000-0000-0000-000000000002";

    private static Nation faction(final NationKind kind)
    {
        final Nation n = new Nation();
        n.id = "f1";
        n.kind = kind;
        n.ownerUuid = SOVEREIGN;
        if (kind != NationKind.AI)
        {
            n.members.put(SOVEREIGN, FactionRank.SOVEREIGN);
            n.members.put(MEMBER, FactionRank.MEMBER);
        }
        return n;
    }

    private static OutpostRecord record()
    {
        final WallPlanner w = new WallPlanner(WallPlannerTest.example());
        w.run();
        final OutpostRecord r = new OutpostRecord();
        r.wall = w.plan(0, 0, 5, WallPlannerTest.bearing(200), 8);
        return r;
    }

    private static void finish(final WallPlan p, final int level)
    {
        for (final int i : WallBuild.todo(p, level))
        {
            WallBuild.markBuilt(p, i, level);
        }
    }

    @Test
    void theSovereignPaysEachLevelsFeeInEmeraldItems()
    {
        final OutpostRulesDef rules = CONTENT.outpostRules();
        final Nation n = faction(NationKind.PLAYER);
        final OutpostRecord r = record();
        assertEquals(10, WallRaise.fee(rules, r));
        assertEquals(WallRaise.Verdict.FUNDS, WallRaise.check(n, SOVEREIGN, rules, r, 9));
        assertEquals(WallRaise.Verdict.OK, WallRaise.check(n, SOVEREIGN, rules, r, 10));
        assertEquals(WallRaise.Verdict.RANK, WallRaise.check(n, MEMBER, rules, r, 99), "a plain member may not");
        assertEquals(WallRaise.Verdict.AI, WallRaise.check(faction(NationKind.AI), SOVEREIGN, rules, r, 99));
        assertEquals(1, WallRaise.raise(r));
        assertEquals(WallRaise.Verdict.BUILDING, WallRaise.check(n, SOVEREIGN, rules, r, 99), "one level at a time");
        finish(r.wall, 1);
        assertEquals(25, WallRaise.fee(rules, r));
        assertEquals(WallRaise.Verdict.OK, WallRaise.check(n, SOVEREIGN, rules, r, 25));
        WallRaise.raise(r);
        finish(r.wall, 2);
        assertEquals(40, WallRaise.fee(rules, r));
        WallRaise.raise(r);
        finish(r.wall, 3);
        assertEquals(0, WallRaise.next(r));
        assertEquals(WallRaise.Verdict.TOP, WallRaise.check(n, SOVEREIGN, rules, r, 99));
    }

    @Test
    void aStoppedRaiseResumesWithoutAFeeAndABadPlanIsRefused()
    {
        final OutpostRulesDef rules = CONTENT.outpostRules();
        final Nation n = faction(NationKind.PLAYER);
        final OutpostRecord r = record();
        WallRaise.raise(r);
        assertFalse(WallRaise.mayResume(n, SOVEREIGN, r), "nothing stopped");
        r.wallStop = "removed";
        assertTrue(WallRaise.mayResume(n, SOVEREIGN, r));
        assertFalse(WallRaise.mayResume(n, MEMBER, r));
        WallRaise.resume(r);
        assertNull(r.wallStop);
        final OutpostRecord blocked = record();
        blocked.wall.status = "blocked";
        assertEquals(WallRaise.Verdict.NO_PLAN, WallRaise.check(n, SOVEREIGN, rules, blocked, 99));
        final OutpostRecord odd = record();
        odd.wall.cell = 6;
        assertEquals(WallRaise.Verdict.CELL, WallRaise.check(n, SOVEREIGN, rules, odd, 99));
        assertEquals(WallRaise.Verdict.NO_PLAN, WallRaise.check(n, SOVEREIGN, rules, new OutpostRecord(), 99));
    }
}
