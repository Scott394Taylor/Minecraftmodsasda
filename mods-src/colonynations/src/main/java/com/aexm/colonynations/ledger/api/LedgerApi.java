package com.aexm.colonynations.ledger.api;

import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.LinkId;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * The Realm Ledger's registry, API version {@link #VERSION} (docs/ledger/design.md section 3). A module adds pages to
 * the book's chapters by registering a {@link PageDef} once (at mod construction or common setup); the book then asks
 * its provider on the server whenever a player opens or watches one of its links. Pages are data: a provider returns a
 * {@link PageSnapshot} of {@link LedgerBlock}s, so a new page needs no client code.
 * <p>
 * Version 1 (Ledger Phase 2) has pages only. The chapters are the book's fixed table of contents ({@link Chapter});
 * alerts, decisions, trackers, search, Codex entries and the Chronicle arrive in Phases 4 and 5. Other mods register
 * pages over IMC ({@code ledger_register}, D-L13, D-L26; {@code ledger.imc.ImcContract}), since Phase 3b.
 */
public final class LedgerApi
{
    public static final int VERSION = 1;

    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");

    /** Builds a page for one player. Runs on the server thread; must not throw (a throw is logged and shown as an error line). */
    @FunctionalInterface
    public interface PageProvider
    {
        PageSnapshot build(LedgerContext context);
    }

    /**
     * A page: its chapter and page id (the first two parts of its links; the third part, the entity, is the provider's to
     * read), the page its breadcrumb and "up" lead to (null for a chapter's cover), the owning module (for logs) and the
     * provider.
     */
    public record PageDef(Chapter chapter, String page, String parent, String module, PageProvider provider)
    {
        public PageDef
        {
            if (chapter == null || page == null || !ID.matcher(page).matches() || provider == null)
            {
                throw new IllegalArgumentException("bad Ledger page " + chapter + "/" + page);
            }
            module = module == null ? "" : module;
        }

        public String key()
        {
            return chapter.id() + "/" + page;
        }
    }

    private static final Map<String, PageDef> PAGES = new ConcurrentHashMap<>();

    /**
     * Builds one pinned tracker (Phase 4 part 3) for the entity of its id ({@code <kind>:<entity>}); null when the thing
     * tracked is over or the player may not see it, which unpins it. Runs on the server thread once a second per
     * pinned tracker of an online player; keep it cheap.
     */
    @FunctionalInterface
    public interface TrackerProvider
    {
        TrackerSnapshot build(LedgerContext context, String entity);
    }

    /** A tracker kind: its id (the first part of tracker ids), owning module and provider. */
    public record TrackerDef(String kind, String module, TrackerProvider provider)
    {
        public TrackerDef
        {
            if (kind == null || !ID.matcher(kind).matches() || provider == null)
            {
                throw new IllegalArgumentException("bad Ledger tracker " + kind);
            }
            module = module == null ? "" : module;
        }
    }

    private static final Map<String, TrackerDef> TRACKERS = new ConcurrentHashMap<>();

    /** Registers a tracker kind; a second one with the same kind is refused (the first owner keeps it). */
    public static void registerTracker(final TrackerDef def)
    {
        if (TRACKERS.putIfAbsent(def.kind(), def) != null)
        {
            com.aexm.colonynations.ColonyNations.LOGGER.warn("[colonynations] Ledger tracker kind {} already registered; {} ignored", def.kind(), def.module());
        }
    }

    public static TrackerDef tracker(final String kind)
    {
        return kind == null ? null : TRACKERS.get(kind);
    }

    private LedgerApi()
    {
    }

    /** Registers a page; a second page with the same chapter and page id is refused (the first owner keeps it). */
    public static void registerPage(final PageDef def)
    {
        if (PAGES.putIfAbsent(def.key(), def) != null)
        {
            throw new IllegalStateException("Ledger page " + def.key() + " is already registered by " + PAGES.get(def.key()).module());
        }
    }

    /** The page that serves {@code link}, or null. */
    public static PageDef page(final LinkId link)
    {
        return link == null ? null : PAGES.get(link.chapter().id() + "/" + link.page());
    }

    /** Every registered page, by chapter order then page id. */
    public static List<PageDef> pages()
    {
        final List<PageDef> out = new ArrayList<>(PAGES.values());
        out.sort(Comparator.comparing((PageDef p) -> p.chapter().ordinal()).thenComparing(PageDef::page));
        return out;
    }

    /** Pages of one chapter. */
    public static Collection<PageDef> pages(final Chapter chapter)
    {
        return pages().stream().filter(p -> p.chapter() == chapter).toList();
    }

    /** For GameTests: forget one page ("chapter/page"), such as a test's own IMC page. */
    public static void removeForTest(final String key)
    {
        PAGES.remove(key);
    }

    /** For tests: forget every page. */
    public static void clearForTest()
    {
        PAGES.clear();
    }
}
