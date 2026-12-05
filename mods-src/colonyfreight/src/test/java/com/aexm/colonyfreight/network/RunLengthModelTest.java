package com.aexm.colonyfreight.network;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 4 benchmark (docs/08 exit criterion "district runs shorter than DC runs"), run on the model in
 * {@link RunLengthModel}. Prints the numbers so CI logs show them; docs/02 section 3.1 quotes this layout.
 */
class RunLengthModelTest
{
    private static List<RunLengthModel.Load> ring(final int radius, final int clusters, final int perCluster, final int spread)
    {
        final List<RunLengthModel.Load> out = new ArrayList<>();
        long id = 0;
        for (int c = 0; c < clusters; c++)
        {
            final double a = 2 * Math.PI * c / clusters;
            final int cx = (int) Math.round(radius * Math.cos(a));
            final int cz = (int) Math.round(radius * Math.sin(a));
            for (int i = 0; i < perCluster; i++)
            {
                final int dx = (i % 4) * spread / 3 - spread / 2;
                final int dz = (i / 4) * spread / 3 - spread / 2;
                out.add(new RunLengthModel.Load(new DistrictPlanner.Hut(id++, cx + dx, cz + dz), 4));
            }
        }
        return out;
    }

    private static RunLengthModel.Result run(final List<RunLengthModel.Load> loads)
    {
        final List<DistrictPlanner.Hut> huts = loads.stream().map(RunLengthModel.Load::hut).toList();
        final DistrictPlanner.Plan plan = DistrictPlanner.plan(huts, List.of(), Map.of(), DistrictPlanner.Settings.defaults());
        final Map<String, int[]> depots = new HashMap<>();
        for (final DistrictPlanner.District d : plan.districts())
        {
            depots.put(d.name(), new int[] {(int) Math.round(d.cx()), (int) Math.round(d.cz())});
        }
        return RunLengthModel.run(0, 0, loads, plan, depots, RunLengthModel.Settings.defaults());
    }

    @Test
    void spreadOutColonyDistrictRunsAreShorter()
    {
        // 4 neighbourhoods of 12 huts, 150 blocks from the Warehouse, each about 20 blocks across.
        final RunLengthModel.Result r = run(ring(150, 4, 12, 20));
        System.out.printf("Spread colony: DC %.1f blocks/stack, Depots %.1f blocks/stack, saving %.0f%%%n",
            r.dcPerStack(), r.depotPerStack(), 100 * r.saving());
        assertTrue(r.depotPerStack() < r.dcPerStack());
        assertTrue(r.saving() > 0.3);
    }

    @Test
    void compactColonyGainsLess()
    {
        // Everything within ~40 blocks of the Warehouse: the saving per stack is smaller in share and far smaller
        // in blocks, which docs/02 states as a limit (a Depot is not worth its upkeep there).
        final RunLengthModel.Result compact = run(ring(30, 4, 12, 20));
        final RunLengthModel.Result spread = run(ring(150, 4, 12, 20));
        System.out.printf("Compact colony: DC %.1f blocks/stack, Depots %.1f blocks/stack, saving %.0f%%%n",
            compact.dcPerStack(), compact.depotPerStack(), 100 * compact.saving());
        assertTrue(compact.saving() < spread.saving());
        assertTrue(compact.dcPerStack() - compact.depotPerStack() < 0.2 * (spread.dcPerStack() - spread.depotPerStack()));
    }
}
