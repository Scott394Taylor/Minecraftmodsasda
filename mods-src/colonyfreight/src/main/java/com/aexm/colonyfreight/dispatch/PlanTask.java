package com.aexm.colonyfreight.dispatch;

/**
 * One task waiting in a Warehouse queue, as the Phase 2 planner sees it.
 *
 * @param id          request token as a string
 * @param delivery    true for deliveries (and Postbox orders), false for pickups
 * @param target      the hut the courier walks to: delivery target, or the hut asking for a pickup
 * @param effective   effective priority (class base + aging)
 * @param priorityClass class
 * @param due         false for pickups MineColonies schedules for a later colony day (only taken as backhaul)
 * @param queueIndex  position in MineColonies' queue, tie-breaker
 */
public record PlanTask(String id, boolean delivery, Pos target, int effective, PriorityClass priorityClass, boolean due, int queueIndex)
{
}
