package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.capital.CoreHuts;
import com.aexm.colonynations.core.CoreHutKeeper;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * One core building as a player's hut (Capitals Phase 5 part 2, docs/capitals/design.md 7.1 and 15.14): max level 5,
 * schematic {@code cn_<type>} (blueprints come with Phase 6). An upgrade is refused outside the capital or when the
 * government no longer unlocks the type ({@code AbstractBuilding#requestUpgrade}, MineColonies 1.1.1420
 * {@code core/colony/buildings/AbstractBuilding.java:791}). The fee per level is a due booked when the level is reached
 * ({@link CoreHutKeeper}).
 */
public class BuildingCore extends AbstractBuilding
{
    private final String core;

    public BuildingCore(@NotNull final IColony colony, final BlockPos pos, final String core)
    {
        super(colony, pos);
        this.core = core;
    }

    /** The core building type ({@link CoreHuts#TYPES}). */
    public String core()
    {
        return core;
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return CoreHuts.type(core);
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return CoreHuts.MAX_LEVEL;
    }

    @Override
    public void requestUpgrade(final Player player, final BlockPos builder)
    {
        if (CoreHutKeeper.mayUpgrade(getColony(), core, player))
        {
            super.requestUpgrade(player, builder);
        }
    }
}
