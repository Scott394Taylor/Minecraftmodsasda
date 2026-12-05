package com.aexm.colonyfreight.network;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DockPlannerTest
{
    @Test
    void higherLevelFirstThenMoreFreeSlotsThenPosition()
    {
        final DockPlanner.Dock small = new DockPlanner.Dock(5L, 1, 0, 108);
        final DockPlanner.Dock bigBusy = new DockPlanner.Dock(9L, 3, 300, 351);
        final DockPlanner.Dock bigFree = new DockPlanner.Dock(7L, 3, 10, 351);
        final DockPlanner.Dock twin = new DockPlanner.Dock(2L, 3, 10, 351);
        final DockPlanner.Dock unbuilt = new DockPlanner.Dock(1L, 0, 0, 27);
        final List<DockPlanner.Dock> order = DockPlanner.receivingOrder(List.of(small, bigBusy, bigFree, unbuilt, twin));
        assertEquals(List.of(twin, bigFree, bigBusy, small), order);
    }

    @Test
    void fullAtTheUrgentShare()
    {
        assertFalse(DockPlanner.full(80, 108, 0.75)); // 75% of 108 = 81 slots
        assertTrue(DockPlanner.full(81, 108, 0.75));
        assertFalse(DockPlanner.full(0, 0, 0.75));
    }
}
