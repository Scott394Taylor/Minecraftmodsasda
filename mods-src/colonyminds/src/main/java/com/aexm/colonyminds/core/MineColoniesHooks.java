package com.aexm.colonyminds.core;

import com.aexm.colonyminds.ColonyMinds;
import com.aexm.colonyminds.autonomy.DecisionService;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.data.ColonyMindsSavedData;
import com.aexm.colonyminds.pathing.HazardAwareNavigator;
import com.aexm.colonyminds.pathing.HazardListener;
import com.aexm.colonyminds.textevent.TextEventService;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.eventbus.EventBus;
import com.minecolonies.api.eventbus.events.colony.ColonyDeletedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingConstructionModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenDiedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenJobChangedModEvent;
import net.minecraft.server.MinecraftServer;

/**
 * Everything Colony Minds hooks in MineColonies, in one place, all through public API:
 * <ul>
 *     <li>MineColonies' own event bus (com.minecolonies.api.eventbus) for deaths, job changes, finished construction
 *     and colony deletion;</li>
 *     <li>the path-navigator registry, for hazard-aware paths (only in LAYER mode, decided lazily per entity).</li>
 * </ul>
 * Each handler is wrapped so that an exception in Colony Minds is logged and never propagates into MineColonies.
 */
public final class MineColoniesHooks
{
    private MineColoniesHooks()
    {
    }

    /** Called once from common setup (enqueueWork, main thread). */
    public static void register()
    {
        final IMinecoloniesAPI api = IMinecoloniesAPI.getInstance();
        final EventBus bus = api.getEventBus();

        bus.subscribe(CitizenDiedModEvent.class, event -> guarded("citizen died", () -> {
            if (event.getCitizen() instanceof ICitizenData data)
            {
                DecisionService.onDeath(data);
                data.getEntity().ifPresent(entity -> ColonyMindsState.recordHazard(data, entity.blockPosition(), 1.0f,
                    HazardListener.causeOf(event.getDamageSource())));
            }
        }));

        bus.subscribe(CitizenJobChangedModEvent.class, event -> guarded("job changed", () -> {
            if (event.getCitizen() instanceof ICitizenData data && data.getJob() != null)
            {
                ColonyMinds.textEvents().fire(TextEventService.JOB_CHANGED, data, null);
            }
        }));

        bus.subscribe(BuildingConstructionModEvent.class, event -> guarded("construction", () -> {
            final ColonyData data = ColonyMindsState.colonyData(event.getColony());
            if (data == null)
            {
                return;
            }
            // The structure changed: old hazard memories inside it are no longer trustworthy.
            data.hazards.clearAround(event.getBuilding().getPosition(), 8);
            ColonyMindsState.markDirty();
            if (event.getWorkOrder().getWorkOrderType() == WorkOrderType.REMOVE)
            {
                return;
            }
            for (final ICitizenData worker : event.getBuilding().getAllAssignedCitizen())
            {
                ColonyMinds.textEvents().fire(TextEventService.BUILDING_COMPLETED, worker, null);
            }
        }));

        bus.subscribe(ColonyDeletedModEvent.class, event -> guarded("colony deleted", () -> {
            final MinecraftServer server = ColonyMindsState.server();
            if (server != null)
            {
                ColonyMindsSavedData.get(server).removeColony(ColonyMindsState.key(event.getColony()));
            }
        }));

        // Hazard-aware navigator. The predicate is evaluated each time MineColonies creates a navigator, so the
        // server config (loaded after common setup) and the detected compatibility mode are read at that point.
        api.getPathNavigateRegistry().registerNewPathNavigate(
            mob -> mob instanceof AbstractEntityCitizen
                && ColonyMindsConfig.loaded()
                && ColonyMindsConfig.PATHING_ENABLED.get()
                && CompatDetector.navigatorMode() == ColonyMindsConfig.NavigatorMode.LAYER,
            mob -> new HazardAwareNavigator(mob, mob.level()));
    }

    private static void guarded(final String what, final Runnable action)
    {
        try
        {
            action.run();
        }
        catch (final RuntimeException e)
        {
            ColonyMinds.LOGGER.error("[colonyminds] error while handling MineColonies event '{}'", what, e);
        }
    }
}
