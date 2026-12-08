package com.aexm.colonynations.faction;

import java.util.List;

/**
 * The shared keybind registry the Factions specs ask for (spec 00 "KEYBIND REGISTRY", spec 02 section 5.1): every key
 * an in-house addon adds, with its default, and the keys found taken in Scott's pack. Pure data, no Minecraft
 * classes, so it is unit-tested. docs/factions/keybinds.md explains each entry and how the defaults were checked.
 * <p>
 * Key names use Minecraft's own option names ({@code key.keyboard.comma}, {@code key.mouse.4}), the form
 * {@code options.txt} stores them in. A modifier is written in front, as NeoForge stores it ({@code SHIFT} plus key).
 */
public final class KeybindRegistry
{
    /** One key an in-house addon registers. */
    public record Entry(String mod, String id, String defaultKey, String modifier, String purpose)
    {
    }

    /** A key taken by another mod in the pack, from Scott's options.txt or a mod's own page. */
    public record Taken(String key, String takenBy, String source)
    {
    }

    /** The default of a key that is not bound (Minecraft's option name for GLFW_KEY_UNKNOWN). */
    public static final String UNBOUND = "key.keyboard.unknown";

    /** Every key the in-house addons register, with its default after the 2026-12-06 conflict check. */
    public static final List<Entry> IN_HOUSE = withChapterKeys(List.of(
        new Entry("colonynations", "key.colonynations.panel", "key.keyboard.comma", "", "Realm Ledger (spec 09 D-L3; Faction panel while the Ledger is off)"),
        new Entry("colonynations", "key.colonynations.territory_layer", "key.keyboard.semicolon", "", "Territory layer on or off (spec 03 section 3.1)"),
        new Entry("colonynations", "key.colonynations.territory_map", "key.keyboard.f6", "", "Schematic territory map without Xaero (spec 03 Phase 2)"),
        new Entry("colonyrelations", "key.colonyrelations.talk", "key.mouse.4", "", "Talk to the citizen under the crosshair")));
    // key.colonyrelations.journal (Shift + Left Alt) was retired in Colony Relations 0.7.0-singleplayer (PR 164): the
    // Journal is the Realm Ledger's People chapter (single-player audit section 4).

    /** Spec 09 section 7: one Realm Ledger key per chapter, unbound by default (Ledger Phase 3c). */
    private static List<Entry> withChapterKeys(final List<Entry> base)
    {
        final java.util.ArrayList<Entry> out = new java.util.ArrayList<>(base);
        for (final com.aexm.colonynations.ledger.book.Chapter c : com.aexm.colonynations.ledger.book.Chapter.values())
        {
            out.add(new Entry("colonynations", "key.colonynations.ledger." + c.id(), UNBOUND, "", "Realm Ledger at the " + c.id() + " chapter"));
        }
        return List.copyOf(out);
    }

    /**
     * Keys the specs or the pack say are taken. K and J: Xaero's World Map x MineColonies (spec 02 section 3, its
     * listing). The rest come from Scott's options.txt (read 2026-12-06, file dated 06:51 UTC): every letter A to Z is
     * bound there by some mod, so no letter is free.
     */
    public static final List<Taken> TAKEN = List.of(
        new Taken("key.keyboard.k", "Xaero's World Map x MineColonies (claim areas)", "spec 02 section 3"),
        new Taken("key.keyboard.j", "Xaero's World Map x MineColonies (building icons)", "spec 02 section 3"),
        new Taken("key.keyboard.o", "Iris (shader pack selection)", "Scott's options.txt"),
        new Taken("key.keyboard.g", "Fyrd 'N Fealty", "Scott's options.txt"));

    private KeybindRegistry()
    {
    }

    /** The registry entry for a key mapping id, or null. */
    public static Entry entry(final String id)
    {
        for (final Entry e : IN_HOUSE)
        {
            if (e.id().equals(id))
            {
                return e;
            }
        }
        return null;
    }

    /** Who takes {@code key} according to {@link #TAKEN}, or null when nothing listed takes it. */
    public static Taken takenBy(final String key)
    {
        for (final Taken t : TAKEN)
        {
            if (t.key().equals(key))
            {
                return t;
            }
        }
        return null;
    }

    /**
     * Two in-house entries with the same key and modifier: a conflict inside our own addons. Empty when the registry
     * is consistent (a unit test keeps it that way).
     */
    public static List<String> internalConflicts()
    {
        final java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < IN_HOUSE.size(); i++)
        {
            for (int j = i + 1; j < IN_HOUSE.size(); j++)
            {
                final Entry a = IN_HOUSE.get(i);
                final Entry b = IN_HOUSE.get(j);
                if (!UNBOUND.equals(a.defaultKey()) && a.defaultKey().equals(b.defaultKey()) && a.modifier().equals(b.modifier()))
                {
                    out.add(a.id() + " = " + b.id());
                }
            }
        }
        return out;
    }
}
