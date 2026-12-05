package com.aexm.colonytrade.supply;

import net.minecraft.nbt.CompoundTag;

/**
 * A standing order: {@code supplier} sends {@code receiver} what its workers are waiting for.
 */
public final class SupplyRoute
{
    public final ColonyKey supplier;
    public final ColonyKey receiver;
    public boolean   enabled;
    public int       categories;
    public RouteType type;
    public int       distance;
    /** Real ticks until this route next checks for demand. Not saved. */
    public int       cooldown;

    public SupplyRoute(final ColonyKey supplier, final ColonyKey receiver, final boolean enabled, final int categories,
                       final RouteType type, final int distance)
    {
        this.supplier = supplier;
        this.receiver = receiver;
        this.enabled = enabled;
        this.categories = categories;
        this.type = type;
        this.distance = distance;
    }

    public CompoundTag save()
    {
        final CompoundTag tag = new CompoundTag();
        tag.put("supplier", supplier.save());
        tag.put("receiver", receiver.save());
        tag.putBoolean("enabled", enabled);
        tag.putInt("categories", categories);
        tag.putString("type", type.name());
        tag.putInt("distance", distance);
        return tag;
    }

    public static SupplyRoute load(final CompoundTag tag)
    {
        RouteType type;
        try
        {
            type = RouteType.valueOf(tag.getString("type"));
        }
        catch (final IllegalArgumentException e)
        {
            type = RouteType.LAND;
        }
        return new SupplyRoute(ColonyKey.load(tag.getCompound("supplier")), ColonyKey.load(tag.getCompound("receiver")),
            tag.getBoolean("enabled"), tag.getInt("categories"), type, tag.getInt("distance"));
    }
}
