package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.ProjectService;
import com.aexm.colonynations.core.ReligionViews;
import com.aexm.colonynations.core.TradeService;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.network.NationsViewPayload;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Ledger Phase 3b (docs/ledger/design.md section 13): VII. Economy's trade and projects pages and VIII. Faith. Like the
 * Government pages of {@link TownHallPages}, each page is a Town Hall bookmark page asked through the same server entry
 * and checks as that window ({@code DiplomacyService.view}): Faith is the Religion bookmark, the trade and projects
 * pages are the Nations bookmark's trade board, markets, contracts and projects. A bookmark button that opens one of
 * these pages becomes a Ledger link; a button the bookmark's own code runs as an action stays an action (re-checked
 * there); any other button (a page the book does not have yet) shows as plain text, so no button does nothing.
 */
public final class BookmarkPages
{
    public static final String MODULE = "bookmarks";

    /**
     * One bookmark page in the book: the Ledger chapter and page, and the bookmark request it shows. With
     * {@code entity}, the request is {@code request + ":" + entity} and the Ledger link carries that entity.
     */
    record Route(Chapter chapter, String page, String request, boolean entity)
    {
        String requestFor(final String e)
        {
            return entity ? request + ":" + (e == null ? "" : e) : request;
        }

        /** The Ledger link for a bookmark request, or null when this route does not show it. */
        String linkFor(final String action)
        {
            if (!entity)
            {
                return action.equals(request) ? FactionPages.link(chapter, page, "") : null;
            }
            if (!action.startsWith(request + ":"))
            {
                return null;
            }
            final String e = action.substring(request.length() + 1);
            return e.isEmpty() ? null : FactionPages.link(chapter, page, e);
        }
    }

    /** Faith: the Religion bookmark (Factions module 07, docs/religion/design.md section 24). */
    static final List<Route> FAITH = List.of(
        new Route(Chapter.FAITH, LinkId.COVER, "rel:overview", false),
        new Route(Chapter.FAITH, "composition", "rel:composition", false),
        new Route(Chapter.FAITH, "customs", "rel:customs", false),
        new Route(Chapter.FAITH, "clergy", "rel:clergy", false),
        new Route(Chapter.FAITH, "policy", "rel:policy", false),
        new Route(Chapter.FAITH, "reform", "rel:reform", false),
        new Route(Chapter.FAITH, "codex", "rel:codex", false));

    /** Economy: the Nations bookmark's trade board, markets, contracts and projects (Factions core and module 06). */
    static final List<Route> NATIONS = List.of(
        new Route(Chapter.ECONOMY, "trade", "board", false),
        new Route(Chapter.ECONOMY, "market", "market", true),
        new Route(Chapter.ECONOMY, "contracts", "contracts", true),
        new Route(Chapter.ECONOMY, "cancel", "confirmcancel", true),
        new Route(Chapter.ECONOMY, "projects", "pboard", false),
        new Route(Chapter.ECONOMY, "project", "pview", true),
        new Route(Chapter.ECONOMY, "plan", "projects", true),
        new Route(Chapter.ECONOMY, "leave", "pconfirmleave", true),
        // A nation's page in the Nations bookmark is the faction's Talks page of IV. Diplomacy ("back to the nation").
        new Route(Chapter.DIPLOMACY, "talks", "nation", true));

    /** The Religion bookmark's actions: choosing a policy and converting. Its other requests only open pages. */
    static boolean faithAction(final String action)
    {
        return ReligionViews.isAction(action) && (action.startsWith("rel:setpolicy:") || action.startsWith("rel:convert:"));
    }

    /** The Nations bookmark's trade and project actions (buy, sell, barter, contract, cancel; propose, fund, accept, decline, leave, draw). */
    static boolean nationsAction(final String action)
    {
        return TradeService.isAction(action) || ProjectService.isAction(action);
    }

    private BookmarkPages()
    {
    }

    public static void register()
    {
        for (final Route r : FAITH)
        {
            LedgerApi.registerPage(new LedgerApi.PageDef(r.chapter(), r.page(), r.page().equals(LinkId.COVER) ? null : LinkId.COVER, MODULE,
                c -> page(c, r, FAITH, BookmarkPages::faithAction, r.page().equals(LinkId.COVER))));
        }
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.ECONOMY, LinkId.COVER, null, MODULE, BookmarkPages::economy));
        for (final Route r : NATIONS)
        {
            if (r.chapter() == Chapter.ECONOMY)
            {
                LedgerApi.registerPage(new LedgerApi.PageDef(r.chapter(), r.page(), LinkId.COVER, MODULE,
                    c -> page(c, r, NATIONS, BookmarkPages::nationsAction, false)));
            }
        }
    }

    /** The Ledger link a bookmark button opens, or null. */
    static String linkFor(final List<Route> routes, final String action)
    {
        if (action == null || action.isEmpty())
        {
            return null;
        }
        for (final Route r : routes)
        {
            final String link = r.linkFor(action);
            if (link != null)
            {
                return link;
            }
        }
        return null;
    }

    /** The bookmark rows as Ledger blocks: links, the bookmark's actions, and plain text for every other button. */
    static void rows(final List<LedgerBlock> out, final List<NationsViewPayload.Row> rows, final List<Route> routes, final Predicate<String> isAction)
    {
        final List<NationsViewPayload.Row> kept = new ArrayList<>(rows.size());
        for (final NationsViewPayload.Row r : rows)
        {
            if (r.hasButton() && linkFor(routes, r.action()) == null && !isAction.test(r.action()))
            {
                // A page the book does not show (events, the Nations ledger, another bookmark): keep the line, drop the button.
                kept.add(NationsViewPayload.Row.line(r.text(), r.style()));
            }
            else
            {
                kept.add(r);
            }
        }
        FactionPages.rows(out, kept, a -> linkFor(routes, a));
    }

    static PageSnapshot page(final LedgerContext c, final Route route, final List<Route> routes, final Predicate<String> isAction, final boolean menu)
    {
        final Component chapterTitle = Component.translatable("colonynations.ledger.chapter." + c.link().chapter().id());
        final IColony colony = TownHallPages.colony(c);
        if (colony == null)
        {
            return new PageSnapshot(chapterTitle, List.of(LedgerBlock.text(Component.translatable(c.own() == null
                ? "colonynations.ledger.realm.no_faction" : "colonynations.ledger.townhall.no_colony"))));
        }
        // Only the bookmark's own actions run; any other request through this page is ignored and the page is shown.
        final String request = c.acting() && isAction.test(c.action()) ? c.action() : route.requestFor(c.link().entity());
        final NationsViewPayload v = c.service().diplomacy().view(c.player(), colony.getID(), colony.getDimension().location(), request);
        if (v == null)
        {
            return new PageSnapshot(chapterTitle, List.of(LedgerBlock.text(Component.translatable("colonynations.ledger.townhall.no_colony"))));
        }
        final List<LedgerBlock> out = new ArrayList<>();
        if (menu)
        {
            // The bookmark's menu, as links, on the chapter's cover.
            rows(out, v.left(), routes, isAction);
        }
        rows(out, v.right(), routes, isAction);
        final Component title = v.rightTitle().getString().isEmpty() ? chapterTitle : v.rightTitle();
        return new PageSnapshot(title, out, v.status());
    }

    // ------------------------------------------------------------------------------------------------ VII. Economy

    /** Economy's cover: the Treasury and Markets (Government bookmark), the faction's economy, the trade board and projects. */
    static PageSnapshot economy(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        if (c.own() == null)
        {
            out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.realm.no_faction")));
            return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.economy"), out);
        }
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.economy.treasury"), new LinkId(Chapter.ECONOMY, "treasury", "").toString()));
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.economy.markets"), new LinkId(Chapter.ECONOMY, "markets", "").toString()));
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.economy.faction"), new LinkId(Chapter.REALM, "economy", "").toString()));
        if (TradeService.enabled() && NationsConfig.loaded())
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.economy.trade"), new LinkId(Chapter.ECONOMY, "trade", "").toString()));
        }
        if (ProjectService.enabled())
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.economy.projects"), new LinkId(Chapter.ECONOMY, "projects", "").toString()));
        }
        if (TownHallPages.colony(c) == null)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.townhall.no_colony"), LedgerBlock.MUTED));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.economy"), out);
    }
}
