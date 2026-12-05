package com.aexm.colonyminds.client;

import com.aexm.colonyminds.network.MindSnapshotPayload;
import com.aexm.colonyminds.network.SpeechBubblePayload;
import com.ldtteam.blockui.BOScreen;
import net.minecraft.client.Minecraft;

/**
 * Client packet handlers. Only loaded on the client, when a packet arrives.
 */
public final class ClientPayloads
{
    private ClientPayloads()
    {
    }

    public static void onSpeechBubble(final SpeechBubblePayload payload)
    {
        SpeechBubbles.show(payload.entityId(), payload.line());
    }

    public static void onMindSnapshot(final MindSnapshotPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen && screen.getWindow() instanceof WindowCitizenMind window)
        {
            window.onSnapshot(payload);
        }
    }
}
