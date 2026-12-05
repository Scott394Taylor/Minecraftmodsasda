package com.aexm.colonyfreight.api;

import com.minecolonies.api.colony.IColony;

import java.util.List;

/**
 * Colony Freight's public API, version {@link #API_VERSION}. Get it with {@link ColonyFreightApi#get()}.
 * <p>
 * Phase 1 surface: priority rules, read-only task board, dispatch state. Later phases add (without breaking
 * these methods) task types, scoring terms, storage zone categories, external storage providers and network
 * stock queries; see docs/01-architecture.md section 6.
 * <p>
 * Events (all on {@code NeoForge.EVENT_BUS}, server thread): {@link com.aexm.colonyfreight.api.event.FreightTaskEvent}
 * subclasses Created, Assigned, Completed and Failed.
 */
public interface IColonyFreightApi
{
    int API_VERSION = 1;

    /** Register a rule. Call during common setup; the list is frozen when loading completes. */
    void registerPriorityRule(IPriorityRule rule);

    /** Snapshot of the colony's task board, highest effective priority first. Server side only. */
    List<FreightTaskView> tasks(IColony colony);

    /** True when this colony is not toggled to vanilla, has a seated Dispatcher and a Warehouse at the dispatch level. */
    boolean isDispatchActive(IColony colony);
}
