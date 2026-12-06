package com.aexm.colonyrelations.api;

import java.util.List;

/**
 * Relationships of one colony. Obtain with {@code ColonyRelationsAPI.get().forColony(colony)}.
 * Server thread only. Every change goes through the stat-change event and then RomanceGate, which always runs
 * last and cannot be overridden: romance never changes for a pair that includes a child.
 */
public interface IRelationshipManager
{
    /** Never null; a pair that has not met yet gives an empty placeholder ({@link IRelationship#exists()} false). */
    IRelationship get(PartyRef from, PartyRef to);

    /**
     * Changes one stat on the directed record from → to.
     *
     * @return the change actually applied after trait multipliers, diminishing returns, listeners and RomanceGate.
     */
    float modify(PartyRef from, PartyRef to, Stat stat, float amount, Reason reason);

    RomanticState state(PartyRef from, PartyRef to);

    Tier tier(PartyRef from, PartyRef to);

    /** The citizen's two traits (rolled on first use). */
    List<Trait> traits(int citizenId);

    /** All records whose owner is {@code from}, caught up on drift. */
    List<IRelationship> recordsOf(PartyRef from);
}
