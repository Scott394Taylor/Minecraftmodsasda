package com.aexm.colonynations.ledger.config;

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
}
