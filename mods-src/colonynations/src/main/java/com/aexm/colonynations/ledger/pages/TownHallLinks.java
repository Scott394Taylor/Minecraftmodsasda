package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.core.GovernmentService;
import com.aexm.colonynations.core.OutpostWindow;
import com.aexm.colonynations.core.ProjectService;
import com.aexm.colonynations.core.ReligionViews;
import com.aexm.colonynations.core.TradeService;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerConfig;
import com.aexm.colonynations.network.NationsViewPayload;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Ledger Phase 3c part 1 (docs/ledger/design.md section 14, spec 09 section 7): the Town Hall's Nations, Government,
 * Religion and Outpost bookmarks link to their chapters. While the Ledger is on, every page such a bookmark window gets
 * from the server starts with one row whose button opens the same page in the book (or the chapter's cover when the
 * book has no such page); the window opens the book on the client (action prefix {@link #PREFIX}). Only the window's
 * own request path adds the row ({@code DiplomacyService#handle}); the book's pages, built through
 * {@code DiplomacyService#view}, never carry it.
 */
public final class TownHallLinks
{
    /** A bookmark button that opens the book at the link after the prefix (handled by the window on the client). */
    public static final String PREFIX = "book:";

    private TownHallLinks()
    {
    }

    /** The Ledger link for the page a bookmark request shows: the matching page, else its chapter's cover. */
    public static String linkFor(final String request)
    {
        final String r = request == null ? "" : request;
        if (GovernmentService.isAction(r))
        {
            final String link = TownHallPages.linkFor(r);
            return link != null ? link : LinkId.cover(Chapter.GOVERNMENT).toString();
        }
        if (ReligionViews.isAction(r))
        {
            final String link = BookmarkPages.linkFor(BookmarkPages.FAITH, r);
            return link != null ? link : LinkId.cover(Chapter.FAITH).toString();
        }
        if (OutpostWindow.isAction(r))
        {
            return new LinkId(Chapter.SETTLEMENTS, "outposts", "").toString();
        }
        if (TradeService.isAction(r))
        {
            return new LinkId(Chapter.ECONOMY, "trade", "").toString();
        }
        if (ProjectService.isAction(r))
        {
            return new LinkId(Chapter.ECONOMY, "projects", "").toString();
        }
        final String link = BookmarkPages.linkFor(BookmarkPages.NATIONS, r);
        return link != null ? link : LinkId.cover(Chapter.DIPLOMACY).toString();
    }

    /** The view with the book row first in its left column, while the Ledger is on; else the view itself. */
    public static NationsViewPayload decorate(final NationsViewPayload view, final String request)
    {
        if (view == null || !LedgerConfig.enabled())
        {
            return view;
        }
        final List<NationsViewPayload.Row> left = new ArrayList<>(view.left().size() + 1);
        left.add(new NationsViewPayload.Row(Component.translatable("colonynations.ledger.townhall.open_in_book"), PREFIX + linkFor(request),
            Component.translatable("colonynations.ledger.townhall.book_button"), NationsViewPayload.PLAIN));
        left.addAll(view.left());
        final List<NationsViewPayload.Row> cut = left.size() <= NationsViewPayload.MAX_ROWS ? left : left.subList(0, NationsViewPayload.MAX_ROWS);
        return new NationsViewPayload(view.colonyId(), view.leftTitle(), List.copyOf(cut), view.rightTitle(), view.right(), view.status());
    }
}
