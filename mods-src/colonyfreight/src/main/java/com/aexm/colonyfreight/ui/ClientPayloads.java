package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.net.DispatchViewPayload;
import com.ldtteam.blockui.BOScreen;
import net.minecraft.client.Minecraft;

/** Client packet handlers; only loaded on the client when a packet arrives. */
public final class ClientPayloads
{
    private ClientPayloads()
    {
    }

    public static void onView(final DispatchViewPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof WindowDispatch window)
        {
            window.onView(payload);
        }
    }
}
