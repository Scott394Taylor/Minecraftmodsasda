package com.aexm.colonynations.ledger.client;

import com.aexm.colonynations.ledger.book.Chapter;
import com.ldtteam.blockui.BOGuiGraphics;
import com.ldtteam.blockui.Pane;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The ribbon bookmarks along the book's right edge, one per chapter in contents order (spec 09 section 1). Drawn here
 * in our own colours (MineColonies ships only six ribbon textures); the open chapter's ribbon sticks out further, and
 * the hovered one shows the chapter's title. A click opens the chapter at its last place; the wheel over the ribbons
 * steps from chapter to chapter.
 */
public class RibbonPane extends Pane
{
    public static final int RIBBON = 14;
    public static final int STEP = 15;
    public static final int WIDTH = 20;
    public static final int HEIGHT = STEP * Chapter.values().length;

    private static final int OUTLINE = 0xFF2B1D0E;
    private static final int LABEL_BACK = 0xEE2B1D0E;

    private final Consumer<Chapter> onClick;
    private final Supplier<Chapter> current;
    private final IntConsumer onScroll;

    public RibbonPane(final Consumer<Chapter> onClick, final Supplier<Chapter> current, final IntConsumer onScroll)
    {
        super();
        this.onClick = onClick;
        this.current = current;
        this.onScroll = onScroll;
    }

    /** The wheel over the ribbons steps through the chapters (down = next). */
    @Override
    public boolean scrollInput(final double horizontalWheel, final double verticalWheel, final double mx, final double my)
    {
        if (verticalWheel == 0)
        {
            return false;
        }
        onScroll.accept(verticalWheel < 0 ? 1 : -1);
        return true;
    }

    @Override
    public void drawSelf(final BOGuiGraphics g, final double mx, final double my)
    {
        final Chapter open = current.get();
        for (final Chapter c : Chapter.values())
        {
            final int top = y + c.ordinal() * STEP;
            final int left = c == open ? x : x + 4;
            g.fill(left, top, x + WIDTH, top + RIBBON, OUTLINE);
            g.fill(left + 1, top + 1, x + WIDTH - 1, top + RIBBON - 1, c.ribbon());
            final String mark = c.numeral().isEmpty() ? c.id().substring(0, 1).toUpperCase(java.util.Locale.ROOT) : c.numeral();
            g.pose().pushPose();
            g.pose().translate(left + 3, top + 4.5f, 0);
            g.pose().scale(0.5f, 0.5f, 1f);
            g.drawString(mc.font, mark, 0, 0, 0xFFFFFFFF, false);
            g.pose().popPose();
            if (c != open && LedgerClient.unread(c) > 0)
            {
                // Phase 5 part 3: a dot at the ribbon's end for something new; the label and the contents say how much.
                g.fill(x + WIDTH - 5, top + 2, x + WIDTH - 1, top + 6, OUTLINE);
                g.fill(x + WIDTH - 4, top + 3, x + WIDTH - 2, top + 5, 0xFFFFFFFF);
            }
        }
    }

    @Override
    public void drawSelfLast(final BOGuiGraphics g, final double mx, final double my)
    {
        final Chapter hovered = at(mx, my);
        if (hovered == null)
        {
            return;
        }
        final Component fresh = BookPages.unreadLabel(hovered);
        final Component title = fresh == null ? WindowLedger.chapterTitle(hovered)
            : WindowLedger.chapterTitle(hovered).copy().append(Component.literal(" (")).append(fresh).append(Component.literal(")"));
        final int w = mc.font.width(title) + 6;
        final int top = y + hovered.ordinal() * STEP;
        g.fill(x - w - 2, top, x - 2, top + RIBBON, LABEL_BACK);
        g.drawString(mc.font, title, x - w + 1, top + 3, 0xFFFFFFFF, false);
    }

    @Override
    public boolean handleClick(final double mx, final double my)
    {
        final int i = (int) (my / STEP);
        if (i >= 0 && i < Chapter.values().length && my - i * STEP < RIBBON)
        {
            onClick.accept(Chapter.values()[i]);
            return true;
        }
        return false;
    }

    /** The chapter under a point given relative to the parent (as BlockUI passes it to draw methods), or null. */
    private Chapter at(final double mx, final double my)
    {
        if (!isPointInPane(mx, my))
        {
            return null;
        }
        final int i = (int) ((my - y) / STEP);
        return i >= 0 && i < Chapter.values().length && (my - y) - i * STEP < RIBBON ? Chapter.values()[i] : null;
    }
}
