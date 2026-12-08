package com.aexm.colonynations.overhaul.region;

import java.util.List;

/**
 * One generated site cell (design 1.1): which region each of its parcels belongs to, and what the cell adds to each
 * region and which province each region is in. Immutable; made on the region worker, applied on the server thread.
 *
 * @param cellX    site cell x
 * @param cellZ    site cell z
 * @param parcels  per parcel (row by row, z outer, x inner, {@code cellParcels} on a side): index into {@code parts}, or
 *                 -1 for no region (open ocean, or land no site reaches)
 * @param parts    the regions present in this cell
 * @param provinces the provinces of those regions
 */
public record CellResult(int cellX, int cellZ, int[] parcels, List<RegionPart> parts, List<ProvincePart> provinces)
{
    /** Resource sums are in this order (design 1.1 "Region record"). */
    public static final String[] RESOURCES = {"farmland", "timber", "stone", "ore", "fish", "emerald"};

    /**
     * One region's share of a cell.
     *
     * @param id       {@code r<cellX>.<cellZ>} for the region of that cell's site, {@code ...i<k>} for its k-th island
     * @param name     neutral name
     * @param province province id
     * @param island   true for an island region (design 1.1 "Open ocean and islands")
     * @param siteX    the generated site, chunk x
     * @param siteZ    chunk z
     * @param suit     the site's suitability 0..1
     * @param hash     the site's tie-break hash
     * @param climate  climate index of the site's parcel (the server maps it to a climate id)
     * @param count    parcels of this region in this cell
     * @param sums     sums over those parcels of farmland, timber, stone, ore, fish, emerald (each parcel 0..1)
     */
    public record RegionPart(String id, String name, String province, boolean island, int siteX, int siteZ, double suit, long hash,
                             int climate, int count, double[] sums)
    {
    }

    /**
     * A province (design 1.1 step 3).
     *
     * @param id      {@code p<x>.<z>} for a province cell, {@code p<cellX>.<cellZ>.i<k>} for an island's own province
     * @param name    neutral name
     * @param regions its region ids, in cell order
     * @param capital the region whose site is the province capital site
     * @param island  true for an island's own province
     */
    public record ProvincePart(String id, String name, List<String> regions, String capital, boolean island)
    {
    }
}
