package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.faction.FactionDirectory;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.book.SearchIndex;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.settlement.Settlement;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ledger Phase 5 part 2 (docs/ledger/design.md section 20): the Index chapter. An A-Z index and a search over what this
 * player may see: the chapters, the own faction and its settlements, every faction the Faction panel lists for the
 * player (its name; its leader and settlements only once met, as the panel shows them) and the Codex articles. Names
 * are matched as the world stores them; translated titles by their id's words (D-L43: the server cannot translate).
 * Built for each request, never cached, so it never lists more than the panel would.
 */
public final class IndexPages
{
    public static final String MODULE = "index";
    public static final String LETTER = "letter";
    public static final String SEARCH = SearchIndex.SEARCH_PAGE;
    /** The letter page's entity for entries that do not start with A to Z. */
    public static final String OTHER = "0";

    private IndexPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.INDEX, LinkId.COVER, null, MODULE, IndexPages::cover));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.INDEX, LETTER, LinkId.COVER, MODULE, IndexPages::letter));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.INDEX, SEARCH, LinkId.COVER, MODULE, IndexPages::search));
    }

    // ------------------------------------------------------------------------------------------------ entries

    /** The viewer's index: each entry with the text the book shows for it. */
    public static Map<SearchIndex.Entry, Component> entries(final LedgerContext c)
    {
        final Map<SearchIndex.Entry, Component> out = new LinkedHashMap<>();
        for (final Chapter ch : Chapter.values())
        {
            if (ch != Chapter.INDEX)
            {
                add(out, ch.id(), ch, LinkId.cover(ch).toString(), Component.translatable("colonynations.ledger.chapter." + ch.id()));
            }
        }
        if (c.state() != null)
        {
            final Nation own = c.own();
            if (own != null)
            {
                final Component name = com.aexm.colonynations.core.DiplomacyService.name(own);
                add(out, own.name, Chapter.REALM, LinkId.cover(Chapter.REALM).toString(), name);
                for (final Settlement s : Factions.holdings(c.state(), own))
                {
                    add(out, s.name, Chapter.REALM, new LinkId(Chapter.REALM, "settlements", null).toString(),
                        Component.translatable("colonynations.ledger.index.settlement_of", Component.literal(s.name), name));
                }
            }
            for (final Nation n : FactionDirectory.visible(c.state(), c.uuid()))
            {
                final String link = FactionPages.link(Chapter.DIPLOMACY, "faction", n.id);
                if (link == null)
                {
                    continue;
                }
                final Component name = com.aexm.colonynations.core.DiplomacyService.name(n);
                add(out, n.name, Chapter.DIPLOMACY, link, name);
                if (FactionDirectory.insight(c.state(), n, c.uuid()) < Diplomacy.MET)
                {
                    continue;
                }
                if (n.isAi() && n.leaderName != null)
                {
                    add(out, n.leaderName, Chapter.DIPLOMACY, link,
                        Component.translatable("colonynations.ledger.index.leader_of", Component.literal(n.leaderName), name));
                }
                final String places = FactionPages.link(Chapter.DIPLOMACY, "settlements", n.id);
                for (final Settlement s : Factions.holdings(c.state(), n))
                {
                    add(out, s.name, Chapter.DIPLOMACY, places == null ? link : places,
                        Component.translatable("colonynations.ledger.index.settlement_of", Component.literal(s.name), name));
                }
            }
        }
        final Content content = c.service() == null ? null : c.service().content();
        if (content != null)
        {
            for (final GovernmentDef g : CodexPages.governmentsWithSources(content))
            {
                add(out, words(g.id) + " government", Chapter.CODEX, CodexPages.link(CodexPages.GOVERNMENT, g.id),
                    Component.translatable("colonynations.ledger.index.codex_government", Component.translatable("colonynations.government." + g.id)));
            }
            for (final TraditionDef t : CodexPages.faithsWithSources(content))
            {
                add(out, words(t.id) + " faith", Chapter.CODEX, CodexPages.link(CodexPages.FAITH, t.id),
                    Component.translatable("colonynations.ledger.index.codex_faith", Component.translatable(t.name)));
            }
        }
        return out;
    }

    private static String words(final String id)
    {
        return id == null ? "" : id.replace('_', ' ');
    }

    private static void add(final Map<SearchIndex.Entry, Component> out, final String words, final Chapter chapter, final String link, final Component show)
    {
        if (link == null || SearchIndex.normalize(words).isEmpty())
        {
            return;
        }
        out.putIfAbsent(new SearchIndex.Entry(words, chapter, link, ""), show);
    }

    // ------------------------------------------------------------------------------------------------ pages

    static PageSnapshot cover(final LedgerContext c)
    {
        final Map<SearchIndex.Entry, Component> all = entries(c);
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.index.intro")));
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.index.how"), LedgerBlock.MUTED));
        for (final Map.Entry<String, List<SearchIndex.Entry>> e : SearchIndex.byLetter(all.keySet()).entrySet())
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.index.letter_row", e.getKey(), String.valueOf(e.getValue().size())),
                new LinkId(Chapter.INDEX, LETTER, entity(e.getKey())).toString()));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.index"), out);
    }

    /** The letter page's entity: "a" to "z", or {@link #OTHER} for "#". */
    public static String entity(final String letter)
    {
        return "#".equals(letter) ? OTHER : letter.toLowerCase(Locale.ROOT);
    }

    static PageSnapshot letter(final LedgerContext c)
    {
        final String e = c.link().entity();
        final String letter = OTHER.equals(e) ? "#" : e.toUpperCase(Locale.ROOT);
        final Map<SearchIndex.Entry, Component> all = entries(c);
        final List<LedgerBlock> out = new ArrayList<>();
        final List<SearchIndex.Entry> list = SearchIndex.byLetter(all.keySet()).getOrDefault(letter, List.of());
        for (final SearchIndex.Entry entry : list)
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.index.row", all.get(entry),
                Component.translatable("colonynations.ledger.chapter." + entry.chapter().id())), entry.link()));
        }
        if (list.isEmpty())
        {
            out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.index.letter_empty")));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.index.letter_title", letter), out);
    }

    static PageSnapshot search(final LedgerContext c)
    {
        final String query = SearchIndex.fromEntity(c.link().entity());
        final Map<SearchIndex.Entry, Component> all = entries(c);
        final List<SearchIndex.Entry> found = SearchIndex.search(all.keySet(), query);
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.styled(Component.translatable(found.size() >= SearchIndex.MAX_RESULTS ? "colonynations.ledger.index.found_max"
            : "colonynations.ledger.index.found", String.valueOf(found.size())), LedgerBlock.MUTED));
        Chapter last = null;
        for (final SearchIndex.Entry entry : found)
        {
            if (entry.chapter() != last)
            {
                last = entry.chapter();
                out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.chapter." + last.id()), LedgerBlock.HEADER));
            }
            out.add(LedgerBlock.link(all.get(entry), entry.link()));
        }
        if (found.isEmpty())
        {
            out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.index.nothing")));
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.index.browse"), LinkId.cover(Chapter.INDEX).toString()));
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.index.search_title", query), out);
    }
}
