package com.aexm.colonynations.ledger;

import com.aexm.colonynations.ledger.config.LedgerClientConfig;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.ledger.item.LedgerItems;
import com.aexm.colonynations.ledger.net.LedgerNetwork;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import com.aexm.colonynations.ledger.pages.FactionPages;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Factions module 09, the Realm Ledger (docs/ledger/design.md): one call from the mod constructor wires its configs,
 * item, packets, server tick and its own pages in the page registry. Client classes are reached only through {@code ledger.client} on the client.
 */
public final class LedgerModule
{
    private LedgerModule()
    {
    }

    public static void init(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, LedgerConfig.SPEC, LedgerConfig.FILE);
        LedgerItems.register(modBus);
        modBus.addListener(LedgerNetwork::register);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, LedgerService::onServerTick);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, LedgerPages::onServerTick);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, LedgerPages::onLogout);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, LedgerPages::onStopped);
        LedgerTracking.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> LedgerTracking.clear());
        // Version 1 of the page registry (LedgerApi): the book's own Today, Realm and Diplomacy pages.
        FactionPages.register();
        // Phase 3a: Government (the Town Hall's Government bookmark), War and Settlements.
        com.aexm.colonynations.ledger.pages.TownHallPages.register();
        // Phase 3b: Territory, Economy (trade and projects) and Faith; Logistics and People from other mods over IMC.
        com.aexm.colonynations.ledger.pages.TerritoryPages.register();
        com.aexm.colonynations.ledger.pages.BookmarkPages.register();
        com.aexm.colonynations.ledger.pages.HutPages.register();
        com.aexm.colonynations.ledger.pages.TrackPages.register();
        com.aexm.colonynations.ledger.pages.DecisionPages.register();
        com.aexm.colonynations.ledger.pages.CodexPages.register();
        com.aexm.colonynations.ledger.pages.IndexPages.register();
        // Phase 6 part 3: World Settings (D-L6), every SERVER option of the mod, editable in game for this world.
        com.aexm.colonynations.ledger.pages.WorldSettingsPages.register();
        modBus.addListener(net.neoforged.fml.event.config.ModConfigEvent.Loading.class, com.aexm.colonynations.ledger.pages.WorldSettingsPages::onConfig);
        modBus.addListener(net.neoforged.fml.event.config.ModConfigEvent.Reloading.class, com.aexm.colonynations.ledger.pages.WorldSettingsPages::onConfig);
        modBus.addListener(net.neoforged.fml.event.config.ModConfigEvent.Unloading.class, com.aexm.colonynations.ledger.pages.WorldSettingsPages::onConfig);
        modBus.addListener(com.aexm.colonynations.ledger.imc.LedgerImc::process);
        if (FMLEnvironment.dist.isClient())
        {
            container.registerConfig(ModConfig.Type.CLIENT, LedgerClientConfig.SPEC, LedgerClientConfig.FILE);
            com.aexm.colonynations.ledger.client.LedgerClient.init(modBus);
            com.aexm.colonynations.ledger.client.TrackerHud.init(modBus);
        }
    }
}
