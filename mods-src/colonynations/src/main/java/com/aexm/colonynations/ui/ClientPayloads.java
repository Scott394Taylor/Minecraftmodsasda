package com.aexm.colonynations.ui;

import com.aexm.colonynations.network.NationsViewPayload;
import com.ldtteam.blockui.BOScreen;
import net.minecraft.client.Minecraft;

/** Client packet handlers. Only loaded on the client, when a packet arrives. */
public final class ClientPayloads
{
    private ClientPayloads()
    {
    }

    public static void onView(final NationsViewPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof WindowNations window)
        {
            window.onView(payload);
        }
    }
}
