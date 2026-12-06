package com.aexm.colonynations.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Client settings of the territory layer (spec 03 sections 3.1 and 3.2; docs/territory/design.md section 8.6), in
 * {@code colonynations-client.toml}. They change only how this player's client draws what the server sent; what the
 * server sends is decided by the server config ({@code territory.sync}).
 */
public final class TerritoryClientConfig
{
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue LAYER;
    public static final ModConfigSpec.BooleanValue CONTESTED;
    public static final ModConfigSpec.BooleanValue MARKERS;
    public static final ModConfigSpec.BooleanValue TOOLTIPS;
    public static final ModConfigSpec.IntValue FILL_OPACITY;
    public static final ModConfigSpec.IntValue BORDER_OPACITY;
    public static final ModConfigSpec.IntValue OUTLINE_WIDTH;
    public static final ModConfigSpec.IntValue MAP_CHUNK_PIXELS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> COLOR_OVERRIDES;
    public static final ModConfigSpec.BooleanValue MINIMAP;
    public static final ModConfigSpec.BooleanValue TOAST;
    public static final ModConfigSpec.IntValue TOAST_COOLDOWN;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("territory");
        LAYER = b.comment("Show faction territory on Xaero's World Map and the schematic map when the game starts (the territory layer key,",
            "semicolon by default, switches it for the session).").define("showLayer", true);
        CONTESTED = b.comment("Draw contested chunks in stripes of both factions' colours (spec 03 section 3.1).").define("showContested", true);
        MARKERS = b.comment("Show settlement markers (capital, settlement) on the schematic map.").define("showMarkers", true);
        TOOLTIPS = b.comment("Show the faction under the cursor (name, government, relation, nearest settlement, contested) on the maps.")
            .define("showTooltips", true);
        FILL_OPACITY = b.comment("Opacity of the fill in the faction colour, in percent (spec 03 section 3.2: about 30).")
            .defineInRange("fillOpacity", 30, 0, 100);
        BORDER_OPACITY = b.comment("Opacity of the outline along a territory's outer edge, in percent.").defineInRange("borderOpacity", 90, 0, 100);
        OUTLINE_WIDTH = b.comment("Outline width in pixels on the schematic map (spec 03 section 3.2: 2). Xaero's map draws its own edge width.")
            .defineInRange("outlineWidth", 2, 1, 4);
        MAP_CHUNK_PIXELS = b.comment("Starting zoom of the schematic map: pixels per chunk (the mouse wheel changes it).")
            .defineInRange("mapChunkPixels", 6, 1, 32);
        COLOR_OVERRIDES = b.comment("Your own colour for a faction, as \"faction_id=#RRGGBB\" (for example \"n12=#3366ff\"); others keep theirs.")
            .defineListAllowEmpty("colorOverrides", List.of(), () -> "n1=#3366ff", o -> o instanceof String s && parse(s) != null);
        MINIMAP = b.comment("Also draw the territory layer on Xaero's Minimap, when it is installed (spec 03 section 3.5).").define("showOnMinimap", true);
        TOAST = b.comment("Show \"You are entering [Faction]\" when you cross into a faction's territory (spec 03 section 3.5).")
            .define("enteringToast", true);
        TOAST_COOLDOWN = b.comment("Seconds after leaving a faction's land before entering it again shows the toast again (walking along a",
            "ragged border shows it once).").defineInRange("enteringToastCooldownSeconds", 30, 0, 3600);
        b.pop();
        SPEC = b.build();
    }

    private TerritoryClientConfig()
    {
    }

    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    /** Percent to an alpha of 0 to 255. */
    public static int alpha(final int percent)
    {
        return Math.round(Math.max(0, Math.min(100, percent)) * 2.55f);
    }

    /** The colour overrides, faction id to 0xRRGGBB (empty when the config is not loaded). */
    public static Map<String, Integer> overrides()
    {
        final Map<String, Integer> out = new HashMap<>();
        if (!loaded())
        {
            return out;
        }
        for (final String s : COLOR_OVERRIDES.get())
        {
            final Object[] p = parse(s);
            if (p != null)
            {
                out.put((String) p[0], (Integer) p[1]);
            }
        }
        return out;
    }

    /** {@code "id=#RRGGBB"} to {id, rgb}, or null. */
    static Object[] parse(final String s)
    {
        final int eq = s.indexOf('=');
        if (eq <= 0)
        {
            return null;
        }
        String hex = s.substring(eq + 1).trim().toLowerCase(Locale.ROOT);
        if (hex.startsWith("#"))
        {
            hex = hex.substring(1);
        }
        if (hex.length() != 6)
        {
            return null;
        }
        try
        {
            return new Object[] {s.substring(0, eq).trim(), Integer.parseInt(hex, 16)};
        }
        catch (final NumberFormatException e)
        {
            return null;
        }
    }
}
