package com.aexm.colonynations.overhaul.net;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.overhaul.map.RegionLayer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client (design 1.3 and 14.2): one 32 x 32-chunk block of the region layer as this player may see it, coded
 * by {@link RegionLayer#encode}. Empty {@code data}: forget the block. Owners are only factions on the player's
 * territory palette; names only for regions the player has explored.
 */
public record RegionLayerPayload(String dimension, int bx, int bz, byte[] data) implements CustomPacketPayload
{
    public static final Type<RegionLayerPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "overhaul_region_layer"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RegionLayerPayload> CODEC = StreamCodec.of(RegionLayerPayload::write,
        RegionLayerPayload::read);

    private static void write(final RegistryFriendlyByteBuf buf, final RegionLayerPayload p)
    {
        buf.writeUtf(p.dimension, 256);
        buf.writeVarInt(p.bx);
        buf.writeVarInt(p.bz);
        buf.writeByteArray(p.data);
    }

    private static RegionLayerPayload read(final RegistryFriendlyByteBuf buf)
    {
        return new RegionLayerPayload(buf.readUtf(256), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(RegionLayer.MAX_BYTES));
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
