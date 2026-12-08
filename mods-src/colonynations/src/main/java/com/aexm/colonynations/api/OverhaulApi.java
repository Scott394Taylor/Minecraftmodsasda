package com.aexm.colonynations.api;

import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.server.RegionService;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Public API of the Settlement and Diplomacy Overhaul (spec 10 "Public API"; docs/overhaul/design.md section 14.4),
 * version {@value #VERSION}. Phase 1: the region and province of a chunk and their owners. Server thread only. Every
 * answer is empty while {@code overhaul.regions} is off or where no region is generated yet (generation runs ahead of
 * players on a background thread, design 1.1). Later phases add Allegiance, Public Order, grievances, Reliability,
 * agendas and the registrations of section 14.4.
 */
public final class OverhaulApi
{
    public static final int VERSION = 1;

    /**
     * A region: its site now (chunk), its settlement and owning faction (null while neutral), and its resource means
     * (farmland, timber, stone, ore, fish, emerald; 0 to 1).
     */
    public record RegionInfo(String dimension, String id, String name, String provinceId, boolean island, int siteChunkX, int siteChunkZ,
                             String climate, String settlementId, String factionId, Map<String, Double> resources)
    {
    }

    /** A province: its regions, the region holding its capital site, and its owner (the faction holding every region, else null). */
    public record ProvinceInfo(String dimension, String id, String name, List<String> regions, String capitalRegion, boolean island,
                               String factionId)
    {
    }

    private OverhaulApi()
    {
    }

    private static RegionStore store(final String dimension)
    {
        return OverhaulConfig.regions() ? RegionService.store(dimension) : null;
    }

    /** True once the chunk's region cell is generated (then an empty {@link #regionAt} means open ocean or no region). */
    public static boolean generated(final String dimension, final int chunkX, final int chunkZ)
    {
        final RegionStore s = store(dimension);
        return s != null && s.generated(chunkX, chunkZ);
    }

    public static Optional<RegionInfo> regionAt(final String dimension, final int chunkX, final int chunkZ)
    {
        final RegionStore s = store(dimension);
        return s == null ? Optional.empty() : Optional.ofNullable(s.regionAt(chunkX, chunkZ)).map(r -> info(dimension, r));
    }

    public static Optional<RegionInfo> region(final String dimension, final String regionId)
    {
        final RegionStore s = store(dimension);
        return s == null ? Optional.empty() : Optional.ofNullable(s.region(regionId)).map(r -> info(dimension, r));
    }

    public static Optional<ProvinceInfo> province(final String dimension, final String provinceId)
    {
        final RegionStore s = store(dimension);
        final ProvinceRecord p = s == null ? null : s.province(provinceId);
        return p == null ? Optional.empty() : Optional.of(new ProvinceInfo(dimension, p.id, p.name, List.copyOf(p.regions), p.capital, p.island,
            RegionService.provinceOwner(s, p)));
    }

    private static RegionInfo info(final String dimension, final RegionRecord r)
    {
        return new RegionInfo(dimension, r.id, r.name, r.province, r.island, r.siteX, r.siteZ, r.climate, r.settlement, RegionService.owner(r),
            RegionService.resources(r));
    }
}
