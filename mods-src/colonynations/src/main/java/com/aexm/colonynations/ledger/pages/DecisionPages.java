package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.EventService;
import com.aexm.colonynations.event.Events;
import com.aexm.colonynations.event.GameEvent;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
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

    /** One open decision as Today shows it. */
    record Item(Urgency.Pending pending, Component title, String link)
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
                    byId.put(p.id(), new Item(p, Component.translatable(Events.titleKey(e.type)), link));
                }
            }
        }
        if (NationsConfig.government() && own.gov != null && own.gov.event != null)
        {
            final double left = own.gov.eventUntil < 0 ? -1 : Math.max(0, own.gov.eventUntil - c.day());
            final Urgency.Pending p = new Urgency.Pending("gov:" + own.gov.event, Alert.Priority.DECISION, left, 0);
            queue.add(p);
            byId.put(p.id(), new Item(p, Component.translatable("colonynations.gov_event." + own.gov.event + ".title"),
                new LinkId(Chapter.GOVERNMENT, "events", "").toString()));
        }
        final List<Item> out = new ArrayList<>(queue.size());
        for (final Urgency.Pending p : Urgency.order(queue))
        {
            out.add(byId.get(p.id()));
        }
        return out;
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
        final List<Item> items = pending(c);
        if (items.isEmpty())
        {
            return;
        }
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.decisions.header", items.size()), new LinkId(Chapter.TODAY, LIST, "").toString()));
        for (int k = 0; k < items.size() && k < TODAY_DECISIONS; k++)
        {
            out.add(row(items.get(k)));
        }
        if (items.size() > TODAY_DECISIONS)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.decisions.more", items.size() - TODAY_DECISIONS), LedgerBlock.MUTED));
        }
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
            out.add(row(i));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.decisions.title"), out);
    }
}
