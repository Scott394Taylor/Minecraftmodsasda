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
 * agendas and the registrations of section 14.4. Phase 5 part 1: Reliability, grievances, denouncements and declared
 * friendship (design 8.3 to 8.5), empty or neutral while {@code overhaul.diplomacy} is off.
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

    private static com.aexm.colonynations.persist.WorldState state()
    {
        return com.aexm.colonynations.core.NationsService.current().map(com.aexm.colonynations.core.NationsService::state).orElse(null);
    }

    /** A faction's Reliability, 0 to 100 (design 8.3), while the rule runs. */
    public static java.util.OptionalDouble reliability(final String factionId)
    {
        final com.aexm.colonynations.persist.WorldState state = state();
        if (state == null || !com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.settings.reliability() || state.nation(factionId) == null)
        {
            return java.util.OptionalDouble.empty();
        }
        return java.util.OptionalDouble.of(com.aexm.colonynations.overhaul.diplomacy.Reliability.of(state, factionId));
    }

    /** The level of a Reliability value: oath_breaker, doubtful, fair, steadfast or honourable. */
    public static String reliabilityLevel(final double reliability)
    {
        return com.aexm.colonynations.overhaul.diplomacy.Reliability.level(reliability).id;
    }

    /** G(holder &lt;- target): the grievance {@code holder} holds against {@code target} (design 8.4); 0 when none or off. */
    public static double grievance(final String holderId, final String targetId)
    {
        final com.aexm.colonynations.persist.WorldState state = state();
        return state == null || !com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.settings.grievances() ? 0
            : com.aexm.colonynations.overhaul.diplomacy.Grievances.value(state, holderId, targetId);
    }

    /** True while {@code fromId} denounces {@code toId} (design 8.5). */
    public static boolean denounces(final String fromId, final String toId)
    {
        final com.aexm.colonynations.persist.WorldState state = state();
        return state != null && com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules.settings.friendship()
            && com.aexm.colonynations.overhaul.diplomacy.Denouncements.running(state, fromId, toId, state.day) != null;
    }

    /** True while a declared friendship between the two runs (design 8.5). */
    public static boolean friends(final String aId, final String bId)
    {
        final com.aexm.colonynations.persist.WorldState state = state();
        return state != null && com.aexm.colonynations.core.NationsService.current().map(svc -> com.aexm.colonynations.overhaul.diplomacy
            .DiplomacyRules.friends(state, svc.content(), aId, bId, state.day)).orElse(false);
    }

    /**
     * Phase 5 part 2 (design 8.1, 8.9): the visibility level between two factions, the same both ways: 0 none (never met),
     * 1 contact, 2 delegation, 3 embassy, 4 shared (an alliance, defensive pact or vassal treaty), or -1 while visibility
     * is off (then everything shows).
     */
    public static int visibility(final String aId, final String bId)
    {
        final com.aexm.colonynations.persist.WorldState state = state();
        if (state == null || !com.aexm.colonynations.overhaul.diplomacy.Visibility.settings.visibility())
        {
            return -1;
        }
        return com.aexm.colonynations.overhaul.diplomacy.Visibility.level(state, aId, bId, state.day);
    }

    /**
     * Phase 5 part 2 (design 8.2): an AI leader's agendas as ids of {@code agendas/}, public first; the hidden one only
     * when {@code observerId}'s faction knows it (null observer: never). Empty for a player's faction or while agendas
     * are off.
     */
    public static java.util.List<String> agendas(final String factionId, final String observerId)
    {
        final com.aexm.colonynations.persist.WorldState state = state();
        if (state == null || !com.aexm.colonynations.overhaul.diplomacy.Visibility.settings.agendas())
        {
            return java.util.List.of();
        }
        return com.aexm.colonynations.core.NationsService.current().map(svc -> {
            final com.aexm.colonynations.nation.Nation n = state.nation(factionId);
            final java.util.List<String> out = new java.util.ArrayList<>();
            final com.aexm.colonynations.data.AgendaDef p = com.aexm.colonynations.overhaul.diplomacy.Agendas.publicOf(svc.content(), n);
            if (p != null)
            {
                out.add(p.id);
            }
            final com.aexm.colonynations.data.AgendaDef h = com.aexm.colonynations.overhaul.diplomacy.Agendas.hiddenOf(svc.content(), n);
            if (h != null && com.aexm.colonynations.overhaul.diplomacy.Agendas.knows(state, observerId, factionId, state.day))
            {
                out.add(h.id);
            }
            return (java.util.List<String>) out;
        }).orElse(java.util.List.of());
    }

    /** One running promise (design 8.10): {@code kind} border, missionaries or outpost; {@code target} the outpost's settlement id. */
    public record PromiseInfo(String kind, String askerId, String promiserId, String target, long day, long until)
    {
    }

    /**
     * Phase 5 part 2b (design 8.6, 8.10): the running promises {@code factionId} made or was made (days are Colony
     * Nations' days). Empty while promises are off.
     */
    public static java.util.List<PromiseInfo> promises(final String factionId)
    {
        final com.aexm.colonynations.persist.WorldState state = state();
        if (state == null || !com.aexm.colonynations.overhaul.diplomacy.Promises.settings.promises())
        {
            return java.util.List.of();
        }
        final java.util.List<PromiseInfo> out = new java.util.ArrayList<>();
        for (final com.aexm.colonynations.overhaul.diplomacy.Promise p : state.overhaul.diplomacy.promises)
        {
            if (p.running() && (factionId.equals(p.asker) || factionId.equals(p.promiser)))
            {
                out.add(new PromiseInfo(p.kind, p.asker, p.promiser, p.target, p.day, p.until));
            }
        }
        return out;
    }

    /**
     * Phase 8 part 3 (design 4.3, 14.4): a settlement's Allegiance and the foreign pressure on it, while the rule runs;
     * empty when off, unknown, or a settlement the rule skips (a ruin, an outpost). See {@link OverhaulOrders}.
     */
    public static Optional<OverhaulOrders.AllegianceInfo> allegiance(final String settlementId)
    {
        return OverhaulOrders.allegiance(state(), settlementId);
    }

    /**
     * Phase 8 part 3 (design 5.3, 14.4): a settlement's order and its province's Public Order, while the rule runs; empty
     * when off, unknown, or before its first day. See {@link OverhaulOrders}.
     */
    public static Optional<OverhaulOrders.OrderInfo> publicOrder(final String settlementId)
    {
        return OverhaulOrders.publicOrder(state(), settlementId);
    }

    private static RegionInfo info(final String dimension, final RegionRecord r)
    {
        return new RegionInfo(dimension, r.id, r.name, r.province, r.island, r.siteX, r.siteZ, r.climate, r.settlement, RegionService.owner(r),
            RegionService.resources(r));
    }
}
