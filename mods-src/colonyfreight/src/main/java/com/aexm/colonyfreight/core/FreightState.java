package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.data.FreightSavedData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/** Server-thread access to the save data. */
public final class FreightState
{
    private FreightState()
    {
    }

    @Nullable
    public static MinecraftServer server()
    {
        return ServerLifecycleHooks.getCurrentServer();
    }

    public static String key(final IColony colony)
    {
        return FreightSavedData.colonyKey(colony.getDimension().location().toString(), colony.getID());
    }

    /** Colony data, created on first use; null when no server is running. */
    @Nullable
    public static ColonyFreightData data(@Nullable final IColony colony)
    {
        final MinecraftServer server = server();
        if (colony == null || server == null)
        {
            return null;
        }
        return FreightSavedData.get(server).colony(key(colony));
    }

    public static void markDirty()
    {
        final MinecraftServer server = server();
        if (server != null)
        {
            FreightSavedData.get(server).setDirty();
        }
    }
}
