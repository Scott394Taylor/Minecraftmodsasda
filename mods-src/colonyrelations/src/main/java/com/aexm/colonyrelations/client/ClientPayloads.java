package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.network.CitizenSocialViewPayload;
import com.aexm.colonyrelations.network.DialogueLinePayload;
import com.aexm.colonyrelations.network.EventOpenPayload;
import com.ldtteam.blockui.BOScreen;
import net.minecraft.client.Minecraft;

/** Client packet handlers; only loaded on the client when a packet arrives. */
public final class ClientPayloads
{
    private ClientPayloads()
    {
    }

    public static void onView(final CitizenSocialViewPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof WindowCitizenRelations window)
        {
            window.onView(payload);
        }
    }

    public static void onLine(final DialogueLinePayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof WindowCitizenRelations window)
        {
            window.onLine(payload);
        }
    }

    public static void onEvent(final EventOpenPayload payload)
    {
        new WindowRelationEvent(payload).open();
    }
}
