package com.aexm.colonyminds.network;

import com.aexm.colonyminds.ColonyMinds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Player pressed Approve or Deny on a citizen's pending request in the Mind tab.
 * The server re-checks the MANAGE_HUTS permission; the client is never trusted.
 */
public record DecideRequestPayload(int colonyId, ResourceLocation dimension, int citizenId, int requestId, boolean approve)
    implements CustomPacketPayload
{
    public static final Type<DecideRequestPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "decide_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DecideRequestPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, DecideRequestPayload::colonyId,
        ResourceLocation.STREAM_CODEC, DecideRequestPayload::dimension,
        ByteBufCodecs.VAR_INT, DecideRequestPayload::citizenId,
        ByteBufCodecs.VAR_INT, DecideRequestPayload::requestId,
        ByteBufCodecs.BOOL, DecideRequestPayload::approve,
        DecideRequestPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
