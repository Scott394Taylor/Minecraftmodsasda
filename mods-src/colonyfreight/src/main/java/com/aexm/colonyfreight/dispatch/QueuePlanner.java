package com.aexm.colonyfreight.dispatch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Orders one Warehouse's request queue (docs/03 section 3).
 * <p>
 * Phase 1 never takes a request out of MineColonies' queue: it only changes the order of the tokens that are
 * already there, so the colony keeps working with this mod disabled or removed. The planner picks the
 * {@code lookahead} tasks with the highest effective priority (ties: waited longest, then MineColonies' own
 * order), puts them at the head in that order, and leaves every other task behind them in its original order.
 */
public final class QueuePlanner
{
    /**
     * One queued task as the planner sees it.
     *
     * @param id          stable id (request token as a string)
     * @param nativeIndex position in MineColonies' queue before planning
     * @param effective   effective priority from {@link AgingModel}
     * @param firstSeen   game tick the board first saw the task
     */
    public record Item(String id, int nativeIndex, int effective, long firstSeen, PriorityClass priorityClass)
    {
    }

    /**
     * @param order    ids in the new order (same set as the input)
     * @param changed  false when the new order equals the old one, so nothing needs to be written
     * @param boost    ids of Critical tasks whose native priority should be raised (docs/03 section 3.2)
     */
    public record Plan(List<String> order, boolean changed, List<String> boost)
    {
    }

    private static final Comparator<Item> BY_URGENCY = Comparator
        .comparingInt((Item i) -> -i.effective())
        .thenComparingLong(Item::firstSeen)
        .thenComparingInt(Item::nativeIndex);

    private QueuePlanner()
    {
    }

    public static Plan plan(final List<Item> queue, final int lookahead)
    {
        final List<Item> sortedNative = new ArrayList<>(queue);
        sortedNative.sort(Comparator.comparingInt(Item::nativeIndex));

        final List<Item> urgent = new ArrayList<>(queue);
        urgent.sort(BY_URGENCY);
        final int k = Math.max(0, Math.min(lookahead, urgent.size()));
        final List<Item> head = urgent.subList(0, k);
        final Set<String> headIds = new HashSet<>();
        for (final Item i : head)
        {
            headIds.add(i.id());
        }

        final List<String> order = new ArrayList<>(queue.size());
        final List<String> boost = new ArrayList<>();
        for (final Item i : head)
        {
            order.add(i.id());
            if (i.priorityClass() == PriorityClass.CRITICAL)
            {
                boost.add(i.id());
            }
        }
        for (final Item i : sortedNative)
        {
            if (!headIds.contains(i.id()))
            {
                order.add(i.id());
            }
        }

        boolean changed = false;
        for (int idx = 0; idx < sortedNative.size(); idx++)
        {
            if (!sortedNative.get(idx).id().equals(order.get(idx)))
            {
                changed = true;
                break;
            }
        }
        return new Plan(List.copyOf(order), changed, List.copyOf(boost));
    }
}
