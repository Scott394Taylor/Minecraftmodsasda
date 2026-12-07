package com.aexm.colonynations.core;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.PlayerNations;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Materializer;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.eventbus.EventBus;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.aexm.colonynations.faction.Factions;
import com.minecolonies.api.eventbus.events.colony.ColonyDeletedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyNameChangedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingRemovedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.permissions.PlayerEnteringModEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What Colony Nations takes from MineColonies' own event bus (public API): new player colonies become player
 * nations, deleted colonies are forgotten (AI ones become ruins), renames follow, and outpost colonies are held to their
 * caps ({@link OutpostColonies}). Handlers never throw into MineColonies.
 */
public final class MineColoniesHooks
{
    private MineColoniesHooks()
    {
    }

    /** Called once from common setup. */
    public static void register()
    {
        final EventBus bus = IMinecoloniesAPI.getInstance().getEventBus();
        bus.subscribe(ColonyCreatedModEvent.class, e -> guarded("colony created", () -> onCreated(e.getColony())));
        bus.subscribe(ColonyDeletedModEvent.class, e -> guarded("colony deleted", () -> {
            if (!e.getColony().getWorld().isClientSide())
            {
                NationsService.current().ifPresent(svc -> {
                    final boolean factions = NationsConfig.factions();
                    final List<Factions.Change> changes = PlayerNations.colonyDeleted(svc.state(),
                        e.getColony().getDimension().location().toString(), e.getColony().getID(), factions);
                    if (factions)
                    {
                        changes.addAll(Factions.checkCapitals(svc.state(), svc.state().day));
                        svc.factions().post(changes);
                    }
                    svc.markDirty();
                });
            }
        }));
        // Outposts Phase 1b (docs/outposts/design.md 5.2, 5.3, 6): caps of real outpost colonies.
        bus.subscribe(BuildingAddedModEvent.class, e -> guarded("building added", () -> OutpostColonies.onBuildingAdded(e.getColony(), e.getBuilding())));
        // Capitals Phase 4 (docs/capitals/design.md 6.3): the take-down net for capital huts outside the capital.
        bus.subscribe(BuildingAddedModEvent.class, e -> guarded("capital hut added", () -> CapitalHutKeeper.onBuildingAdded(e.getColony(), e.getBuilding())));
        // Capitals Phase 5 part 2 (docs/capitals/design.md 7.1, 7.5): core huts bind a slot, or are taken down; removal frees it.
        bus.subscribe(BuildingAddedModEvent.class, e -> guarded("core hut added", () -> CoreHutKeeper.onBuildingAdded(e.getColony(), e.getBuilding())));
        bus.subscribe(BuildingRemovedModEvent.class, e -> guarded("core hut removed", () -> CoreHutKeeper.onBuildingRemoved(e.getColony(), e.getBuilding())));
        bus.subscribe(BuildingRemovedModEvent.class, e -> guarded("building removed", () -> OutpostColonies.onBuildingRemoved(e.getColony())));
        bus.subscribe(CitizenAddedModEvent.class, e -> guarded("citizen added", () -> OutpostColonies.onCitizenAdded(e.getColony(), e.getCitizen())));
        bus.subscribe(PlayerEnteringModEvent.class, e -> guarded("player entering", () -> OutpostColonies.onPlayerEntering(e.getColony(), e.getPlayer())));
        bus.subscribe(ColonyNameChangedModEvent.class, e -> guarded("colony renamed", () -> {
            if (!e.getColony().getWorld().isClientSide())
            {
                NationsService.current().ifPresent(svc -> {
                    final Settlement s = PlayerNations.find(svc.state(), e.getColony().getDimension().location().toString(), e.getColony().getID());
                    if (s != null)
                    {
                        s.name = e.getColony().getName();
                        svc.markDirty();
                    }
                });
            }
        }));
    }

    private static void onCreated(final IColony colony)
    {
        if (colony.getWorld().isClientSide() || Materializer.isCreating() || OutpostService.isCreating())
        {
            return;
        }
        NationsService.current().ifPresent(svc -> registerPlayerColony(svc, colony));
    }

    /** Records every existing player colony once per server start (colonies made before the mod was installed). */
    static void registerExisting(final NationsService svc)
    {
        for (final IColony colony : IColonyManager.getInstance().getAllColonies())
        {
            registerPlayerColony(svc, colony);
        }
    }

    public static void registerPlayerColony(final NationsService svc, final IColony colony)
    {
        final WorldState state = svc.state();
        final UUID owner = colony.getPermissions().getOwner();
        if (owner != null && nationOwnerUuids(state).contains(owner))
        {
            return; // one of ours
        }
        final String dim = colony.getDimension().location().toString();
        if (PlayerNations.find(state, dim, colony.getID()) != null)
        {
            return;
        }
        final List<Factions.Change> changes = new ArrayList<>();
        PlayerNations.register(state, dim, colony.getID(), colony.getName(), colony.getCenter().getX(), colony.getCenter().getY(),
            colony.getCenter().getZ(), owner == null ? null : owner.toString(), NationsConfig.factions() && NationsConfig.PLAYER_ONE_FACTION.get(),
            changes);
        svc.factions().post(changes);
        svc.markDirty();
    }

    private static Set<UUID> nationOwnerUuids(final WorldState state)
    {
        final Set<UUID> out = new HashSet<>();
        for (final Nation n : state.nations.values())
        {
            if (n.isAi())
            {
                out.add(FakeOwners.uuid(n.id));
            }
        }
        return out;
    }

    private static void guarded(final String what, final Runnable r)
    {
        try
        {
            r.run();
        }
        catch (final RuntimeException ex)
        {
            ColonyNations.LOGGER.error("[colonynations] {} handler failed", what, ex);
        }
    }
}
