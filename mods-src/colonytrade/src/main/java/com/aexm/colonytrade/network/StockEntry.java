package com.aexm.colonytrade.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * One item type held by a colony's warehouses.
 *
 * @param item  the item (count 1, components preserved).
 * @param count total amount across all warehouse racks.
 */
public record StockEntry(ItemStack item, int count)
{
    public static final StreamCodec<RegistryFriendlyByteBuf, StockEntry> CODEC = StreamCodec.composite(
        ItemStack.STREAM_CODEC, StockEntry::item,
        ByteBufCodecs.VAR_INT, StockEntry::count,
        StockEntry::new);
}
