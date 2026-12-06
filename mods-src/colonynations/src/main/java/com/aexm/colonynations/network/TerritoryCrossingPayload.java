package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client (spec 03 section 3.5; docs/territory/design.md section 9.2): the player crossed a border, from the
 * land of {@code from} into the land of {@code to}. Faction ids, "" for nobody's land; a faction that is not in this
 * player's palette (one they have not met, in visibility "known") is sent as "", so the message names no faction the
 * territory layer would not show. The client's "You are entering [Faction]" toast is built from it.
 */
public record TerritoryCrossingPayload(String dimension, String from, String to) implements CustomPacketPayload
{
    public static final Type<TerritoryCrossingPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "territory_crossing"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerritoryCrossingPayload> CODEC = StreamCodec.of(TerritoryCrossingPayload::write,
        TerritoryCrossingPayload::read);

    private static void write(final RegistryFriendlyByteBuf buf, final TerritoryCrossingPayload p)
    {
        buf.writeUtf(p.dimension, 256);
        buf.writeUtf(p.from, 64);
        buf.writeUtf(p.to, 64);
    }

    private static TerritoryCrossingPayload read(final RegistryFriendlyByteBuf buf)
    {
        return new TerritoryCrossingPayload(buf.readUtf(256), buf.readUtf(64), buf.readUtf(64));
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
