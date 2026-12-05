package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatcherTest
{
    private static final Pos BUILDER = new Pos(100, 64, 0);

    private static PlanTask delivery(final String id, final Pos to, final PriorityClass c, final int idx)
    {
        return new PlanTask(id, true, to, c.base(), c, true, idx);
    }

    private static PlanTask pickup(final String id, final Pos at, final boolean due, final int idx)
    {
        return new PlanTask(id, false, at, PriorityClass.LOW.base(), PriorityClass.LOW, due, idx);
    }

    @Test
    void waveLimitHoldsTheRestOfALargeOrderButNeverCritical()
    {
        final List<PlanTask> tasks = new ArrayList<>();
        for (int i = 0; i < 12; i++)
        {
            tasks.add(delivery("g" + i, BUILDER, PriorityClass.HIGH, i));
        }
        tasks.add(delivery("crit", BUILDER, PriorityClass.CRITICAL, 12));
        // docs/03 section 5: 5 stacks already on their way, wave of 8 -> 3 more may go now.
        // The Critical one is never held but does count toward the wave, so 2 High ones go with it.
        final Batcher.Result r = Batcher.build(tasks, Map.of(BUILDER, 5), Batcher.Settings.DEFAULT);
        assertEquals(10, r.held().size());
        final int planned = r.batches().stream().mapToInt(b -> b.main().size()).sum();
        assertEquals(3, planned);
        assertEquals("crit", r.batches().get(0).main().get(0).id());
        for (final Batch b : r.batches())
        {
            assertTrue(b.main().size() <= 3);
        }
    }

    @Test
    void backhaulTakesNearbyPickupsIncludingNotYetDueOnes()
    {
        final List<PlanTask> tasks = List.of(
            delivery("d", BUILDER, PriorityClass.NORMAL, 0),
            pickup("near", new Pos(110, 64, 0), true, 1),
            pickup("nearLater", new Pos(100, 64, 12), false, 2),
            pickup("far", new Pos(300, 64, 0), true, 3),
            pickup("farLater", new Pos(310, 64, 0), false, 4));
        final Batcher.Result r = Batcher.build(tasks, Map.of(), Batcher.Settings.DEFAULT);
        final Batch del = r.batches().stream().filter(b -> b.kind() == Batch.Kind.DELIVERY).findFirst().orElseThrow();
        assertEquals(List.of("near", "nearLater"), del.backhaul().stream().map(PlanTask::id).toList());
        // "far" makes its own loop; "farLater" is not due and is not next to a delivery, so it waits.
        final List<Batch> loops = r.batches().stream().filter(b -> b.kind() == Batch.Kind.PICKUP_LOOP).toList();
        assertEquals(1, loops.size());
        assertEquals(List.of("far"), loops.get(0).main().stream().map(PlanTask::id).toList());
    }

    @Test
    void pickupLoopsChainNearestStops()
    {
        final List<PlanTask> tasks = List.of(
            pickup("a", new Pos(0, 64, 100), true, 0),
            pickup("c", new Pos(0, 64, 140), true, 1),
            pickup("b", new Pos(0, 64, 120), true, 2),
            pickup("d", new Pos(0, 64, 500), true, 3));
        final Batcher.Result r = Batcher.build(tasks, Map.of(), Batcher.Settings.DEFAULT);
        assertEquals(List.of("a", "b", "c"), r.batches().get(0).main().stream().map(PlanTask::id).toList());
        assertEquals(List.of("d"), r.batches().get(1).main().stream().map(PlanTask::id).toList());
    }

    @Test
    void everyTaskIsPlannedHeldOrWaitingExactlyOnce()
    {
        final List<PlanTask> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++)
        {
            final Pos p = new Pos((i % 5) * 20, 64, (i % 3) * 20);
            tasks.add(i % 3 == 0 ? pickup("t" + i, p, i % 2 == 0, i) : delivery("t" + i, p, PriorityClass.values()[i % 4], i));
        }
        final Batcher.Result r = Batcher.build(tasks, Map.of(), Batcher.Settings.DEFAULT);
        final List<String> seen = new ArrayList<>();
        r.batches().forEach(b -> { b.main().forEach(t -> seen.add(t.id())); b.backhaul().forEach(t -> seen.add(t.id())); });
        r.held().forEach(t -> seen.add(t.id()));
        assertEquals(seen.size(), seen.stream().distinct().count());
        assertTrue(seen.size() <= tasks.size());
    }
}
