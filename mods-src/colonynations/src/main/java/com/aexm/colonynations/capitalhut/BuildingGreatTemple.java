package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.clergy.BuildingTemple;
import com.aexm.colonynations.core.CoreHutKeeper;
import com.minecolonies.api.colony.IColony;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The Great Temple (core building 11, design 7.1 and 13): the Religion module's temple building, so its clergy (the
 * Religion module's own job and worker module, {@code clergy/ClergyModules#CLERGY_WORK}) count for devotion and services
 * wherever the Religion module looks for {@code instanceof BuildingTemple}, as agreed with that thread. Its own schematic
 * {@code cn_great_temple} (blueprints with Phase 6) and the core building's upgrade rule.
 */
public class BuildingGreatTemple extends BuildingTemple
{
    public BuildingGreatTemple(@NotNull final IColony colony, final BlockPos pos)
    {
        super(colony, pos);
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return CoreHuts.type(CoreHuts.GREAT_TEMPLE);
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return CoreHuts.MAX_LEVEL;
    }

    @Override
    public void requestUpgrade(final Player player, final BlockPos builder)
    {
        if (CoreHutKeeper.mayUpgrade(getColony(), CoreHuts.GREAT_TEMPLE, player))
        {
            super.requestUpgrade(player, builder);
        }
    }
}
