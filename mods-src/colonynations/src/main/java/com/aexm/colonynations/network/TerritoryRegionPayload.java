package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client (spec 03 section 3.4; docs/territory/design.md section 8.2): one 32 x 32-chunk region of the
 * territory layer as this player may see it, run-length coded by {@code territory/RegionCodec} against the palette of
 * the last {@link TerritoryPalettePayload}. Empty {@code data}: forget the region. Built only from factions the player
 * has met, so an unmet faction's land never reaches the client.
 */
public record TerritoryRegionPayload(String dimension, int rx, int rz, byte[] data) implements CustomPacketPayload
{
    /** A region codes 1024 cells as (cell, run) varint pairs: at most 1024 x (4 + 2) bytes. */
    public static final int MAX_BYTES = 8192;

    public static final Type<TerritoryRegionPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "territory_region"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerritoryRegionPayload> CODEC = StreamCodec.of(TerritoryRegionPayload::write,
        TerritoryRegionPayload::read);

    private static void write(final RegistryFriendlyByteBuf buf, final TerritoryRegionPayload p)
    {
        buf.writeUtf(p.dimension, 256);
        buf.writeVarInt(p.rx);
        buf.writeVarInt(p.rz);
        buf.writeByteArray(p.data);
    }

    private static TerritoryRegionPayload read(final RegistryFriendlyByteBuf buf)
    {
        return new TerritoryRegionPayload(buf.readUtf(256), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(MAX_BYTES));
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
