package com.aexm.colonyfreight;

import com.aexm.colonyfreight.api.ColonyFreightApi;
import com.aexm.colonyfreight.api.FreightTaskView;
import com.aexm.colonyfreight.api.IColonyFreightApi;
import com.aexm.colonyfreight.api.IPriorityRule;
import com.aexm.colonyfreight.building.DepotRequestResolverFactory;
import com.aexm.colonyfreight.building.FreightBuildings;
import com.aexm.colonyfreight.command.FreightCommands;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.courier.CourierQueues;
import com.aexm.colonyfreight.core.DispatchService;
import com.aexm.colonyfreight.core.FreightScheduler;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.data.PriorityRulesLoader;
import com.aexm.colonyfreight.data.ZoneCategoriesLoader;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.integration.CompatDetector;
import com.aexm.colonyfreight.net.FreightNetwork;
import com.aexm.colonyfreight.ui.DispatchModules;
import com.minecolonies.api.colony.IColony;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Colony Freight: a dispatch and logistics layer for MineColonies couriers.
 * <p>
 * Design rule (docs/01-architecture.md): no Mixins, no reflection, no access transformers. MineColonies' AGENTS.md
 * says it does not support addons that patch its internals. Colony Freight reads MineColonies' request system,
 * reorders the Warehouse request queue and fills couriers' own queues through public methods, and adds a
 * Dispatch tab to the Warehouse window through the building-module list; see docs/00-ground-truth.md.
 * Phase 4 adds one building, the Depot, through MineColonies' own building registry (docs/02, docs/05).
 */
@Mod(ColonyFreight.MOD_ID)
public final class ColonyFreight
{
    public static final String MOD_ID = "colonyfreight";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final List<IPriorityRule> EXTERNAL_RULES = new ArrayList<>();
    private static volatile List<IPriorityRule> frozenRules = List.of();
    private static volatile boolean rulesFrozen;

    public ColonyFreight(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, FreightConfig.SPEC);

        modBus.addListener(ColonyFreight::onCommonSetup);
        modBus.addListener(ColonyFreight::onLoadComplete);
        modBus.addListener(FreightNetwork::register);
        // Phase 4: the Depot hut, block entity type and building entry (MineColonies' building registry).
        FreightBuildings.register(modBus);

        NeoForge.EVENT_BUS.addListener(FreightScheduler::onServerTick);
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, PriorityRulesLoader::register);
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, ZoneCategoriesLoader::register);
        NeoForge.EVENT_BUS.addListener(FreightCommands::register);
        NeoForge.EVENT_BUS.addListener(ColonyFreight::onServerStopped);

        ColonyFreightApi.install(new Api());
    }

    private static void onCommonSetup(final FMLCommonSetupEvent event)
    {
        event.enqueueWork(() -> {
            CompatDetector.logFindings();
            // Warehouse window "Dispatch" tab (docs/09 Q2): a view-only MineColonies module, nothing saved.
            DispatchModules.attachToWarehouse();
            // Phase 4: lets MineColonies save and sync the Depot's request resolver.
            DepotRequestResolverFactory.register();
        });
    }

    private static void onLoadComplete(final FMLLoadCompleteEvent event)
    {
        event.enqueueWork(() -> {
            synchronized (EXTERNAL_RULES)
            {
                frozenRules = List.copyOf(EXTERNAL_RULES);
                rulesFrozen = true;
            }
        });
    }

    private static void onServerStopped(final ServerStoppedEvent event)
    {
        FreightScheduler.clear();
        DispatchService.clear();
        CourierQueues.clear();
    }

    public static List<IPriorityRule> externalRules()
    {
        return frozenRules;
    }

    private static final class Api implements IColonyFreightApi
    {
        @Override
        public void registerPriorityRule(final IPriorityRule rule)
        {
            synchronized (EXTERNAL_RULES)
            {
                if (rulesFrozen)
                {
                    throw new IllegalStateException("Colony Freight priority rules must be registered before loading completes");
                }
                EXTERNAL_RULES.add(rule);
            }
        }

        @Override
        public List<FreightTaskView> tasks(final IColony colony)
        {
            final ColonyFreightData data = FreightState.data(colony);
            if (data == null)
            {
                return List.of();
            }
            final List<FreightTaskView> out = new ArrayList<>();
            for (final TaskBoard.Record r : data.board.records())
            {
                out.add(DispatchService.view(r));
            }
            out.sort(Comparator.comparingInt((FreightTaskView v) -> -v.effective()).thenComparingLong(FreightTaskView::firstSeen));
            return out;
        }

        @Override
        public boolean isDispatchActive(final IColony colony)
        {
            final ColonyFreightData data = FreightState.data(colony);
            return data != null && DispatchService.dispatchActive(colony, data);
        }
    }
}
