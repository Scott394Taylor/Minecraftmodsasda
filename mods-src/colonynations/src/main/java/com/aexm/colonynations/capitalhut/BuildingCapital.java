package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * One capital-only hut's building (Capitals Phase 4, design 6.1): max level 5, schematic {@code cn_<hut>} (blueprints
 * {@code cn_<hut>1..5} in each form's folder of the three packs "Colony Nations Capitals: <Theme>"; upgrades follow the
 * pack and path the hut was placed from, as for every MineColonies hut). Upgrades are refused outside the capital
 * (design 6.3; {@code AbstractBuilding#requestUpgrade}, MineColonies 1.1.1420
 * {@code core/colony/buildings/AbstractBuilding.java:791}). Effects come in Phase 4 part 2.
 */
public class BuildingCapital extends AbstractBuilding
{
    private final String hut;

    public BuildingCapital(@NotNull final IColony colony, final BlockPos pos, final String hut)
    {
        super(colony, pos);
        this.hut = hut;
    }

    /** The capital hut id ({@link CapitalHuts#HUTS}). */
    public String hut()
    {
        return hut;
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return CapitalHuts.type(hut);
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return CapitalHuts.MAX_LEVEL;
    }

    @Override
    public void requestUpgrade(final Player player, final BlockPos builder)
    {
        if (CapitalHutKeeper.mayUpgrade(getColony(), player))
        {
            super.requestUpgrade(player, builder);
        }
    }
}
