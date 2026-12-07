package com.aexm.colonynations.network;

import com.aexm.colonynations.ColonyNations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Server to client (spec 03 sections 3.1 to 3.4; docs/territory/design.md section 8.2): the factions this player may
 * see on the territory layer, in palette order (entry i is index i + 1 in {@link TerritoryRegionPayload} cells), with
 * what the hover tooltip shows, and the settlement markers of those factions in the player's dimension. The client
 * drops the regions it holds when a palette arrives; the server then sends them again.
 * <p>
 * Only the player's own faction and factions they have met are in it (spec 03 section 3.3, "known factions only",
 * unless the server config says {@code everything}). A marker's position is exact once the player's faction has been
 * there, else rounded to 250 blocks, as on the Faction panel (spec 02).
 */
public record TerritoryPalettePayload(String dimension, List<Entry> factions, List<Marker> markers) implements CustomPacketPayload
{
    public static final int MAX_FACTIONS = 4095;
    public static final int MAX_MARKERS = 8192;

    /** One faction: colour 0xRRGGBB, the text of the tooltip, and whether it is the player's own. */
    public record Entry(String id, int rgb, Component name, Component government, Component relation, boolean own)
    {
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), Entry::id,
            ByteBufCodecs.INT, Entry::rgb,
            ComponentSerialization.STREAM_CODEC, Entry::name,
            ComponentSerialization.STREAM_CODEC, Entry::government,
            ComponentSerialization.STREAM_CODEC, Entry::relation,
            ByteBufCodecs.BOOL, Entry::own,
            Entry::new);
    }

    /**
     * One settlement: palette index of its faction, name, block position, capital, rounded position, tier ordinal, and
     * (Outposts Phase 3c, design 13) whether it is an outpost, drawn as a walled-outpost marker.
     */
    public record Marker(int faction, String name, int x, int z, boolean capital, boolean approx, int tier, boolean outpost)
    {
        /** Written by hand: {@code StreamCodec.composite} takes at most six fields in 1.21.1. */
        public static final StreamCodec<RegistryFriendlyByteBuf, Marker> CODEC = StreamCodec.of(Marker::write, Marker::read);

        private static void write(final RegistryFriendlyByteBuf buf, final Marker m)
        {
            buf.writeVarInt(m.faction);
            buf.writeUtf(m.name, 128);
            buf.writeVarInt(m.x);
            buf.writeVarInt(m.z);
            buf.writeBoolean(m.capital);
            buf.writeBoolean(m.approx);
            buf.writeVarInt(m.tier);
            buf.writeBoolean(m.outpost);
        }

        private static Marker read(final RegistryFriendlyByteBuf buf)
        {
            return new Marker(buf.readVarInt(), buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                buf.readVarInt(), buf.readBoolean());
        }
    }

    public static final Type<TerritoryPalettePayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "territory_palette"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerritoryPalettePayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(256), TerritoryPalettePayload::dimension,
        Entry.CODEC.apply(ByteBufCodecs.list(MAX_FACTIONS)), TerritoryPalettePayload::factions,
        Marker.CODEC.apply(ByteBufCodecs.list(MAX_MARKERS)), TerritoryPalettePayload::markers,
        TerritoryPalettePayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
