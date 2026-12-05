package com.aexm.colonyrelations.api;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;

/**
 * Public API of Colony Relations, versioned separately from the mod ({@link ColonyRelationsAPI#API_VERSION}).
 * Effect, condition and state registration (spec section 13) arrives with the event system in Phase 2.
 */
public interface IColonyRelationsAPI
{
    IRelationshipManager forColony(IColony colony);

    /** RomanceGate as seen by other mods: both adults, not related, romance enabled. */
    boolean canRomance(ICitizenData a, ICitizenData b);
}
