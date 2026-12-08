package com.aexm.colonyrelations;

import com.aexm.colonyrelations.api.ColonyRelationsAPI;
import com.aexm.colonyrelations.api.IColonyRelationsAPI;
import com.aexm.colonyrelations.api.IRelationshipManager;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.client.ClientKeys;
import com.aexm.colonyrelations.command.RelationsCommands;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.content.DataLoader;
import com.aexm.colonyrelations.content.Dialogue;
import com.aexm.colonyrelations.core.MineColoniesHooks;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.SocialScheduler;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.romance.Dates;
import com.aexm.colonyrelations.events.EventService;
import com.aexm.colonyrelations.network.RelationsNetwork;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/**
 * Colony Relations: friendship, courtship, marriage and family for MineColonies.
 * <p>
 * Design rule (docs/01-architecture.md): no Mixins, no reflection, no access transformers. Everything goes through
 * com.minecolonies.api, MineColonies' event bus, NeoForge events, BlockUI's public Loader and a few public methods
 * on MineColonies core classes, each listed in docs/00-ground-truth.md.
 */
@Mod(ColonyRelations.MOD_ID)
public final class ColonyRelations
{
    /** Mod id in one place (spec: "placeholder; keep it configurable in one constant"). */
    public static final String MOD_ID = "colonyrelations";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ColonyRelations(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, RelationsConfig.SPEC);

        ModItems.register(modBus);
        ModBlocks.register(modBus);
        modBus.addListener(RelationsNetwork::register);
        modBus.addListener(ColonyRelations::onCommonSetup);
        // Romance vetoes from other mods (Colony Nations' war captives) over IMC.
        modBus.addListener(com.aexm.colonyrelations.integration.Vetoes::process);
        modBus.addListener(com.aexm.colonyrelations.integration.Faiths::process);
        // Realm Ledger (Colony Nations, Factions spec 09): the People chapter's pages over IMC.
        modBus.addListener(com.aexm.colonyrelations.integration.LedgerPages::enqueue);

        NeoForge.EVENT_BUS.addListener(SocialScheduler::onServerTick);
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, DataLoader::register);
        NeoForge.EVENT_BUS.addListener(RelationsCommands::register);
        NeoForge.EVENT_BUS.addListener(ColonyRelations::onServerStopped);
        NeoForge.EVENT_BUS.addListener(ColonyRelations::onLogin);
        if (FMLEnvironment.dist.isClient())
        {
            // Talk key (Phase 3; the Journal key is retired in 0.7.0). Only loaded on a client, so a dedicated server never touches client classes.
            ClientKeys.init(modBus);
        }

        ColonyRelationsAPI.install(new Api());
    }

    private static void onCommonSetup(final FMLCommonSetupEvent event)
    {
        event.enqueueWork(MineColoniesHooks::register);
    }

    /** A leader who was away when a decision came up is told about it when they log in. */
    private static void onLogin(final PlayerEvent.PlayerLoggedInEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player && RelationsConfig.loaded())
        {
            try
            {
                EventService.remind(player);
            }
            catch (final RuntimeException e)
            {
                LOGGER.error("[colonyrelations] could not list waiting decisions for {}", player.getGameProfile().getName(), e);
            }
        }
    }

    private static void onServerStopped(final ServerStoppedEvent event)
    {
        RelationsService.clearCache();
        SocialScheduler.clear();
        LifePaths.clear();
        Dates.clear();
        Dialogue.invalidate();
    }

    private static final class Api implements IColonyRelationsAPI
    {
        @Override
        public IRelationshipManager forColony(final IColony colony)
        {
            return RelationsService.of(colony);
        }

        @Override
        public boolean canRomance(final ICitizenData a, final ICitizenData b)
        {
            if (a.getColony() == null || b.getColony() == null || a.getColony().getID() != b.getColony().getID())
            {
                return false;
            }
            return RelationsService.of(a.getColony()).canRomance(PartyRef.citizen(a.getColony().getID(), a.getId()),
                PartyRef.citizen(b.getColony().getID(), b.getId()));
        }
    }
}
