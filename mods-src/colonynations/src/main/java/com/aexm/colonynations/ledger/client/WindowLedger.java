package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.ledger.book.BookAccess;
import com.aexm.colonynations.ledger.book.BookLayout;
import com.aexm.colonynations.ledger.book.Chapter;
import com.aexm.colonynations.ledger.book.History;
import com.aexm.colonynations.ledger.book.LinkId;
import com.aexm.colonynations.ledger.config.LedgerClientConfig;
import com.aexm.colonynations.ui.FactionKeys;
import com.aexm.colonynations.ui.ScreenTerritoryMap;
import com.aexm.colonynations.ui.WindowFactions;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.ButtonHandler;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.controls.TextField;
import com.ldtteam.blockui.views.BOWindow;
import com.ldtteam.blockui.views.ScrollingList;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Realm Ledger's book window (spec 09 section 1; docs/ledger/design.md sections 3 to 5). Two layouts from one
 * class: the spread (contents on the left page, the open page on the right) and the single page (the contents is a
 * page of its own). Ribbon bookmarks on the right edge open each chapter at its last place; back and forward work
 * from the buttons, the keyboard (Backspace, Alt+Left, Alt+Right) and the mouse's side buttons; Left and Right step
 * through the chapters; Home opens the contents; Up and Down choose a row and Enter presses its button; Page Up and
 * Page Down scroll; Tab moves to the search box and back (Phase 6 part 2, design section 23). Pausing follows the world's {@code ledger.pauseWhileOpen}, sent by
 * the server before the book opens (R-L3).
 */
public class WindowLedger extends BOWindow implements ButtonHandler
{
    private static final ResourceLocation SPREAD = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/ledger/book.xml");
    private static final ResourceLocation SINGLE = ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "gui/ledger/book_single.xml");

    /** The text size of the rows (Phase 6 part 2): read when the book opens and on refresh, from the client option. */
    private BookAccess.TextSize textSize = LedgerClientConfig.textSize();
    /** The row buttons' label scale in both layouts' XML. */
    private static final double ROW_LABEL_SCALE = 0.7;
    /** The contents and search buttons' label scale in both layouts' XML. */
    private static final double NAV_LABEL_SCALE = 0.6;

    /** Phase 6 part 2: the row chosen with Up and Down (Enter presses its button), -1 for none. */
    private int selected = -1;

    private final boolean spread;
    private final boolean pause;
    private final History history;
    private final ScrollingList rowList;
    private final ScrollingList tocList;
    private final PageTurnPane turn;
    /** Phase 5 part 2: the search box under the contents (spread) or the page (single), design section 20. */
    private final TextField find;
    private final int textWithButton;
    private final int textFull;

    private List<BookPages.Row> rows = List.of();
    private List<BookPages.Row> toc = List.of();

    public WindowLedger(final boolean spread, final boolean pause, final History history)
    {
        super(spread ? SPREAD : SINGLE);
        this.spread = spread;
        this.pause = pause;
        this.history = history;
        // As BlockUI's own HookWindow does: our screen reads the mouse's back and forward buttons.
        this.screen = new LedgerScreen(this);
        this.textWithButton = spread ? 116 : 112;
        this.textFull = spread ? 156 : 152;

        rowList = findPaneOfTypeByID("rows", ScrollingList.class);
        rowList.setDataProvider(provider(() -> rows, "ract"));
        tocList = spread ? findPaneOfTypeByID("toc", ScrollingList.class) : null;
        if (tocList != null)
        {
            toc = fit(BookPages.contents(this));
            tocList.setDataProvider(provider(() -> toc, "tact"));
            findPaneOfTypeByID("toctitle", Text.class).setText(Component.translatable("colonynations.ledger.contents").copy());
        }

        find = findPaneOfTypeByID("find", TextField.class);
        fitLabel(findPaneOfTypeByID("contents", Button.class), Component.translatable("colonynations.ledger.contents"));
        fitLabel(findPaneOfTypeByID("findgo", Button.class), Component.translatable("colonynations.ledger.index.find"));

        final RibbonPane ribbons = new RibbonPane(this::openChapter, () -> history.current().chapter(), this::stepChapter);
        ribbons.setPosition(spread ? BookLayout.SPREAD_WIDTH - RibbonPane.WIDTH : BookLayout.SINGLE_WIDTH - RibbonPane.WIDTH, 8);
        ribbons.setSize(RibbonPane.WIDTH, RibbonPane.HEIGHT);
        addChild(ribbons);

        // The page-turn leaf covers the open page (the right page in the spread) and is drawn last.
        turn = new PageTurnPane();
        turn.setPosition(spread ? 189 : 10, 6);
        turn.setSize(spread ? 172 : 170, 231);
        addChild(turn);

        show(false, false);
    }

    /** The chapter's numeral and title, as the contents, the ribbons and the page headings show it. */
    static Component chapterTitle(final Chapter c)
    {
        final Component title = Component.translatable(c.titleKey());
        return c.numeral().isEmpty() ? title : Component.literal(c.numeral() + ". ").append(title);
    }

    // ------------------------------------------------------------------------------------------------ navigation

    /** Opens a chapter at its last place (its ribbon was clicked). */
    void openChapter(final Chapter chapter)
    {
        if (chapter == history.current().chapter() && !history.current().isCover())
        {
            // The open chapter's ribbon goes back to its cover, as a reader flips back to a chapter's first page.
            go(LinkId.cover(chapter), 0, true);
            return;
        }
        final History.Place place = history.placeOf(chapter);
        go(place.link(), place.scroll(), chapter.ordinal() >= history.current().chapter().ordinal());
    }

    void stepChapter(final int by)
    {
        openChapter(history.current().chapter().step(by));
    }

    void back()
    {
        remember();
        if (history.back())
        {
            show(true, false);
        }
    }

    void forward()
    {
        remember();
        if (history.forward())
        {
            show(true, true);
        }
    }

    /** Builds the open page again (a setting changed); a layout change reopens the book in the other layout. */
    void refresh()
    {
        final Minecraft mc = Minecraft.getInstance();
        final boolean wanted = BookLayout.spread(LedgerClientConfig.layout(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
        if (wanted != spread)
        {
            remember();
            new WindowLedger(wanted, pause, history).open();
            return;
        }
        textSize = LedgerClientConfig.textSize();
        if (tocList != null)
        {
            toc = fit(BookPages.contents(this));
            tocList.refreshElementPanes();
        }
        lay(page(), false);
    }

    boolean pauses()
    {
        return pause;
    }

    /** Opens the Faction panel in place of the book (Realm and Diplomacy covers, until Phase 3a). */
    void openFactionPanel()
    {
        close();
        WindowFactions.openFromLedger();
    }

    /** Opens the schematic territory map in place of the book (Territory cover, until Phase 3c). */
    void openTerritoryMap()
    {
        Minecraft.getInstance().setScreen(new ScreenTerritoryMap());
    }

    private void go(final LinkId link, final int scroll, final boolean forwards)
    {
        remember();
        history.open(link);
        show(true, forwards);
        rowList.setScrollY(scroll);
    }

    private void remember()
    {
        history.remember((int) Math.round(rowList.getScrollY()));
    }

    /**
     * Shows the current page: the book's own pages (contents, Settings, and the covers no module serves yet) are built
     * here; every other page comes from the server, shown from the cache while the fresh copy is on its way.
     */
    private void show(final boolean animate, final boolean forwards)
    {
        lay(page(), true);
        findPaneOfTypeByID("back", Button.class).setEnabled(history.canGoBack());
        findPaneOfTypeByID("fwd", Button.class).setEnabled(history.canGoForward());
        if (animate && LedgerClientConfig.animations())
        {
            turn.start(forwards);
        }
        else
        {
            turn.stop();
        }
    }

    private BookPages.Page page()
    {
        final LinkId link = history.current();
        if (LedgerClient.local(link))
        {
            LedgerClient.request(null, "");
            return BookPages.page(link, this, spread);
        }
        LedgerClient.request(link, "");
        final com.aexm.colonynations.ledger.api.PageSnapshot snap = LedgerClient.cached(link);
        final boolean paused = Minecraft.getInstance().isPaused();
        return snap == null ? BookPages.loading(link, paused) : BookPages.fromSnapshot(link, snap, this, paused);
    }

    private void lay(final BookPages.Page page, final boolean top)
    {
        findPaneOfTypeByID("crumb", Text.class).setText(page.crumb().copy());
        findPaneOfTypeByID("title", Text.class).setText(page.title().copy());
        final double scroll = rowList.getScrollY();
        rows = fit(page.rows());
        if (top || selected >= rows.size() || (selected >= 0 && !rows.get(selected).hasButton()))
        {
            selected = -1;
        }
        rowList.refreshElementPanes();
        rowList.setScrollY(top ? 0 : scroll);
    }

    /** A page arrived from the server (or the server has none for it): redraw it if it is the open one, keeping the scroll. */
    void onPage(final LinkId link)
    {
        if (link != null && link.equals(history.current()))
        {
            lay(page(), false);
        }
    }

    /** New unread counts arrived (Phase 5 part 3): redraw the contents; the ribbons read them as they draw. */
    void onUnread()
    {
        if (tocList != null)
        {
            toc = fit(BookPages.contents(this));
            tocList.refreshElementPanes();
        }
        if (LinkId.CONTENTS.equals(history.current()))
        {
            lay(page(), false);
        }
    }

    /** A link on a page was clicked. */
    void open(final LinkId link)
    {
        if (link != null)
        {
            go(link, history.placeOf(link.chapter()).link().equals(link) ? history.placeOf(link.chapter()).scroll() : 0, true);
        }
    }

    /** A button on a server page was clicked: the page's provider runs it on the server and sends the page again. */
    void act(final String action)
    {
        LedgerClient.request(history.current(), action);
    }

    // ------------------------------------------------------------------------------------------------ rows

    private ScrollingList.DataProvider provider(final java.util.function.Supplier<List<BookPages.Row>> source, final String buttonId)
    {
        return new ScrollingList.DataProvider()
        {
            @Override
            public int getElementCount()
            {
                return source.get().size();
            }

            @Override
            public void updateElement(final int index, final Pane pane)
            {
                final List<BookPages.Row> list = source.get();
                if (index < 0 || index >= list.size())
                {
                    return;
                }
                final BookPages.Row row = list.get(index);
                final Text text = pane.findPaneOfTypeByID("text", Text.class);
                text.setTextScale(textSize.scale());
                final Button button = pane.findPaneOfTypeByID(buttonId, Button.class);
                if (row.hasButton())
                {
                    button.show();
                    button.setText(row.button().copy());
                    // A long label (a translation) is shrunk to fit the button (Phase 6 part 2, design section 23).
                    button.setTextScale(BookAccess.labelScale(Minecraft.getInstance().font.width(row.button()), button.getWidth(), ROW_LABEL_SCALE));
                    text.setSize(textWithButton, text.getHeight());
                }
                else
                {
                    button.hide();
                    text.setSize(textFull, text.getHeight());
                }
                // The keyboard's row is marked with text, not colour alone (Phase 6 part 2).
                text.setText(buttonId.equals("ract") && index == selected
                    ? Component.literal("> ").append(row.text()) : row.text().copy());
            }
        };
    }

    /**
     * Splits rows longer than a row's three lines into several rows, as the Faction panel does ({@code WindowNations.fit}):
     * a list row has one fixed height in BlockUI. The button stays on the first piece.
     */
    private List<BookPages.Row> fit(final List<BookPages.Row> in)
    {
        final List<BookPages.Row> out = new ArrayList<>();
        final Minecraft mc = Minecraft.getInstance();
        for (final BookPages.Row row : in)
        {
            final int perRow = textSize.linesPerRow();
            final int width = (int) Math.floor((row.hasButton() ? textWithButton : textFull) / textSize.scale() * 0.95);
            final List<FormattedText> lines = mc.font.getSplitter().splitLines(row.text(), width, Style.EMPTY);
            if (lines.size() <= perRow)
            {
                out.add(row);
                continue;
            }
            for (int i = 0; i < lines.size(); i += perRow)
            {
                final StringBuilder chunk = new StringBuilder();
                for (int j = i; j < Math.min(lines.size(), i + perRow); j++)
                {
                    final String part = lines.get(j).getString().strip();
                    if (!part.isEmpty())
                    {
                        chunk.append(chunk.length() == 0 ? "" : " ").append(part);
                    }
                }
                final Component text = Component.literal(chunk.toString());
                out.add(i == 0 ? new BookPages.Row(text, row.button(), row.action()) : BookPages.Row.text(text));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ input

    @Override
    public void onButtonClicked(@NotNull final Button button)
    {
        switch (button.getID())
        {
            case "back" -> back();
            case "fwd" -> forward();
            case "contents" -> go(LinkId.CONTENTS, 0, false);
            case "ract" -> act(rowList, rows, button);
            case "tact" -> act(tocList, toc, button);
            case "findgo" -> find();
            default ->
            {
            }
        }
    }

    private void act(final ScrollingList list, final List<BookPages.Row> source, final Button button)
    {
        if (list == null)
        {
            return;
        }
        final int index = list.getListElementIndexByPane(button);
        if (index >= 0 && index < source.size() && source.get(index).hasButton())
        {
            source.get(index).action().run();
        }
    }

    @Override
    public boolean click(final double mx, final double my)
    {
        turn.stop();
        return super.click(mx, my);
    }

    /** Searches the index for what the search box holds (nothing happens while it is empty). */
    private void find()
    {
        final LinkId link = find == null ? null : com.aexm.colonynations.ledger.book.SearchIndex.link(find.getText());
        if (link != null)
        {
            go(link, 0, true);
        }
    }

    @Override
    public boolean onUnhandledKeyTyped(final int ch, final int key)
    {
        if (find != null && com.ldtteam.blockui.Pane.getFocus() == find && key != GLFW.GLFW_KEY_ESCAPE)
        {
            // While the search box has the focus, Enter searches, Tab leaves it, and no other key turns pages or closes the book.
            if (ch == 0 && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER))
            {
                find();
            }
            else if (ch == 0 && key == GLFW.GLFW_KEY_TAB)
            {
                com.ldtteam.blockui.Pane.clearFocus();
            }
            return true;
        }
        if (ch == 0)
        {
            final boolean alt = net.minecraft.client.gui.screens.Screen.hasAltDown();
            switch (key)
            {
                case GLFW.GLFW_KEY_BACKSPACE ->
                {
                    back();
                    return true;
                }
                case GLFW.GLFW_KEY_LEFT ->
                {
                    if (alt)
                    {
                        back();
                    }
                    else
                    {
                        stepChapter(-1);
                    }
                    return true;
                }
                case GLFW.GLFW_KEY_RIGHT ->
                {
                    if (alt)
                    {
                        forward();
                    }
                    else
                    {
                        stepChapter(1);
                    }
                    return true;
                }
                case GLFW.GLFW_KEY_HOME ->
                {
                    go(LinkId.CONTENTS, 0, false);
                    return true;
                }
                case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN ->
                {
                    select(key == GLFW.GLFW_KEY_DOWN ? 1 : -1);
                    return true;
                }
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER ->
                {
                    if (selected >= 0 && selected < rows.size() && rows.get(selected).hasButton())
                    {
                        rows.get(selected).action().run();
                    }
                    return true;
                }
                case GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN ->
                {
                    rowList.getContainer().scrollBy((key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1) * rowList.getContainer().getScrollPageSize());
                    return true;
                }
                case GLFW.GLFW_KEY_TAB ->
                {
                    if (find != null)
                    {
                        find.setFocus();
                    }
                    return true;
                }
                default ->
                {
                    if (FactionKeys.PANEL.matches(key, 0))
                    {
                        // The key that opened the book closes it (spec 09 section 3).
                        close();
                        return true;
                    }
                }
            }
        }
        return super.onUnhandledKeyTyped(ch, key);
    }

    private static void fitLabel(final Button button, final Component label)
    {
        if (button != null)
        {
            button.setTextScale(BookAccess.labelScale(Minecraft.getInstance().font.width(label), button.getWidth(), NAV_LABEL_SCALE));
        }
    }

    /** Moves the keyboard's row to the next row with a button and scrolls it into view. */
    private void select(final int dir)
    {
        final List<Boolean> buttons = new ArrayList<>(rows.size());
        for (final BookPages.Row row : rows)
        {
            buttons.add(row.hasButton());
        }
        selected = BookAccess.step(buttons, selected, dir);
        rowList.setScrollY(BookAccess.scrollTo(selected, rowList.getHeight(), rowList.getScrollY()));
        rowList.refreshElementPanes();
    }

    @Override
    public boolean doesWindowPauseGame()
    {
        return pause;
    }

    @Override
    public void onClosed()
    {
        super.onClosed();
        remember();
        LedgerClient.save(history);
    }
}
