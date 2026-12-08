package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ledger.book.BookLayout;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.History;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerClientConfig;
import com.aexm.colonynations.ledger.data.LedgerMemory;
import com.aexm.colonynations.ledger.net.LedgerOpenPayload;
import com.aexm.colonynations.ledger.net.LedgerRequestPayload;
import com.aexm.colonynations.ledger.net.LedgerSavePayload;
import com.aexm.colonynations.ui.WindowFactions;
import com.ldtteam.blockui.BOScreen;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Client side of the Realm Ledger shell (Phase 1). The key asks the server; the server's answer opens the book with
 * the world's settings and the player's saved place (so everything is known before the game pauses, R-L3), or, with
 * the Ledger off, opens the Faction panel as before (D-L14). The back and forward history lasts for the session; the
 * page and each chapter's place are saved with the world when the book closes.
 */
public final class LedgerClient
{
    private static History history;

    private LedgerClient()
    {
    }

    public static void init(final IEventBus modBus)
    {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> history = null);
    }

    /** The book's key (the Faction panel key, D-L3) was pressed outside any screen. */
    public static void keyPressed()
    {
        PacketDistributor.sendToServer(LedgerRequestPayload.INSTANCE);
    }

    public static void onOpen(final LedgerOpenPayload payload)
    {
        if (!payload.enabled())
        {
            WindowFactions.openFromLedger();
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null)
        {
            // Already open, or another screen came up while the answer travelled: do not cover it.
            return;
        }
        if (history == null)
        {
            history = new History(LinkId.parse(payload.last()));
            final LedgerMemory saved = new LedgerMemory();
            saved.places(payload.places());
            for (final Map.Entry<Chapter, History.Place> e : saved.places().entrySet())
            {
                history.place(e.getKey(), e.getValue());
            }
        }
        final boolean spread = BookLayout.spread(LedgerClientConfig.layout(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
        new WindowLedger(spread, payload.pause(), history).open();
    }

    /** The book closed: send its place to the world save. */
    static void save(final History h)
    {
        final List<String> places = new ArrayList<>();
        for (final History.Place p : h.places().values())
        {
            places.add(LedgerMemory.encode(p));
        }
        if (places.size() > Chapter.values().length)
        {
            places.subList(Chapter.values().length, places.size()).clear();
        }
        PacketDistributor.sendToServer(new LedgerSavePayload(h.current().toString(), places));
    }

    /** True while the book is the open screen. */
    public static boolean isOpen()
    {
        return Minecraft.getInstance().screen instanceof BOScreen s && s.getWindow() instanceof WindowLedger;
    }
}
