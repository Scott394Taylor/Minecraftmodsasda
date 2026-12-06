package com.aexm.colonyrelations.network;

import com.aexm.colonyrelations.ColonyRelations;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** S2C: the Relationship Journal (spec 10): every citizen who knows this player, in every colony. */
public record JournalPayload(List<Entry> entries) implements CustomPacketPayload
{
    public static final Type<JournalPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "journal"));

    /**
     * @param romance   -1 when romance does not apply to this citizen (child, not in the pool, switched off).
     * @param lastVisit in-game days since this player last spent time with them.
     * @param attention why they need attention, or empty.
     */
    public record Entry(Component name, Component colony, String tier, int tierRank, Component state, int romance, int loyalty, int affinity,
                        int lastVisit, Component attention)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.of(
            (buf, e) -> {
                ComponentSerialization.STREAM_CODEC.encode(buf, e.name);
                ComponentSerialization.STREAM_CODEC.encode(buf, e.colony);
                buf.writeUtf(e.tier, 32);
                buf.writeVarInt(e.tierRank);
                ComponentSerialization.STREAM_CODEC.encode(buf, e.state);
                buf.writeVarInt(e.romance);
                buf.writeVarInt(e.loyalty);
                buf.writeVarInt(e.affinity);
                buf.writeVarInt(e.lastVisit);
                ComponentSerialization.STREAM_CODEC.encode(buf, e.attention);
            },
            buf -> new Entry(ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readUtf(32),
                buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf)));
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, JournalPayload> CODEC =
        Entry.CODEC.apply(ByteBufCodecs.list(1024)).map(JournalPayload::new, JournalPayload::entries);

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
