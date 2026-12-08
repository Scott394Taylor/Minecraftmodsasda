package com.aexm.colonynations.ledger.config;

import com.aexm.colonynations.ledger.book.BookAccess;
import com.aexm.colonynations.ledger.book.BookLayout;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Display options of the Realm Ledger for this player's client (docs/ledger/design.md section 6), in
 * {@code colonynations-ledger-client.toml}. They change only how the book is drawn, never what the world does.
 */
public final class LedgerClientConfig
{
    public static final String FILE = "colonynations-ledger-client.toml";

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<BookLayout.Choice> LAYOUT;
    public static final ModConfigSpec.BooleanValue ANIMATIONS;
    public static final ModConfigSpec.BooleanValue TOASTS;
    public static final ModConfigSpec.DoubleValue HUD_SCALE;
    public static final ModConfigSpec.DoubleValue HUD_OPACITY;
    public static final ModConfigSpec.BooleanValue HUD_LEFT;
    public static final ModConfigSpec.IntValue HUD_TOP;
    /** Phase 6 part 2 (spec 09 section 5.3, design section 23). */
    public static final ModConfigSpec.EnumValue<BookAccess.TextSize> TEXT_SIZE;
    public static final ModConfigSpec.EnumValue<BookAccess.Palette> PALETTE;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("ledger");
        LAYOUT = b.comment("AUTO: two pages when they fit the screen at full size, else one page. SPREAD or SINGLE: always that layout.")
            .defineEnum("layout", BookLayout.Choice.AUTO);
        ANIMATIONS = b.comment("Animate page turns (render only; any click skips it).").define("animations", true);
        HUD_SCALE = b.comment("Size of the pinned trackers on the HUD.").defineInRange("hudScale", 1.0, 0.5, 2.0);
        HUD_OPACITY = b.comment("Opacity of the pinned trackers (0.1 to 1).").defineInRange("hudOpacity", 0.8, 0.1, 1.0);
        HUD_LEFT = b.comment("Draw the trackers on the left edge instead of the right.").define("hudLeft", false);
        HUD_TOP = b.comment("Distance of the first tracker from the top of the screen, in GUI pixels (52 clears two rows of effect icons).")
            .defineInRange("hudTop", 52, 0, 2000);
        TOASTS = b.comment("Show a toast when a Critical alert arrives (the alert stays on Today either way).").define("toasts", true);
        TEXT_SIZE = b.comment("Size of the book's page text: SMALL, NORMAL (as before), LARGE or LARGEST. Larger text shows fewer lines per row.")
            .defineEnum("textSize", BookAccess.TextSize.NORMAL);
        PALETTE = b.comment("Colours of good and bad lines: STANDARD (green and red) or COLORBLIND (blue and vermillion, Okabe and Ito).",
                "Either way a good line starts with + and a warning with !.")
            .defineEnum("palette", BookAccess.Palette.STANDARD);
        b.pop();
        SPEC = b.build();
    }

    private LedgerClientConfig()
    {
    }

    public static BookLayout.Choice layout()
    {
        return SPEC.isLoaded() ? LAYOUT.get() : BookLayout.Choice.AUTO;
    }

    public static boolean animations()
    {
        return !SPEC.isLoaded() || ANIMATIONS.get();
    }

    public static double hudScale()
    {
        return SPEC.isLoaded() ? HUD_SCALE.get() : 1.0;
    }

    public static double hudOpacity()
    {
        return SPEC.isLoaded() ? HUD_OPACITY.get() : 0.8;
    }

    public static boolean hudLeft()
    {
        return SPEC.isLoaded() && HUD_LEFT.get();
    }

    public static int hudTop()
    {
        return SPEC.isLoaded() ? HUD_TOP.get() : 52;
    }

    public static boolean toasts()
    {
        return !SPEC.isLoaded() || TOASTS.get();
    }

    public static void setToasts(final boolean on)
    {
        if (SPEC.isLoaded())
        {
            TOASTS.set(on);
            TOASTS.save();
        }
    }

    /** Saves a changed option (the Settings chapter's buttons). */
    public static void setLayout(final BookLayout.Choice choice)
    {
        if (SPEC.isLoaded())
        {
            LAYOUT.set(choice);
            LAYOUT.save();
        }
    }

    public static void setAnimations(final boolean on)
    {
        if (SPEC.isLoaded())
        {
            ANIMATIONS.set(on);
            ANIMATIONS.save();
        }
    }

    public static BookAccess.TextSize textSize()
    {
        return SPEC.isLoaded() ? TEXT_SIZE.get() : BookAccess.TextSize.NORMAL;
    }

    public static BookAccess.Palette palette()
    {
        return SPEC.isLoaded() ? PALETTE.get() : BookAccess.Palette.STANDARD;
    }

    public static void setTextSize(final BookAccess.TextSize size)
    {
        if (SPEC.isLoaded())
        {
            TEXT_SIZE.set(size);
            TEXT_SIZE.save();
        }
    }

    public static void setPalette(final BookAccess.Palette palette)
    {
        if (SPEC.isLoaded())
        {
            PALETTE.set(palette);
            PALETTE.save();
        }
    }
}
