package com.aexm.colonyfreight.building;

import com.aexm.colonyfreight.ColonyFreight;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * Hut block of the Freight Dock (Phase 5). Same pattern as {@link BlockHutDepot}: MineColonies' shared
 * {@code colonybuilding} block entity type only accepts MineColonies' own huts, so the Dock brings its own type.
 */
public class BlockHutFreightDock extends AbstractBlockHut<BlockHutFreightDock>
{
    public BlockHutFreightDock()
    {
        super();
    }

    @NotNull
    @Override
    public String getHutName()
    {
        return FreightBuildings.DOCK_HUT;
    }

    @Override
    public BuildingEntry getBuildingEntry()
    {
        return FreightBuildings.DOCK.get();
    }

    @Override
    public ResourceLocation getRegistryName()
    {
        return ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, getHutName());
    }

    @Override
    public BlockEntity newBlockEntity(@NotNull final BlockPos blockPos, @NotNull final BlockState blockState)
    {
        final TileEntityColonyBuilding building = new TileEntityColonyBuilding(FreightBuildings.DOCK_BE.get(), blockPos, blockState);
        building.registryName = getBuildingEntry().getRegistryName();
        return building;
    }
}
