package com.aexm.colonynations.core;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The default {@link TreasuryStorage} (D-E1, until spec 08's Treasury hut): the emeralds in the capital colony's
 * Warehouse hut and its racks, read the same way as {@link WarehouseStore} (MineColonies' public warehouse API and the
 * racks' item handlers), except that counting first checks every position is in a loaded chunk and gives up otherwise.
 */
public final class WarehouseTreasury implements TreasuryStorage
{
    @Override
    public String id()
    {
        return "warehouse";
    }

    @Override
    public int count(final ServerLevel level, final IColony colony)
    {
        if (level == null || colony == null)
        {
            return -1;
        }
        final List<IWareHouse> warehouses = colony.getServerBuildingManager().getWareHouses();
        final Set<BlockPos> positions = new LinkedHashSet<>();
        for (final IWareHouse w : warehouses)
        {
            positions.add(w.getID());
            positions.addAll(w.getContainers());
        }
        return countAt(level, positions);
    }

    /** Emeralds in the racks at these positions, or -1 if any position's chunk is not loaded (none is loaded here). */
    public static int countAt(final ServerLevel level, final Set<BlockPos> positions)
    {
        for (final BlockPos pos : positions)
        {
            if (!level.isLoaded(pos))
            {
                return -1;
            }
        }
        final Set<IItemHandler> seen = new LinkedHashSet<>();
        final ItemStack emerald = new ItemStack(Items.EMERALD);
        int total = 0;
        for (final BlockPos pos : positions)
        {
            final BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof AbstractTileEntityRack rack && seen.add(rack.getInventory()))
            {
                final IItemHandler h = rack.getInventory();
                for (int slot = 0; slot < h.getSlots(); slot++)
                {
                    final ItemStack stack = h.getStackInSlot(slot);
                    if (ItemStack.isSameItemSameComponents(stack, emerald))
                    {
                        total += stack.getCount();
                    }
                }
            }
        }
        return total;
    }

    @Override
    public int take(final ServerLevel level, final IColony colony, final int amount)
    {
        final WarehouseStore store = amount <= 0 ? null : WarehouseStore.of(colony, level);
        return store == null ? 0 : WarehouseStore.total(store.extract(new ItemStack(Items.EMERALD), amount));
    }
}
