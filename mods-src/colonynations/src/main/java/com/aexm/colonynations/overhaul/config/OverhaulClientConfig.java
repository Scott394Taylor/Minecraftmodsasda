package com.aexm.colonynations.overhaul.config;

import com.aexm.colonynations.overhaul.map.RegionLines;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * How this player's client draws the overhaul's map layer (design 1.3), in its own file
 * {@code colonynations-overhaul-client.toml}. It changes only the drawing; what is sent is the server's
 * {@code overhaul.mapSync}. The layer shows with Territory 03's layer (the territory layer key switches both).
 */
public final class OverhaulClientConfig
{
    public static final String FILE = "colonynations-overhaul-client.toml";
    /** Defaults: a light neutral grey for regions, a parchment gold for provinces. */
    public static final int REGION_RGB = 0xB4B4B4;
    public static final int PROVINCE_RGB = 0xE8D28C;

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue LINES;
    public static final ModConfigSpec.IntValue REGION_OPACITY;
    public static final ModConfigSpec.IntValue PROVINCE_OPACITY;
    public static final ModConfigSpec.IntValue TINT_OPACITY;
    public static final ModConfigSpec.BooleanValue NAMES;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("overhaul");
        b.push("map");
        LINES = b.comment("Draw region and province lines on Xaero's World Map and Minimap and the schematic map (F6).").define("showLines", true);
        REGION_OPACITY = b.comment("Opacity of a region line, in percent (drawn on one side of the boundary).").defineInRange("regionLineOpacity", 45, 0, 100);
        PROVINCE_OPACITY = b.comment("Opacity of a province line, in percent (drawn on both sides, so it reads thicker).")
            .defineInRange("provinceLineOpacity", 85, 0, 100);
        TINT_OPACITY = b.comment("Tint in the owner's colour over the rest of an owned region (land outside its borders), in percent.")
            .defineInRange("ownedRegionTint", 10, 0, 100);
        NAMES = b.comment("Show names and resource icons of explored, unclaimed regions on the schematic map (F6).").define("showNames", true);
        b.pop();
        b.pop();
        SPEC = b.build();
    }

    private OverhaulClientConfig()
    {
    }

    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    private static int alpha(final int percent)
    {
        return Math.round(Math.max(0, Math.min(100, percent)) * 2.55f);
    }

    public static boolean names()
    {
        return !loaded() || NAMES.get();
    }

    /** The current style (the caller memoizes it). */
    public static RegionLines.Style style()
    {
        if (!loaded())
        {
            return new RegionLines.Style(true, alpha(45) << 24 | REGION_RGB, alpha(85) << 24 | PROVINCE_RGB, alpha(10));
        }
        return new RegionLines.Style(LINES.get(), alpha(REGION_OPACITY.get()) << 24 | REGION_RGB, alpha(PROVINCE_OPACITY.get()) << 24 | PROVINCE_RGB,
            alpha(TINT_OPACITY.get()));
    }
}
