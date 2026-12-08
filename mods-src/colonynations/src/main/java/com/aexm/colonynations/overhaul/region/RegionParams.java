package com.aexm.colonynations.overhaul.region;

/**
 * The numbers region generation runs on (spec 10 section 1.1; docs/overhaul/design.md section 1.1). Geometry comes from
 * the server config ({@code overhaul.regions}); the suitability weights come from the datapack ({@code region_gen/}).
 * Pure.
 *
 * @param parcelChunks      a parcel is this many chunks on a side; terrain is estimated once per parcel (design: 2)
 * @param cellChunks        a site cell is this many chunks on a side and holds at most one region site (48)
 * @param cellMargin        candidate sites stand at least this many chunks inside their cell (8)
 * @param siteCandidates    candidate sites drawn per cell (6)
 * @param maxRegionChunks   a site's region grows at most this far, Chebyshev, in chunks (40)
 * @param coastReach        an ocean parcel farther than this from land (chunks) belongs to no region (3)
 * @param islandMinParcels  an overseas land group of at least this many parcels is its own region (16)
 * @param levelledRoughness a candidate rougher than this (blocks, standard deviation) scores 0 (7.0, docs/17)
 * @param roughnessFull     roughness at which "flat" reaches 0 (8.0)
 * @param wFlat             suitability weight of flat ground (0.35)
 * @param wWater            weight of fresh water (0.25)
 * @param wBiome            weight of the biome's habitability (0.20)
 * @param wResources        weight of resources (0.20)
 */
public record RegionParams(int parcelChunks, int cellChunks, int cellMargin, int siteCandidates, int maxRegionChunks, int coastReach,
                           int islandMinParcels, double levelledRoughness, double roughnessFull, double wFlat, double wWater, double wBiome,
                           double wResources)
{
    /** Parcels on each side of a candidate in its suitability window (5 x 5 parcels). */
    public static final int SCORE_RADIUS = 2;

    public static RegionParams defaults()
    {
        return new RegionParams(2, 48, 8, 6, 40, 3, 16, 7.0, 8.0, 0.35, 0.25, 0.20, 0.20);
    }

    /**
     * The same numbers made consistent: a cell is a whole number of parcels (rounded up), the margin leaves room for a
     * candidate, every count is at least 1.
     */
    public RegionParams normalized()
    {
        final int p = Math.max(1, parcelChunks);
        int c = Math.max(p * 2, cellChunks);
        if (c % p != 0)
        {
            c += p - c % p;
        }
        final int margin = Math.max(0, Math.min(cellMargin, (c - 1) / 2));
        return new RegionParams(p, c, margin, Math.max(1, siteCandidates), Math.max(p, maxRegionChunks), Math.max(0, coastReach),
            Math.max(1, islandMinParcels), levelledRoughness, roughnessFull <= 0 ? 8.0 : roughnessFull, wFlat, wWater, wBiome, wResources);
    }

    /** The same weights and limits with another geometry (a saved store keeps the geometry it was generated with). */
    public RegionParams withGeometry(final int parcel, final int cell)
    {
        return new RegionParams(parcel, cell, cellMargin, siteCandidates, maxRegionChunks, coastReach, islandMinParcels, levelledRoughness,
            roughnessFull, wFlat, wWater, wBiome, wResources).normalized();
    }

    /** The same geometry and limits with the datapack's weights. */
    public RegionParams withWeights(final double flat, final double water, final double biome, final double resources, final double full)
    {
        return new RegionParams(parcelChunks, cellChunks, cellMargin, siteCandidates, maxRegionChunks, coastReach, islandMinParcels,
            levelledRoughness, full, flat, water, biome, resources).normalized();
    }

    /** Parcels on a side of a site cell. */
    public int cellParcels()
    {
        return cellChunks / parcelChunks;
    }

    /** A site's region window: parcels on each side of the site (maxRegionChunks rounded up to parcels). */
    public int windowParcels()
    {
        return (maxRegionChunks + parcelChunks - 1) / parcelChunks;
    }

    /** Parcels within which an ocean parcel must have land to belong to a region (coastReach rounded up to parcels). */
    public int coastParcels()
    {
        return (coastReach + parcelChunks - 1) / parcelChunks;
    }

    /**
     * How many cells on each side of a parcel's cell can hold a site whose window reaches the parcel. A site in the cell
     * {@code r} cells away stands at least {@code (r - 1) x cellChunks + cellMargin + 1} chunks from any chunk of this
     * cell, so with the defaults (48, 8, 40) only the 3 x 3 cells around can reach; design 1.1 names the 5 x 5 cells, the
     * farther ones never reach.
     */
    public int cellReach()
    {
        return 1 + Math.max(0, (maxRegionChunks - cellMargin - 1 + parcelChunks) / cellChunks);
    }

    /** Text that changes when any number that shapes the regions changes (saved with the store). */
    public String signature()
    {
        return parcelChunks + "," + cellChunks + "," + cellMargin + "," + siteCandidates + "," + maxRegionChunks + "," + coastReach + ","
            + islandMinParcels + "," + levelledRoughness + "," + roughnessFull + "," + wFlat + "," + wWater + "," + wBiome + "," + wResources;
    }
}
