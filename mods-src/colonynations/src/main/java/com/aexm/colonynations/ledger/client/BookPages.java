package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ledger.api.LedgerBlock;
import com.aexm.colonynations.ledger.api.PageSnapshot;
import com.aexm.colonynations.ledger.book.BookAccess;
import com.aexm.colonynations.ledger.book.BookLayout;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.HutAction;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerClientConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The shell's own pages (Phase 1): the contents, every chapter's cover and the Settings chapter. Chapter pages built
 * from server data arrive with the registry API (Phase 2 onwards); until then each cover says which Ledger phase fills
 * it and links to the screen that shows that information today (docs/ledger/design.md section 4).
 */
final class BookPages
{
    /** One row: text, and an optional button with its action. */
    record Row(Component text, Component button, Runnable action)
    {
        static Row text(final Component text)
        {
            return new Row(text, null, null);
        }

        boolean hasButton()
        {
            return button != null && action != null;
        }
    }

    record Page(Component title, Component crumb, List<Row> rows)
    {
    }

    private BookPages()
    {
    }

    /** "3 new" (or "99+ new") for a chapter with something new since the player last left it, else null. */
    static Component unreadLabel(final Chapter c)
    {
        final int n = LedgerClient.unread(c);
        if (n <= 0)
        {
            return null;
        }
        return Component.translatable("colonynations.ledger.unread", n >= com.aexm.colonynations.ledger.track.Unread.CAP ? "99+" : String.valueOf(n));
    }

    /** The table of contents: one row per chapter. */
    static List<Row> contents(final WindowLedger book)
    {
        final List<Row> rows = new ArrayList<>();
        for (final Chapter c : Chapter.values())
        {
            final net.minecraft.network.chat.MutableComponent text = WindowLedger.chapterTitle(c).copy().withStyle(ChatFormatting.DARK_RED);
            // Phase 5 part 3 (D-L41): what is new since the player last left the chapter, as text (not colour alone).
            final Component fresh = unreadLabel(c);
            if (fresh != null)
            {
                text.append(Component.literal(" ")).append(fresh.copy().withStyle(ChatFormatting.DARK_BLUE));
            }
            text.append(Component.literal("\n"))
                .append(Component.translatable(c.descKey()).withStyle(ChatFormatting.BLACK));
            rows.add(new Row(text, Component.literal(">"), () -> book.openChapter(c)));
        }
        return rows;
    }

    static Page page(final LinkId link, final WindowLedger book, final boolean spread)
    {
        final Component crumb = crumb(link);
        if (link.equals(LinkId.CONTENTS) || (link.chapter() == Chapter.TODAY && link.isCover()))
        {
            final List<Row> rows = new ArrayList<>();
            rows.add(Row.text(Component.translatable("colonynations.ledger.today.welcome")));
            rows.add(Row.text(Component.translatable("colonynations.ledger.today.soon")));
            if (!spread)
            {
                rows.addAll(contents(book));
            }
            return new Page(Component.translatable("colonynations.ledger.contents").withStyle(ChatFormatting.DARK_RED), crumb, rows);
        }
        if (!link.isCover())
        {
            return new Page(WindowLedger.chapterTitle(link.chapter()).copy().withStyle(ChatFormatting.DARK_RED), crumb,
                List.of(Row.text(Component.translatable("colonynations.ledger.page.missing", link.toString()))));
        }
        final Chapter c = link.chapter();
        final List<Row> rows = new ArrayList<>();
        rows.add(Row.text(Component.translatable(c.descKey())));
        if (c == Chapter.SETTINGS)
        {
            settings(rows, book);
        }
        else if (c == Chapter.LOGISTICS || c == Chapter.PEOPLE)
        {
            // Phase 3b: these chapters are filled by other mods over IMC (ledger_register, D-L13, R-L9). Their cover is
            // shown here only while none of them has registered it.
            connect(c, rows);
        }
        else
        {
            rows.add(Row.text(Component.translatable("colonynations.ledger.cover.phase", c.phase()).withStyle(ChatFormatting.DARK_GRAY)));
            today(c, rows, book);
        }
        return new Page(WindowLedger.chapterTitle(c).copy().withStyle(ChatFormatting.DARK_RED), crumb, rows);
    }

    /** Where the chapter's information is today, until its pages arrive. */
    private static void today(final Chapter c, final List<Row> rows, final WindowLedger book)
    {
        switch (c)
        {
            case REALM, SETTLEMENTS, DIPLOMACY, WAR -> rows.add(new Row(Component.translatable("colonynations.ledger.cover.panel"),
                Component.translatable("colonynations.ledger.button.open"), book::openFactionPanel));
            case TERRITORY -> rows.add(new Row(Component.translatable("colonynations.ledger.cover.map"),
                Component.translatable("colonynations.ledger.button.open"), book::openTerritoryMap));
            case GOVERNMENT, ECONOMY -> rows.add(Row.text(Component.translatable("colonynations.ledger.cover.government_tab")));
            case FAITH -> rows.add(Row.text(Component.translatable("colonynations.ledger.cover.religion_tab")));
            case CHRONICLE -> rows.add(Row.text(Component.translatable("colonynations.ledger.cover.chronicle")));
            default ->
            {
            }
        }
    }

    /** Logistics and People before their mods connect: which mod fills the chapter, whether it is installed, and where its information is today. */
    private static void connect(final Chapter c, final List<Row> rows)
    {
        final List<String> mods = c == Chapter.LOGISTICS ? List.of("colonyfreight") : List.of("colonyrelations", "colonyminds");
        for (final String mod : mods)
        {
            final boolean installed = net.neoforged.fml.ModList.get() != null && net.neoforged.fml.ModList.get().isLoaded(mod);
            rows.add(Row.text(Component.translatable(installed ? "colonynations.ledger.connect.waiting" : "colonynations.ledger.connect.missing",
                Component.translatable("colonynations.ledger.mod." + mod)).withStyle(installed ? ChatFormatting.BLACK : ChatFormatting.DARK_GRAY)));
        }
        rows.add(Row.text(Component.translatable(c == Chapter.LOGISTICS ? "colonynations.ledger.cover.logistics" : "colonynations.ledger.cover.people")));
    }

    private static void settings(final List<Row> rows, final WindowLedger book)
    {
        final BookLayout.Choice layout = LedgerClientConfig.layout();
        rows.add(new Row(Component.translatable("colonynations.ledger.settings.layout",
            Component.translatable("colonynations.ledger.settings.layout." + layout.name().toLowerCase(java.util.Locale.ROOT))),
            Component.translatable("colonynations.ledger.button.change"), () -> {
                LedgerClientConfig.setLayout(BookLayout.Choice.values()[(layout.ordinal() + 1) % BookLayout.Choice.values().length]);
                book.refresh();
            }));
        final boolean anim = LedgerClientConfig.animations();
        rows.add(new Row(Component.translatable("colonynations.ledger.settings.animations",
            Component.translatable(anim ? "colonynations.ledger.on" : "colonynations.ledger.off_word")),
            Component.translatable("colonynations.ledger.button.change"), () -> {
                LedgerClientConfig.setAnimations(!anim);
                book.refresh();
            }));
        final boolean toasts = LedgerClientConfig.toasts();
        rows.add(new Row(Component.translatable("colonynations.ledger.settings.toasts",
            Component.translatable(toasts ? "colonynations.ledger.on" : "colonynations.ledger.off_word")),
            Component.translatable("colonynations.ledger.button.change"), () -> {
                LedgerClientConfig.setToasts(!toasts);
                book.refresh();
            }));
        // Phase 6 part 2 (spec 5.3): text size and the colourblind-safe palette.
        final BookAccess.TextSize size = LedgerClientConfig.textSize();
        rows.add(new Row(Component.translatable("colonynations.ledger.settings.text_size",
            Component.translatable("colonynations.ledger.settings.text_size." + size.name().toLowerCase(java.util.Locale.ROOT))),
            Component.translatable("colonynations.ledger.button.change"), () -> {
                LedgerClientConfig.setTextSize(size.next());
                book.refresh();
            }));
        final BookAccess.Palette palette = LedgerClientConfig.palette();
        rows.add(new Row(Component.translatable("colonynations.ledger.settings.palette",
            Component.translatable("colonynations.ledger.settings.palette." + palette.name().toLowerCase(java.util.Locale.ROOT))),
            Component.translatable("colonynations.ledger.button.change"), () -> {
                LedgerClientConfig.setPalette(palette.next());
                book.refresh();
            }));
        rows.add(Row.text(Component.literal(BookAccess.mark(BookAccess.GOOD)).append(Component.translatable("colonynations.ledger.settings.sample_good"))
            .withStyle(st -> st.withColor(palette.good()))));
        rows.add(Row.text(Component.literal(BookAccess.mark(BookAccess.WARN)).append(Component.translatable("colonynations.ledger.settings.sample_warn"))
            .withStyle(st -> st.withColor(palette.warn()))));
        rows.add(Row.text(Component.translatable("colonynations.ledger.settings.pause",
            Component.translatable(book.pauses() ? "colonynations.ledger.on" : "colonynations.ledger.off_word"))));
        rows.add(Row.text(Component.translatable("colonynations.ledger.settings.keys", Component.keybind("key.colonynations.panel"))));
        rows.add(Row.text(Component.translatable("colonynations.ledger.settings.keys_rows")));
        // Phase 6 part 3: World Settings, every module's world options (served and saved by the server, D-L6).
        final LinkId world = new LinkId(Chapter.SETTINGS, "world", "");
        rows.add(new Row(Component.translatable("colonynations.ledger.world.title"), Component.literal(">"), () -> book.open(world)));
        // Phase 4: muting alerts per chapter is kept with the world, so its page comes from the server.
        final LinkId alerts = new LinkId(Chapter.SETTINGS, "alerts", "");
        rows.add(new Row(Component.translatable("colonynations.ledger.alerts.settings_title"), Component.literal(">"), () -> book.open(alerts)));
        // Phase 4 part 3: the pinned trackers are kept with the world too.
        final LinkId trackers = new LinkId(Chapter.SETTINGS, "trackers", "");
        rows.add(new Row(Component.translatable("colonynations.ledger.trackers.title"), Component.literal(">"), () -> book.open(trackers)));
    }

    /** A server page not here yet. */
    static Page loading(final LinkId link, final boolean paused)
    {
        return new Page(WindowLedger.chapterTitle(link.chapter()).copy().withStyle(ChatFormatting.DARK_RED), crumb(link),
            List.of(Row.text(Component.translatable(paused ? "colonynations.ledger.page.paused_wait" : "colonynations.ledger.page.loading")
                .withStyle(ChatFormatting.DARK_GRAY))));
    }

    /** A page built on the server (registry API version 1) as rows: links open pages here, actions go back to the server. */
    static Page fromSnapshot(final LinkId link, final PageSnapshot snap, final WindowLedger book, final boolean paused)
    {
        final List<Row> rows = new ArrayList<>();
        if (paused)
        {
            rows.add(Row.text(Component.translatable("colonynations.ledger.page.paused").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)));
        }
        if (!snap.status().getString().isEmpty())
        {
            rows.add(Row.text(snap.status().copy().withStyle(ChatFormatting.DARK_BLUE)));
        }
        for (final LedgerBlock b : snap.blocks())
        {
            final Component text = switch (b.style())
            {
                case LedgerBlock.HEADER -> b.text().copy().withStyle(ChatFormatting.BOLD);
                // Phase 6 part 2 (spec 5.2 "never color alone", 5.3): a text mark first, then the palette's colour.
                case LedgerBlock.GOOD -> Component.literal(BookAccess.mark(BookAccess.GOOD)).append(b.text())
                    .withStyle(st -> st.withColor(LedgerClientConfig.palette().good()));
                case LedgerBlock.WARN -> Component.literal(BookAccess.mark(BookAccess.WARN)).append(b.text())
                    .withStyle(st -> st.withColor(LedgerClientConfig.palette().warn()));
                case LedgerBlock.MUTED -> b.text().copy().withStyle(ChatFormatting.DARK_GRAY);
                default -> b.text();
            };
            if (b.hasLink())
            {
                final LinkId to = LinkId.parse(b.link());
                rows.add(to == null ? Row.text(text) : new Row(text, b.label(), () -> book.open(to)));
            }
            else if (b.isClientAction())
            {
                // The book's own actions (D-L25): run here, never sent to the server.
                final HutAction hut = HutAction.parse(b.action());
                if (hut != null)
                {
                    // Phase 3c part 2 (D-L2, D-L33): "Open" within range, else "Locate".
                    rows.add(new Row(text, HutClient.label(hut), () -> HutClient.click(book, hut)));
                }
                else
                {
                    rows.add(LedgerBlock.TERRITORY_MAP.equals(b.action()) ? new Row(text, b.label(), book::openTerritoryMap) : Row.text(text));
                }
            }
            else if (b.hasAction())
            {
                final String action = b.action();
                rows.add(new Row(text, b.label(), () -> book.act(action)));
            }
            else
            {
                rows.add(Row.text(text));
            }
        }
        final Component title = snap.title().getString().isEmpty() ? WindowLedger.chapterTitle(link.chapter()) : snap.title();
        return new Page(title.copy().withStyle(ChatFormatting.DARK_RED), crumb(link), rows);
    }

    static Component crumb(final LinkId link)
    {
        final Component book = Component.translatable("colonynations.ledger.title");
        final Component where = link.equals(LinkId.CONTENTS)
            ? Component.translatable("colonynations.ledger.contents")
            : WindowLedger.chapterTitle(link.chapter());
        return Component.translatable("colonynations.ledger.crumb", book, where);
    }
}
