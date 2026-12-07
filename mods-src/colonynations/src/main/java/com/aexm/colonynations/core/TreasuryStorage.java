package com.aexm.colonynations.core;

import com.minecolonies.api.colony.IColony;
import net.minecraft.server.level.ServerLevel;

/**
 * Where a player faction's emeralds physically are (Emerald Economy, docs/economy/design.md 2.5, D-E1). The default is
 * the capital colony's MineColonies Warehouse ({@link WarehouseTreasury}); spec 08's Treasury hut can replace it with
 * {@link EconomyService#setTreasuryStorage}. Server thread only.
 */
public interface TreasuryStorage
{
    /** A short id for logs and the Treasury page ("warehouse", "treasury_hut"). */
    String id();

    /**
     * Emeralds held in the colony's storage, or -1 when any part of it lies in a chunk that is not loaded. Must never
     * load a chunk (Rule 5): it runs on a timer, not on a player action.
     */
    int count(ServerLevel level, IColony colony);

    /** Takes up to {@code amount} emeralds (a player action, so it may load chunks). Returns how many were taken. */
    int take(ServerLevel level, IColony colony, int amount);
}
