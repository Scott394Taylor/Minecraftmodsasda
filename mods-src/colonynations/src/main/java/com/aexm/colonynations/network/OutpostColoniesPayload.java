package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Server to client (spec 05 Phase 3c part 2, docs/outposts/design.md 13): the real outpost colonies of the player's own
 * faction, as "dimension|colonyId" keys, so the hub's Town Hall shows the Outpost bookmark. Only the player's own
 * faction's outposts are ever sent; the Outpost page itself is built and checked on the server.
 */
public record OutpostColoniesPayload(List<String> colonies) implements CustomPacketPayload
{
    public static final int MAX = 256;

    public static final Type<OutpostColoniesPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "outpost_colonies"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OutpostColoniesPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(160).apply(ByteBufCodecs.list(MAX)), OutpostColoniesPayload::colonies,
        OutpostColoniesPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
