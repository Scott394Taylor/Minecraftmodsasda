package com.aexm.colonyfreight.api;

import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.TaskKind;

/**
 * Read-only view of one task on the board.
 *
 * @param id             MineColonies request token as a string
 * @param kind           task type
 * @param priorityClass  class from the priority rules
 * @param reason         why it has that class (translation key suffix under colonyfreight.reason.)
 * @param effective      effective priority including aging
 * @param courierId      citizen id of the courier holding it, -1 while queued
 * @param hutPos         packed BlockPos of the building it serves
 * @param item           item description (registry id), empty for pickups
 * @param count          item count, 0 for pickups
 * @param firstSeen      game tick the board first saw it
 */
public record FreightTaskView(String id, TaskKind kind, PriorityClass priorityClass, String reason, int effective,
                              int courierId, long hutPos, String item, int count, long firstSeen)
{
}
