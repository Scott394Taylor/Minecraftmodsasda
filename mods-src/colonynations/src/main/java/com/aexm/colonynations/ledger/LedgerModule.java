package com.aexm.colonynations.ledger;

import com.aexm.colonynations.ledger.config.LedgerClientConfig;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.ledger.item.LedgerItems;
import com.aexm.colonynations.ledger.net.LedgerNetwork;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Factions module 09, the Realm Ledger (docs/ledger/design.md): one call from the mod constructor wires its configs,
 * item, packets and server tick. Client classes are reached only through {@code ledger.client} on the client.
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
        if (FMLEnvironment.dist.isClient())
        {
            container.registerConfig(ModConfig.Type.CLIENT, LedgerClientConfig.SPEC, LedgerClientConfig.FILE);
            com.aexm.colonynations.ledger.client.LedgerClient.init(modBus);
        }
    }
}
