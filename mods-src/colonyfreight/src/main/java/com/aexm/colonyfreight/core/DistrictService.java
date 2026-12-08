package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.building.BuildingDepot;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.FreightClock;
import com.aexm.colonyfreight.network.Box;
import com.aexm.colonyfreight.network.DemandStats;
import com.aexm.colonyfreight.network.DistrictPlanner;
import com.aexm.colonyfreight.storage.Ledger;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Phase 4, MineColonies-facing: builds the district plan of a colony from its buildings (docs/02 section 2) and
 * answers "which district is this position in". The plan is rebuilt every {@code districtRecomputeTicks} or right
 * after the player changes a district; between rebuilds lookups use the cached plan.
 */
public final class DistrictService
{
    private DistrictService()
    {
    }

    public static DistrictPlanner.Settings settings()
    {
        return new DistrictPlanner.Settings(FreightConfig.HUTS_PER_DISTRICT.get(), FreightConfig.KMEANS_ITERATIONS.get(),
            FreightConfig.DISTRICT_MATCH_RADIUS.get());
    }

    /** The current plan, rebuilt first when it is due. */
    public static DistrictPlanner.Plan plan(final IColony colony, final ColonyFreightData data, final long now)
    {
        if (data.districtsDirty || now >= data.nextDistrictTick)
        {
            rebuild(colony, data, now);
        }
        return data.districtPlan;
    }

    public static void rebuild(final IColony colony, final ColonyFreightData data, final long now)
    {
        final List<DistrictPlanner.Hut> huts = new ArrayList<>();
        for (final Map.Entry<BlockPos, IBuilding> e : colony.getServerBuildingManager().getBuildings().entrySet())
        {
            final BlockPos p = e.getKey();
            huts.add(new DistrictPlanner.Hut(p.asLong(), p.getX(), p.getZ()));
        }
        final List<DistrictPlanner.Manual> manual = new ArrayList<>();
        data.manualDistricts.forEach((name, boxes) -> manual.add(new DistrictPlanner.Manual(name, boxes)));
        final DistrictPlanner.Plan plan = DistrictPlanner.plan(huts, manual, data.autoCentroids, settings());
        final Map<String, double[]> autos = new HashMap<>();
        for (final DistrictPlanner.District d : plan.districts())
        {
            if (!d.manual())
            {
                autos.put(d.name(), new double[] {d.cx(), d.cz()});
            }
        }
        final boolean namesChanged = !autos.keySet().equals(data.autoCentroids.keySet());
        data.autoCentroids.clear();
        data.autoCentroids.putAll(autos);
        data.districtPlan = plan;
        data.districtsDirty = false;
        data.nextDistrictTick = now + FreightConfig.DISTRICT_RECOMPUTE_TICKS.get();
        if (namesChanged)
        {
            FreightState.markDirty();
        }
    }

    public static String districtOf(final ColonyFreightData data, final BlockPos pos)
    {
        return data.districtPlan.districtOf(pos.getX(), pos.getZ());
    }

    /** Positions of every Warehouse and Depot: deliveries to them are stock moves, not district demand. */
    public static Set<Long> stockBuildings(final IColony colony)
    {
        final Set<Long> out = new HashSet<>();
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            out.add(wh.getID().asLong());
        }
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b instanceof BuildingDepot)
            {
                out.add(b.getID().asLong());
            }
        }
        return out;
    }

    /**
     * Items delivered to huts of a district (from any source) over the last {@code days} days, from the ledger:
     * the demand a Depot in that district would have served.
     */
    public static Map<String, DemandStats.Demand> demand(final IColony colony, final ColonyFreightData data, final String district,
                                                         final long now, final int days)
    {
        final Set<Long> skip = stockBuildings(colony);
        final Map<String, List<DemandStats.Sample>> samples = new HashMap<>();
        final FreightClock clock = FreightClock.current();
        final long since = clock.cutoff(now, days);
        for (final Ledger.Entry e : data.ledger.entries())
        {
            if (e.tick() < since || skip.contains(e.to()) || e.kind() == Ledger.Kind.COUNT || e.kind() == Ledger.Kind.IN)
            {
                continue;
            }
            final BlockPos to = BlockPos.of(e.to());
            if (!district.equals(data.districtPlan.districtOf(to.getX(), to.getZ())))
            {
                continue;
            }
            samples.computeIfAbsent(e.item(), k -> new ArrayList<>()).add(new DemandStats.Sample(clock.sun(e.tick()), e.qty()));
        }
        final Map<String, DemandStats.Demand> out = new HashMap<>();
        samples.forEach((item, list) -> out.put(item, DemandStats.of(list, clock.sun(now), data.ledgerStartTick < 0 ? -1 : clock.sun(data.ledgerStartTick), days)));
        return out;
    }

    /** Player boxes as text, for commands and the tab. */
    public static String boxes(final List<Box> boxes)
    {
        final StringBuilder sb = new StringBuilder();
        for (final Box b : boxes)
        {
            if (sb.length() > 0)
            {
                sb.append(", ");
            }
            sb.append(b.minX()).append(' ').append(b.minZ()).append(" .. ").append(b.maxX()).append(' ').append(b.maxZ());
        }
        return sb.toString();
    }
}
