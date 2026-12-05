package com.aexm.colonyfreight.dispatch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds trip-sized batches from a Warehouse queue (spec B4, docs/03 section 5).
 * <ol>
 *     <li>Sort by effective priority (ties: MineColonies' order).</li>
 *     <li>Large-order waves: per destination at most {@code waveStacks} deliveries may be in couriers' queues at
 *         once; the rest wait in the Warehouse queue (Critical work is never held).</li>
 *     <li>Deliveries to the same destination are grouped, {@code batchCap} per batch.</li>
 *     <li>Backhaul: each delivery batch takes up to {@code backhaulMax} pickups within {@code backhaulRadius}
 *         blocks of its destination, nearest first. Pickups not due yet may ride along this way.</li>
 *     <li>Remaining due pickups form loops: start at the most urgent, then repeatedly the nearest unused pickup
 *         within {@code loopRadius} of the last stop, up to {@code loopMax} stops.</li>
 * </ol>
 */
public final class Batcher
{
    public record Settings(int batchCap, int waveStacks, int backhaulMax, double backhaulRadius, int loopMax, double loopRadius)
    {
        public static final Settings DEFAULT = new Settings(3, 8, 2, 16, 3, 24);
    }

    /**
     * @param batches batches, most urgent first
     * @param held    deliveries kept back by the wave limit
     */
    public record Result(List<Batch> batches, List<PlanTask> held)
    {
    }

    private static final Comparator<PlanTask> URGENCY = Comparator
        .comparingInt((PlanTask t) -> -t.effective())
        .thenComparingInt(PlanTask::queueIndex);

    private Batcher()
    {
    }

    /**
     * @param inFlight deliveries per destination already in couriers' own queues
     */
    public static Result build(final List<PlanTask> tasks, final Map<Pos, Integer> inFlight, final Settings s)
    {
        final List<PlanTask> sorted = new ArrayList<>(tasks);
        sorted.sort(URGENCY);

        final Map<Pos, Integer> allowance = new LinkedHashMap<>();
        final Map<Pos, List<PlanTask>> byTarget = new LinkedHashMap<>();
        final List<PlanTask> held = new ArrayList<>();
        final List<PlanTask> pickups = new ArrayList<>();
        for (final PlanTask t : sorted)
        {
            if (!t.delivery())
            {
                pickups.add(t);
                continue;
            }
            final int left = allowance.computeIfAbsent(t.target(), p -> s.waveStacks() - inFlight.getOrDefault(p, 0));
            if (left <= 0 && t.priorityClass() != PriorityClass.CRITICAL)
            {
                held.add(t);
                continue;
            }
            allowance.put(t.target(), left - 1);
            byTarget.computeIfAbsent(t.target(), p -> new ArrayList<>()).add(t);
        }

        final List<Batch> batches = new ArrayList<>();
        final Set<String> usedPickups = new HashSet<>();
        final int cap = Math.max(1, s.batchCap());
        for (final Map.Entry<Pos, List<PlanTask>> e : byTarget.entrySet())
        {
            final List<PlanTask> group = e.getValue();
            for (int i = 0; i < group.size(); i += cap)
            {
                final List<PlanTask> main = List.copyOf(group.subList(i, Math.min(group.size(), i + cap)));
                final List<PlanTask> backhaul = nearest(e.getKey(), pickups, usedPickups, s.backhaulRadius(), s.backhaulMax(), true);
                batches.add(new Batch(Batch.Kind.DELIVERY, main, backhaul));
            }
        }

        for (final PlanTask seed : pickups)
        {
            if (!seed.due() || usedPickups.contains(seed.id()))
            {
                continue;
            }
            usedPickups.add(seed.id());
            final List<PlanTask> loop = new ArrayList<>();
            loop.add(seed);
            Pos at = seed.target();
            while (loop.size() < Math.max(1, s.loopMax()))
            {
                final List<PlanTask> next = nearest(at, pickups, usedPickups, s.loopRadius(), 1, false);
                if (next.isEmpty())
                {
                    break;
                }
                loop.add(next.get(0));
                at = next.get(0).target();
            }
            batches.add(new Batch(Batch.Kind.PICKUP_LOOP, List.copyOf(loop), List.of()));
        }

        batches.sort(Comparator.comparingInt((Batch b) -> -b.topEffective()));
        return new Result(List.copyOf(batches), List.copyOf(held));
    }

    /** Up to {@code max} unused pickups within {@code radius} of {@code from}, nearest first; marks them used. */
    private static List<PlanTask> nearest(final Pos from, final List<PlanTask> pickups, final Set<String> used, final double radius,
                                          final int max, final boolean allowNotDue)
    {
        if (max <= 0)
        {
            return List.of();
        }
        final List<PlanTask> near = new ArrayList<>();
        for (final PlanTask p : pickups)
        {
            if (!used.contains(p.id()) && (allowNotDue || p.due()) && p.target().dist(from) <= radius)
            {
                near.add(p);
            }
        }
        near.sort(Comparator.comparingDouble((PlanTask p) -> p.target().dist(from)).thenComparingInt(p -> -p.effective()));
        final List<PlanTask> out = List.copyOf(near.subList(0, Math.min(max, near.size())));
        for (final PlanTask p : out)
        {
            used.add(p.id());
        }
        return out;
    }
}
