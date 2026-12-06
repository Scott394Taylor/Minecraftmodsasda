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

/**
 * S2C: everything the Relationships tab shows, computed on the server (clients never compute stats).
 *
 * @param citizenId   the citizen shown.
 * @param subtitle    job and traits.
 * @param tier        the citizen's tier toward this player (Tier id).
 * @param tierLine    tier, familiarity and (if eligible) romantic state, ready to show.
 * @param showRomance false hides every romance element (children, ineligible citizens, romance disabled).
 * @param stats       bars: affinity, trust, romance (only if shown), loyalty.
 * @param actionsLeft social actions this player has left on this citizen today.
 * @param actions     one entry per action button: enabled, and the tooltip (requirement when locked).
 * @param circle      the citizen's strongest relationships with other citizens.
 * @param memories    shared memories with this player, newest first.
 */
public record CitizenSocialViewPayload(int citizenId, Component subtitle, String tier, Component tierLine, boolean showRomance,
                                       List<StatLine> stats, int actionsLeft, List<ActionLine> actions, List<CircleLine> circle,
                                       List<Component> memories) implements CustomPacketPayload
{
    public static final Type<CitizenSocialViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyRelations.MOD_ID, "citizen_social_view"));

    /** One stat bar: value, last change and its reason (hover). */
    public record StatLine(String stat, float value, float lastDelta, Component reason)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, StatLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), StatLine::stat,
            ByteBufCodecs.FLOAT, StatLine::value,
            ByteBufCodecs.FLOAT, StatLine::lastDelta,
            ComponentSerialization.STREAM_CODEC, StatLine::reason,
            StatLine::new);
    }

    public record ActionLine(String id, boolean enabled, Component tooltip)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, ActionLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), ActionLine::id,
            ByteBufCodecs.BOOL, ActionLine::enabled,
            ComponentSerialization.STREAM_CODEC, ActionLine::tooltip,
            ActionLine::new);
    }

    public record CircleLine(Component name, String tier, float affinity, Component state)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, CircleLine> CODEC = StreamCodec.composite(
            ComponentSerialization.STREAM_CODEC, CircleLine::name,
            ByteBufCodecs.stringUtf8(32), CircleLine::tier,
            ByteBufCodecs.FLOAT, CircleLine::affinity,
            ComponentSerialization.STREAM_CODEC, CircleLine::state,
            CircleLine::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<StatLine>> STATS = StatLine.CODEC.apply(ByteBufCodecs.list(16));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ActionLine>> ACTIONS = ActionLine.CODEC.apply(ByteBufCodecs.list(16));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<CircleLine>> CIRCLE = CircleLine.CODEC.apply(ByteBufCodecs.list(64));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> LINES = ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(64));

    public static final StreamCodec<RegistryFriendlyByteBuf, CitizenSocialViewPayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.citizenId);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.subtitle);
            buf.writeUtf(p.tier, 32);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.tierLine);
            buf.writeBoolean(p.showRomance);
            STATS.encode(buf, p.stats);
            buf.writeVarInt(p.actionsLeft);
            ACTIONS.encode(buf, p.actions);
            CIRCLE.encode(buf, p.circle);
            LINES.encode(buf, p.memories);
        },
        buf -> new CitizenSocialViewPayload(buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readUtf(32),
            ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBoolean(), STATS.decode(buf), buf.readVarInt(), ACTIONS.decode(buf),
            CIRCLE.decode(buf), LINES.decode(buf)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
