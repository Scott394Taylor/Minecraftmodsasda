package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.ColonyFreight;
import net.minecraft.core.BlockPos;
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
 * S2C: everything the Dispatch tab shows, computed on the server. The client only lays it out.
 *
 * @param warehouse  the Warehouse the tab belongs to (stale answers for another Warehouse are ignored).
 * @param canManage  false greys out every button (the player lacks MANAGE_HUTS in this colony).
 * @param dispatchOn true when the colony is in dispatch mode, false in vanilla mode.
 * @param status     one line: active, or why not (vanilla mode, no Dispatcher, Warehouse level too low, server off).
 * @param dispatcher the seated Dispatcher and their profile, or "nobody seated".
 * @param summary    backlog by class and lead time today.
 * @param board      the task board, most urgent first (capped).
 * @param couriers   the couriers of this colony's Warehouses with role and load.
 * @param candidates the best Dispatcher candidates (seated one included and flagged).
 * @param stock      the Stock page: summary, storage advice, over-reserved racks and recent cycle-count findings.
 */
public record DispatchViewPayload(BlockPos warehouse, boolean canManage, boolean dispatchOn, Component status, Component dispatcher,
                                  Component summary, List<BoardLine> board, List<CourierLine> couriers,
                                  List<CandidateLine> candidates, List<Component> stock) implements CustomPacketPayload
{
    public static final int MAX_BOARD = 40;
    public static final int MAX_COURIERS = 32;
    public static final int MAX_CANDIDATES = 8;
    public static final int MAX_STOCK_LINES = 48;

    public static final Type<DispatchViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "dispatch_view"));

    /** One task: class key (for the colour), the main line and a detail line (who, wait, reason). */
    public record BoardLine(String classKey, Component main, Component detail)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, BoardLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(16), BoardLine::classKey,
            ComponentSerialization.STREAM_CODEC, BoardLine::main,
            ComponentSerialization.STREAM_CODEC, BoardLine::detail,
            BoardLine::new);
    }

    /** One courier: id for the role button, name, role key, and load/state text. */
    public record CourierLine(int citizenId, String name, String role, Component detail)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, CourierLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CourierLine::citizenId,
            ByteBufCodecs.stringUtf8(64), CourierLine::name,
            ByteBufCodecs.stringUtf8(32), CourierLine::role,
            ComponentSerialization.STREAM_CODEC, CourierLine::detail,
            CourierLine::new);
    }

    /** One Dispatcher candidate: id for the Seat button, name, skills and resulting profile, seated flag. */
    public record CandidateLine(int citizenId, String name, Component detail, boolean seated)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, CandidateLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CandidateLine::citizenId,
            ByteBufCodecs.stringUtf8(64), CandidateLine::name,
            ComponentSerialization.STREAM_CODEC, CandidateLine::detail,
            ByteBufCodecs.BOOL, CandidateLine::seated,
            CandidateLine::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<BoardLine>> BOARD = BoardLine.CODEC.apply(ByteBufCodecs.list(MAX_BOARD));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<CourierLine>> COURIERS = CourierLine.CODEC.apply(ByteBufCodecs.list(MAX_COURIERS));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<CandidateLine>> CANDIDATES =
        CandidateLine.CODEC.apply(ByteBufCodecs.list(MAX_CANDIDATES + 1));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> STOCK =
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_STOCK_LINES));

    public static final StreamCodec<RegistryFriendlyByteBuf, DispatchViewPayload> CODEC = StreamCodec.of(
        (buf, p) -> {
            BlockPos.STREAM_CODEC.encode(buf, p.warehouse);
            buf.writeBoolean(p.canManage);
            buf.writeBoolean(p.dispatchOn);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.status);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.dispatcher);
            ComponentSerialization.STREAM_CODEC.encode(buf, p.summary);
            BOARD.encode(buf, p.board);
            COURIERS.encode(buf, p.couriers);
            CANDIDATES.encode(buf, p.candidates);
            STOCK.encode(buf, p.stock);
        },
        buf -> new DispatchViewPayload(
            BlockPos.STREAM_CODEC.decode(buf),
            buf.readBoolean(),
            buf.readBoolean(),
            ComponentSerialization.STREAM_CODEC.decode(buf),
            ComponentSerialization.STREAM_CODEC.decode(buf),
            ComponentSerialization.STREAM_CODEC.decode(buf),
            BOARD.decode(buf),
            COURIERS.decode(buf),
            CANDIDATES.decode(buf),
            STOCK.decode(buf)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
