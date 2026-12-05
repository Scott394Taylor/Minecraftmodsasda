package com.aexm.colonytrade.supply;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A caravan on the road. It carries any number of items (no capacity limit).
 */
public final class Caravan
{
    public final UUID            id;
    public final ColonyKey       supplier;
    public final ColonyKey       receiver;
    public final String          supplierName;
    public final String          receiverName;
    public final List<ItemStack> cargo;
    public final RouteType       type;
    public final int             distance;
    public final int             totalTicks;
    public int                   remainingTicks;

    public Caravan(final UUID id, final ColonyKey supplier, final ColonyKey receiver, final String supplierName, final String receiverName,
                   final List<ItemStack> cargo, final RouteType type, final int distance, final int totalTicks, final int remainingTicks)
    {
        this.id = id;
        this.supplier = supplier;
        this.receiver = receiver;
        this.supplierName = supplierName;
        this.receiverName = receiverName;
        this.cargo = cargo;
        this.type = type;
        this.distance = distance;
        this.totalTicks = totalTicks;
        this.remainingTicks = remainingTicks;
    }

    public int itemCount()
    {
        int n = 0;
        for (final ItemStack s : cargo)
        {
            n += s.getCount();
        }
        return n;
    }

    public CompoundTag save(final HolderLookup.Provider registries)
    {
        final CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.put("supplier", supplier.save());
        tag.put("receiver", receiver.save());
        tag.putString("supplierName", supplierName);
        tag.putString("receiverName", receiverName);
        final ListTag items = new ListTag();
        for (final ItemStack stack : cargo)
        {
            if (!stack.isEmpty())
            {
                items.add(stack.save(registries));
            }
        }
        tag.put("cargo", items);
        tag.putString("type", type.name());
        tag.putInt("distance", distance);
        tag.putInt("total", totalTicks);
        tag.putInt("remaining", remainingTicks);
        return tag;
    }

    public static Caravan load(final CompoundTag tag, final HolderLookup.Provider registries)
    {
        final List<ItemStack> cargo = new ArrayList<>();
        final ListTag items = tag.getList("cargo", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++)
        {
            final ItemStack stack = ItemStack.parseOptional(registries, items.getCompound(i));
            if (!stack.isEmpty())
            {
                cargo.add(stack);
            }
        }
        RouteType type;
        try
        {
            type = RouteType.valueOf(tag.getString("type"));
        }
        catch (final IllegalArgumentException e)
        {
            type = RouteType.LAND;
        }
        return new Caravan(tag.getUUID("id"), ColonyKey.load(tag.getCompound("supplier")), ColonyKey.load(tag.getCompound("receiver")),
            tag.getString("supplierName"), tag.getString("receiverName"), cargo, type, tag.getInt("distance"),
            tag.getInt("total"), tag.getInt("remaining"));
    }
}
