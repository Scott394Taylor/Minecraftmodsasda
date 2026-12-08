package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.core.FactionPanelService;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.FactionDetailViewPayload;
import com.aexm.colonynations.network.FactionListViewPayload;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.war.Wars;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Ledger's first chapters (Phase 2; docs/ledger/design.md section 11): Today (first version), I. Realm and
 * IV. Diplomacy. Realm and Diplomacy are built from the Faction panel's own server code ({@link FactionPanelService}),
 * so they show the same facts and keep its discovery rule: a faction the player has not met is never named, and a
 * faction only heard of shows only what the panel shows. Panel buttons keep working: an action is run by the panel's
 * code on the server, a tab change becomes a link to the matching page.
 */
public final class FactionPages
{
    public static final String MODULE = "factions";

    /** Realm pages: the own faction's panel tabs. Page id = panel tab, the cover shows the overview. */
    static final List<String> REALM_TABS = List.of("settlements", "statistics", "economy", "relations", "members");
    /** Diplomacy pages about one faction (entity = faction id): page id -> panel tab. */
    static final Map<String, String> FACTION_PAGES = Map.of(
        "faction", "overview", "relations", "relations", "talks", "diplomacy",
        "settlements", "settlements", "statistics", "statistics", "economy", "economy");
    /** The overhaul's page about a faction's leader, Reliability and grievances (spec 10; overhaul/ledger/LeaderPage). */
    static final String LEADER_PAGE = "leader";
    static final List<String> FACTION_ORDER = List.of("faction", "relations", "talks", "settlements", "statistics", "economy");

    private FactionPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.TODAY, LinkId.COVER, null, MODULE, FactionPages::today));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.REALM, LinkId.COVER, null, MODULE, c -> realm(c, "overview")));
        for (final String tab : REALM_TABS)
        {
            LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.REALM, tab, LinkId.COVER, MODULE, c -> realm(c, tab)));
        }
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.DIPLOMACY, LinkId.COVER, null, MODULE, FactionPages::diplomacy));
        for (final String page : FACTION_ORDER)
        {
            LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.DIPLOMACY, page, LinkId.COVER, MODULE, c -> faction(c, page)));
        }
    }

    // ------------------------------------------------------------------------------------------------ Today

    /** Today, first version: the realm day, the player's faction at a glance, its wars, and where to go next. */
    static PageSnapshot today(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.today.day", String.valueOf(c.day())), LedgerBlock.HEADER));
        // Phase 4: the player's alerts first (spec 09 section 4.1: "All alerts appear on Today").
        TrackPages.today(c, out);
        DecisionPages.today(c, out);
        final Nation own = c.own();
        if (own == null)
        {
            out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.realm.no_faction")));
        }
        else
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.today.faction",
                com.aexm.colonynations.core.DiplomacyService.name(own), String.valueOf(Factions.holdings(c.state(), own).size()),
                String.valueOf(Math.max(1, own.members.size()))), LinkId.cover(Chapter.REALM).toString()));
            final int wars = Wars.wars(c.state(), own.id).size();
            out.add(LedgerBlock.styled(Component.translatable(wars == 0 ? "colonynations.ledger.today.peace" : "colonynations.ledger.today.wars",
                String.valueOf(wars)), wars == 0 ? LedgerBlock.GOOD : LedgerBlock.WARN));
        }
        final int known = com.aexm.colonynations.faction.FactionDirectory.visible(c.state(), c.uuid()).size();
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.today.known", String.valueOf(known)), LinkId.cover(Chapter.DIPLOMACY).toString()));
        TrackPages.latest(c, out);
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.today.later"), LedgerBlock.MUTED));
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.contents"), LinkId.CONTENTS.toString()));
        return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.today"), out);
    }

    // ------------------------------------------------------------------------------------------------ I. Realm

    static PageSnapshot realm(final LedgerContext c, final String tab)
    {
        final Nation own = Factions.factionOf(c.state(), c.uuid());
        if (own == null)
        {
            return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.realm"),
                List.of(LedgerBlock.text(Component.translatable("colonynations.ledger.realm.no_faction"))));
        }
        final FactionDetailViewPayload d = c.service().panel().detail(c.uuid(), c.player(), own.id, c.acting() ? c.action() : tab);
        final List<LedgerBlock> out = new ArrayList<>();
        if ("overview".equals(tab))
        {
            for (final String t : REALM_TABS)
            {
                if (!com.aexm.colonynations.core.FactionPanelService.ownTabs().contains(t))
                {
                    continue; // single-player audit SP-1: no Members page while factions.multiplayer is off
                }
                out.add(LedgerBlock.link(Component.translatable("colonynations.panel.tab." + t), new LinkId(Chapter.REALM, t, null).toString()));
            }
        }
        rows(out, d.rows(), (action) -> {
            if ("overview".equals(action))
            {
                return LinkId.cover(Chapter.REALM).toString();
            }
            if (com.aexm.colonynations.core.CoreViews.TAB.equals(action))
            {
                // The capital's row opens the capital page (Capitals, with its Core Buildings), in II. Settlements.
                return new LinkId(Chapter.SETTLEMENTS, TownHallPages.CAPITAL, null).toString();
            }
            return REALM_TABS.contains(action) ? new LinkId(Chapter.REALM, action, null).toString() : null;
        });
        return new PageSnapshot(d.title(), settlementLinks(out), d.status());
    }

    // ------------------------------------------------------------------------------------------------ IV. Diplomacy

    /** The factions the player knows, each a link to its page. */
    static PageSnapshot diplomacy(final LedgerContext c)
    {
        final FactionListViewPayload list = c.service().panel().list(c.uuid());
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.styled(list.status().copy(), LedgerBlock.MUTED));
        for (final FactionListViewPayload.Card card : list.cards())
        {
            if (card.id().equals(list.ownId()))
            {
                continue;
            }
            final Component text = card.name().copy().append(Component.literal("\n"))
                .append(card.leader().copy().withStyle(ChatFormatting.DARK_GRAY)).append(Component.literal("\n")).append(card.relation().copy());
            final String link = link(Chapter.DIPLOMACY, "faction", card.id());
            out.add(link == null ? LedgerBlock.text(text) : LedgerBlock.link(text, link));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.diplomacy"), out);
    }

    /** One faction, one panel tab. An unknown or unmet id gets the panel's own refusal, which names nothing. */
    static PageSnapshot faction(final LedgerContext c, final String page)
    {
        final String id = c.link().entity();
        final String tab = FACTION_PAGES.getOrDefault(page, "overview");
        final FactionDetailViewPayload d = c.service().panel().detail(c.uuid(), c.player(), id, c.acting() ? c.action() : tab);
        final List<LedgerBlock> out = new ArrayList<>();
        if ("faction".equals(page) && !d.tabs().isEmpty())
        {
            for (final String p : FACTION_ORDER)
            {
                final String t = FACTION_PAGES.get(p);
                if (!"faction".equals(p) && d.tabs().contains(t))
                {
                    final String link = link(Chapter.DIPLOMACY, p, id);
                    if (link != null)
                    {
                        out.add(LedgerBlock.link(Component.translatable("colonynations.panel.tab." + t), link));
                    }
                }
            }
            // Phase 6: the Settlement and Diplomacy Overhaul's leader page (spec 10, module overhaul), when it is registered.
            final String leader = link(Chapter.DIPLOMACY, LEADER_PAGE, id);
            if (leader != null && LedgerApi.page(LinkId.parse(leader)) != null)
            {
                out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.diplomacy.leader_page"), leader));
            }
        }
        rows(out, d.rows(), (action) -> {
            for (final Map.Entry<String, String> e : FACTION_PAGES.entrySet())
            {
                if (e.getValue().equals(action) && d.tabs().contains(action))
                {
                    return link(Chapter.DIPLOMACY, e.getKey(), id);
                }
            }
            return null;
        });
        return new PageSnapshot(d.title(), settlementLinks(out), d.status());
    }

    /** The settlement page another module serves (spec 10's Overhaul: settlements/settlement/&lt;settlement id&gt;), if any. */
    static final String SETTLEMENT_PAGE = "settlement";

    /**
     * Phase 3c: after each settlement row of a Settlements tab (its "show on map" button carries the settlement id), a
     * link to that settlement's page, while a module serves {@link #SETTLEMENT_PAGE} in II. Settlements. Its provider
     * applies the discovery rule to the id, as the panel does.
     */
    static List<LedgerBlock> settlementLinks(final List<LedgerBlock> blocks)
    {
        if (LedgerApi.page(new LinkId(Chapter.SETTLEMENTS, SETTLEMENT_PAGE, "")) == null)
        {
            return blocks;
        }
        final List<LedgerBlock> out = new ArrayList<>(blocks.size() + 8);
        for (final LedgerBlock b : blocks)
        {
            out.add(b);
            if (b.hasAction() && b.action().startsWith("map:"))
            {
                final String link = link(Chapter.SETTLEMENTS, SETTLEMENT_PAGE, b.action().substring("map:".length()));
                if (link != null)
                {
                    out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.settlements.open"), link));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ rows

    /** A link string, or null when the id cannot be part of a link (then the row is shown without a button). */
    static String link(final Chapter chapter, final String page, final String entity)
    {
        try
        {
            return new LinkId(chapter, page, entity).toString();
        }
        catch (final IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * The panel's rows as blocks. A row whose button is a tab change becomes a link ({@code tabLink} gives the page, or
     * null for a real action); any other button stays an action the panel's code runs on the server.
     */
    static void rows(final List<LedgerBlock> out, final List<NationsViewPayload.Row> rows, final java.util.function.Function<String, String> tabLink)
    {
        for (final NationsViewPayload.Row r : rows)
        {
            final int style = switch (r.style())
            {
                case NationsViewPayload.HEADER -> LedgerBlock.HEADER;
                case NationsViewPayload.GOOD -> LedgerBlock.GOOD;
                case NationsViewPayload.WARN -> LedgerBlock.WARN;
                default -> LedgerBlock.PLAIN;
            };
            if (!r.hasButton())
            {
                out.add(LedgerBlock.styled(r.text(), style));
                continue;
            }
            final String link = tabLink.apply(r.action());
            out.add(link != null ? new LedgerBlock(r.text(), style, "", link, r.label()) : new LedgerBlock(r.text(), style, r.action(), "", r.label()));
        }
    }
}
