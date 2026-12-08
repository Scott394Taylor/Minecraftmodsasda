package com.aexm.colonynations.markethut;

import com.aexm.colonynations.economy.market.MarketHut;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

/**
 * The Market (docs/economy/design.md 13), max level 3. Its blueprints are {@code cn_market1..3} in the three Colony
 * Nations Markets packs ({@code tools/blueprints/gen_markets.py}); upgrades follow the pack the hut was placed from. Its
 * racks are the stalls ({@link MarketHut#stalls}); citizens buy from them from Phase 3.
 */
public class BuildingMarket extends AbstractBuilding
{
    public BuildingMarket(@NotNull final IColony colony, final BlockPos pos)
    {
        super(colony, pos);
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return MarketHut.TYPE;
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return MarketHut.MAX_LEVEL;
    }
}
