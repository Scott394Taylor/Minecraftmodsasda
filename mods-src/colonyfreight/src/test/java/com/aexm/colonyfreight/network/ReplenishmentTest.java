package com.aexm.colonyfreight.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * docs/02 section 3 worked example, and the docs/08 Depot exit check as far as it is pure logic: below the
 * reorder point exactly one order of the right size, and none while it is open.
 */
class ReplenishmentTest
{
    private static final DemandStats.Demand PLANKS = new DemandStats.Demand(256, 64);

    @Test
    void docsWorkedExample()
    {
        assertEquals(96.0, Replenishment.reorderPoint(256, 64, 0.25, 1.0), 1e-9);
        final Replenishment.Decision d = Replenishment.decide(128, 640, 100, 0, false, PLANKS, 0.25, 64, 10_000,
            Replenishment.Settings.defaults());
        assertEquals(Replenishment.Action.ORDER, d.action());
        assertEquals(128.0, d.trigger(), 1e-9);
        assertEquals(576, d.qty());
        assertFalse(d.urgent());
    }

    @Test
    void roundingDownIsAConfigOption()
    {
        final Replenishment.Decision d = Replenishment.decide(128, 640, 100, 0, false, PLANKS, 0.25, 64, 10_000,
            new Replenishment.Settings(1.0, false));
        assertEquals(512, d.qty());
    }

    @Test
    void exactlyOneOrderWhileItIsOpen()
    {
        final Replenishment.Decision first = Replenishment.decide(128, 640, 100, 0, false, PLANKS, 0.25, 64, 10_000,
            Replenishment.Settings.defaults());
        assertEquals(Replenishment.Action.ORDER, first.action());
        final Replenishment.Decision again = Replenishment.decide(128, 640, 100, first.qty(), true, PLANKS, 0.25, 64, 10_000,
            Replenishment.Settings.defaults());
        assertEquals(Replenishment.Action.IN_TRANSIT, again.action());
        assertEquals(0, again.qty());
    }

    @Test
    void aboveTriggerNothingHappens()
    {
        final Replenishment.Decision d = Replenishment.decide(128, 640, 129, 0, false, PLANKS, 0.25, 64, 10_000,
            Replenishment.Settings.defaults());
        assertEquals(Replenishment.Action.STOCKED, d.action());
    }

    @Test
    void reorderPointCanBeAboveMin()
    {
        // Lead time one day: RP = 256 + 64 = 320 > m.
        final Replenishment.Decision d = Replenishment.decide(128, 640, 300, 0, false, PLANKS, 1.0, 64, 10_000,
            Replenishment.Settings.defaults());
        assertEquals(Replenishment.Action.ORDER, d.action());
        assertEquals(320.0, d.trigger(), 1e-9);
        assertEquals(384, d.qty());
    }

    @Test
    void orderIsCappedByDistributionCenterStock()
    {
        final Replenishment.Decision d = Replenishment.decide(128, 640, 10, 0, false, PLANKS, 0.25, 64, 200,
            Replenishment.Settings.defaults());
        assertEquals(200, d.qty());
        assertTrue(d.urgent(), "10 on hand is below half of the 128 minimum");
        final Replenishment.Decision none = Replenishment.decide(128, 640, 10, 0, false, PLANKS, 0.25, 64, 0,
            Replenishment.Settings.defaults());
        assertEquals(Replenishment.Action.WAIT_STOCK, none.action());
    }

    @Test
    void lessThanAStackStillOrdersWhenRoundingDown()
    {
        final Replenishment.Decision d = Replenishment.decide(10, 40, 5, 0, false, DemandStats.Demand.NONE, 0.25, 64, 100,
            new Replenishment.Settings(1.0, false));
        assertEquals(35, d.qty());
    }
}
