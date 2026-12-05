package com.aexm.colonyfreight.api;

import com.minecolonies.api.colony.IColony;
import net.minecraft.world.item.ItemStack;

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

    /** Phase 5: true when the colony has at least one built Freight Dock. Server side only. */
    boolean hasFreightDock(IColony colony);

    /**
     * Phase 5: hands inbound freight (a caravan's cargo, a train's load) to the colony's Freight Docks, where it is
     * staged and then put away into the Warehouse by couriers. The caller's stacks are not changed.
     *
     * @param source short label shown in the Dock tab and the ledger, for example your mod id
     * @return what did not fit: everything when the colony has no built Dock or receiving is off, so keep your own
     *     fallback for it. Server thread only.
     */
    List<ItemStack> receiveFreight(IColony colony, List<ItemStack> cargo, String source);
}
