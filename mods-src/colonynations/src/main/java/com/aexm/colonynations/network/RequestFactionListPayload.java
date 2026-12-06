package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Client to server (spec 02, "RequestFactionList"): the Faction panel key was pressed, or the open panel refreshes.
 * The server answers with a {@link FactionListViewPayload} holding only the factions this player has met.
 */
public record RequestFactionListPayload() implements CustomPacketPayload
{
    public static final RequestFactionListPayload INSTANCE = new RequestFactionListPayload();

    public static final Type<RequestFactionListPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "faction_list_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestFactionListPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
