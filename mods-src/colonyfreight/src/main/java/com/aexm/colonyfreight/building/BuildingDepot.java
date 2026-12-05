package com.aexm.colonyfreight.building;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

/**
 * The Depot (docs/02 section 1, docs/05): racks near a district that hold forward stock. It has no worker of its
 * own: MineColonies' couriers fill it (replenishment requests the Warehouse resolves) and empty it (deliveries the
 * Depot's resolver creates for huts of its district). Everything else lives in {@link DepotModule}.
 */
public class BuildingDepot extends AbstractBuilding
{
    public static final int MAX_LEVEL = 5;

    public BuildingDepot(@NotNull final IColony colony, final BlockPos pos)
    {
        super(colony, pos);
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return FreightBuildings.DEPOT_ID;
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return MAX_LEVEL;
    }

    public DepotModule depotModule()
    {
        return getModule(DepotModule.class);
    }
}
