package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client to server: the Nations page of a town hall asks for a view or clicks a button. {@code action} is one of the
 * action strings the server put on the rows it sent (e.g. "nation:n4", "propose:n4:trade_agreement"); the server
 * re-checks everything (rank in the colony, treaty rules) and answers with a {@link NationsViewPayload}.
 */
public record NationsRequestPayload(int colonyId, ResourceLocation dimension, String action) implements CustomPacketPayload
{
    public static final Type<NationsRequestPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "nations_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NationsRequestPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, NationsRequestPayload::colonyId,
        ResourceLocation.STREAM_CODEC, NationsRequestPayload::dimension,
        ByteBufCodecs.stringUtf8(256), NationsRequestPayload::action,
        NationsRequestPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
