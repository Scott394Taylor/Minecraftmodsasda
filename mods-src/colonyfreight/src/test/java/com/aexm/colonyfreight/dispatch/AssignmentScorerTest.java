package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssignmentScorerTest
{
    static final Pos WAREHOUSE = new Pos(0, 64, 0);
    static final Pos BUILDER = new Pos(100, 64, 0);
    private final AssignmentScorer scorer = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2);

    static Batch builderBatch()
    {
        return new Batch(Batch.Kind.DELIVERY, List.of(
            new PlanTask("a", true, BUILDER, 2050, PriorityClass.HIGH, true, 0),
            new PlanTask("b", true, BUILDER, 2050, PriorityClass.HIGH, true, 1),
            new PlanTask("c", true, BUILDER, 2050, PriorityClass.HIGH, true, 2)), List.of());
    }

    static CourierState hauler()
    {
        return new CourierState(1, Specialization.HAULER, WAREHOUSE, 0, 4, 18, 30, 15, 40);
    }

    static CourierState runner()
    {
        return new CourierState(2, Specialization.RUNNER, new Pos(0, 64, 50), 0, 2, 20, 40, 5, 10);
    }

    /** docs/03 section 4 worked example. */
    @Test
    void docsWorkedExample()
    {
        final AssignmentScorer.Scored h = scorer.score(hauler(), builderBatch(), WAREHOUSE);
        // 6.15 - 2.00 + 0.5*1 + 0.5*1 - 0 - 0.3*0.1 + 0.3*85/297
        assertEquals(3, h.taken().size());
        assertEquals(200.0, h.route(), 1e-9);
        assertEquals(5.2059, h.score(), 1e-3);

        final AssignmentScorer.Scored r = scorer.score(runner(), builderBatch(), WAREHOUSE);
        // takes 2 (1 + Adaptability 5 / 5): 4.10 - 2.50 + 0.5*2/3 + 0 - 0 - 0 + 0.3*55/297
        assertEquals(2, r.taken().size());
        assertEquals(250.0, r.route(), 1e-9);
        assertEquals(1.9889, r.score(), 1e-3);
        assertTrue(h.score() > r.score());
    }

    @Test
    void fullQueueTakesNothing()
    {
        final CourierState full = new CourierState(3, Specialization.GENERALIST, WAREHOUSE, 10, 4, 20, 1, 1, 1);
        assertEquals(Double.NEGATIVE_INFINITY, scorer.score(full, builderBatch(), WAREHOUSE).score());
        assertEquals(1, scorer.score(full, builderBatch(), WAREHOUSE, 1).taken().size());
    }

    @Test
    void backhaulFillsLeftoverSlotsAndRouteVisitsIt()
    {
        final Batch b = new Batch(Batch.Kind.DELIVERY,
            List.of(new PlanTask("d", true, BUILDER, 1000, PriorityClass.NORMAL, true, 0)),
            List.of(new PlanTask("p", false, new Pos(100, 64, 10), 0, PriorityClass.LOW, true, 1)));
        final AssignmentScorer.Scored s = scorer.score(hauler(), b, WAREHOUSE);
        assertEquals(List.of("d", "p"), s.taken().stream().map(PlanTask::id).toList());
        // 0 -> wh 0, wh -> builder 100, builder -> pickup 10, pickup -> wh sqrt(100^2 + 10^2)
        assertEquals(110 + Math.sqrt(10100), s.route(), 1e-9);
    }

    @Test
    void roleMatches()
    {
        final Batch single = new Batch(Batch.Kind.DELIVERY, List.of(new PlanTask("x", true, BUILDER, 3000, PriorityClass.CRITICAL, true, 0)), List.of());
        final Batch loop = new Batch(Batch.Kind.PICKUP_LOOP, List.of(new PlanTask("y", false, BUILDER, 0, PriorityClass.LOW, true, 0)), List.of());
        assertEquals(1.0, AssignmentScorer.specMatch(Specialization.RUNNER, single));
        assertEquals(0.0, AssignmentScorer.specMatch(Specialization.RUNNER, loop));
        assertEquals(1.0, AssignmentScorer.specMatch(Specialization.HAULER, builderBatch()));
        assertEquals(0.5, AssignmentScorer.specMatch(Specialization.HAULER, single));
        assertEquals(1.0, AssignmentScorer.specMatch(Specialization.COLLECTOR, loop));
        assertEquals(0.5, AssignmentScorer.specMatch(Specialization.GENERALIST, loop));
    }
}
