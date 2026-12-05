package com.aexm.colonyfreight.ui;

import com.aexm.colonyfreight.net.DispatchViewPayload;
import com.aexm.colonyfreight.net.HutViewPayload;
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

    public static void onHutView(final HutViewPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof WindowHutDeliveries window)
        {
            window.onView(payload);
        }
    }
}
