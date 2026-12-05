package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PriorityRulesTest
{
    private static TaskFacts delivery(final String building, final String item, final boolean food, final int prio, final boolean raid, final int starving)
    {
        return new TaskFacts(TaskKind.DELIVERY, building, 42L, item, food, prio, raid, starving);
    }

    private static PriorityRules withDatapack()
    {
        final PriorityRules.Builder b = new PriorityRules.Builder();
        b.datapackBuildingDefaults = Map.of("minecolonies:builder", PriorityClass.HIGH);
        return b.build();
    }

    @Test
    void routineDeliveryIsNormalAndPickupIsLow()
    {
        final PriorityRules r = PriorityRules.defaults();
        assertEquals(new Classification(PriorityClass.NORMAL, "routine"), r.classify(delivery("minecolonies:baker", "minecraft:wheat", false, 13, false, 0)));
        assertEquals(new Classification(PriorityClass.LOW, "pickup"),
            r.classify(new TaskFacts(TaskKind.PICKUP, "minecolonies:baker", 42L, null, false, 5, false, 0)));
    }

    @Test
    void builderIsHighFromDatapack()
    {
        assertEquals(new Classification(PriorityClass.HIGH, "default_building"),
            withDatapack().classify(delivery("minecolonies:builder", "minecraft:oak_planks", false, 13, false, 0)));
    }

    @Test
    void raidMakesGuardDeliveriesCritical()
    {
        final PriorityRules r = PriorityRules.defaults();
        assertEquals(PriorityClass.CRITICAL, r.classify(delivery("minecolonies:guardtower", "minecraft:iron_sword", false, 13, true, 0)).priorityClass());
        assertEquals(PriorityClass.NORMAL, r.classify(delivery("minecolonies:guardtower", "minecraft:iron_sword", false, 13, false, 0)).priorityClass());
    }

    @Test
    void foodIsCriticalOnlyWhileSomeoneStarves()
    {
        final PriorityRules r = PriorityRules.defaults();
        assertEquals(new Classification(PriorityClass.CRITICAL, "starving"), r.classify(delivery("minecolonies:cook", "minecraft:bread", true, 13, false, 2)));
        assertEquals(PriorityClass.NORMAL, r.classify(delivery("minecolonies:cook", "minecraft:bread", true, 13, false, 0)).priorityClass());
    }

    @Test
    void hospitalIsCritical()
    {
        assertEquals(new Classification(PriorityClass.CRITICAL, "healer"),
            PriorityRules.defaults().classify(delivery(PriorityRules.HOSPITAL, "minecraft:carrot", false, 13, false, 0)));
    }

    @Test
    void playerActionPickupIsHigh()
    {
        assertEquals(new Classification(PriorityClass.HIGH, "player_action"),
            PriorityRules.defaults().classify(new TaskFacts(TaskKind.PICKUP, "minecolonies:baker", 42L, null, false, 15, false, 0)));
    }

    @Test
    void playerRulesWinInOrderHutItemBuilding()
    {
        final PriorityRules.Builder b = new PriorityRules.Builder();
        b.hutRules.put(42L, PriorityClass.LOW);
        b.itemRules.put("minecraft:bread", PriorityClass.HIGH);
        b.buildingRules.put("minecolonies:cook", PriorityClass.NORMAL);
        final PriorityRules r = b.build();
        // hut rule beats even the starving condition: the player's explicit choice wins
        assertEquals(new Classification(PriorityClass.LOW, "rule_hut"), r.classify(delivery("minecolonies:cook", "minecraft:bread", true, 13, false, 3)));
        final TaskFacts otherHut = new TaskFacts(TaskKind.DELIVERY, "minecolonies:cook", 7L, "minecraft:bread", true, 13, false, 3);
        assertEquals(new Classification(PriorityClass.HIGH, "rule_item"), r.classify(otherHut));
        final TaskFacts otherItem = new TaskFacts(TaskKind.DELIVERY, "minecolonies:cook", 7L, "minecraft:apple", true, 13, false, 3);
        assertEquals(new Classification(PriorityClass.NORMAL, "rule_building"), r.classify(otherItem));
    }

    @Test
    void externalRulesRunBeforeBuiltIns()
    {
        final PriorityRules.Builder b = new PriorityRules.Builder();
        b.external = List.of(f -> "minecraft:torch".equals(f.itemId()) ? new Classification(PriorityClass.HIGH, "ext") : null);
        final PriorityRules r = b.build();
        assertEquals(new Classification(PriorityClass.HIGH, "ext"), r.classify(delivery("minecolonies:baker", "minecraft:torch", false, 13, false, 0)));
        assertEquals(PriorityClass.NORMAL, r.classify(delivery("minecolonies:baker", "minecraft:stick", false, 13, false, 0)).priorityClass());
    }

    @Test
    void parseClassNames()
    {
        assertEquals(PriorityClass.CRITICAL, PriorityClass.parse(" Critical "));
        assertEquals(null, PriorityClass.parse("urgent"));
    }

    @Test
    void depotReplenishmentIsLowUnlessUrgent()
    {
        final TaskFacts calm = new TaskFacts(TaskKind.REPLENISHMENT, "colonyfreight:depot", 9L, "minecraft:oak_planks", false, 10, false, 0, false);
        final TaskFacts urgent = new TaskFacts(TaskKind.REPLENISHMENT, "colonyfreight:depot", 9L, "minecraft:oak_planks", false, 10, false, 0, true);
        assertEquals(new Classification(PriorityClass.LOW, "restock"), PriorityRules.defaults().classify(calm));
        assertEquals(new Classification(PriorityClass.NORMAL, "restock_urgent"), PriorityRules.defaults().classify(urgent));
        // A player rule for the Depot still wins.
        final PriorityRules.Builder b = new PriorityRules.Builder();
        b.hutRules.put(9L, PriorityClass.HIGH);
        assertEquals(PriorityClass.HIGH, b.build().classify(calm).priorityClass());
    }

    @Test
    void freightDockPutAwayIsNormalAndHighWhenTheDockIsFull()
    {
        final TaskFacts calm = new TaskFacts(TaskKind.PUT_AWAY, "colonyfreight:freightdock", 11L, null, false, 100, false, 0, false, false);
        final TaskFacts full = new TaskFacts(TaskKind.PUT_AWAY, "colonyfreight:freightdock", 11L, null, false, 100, false, 0, false, true);
        assertEquals(new Classification(PriorityClass.NORMAL, "put_away"), PriorityRules.defaults().classify(calm));
        assertEquals(new Classification(PriorityClass.HIGH, "dock_full"), PriorityRules.defaults().classify(full));
        // A pickup is not a delivery: a starving colony does not make put-away Critical.
        final TaskFacts starving = new TaskFacts(TaskKind.PUT_AWAY, "colonyfreight:freightdock", 11L, null, false, 100, false, 3, false, false);
        assertEquals(PriorityClass.NORMAL, PriorityRules.defaults().classify(starving).priorityClass());
        final PriorityRules.Builder b = new PriorityRules.Builder();
        b.buildingRules.put("colonyfreight:freightdock", PriorityClass.LOW);
        assertEquals(PriorityClass.LOW, b.build().classify(full).priorityClass());
    }
}
