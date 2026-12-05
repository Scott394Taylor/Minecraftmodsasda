package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SolverTest
{
    private static final Pos WH = AssignmentScorerTest.WAREHOUSE;
    private final AssignmentScorer scorer = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2);

    private static Batch critical(final Pos to)
    {
        return new Batch(Batch.Kind.DELIVERY, List.of(new PlanTask("crit", true, to, 3000, PriorityClass.CRITICAL, true, 0)), List.of());
    }

    @Test
    void urgentBatchChoosesFirstAndEachCourierGetsOneBatch()
    {
        final List<Batch> batches = List.of(critical(new Pos(0, 64, 60)), AssignmentScorerTest.builderBatch());
        final Solver.Result r = Solver.solve(List.of(AssignmentScorerTest.hauler(), AssignmentScorerTest.runner()), batches, WH, scorer, 10, 2);
        assertEquals(2, r.assignments().size());
        assertEquals(2, r.assignments().stream().map(a -> a.courier().id()).distinct().count());
        final Solver.Assignment crit = r.assignments().stream().filter(a -> a.batch() == batches.get(0)).findFirst().orElseThrow();
        assertEquals(Specialization.RUNNER, crit.courier().spec());
        final Solver.Assignment big = r.assignments().stream().filter(a -> a.batch() == batches.get(1)).findFirst().orElseThrow();
        assertEquals(Specialization.HAULER, big.courier().spec());
    }

    @Test
    void localImprovementNeverLowersTotalAndFindsBestPairing()
    {
        // Greedy gives the critical single to the Hauler (it stands right at the destination), which leaves the
        // big batch to the Runner, who can only take 2 of 3. The swap pass must reach the better total.
        final CourierState hauler = new CourierState(1, Specialization.HAULER, new Pos(0, 64, 58), 0, 4, 20, 10, 15, 10);
        final CourierState runner = new CourierState(2, Specialization.RUNNER, new Pos(0, 64, 70), 0, 2, 20, 10, 5, 10);
        final List<Batch> batches = List.of(critical(new Pos(0, 64, 60)), AssignmentScorerTest.builderBatch());
        final Solver.Result r = Solver.solve(List.of(hauler, runner), batches, WH, scorer, 10, 2);
        final double total = r.assignments().stream().mapToDouble(a -> a.scored().score()).sum();
        final double option1 = scorer.score(hauler, batches.get(0), WH).score() + scorer.score(runner, batches.get(1), WH).score();
        final double option2 = scorer.score(runner, batches.get(0), WH).score() + scorer.score(hauler, batches.get(1), WH).score();
        assertEquals(Math.max(option1, option2), total, 1e-9);
    }

    @Test
    void criticalPreemptsWhenEveryQueueIsFull()
    {
        final CourierState full = new CourierState(5, Specialization.GENERALIST, WH, 10, 4, 20, 10, 10, 10);
        final Solver.Result r = Solver.solve(List.of(full), List.of(critical(new Pos(0, 64, 30))), WH, scorer, 10, 2);
        assertTrue(r.assignments().isEmpty());
        assertEquals(1, r.preemptions().size());
        assertEquals("crit", r.preemptions().get(0).task().id());
    }

    @Test
    void routineWorkNeverPreempts()
    {
        final CourierState full = new CourierState(5, Specialization.GENERALIST, WH, 10, 4, 20, 10, 10, 10);
        final Solver.Result r = Solver.solve(List.of(full), List.of(AssignmentScorerTest.builderBatch()), WH, scorer, 10, 2);
        assertTrue(r.assignments().isEmpty());
        assertTrue(r.preemptions().isEmpty());
    }

    @Test
    void dispatcherCapLimitsAssignmentsPerPass()
    {
        final List<CourierState> cs = List.of(AssignmentScorerTest.hauler(), AssignmentScorerTest.runner(),
            new CourierState(3, Specialization.GENERALIST, WH, 0, 2, 20, 5, 5, 5));
        final List<Batch> batches = List.of(critical(new Pos(0, 64, 60)), AssignmentScorerTest.builderBatch(),
            new Batch(Batch.Kind.PICKUP_LOOP, List.of(new PlanTask("p", false, new Pos(5, 64, 5), 0, PriorityClass.LOW, true, 3)), List.of()));
        final Solver.Result r = Solver.solve(cs, batches, WH, scorer, 2, 2);
        assertEquals(2, r.assignments().size());
    }
}
