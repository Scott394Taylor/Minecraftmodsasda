package com.aexm.colonynations.ledger.book;

import java.util.Locale;

/**
 * The Realm Ledger's chapters (spec 09 section 2; docs/ledger/design.md section 4). The order is the table of contents
 * and the ribbon order. {@link #phase} is the Ledger phase that fills the chapter with its pages (docs/ledger/roadmap.md);
 * until then the chapter has only its cover. Pure: no Minecraft classes.
 */
public enum Chapter
{
    TODAY("", 0xFFB08D3C, "2"),
    REALM("I", 0xFF8E2A2A, "2"),
    SETTLEMENTS("II", 0xFF4E6B2E, "3a"),
    GOVERNMENT("III", 0xFF6A3F8C, "3a"),
    DIPLOMACY("IV", 0xFF2F5E8E, "2"),
    WAR("V", 0xFF5A1E1E, "3a"),
    TERRITORY("VI", 0xFF3E7D6B, "3b"),
    ECONOMY("VII", 0xFF2E7D32, "3b"),
    FAITH("VIII", 0xFFC9A227, "3b"),
    LOGISTICS("IX", 0xFF7A5230, "3b"),
    PEOPLE("X", 0xFFB5546B, "3b"),
    CHRONICLE("XI", 0xFF4A4A4A, "4"),
    CODEX("XII", 0xFF1F3B57, "5"),
    INDEX("", 0xFF8A7F6A, "5"),
    SETTINGS("", 0xFF5C5C5C, "1");

    private final String numeral;
    private final int ribbon;
    private final String phase;

    Chapter(final String numeral, final int ribbon, final String phase)
    {
        this.numeral = numeral;
        this.ribbon = ribbon;
        this.phase = phase;
    }

    /** Link id of the chapter, for example "realm". */
    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Roman numeral of a numbered chapter (I to XII), "" for Today, Index and Settings. */
    public String numeral()
    {
        return numeral;
    }

    /** Ribbon colour, ARGB (our own colours; the design system of Phase 6 may change them). */
    public int ribbon()
    {
        return ribbon;
    }

    /** The Ledger phase that fills this chapter, as the roadmap names it ("3a"); Phase 1 builds every cover. */
    public String phase()
    {
        return phase;
    }

    /** Translation key of the chapter title. */
    public String titleKey()
    {
        return "colonynations.ledger.chapter." + id();
    }

    /** Translation key of the one-line description on the chapter cover and in the contents. */
    public String descKey()
    {
        return "colonynations.ledger.chapter." + id() + ".desc";
    }

    /** The chapter with this link id, or null. */
    public static Chapter byId(final String id)
    {
        if (id == null)
        {
            return null;
        }
        for (final Chapter c : values())
        {
            if (c.id().equals(id))
            {
                return c;
            }
        }
        return null;
    }

    /** The chapter {@code step} places after this one in the contents, wrapping around. */
    public Chapter step(final int step)
    {
        final int n = values().length;
        return values()[Math.floorMod(ordinal() + step, n)];
    }
}
