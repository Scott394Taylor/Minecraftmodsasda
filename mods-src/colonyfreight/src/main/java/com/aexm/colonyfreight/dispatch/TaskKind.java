package com.aexm.colonyfreight.dispatch;

/**
 * Task types (spec B2). Phase 1 only observes the two kinds MineColonies' couriers already run;
 * the others are reserved so saves and the API do not change when later phases add them.
 */
public enum TaskKind
{
    DELIVERY,
    PICKUP,
    /** Phase 4: Distribution Center to Depot. */
    REPLENISHMENT,
    /** Phase 3/5: dock to zone. */
    PUT_AWAY,
    /** Phase 4: Depot to Depot. */
    TRANSFER,
    /** Phase 3. */
    CONSOLIDATION,
    /** Phase 3. */
    CYCLE_COUNT,
    /** Phase 5. */
    FREIGHT,
    /** Postbox orders are MineColonies deliveries; kept separate for KPIs once the requester is known. */
    PLAYER_ORDER
}
