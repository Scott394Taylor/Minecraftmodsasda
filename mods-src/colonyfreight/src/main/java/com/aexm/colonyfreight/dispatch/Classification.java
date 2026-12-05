package com.aexm.colonyfreight.dispatch;

/**
 * Result of classifying one task.
 *
 * @param priorityClass the class
 * @param reason        translation key suffix under {@code colonyfreight.reason.}, shown on the board
 *                      ("starving", "raid_guard", "rule_hut", ...)
 */
public record Classification(PriorityClass priorityClass, String reason)
{
}
