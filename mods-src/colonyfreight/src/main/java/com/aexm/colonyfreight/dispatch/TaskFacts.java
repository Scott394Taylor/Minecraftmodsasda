package com.aexm.colonyfreight.dispatch;

import org.jetbrains.annotations.Nullable;

/**
 * Everything the classifier needs to know about one courier task, read from MineColonies on the server
 * thread and copied into plain values so the rules can be unit tested without a game.
 *
 * @param kind               delivery or pickup
 * @param hutBuildingType    registry id of the building the courier serves ("minecolonies:builder"): the
 *                           delivery target, or the building that asked for a pickup. Null if unknown.
 * @param hutPos             packed BlockPos (BlockPos#asLong) of that building, 0 if unknown
 * @param itemId             registry id of the delivered item, null for pickups
 * @param food               true when the delivered stack is edible
 * @param nativePriority     MineColonies' own priority on the request (0..15, 15 = player action)
 * @param raidActive         colony is being raided right now
 * @param starvingCitizens   citizens at or below the starving threshold
 */
public record TaskFacts(
    TaskKind kind,
    @Nullable String hutBuildingType,
    long hutPos,
    @Nullable String itemId,
    boolean food,
    int nativePriority,
    boolean raidActive,
    int starvingCitizens)
{
    /** MineColonies' PLAYER_ACTION_PRIORITY (AbstractDeliverymanRequestable, 1.1.1420). */
    public static final int NATIVE_PLAYER_ACTION_PRIORITY = 15;
}
