package com.aexm.colonyfreight.core;

import com.aexm.colonyfreight.building.BuildingDepot;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.api.util.WorldUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Phase 4, MineColonies-facing: Depot lookups. A Depot is <em>active</em> for its district when it is built
 * (level 1 or more) and is the highest-level Depot there (ties: the one placed at the lowest packed position).
 * Only the active Depot serves and restocks; a second Depot in a district waits and says so in its tab.
 */
public final class DepotService
{
    private DepotService()
    {
    }

    public static List<BuildingDepot> depots(final IColony colony)
    {
        final List<BuildingDepot> out = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b instanceof BuildingDepot d)
            {
                out.add(d);
            }
        }
        out.sort(Comparator.comparingLong(d -> d.getID().asLong()));
        return out;
    }

    /** Active Depot per district name. */
    public static Map<String, BuildingDepot> active(final IColony colony, final ColonyFreightData data)
    {
        final Map<String, BuildingDepot> out = new HashMap<>();
        for (final BuildingDepot d : depots(colony))
        {
            if (d.getBuildingLevel() < 1)
            {
                continue;
            }
            final String district = DistrictService.districtOf(data, d.getID());
            if (district == null)
            {
                continue;
            }
            final BuildingDepot cur = out.get(district);
            if (cur == null || d.getBuildingLevel() > cur.getBuildingLevel())
            {
                out.put(district, d);
            }
        }
        return out;
    }

    public static boolean isActive(final IColony colony, final ColonyFreightData data, final BuildingDepot depot)
    {
        final String district = DistrictService.districtOf(data, depot.getID());
        return district != null && active(colony, data).get(district) == depot;
    }

    /** Container positions of every built Depot (for Phase 3 reservations). */
    public static Set<BlockPos> containers(final IColony colony)
    {
        final Set<BlockPos> out = new HashSet<>();
        for (final BuildingDepot d : depots(colony))
        {
            if (d.getBuildingLevel() >= 1)
            {
                out.addAll(d.getContainers());
            }
        }
        return out;
    }

    /** One matching stack in one container. */
    public record Found(BlockPos container, ItemStack stack)
    {
    }

    /** Every non-empty stack in the given containers that matches, in container order. Unloaded containers are skipped. */
    public static List<Found> find(final IColony colony, final Collection<BlockPos> containers, final Predicate<ItemStack> match)
    {
        final List<Found> out = new ArrayList<>();
        for (final BlockPos pos : containers)
        {
            if (!WorldUtil.isBlockLoaded(colony.getWorld(), pos))
            {
                continue;
            }
            final BlockEntity be = colony.getWorld().getBlockEntity(pos);
            if (!(be instanceof AbstractTileEntityRack rack))
            {
                continue;
            }
            final IItemHandler inv = rack.getInventory();
            for (int slot = 0; slot < inv.getSlots(); slot++)
            {
                final ItemStack s = inv.getStackInSlot(slot);
                if (!s.isEmpty() && match.test(s))
                {
                    out.add(new Found(pos, s));
                }
            }
        }
        return out;
    }

    public static int count(final IColony colony, final Collection<BlockPos> containers, final Predicate<ItemStack> match)
    {
        int n = 0;
        for (final Found f : find(colony, containers, match))
        {
            n += f.stack().getCount();
        }
        return n;
    }

    /** Item totals by id in the given containers, and their total slots. */
    public record Contents(Map<String, Integer> totals, int slots, int usedSlots)
    {
    }

    public static Contents contents(final IColony colony, final Collection<BlockPos> containers)
    {
        final Map<String, Integer> totals = new HashMap<>();
        int slots = 0;
        int used = 0;
        for (final BlockPos pos : containers)
        {
            if (!WorldUtil.isBlockLoaded(colony.getWorld(), pos))
            {
                continue;
            }
            final BlockEntity be = colony.getWorld().getBlockEntity(pos);
            if (!(be instanceof AbstractTileEntityRack rack))
            {
                continue;
            }
            final IItemHandler inv = rack.getInventory();
            slots += inv.getSlots();
            for (int slot = 0; slot < inv.getSlots(); slot++)
            {
                final ItemStack s = inv.getStackInSlot(slot);
                if (!s.isEmpty())
                {
                    used++;
                    totals.merge(StockService.itemId(s), s.getCount(), Integer::sum);
                }
            }
        }
        return new Contents(totals, slots, used);
    }

    /** What all Warehouses of the colony hold, by item id. */
    public static Map<String, Integer> distributionCenterTotals(final IColony colony)
    {
        final Set<BlockPos> all = new HashSet<>();
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            all.addAll(wh.getContainers());
        }
        return contents(colony, all).totals();
    }
}
