package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.overhaul.command.OverhaulCommands;
import com.aexm.colonynations.overhaul.config.OverhaulClientConfig;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.net.OverhaulNetwork;
import com.aexm.colonynations.overhaul.server.RegionService;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Factions module 10, the Settlement and Diplomacy Overhaul (docs/overhaul/design.md): one call from the mod
 * constructor wires its configs, packets, server tick, commands, server-stop cleanup, its MineColonies event handlers and
 * its Realm Ledger pages, and on a client its map layer, so the shared classes stay unedited.
 */
public final class OverhaulModule
{
    private OverhaulModule()
    {
    }

    public static void init(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, OverhaulConfig.SPEC, OverhaulConfig.FILE);
        modBus.addListener(OverhaulNetwork::register);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, RegionService::onServerTick);
        NeoForge.EVENT_BUS.addListener(OverhaulCommands::register);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, RegionService::onServerStopped);
        // Phase 3 part 1 (design 3.3): MineColonies' building events for the site tiers' hut caps.
        modBus.addListener(FMLCommonSetupEvent.class, e -> e.enqueueWork(com.aexm.colonynations.overhaul.server.TierCapService::registerHooks));
        com.aexm.colonynations.overhaul.ledger.SettlementPage.register();
        com.aexm.colonynations.overhaul.ledger.LeaderPage.register();
        com.aexm.colonynations.overhaul.ledger.DealPage.register();
        com.aexm.colonynations.overhaul.ledger.CrisisPage.register();
        // Phase 7 part 3 (design 11.4, 12.4): the War chapter's siege page and tracker, and the capture choices.
        com.aexm.colonynations.overhaul.ledger.SiegePage.register();
        com.aexm.colonynations.overhaul.ledger.CapturePage.register();
        if (FMLEnvironment.dist.isClient())
        {
            container.registerConfig(ModConfig.Type.CLIENT, OverhaulClientConfig.SPEC, OverhaulClientConfig.FILE);
            com.aexm.colonynations.overhaul.client.RegionMapClient.init(modBus);
        }
    }
}
