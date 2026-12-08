package com.aexm.colonynations.ui;

import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.network.FactionListViewPayload;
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

    /** Faction panel (spec 02 Phase 2): update the open panel, or open it after the key was pressed. */
    public static void onFactionList(final FactionListViewPayload payload)
    {
        WindowFactions.onList(payload);
    }

    public static void onFactionDetail(final FactionDetailViewPayload payload)
    {
        WindowFactions.onDetail(payload);
    }

    /** Capitals (spec 08, design 9.4): open the Faction panel on a faction's tab. */
    public static void onOpenFactionPanel(final com.aexm.colonynations.network.OpenFactionPanelPayload payload)
    {
        // Realm Ledger (spec 09 Phase 3c): the book opens at that faction's page; the panel only while the Ledger is off.
        final com.aexm.colonynations.ledger.book.LinkId link = com.aexm.colonynations.ledger.book.LinkId.parse(
            "diplomacy/" + ("settlements".equals(payload.tab()) ? "settlements" : "faction") + "/" + payload.factionId());
        if (link == null)
        {
            WindowFactions.openOn(payload.factionId(), payload.tab());
            return;
        }
        com.aexm.colonynations.ledger.client.LedgerClient.openAt(link, () -> WindowFactions.openOn(payload.factionId(), payload.tab()));
    }
}
