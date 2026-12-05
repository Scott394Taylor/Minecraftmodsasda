package com.aexm.colonyfreight.network;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistrictPlannerTest
{
    private static List<DistrictPlanner.Hut> cluster(final int startId, final int cx, final int cz, final int n)
    {
        final List<DistrictPlanner.Hut> out = new ArrayList<>();
        for (int i = 0; i < n; i++)
        {
            out.add(new DistrictPlanner.Hut(startId + i, cx + (i % 4) * 5 - 7, cz + (i / 4) * 5 - 7));
        }
        return out;
    }

    @Test
    void kIsCeilOfHutsOverTwelve()
    {
        assertEquals(0, DistrictPlanner.autoCount(0, 12));
        assertEquals(1, DistrictPlanner.autoCount(12, 12));
        assertEquals(2, DistrictPlanner.autoCount(13, 12));
        assertEquals(3, DistrictPlanner.autoCount(36, 12));
    }

    @Test
    void threeSeparateClustersBecomeThreeDistricts()
    {
        final List<DistrictPlanner.Hut> huts = new ArrayList<>();
        huts.addAll(cluster(0, 0, 0, 12));
        huts.addAll(cluster(100, 300, 0, 12));
        huts.addAll(cluster(200, 0, 300, 12));
        final DistrictPlanner.Plan plan = DistrictPlanner.plan(huts, List.of(), Map.of(), DistrictPlanner.Settings.defaults());
        assertEquals(3, plan.districts().size());
        // Every cluster ends up whole in one district.
        for (final int start : new int[] {0, 100, 200})
        {
            final Set<String> names = new HashSet<>();
            for (int i = 0; i < 12; i++)
            {
                names.add(plan.assignment().get((long) start + i));
            }
            assertEquals(1, names.size(), "cluster " + start + " split over " + names);
        }
        assertEquals(36, plan.assignment().size());
    }

    @Test
    void playerBoxWinsOverClustering()
    {
        final List<DistrictPlanner.Hut> huts = new ArrayList<>(cluster(0, 0, 0, 12));
        huts.add(new DistrictPlanner.Hut(500, 2, 2));
        final DistrictPlanner.Manual market = new DistrictPlanner.Manual("Market", List.of(Box.of(0, 0, 4, 4)));
        final DistrictPlanner.Plan plan = DistrictPlanner.plan(huts, List.of(market), Map.of(), DistrictPlanner.Settings.defaults());
        assertEquals("Market", plan.assignment().get(500L));
        assertEquals("Market", plan.districtOf(3, 3));
        // Points outside the box go to the automatic district, not the nearby player district.
        assertTrue(plan.districtOf(-6, -6).startsWith(DistrictPlanner.AUTO_PREFIX));
    }

    @Test
    void namesStayWhenCentroidsMoveALittle()
    {
        final List<DistrictPlanner.Hut> huts = new ArrayList<>();
        huts.addAll(cluster(0, 0, 0, 12));
        huts.addAll(cluster(100, 300, 0, 12));
        final DistrictPlanner.Plan first = DistrictPlanner.plan(huts, List.of(), Map.of(), DistrictPlanner.Settings.defaults());
        final Map<String, double[]> previous = new HashMap<>();
        for (final DistrictPlanner.District d : first.districts())
        {
            previous.put(d.name(), new double[] {d.cx(), d.cz()});
        }
        final String eastName = first.assignment().get(100L);
        // One new hut in the east cluster; k stays 2 only if we keep 24 huts, so add it and drop one.
        huts.remove(huts.size() - 1);
        huts.add(new DistrictPlanner.Hut(999, 310, 10));
        final DistrictPlanner.Plan second = DistrictPlanner.plan(huts, List.of(), previous, DistrictPlanner.Settings.defaults());
        assertEquals(eastName, second.assignment().get(100L));
        assertEquals(eastName, second.assignment().get(999L));
    }

    @Test
    void newDistrictGetsAFreshName()
    {
        final List<String> names = DistrictPlanner.nameCentroids(List.of(new double[] {0, 0}, new double[] {500, 500}),
            Map.of("D1", new double[] {1, 1}), 64);
        assertEquals("D1", names.get(0));
        assertEquals("D2", names.get(1));
    }

    @Test
    void emptyColonyHasNoDistricts()
    {
        final DistrictPlanner.Plan plan = DistrictPlanner.plan(List.of(), List.of(), Map.of(), DistrictPlanner.Settings.defaults());
        assertTrue(plan.districts().isEmpty());
        assertNull(plan.districtOf(0, 0));
    }

    @Test
    void automaticLookingNamesAreDetected()
    {
        assertTrue(DistrictPlanner.looksAutomatic("D12"));
        assertFalse(DistrictPlanner.looksAutomatic("Docks"));
        assertFalse(DistrictPlanner.looksAutomatic("D"));
    }
}
