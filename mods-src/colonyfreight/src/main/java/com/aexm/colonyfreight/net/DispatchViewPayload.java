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
 * @param kpis       Phase 6 KPI page: one line per KPI with today's value and a 7-day sparkline.
 * @param rules      Phase 6 Rules page: player priority rules and Depot stock rules, with their buttons.
 * @param zones      Phase 6 Zones page: racks with a zone (clearable) and the ABC classes of the busiest items.
 * @param map        Phase 6 Network Map page.
 */
public record DispatchViewPayload(BlockPos warehouse, boolean canManage, boolean dispatchOn, Component status, Component dispatcher,
                                  Component summary, List<BoardLine> board, List<CourierLine> couriers,
                                  List<CandidateLine> candidates, List<Component> stock, List<Component> kpis, List<RuleLine> rules,
                                  List<ZoneLine> zones, MapData map) implements CustomPacketPayload
{
    public static final int MAX_BOARD = 40;
    public static final int MAX_COURIERS = 32;
    public static final int MAX_CANDIDATES = 8;
    public static final int MAX_STOCK_LINES = 48;
    public static final int MAX_KPI_LINES = 16;
    public static final int MAX_RULES = 64;
    public static final int MAX_ZONES = 64;
    public static final int MAX_MAP_POINTS = 256;
    public static final int MAX_MAP_LINES = 200;
    public static final int MAX_MAP_BOXES = 64;
    public static final int MAX_KEY = 256;

    public static final Type<DispatchViewPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ColonyFreight.MOD_ID, "dispatch_view"));

    /**
     * One task: its id (for pin, cancel, reassign), class and kind keys (colour and filter), whether it is pinned,
     * the main line and a detail line (who, wait, ETA, reason).
     */
    public record BoardLine(String taskId, String classKey, String kindKey, boolean pinned, Component main, Component detail)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, BoardLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_KEY), BoardLine::taskId,
            ByteBufCodecs.stringUtf8(16), BoardLine::classKey,
            ByteBufCodecs.stringUtf8(32), BoardLine::kindKey,
            ByteBufCodecs.BOOL, BoardLine::pinned,
            ComponentSerialization.STREAM_CODEC, BoardLine::main,
            ComponentSerialization.STREAM_CODEC, BoardLine::detail,
            BoardLine::new);
    }

    /** One courier: id for the role button, name, role key, and load/state/utilization text. */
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

    /**
     * One rule: {@code key} names it for the buttons ("hut:&lt;pos&gt;", "item:&lt;id&gt;", "building:&lt;id&gt;",
     * "depot:&lt;pos&gt;:&lt;item&gt;"). {@code b1} and {@code b2} are button labels, empty for no button; a line
     * with an empty key is a heading.
     */
    public record RuleLine(String key, Component text, Component b1, Component b2)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, RuleLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_KEY), RuleLine::key,
            ComponentSerialization.STREAM_CODEC, RuleLine::text,
            ComponentSerialization.STREAM_CODEC, RuleLine::b1,
            ComponentSerialization.STREAM_CODEC, RuleLine::b2,
            RuleLine::new);
    }

    /** One Zones page line; {@code rack} != 0 shows a Clear button for that rack's zone. */
    public record ZoneLine(long rack, Component text)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, ZoneLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, ZoneLine::rack,
            ComponentSerialization.STREAM_CODEC, ZoneLine::text,
            ZoneLine::new);
    }

    /** A map marker: kind 0 hut, 1 Warehouse, 2 Depot, 3 Freight Dock; group = district index (-1 none). */
    public record MapPoint(int kind, int x, int z, int group)
    {
        public static final int HUT = 0;
        public static final int WAREHOUSE = 1;
        public static final int DEPOT = 2;
        public static final int DOCK = 3;

        static final StreamCodec<RegistryFriendlyByteBuf, MapPoint> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MapPoint::kind,
            ByteBufCodecs.VAR_INT, MapPoint::x,
            ByteBufCodecs.VAR_INT, MapPoint::z,
            ByteBufCodecs.VAR_INT, MapPoint::group,
            MapPoint::new);
    }

    /** A route heat line between two block positions (x, z), weight 1..3. */
    public record MapLine(int x1, int z1, int x2, int z2, int weight)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, MapLine> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MapLine::x1,
            ByteBufCodecs.VAR_INT, MapLine::z1,
            ByteBufCodecs.VAR_INT, MapLine::x2,
            ByteBufCodecs.VAR_INT, MapLine::z2,
            ByteBufCodecs.VAR_INT, MapLine::weight,
            MapLine::new);
    }

    /** A player-drawn district box (block corners) and its district index. */
    public record MapBox(int minX, int minZ, int maxX, int maxZ, int group)
    {
        static final StreamCodec<RegistryFriendlyByteBuf, MapBox> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MapBox::minX,
            ByteBufCodecs.VAR_INT, MapBox::minZ,
            ByteBufCodecs.VAR_INT, MapBox::maxX,
            ByteBufCodecs.VAR_INT, MapBox::maxZ,
            ByteBufCodecs.VAR_INT, MapBox::group,
            MapBox::new);
    }

    /** Everything the Network Map draws, plus a legend line. */
    public record MapData(List<MapPoint> points, List<MapLine> lines, List<MapBox> boxes, Component legend)
    {
        public static MapData empty()
        {
            return new MapData(List.of(), List.of(), List.of(), Component.empty());
        }

        static final StreamCodec<RegistryFriendlyByteBuf, MapData> CODEC = StreamCodec.composite(
            MapPoint.CODEC.apply(ByteBufCodecs.list(MAX_MAP_POINTS)), MapData::points,
            MapLine.CODEC.apply(ByteBufCodecs.list(MAX_MAP_LINES)), MapData::lines,
            MapBox.CODEC.apply(ByteBufCodecs.list(MAX_MAP_BOXES)), MapData::boxes,
            ComponentSerialization.STREAM_CODEC, MapData::legend,
            MapData::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, List<BoardLine>> BOARD = BoardLine.CODEC.apply(ByteBufCodecs.list(MAX_BOARD));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<CourierLine>> COURIERS = CourierLine.CODEC.apply(ByteBufCodecs.list(MAX_COURIERS));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<CandidateLine>> CANDIDATES =
        CandidateLine.CODEC.apply(ByteBufCodecs.list(MAX_CANDIDATES + 1));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> STOCK =
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_STOCK_LINES));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> KPIS =
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_KPI_LINES));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<RuleLine>> RULES = RuleLine.CODEC.apply(ByteBufCodecs.list(MAX_RULES));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ZoneLine>> ZONES = ZoneLine.CODEC.apply(ByteBufCodecs.list(MAX_ZONES));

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
            KPIS.encode(buf, p.kpis);
            RULES.encode(buf, p.rules);
            ZONES.encode(buf, p.zones);
            MapData.CODEC.encode(buf, p.map);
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
            STOCK.decode(buf),
            KPIS.decode(buf),
            RULES.decode(buf),
            ZONES.decode(buf),
            MapData.CODEC.decode(buf)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type()
    {
        return TYPE;
    }
}
