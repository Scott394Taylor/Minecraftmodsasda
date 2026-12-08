package com.aexm.colonynations.overhaul.config;

import com.aexm.colonynations.overhaul.region.RegionParams;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * World settings of the Settlement and Diplomacy Overhaul (spec 10; docs/overhaul/design.md section 0 "Toggles" and
 * section 1.1), in their own file {@code colonynations-overhaul-server.toml} so the overhaul never edits the shared
 * Colony Nations server config (the Realm Ledger does the same, D-L15). Like every SERVER config it is read from the
 * game's {@code config/} folder unless the world has its own copy in {@code <world>/serverconfig/}. Each phase adds the
 * switches of the systems it builds; with a switch off that system leaves today's behaviour in place (Rule 8).
 */
public final class OverhaulConfig
{
    public static final String FILE = "colonynations-overhaul-server.toml";
    /**
     * GameTest servers set this to false (build.gradle): regions are then generated only for cells a test asks for, so
     * the other tests' settlements do not keep the region thread busy.
     */
    public static final String AUTO_PLAN_PROPERTY = "colonynations.overhaul.autoPlan";

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.BooleanValue REGIONS;
    public static final ModConfigSpec.IntValue BUDGET_MICROS;
    public static final ModConfigSpec.IntValue PLAN_RADIUS_CELLS;
    public static final ModConfigSpec.IntValue PARCEL_CHUNKS;
    public static final ModConfigSpec.IntValue CELL_CHUNKS;
    public static final ModConfigSpec.IntValue CELL_MARGIN;
    public static final ModConfigSpec.IntValue SITE_CANDIDATES;
    public static final ModConfigSpec.IntValue MAX_REGION_CHUNKS;
    public static final ModConfigSpec.IntValue COAST_REACH;
    public static final ModConfigSpec.IntValue ISLAND_MIN_PARCELS;
    public static final ModConfigSpec.DoubleValue LEVELLED_ROUGHNESS;

    static
    {
        final ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("overhaul");
        ENABLED = b.comment("Factions module 10 (Settlement and Diplomacy Overhaul, docs/overhaul/design.md): master switch. Off: every",
                "system of the overhaul is off and Colony Nations behaves as before it (Rule 8). Saved overhaul data stays in the world.")
            .define("enabled", true);
        REGIONS = b.comment("Regions and provinces (design section 1): the land is divided into regions of about 48 chunks, grouped into",
                "provinces, generated from the world seed on a background thread without loading chunks. Off: nothing is generated and",
                "Territory 03's influence model stays in charge (D-V1).")
            .define("regions", true);
        BUDGET_MICROS = b.comment("Server-thread time the overhaul may use in one tick, in microseconds (design 13.3). Work left over waits",
                "for the next tick.")
            .defineInRange("budgetMicros", 1000, 100, 20_000);
        b.push("regionGen");
        PLAN_RADIUS_CELLS = b.comment("Region cells generated ahead of each player, in cells on each side of the player's cell (design 1.1).",
                "Cells holding a settlement are always generated.")
            .defineInRange("planRadiusCells", 2, 0, 6);
        PARCEL_CHUNKS = b.comment("Terrain is estimated once per parcel of this many chunks on a side (design 1.1). Fixed for a dimension",
                "at its first generation: a change applies only to worlds or dimensions that have no regions yet.")
            .defineInRange("parcelChunks", 2, 1, 8);
        CELL_CHUNKS = b.comment("A site cell is this many chunks on a side and holds at most one region site, so regions are about",
                "this wide. Fixed for a dimension at its first generation, as parcelChunks.")
            .defineInRange("cellChunks", 48, 16, 128);
        CELL_MARGIN = b.comment("Candidate sites stand at least this many chunks inside their cell, so neighbouring sites are at",
                "least twice this far apart.")
            .defineInRange("cellMargin", 8, 0, 32);
        SITE_CANDIDATES = b.comment("Candidate sites scored per cell; the most suitable becomes the region's site.")
            .defineInRange("siteCandidates", 6, 1, 16);
        MAX_REGION_CHUNKS = b.comment("A region grows at most this many chunks from its site (Chebyshev). Land farther than this from",
                "every site belongs to no region.")
            .defineInRange("maxRegionChunks", 40, 8, 128);
        COAST_REACH = b.comment("Sea farther than this many chunks from land belongs to no region (spec 1.1: open ocean is unowned).")
            .defineInRange("coastReach", 3, 0, 16);
        ISLAND_MIN_PARCELS = b.comment("Land reached only across water becomes its own region and province when it has at least this many",
                "parcels (16 parcels of 2 x 2 chunks = 64 chunks); smaller islets stay with the region that reached them.")
            .defineInRange("islandMinParcels", 16, 1, 1024);
        LEVELLED_ROUGHNESS = b.comment("A candidate site rougher than this (standard deviation of the surface, in blocks) scores 0, the",
                "founding limit of the AI site screen (docs/17-founding-sites.md).")
            .defineInRange("levelledRoughness", 7.0, 1.0, 64.0);
        b.pop();
        b.pop();
        SPEC = b.build();
    }

    private OverhaulConfig()
    {
    }

    public static boolean loaded()
    {
        return SPEC.isLoaded();
    }

    public static boolean enabled()
    {
        return !loaded() || ENABLED.get();
    }

    /** Regions and provinces are generated and owned (design 1). */
    public static boolean regions()
    {
        return enabled() && (!loaded() || REGIONS.get());
    }

    public static int budgetMicros()
    {
        return loaded() ? BUDGET_MICROS.get() : 1000;
    }

    public static int planRadiusCells()
    {
        return loaded() ? PLAN_RADIUS_CELLS.get() : 2;
    }

    /** Cells around players are generated on their own (false on GameTest servers, see {@link #AUTO_PLAN_PROPERTY}). */
    public static boolean autoPlan()
    {
        return !"false".equals(System.getProperty(AUTO_PLAN_PROPERTY));
    }

    /** Geometry and limits from this config; the weights are the defaults until the datapack's are applied. */
    public static RegionParams regionParams()
    {
        final RegionParams d = RegionParams.defaults();
        if (!loaded())
        {
            return d;
        }
        return new RegionParams(PARCEL_CHUNKS.get(), CELL_CHUNKS.get(), CELL_MARGIN.get(), SITE_CANDIDATES.get(), MAX_REGION_CHUNKS.get(),
            COAST_REACH.get(), ISLAND_MIN_PARCELS.get(), LEVELLED_ROUGHNESS.get(), d.roughnessFull(), d.wFlat(), d.wWater(), d.wBiome(),
            d.wResources()).normalized();
    }
}
