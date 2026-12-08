package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.EventService;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.ledger.LedgerTracking;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.api.TrackerSnapshot;
import com.aexm.colonynations.ledger.data.LedgerSavedData;
import com.aexm.colonynations.ledger.track.Trackers;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.track.Alert;
import com.aexm.colonynations.ledger.track.Urgency;
import com.aexm.colonynations.nation.Nation;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ledger Phase 4 part 2 (docs/ledger/design.md section 17): the decision queue. Today lists the faction's open
 * decisions most urgent first (D-L8, {@link Urgency}); each opens its decision card. A diplomatic event's card is the
 * Nations bookmark's event page (choices, what each would do, Choose), shown through {@link BookmarkPages} so the
 * answer runs through the same checks as the Town Hall (D-L10); the government's pending event is the Government
 * chapter's events page. Nothing here decides anything itself.
 */
public final class DecisionPages
{
    public static final String MODULE = "decisions";
    public static final String CARD = "decision";
    public static final String LIST = "decisions";
    /** Decisions listed on Today before "more". */
    static final int TODAY_DECISIONS = 5;

    /** The card: the Nations bookmark's page {@code event:<id>}; its list ("events") is the Ledger's decision list. */
    static final BookmarkPages.Route CARD_ROUTE = new BookmarkPages.Route(Chapter.TODAY, CARD, "event", true);
    static final List<BookmarkPages.Route> ROUTES = List.of(CARD_ROUTE, new BookmarkPages.Route(Chapter.TODAY, LIST, "events", false));

    /** Tracker kinds (Phase 4 part 3): a diplomatic event's deadline and the government event's. */
    public static final String EVENT = "event";
    public static final String GOV_EVENT = "govevent";
    public static final String TRACKERS = "trackers";

    /** One open decision as Today shows it, with the tracker id that pins it. */
    record Item(Urgency.Pending pending, Component title, String link, String tracker)
    {
    }

    private DecisionPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.TODAY, CARD, LinkId.COVER, MODULE,
            c -> BookmarkPages.page(c, CARD_ROUTE, ROUTES, EventService::isAction, false)));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.TODAY, LIST, LinkId.COVER, MODULE, DecisionPages::list));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.SETTINGS, TRACKERS, LinkId.COVER, MODULE, DecisionPages::trackers));
        LedgerApi.registerTracker(new LedgerApi.TrackerDef(EVENT, MODULE, DecisionPages::eventTracker));
        LedgerApi.registerTracker(new LedgerApi.TrackerDef(GOV_EVENT, MODULE, DecisionPages::govTracker));
    }

    /** The faction's open decisions, most urgent first. */
    static List<Item> pending(final LedgerContext c)
    {
        final Nation own = c.own();
        if (own == null)
        {
            return List.of();
        }
        final Map<String, Item> byId = new HashMap<>();
        final List<Urgency.Pending> queue = new ArrayList<>();
        if (EventService.enabled())
        {
            for (final GameEvent e : c.state().events)
            {
                if (e.open() && own.id.equals(e.playerNation) && e.id != null)
                {
                    final String link = FactionPages.link(Chapter.TODAY, CARD, e.id);
                    if (link == null)
                    {
                        continue;
                    }
                    final Urgency.Pending p = new Urgency.Pending("event:" + e.id, Alert.Priority.DECISION, Math.max(0, e.dueDay - c.day()), e.startDay);
                    queue.add(p);
                    byId.put(p.id(), new Item(p, Component.translatable(Events.titleKey(e.type)), link, EVENT + ":" + e.id));
                }
            }
        }
        if (NationsConfig.government() && own.gov != null && own.gov.event != null)
        {
            final double left = own.gov.eventUntil < 0 ? -1 : Math.max(0, own.gov.eventUntil - c.day());
            final Urgency.Pending p = new Urgency.Pending("gov:" + own.gov.event, Alert.Priority.DECISION, left, 0);
            queue.add(p);
            byId.put(p.id(), new Item(p, Component.translatable("colonynations.gov_event." + own.gov.event + ".title"),
                new LinkId(Chapter.GOVERNMENT, "events", "").toString(), GOV_EVENT + ":" + own.gov.event));
        }
        final List<Item> out = new ArrayList<>(queue.size());
        for (final Urgency.Pending p : Urgency.order(queue))
        {
            out.add(byId.get(p.id()));
        }
        return out;
    }

    /** One decision row and its pin button. */
    static List<LedgerBlock> rows(final LedgerContext c, final Item i)
    {
        final boolean pinned = LedgerSavedData.get(c.player().server).of(c.uuid()).trackers().pinned(i.tracker());
        return List.of(row(i), LedgerBlock.action(Component.empty(), (pinned ? LedgerTracking.UNPIN : LedgerTracking.PIN) + i.tracker(),
            Component.translatable(pinned ? "colonynations.ledger.trackers.unpin" : "colonynations.ledger.trackers.pin")));
    }

    /** One decision row: its title and time left, linking to its card. */
    static LedgerBlock row(final Item i)
    {
        final Urgency.Pending p = i.pending();
        final Component text = p.deadline()
            ? Component.translatable("colonynations.ledger.decisions.row", i.title(), String.valueOf((long) Math.ceil(p.daysLeft())))
            : Component.translatable("colonynations.ledger.decisions.row_open", i.title());
        return LedgerBlock.link(text, i.link());
    }

    /** Today's decision section, after the alerts. */
    static void today(final LedgerContext c, final List<LedgerBlock> out)
    {
        // Pinned trackers ("where you left off", spec 09 section 4.5): what they show now, each opening its page.
        final List<TrackerSnapshot> pinned = LedgerTracking.trackers(c.player());
        if (!pinned.isEmpty())
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.trackers.header", pinned.size()),
                new LinkId(Chapter.SETTINGS, TRACKERS, "").toString()));
            for (final TrackerSnapshot t : pinned)
            {
                final Component line = Component.translatable("colonynations.ledger.trackers.line", t.label(), t.countdown());
                out.add(t.link().isEmpty() ? LedgerBlock.text(line) : LedgerBlock.link(line, t.link()));
            }
        }
        final List<Item> items = pending(c);
        if (items.isEmpty())
        {
            return;
        }
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.decisions.header", items.size()), new LinkId(Chapter.TODAY, LIST, "").toString()));
        for (int k = 0; k < items.size() && k < TODAY_DECISIONS; k++)
        {
            out.addAll(rows(c, items.get(k)));
        }
        if (items.size() > TODAY_DECISIONS)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.decisions.more", items.size() - TODAY_DECISIONS), LedgerBlock.MUTED));
        }
    }

    // ------------------------------------------------------------------------------------------------ trackers

    /** A diplomatic event's deadline: progress from its start to its due day; over once answered or gone. */
    static TrackerSnapshot eventTracker(final LedgerContext c, final String id)
    {
        final GameEvent e = Events.find(c.state(), id);
        if (e == null || !e.open() || c.own() == null || !c.own().id.equals(e.playerNation))
        {
            return null;
        }
        final long span = Math.max(1, e.dueDay - e.startDay);
        final long left = Math.max(0, e.dueDay - c.day());
        return new TrackerSnapshot(Component.translatable(Events.titleKey(e.type)), 1f - (float) left / span,
            Component.translatable("colonynations.ledger.trackers.days", left), FactionPages.link(Chapter.TODAY, CARD, e.id));
    }

    /** The government's pending event (entity: the event id); over once answered or defaulted. */
    static TrackerSnapshot govTracker(final LedgerContext c, final String event)
    {
        final Nation own = c.own();
        if (own == null || own.gov == null || !event.equals(own.gov.event))
        {
            return null;
        }
        final long left = own.gov.eventUntil < 0 ? -1 : Math.max(0, own.gov.eventUntil - c.day());
        return new TrackerSnapshot(Component.translatable("colonynations.gov_event." + event + ".title"), -1,
            left < 0 ? Component.empty() : Component.translatable("colonynations.ledger.trackers.days", left),
            new LinkId(Chapter.GOVERNMENT, "events", "").toString());
    }

    /** Settings: the pinned trackers with Unpin, and where the HUD's display options are. */
    static PageSnapshot trackers(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.trackers.intro", Trackers.MAX)));
        final List<TrackerSnapshot> shown = LedgerTracking.trackers(c.player());
        final List<String> pins = LedgerSavedData.get(c.player().server).of(c.uuid()).trackers().pins();
        if (pins.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.trackers.none"), LedgerBlock.MUTED));
        }
        for (int k = 0; k < pins.size(); k++)
        {
            final Component label = k < shown.size() ? shown.get(k).label() : Component.literal(pins.get(k));
            out.add(LedgerBlock.action(label, LedgerTracking.UNPIN + pins.get(k), Component.translatable("colonynations.ledger.trackers.unpin")));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.trackers.title"), out);
    }

    /** The whole queue. */
    static PageSnapshot list(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        final List<Item> items = pending(c);
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.decisions.note"), LedgerBlock.MUTED));
        if (items.isEmpty())
        {
            out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.decisions.none")));
        }
        for (final Item i : items)
        {
            out.addAll(rows(c, i));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.decisions.title"), out);
    }
}
