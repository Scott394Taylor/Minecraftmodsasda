package com.aexm.colonynations.core;

import com.aexm.colonynations.settlement.HandOff;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Reads a real MineColonies colony through the public API (no writes). */
public final class RealColonies
{
    private RealColonies()
    {
    }

    public static ResourceKey<Level> dimension(final String id)
    {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id));
    }

    /** The colony of a settlement, or null if it has none or MineColonies no longer knows it. */
    public static IColony colony(final Settlement s)
    {
        if (s.colonyId < 0)
        {
            return null;
        }
        return IColonyManager.getInstance().getColonyByDimension(s.colonyId, dimension(s.dimension));
    }

    /** What the colony really has, relative to the settlement centre (input of {@link HandOff#sync}). */
    public static HandOff.RealSnapshot snapshot(final IColony colony, final Settlement s)
    {
        final List<HandOff.RealBuilding> buildings = new ArrayList<>();
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (b.getBuildingType() == null || b.getBuildingLevel() <= 0)
            {
                continue;
            }
            buildings.add(new HandOff.RealBuilding(b.getBuildingType().getRegistryName().getPath(), b.getBuildingLevel(),
                b.getPosition().getX() - s.x, b.getPosition().getZ() - s.z));
        }
        return new HandOff.RealSnapshot(colony.getCitizenManager().getCurrentCitizenCount(), buildings);
    }
}
