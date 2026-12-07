package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client (spec 08 Phase 4, docs/capitals/design.md 9.3): the colony of the player's own faction capital
 * ({@code dimension}, {@code colonyId}; colony id -1 when the player has none: no faction, an AI faction, or a capital
 * that is not a real colony). The build tool greys the capital huts out elsewhere; the server still decides.
 */
public record CapitalHutPayload(String dimension, int colonyId) implements CustomPacketPayload
{
    public static final Type<CapitalHutPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "capital_colony"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CapitalHutPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(128), CapitalHutPayload::dimension,
        ByteBufCodecs.VAR_INT, CapitalHutPayload::colonyId,
        CapitalHutPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
