package com.aexm.colonyrelations.client;

import com.aexm.colonyrelations.network.CitizenSocialViewPayload;
import com.aexm.colonyrelations.network.DialogueLinePayload;
import com.aexm.colonyrelations.network.DialogueViewPayload;
import com.aexm.colonyrelations.network.EventOpenPayload;
import com.aexm.colonyrelations.network.FamilyTreePayload;
import com.aexm.colonyrelations.network.JournalPayload;
import com.aexm.colonyrelations.network.SocialViewPayload;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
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

    public static void onDialogue(final DialogueViewPayload payload)
    {
        WindowDialogue.show(payload);
    }

    public static void onJournal(final JournalPayload payload)
    {
        new WindowJournal(payload).open();
    }

    /** Phase 4: the Social page. An open page takes it; opened by command, it shows in the town hall or its own window. */
    public static void onSocial(final SocialViewPayload payload)
    {
        if (Minecraft.getInstance().screen instanceof BOScreen screen)
        {
            if (screen.getWindow() instanceof WindowSocial page)
            {
                page.onView(payload);
                return;
            }
            if (screen.getWindow() instanceof WindowSocialBook book)
            {
                book.onView(payload);
                return;
            }
        }
        if (!payload.standalone())
        {
            return;
        }
        final BuildingTownHall.View townHall = ClientEvents.townHall();
        if (townHall != null && townHall.getColony() != null && townHall.getColony().getID() == payload.colonyId())
        {
            final WindowSocial page = new WindowSocial(townHall);
            page.open();
            page.onView(payload);
            return;
        }
        new WindowSocialBook(payload).open();
    }

    public static void onFamily(final FamilyTreePayload payload)
    {
        WindowFamilyTree.receive(payload);
    }
}
