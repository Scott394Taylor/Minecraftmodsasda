package com.aexm.colonynations.ledger.book;

/**
 * Which layout the book uses (spec 09 section 1: "on narrow screens it collapses from two-page spreads to a single
 * page"; docs/ledger/ground-truth.md section 1.8). BlockUI's default render type scales a window by
 * {@code fs = min(max(screenW, 320) / w, max(screenH, 240) / h)} and draws it at scale {@code fs} when {@code fs < 1}
 * (text goes soft), else at {@code min(floor(fs), guiScale)} ({@code BOWindow.WindowRenderType.OVERSIZED_VANILLA}).
 * The spread is used while it fits at scale 1 or more; otherwise the single page. Sizes include the ribbons. Pure.
 */
public final class BookLayout
{
    /** The two-page spread: MineColonies' town hall book (374 x 243) plus the ribbons on its right edge. */
    public static final int SPREAD_WIDTH = 392;
    public static final int SPREAD_HEIGHT = 243;
    /** One page: MineColonies' builder paper (190 x 243) plus the ribbons. */
    public static final int SINGLE_WIDTH = 208;
    public static final int SINGLE_HEIGHT = 243;

    /** The player's choice in the client config. */
    public enum Choice
    {
        AUTO, SPREAD, SINGLE
    }

    private BookLayout()
    {
    }

    /** BlockUI's fit factor for a window of {@code w x h} on a screen of {@code screenW x screenH} pixels. */
    public static double fit(final int screenW, final int screenH, final int w, final int h)
    {
        return Math.min(Math.max(screenW, 320) / (double) w, Math.max(screenH, 240) / (double) h);
    }

    /** The scale BlockUI draws such a window at, with the player's GUI scale. */
    public static double scale(final int screenW, final int screenH, final int w, final int h, final double guiScale)
    {
        final double fs = fit(screenW, screenH, w, h);
        return fs < 1 ? fs : Math.min(Math.floor(fs), guiScale);
    }

    /** True: two-page spread; false: single page. */
    public static boolean spread(final Choice choice, final int screenW, final int screenH)
    {
        return switch (choice == null ? Choice.AUTO : choice)
        {
            case SPREAD -> true;
            case SINGLE -> false;
            case AUTO -> fit(screenW, screenH, SPREAD_WIDTH, SPREAD_HEIGHT) >= 1;
        };
    }
}
