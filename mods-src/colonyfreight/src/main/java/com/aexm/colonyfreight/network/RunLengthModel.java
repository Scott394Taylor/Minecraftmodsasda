package com.aexm.colonyfreight.network;

import java.util.List;
import java.util.Map;

/**
 * Phase 4 benchmark model (docs/08): blocks a courier walks per delivered stack, with every delivery from the
 * Distribution Center ("DC") versus district Depots. It is a model, not a game run; the in-game benchmark is
 * Phase 6. Assumptions, all stated in docs/02 section 3.1:
 * <ul>
 *     <li>A busy courier goes straight from one drop to the next pickup (MineColonies' courier AI only walks
 *     home when its queue is empty), so a delivery from pickup P to hut H costs about 2 * dist(P, H).</li>
 *     <li>DC only: every stack costs 2 * dist(DC, hut).</li>
 *     <li>With Depots: a fraction {@code hitRate} of a district's stacks is in forward stock and costs
 *     2 * dist(depot, hut), plus the trip out to the district shared by a batch of {@code batch} deliveries
 *     (2 * dist(DC, depot) / batch), plus replenishment: one courier trip DC to Depot carries
 *     {@code carryStacks} stacks (2 * dist(DC, depot) / carryStacks per stack). Misses cost the DC price.</li>
 *     <li>Huts in a district without a Depot are always served from the DC.</li>
 * </ul>
 */
public final class RunLengthModel
{
    /** A hut and how many stacks a day it receives. */
    public record Load(DistrictPlanner.Hut hut, double stacksPerDay)
    {
    }

    public record Settings(double hitRate, int batch, int carryStacks)
    {
        public static Settings defaults()
        {
            // 70% forward-stock hits, Phase 2 batches of 4, a level 4 courier carries 2^(4-1)+1 = 9 stacks (docs/00).
            return new Settings(0.7, 4, 9);
        }
    }

    /** Blocks walked per stack in each mode, and the totals per day. */
    public record Result(double dcPerStack, double depotPerStack, double dcPerDay, double depotPerDay)
    {
        public double saving()
        {
            return dcPerStack <= 0 ? 0 : 1.0 - depotPerStack / dcPerStack;
        }
    }

    private RunLengthModel()
    {
    }

    /**
     * @param dcX        Distribution Center position
     * @param dcZ        Distribution Center position
     * @param loads      every hut with its daily stacks
     * @param plan       districts (from {@link DistrictPlanner})
     * @param depots     Depot position (x, z) per district name; districts missing here have no Depot
     */
    public static Result run(final int dcX, final int dcZ, final List<Load> loads, final DistrictPlanner.Plan plan,
                             final Map<String, int[]> depots, final Settings s)
    {
        double stacks = 0;
        double dc = 0;
        double depot = 0;
        for (final Load l : loads)
        {
            final double toDc = dist(dcX, dcZ, l.hut().x(), l.hut().z());
            final double dcCost = 2 * toDc;
            stacks += l.stacksPerDay();
            dc += l.stacksPerDay() * dcCost;
            final String d = plan.assignment().get(l.hut().id());
            final int[] p = d == null ? null : depots.get(d);
            if (p == null)
            {
                depot += l.stacksPerDay() * dcCost;
                continue;
            }
            final double outbound = dist(dcX, dcZ, p[0], p[1]);
            final double hit = 2 * dist(p[0], p[1], l.hut().x(), l.hut().z())
                + 2 * outbound / Math.max(1, s.batch())
                + 2 * outbound / Math.max(1, s.carryStacks());
            depot += l.stacksPerDay() * (s.hitRate() * hit + (1 - s.hitRate()) * dcCost);
        }
        if (stacks <= 0)
        {
            return new Result(0, 0, 0, 0);
        }
        return new Result(dc / stacks, depot / stacks, dc, depot);
    }

    private static double dist(final double x1, final double z1, final double x2, final double z2)
    {
        return Math.sqrt((x1 - x2) * (x1 - x2) + (z1 - z2) * (z1 - z2));
    }
}
