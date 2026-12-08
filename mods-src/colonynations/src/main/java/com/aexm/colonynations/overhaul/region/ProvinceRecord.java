package com.aexm.colonynations.overhaul.region;

import java.util.ArrayList;
import java.util.List;

/**
 * A province (spec 10 section 1.1; design 1.1 step 3): 2 to 4 regions in the same province cell, or 1 where nothing
 * could join (an island, or a lone site whose neighbours are full; D-V19). The capital region's site is the province
 * capital site. Saved in the region store. Pure.
 */
public final class ProvinceRecord
{
    public final String id;
    public String name;
    public final List<String> regions = new ArrayList<>();
    /** The region whose site is the province capital site (generated; a faction capital moves it, D-V18). */
    public String capital;
    /** The generated capital region, kept so the capital can return to it. */
    public String genCapital;
    public boolean island;

    public ProvinceRecord(final String id, final String name)
    {
        this.id = id;
        this.name = name;
    }
}
