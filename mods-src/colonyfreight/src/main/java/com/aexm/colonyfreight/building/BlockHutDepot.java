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

/** The Depot hut block. Same base class as every MineColonies hut; only the block entity type is Colony Freight's own. */
public class BlockHutDepot extends AbstractBlockHut<BlockHutDepot>
{
    public BlockHutDepot()
    {
        super();
    }

    @NotNull
    @Override
    public String getHutName()
    {
        return FreightBuildings.DEPOT_HUT;
    }

    @Override
    public BuildingEntry getBuildingEntry()
    {
        return FreightBuildings.DEPOT.get();
    }

    /** MineColonies uses this for the mod name in hut tooltips and for its own registration helper; ours is colonyfreight:. */
    @Override
    public ResourceLocation getRegistryName()
    {
        return ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, getHutName());
    }

    @Override
    public BlockEntity newBlockEntity(@NotNull final BlockPos blockPos, @NotNull final BlockState blockState)
    {
        final TileEntityColonyBuilding building = new TileEntityColonyBuilding(FreightBuildings.DEPOT_BE.get(), blockPos, blockState);
        building.registryName = getBuildingEntry().getRegistryName();
        return building;
    }
}
