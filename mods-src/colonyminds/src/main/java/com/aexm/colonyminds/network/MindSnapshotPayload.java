package com.aexm.colonyminds.network;

import com.aexm.colonyminds.ColonyMinds;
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
 * Server's answer to {@link RequestMindPayload}: ready-to-show lines, built on the server so the client needs no
 * Colony Minds state. Every line is a translatable component.
 *
 * @param citizenId     the citizen shown.
 * @param traits        one line per trait.
 * @param needs         one line per need with its value.
 * @param decisions     newest first, each with its reason and score.
 * @param relationships strongest first.
 * @param recentLines   what the citizen said recently (only since the last server start).
 * @param pendingIds    ids of this citizen's pending requests, same order as {@code pendingText}.
 * @param pendingText   the requests, explained.
 * @param canDecide     whether this player may approve or deny (MANAGE_HUTS).
 */
public record MindSnapshotPayload(int citizenId, List<Component> traits, List<Component> needs, List<Component> decisions,
                                  List<Component> relationships, List<Component> recentLines, List<Integer> pendingIds,
                                  List<Component> pendingText, boolean canDecide) implements CustomPacketPayload
{
    public static final Type<MindSnapshotPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyMinds.MOD_ID, "mind_snapshot"));

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> LINES =
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(64));
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Integer>> IDS =
        ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(64));

    public static final StreamCodec<RegistryFriendlyByteBuf, MindSnapshotPayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.citizenId);
            LINES.encode(buf, p.traits);
            LINES.encode(buf, p.needs);
            LINES.encode(buf, p.decisions);
            LINES.encode(buf, p.relationships);
            LINES.encode(buf, p.recentLines);
            IDS.encode(buf, p.pendingIds);
            LINES.encode(buf, p.pendingText);
            buf.writeBoolean(p.canDecide);
        },
        buf -> new MindSnapshotPayload(buf.readVarInt(), LINES.decode(buf), LINES.decode(buf), LINES.decode(buf),
            LINES.decode(buf), LINES.decode(buf), IDS.decode(buf), LINES.decode(buf), buf.readBoolean()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
