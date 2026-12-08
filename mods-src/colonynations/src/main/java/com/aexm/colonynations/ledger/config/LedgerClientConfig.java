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

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("ledger");
        LAYOUT = b.comment("AUTO: two pages when they fit the screen at full size, else one page. SPREAD or SINGLE: always that layout.")
            .defineEnum("layout", BookLayout.Choice.AUTO);
        ANIMATIONS = b.comment("Animate page turns (render only; any click skips it).").define("animations", true);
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
