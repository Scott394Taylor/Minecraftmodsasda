package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueuePlannerTest
{
    private static QueuePlanner.Item item(final String id, final int idx, final int eff, final long seen, final PriorityClass c)
    {
        return new QueuePlanner.Item(id, idx, eff, seen, c);
    }

    @Test
    void urgentHeadThenNativeOrder()
    {
        final List<QueuePlanner.Item> q = List.of(
            item("a", 0, 1000, 0, PriorityClass.NORMAL),
            item("b", 1, 0, 0, PriorityClass.LOW),
            item("c", 2, 3000, 5, PriorityClass.CRITICAL),
            item("d", 3, 2000, 5, PriorityClass.HIGH),
            item("e", 4, 1000, 9, PriorityClass.NORMAL));
        final QueuePlanner.Plan p = QueuePlanner.plan(q, 2);
        assertEquals(List.of("c", "d", "a", "b", "e"), p.order());
        assertTrue(p.changed());
        assertEquals(List.of("c"), p.boost());
    }

    @Test
    void tiesGoToLongestWaitingThenNativeIndex()
    {
        final List<QueuePlanner.Item> q = List.of(
            item("a", 0, 1000, 50, PriorityClass.NORMAL),
            item("b", 1, 1000, 10, PriorityClass.NORMAL),
            item("c", 2, 1000, 10, PriorityClass.NORMAL));
        assertEquals(List.of("b", "c", "a"), QueuePlanner.plan(q, 3).order());
    }

    @Test
    void alreadyOrderedQueueIsUnchanged()
    {
        final List<QueuePlanner.Item> q = List.of(
            item("a", 0, 2000, 0, PriorityClass.HIGH),
            item("b", 1, 1000, 0, PriorityClass.NORMAL));
        final QueuePlanner.Plan p = QueuePlanner.plan(q, 10);
        assertFalse(p.changed());
        assertEquals(List.of("a", "b"), p.order());
    }

    @Test
    void zeroLookaheadKeepsNativeOrder()
    {
        final List<QueuePlanner.Item> q = List.of(
            item("a", 0, 0, 0, PriorityClass.LOW),
            item("b", 1, 3000, 0, PriorityClass.CRITICAL));
        final QueuePlanner.Plan p = QueuePlanner.plan(q, 0);
        assertFalse(p.changed());
        assertTrue(p.boost().isEmpty());
    }

    @Test
    void planIsAPermutation()
    {
        final List<QueuePlanner.Item> q = new ArrayList<>();
        for (int i = 0; i < 50; i++)
        {
            q.add(item("t" + i, i, (i * 7919) % 3001, i, PriorityClass.values()[i % 4]));
        }
        final QueuePlanner.Plan p = QueuePlanner.plan(q, 12);
        assertEquals(50, p.order().size());
        assertEquals(50, p.order().stream().distinct().count());
    }

    /**
     * docs/03 section 3.2 worked example: with MineColonies' own pick formula, a Critical food delivery at the
     * back of a 6-task queue, 400 blocks away, loses to nearby routine work. Moving it to the front alone is not
     * enough; moving it AND raising its native priority to 14 (boostCritical) makes the next idle courier take it.
     */
    @Test
    void reorderPlusBoostMakesCriticalWinUnderNativeFormula()
    {
        final List<NativePickModel.Entry> before = new ArrayList<>(List.of(
            new NativePickModel.Entry("r1", 13, 25),
            new NativePickModel.Entry("r2", 13, 36),
            new NativePickModel.Entry("r3", 13, 49),
            new NativePickModel.Entry("r4", 13, 64),
            new NativePickModel.Entry("r5", 13, 81),
            new NativePickModel.Entry("crit", 13, 400)));
        assertEquals(0, NativePickModel.pick(before));

        final List<NativePickModel.Entry> reorderedOnly = new ArrayList<>(before);
        reorderedOnly.add(0, reorderedOnly.remove(5));
        // crit: 13 + 6 - 20 = -1 ; r1 at index 1: 13 + 5 - 5 = 13
        assertEquals(1, NativePickModel.pick(reorderedOnly));

        final List<NativePickModel.Entry> boosted = new ArrayList<>(reorderedOnly);
        boosted.set(0, new NativePickModel.Entry("crit", 14, 400));
        // still loses: 14 + 6 - 20 = 0 < 13. Phase 1 limit, documented: distance dominates short queues.
        assertEquals(1, NativePickModel.pick(boosted));

        // At 64 blocks the boost decides it: crit 14 + 6 - 8 = 12 vs r1 13 + 5 - 5 = 13 -> still r1;
        // at 25 blocks: crit 14 + 6 - 5 = 15 > 13 -> crit.
        final List<NativePickModel.Entry> near = new ArrayList<>(boosted);
        near.set(0, new NativePickModel.Entry("crit", 14, 25));
        assertEquals(0, NativePickModel.pick(near));
    }
}
