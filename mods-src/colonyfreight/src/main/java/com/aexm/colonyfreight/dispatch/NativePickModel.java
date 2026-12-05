package com.aexm.colonyfreight.dispatch;

import java.util.List;

/**
 * A copy of how a MineColonies 1.1.1420 courier scores the Warehouse queue when it is idle
 * (JobDeliveryman#getRequestPriority, used by JobDeliveryman#getCurrentTask):
 * <pre>
 *   score = nativePriority + (queueSize - index) - (int) sqrt(manhattan(source, target))
 * </pre>
 * (MineColonies also subtracts 1000 for unloaded targets and 100 for pickups scheduled for a later day;
 * those cases are not modelled.) The courier takes the highest score; ties go to the earlier index.
 * <p>
 * Used only by tests and the docs to check what Phase 1's reordering can and cannot achieve. It is not
 * used at runtime: the real courier code decides.
 */
public final class NativePickModel
{
    public record Entry(String id, int nativePriority, int manhattanDistance)
    {
    }

    private NativePickModel()
    {
    }

    public static int score(final Entry e, final int index, final int size)
    {
        return e.nativePriority() + (size - index) - (int) Math.sqrt(e.manhattanDistance());
    }

    /** Index of the task an idle courier would take, or -1 for an empty queue. */
    public static int pick(final List<Entry> queue)
    {
        int best = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int i = 0; i < queue.size(); i++)
        {
            final int s = score(queue.get(i), i, queue.size());
            if (s > bestScore)
            {
                bestScore = s;
                best = i;
            }
        }
        return best;
    }
}
