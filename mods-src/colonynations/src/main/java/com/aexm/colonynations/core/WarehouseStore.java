package com.aexm.colonynations.core;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A player colony's warehouses (the warehouse hut block and all its racks), where caravans unload and contracts
 * take goods from (spec B4 "goods arriving at the player colony go to the warehouse; outgoing goods are pulled
 * through the warehouse"). The same approach as Colony Trade's WarehouseStorage, which Scott has used in game since
 * 2026-12-05: MineColonies' public warehouse API, rack inventories, and a request-system refresh after deliveries.
 * Chunks holding the racks are loaded on demand, so a colony far from the player still receives caravans.
 */
public final class WarehouseStore
{
    private final List<IItemHandler> handlers;

    private WarehouseStore(final List<IItemHandler> handlers)
    {
        this.handlers = handlers;
    }

    /** The colony's warehouse storage, or null when it has no warehouse (or no rack in it). */
    public static WarehouseStore of(final IColony colony, final ServerLevel level)
    {
        if (colony == null || level == null)
        {
            return null;
        }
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
                level.getChunkAt(pos);
                final BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof AbstractTileEntityRack rack)
                {
                    found.add(rack.getInventory());
                }
            }
        }
        return found.isEmpty() ? null : new WarehouseStore(new ArrayList<>(found));
    }

    /**
     * The racks at these positions (Capitals Phase 4 part 3: a capital hut's own racks), or null when none of them holds a
     * rack. Loads their chunks, so only for a player action or a chunk already known to be loaded.
     */
    public static WarehouseStore of(final ServerLevel level, final java.util.Collection<BlockPos> positions)
    {
        if (level == null || positions == null)
        {
            return null;
        }
        final Set<IItemHandler> found = new LinkedHashSet<>();
        for (final BlockPos pos : positions)
        {
            level.getChunkAt(pos);
            final BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof AbstractTileEntityRack rack)
            {
                found.add(rack.getInventory());
            }
        }
        return found.isEmpty() ? null : new WarehouseStore(new ArrayList<>(found));
    }

    /** How many of this exact item (type and components) are stored. */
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

    /** How many stored items match (Capitals design 6.1: the festival's food). */
    public int count(final java.util.function.Predicate<ItemStack> filter)
    {
        int total = 0;
        for (final IItemHandler handler : handlers)
        {
            for (int slot = 0; slot < handler.getSlots(); slot++)
            {
                final ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && filter.test(stack))
                {
                    total += stack.getCount();
                }
            }
        }
        return total;
    }

    /** Removes up to {@code amount} items that match, slot by slot; returns what was removed. */
    public List<ItemStack> extract(final java.util.function.Predicate<ItemStack> filter, final int amount)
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

    /** Removes up to {@code amount} of the item; returns what was removed. */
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

    /** Inserts the stack wherever it fits; returns what did not fit (empty if all was stored). */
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

    public static int total(final List<ItemStack> stacks)
    {
        int n = 0;
        for (final ItemStack s : stacks)
        {
            n += s.getCount();
        }
        return n;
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
}
