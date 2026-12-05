package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TaskBoardTest
{
    private static final Classification NORMAL = new Classification(PriorityClass.NORMAL, "routine");

    private static TaskBoard.Observed queued(final String id)
    {
        return new TaskBoard.Observed(id, TaskKind.DELIVERY, NORMAL, TaskBoard.Status.QUEUED, -1, 1L, "minecraft:stone", 64);
    }

    private static TaskBoard.Observed assigned(final String id, final int courier)
    {
        return new TaskBoard.Observed(id, TaskKind.DELIVERY, NORMAL, TaskBoard.Status.ASSIGNED, courier, 1L, "minecraft:stone", 64);
    }

    @Test
    void lifecycleRecordsLeadTime()
    {
        final TaskBoard b = new TaskBoard(new KpiWindow(16));
        List<TaskBoard.Event> ev = b.update(List.of(queued("a")), Set.of(), 100);
        assertEquals(List.of(TaskBoard.EventType.CREATED), ev.stream().map(TaskBoard.Event::type).toList());

        ev = b.update(List.of(assigned("a", 7)), Set.of(), 160);
        assertEquals(TaskBoard.EventType.ASSIGNED, ev.get(0).type());
        assertEquals(60, ev.get(0).leadTicks());
        assertEquals(7, b.get("a").courierId);

        // same courier again: no duplicate event
        assertEquals(0, b.update(List.of(assigned("a", 7)), Set.of(), 170).size());

        ev = b.update(List.of(), Set.of(), 400);
        assertEquals(TaskBoard.EventType.COMPLETED, ev.get(0).type());
        assertEquals(300, ev.get(0).leadTicks());
        assertNull(b.get("a"));
        assertEquals(1, b.kpis().summary(400, 1000, null).completed());
    }

    @Test
    void failedTasksAreNotLeadTimes()
    {
        final TaskBoard b = new TaskBoard(new KpiWindow(16));
        b.update(List.of(queued("a")), Set.of(), 0);
        final List<TaskBoard.Event> ev = b.update(List.of(), Set.of("a"), 50);
        assertEquals(TaskBoard.EventType.FAILED, ev.get(0).type());
        final KpiWindow.Summary s = b.kpis().summary(50, 1000, null);
        assertEquals(0, s.completed());
        assertEquals(1, s.failed());
    }

    @Test
    void restoredRecordKeepsFirstSeenSoAgingSurvivesRestart()
    {
        final TaskBoard b = new TaskBoard(new KpiWindow(16));
        b.restore("a", 10, TaskKind.PICKUP, new Classification(PriorityClass.LOW, "pickup"));
        final List<TaskBoard.Event> ev = b.update(List.of(queued("a")), Set.of(), 5000);
        assertEquals(0, ev.size());
        assertEquals(10, b.get("a").firstSeen);
    }

    @Test
    void reassignmentToAnotherCourierIsReported()
    {
        final TaskBoard b = new TaskBoard(new KpiWindow(16));
        b.update(List.of(assigned("a", 1)), Set.of(), 0);
        final List<TaskBoard.Event> ev = b.update(List.of(assigned("a", 2)), Set.of(), 10);
        assertEquals(TaskBoard.EventType.ASSIGNED, ev.get(0).type());
    }

    @Test
    void backlogCountsByClass()
    {
        final TaskBoard b = new TaskBoard(new KpiWindow(16));
        b.update(List.of(queued("a"), queued("b"),
            new TaskBoard.Observed("c", TaskKind.PICKUP, new Classification(PriorityClass.LOW, "pickup"), TaskBoard.Status.QUEUED, -1, 2L, "", 0)), Set.of(), 0);
        assertEquals(2, b.backlogByClass().get(PriorityClass.NORMAL));
        assertEquals(1, b.backlogByClass().get(PriorityClass.LOW));
        assertEquals(0, b.backlogByClass().get(PriorityClass.CRITICAL));
    }
}
