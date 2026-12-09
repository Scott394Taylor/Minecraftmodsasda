package com.aexm.colonytrade.network;

import com.aexm.colonytrade.ColonyTrade;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client turns a supply route on/off: {@code supplier} sends what {@code colony}'s workers are waiting for.
 */
public record SetSupplyRoutePayload(int colonyId, ResourceLocation dimension, int supplierId, ResourceLocation supplierDimension,
                                    boolean enabled, int categories) implements CustomPacketPayload
{
    public static final Type<SetSupplyRoutePayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyTrade.MOD_ID, "set_supply_route"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetSupplyRoutePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, SetSupplyRoutePayload::colonyId,
        ResourceLocation.STREAM_CODEC, SetSupplyRoutePayload::dimension,
        ByteBufCodecs.VAR_INT, SetSupplyRoutePayload::supplierId,
        ResourceLocation.STREAM_CODEC, SetSupplyRoutePayload::supplierDimension,
        ByteBufCodecs.BOOL, SetSupplyRoutePayload::enabled,
        ByteBufCodecs.VAR_INT, SetSupplyRoutePayload::categories,
        SetSupplyRoutePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
