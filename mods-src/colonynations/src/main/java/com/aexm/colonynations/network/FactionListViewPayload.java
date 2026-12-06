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
 * Server to client (spec 02, "FactionListView"): one card per faction the player has met, plus the player's own
 * faction. Built on the server from {@code faction/FactionDirectory}; a faction the player has not met is never in
 * it. Text is ready to show; the numbers are only for sorting (NaN or -1 = unknown, sorted last).
 */
public record FactionListViewPayload(String ownId, List<Card> cards, Component status) implements CustomPacketPayload
{
    public static final int MAX_CARDS = 512;

    /**
     * One faction card. {@code power} is the sort key for "power" (the military strength estimate until spec 04's
     * Balance of Power exists), {@code opinion} for "relation", {@code distance} in blocks for "distance".
     */
    public record Card(String id, Component name, Component leader, Component identity, Component relation, int insight, boolean pinned,
                       double power, double opinion, double distance, FactionPortrait portrait)
    {
        public static final StreamCodec<RegistryFriendlyByteBuf, Card> CODEC = StreamCodec.of(Card::write, Card::read);

        private static void write(final RegistryFriendlyByteBuf buf, final Card c)
        {
            buf.writeUtf(c.id, 64);
            ComponentSerialization.STREAM_CODEC.encode(buf, c.name);
            ComponentSerialization.STREAM_CODEC.encode(buf, c.leader);
            ComponentSerialization.STREAM_CODEC.encode(buf, c.identity);
            ComponentSerialization.STREAM_CODEC.encode(buf, c.relation);
            buf.writeVarInt(c.insight);
            buf.writeBoolean(c.pinned);
            buf.writeDouble(c.power);
            buf.writeDouble(c.opinion);
            buf.writeDouble(c.distance);
            FactionPortrait.CODEC.encode(buf, c.portrait);
        }

        private static Card read(final RegistryFriendlyByteBuf buf)
        {
            return new Card(buf.readUtf(64), ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
                ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readBoolean(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), FactionPortrait.CODEC.decode(buf));
        }
    }

    public static final Type<FactionListViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyNations.MOD_ID, "faction_list_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FactionListViewPayload> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(64), FactionListViewPayload::ownId,
        Card.CODEC.apply(ByteBufCodecs.list(MAX_CARDS)), FactionListViewPayload::cards,
        ComponentSerialization.STREAM_CODEC, FactionListViewPayload::status,
        FactionListViewPayload::new);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
