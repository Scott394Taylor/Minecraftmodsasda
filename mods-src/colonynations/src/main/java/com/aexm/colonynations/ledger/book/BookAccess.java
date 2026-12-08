package com.aexm.colonynations.ledger.book;

import java.util.List;

/**
 * Accessibility rules of the Realm Ledger (spec 09 section 5.3; docs/ledger/design.md section 23), kept free of Minecraft
 * classes so they are tested without a game: the text size option, the colourblind-safe palette, the text marks that go
 * with every coloured state (spec 5.2 "never color alone"), and keyboard row selection.
 */
public final class BookAccess
{
    /** Height of a row's text pane in both layouts' XML (a list row is 24 high; its text pane 20). */
    public static final int ROW_TEXT_HEIGHT = 20;
    /** Height of one row in the lists (book.xml, book_single.xml), with no spacing between rows. */
    public static final int ROW_HEIGHT = 24;
    /** Minecraft's font line height in GUI pixels at scale 1 ({@code Font.lineHeight}). */
    public static final int FONT_LINE = 9;

    /** The text size option. NORMAL is the size every earlier version used (0.7). */
    public enum TextSize
    {
        SMALL(0.6),
        NORMAL(0.7),
        LARGE(0.85),
        LARGEST(1.0);

        private final double scale;

        TextSize(final double scale)
        {
            this.scale = scale;
        }

        public double scale()
        {
            return scale;
        }

        /** Whole lines of text that fit a row's text pane at this size (at least one). */
        public int linesPerRow()
        {
            return Math.max(1, (int) Math.floor(ROW_TEXT_HEIGHT / (FONT_LINE * scale)));
        }

        public TextSize next()
        {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /**
     * The colours of good and bad states. STANDARD keeps Minecraft's dark green and dark red; COLORBLIND uses blue and
     * vermillion from Okabe and Ito's Color Universal Design palette (#0072B2, #D55E00), which stay apart for the common
     * forms of colour blindness. Either way each state also carries a text mark ({@link #mark}).
     */
    public enum Palette
    {
        STANDARD(0x00AA00, 0xAA0000),
        COLORBLIND(0x0072B2, 0xD55E00);

        private final int good;
        private final int warn;

        Palette(final int good, final int warn)
        {
            this.good = good;
            this.warn = warn;
        }

        public int good()
        {
            return good;
        }

        public int warn()
        {
            return warn;
        }

        public Palette next()
        {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** Style numbers of {@code ledger.api.LedgerBlock} (GOOD 2, WARN 3), repeated here so this class stays pure. */
    public static final int GOOD = 2;
    public static final int WARN = 3;

    private BookAccess()
    {
    }

    /** The text mark put before a coloured line: "+ " for a good state, "! " for a warning, else nothing. */
    public static String mark(final int style)
    {
        return switch (style)
        {
            case GOOD -> "+ ";
            case WARN -> "! ";
            default -> "";
        };
    }

    /**
     * The next row that has a button, going {@code dir} (+1 down, -1 up) from {@code from}; from -1 going down it is the
     * first one, going up the last one. Returns {@code from} when there is none further, and -1 when no row has a button.
     */
    public static int step(final List<Boolean> buttons, final int from, final int dir)
    {
        final int n = buttons.size();
        if (buttons.stream().noneMatch(Boolean::booleanValue))
        {
            return -1;
        }
        int i = from < 0 || from >= n ? (dir > 0 ? -1 : n) : from;
        while (true)
        {
            i += dir > 0 ? 1 : -1;
            if (i < 0 || i >= n)
            {
                return from >= 0 && from < n && buttons.get(from) ? from : -1;
            }
            if (buttons.get(i))
            {
                return i;
            }
        }
    }

    /** The smallest scale a button label is shrunk to so that a long translation still fits its button. */
    public static final double MIN_LABEL_SCALE = 0.45;

    /**
     * The scale for a button label {@code width} pixels wide (at scale 1) on a button {@code room} wide: the layout's own
     * scale while it fits with 2 pixels each side, else smaller, but never below {@link #MIN_LABEL_SCALE}.
     */
    public static double labelScale(final int width, final int room, final double scale)
    {
        if (width <= 0 || width * scale <= room - 4)
        {
            return scale;
        }
        return Math.max(MIN_LABEL_SCALE, (room - 4) / (double) width);
    }

    /** The scroll that shows row {@code index} whole in a list {@code view} high now scrolled to {@code scroll}. */
    public static double scrollTo(final int index, final int view, final double scroll)
    {
        if (index < 0)
        {
            return scroll;
        }
        final int top = index * ROW_HEIGHT;
        final int bottom = top + ROW_HEIGHT;
        if (top < scroll)
        {
            return top;
        }
        if (bottom > scroll + view)
        {
            return bottom - view;
        }
        return scroll;
    }
}
