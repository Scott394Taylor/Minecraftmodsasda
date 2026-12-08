package com.aexm.colonynations.ledger.pages;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.GovernmentDef;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.ledger.api.LedgerApi;
import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.LedgerContext;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Ledger Phase 5 part 1 (docs/ledger/design.md section 19): XII. Codex. Articles are built from the modules' own data
 * and texts (Rule 1: the Ledger adds no historical claim of its own): one per government form (model, period, ruler,
 * strengths and weaknesses, institutions with their source labels) and one per religious tradition (its Codex note).
 * Every article ends with its sources: the anchor of the module's Historical Basis section and, for institutions, the
 * source labels (S1, S2, ...) in that section ({@link #sources}); an article without one is not shown (D-L42).
 */
public final class CodexPages
{
    public static final String MODULE = "codex";
    public static final String GOVERNMENTS = "governments";
    public static final String GOVERNMENT = "government";
    public static final String FAITHS = "faiths";
    public static final String FAITH = "faith";

    private CodexPages()
    {
    }

    public static void register()
    {
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.CODEX, LinkId.COVER, null, MODULE, CodexPages::cover));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.CODEX, GOVERNMENTS, LinkId.COVER, MODULE, CodexPages::governments));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.CODEX, GOVERNMENT, GOVERNMENTS, MODULE, CodexPages::government));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.CODEX, FAITHS, LinkId.COVER, MODULE, CodexPages::faiths));
        LedgerApi.registerPage(new LedgerApi.PageDef(Chapter.CODEX, FAITH, FAITHS, MODULE, CodexPages::faith));
    }

    static String link(final String page, final String entity)
    {
        return FactionPages.link(Chapter.CODEX, page, entity);
    }

    private static Content content(final LedgerContext c)
    {
        return c.service() == null ? null : c.service().content();
    }

    static PageSnapshot cover(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.codex.intro")));
        final Content content = content(c);
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.codex.governments", content == null ? 0 : governmentsWithSources(content).size()),
            new LinkId(Chapter.CODEX, GOVERNMENTS, "").toString()));
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.codex.faiths", content == null ? 0 : faithsWithSources(content).size()),
            new LinkId(Chapter.CODEX, FAITHS, "").toString()));
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.codex.rule"), LedgerBlock.MUTED));
        return new PageSnapshot(Component.translatable("colonynations.ledger.chapter.codex"), out);
    }

    // ------------------------------------------------------------------------------------------------ governments

    /** The government forms that have a Historical Basis anchor, sorted by their id (the client sorts names). */
    static List<GovernmentDef> governmentsWithSources(final Content content)
    {
        final List<GovernmentDef> out = new ArrayList<>();
        for (final GovernmentDef g : content.governments.values())
        {
            if (g.basis != null && !g.basis.isEmpty())
            {
                out.add(g);
            }
        }
        out.sort(Comparator.comparing(g -> g.id));
        return out;
    }

    static PageSnapshot governments(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        final Content content = content(c);
        if (content != null)
        {
            for (final GovernmentDef g : governmentsWithSources(content))
            {
                out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.codex.government_row", Component.translatable("colonynations.government." + g.id),
                    Component.translatable("colonynations.government." + g.id + ".model"), Component.translatable("colonynations.government." + g.id + ".period")),
                    link(GOVERNMENT, g.id)));
            }
        }
        return new PageSnapshot(Component.translatable("colonynations.ledger.codex.governments_title"), out);
    }

    /** A government article's source ids: its Historical Basis anchor, then each institution's source label. */
    public static List<String> sources(final GovernmentDef g)
    {
        final List<String> out = new ArrayList<>();
        if (g.basis != null && !g.basis.isEmpty())
        {
            out.add(g.basis);
            for (final GovernmentDef.Institution i : g.institutions)
            {
                if (i.source != null && !i.source.isEmpty() && !out.contains(g.basis + " " + i.source))
                {
                    out.add(g.basis + " " + i.source);
                }
            }
        }
        return out;
    }

    static PageSnapshot government(final LedgerContext c)
    {
        final Content content = content(c);
        final GovernmentDef g = content == null ? null : content.governments.get(c.link().entity());
        if (g == null || sources(g).isEmpty())
        {
            return new PageSnapshot(Component.translatable("colonynations.ledger.codex.governments_title"),
                List.of(LedgerBlock.text(Component.translatable("colonynations.ledger.codex.missing"))));
        }
        final String base = "colonynations.government." + g.id;
        final List<LedgerBlock> out = new ArrayList<>();
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.codex.model", Component.translatable(base + ".model"),
            Component.translatable(base + ".period")), LedgerBlock.HEADER));
        out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.codex.ruler", Component.translatable(base + ".ruler"))));
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.codex.strengths", Component.translatable(base + ".strengths")), LedgerBlock.GOOD));
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.codex.weaknesses", Component.translatable(base + ".weaknesses")), LedgerBlock.WARN));
        if (!g.institutions.isEmpty())
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.codex.institutions"), LedgerBlock.HEADER));
            for (final GovernmentDef.Institution i : g.institutions)
            {
                final String k = "colonynations.institution." + g.id + "." + i.id;
                out.add(LedgerBlock.text(Component.translatable("colonynations.ledger.codex.institution", Component.translatable(k), Component.translatable(k + ".desc"),
                    i.source == null ? "-" : i.source)));
            }
        }
        sourcesBlock(out, sources(g), "docs/government/historical-basis.md");
        // The player's own government: its pages in the Government chapter.
        if (c.own() != null && g.id.equals(c.own().government))
        {
            out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.codex.yours"), new LinkId(Chapter.GOVERNMENT, "basis", "").toString()));
        }
        return new PageSnapshot(Component.translatable(base), out);
    }

    // ------------------------------------------------------------------------------------------------ faiths

    static List<TraditionDef> faithsWithSources(final Content content)
    {
        final List<TraditionDef> out = new ArrayList<>();
        for (final TraditionDef t : content.traditions.values())
        {
            if (t.basis != null && !t.basis.isEmpty() && t.name != null && t.codex != null)
            {
                out.add(t);
            }
        }
        out.sort(Comparator.comparing(t -> t.id));
        return out;
    }

    static PageSnapshot faiths(final LedgerContext c)
    {
        final List<LedgerBlock> out = new ArrayList<>();
        final Content content = content(c);
        if (content != null)
        {
            for (final TraditionDef t : faithsWithSources(content))
            {
                out.add(LedgerBlock.link(Component.translatable(t.name), link(FAITH, t.id)));
            }
        }
        out.add(LedgerBlock.link(Component.translatable("colonynations.ledger.codex.faith_codex"), new LinkId(Chapter.FAITH, "codex", "").toString()));
        return new PageSnapshot(Component.translatable("colonynations.ledger.codex.faiths_title"), out);
    }

    static PageSnapshot faith(final LedgerContext c)
    {
        final Content content = content(c);
        final TraditionDef t = content == null ? null : content.traditions.get(c.link().entity());
        if (t == null || !faithsWithSources(content).contains(t))
        {
            return new PageSnapshot(Component.translatable("colonynations.ledger.codex.faiths_title"),
                List.of(LedgerBlock.text(Component.translatable("colonynations.ledger.codex.missing"))));
        }
        final List<LedgerBlock> out = new ArrayList<>();
        if (t.generic != null)
        {
            out.add(LedgerBlock.styled(Component.translatable(t.generic), LedgerBlock.HEADER));
        }
        out.add(LedgerBlock.text(Component.translatable(t.codex)));
        if (t.type != null)
        {
            out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.codex.faith_type", Component.translatable("colonynations.religion.type." + t.type)), LedgerBlock.MUTED));
        }
        sourcesBlock(out, List.of(t.basis), "docs/religion/historical-basis.md");
        return new PageSnapshot(Component.translatable(t.name), out);
    }

    // ------------------------------------------------------------------------------------------------ sources

    private static void sourcesBlock(final List<LedgerBlock> out, final List<String> ids, final String doc)
    {
        out.add(LedgerBlock.styled(Component.translatable("colonynations.ledger.codex.sources", String.join(", ", ids), doc), LedgerBlock.MUTED));
    }

    /** Every built-in article's sources, by link (the GameTest checks none is empty, Rule 1). */
    public static Map<String, List<String>> allSources(final Content content)
    {
        final Map<String, List<String>> out = new java.util.LinkedHashMap<>();
        for (final GovernmentDef g : governmentsWithSources(content))
        {
            out.put(link(GOVERNMENT, g.id), sources(g));
        }
        for (final TraditionDef t : faithsWithSources(content))
        {
            out.put(link(FAITH, t.id), List.of(t.basis));
        }
        return out;
    }
}
