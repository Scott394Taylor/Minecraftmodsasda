package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.building.BuildingDepot;
import com.aexm.colonyfreight.building.BuildingFreightDock;
import com.aexm.colonyfreight.building.DepotModule;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DepotService;
import com.aexm.colonyfreight.core.FreightText;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.FreightClock;
import com.aexm.colonyfreight.dispatch.KpiReport;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.network.Box;
import com.aexm.colonyfreight.network.DistrictPlanner;
import com.aexm.colonyfreight.network.ForwardStockPlanner;
import com.aexm.colonyfreight.network.TrafficMap;
import com.aexm.colonyfreight.storage.StockAdvice;
import com.aexm.colonyfreight.storage.Zone;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongPredicate;

/**
 * Phase 6: server-side builders for the Dispatch tab's KPI, Rules, Zones and Network Map pages, and the ETA shown on
 * the board and in the hut Deliveries tab (docs/04). Everything is computed from data the scan already keeps.
 */
public final class FreightViews
{
    /** A district's own lead times are used for an ETA once it has this many finished tasks of the class. */
    static final int MIN_DISTRICT_SAMPLES = 5;

    private FreightViews()
    {
    }

    // ---------------------------------------------------------------- ETA

    /** Game ticks covered by the last {@link KpiReport#WINDOW} days by the sun (SP-3). */
    static long week(final long now)
    {
        return FreightClock.current().span(now, KpiReport.WINDOW);
    }


    /** Expected remaining wait for a board task in ticks, -1 for no data (docs/04, {@link KpiReport#eta}). */
    public static long eta(final ColonyFreightData data, final TaskBoard.Record r, final long now)
    {
        return KpiReport.eta(data.board.kpis().samples(), r.classification.priorityClass(), now - r.firstSeen, now, week(now),
            districtFilter(data, r.hutPos), MIN_DISTRICT_SAMPLES);
    }

    /** Expected lead time for a new task of this class at this hut, -1 for no data. */
    public static long expectedLead(final ColonyFreightData data, final long hut, final PriorityClass c, final long now)
    {
        return KpiReport.expectedLead(data.board.kpis().samples(), c, now, week(now), districtFilter(data, hut), MIN_DISTRICT_SAMPLES);
    }

    /** Huts in the same district as {@code hut}; null (colony-wide) when the hut has no district. */
    static LongPredicate districtFilter(final ColonyFreightData data, final long hut)
    {
        final Map<Long, String> assignment = data.districtPlan.assignment();
        final String district = assignment.get(hut);
        return district == null ? null : h -> district.equals(assignment.get(h));
    }

    // ---------------------------------------------------------------- KPI page

    public static List<Component> kpis(final ColonyFreightData data, final long now)
    {
        final List<Component> out = new ArrayList<>();
        for (final KpiReport.Series s : KpiReport.build(data.board.kpis().samples(), data.kpiDays, now, FreightConfig.onTimeTargets()))
        {
            out.add(Component.translatable("colonyfreight.gui.kpi.line", Component.translatable("colonyfreight.kpi." + s.kpi().key()),
                format(s.kpi(), s.today()), KpiReport.sparkline(s.days())));
        }
        out.add(Component.translatable("colonyfreight.gui.kpi.note"));
        return out;
    }

    static String format(final KpiReport.Kpi k, final double v)
    {
        if (Double.isNaN(v))
        {
            return "-";
        }
        return switch (k.unit())
        {
            case "s" -> FreightText.duration(Math.round(v * 20));
            case "%" -> Math.round(v) + "%";
            case "blocks" -> String.format(Locale.ROOT, "%.1f", v);
            default -> Long.toString(Math.round(v));
        };
    }

    // ---------------------------------------------------------------- Rules page

    static List<DispatchViewPayload.RuleLine> rules(final IColony colony, final ColonyFreightData data)
    {
        final List<DispatchViewPayload.RuleLine> out = new ArrayList<>();
        final Component none = Component.empty();
        out.add(new DispatchViewPayload.RuleLine("", Component.translatable("colonyfreight.gui.rules.priority"), none, none));
        if (data.rules.hutRules.isEmpty() && data.rules.itemRules.isEmpty() && data.rules.buildingRules.isEmpty())
        {
            out.add(new DispatchViewPayload.RuleLine("", Component.translatable("colonyfreight.command.rules.none"), none, none));
        }
        data.rules.hutRules.forEach((pos, c) -> out.add(new DispatchViewPayload.RuleLine("hut:" + pos,
            Component.translatable("colonyfreight.gui.rules.hut", FreightText.place(colony, pos)), classLabel(c), none)));
        data.rules.buildingRules.forEach((id, c) -> out.add(new DispatchViewPayload.RuleLine("building:" + id,
            Component.translatable("colonyfreight.gui.rules.building", id), classLabel(c), none)));
        data.rules.itemRules.forEach((id, c) -> out.add(new DispatchViewPayload.RuleLine("item:" + id,
            Component.translatable("colonyfreight.gui.rules.item", FreightText.itemName(id)), classLabel(c), none)));

        final List<BuildingDepot> depots = DepotService.depots(colony);
        if (!depots.isEmpty())
        {
            out.add(new DispatchViewPayload.RuleLine("", Component.translatable("colonyfreight.gui.rules.depot"), none, none));
        }
        for (final BuildingDepot d : depots)
        {
            final DepotModule m = d.depotModule();
            if (m == null)
            {
                continue;
            }
            for (final Map.Entry<String, ForwardStockPlanner.Rule> e : m.manualRules().entrySet())
            {
                out.add(new DispatchViewPayload.RuleLine("depot:" + d.getID().asLong() + ":" + e.getKey(),
                    Component.translatable("colonyfreight.gui.rules.depot_line", d.getID().toShortString(), FreightText.itemName(e.getKey()),
                        e.getValue().min(), e.getValue().max()),
                    Component.literal("-" + RuleActions.STEP), Component.literal("+" + RuleActions.STEP)));
            }
            if (!m.autoRules().isEmpty())
            {
                out.add(new DispatchViewPayload.RuleLine("", Component.translatable("colonyfreight.gui.rules.depot_auto", d.getID().toShortString(),
                    m.autoRules().size()), none, none));
            }
        }
        return out.size() > DispatchViewPayload.MAX_RULES ? new ArrayList<>(out.subList(0, DispatchViewPayload.MAX_RULES)) : out;
    }

    private static Component classLabel(final PriorityClass c)
    {
        return Component.translatable("colonyfreight.class." + c.key());
    }

    // ---------------------------------------------------------------- Zones page

    static List<DispatchViewPayload.ZoneLine> zones(final ColonyFreightData data)
    {
        final List<DispatchViewPayload.ZoneLine> out = new ArrayList<>();
        out.add(new DispatchViewPayload.ZoneLine(0L, Component.translatable("colonyfreight.gui.zones.header")));
        if (data.rackZones.isEmpty())
        {
            out.add(new DispatchViewPayload.ZoneLine(0L, Component.translatable("colonyfreight.command.zone.none")));
        }
        final List<Map.Entry<Long, Zone>> racks = new ArrayList<>(data.rackZones.entrySet());
        racks.sort(Map.Entry.comparingByKey());
        for (final Map.Entry<Long, Zone> e : racks)
        {
            out.add(new DispatchViewPayload.ZoneLine(e.getKey(), Component.translatable("colonyfreight.gui.zones.rack",
                BlockPos.of(e.getKey()).toShortString(), Component.translatable("colonyfreight.zone." + e.getValue().key()))));
        }
        final StockAdvice.Report r = data.stockReport;
        if (r != null && !r.abc().isEmpty())
        {
            out.add(new DispatchViewPayload.ZoneLine(0L, Component.translatable("colonyfreight.gui.zones.abc")));
            final List<Map.Entry<String, Character>> abc = new ArrayList<>(r.abc().entrySet());
            abc.sort(Comparator.comparing((Map.Entry<String, Character> e) -> e.getValue()).thenComparing(e -> e.getKey()));
            for (final Map.Entry<String, Character> e : abc)
            {
                if (out.size() >= DispatchViewPayload.MAX_ZONES)
                {
                    break;
                }
                out.add(new DispatchViewPayload.ZoneLine(0L, Component.translatable("colonyfreight.gui.zones.abc_line",
                    String.valueOf(e.getValue()), FreightText.itemName(e.getKey()), r.totals().getOrDefault(e.getKey(), 0))));
            }
        }
        return out.size() > DispatchViewPayload.MAX_ZONES ? new ArrayList<>(out.subList(0, DispatchViewPayload.MAX_ZONES)) : out;
    }

    // ---------------------------------------------------------------- Network Map page

    static DispatchViewPayload.MapData map(final IColony colony, final ColonyFreightData data, final long now)
    {
        final List<DistrictPlanner.District> districts = data.districtPlan.districts();
        final Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < districts.size(); i++)
        {
            index.put(districts.get(i).name(), i);
        }
        final List<DispatchViewPayload.MapPoint> points = new ArrayList<>();
        int huts = 0;
        for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
        {
            if (points.size() >= DispatchViewPayload.MAX_MAP_POINTS)
            {
                break;
            }
            final BlockPos p = b.getID();
            final int kind;
            int group = index.getOrDefault(data.districtPlan.assignment().get(p.asLong()), -1);
            if (b instanceof IWareHouse)
            {
                kind = DispatchViewPayload.MapPoint.WAREHOUSE;
            }
            else if (b instanceof BuildingDepot depot)
            {
                kind = DispatchViewPayload.MapPoint.DEPOT;
                final DepotModule m = depot.depotModule();
                if (m != null && m.district() != null)
                {
                    group = index.getOrDefault(m.district(), group);
                }
            }
            else if (b instanceof BuildingFreightDock)
            {
                kind = DispatchViewPayload.MapPoint.DOCK;
            }
            else
            {
                kind = DispatchViewPayload.MapPoint.HUT;
                huts++;
            }
            points.add(new DispatchViewPayload.MapPoint(kind, p.getX(), p.getZ(), group));
        }
        final List<DispatchViewPayload.MapBox> boxes = new ArrayList<>();
        for (int i = 0; i < districts.size(); i++)
        {
            for (final Box b : districts.get(i).boxes())
            {
                if (boxes.size() < DispatchViewPayload.MAX_MAP_BOXES)
                {
                    boxes.add(new DispatchViewPayload.MapBox(b.minX(), b.minZ(), b.maxX(), b.maxZ(), i));
                }
            }
        }
        final List<TrafficMap.Line> traffic = TrafficMap.lines(data.ledger.entries(), now - week(now),
            Math.min(FreightConfig.MAP_LINES.get(), DispatchViewPayload.MAX_MAP_LINES));
        final int busiest = traffic.isEmpty() ? 0 : traffic.get(0).stacks();
        final List<DispatchViewPayload.MapLine> lines = new ArrayList<>();
        for (final TrafficMap.Line l : traffic)
        {
            final BlockPos a = BlockPos.of(l.from());
            final BlockPos b = BlockPos.of(l.to());
            lines.add(new DispatchViewPayload.MapLine(a.getX(), a.getZ(), b.getX(), b.getZ(), TrafficMap.weight(l.stacks(), busiest)));
        }
        final Component legend = Component.translatable("colonyfreight.gui.map.legend", districts.size(), huts, lines.size(), busiest);
        return new DispatchViewPayload.MapData(points, lines, boxes, legend);
    }
}
