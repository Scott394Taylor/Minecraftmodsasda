package com.aexm.colonynations.ledger.imc;

import com.aexm.colonynations.ledger.book.Chapter;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/**
 * The Realm Ledger's IMC contract for other mods, version {@link #API} (docs/ledger/design.md sections 3 and 13, D-L13,
 * D-L26). Colony Freight, Colony Relations and Colony Minds are separate jars, so they register pages over NeoForge
 * InterModComms with JDK types and Minecraft's {@code Component} only, and neither side needs the other on its
 * classpath. Pure: this class checks a payload; {@link LedgerImc} reads the messages and turns blocks into Ledger blocks.
 * <p>
 * Method {@value #METHOD}; payload a {@code Map<String, Object>}:
 * <ul>
 * <li>{@code api}: Integer {@value #API};</li>
 * <li>{@code chapter}: "logistics" or "people" (the chapters other mods fill; the rest belong to Colony Nations' modules);</li>
 * <li>{@code page}: page id {@code [a-z0-9_]{1,32}} ("cover" for the chapter's first page);</li>
 * <li>{@code parent}: optional page id the breadcrumb leads to (default "cover", none for the cover);</li>
 * <li>{@code title}: optional {@code Component}, or a String translation key;</li>
 * <li>{@code provider}: {@code BiFunction<ServerPlayer, Map<String, String>, List<Map<String, Object>>>}, called on the
 * server thread with the reading player and the context keys {@value #ENTITY}, {@value #ACTION}, {@value #DAY} and
 * {@value #FACTION} (the player's faction id, "" without one). It returns the page's blocks, each a map with
 * {@code text} (Component or translation key; required), {@code style} (Integer 0 plain, 1 header, 2 good, 3 warning,
 * 4 muted), {@code link} (a Ledger link such as "people/family/12"), {@code action} (sent back to this provider when
 * pressed, re-checked there; at most 200 characters) and {@code label} (the button's Component or translation key).
 * The provider must show the player only what that player may see.</li>
 * </ul>
 */
public final class ImcContract
{
    public static final String METHOD = "ledger_register";
    public static final int API = 1;
    public static final List<Chapter> OPEN_CHAPTERS = List.of(Chapter.LOGISTICS, Chapter.PEOPLE);

    public static final String ENTITY = "entity";
    public static final String ACTION = "action";
    public static final String DAY = "day";
    public static final String FACTION = "faction";

    static final int MAX_ACTION = 200;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");

    private ImcContract()
    {
    }

    /** Why a payload is refused, or null when it is a valid version 1 registration. */
    public static String problem(final Object payload)
    {
        if (!(payload instanceof Map<?, ?> map))
        {
            return "payload is not a java.util.Map";
        }
        if (!(map.get("api") instanceof Integer api) || api != API)
        {
            return "api is not " + API;
        }
        final Chapter chapter = map.get("chapter") instanceof String s ? Chapter.byId(s) : null;
        if (chapter == null || !OPEN_CHAPTERS.contains(chapter))
        {
            return "chapter must be one of logistics, people";
        }
        if (!(map.get("page") instanceof String page) || !ID.matcher(page).matches())
        {
            return "page id must match [a-z0-9_]{1,32}";
        }
        final Object parent = map.get("parent");
        if (parent != null && !(parent instanceof String p && ID.matcher(p).matches()))
        {
            return "parent must be a page id";
        }
        if (!(map.get("provider") instanceof BiFunction<?, ?, ?>))
        {
            return "provider is not a java.util.function.BiFunction";
        }
        return null;
    }

    public static Chapter chapter(final Map<?, ?> payload)
    {
        return Chapter.byId((String) payload.get("chapter"));
    }

    public static String page(final Map<?, ?> payload)
    {
        return (String) payload.get("page");
    }

    /** The page's parent: the given one, else the cover; a cover has none. */
    public static String parent(final Map<?, ?> payload)
    {
        final String page = page(payload);
        if ("cover".equals(page))
        {
            return null;
        }
        return payload.get("parent") instanceof String p ? p : "cover";
    }

    /** A block's style, clamped to the five styles of registry API version 1 (unknown = plain). */
    public static int style(final Object value)
    {
        return value instanceof Number n && n.intValue() >= 0 && n.intValue() <= 4 ? n.intValue() : 0;
    }

    /** A block's action: kept when it is a String of at most 200 characters that is not one of the book's client actions, else "". */
    public static String action(final Object value)
    {
        return value instanceof String s && s.length() <= MAX_ACTION && !s.startsWith("client:") ? s : "";
    }
}
