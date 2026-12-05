package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 5: companion route costs are bounded and feed the route term. */
class RouteMetricTest
{
    private static final Pos A = new Pos(0, 64, 0);
    private static final Pos B = new Pos(30, 64, 40); // 50 blocks

    @Test
    void boundedKeepsCostsBetweenStraightLineAndFactor()
    {
        assertEquals(50.0, RouteMetric.bounded((a, b) -> 10.0, 4.0).cost(A, B), 1e-9);   // never shorter than straight
        assertEquals(120.0, RouteMetric.bounded((a, b) -> 120.0, 4.0).cost(A, B), 1e-9); // in range: kept
        assertEquals(200.0, RouteMetric.bounded((a, b) -> 1e9, 4.0).cost(A, B), 1e-9);   // capped at 4x
        assertEquals(50.0, RouteMetric.bounded((a, b) -> Double.NaN, 4.0).cost(A, B), 1e-9);
        assertEquals(50.0, RouteMetric.bounded((a, b) -> { throw new IllegalStateException("boom"); }, 4.0).cost(A, B), 1e-9);
    }

    @Test
    void hazardousRouteLowersTheScore()
    {
        final CourierState c = new CourierState(1, Specialization.GENERALIST, A, 0, 2, 20, 10, 10, 10);
        final Batch b = new Batch(Batch.Kind.DELIVERY, List.of(new PlanTask("t", true, B, 1300, PriorityClass.NORMAL, true, 0)), List.of());
        final AssignmentScorer straight = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2);
        // A companion says every leg costs double (for example a hazard zone on the way).
        final AssignmentScorer hazard = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2,
            RouteMetric.bounded((p, q) -> 2 * p.dist(q), 4.0), null);
        final AssignmentScorer.Scored s1 = straight.score(c, b, A);
        final AssignmentScorer.Scored s2 = hazard.score(c, b, A);
        assertEquals(100.0, s1.route(), 1e-9);  // warehouse -> builder -> warehouse
        assertEquals(200.0, s2.route(), 1e-9);
        assertTrue(s2.score() < s1.score());
        assertEquals(s1.score() - 1.0, s2.score(), 1e-9); // wTravel 1.0 * 100 extra blocks / 100
    }
}
