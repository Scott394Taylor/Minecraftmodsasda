package com.aexm.colonynations.overhaul;

import com.aexm.colonynations.overhaul.command.OverhaulCommands;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.server.RegionService;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Factions module 10, the Settlement and Diplomacy Overhaul (docs/overhaul/design.md): one call from the mod
 * constructor wires its config, server tick, commands and server-stop cleanup, so the shared classes stay unedited.
 */
public final class OverhaulModule
{
    private OverhaulModule()
    {
    }

    public static void init(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, OverhaulConfig.SPEC, OverhaulConfig.FILE);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, RegionService::onServerTick);
        NeoForge.EVENT_BUS.addListener(OverhaulCommands::register);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, RegionService::onServerStopped);
    }
}
