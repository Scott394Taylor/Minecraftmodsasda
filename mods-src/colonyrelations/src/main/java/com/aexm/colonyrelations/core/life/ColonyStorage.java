package com.aexm.colonyrelations.core.life;

import com.aexm.colonyrelations.ColonyRelations;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Counting and taking items in the colony's shared storage: the Town Hall and every Warehouse, through each
 * building's own item handler ({@code IBuildingContainer extends IItemHandlerCapProvider}). Used by the
 * {@code consume} effect and by proposals looking for a Wedding Ring.
 */
public final class ColonyStorage
{
    private ColonyStorage()
    {
    }

    private static List<IItemHandler> handlers(final IColony colony)
    {
        final List<IItemHandler> out = new ArrayList<>();
        final List<IBuilding> buildings = new ArrayList<>();
        final IBuilding townHall = colony.getServerBuildingManager().getTownHall();
        if (townHall != null)
        {
            buildings.add(townHall);
        }
        for (final IWareHouse warehouse : colony.getServerBuildingManager().getWareHouses())
        {
            buildings.add(warehouse);
        }
        for (final IBuilding building : buildings)
        {
            try
            {
                final IItemHandler handler = building.getItemHandlerCap();
                if (handler != null)
                {
                    out.add(handler);
                }
            }
            catch (final RuntimeException e)
            {
                ColonyRelations.LOGGER.debug("[colonyrelations] could not read the storage of {}", building.getPosition(), e);
            }
        }
        return out;
    }

    public static int count(final IColony colony, final Predicate<ItemStack> what)
    {
        int n = 0;
        for (final IItemHandler handler : handlers(colony))
        {
            for (int slot = 0; slot < handler.getSlots(); slot++)
            {
                final ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && what.test(stack))
                {
                    n += stack.getCount();
                }
            }
        }
        return n;
    }

    /**
     * Phase 4 ({@code grant} effect, e.g. Broken Engagement's ring that "returns"): puts items into the Town Hall or a
     * Warehouse; whatever does not fit is dropped at the Town Hall (or lost if the colony has none, logged).
     */
    public static void give(final IColony colony, final ItemStack stack)
    {
        ItemStack left = stack.copy();
        for (final IItemHandler handler : handlers(colony))
        {
            for (int slot = 0; slot < handler.getSlots() && !left.isEmpty(); slot++)
            {
                left = handler.insertItem(slot, left, false);
            }
        }
        if (left.isEmpty())
        {
            return;
        }
        final IBuilding townHall = colony.getServerBuildingManager().getTownHall();
        if (townHall != null && colony.getWorld() != null)
        {
            final net.minecraft.core.BlockPos pos = townHall.getPosition();
            net.minecraft.world.level.block.Block.popResource(colony.getWorld(), pos.above(), left);
        }
        else
        {
            ColonyRelations.LOGGER.warn("[colonyrelations] colony {} has no storage for {}; not given", colony.getID(), left);
        }
    }

    /** Takes exactly {@code amount} items, or nothing at all if the storage holds fewer. */
    public static boolean take(final IColony colony, final Predicate<ItemStack> what, final int amount)
    {
        if (amount <= 0)
        {
            return true;
        }
        if (count(colony, what) < amount)
        {
            return false;
        }
        int left = amount;
        for (final IItemHandler handler : handlers(colony))
        {
            for (int slot = 0; slot < handler.getSlots() && left > 0; slot++)
            {
                final ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && what.test(stack))
                {
                    left -= handler.extractItem(slot, Math.min(left, stack.getCount()), false).getCount();
                }
            }
        }
        return left <= 0;
    }
}
