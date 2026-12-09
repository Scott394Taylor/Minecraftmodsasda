package com.aexm.colonytrade.supply;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * Identifies a colony across dimensions (MineColonies ids are only unique per dimension).
 */
public record ColonyKey(ResourceLocation dimension, int id)
{
    public static ColonyKey of(final IColony colony)
    {
        return new ColonyKey(colony.getDimension().location(), colony.getID());
    }

    public IColony resolve()
    {
        return IColonyManager.getInstance().getColonyByDimension(id, ResourceKey.create(Registries.DIMENSION, dimension));
    }

    public CompoundTag save()
    {
        final CompoundTag tag = new CompoundTag();
        tag.putString("dim", dimension.toString());
        tag.putInt("id", id);
        return tag;
    }

    public static ColonyKey load(final CompoundTag tag)
    {
        return new ColonyKey(ResourceLocation.parse(tag.getString("dim")), tag.getInt("id"));
    }
}
