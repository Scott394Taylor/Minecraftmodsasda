package com.aexm.colonyfreight.dispatch;

import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.integration.CrewAffinityProvider;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 5 crew pairing term (docs/03 section 4.2). */
class CrewPairingTest
{
    private static final Pos WH = new Pos(0, 64, 0);
    private static final Pos BUILDER = new Pos(60, 64, 0);

    /** Courier 1 and 2 are spouses (0.8), 1 and 3 are rivals, everyone else neutral. */
    private static final CrewAffinityProvider CREW = (a, b) -> {
        final int lo = Math.min(a, b);
        final int hi = Math.max(a, b);
        if (lo == 1 && hi == 2)
        {
            return 0.8;
        }
        if (lo == 1 && hi == 3)
        {
            return Double.NEGATIVE_INFINITY;
        }
        return 0.0;
    };

    private static Batch toBuilder(final String id)
    {
        return new Batch(Batch.Kind.DELIVERY, List.of(new PlanTask(id, true, BUILDER, 1300, PriorityClass.NORMAL, true, 0)), List.of());
    }

    private static CourierState courier(final int id, final Set<Pos> serving)
    {
        return new CourierState(id, Specialization.GENERALIST, WH, serving.isEmpty() ? 0 : 1, 2, 20, 10, 10, 10, serving);
    }

    @Test
    void pairingIsMeanAffinityWithOthersAtTheDestination()
    {
        final Map<Pos, Set<Integer>> serving = Map.of(BUILDER, Set.of(1, 4));
        // Courier 2: spouse of 1 (0.8) and neutral to 4 (0.0) -> 0.4.
        assertEquals(0.4, AssignmentScorer.pairing(2, toBuilder("a"), serving, CREW), 1e-9);
        // Courier 1 itself is ignored: only 4 is "other" -> 0.
        assertEquals(0.0, AssignmentScorer.pairing(1, toBuilder("a"), serving, CREW), 1e-9);
        // Nobody at the destination -> 0.
        assertEquals(0.0, AssignmentScorer.pairing(2, toBuilder("a"), Map.of(), CREW), 1e-9);
    }

    @Test
    void rivalAtTheDestinationMeansNeverPaired()
    {
        final Map<Pos, Set<Integer>> serving = Map.of(BUILDER, Set.of(1));
        assertEquals(Double.NEGATIVE_INFINITY, AssignmentScorer.pairing(3, toBuilder("a"), serving, CREW));
        final AssignmentScorer scorer = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2, RouteMetric.STRAIGHT, CREW);
        assertEquals(Double.NEGATIVE_INFINITY, scorer.score(courier(3, Set.of()), toBuilder("a"), WH, serving).score());
    }

    @Test
    void pickupLoopsAreNotHauls()
    {
        final Batch loop = new Batch(Batch.Kind.PICKUP_LOOP, List.of(new PlanTask("p", false, BUILDER, 500, PriorityClass.LOW, true, 0)), List.of());
        assertEquals(0.0, AssignmentScorer.pairing(3, loop, Map.of(BUILDER, Set.of(1)), CREW), 1e-9);
    }

    @Test
    void solverPrefersTheSpouseAndNeverSendsTheRival()
    {
        // Courier 1 already has a delivery to the builder queued. Couriers 2 (spouse) and 3 (rival) are otherwise
        // identical; the new builder delivery must go to 2, and 3 must not get it even when 2 is not available.
        final AssignmentScorer scorer = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2, RouteMetric.STRAIGHT, CREW);
        final CourierState one = courier(1, Set.of(BUILDER));
        final CourierState spouse = courier(2, Set.of());
        final CourierState rival = courier(3, Set.of());

        final Solver.Result withSpouse = Solver.solve(List.of(one, rival, spouse), List.of(toBuilder("x")), WH, scorer, 10, 2);
        assertEquals(1, withSpouse.assignments().size());
        assertEquals(2, withSpouse.assignments().get(0).courier().id());

        final Solver.Result onlyRival = Solver.solve(List.of(rival), List.of(toBuilder("x")), WH, new AssignmentScorer(AssignmentScorer.Weights.DEFAULT,
            2, RouteMetric.STRAIGHT, CREW), 10, 2);
        // Without courier 1 in the plan nobody serves the builder, so the rival may go.
        assertEquals(1, onlyRival.assignments().size());

        // Courier 1's queue is full, so it cannot take the delivery itself; the rival still must not.
        final CourierState busyOne = new CourierState(1, Specialization.GENERALIST, WH, 10, 2, 20, 10, 10, 10, Set.of(BUILDER));
        final Solver.Result rivalBlocked = Solver.solve(List.of(busyOne, rival), List.of(toBuilder("x")), WH, scorer, 10, 2);
        assertTrue(rivalBlocked.assignments().isEmpty());
    }

    @Test
    void neutralCrewChangesNothing()
    {
        final AssignmentScorer plain = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2);
        final AssignmentScorer neutral = new AssignmentScorer(AssignmentScorer.Weights.DEFAULT, 2, RouteMetric.STRAIGHT, CrewAffinityProvider.NEUTRAL);
        final CourierState c = courier(2, Set.of());
        assertEquals(plain.score(c, toBuilder("a"), WH).score(),
            neutral.score(c, toBuilder("a"), WH, Map.of(BUILDER, Set.of(1, 4))).score(), 1e-12);
    }
}
