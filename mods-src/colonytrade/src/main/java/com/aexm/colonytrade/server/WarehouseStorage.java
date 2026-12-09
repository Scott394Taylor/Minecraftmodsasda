package com.aexm.colonytrade.server;

import com.aexm.colonytrade.network.StockEntry;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenCustomHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Reads and moves items in a colony's warehouses (the warehouse hut block plus all its racks).
 * <p>
 * Chunks holding the warehouse are loaded on demand, so a colony far away from the player can still trade.
 */
public final class WarehouseStorage
{
    private final List<IItemHandler> handlers;

    private WarehouseStorage(final List<IItemHandler> handlers)
    {
        this.handlers = handlers;
    }

    /**
     * @return the colony's warehouse storage, or null when it has no warehouse.
     */
    public static WarehouseStorage of(final IColony colony, final ServerLevel level)
    {
        final List<IWareHouse> warehouses = colony.getServerBuildingManager().getWareHouses();
        if (warehouses.isEmpty())
        {
            return null;
        }

        final Set<IItemHandler> found = new LinkedHashSet<>();
        for (final IWareHouse warehouse : warehouses)
        {
            final Set<BlockPos> positions = new LinkedHashSet<>();
            positions.add(warehouse.getID());
            positions.addAll(warehouse.getContainers());

            for (final BlockPos pos : positions)
            {
                // Loads the chunk synchronously if needed, so remote colonies can trade.
                level.getChunkAt(pos);
                final BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof AbstractTileEntityRack rack)
                {
                    found.add(rack.getInventory());
                }
            }
        }
        return found.isEmpty() ? null : new WarehouseStorage(new ArrayList<>(found));
    }

    /**
     * @return item types held, largest totals first, at most {@code limit} entries.
     */
    public List<StockEntry> stock(final int limit)
    {
        final Object2IntLinkedOpenCustomHashMap<ItemStack> totals = new Object2IntLinkedOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
        for (final IItemHandler handler : handlers)
        {
            for (int slot = 0; slot < handler.getSlots(); slot++)
            {
                final ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty())
                {
                    totals.addTo(stack.copyWithCount(1), stack.getCount());
                }
            }
        }

        final List<StockEntry> result = new ArrayList<>(totals.size());
        for (final Object2IntMap.Entry<ItemStack> e : totals.object2IntEntrySet())
        {
            result.add(new StockEntry(e.getKey(), e.getIntValue()));
        }
        result.sort(Comparator.comparingInt(StockEntry::count).reversed());
        return result.size() > limit ? new ArrayList<>(result.subList(0, limit)) : result;
    }

    /**
     * @return how many of this exact item (type and components) are stored.
     */
    public int count(final ItemStack template)
    {
        int total = 0;
        for (final IItemHandler handler : handlers)
        {
            for (int slot = 0; slot < handler.getSlots(); slot++)
            {
                final ItemStack stack = handler.getStackInSlot(slot);
                if (ItemStack.isSameItemSameComponents(stack, template))
                {
                    total += stack.getCount();
                }
            }
        }
        return total;
    }

    /**
     * @return how many of this item could be inserted right now (simulated slot by slot).
     */
    public int freeSpaceFor(final ItemStack template)
    {
        long space = 0;
        for (final IItemHandler handler : handlers)
        {
            for (int slot = 0; slot < handler.getSlots(); slot++)
            {
                final int probe = Math.max(1, Math.min(handler.getSlotLimit(slot), template.getMaxStackSize()));
                final ItemStack remainder = handler.insertItem(slot, template.copyWithCount(probe), true);
                space += probe - remainder.getCount();
                if (space >= Integer.MAX_VALUE)
                {
                    return Integer.MAX_VALUE;
                }
            }
        }
        return (int) space;
    }

    /**
     * Removes up to {@code amount} of the item.
     *
     * @return the removed items, split into normal stack sizes.
     */
    public List<ItemStack> extract(final ItemStack template, final int amount)
    {
        final List<ItemStack> out = new ArrayList<>();
        int remaining = amount;
        for (final IItemHandler handler : handlers)
        {
            for (int slot = 0; slot < handler.getSlots() && remaining > 0; slot++)
            {
                final ItemStack inSlot = handler.getStackInSlot(slot);
                if (!ItemStack.isSameItemSameComponents(inSlot, template))
                {
                    continue;
                }
                final ItemStack taken = handler.extractItem(slot, Math.min(remaining, inSlot.getCount()), false);
                if (!taken.isEmpty())
                {
                    remaining -= taken.getCount();
                    out.add(taken);
                }
            }
        }
        return out;
    }

    /**
     * Removes up to {@code amount} items accepted by the filter (any item type).
     */
    public List<ItemStack> extractMatching(final Predicate<ItemStack> filter, final int amount)
    {
        final List<ItemStack> out = new ArrayList<>();
        int remaining = amount;
        for (final IItemHandler handler : handlers)
        {
            for (int slot = 0; slot < handler.getSlots() && remaining > 0; slot++)
            {
                final ItemStack inSlot = handler.getStackInSlot(slot);
                if (inSlot.isEmpty() || !filter.test(inSlot))
                {
                    continue;
                }
                final ItemStack taken = handler.extractItem(slot, Math.min(remaining, inSlot.getCount()), false);
                if (!taken.isEmpty())
                {
                    remaining -= taken.getCount();
                    out.add(taken);
                }
            }
        }
        return out;
    }

    /**
     * Tells MineColonies' request system that these items just arrived in the colony's warehouse, so requests
     * waiting on them are re-assigned to the warehouse (MineColonies only does this itself for items put in by hand).
     */
    public static void announceArrival(final IColony colony, final List<ItemStack> arrived)
    {
        if (arrived.isEmpty())
        {
            return;
        }
        colony.getRequestManager().onColonyUpdate(request -> {
            if (request.getRequest() instanceof IDeliverable deliverable)
            {
                for (final ItemStack stack : arrived)
                {
                    if (deliverable.matches(stack))
                    {
                        return true;
                    }
                }
            }
            return false;
        });
    }

    /**
     * Inserts the stack wherever it fits.
     *
     * @return what did not fit (empty if everything was stored).
     */
    public ItemStack insert(final ItemStack stack)
    {
        ItemStack rest = stack;
        for (final IItemHandler handler : handlers)
        {
            if (rest.isEmpty())
            {
                break;
            }
            rest = ItemHandlerHelper.insertItemStacked(handler, rest, false);
        }
        return rest;
    }
}
