package com.aexm.colonyfreight.dispatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Greedy assignment plus bounded local improvement (spec B4: no exact vehicle-routing solver).
 * <ol>
 *     <li>Batches in urgency order; each goes to the free courier with the best {@link AssignmentScorer} score.
 *         A courier gets at most one batch per pass; at most {@code maxAssignments} batches per pass
 *         (the Dispatcher's "couriers managed").</li>
 *     <li>Local improvement: up to {@code swapPasses} passes over pairs of assignments, swapping couriers when
 *         the sum of both scores rises.</li>
 *     <li>Critical preemption: a Critical delivery or pickup that got no courier goes to the best-scoring
 *         courier anyway, right after the task it is doing now (it never interrupts the current task).</li>
 * </ol>
 */
public final class Solver
{
    public record Assignment(CourierState courier, Batch batch, AssignmentScorer.Scored scored)
    {
    }

    public record Preemption(CourierState courier, PlanTask task, double route)
    {
    }

    public record Result(List<Assignment> assignments, List<Preemption> preemptions)
    {
    }

    private Solver()
    {
    }

    public static Result solve(final List<CourierState> couriers, final List<Batch> batches, final Pos warehouse,
                               final AssignmentScorer scorer, final int maxAssignments, final int swapPasses)
    {
        final List<Assignment> out = new ArrayList<>();
        final Set<Integer> busy = new HashSet<>();
        final List<Batch> unassigned = new ArrayList<>();
        // Phase 5 crew pairing: who already works each delivery destination (queues first, then this plan).
        final Map<Pos, Set<Integer>> serving = new HashMap<>();
        for (final CourierState c : couriers)
        {
            for (final Pos p : c.serving())
            {
                serving.computeIfAbsent(p, k -> new HashSet<>()).add(c.id());
            }
        }
        for (final Batch b : batches)
        {
            if (out.size() >= maxAssignments)
            {
                unassigned.add(b);
                continue;
            }
            CourierState best = null;
            AssignmentScorer.Scored bestScore = null;
            for (final CourierState c : couriers)
            {
                if (busy.contains(c.id()))
                {
                    continue;
                }
                final AssignmentScorer.Scored s = scorer.score(c, b, warehouse, serving);
                if (s.score() == Double.NEGATIVE_INFINITY)
                {
                    continue;
                }
                if (bestScore == null || s.score() > bestScore.score())
                {
                    best = c;
                    bestScore = s;
                }
            }
            if (best == null)
            {
                unassigned.add(b);
                continue;
            }
            busy.add(best.id());
            out.add(new Assignment(best, b, bestScore));
            if (b.kind() == Batch.Kind.DELIVERY)
            {
                for (final PlanTask t : bestScore.taken())
                {
                    if (t.delivery())
                    {
                        serving.computeIfAbsent(t.target(), k -> new HashSet<>()).add(best.id());
                    }
                }
            }
        }

        improve(out, warehouse, scorer, swapPasses, serving);

        final List<Preemption> preemptions = new ArrayList<>();
        final Set<Integer> preempted = new HashSet<>();
        for (final Batch b : unassigned)
        {
            for (final PlanTask t : b.main())
            {
                if (t.priorityClass() != PriorityClass.CRITICAL)
                {
                    continue;
                }
                final Batch single = new Batch(b.kind(), List.of(t), List.of());
                CourierState best = null;
                double bestScore = Double.NEGATIVE_INFINITY;
                double bestRoute = 0;
                for (final CourierState c : couriers)
                {
                    if (preempted.contains(c.id()))
                    {
                        continue;
                    }
                    // Ignore the queue-depth limit: one Critical task always fits.
                    final AssignmentScorer.Scored s = scorer.score(c, single, warehouse, 1, serving);
                    if (s.score() > bestScore)
                    {
                        best = c;
                        bestScore = s.score();
                        bestRoute = s.route();
                    }
                }
                if (best != null)
                {
                    preempted.add(best.id());
                    preemptions.add(new Preemption(best, t, bestRoute));
                }
            }
        }
        return new Result(List.copyOf(out), List.copyOf(preemptions));
    }

    /**
     * Pairwise swaps. {@code serving} still lists the couriers of the greedy plan, so a swap that would put a
     * courier next to a rival scores negative infinity and is skipped (conservative).
     */
    private static void improve(final List<Assignment> out, final Pos warehouse, final AssignmentScorer scorer, final int passes,
                                final Map<Pos, Set<Integer>> serving)
    {
        for (int pass = 0; pass < passes; pass++)
        {
            boolean changed = false;
            for (int i = 0; i < out.size(); i++)
            {
                for (int j = i + 1; j < out.size(); j++)
                {
                    final Assignment a = out.get(i);
                    final Assignment b = out.get(j);
                    final AssignmentScorer.Scored ab = scorer.score(a.courier(), b.batch(), warehouse, serving);
                    final AssignmentScorer.Scored ba = scorer.score(b.courier(), a.batch(), warehouse, serving);
                    if (ab.score() == Double.NEGATIVE_INFINITY || ba.score() == Double.NEGATIVE_INFINITY)
                    {
                        continue;
                    }
                    if (ab.score() + ba.score() > a.scored().score() + b.scored().score() + 1e-9)
                    {
                        out.set(i, new Assignment(a.courier(), b.batch(), ab));
                        out.set(j, new Assignment(b.courier(), a.batch(), ba));
                        changed = true;
                    }
                }
            }
            if (!changed)
            {
                return;
            }
        }
    }
}
