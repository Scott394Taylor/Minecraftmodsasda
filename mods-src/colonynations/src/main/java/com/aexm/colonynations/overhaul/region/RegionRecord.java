package com.aexm.colonynations.overhaul.region;

/**
 * A region (spec 10 section 1.1 "Region record"; design 1.1): its generated site, the site as it stands now (moved to
 * the settlement founded in it, section 1.2), name, province, climate, island flag, its settlement and its resource
 * profile as means over the parcels generated so far. Saved in the region store; server thread only. Pure.
 */
public final class RegionRecord
{
    public static final int VERSION = 1;

    public final String id;
    /** Neutral name from generation; {@link #name} is what is shown (the settlement's name once settled). */
    public final String neutralName;
    public String name;
    public String province;
    public boolean island;
    /** The generated site, chunk coordinates; never changes. */
    public final int genX;
    public final int genZ;
    /** The site now: the generated site, or the chunk of the region's settlement (section 1.2). */
    public int siteX;
    public int siteZ;
    public double suit;
    public long hash;
    /** Climate id (spec 01's climates), from the generated site's biome. */
    public String climate;
    /** The region's settlement id, or null while neutral (section 1.2). */
    public String settlement;
    /** Parcels generated so far and the sums of their resource values ({@link CellResult#RESOURCES} order). */
    public int parcels;
    public final double[] sums = new double[CellResult.RESOURCES.length];

    public RegionRecord(final String id, final String neutralName, final int genX, final int genZ)
    {
        this.id = id;
        this.neutralName = neutralName;
        this.name = neutralName;
        this.genX = genX;
        this.genZ = genZ;
        this.siteX = genX;
        this.siteZ = genZ;
    }

    /** Mean of a resource over the region's generated parcels (0..1). */
    public double resource(final int i)
    {
        return parcels == 0 ? 0 : sums[i] / parcels;
    }
}
