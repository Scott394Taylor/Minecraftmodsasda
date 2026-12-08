package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ledger.book.BookLayout;
import com.aexm.colonynations.ledger.book.Chapter;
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

    /** The table of contents: one row per chapter. */
    static List<Row> contents(final WindowLedger book)
    {
        final List<Row> rows = new ArrayList<>();
        for (final Chapter c : Chapter.values())
        {
            if (c == Chapter.TODAY)
            {
                continue;
            }
            final Component text = WindowLedger.chapterTitle(c).copy().withStyle(ChatFormatting.DARK_RED)
                .append(Component.literal("\n"))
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
            case LOGISTICS -> rows.add(Row.text(Component.translatable("colonynations.ledger.cover.logistics")));
            case PEOPLE -> rows.add(Row.text(Component.translatable("colonynations.ledger.cover.people")));
            case CHRONICLE -> rows.add(Row.text(Component.translatable("colonynations.ledger.cover.chronicle")));
            default ->
            {
            }
        }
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
        rows.add(Row.text(Component.translatable("colonynations.ledger.settings.pause",
            Component.translatable(book.pauses() ? "colonynations.ledger.on" : "colonynations.ledger.off_word"))));
        rows.add(Row.text(Component.translatable("colonynations.ledger.settings.keys", Component.keybind("key.colonynations.panel"))));
    }

    private static Component crumb(final LinkId link)
    {
        final Component book = Component.translatable("colonynations.ledger.title");
        final Component where = link.equals(LinkId.CONTENTS)
            ? Component.translatable("colonynations.ledger.contents")
            : WindowLedger.chapterTitle(link.chapter());
        return Component.translatable("colonynations.ledger.crumb", book, where);
    }
}
