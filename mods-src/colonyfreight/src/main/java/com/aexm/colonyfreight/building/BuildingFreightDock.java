package com.aexm.colonyfreight.building;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

/**
 * The Freight Dock (Phase 5, docs/02 section 9): a receiving area at the edge of the network. Caravans and other
 * mods hand freight to it ({@code core.DockService#receive}); it waits in the Dock's racks ("staged") and the Dock
 * asks MineColonies for a pickup, so couriers carry it to the Warehouse ("put away"), the way MineColonies' own
 * Stash works. No worker (docs/09 D18).
 */
public class BuildingFreightDock extends AbstractBuilding
{
    public static final int MAX_LEVEL = 5;

    public BuildingFreightDock(@NotNull final IColony colony, final BlockPos pos)
    {
        super(colony, pos);
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return FreightBuildings.DOCK_ID;
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return MAX_LEVEL;
    }

    public DockModule dockModule()
    {
        return getModule(DockModule.class);
    }
}
