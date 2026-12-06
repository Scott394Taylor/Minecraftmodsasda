package com.aexm.colonyminds;

import com.aexm.colonyminds.api.ColonyMindsApi;
import com.aexm.colonyminds.api.IColonyMindsApi;
import com.aexm.colonyminds.api.relationship.IRelationshipApi;
import com.aexm.colonyminds.api.relationship.IRelationshipStateRegistry;
import com.aexm.colonyminds.api.textevent.ITextEventTriggerRegistry;
import com.aexm.colonyminds.autonomy.ApprovalService;
import com.aexm.colonyminds.command.ColonyMindsCommands;
import com.aexm.colonyminds.config.ColonyMindsConfig;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.core.ColonyScheduler;
import com.aexm.colonyminds.core.CompatDetector;
import com.aexm.colonyminds.core.MineColoniesHooks;
import com.aexm.colonyminds.network.ColonyMindsNetwork;
import com.aexm.colonyminds.pathing.HazardListener;
import com.aexm.colonyminds.pathing.HazardReporter;
import com.aexm.colonyminds.relationship.RelationshipManager;
import com.aexm.colonyminds.relationship.RelationshipStateRegistry;
import com.aexm.colonyminds.textevent.TextDataLoader;
import com.aexm.colonyminds.textevent.TextEventService;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/**
 * Colony Minds: hazard-aware pathing, explainable citizen autonomy and a relationship skeleton for MineColonies.
 * <p>
 * Design rule (see docs/01-architecture.md): no Mixins, no reflection, no access transformers. MineColonies'
 * AGENTS.md states it does not support addons that patch its internals, so everything goes through
 * com.minecolonies.api, a few public methods on core classes (listed in docs/00-ground-truth.md) and NeoForge events.
 */
@Mod(ColonyMinds.MOD_ID)
public final class ColonyMinds
{
    public static final String MOD_ID = "colonyminds";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final RelationshipStateRegistry STATES = new RelationshipStateRegistry();
    private static final RelationshipManager RELATIONSHIPS = new RelationshipManager(STATES);
    private static final TextEventService TEXT_EVENTS = new TextEventService();

    public ColonyMinds(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, ColonyMindsConfig.SPEC);

        modBus.addListener(ColonyMindsNetwork::register);
        modBus.addListener(ColonyMinds::onCommonSetup);
        modBus.addListener(ColonyMinds::onLoadComplete);

        NeoForge.EVENT_BUS.addListener(ColonyScheduler::onServerTick);
        NeoForge.EVENT_BUS.addListener(HazardListener::onCitizenDamaged);
        NeoForge.EVENT_BUS.addListener(HazardListener::onBlockBroken);
        NeoForge.EVENT_BUS.addListener(HazardListener::onBlockPlaced);
        // Explicit event class: TextDataLoader is generic, so the method reference alone can't infer the event type.
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, TextDataLoader::register);
        NeoForge.EVENT_BUS.addListener(ColonyMindsCommands::register);
        NeoForge.EVENT_BUS.addListener(ColonyMinds::onServerStopped);

        ColonyMindsApi.install(new Api());
    }

    private static void onCommonSetup(final FMLCommonSetupEvent event)
    {
        event.enqueueWork(() -> {
            CompatDetector.logFindings();
            if (ModList.get().isLoaded(COLONY_RELATIONS))
            {
                LOGGER.info("[colonyminds] Colony Relations is installed: Colony Minds' own relationship graph (workstream C) is off");
            }
            MineColoniesHooks.register();
            HazardReporter.registerValidators();
            ApprovalService.registerValidators();
        });
    }

    /** Other mods register states and triggers during common setup; after that both registries are read-only. */
    private static void onLoadComplete(final FMLLoadCompleteEvent event)
    {
        event.enqueueWork(() -> {
            STATES.freeze();
            TEXT_EVENTS.freeze();
        });
    }

    private static void onServerStopped(final ServerStoppedEvent event)
    {
        ColonyScheduler.clear();
        ColonyMindsState.clear();
    }

    /** Mod id of Colony Relations, which owns relationships when installed (Scott's decision, 2026-12-05). */
    public static final String COLONY_RELATIONS = "colonyrelations";

    /**
     * Whether Colony Minds' relationship graph runs: on when enabled in config, unless Colony Relations is installed,
     * in which case Colony Relations owns relationships and Colony Minds steps aside so nothing is counted twice.
     */
    public static boolean relationshipsActive()
    {
        return ColonyMindsConfig.loaded() && ColonyMindsConfig.RELATIONSHIPS_ENABLED.get() && !ModList.get().isLoaded(COLONY_RELATIONS);
    }

    public static IRelationshipApi relationships()
    {
        return RELATIONSHIPS;
    }

    public static TextEventService textEvents()
    {
        return TEXT_EVENTS;
    }

    public static RelationshipStateRegistry stateRegistry()
    {
        return STATES;
    }

    /** The public API object. Installed in the constructor so dependants can use it from their own setup. */
    private static final class Api implements IColonyMindsApi
    {
        @Override
        public IRelationshipApi relationships()
        {
            return RELATIONSHIPS;
        }

        @Override
        public IRelationshipStateRegistry relationshipStates()
        {
            return STATES;
        }

        @Override
        public ITextEventTriggerRegistry textEventTriggers()
        {
            return TEXT_EVENTS;
        }
    }
}
