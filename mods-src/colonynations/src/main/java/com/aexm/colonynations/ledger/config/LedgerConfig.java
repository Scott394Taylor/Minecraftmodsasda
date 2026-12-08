package com.aexm.colonynations.ledger.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * World settings of the Realm Ledger (spec 09; docs/ledger/design.md sections 1 and 6), in their own file
 * {@code colonynations-ledger-server.toml} so the Ledger never edits the shared Colony Nations server config. Like every
 * SERVER config it is read from the game's {@code config/} folder unless the world has its own copy in
 * {@code <world>/serverconfig/} (docs/ledger/ground-truth.md section 8).
 */
public final class LedgerConfig
{
    public static final String FILE = "colonynations-ledger-server.toml";

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.BooleanValue PAUSE_WHILE_OPEN;
    public static final ModConfigSpec.BooleanValue GIVE_BOOK;
    public static final ModConfigSpec.IntValue CHRONICLE_DAYS;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("ledger");
        ENABLED = b.comment("Factions module 09 (Realm Ledger, docs/ledger/design.md): the Faction panel key opens the Realm Ledger, a book",
                "with every faction-wide screen. Off: the key opens the Faction panel as before, the book item does nothing and every",
                "earlier screen works as it did (D-L14).").define("enabled", true);
        PAUSE_WHILE_OPEN = b.comment("In a single-player world that is not open to LAN, the game pauses while the book is open (D-L4), as",
                "vanilla menus do. Off: the world keeps running behind the book.").define("pauseWhileOpen", true);
        GIVE_BOOK = b.comment("Give each player one Realm Ledger book the first time they belong to a faction (D-L7). The key works without it.")
            .define("giveBook", true);
        CHRONICLE_DAYS = b.comment("Realm days the Chronicle keeps every entry in full; older entries become one count per chapter and",
                "30-day month (D-L9).").defineInRange("chronicleDays", 120, 10, 3650);
        b.pop();
        SPEC = b.build();
    }

    private LedgerConfig()
    {
    }

    public static boolean enabled()
    {
        return !SPEC.isLoaded() || ENABLED.get();
    }

    public static boolean pauseWhileOpen()
    {
        return !SPEC.isLoaded() || PAUSE_WHILE_OPEN.get();
    }

    public static int chronicleDays()
    {
        return SPEC.isLoaded() ? CHRONICLE_DAYS.get() : 120;
    }

    public static boolean giveBook()
    {
        return enabled() && (!SPEC.isLoaded() || GIVE_BOOK.get());
    }
}
