package com.aexm.colonynations.markethut;

import com.aexm.colonynations.ColonyNations;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/** The Market hut block. Same base class as every MineColonies hut; only the block-entity type is Colony Nations' own. */
public class BlockHutMarket extends AbstractBlockHut<BlockHutMarket>
{
    public BlockHutMarket()
    {
        super();
    }

    @NotNull
    @Override
    public String getHutName()
    {
        return MarketBuildings.HUT;
    }

    @Override
    public BuildingEntry getBuildingEntry()
    {
        return MarketBuildings.MARKET.get();
    }

    /** MineColonies uses this for the mod name in hut tooltips; ours is colonynations:. */
    @Override
    public ResourceLocation getRegistryName()
    {
        return ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, getHutName());
    }

    @Override
    public BlockEntity newBlockEntity(@NotNull final BlockPos blockPos, @NotNull final BlockState blockState)
    {
        final TileEntityColonyBuilding building = new TileEntityColonyBuilding(MarketBuildings.MARKET_BE.get(), blockPos, blockState);
        building.registryName = getBuildingEntry().getRegistryName();
        return building;
    }
}
