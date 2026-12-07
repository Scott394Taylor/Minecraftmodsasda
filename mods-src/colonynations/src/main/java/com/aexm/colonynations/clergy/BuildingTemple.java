package com.aexm.colonynations.clergy;

import com.aexm.colonynations.religion.Temples;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

/**
 * The temple (design 4.1): a building of its own, not MineColonies' Mystical Site (D-R22), max level 5. Its blueprints are
 * {@code cn_temple1..5} in each form's folder of the five temple packs ({@link Temples#path}); upgrades follow the pack and
 * path the hut was placed from, as for every MineColonies hut. The clergy work through the worker module
 * ({@link ClergyModules#CLERGY_WORK}); the religion day counts them (design 3.2).
 */
public class BuildingTemple extends AbstractBuilding
{
    public BuildingTemple(@NotNull final IColony colony, final BlockPos pos)
    {
        super(colony, pos);
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return Temples.TYPE;
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return Temples.MAX_LEVEL;
    }
}
