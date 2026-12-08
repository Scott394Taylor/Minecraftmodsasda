package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ledger.book.BookLayout;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.History;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerClientConfig;
import com.aexm.colonynations.ledger.data.LedgerMemory;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.net.LedgerOpenPayload;
import com.aexm.colonynations.ledger.net.LedgerPagePayload;
import com.aexm.colonynations.ledger.net.LedgerPageRequestPayload;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client side of the Realm Ledger shell (Phase 1). The key asks the server; the server's answer opens the book with
 * the world's settings and the player's saved place (so everything is known before the game pauses, R-L3), or, with
 * the Ledger off, opens the Faction panel as before (D-L14). The back and forward history lasts for the session; the
 * page and each chapter's place are saved with the world when the book closes.
 */
public final class LedgerClient
{
    private static final int CACHE_SIZE = 64;

    private static History history;
    /** The last pages the server sent, by link, so going back shows a page at once (it is then refreshed). */
    private static final Map<String, PageSnapshot> CACHE = new LinkedHashMap<>(16, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, PageSnapshot> eldest)
        {
            return size() > CACHE_SIZE;
        }
    };
    /** The page the book opens at next (a Town Hall bookmark's book button or a chapter key), or null for where it was left. */
    private static LinkId pending;
    /** What opens instead of the book when the server says the Ledger is off, for the {@link #pending} request (null: the Faction panel). */
    private static Runnable pendingOff;
    /** Links no module serves: the book shows its own placeholder for them. */
    private static final Set<String> MISSING = new HashSet<>();
    /** The link the server is keeping up to date for this player ("" for none). */
    private static String watching = "";

    private LedgerClient()
    {
    }

    public static void init(final IEventBus modBus)
    {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> {
            history = null;
            CACHE.clear();
            MISSING.clear();
            watching = "";
            pending = null;
            pendingOff = null;
        });
    }

    /** The book's key (the Faction panel key, D-L3) was pressed outside any screen. */
    public static void keyPressed()
    {
        PacketDistributor.sendToServer(LedgerRequestPayload.INSTANCE);
    }

    /**
     * Opens the book at {@code link} (Phase 3c: a Town Hall bookmark's book button, a chapter key). The server still
     * decides whether the book is on; with the Ledger off the Faction panel opens as for the book's key.
     */
    public static void openAt(final LinkId link)
    {
        openAt(link, null);
    }

    /** As {@link #openAt(LinkId)}; with the Ledger off, {@code whenOff} runs instead (null: the Faction panel). */
    public static void openAt(final LinkId link, final Runnable whenOff)
    {
        pending = link;
        pendingOff = whenOff;
        keyPressed();
    }

    public static void onOpen(final LedgerOpenPayload payload)
    {
        final LinkId at = pending;
        final Runnable off = pendingOff;
        pending = null;
        pendingOff = null;
        if (!payload.enabled())
        {
            if (off != null)
            {
                off.run();
            }
            else
            {
                WindowFactions.openFromLedger();
            }
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        // A page asked for from a clicked chat line may open over the chat screen; nothing else is covered.
        if (mc.screen != null && !(at != null && mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen))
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
        if (at != null)
        {
            history.open(at);
        }
        final boolean spread = BookLayout.spread(LedgerClientConfig.layout(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
        new WindowLedger(spread, payload.pause(), history).open();
    }

    /** True when the book draws {@code link} itself: settings, the table of contents, links no module serves. */
    static boolean local(final LinkId link)
    {
        // The Settings cover is the client's own; its other pages (Phase 4: settings/alerts) come from the server.
        return link.chapter() == Chapter.SETTINGS && LinkId.COVER.equals(link.page()) || LinkId.CONTENTS.equals(link) || MISSING.contains(link.toString());
    }

    /**
     * Asks the server for {@code link} (null: the book shows a page of its own, so stop sending updates). Without an
     * action, asking again for the page already being watched sends nothing.
     */
    static void request(final LinkId link, final String action)
    {
        final String id = link == null ? "" : link.toString();
        if (action.isEmpty() && id.equals(watching))
        {
            return;
        }
        watching = id;
        PacketDistributor.sendToServer(new LedgerPageRequestPayload(id, action));
    }

    /** The last copy of {@code link} the server sent, or null. */
    static PageSnapshot cached(final LinkId link)
    {
        return CACHE.get(link.toString());
    }

    /** A Critical alert arrived: a toast when the option is on (Phase 4 part 2). */
    public static void onToast(final com.aexm.colonynations.ledger.net.LedgerToastPayload payload)
    {
        if (LedgerClientConfig.toasts())
        {
            Minecraft.getInstance().getToasts().addToast(new LedgerToast(payload.text()));
        }
    }

    /** What is new per chapter (Phase 5 part 3), as the server last sent it; all 0 until then. */
    private static com.aexm.colonynations.ledger.net.LedgerUnreadPayload unread = new com.aexm.colonynations.ledger.net.LedgerUnreadPayload(List.of());

    static int unread(final Chapter c)
    {
        return unread.of(c);
    }

    public static void onUnread(final com.aexm.colonynations.ledger.net.LedgerUnreadPayload payload)
    {
        unread = payload;
        if (Minecraft.getInstance().screen instanceof BOScreen s && s.getWindow() instanceof WindowLedger w)
        {
            w.onUnread();
        }
    }

    public static void onPage(final LedgerPagePayload payload)
    {
        if (payload.found())
        {
            MISSING.remove(payload.link());
            CACHE.put(payload.link(), payload.page());
        }
        else
        {
            MISSING.add(payload.link());
            CACHE.remove(payload.link());
            if (payload.link().equals(watching))
            {
                watching = "";
            }
        }
        if (Minecraft.getInstance().screen instanceof BOScreen s && s.getWindow() instanceof WindowLedger w)
        {
            w.onPage(LinkId.parse(payload.link()));
        }
    }

    /** The book closed: send its place to the world save (the server also stops sending pages). */
    static void save(final History h)
    {
        watching = "";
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
