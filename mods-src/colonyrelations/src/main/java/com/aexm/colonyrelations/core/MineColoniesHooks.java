package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.ColonyRelations;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizen;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.eventbus.EventBus;
import com.minecolonies.api.eventbus.IModEvent;
import com.minecolonies.api.eventbus.events.ColonyManagerLoadedModEvent;
import com.minecolonies.api.eventbus.events.ColonyManagerUnloadedModEvent;
import com.minecolonies.api.eventbus.events.CustomRecipesReloadedEvent;
import com.minecolonies.api.eventbus.events.colony.AbstractColonyModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyDeletedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyFlagChangedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyNameChangedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyPlayerRankChangedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyTeamColorChangedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyViewUpdatedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.AbstractBuildingModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingConstructionModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingRemovedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.AbstractCitizenModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenBuriedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenDiedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenJobChangedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenRemovedModEvent;
import com.minecolonies.api.eventbus.events.colony.permissions.PlayerEnteringModEvent;
import com.minecolonies.api.eventbus.events.colony.permissions.PlayerLeavingModEvent;

import java.util.List;

/**
 * Everything Colony Relations receives from MineColonies' own event bus (com.minecolonies.api.eventbus), all public
 * API. Phase 0 exit check: every one of the 20 event types in MineColonies 1.1.1420 is subscribed and, when
 * {@code debug.logColonyEvents} is on (or {@code /colonyrelations debug events on}), logged with its payload.
 * Handlers are wrapped so an error here never reaches MineColonies.
 */
public final class MineColoniesHooks
{
    /** Runtime override from the debug command; null = follow the config. */
    private static volatile Boolean logOverride;

    private static final List<Class<? extends IModEvent>> ALL_EVENTS = List.of(
        ColonyManagerLoadedModEvent.class, ColonyManagerUnloadedModEvent.class, CustomRecipesReloadedEvent.class,
        ColonyCreatedModEvent.class, ColonyDeletedModEvent.class, ColonyFlagChangedModEvent.class, ColonyNameChangedModEvent.class,
        ColonyPlayerRankChangedModEvent.class, ColonyTeamColorChangedModEvent.class, ColonyViewUpdatedModEvent.class,
        BuildingAddedModEvent.class, BuildingConstructionModEvent.class, BuildingRemovedModEvent.class,
        CitizenAddedModEvent.class, CitizenBuriedModEvent.class, CitizenDiedModEvent.class, CitizenJobChangedModEvent.class,
        CitizenRemovedModEvent.class, PlayerEnteringModEvent.class, PlayerLeavingModEvent.class);

    private MineColoniesHooks()
    {
    }

    public static void setLogging(final Boolean on)
    {
        logOverride = on;
    }

    public static boolean logging()
    {
        final Boolean o = logOverride;
        return o != null ? o : RelationsConfig.loaded() && RelationsConfig.LOG_COLONY_EVENTS.get();
    }

    public static int subscribedCount()
    {
        return ALL_EVENTS.size();
    }

    /** Called once from common setup. */
    public static void register()
    {
        final EventBus bus = IMinecoloniesAPI.getInstance().getEventBus();
        for (final Class<? extends IModEvent> type : ALL_EVENTS)
        {
            subscribeLogger(bus, type);
        }

        bus.subscribe(CitizenAddedModEvent.class, e -> guarded("citizen added", () -> {
            if (e.getCitizen() instanceof ICitizenData data && data.getColony() != null && !data.getColony().getWorld().isClientSide())
            {
                // Roll (or inherit) traits as soon as the citizen exists.
                RelationsService.of(data.getColony()).traits(data.getId());
            }
        }));

        // MineColonies posts CitizenRemovedModEvent from EntityCitizen#remove, i.e. for every entity removal: chunk
        // unloads, despawns, duplicate clean-up and deaths alike (verified in 1.1.1420, EntityCitizen line 1669). It
        // says nothing about whether the citizen is gone, so a citizen is only forgotten here when MineColonies itself
        // no longer holds their data (our own "depart" effect is the one case that reaches this).
        bus.subscribe(CitizenRemovedModEvent.class, e -> guarded("citizen removed", () -> {
            final IColony colony = e.getColony();
            if (colony == null || colony.getWorld() == null || colony.getWorld().isClientSide())
            {
                return;
            }
            if (colony.getCitizenManager().getCivilian(e.getCitizenId()) != null)
            {
                return; // entity unloaded or was replaced; the citizen is still part of the colony
            }
            RelationsService.of(colony).forgetCitizen(e.getCitizenId());
        }));

        // A death, in the order EntityCitizen#die runs it (1.1.1420): remove(KILLED) at line 1589 (the data still
        // exists, so the handler above keeps the records), removeCivilian at line 1654, then this event at line 1660.
        // So this is the one reliable "the citizen is gone" signal: grief first (it reads the dead citizen's
        // records), then forget them.
        bus.subscribe(CitizenDiedModEvent.class, e -> guarded("citizen died", () -> {
            if (e.getCitizen() instanceof ICitizenData dead && dead.getColony() != null && dead.getColony().getWorld() != null
                && !dead.getColony().getWorld().isClientSide())
            {
                final RelationsService svc = RelationsService.of(dead.getColony());
                try
                {
                    LifePaths.onDeath(svc, dead);
                }
                finally
                {
                    svc.forgetCitizen(dead.getId());
                }
            }
        }));

        bus.subscribe(ColonyDeletedModEvent.class, e -> guarded("colony deleted", () -> {
            if (e.getColony() != null && e.getColony().getWorld() != null && !e.getColony().getWorld().isClientSide())
            {
                RelationsService.of(e.getColony()).clearColony();
            }
        }));
    }

    private static <T extends IModEvent> void subscribeLogger(final EventBus bus, final Class<T> type)
    {
        bus.subscribe(type, e -> {
            if (logging())
            {
                guarded("log " + type.getSimpleName(), () -> ColonyRelations.LOGGER.info("[colonyrelations/events] {} {}", type.getSimpleName(), describe(e)));
            }
        });
    }

    static String describe(final IModEvent e)
    {
        final StringBuilder sb = new StringBuilder();
        if (e instanceof AbstractColonyModEvent c && c.getColony() != null)
        {
            sb.append("colony=").append(c.getColony().getID()).append(' ');
        }
        if (e instanceof AbstractCitizenModEvent c)
        {
            final ICitizen citizen = c.getCitizen();
            if (citizen != null)
            {
                sb.append("citizen=").append(citizen.getId()).append(" '").append(citizen.getName()).append("' child=").append(citizen.isChild()).append(' ');
            }
        }
        if (e instanceof AbstractBuildingModEvent b && b.getBuilding() != null)
        {
            sb.append("building=").append(b.getBuilding().getBuildingType() == null ? "?" : b.getBuilding().getBuildingType().getRegistryName())
                .append('@').append(b.getBuilding().getPosition().toShortString()).append(' ');
        }
        if (e instanceof CitizenAddedModEvent a)
        {
            sb.append("source=").append(a.getSource()).append(' ');
        }
        if (e instanceof CitizenDiedModEvent d)
        {
            sb.append("cause=").append(d.getDamageSource().getMsgId()).append(' ');
        }
        if (e instanceof CitizenJobChangedModEvent j)
        {
            sb.append("previousJob=").append(j.getPreviousJob() == null ? "none" : j.getPreviousJob().getKey()).append(' ');
        }
        if (e instanceof CitizenRemovedModEvent r)
        {
            sb.append("citizenId=").append(r.getCitizenId()).append(" reason=").append(r.getRemovalReason()).append(' ');
        }
        if (e instanceof CitizenBuriedModEvent b)
        {
            sb.append("name='").append(b.getCitizenName()).append("' day=").append(b.getBurialDay()).append(' ');
        }
        if (e instanceof BuildingConstructionModEvent c && c.getWorkOrder() != null)
        {
            sb.append("workOrder=").append(c.getWorkOrder().getWorkOrderType()).append(' ');
        }
        if (e instanceof PlayerEnteringModEvent p)
        {
            sb.append("player=").append(p.getPlayer().getGameProfile().getName()).append(' ');
        }
        if (e instanceof PlayerLeavingModEvent p)
        {
            sb.append("player=").append(p.getPlayer().getGameProfile().getName()).append(' ');
        }
        if (e instanceof ColonyPlayerRankChangedModEvent r)
        {
            sb.append("player=").append(r.getPlayer().getName()).append(" rank ").append(r.getOldRank().getName()).append("->").append(r.getNewRank().getName());
        }
        return sb.toString().trim();
    }

    static void guarded(final String what, final Runnable action)
    {
        try
        {
            action.run();
        }
        catch (final RuntimeException ex)
        {
            ColonyRelations.LOGGER.error("[colonyrelations] error while handling MineColonies event '{}'", what, ex);
        }
    }
}
