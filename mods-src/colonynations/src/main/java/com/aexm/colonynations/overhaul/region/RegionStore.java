package com.aexm.colonynations.overhaul.region;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One dimension's generated regions and provinces (design 14.1 "Region store"): the geometry they were generated with,
 * the generator signature, every generated cell (the region of each of its parcels), the region and province records.
 * Cells are final once stored: they are never generated again (spec "stable across sessions"). Server thread only.
 * Pure.
 */
public final class RegionStore
{
    public static final int VERSION = 1;

    /** Geometry fixed by the first generation in this dimension (a later config change applies to new worlds). */
    public int parcelChunks;
    public int cellChunks;
    /** Signature of the generator that made the last cell (a change is logged; stored cells are kept). */
    public String signature = "";

    final Map<Long, int[]> cells = new HashMap<>();
    final List<RegionRecord> regions = new ArrayList<>();
    final Map<String, Integer> regionIndex = new HashMap<>();
    final Map<String, ProvinceRecord> provinces = new LinkedHashMap<>();

    public RegionStore(final int parcelChunks, final int cellChunks)
    {
        this.parcelChunks = parcelChunks;
        this.cellChunks = cellChunks;
    }

    public int cellParcels()
    {
        return cellChunks / parcelChunks;
    }

    public boolean hasCell(final int cx, final int cz)
    {
        return cells.containsKey(RegionGenerator.cellKey(cx, cz));
    }

    public int cellCount()
    {
        return cells.size();
    }

    public Collection<Long> cellKeys()
    {
        return cells.keySet();
    }

    public List<RegionRecord> regions()
    {
        return regions;
    }

    public RegionRecord region(final String id)
    {
        final Integer i = regionIndex.get(id);
        return i == null ? null : regions.get(i);
    }

    public Collection<ProvinceRecord> provinces()
    {
        return provinces.values();
    }

    public ProvinceRecord province(final String id)
    {
        return id == null ? null : provinces.get(id);
    }

    /** A region's index in {@link #regions()}: stable for the life of the store (regions are only ever added), or -1. */
    public int indexOf(final String id)
    {
        final Integer i = regionIndex.get(id);
        return i == null ? -1 : i;
    }

    /**
     * A stored cell's parcels, row by row (z outer, x inner, {@link #cellParcels()} on a side): the index of each
     * parcel's region in {@link #regions()}, or -1 for none. Null when the cell is not generated. The array is the
     * store's own: read it, never change it.
     */
    public int[] cellParcels(final int cellX, final int cellZ)
    {
        return cells.get(RegionGenerator.cellKey(cellX, cellZ));
    }

    /** The cell holding a chunk. */
    public int cellOf(final int chunk)
    {
        return Math.floorDiv(chunk, cellChunks);
    }

    /** The region of a chunk, or null (cell not generated yet, open ocean, or land no site reaches). */
    public RegionRecord regionAt(final int chunkX, final int chunkZ)
    {
        final int px = Math.floorDiv(chunkX, parcelChunks);
        final int pz = Math.floorDiv(chunkZ, parcelChunks);
        final int cp = cellParcels();
        final int cx = Math.floorDiv(px, cp);
        final int cz = Math.floorDiv(pz, cp);
        final int[] cell = cells.get(RegionGenerator.cellKey(cx, cz));
        if (cell == null)
        {
            return null;
        }
        final int v = cell[(pz - cz * cp) * cp + (px - cx * cp)];
        return v < 0 || v >= regions.size() ? null : regions.get(v);
    }

    /** True when the chunk's cell is generated (a null {@link #regionAt} then means no region, not "not yet"). */
    public boolean generated(final int chunkX, final int chunkZ)
    {
        final int cp = cellParcels();
        return hasCell(Math.floorDiv(Math.floorDiv(chunkX, parcelChunks), cp), Math.floorDiv(Math.floorDiv(chunkZ, parcelChunks), cp));
    }

    /** Adds a generated cell; false (nothing changed) if the cell was already stored. */
    public boolean apply(final CellResult r, final java.util.function.IntFunction<String> climates)
    {
        final long key = RegionGenerator.cellKey(r.cellX(), r.cellZ());
        if (cells.containsKey(key))
        {
            return false;
        }
        final int[] map = new int[r.parcels().length];
        final int[] global = new int[r.parts().size()];
        for (int i = 0; i < r.parts().size(); i++)
        {
            final CellResult.RegionPart part = r.parts().get(i);
            RegionRecord rec = region(part.id());
            if (rec == null)
            {
                rec = new RegionRecord(part.id(), part.name(), part.siteX(), part.siteZ());
                rec.suit = part.suit();
                rec.hash = part.hash();
                rec.island = part.island();
                rec.climate = climates.apply(part.climate());
                regionIndex.put(part.id(), regions.size());
                regions.add(rec);
            }
            rec.province = part.province();
            rec.parcels += part.count();
            for (int k = 0; k < rec.sums.length && k < part.sums().length; k++)
            {
                rec.sums[k] += part.sums()[k];
            }
            global[i] = regionIndex.get(part.id());
        }
        for (int i = 0; i < map.length; i++)
        {
            final int v = r.parcels()[i];
            map[i] = v < 0 ? -1 : global[v];
        }
        cells.put(key, map);
        for (final CellResult.ProvincePart pp : r.provinces())
        {
            ProvinceRecord pr = provinces.get(pp.id());
            if (pr == null)
            {
                pr = new ProvinceRecord(pp.id(), pp.name());
                pr.regions.addAll(pp.regions());
                pr.capital = pp.capital();
                pr.genCapital = pp.capital();
                pr.island = pp.island();
                provinces.put(pp.id(), pr);
            }
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------ ownership

    /** A settlement as ownership sees it: id, faction, name, chunk, founding day, whether it is an outpost or a faction capital. */
    public record Holding(String id, String faction, String name, int chunkX, int chunkZ, long foundedDay, boolean outpost, boolean factionCapital)
    {
    }

    /** One change of a region's settlement (for {@code RegionClaimedEvent}). */
    public record Claim(String region, String settlement, String faction, String previous)
    {
    }

    /**
     * Section 1.2: a region is owned by the faction that owns its settlement. Each settlement standing in a region whose
     * settlement is gone or not set becomes its settlement, earliest founded first (ties by id), and the region's site
     * moves to it; outposts never do (section 3.2). Settlements in a region that already has one keep standing (worlds
     * that had two keep both, section 15). Then each province's capital site follows a faction capital standing in it
     * (D-V18), else returns to the generated one. Returns what changed.
     */
    public List<Claim> refreshOwnership(final Collection<Holding> holdings)
    {
        final Map<String, Holding> byId = new HashMap<>();
        for (final Holding h : holdings)
        {
            byId.put(h.id(), h);
        }
        final List<Claim> claims = new ArrayList<>();
        for (final RegionRecord r : regions)
        {
            if (r.settlement != null && (!byId.containsKey(r.settlement) || byId.get(r.settlement).outpost()))
            {
                claims.add(new Claim(r.id, null, null, r.settlement));
                r.settlement = null;
                r.siteX = r.genX;
                r.siteZ = r.genZ;
                r.name = r.neutralName;
            }
            else if (r.settlement != null)
            {
                final String n = byId.get(r.settlement).name();
                r.name = n == null || n.isBlank() ? r.neutralName : n;
            }
        }
        final List<Holding> order = new ArrayList<>(holdings);
        order.sort(Comparator.comparingLong(Holding::foundedDay).thenComparing(Holding::id));
        for (final Holding h : order)
        {
            if (h.outpost())
            {
                continue;
            }
            final RegionRecord r = regionAt(h.chunkX(), h.chunkZ());
            if (r == null || r.settlement != null)
            {
                continue;
            }
            r.settlement = h.id();
            r.siteX = h.chunkX();
            r.siteZ = h.chunkZ();
            r.name = h.name() == null || h.name().isBlank() ? r.neutralName : h.name();
            claims.add(new Claim(r.id, h.id(), h.faction(), null));
        }
        for (final ProvinceRecord p : provinces.values())
        {
            String capital = null;
            final RegionRecord current = region(p.capital);
            if (current != null && current.settlement != null && byId.containsKey(current.settlement) && byId.get(current.settlement).factionCapital())
            {
                capital = current.id;
            }
            for (int i = 0; capital == null && i < p.regions.size(); i++)
            {
                final RegionRecord r = region(p.regions.get(i));
                if (r != null && r.settlement != null && byId.containsKey(r.settlement) && byId.get(r.settlement).factionCapital())
                {
                    capital = r.id;
                }
            }
            p.capital = capital != null ? capital : p.genCapital;
        }
        return claims;
    }

    /** The faction owning a region: its settlement's faction, or null while neutral (section 1.2). */
    public static String owner(final RegionRecord r, final java.util.function.Function<String, String> factionOfSettlement)
    {
        return r == null || r.settlement == null ? null : factionOfSettlement.apply(r.settlement);
    }

    /** A province's owner: the faction that owns every one of its regions, or null (section 1.2). */
    public String provinceOwner(final ProvinceRecord p, final java.util.function.Function<String, String> factionOfSettlement)
    {
        String owner = null;
        for (final String id : p.regions)
        {
            final String f = owner(region(id), factionOfSettlement);
            if (f == null || (owner != null && !owner.equals(f)))
            {
                return null;
            }
            owner = f;
        }
        return owner;
    }
}
