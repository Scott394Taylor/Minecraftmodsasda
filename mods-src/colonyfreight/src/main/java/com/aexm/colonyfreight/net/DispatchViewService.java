package com.aexm.colonyfreight.net;

import com.aexm.colonyfreight.building.BuildingDepot;
import com.aexm.colonyfreight.building.DepotModule;
import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DepotService;
import com.aexm.colonyfreight.core.DispatchService;
import com.aexm.colonyfreight.core.DockService;
import com.aexm.colonyfreight.core.FreightActions;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.core.FreightText;
import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.DispatcherProfile;
import com.aexm.colonyfreight.dispatch.FreightClock;
import com.aexm.colonyfreight.dispatch.KpiDays;
import com.aexm.colonyfreight.dispatch.KpiWindow;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.network.DistrictPlanner;
import com.aexm.colonyfreight.network.Replenishment;
import com.aexm.colonyfreight.storage.StockAdvice;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.CourierAssignmentModule;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Server side of the Warehouse Dispatch tab. Builds the view from the same data the commands read and applies
 * button presses through {@link FreightActions}. Viewing needs ACCESS_HUTS, changing needs MANAGE_HUTS, and the
 * position must be a Warehouse of that colony.
 */
public final class DispatchViewService
{
    private DispatchViewService()
    {
    }

    public static void sendView(final ServerPlayer player, final int colonyId, final ResourceLocation dimension, final BlockPos pos)
    {
        final IColony colony = colony(player, colonyId, dimension, Action.ACCESS_HUTS);
        final IWareHouse wh = colony == null ? null : warehouse(colony, pos);
        final ColonyFreightData data = wh == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return;
        }
        PacketDistributor.sendToPlayer(player, build(player, colony, wh, data));
    }

    public static void perform(final ServerPlayer player, final DispatchActionPayload p)
    {
        final IColony colony = colony(player, p.colonyId(), p.dimension(), Action.MANAGE_HUTS);
        final IWareHouse wh = colony == null ? null : warehouse(colony, p.warehouse());
        final ColonyFreightData data = wh == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return;
        }
        switch (p.action())
        {
            case DispatchActionPayload.MODE_DISPATCH -> FreightActions.setEnabled(data, true);
            case DispatchActionPayload.MODE_VANILLA -> FreightActions.setEnabled(data, false);
            case DispatchActionPayload.SEAT -> FreightActions.setDispatcher(colony, data, Math.max(0, p.citizenId()));
            case DispatchActionPayload.CLEAR_SEAT -> FreightActions.setDispatcher(colony, data, -1);
            case DispatchActionPayload.ROLE ->
            {
                final Specialization sp = Specialization.parse(p.value());
                if (sp != null && sp.selectable())
                {
                    FreightActions.setRole(colony, data, p.citizenId(), sp);
                }
            }
            case DispatchActionPayload.PIN -> feedback(player, DispatchService.pin(colony, data, p.value()), "pin");
            case DispatchActionPayload.CANCEL -> feedback(player, DispatchService.cancel(colony, p.value()), "cancel");
            case DispatchActionPayload.REASSIGN -> feedback(player, DispatchService.reassign(colony, data, p.value()), "reassign");
            case DispatchActionPayload.RULE_B1 -> RuleActions.button(player, colony, data, p.value(), true);
            case DispatchActionPayload.RULE_B2 -> RuleActions.button(player, colony, data, p.value(), false);
            case DispatchActionPayload.RULE_REMOVE -> RuleActions.remove(colony, data, p.value());
            case DispatchActionPayload.RULE_ADD_HELD -> RuleActions.addHeld(player, data);
            case DispatchActionPayload.ZONE_CLEAR -> RuleActions.clearZone(data, p.value());
            default ->
            {
                return;
            }
        }
        PacketDistributor.sendToPlayer(player, build(player, colony, wh, data));
    }

    private static void feedback(final ServerPlayer player, final DispatchService.ManualResult r, final String action)
    {
        player.displayClientMessage(Component.translatable("colonyfreight.gui.action." + action + "." + r.name().toLowerCase(Locale.ROOT)), true);
    }

    private static IColony colony(final ServerPlayer player, final int colonyId, final ResourceLocation dimension, final Action needed)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(colonyId, ResourceKey.create(Registries.DIMENSION, dimension));
        if (colony == null || !colony.getPermissions().hasPermission(player, needed))
        {
            return null;
        }
        return colony;
    }

    private static IWareHouse warehouse(final IColony colony, final BlockPos pos)
    {
        final IBuilding b = colony.getServerBuildingManager().getBuilding(pos);
        return b instanceof IWareHouse wh ? wh : null;
    }

    static DispatchViewPayload build(final ServerPlayer player, final IColony colony, final IWareHouse wh, final ColonyFreightData data)
    {
        final boolean canManage = colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS);
        final ICitizenData dispatcher = DispatchService.dispatcher(colony, data);

        final Component status;
        if (!FreightConfig.ENABLED.get())
        {
            status = Component.translatable("colonyfreight.gui.status.server_off");
        }
        else if (!data.enabled)
        {
            status = Component.translatable("colonyfreight.gui.status.vanilla");
        }
        else if (dispatcher == null)
        {
            status = Component.translatable("colonyfreight.gui.status.no_dispatcher");
        }
        else if (!DispatchService.canDispatch(wh))
        {
            status = Component.translatable("colonyfreight.gui.status.level", FreightConfig.DISPATCH_MIN_WAREHOUSE_LEVEL.get());
        }
        else
        {
            status = Component.translatable("colonyfreight.gui.status.active");
        }

        final Component dispatcherLine;
        if (dispatcher == null)
        {
            dispatcherLine = Component.translatable("colonyfreight.gui.dispatcher.none");
        }
        else
        {
            final DispatcherProfile p = DispatchService.profile(colony, data);
            dispatcherLine = Component.translatable("colonyfreight.gui.dispatcher.seated", dispatcher.getName(),
                FreightText.seconds(p.intervalTicks()), p.managedCouriers());
        }

        final long now = colony.getWorld().getGameTime();
        final Map<PriorityClass, Integer> backlog = data.board.backlogByClass();
        final KpiWindow.Summary day = data.board.kpis().summary(now, FreightClock.current().span(now, 1), null);
        final Component summary = Component.translatable("colonyfreight.gui.summary",
            backlog.get(PriorityClass.CRITICAL), backlog.get(PriorityClass.HIGH), backlog.get(PriorityClass.NORMAL), backlog.get(PriorityClass.LOW),
            day.completed(), FreightText.seconds(day.meanLeadTicks()), FreightText.seconds(day.p90LeadTicks()));

        return new DispatchViewPayload(wh.getPosition(), canManage, data.enabled, status, dispatcherLine, summary,
            board(colony, data, now), couriers(wh, data, now), candidates(colony, data), stock(colony, data),
            FreightViews.kpis(data, now), FreightViews.rules(colony, data), FreightViews.zones(data), FreightViews.map(colony, data, now));
    }

    private static List<DispatchViewPayload.BoardLine> board(final IColony colony, final ColonyFreightData data, final long now)
    {
        final List<TaskBoard.Record> records = new ArrayList<>(data.board.records());
        records.sort(Comparator.comparingInt((TaskBoard.Record r) -> -r.effective).thenComparingLong(r -> r.firstSeen));
        final List<DispatchViewPayload.BoardLine> out = new ArrayList<>();
        for (final TaskBoard.Record r : records.subList(0, Math.min(DispatchViewPayload.MAX_BOARD, records.size())))
        {
            final IBuilding hut = colony.getServerBuildingManager().getBuilding(BlockPos.of(r.hutPos));
            final Component target = hut == null
                ? Component.literal(BlockPos.of(r.hutPos).toShortString())
                : Component.translatable(hut.getBuildingDisplayName());
            final Component main = Component.translatable("colonyfreight.gui.board.main",
                Component.translatable("colonyfreight.kind." + r.kind.name().toLowerCase(Locale.ROOT)),
                r.item.isEmpty() ? "-" : r.count + "x " + r.item,
                target);
            final Component who = r.courierId < 0
                ? Component.translatable("colonyfreight.board.queued")
                : FreightText.assignedTo(colony, r.courierId, data.assignNotes.get(r.id));
            final Component reason = Component.translatable("colonyfreight.reason." + r.classification.reason());
            final long eta = FreightViews.eta(data, r, now);
            final Component etaText = Component.translatable(eta < 0 ? "colonyfreight.gui.eta.unknown" : "colonyfreight.gui.eta", FreightText.duration(eta));
            final Component detail = data.shortSince.containsKey(r.id)
                ? Component.translatable("colonyfreight.gui.board.short", FreightText.seconds(now - r.firstSeen), reason)
                : Component.translatable("colonyfreight.gui.board.detail_eta", who, FreightText.seconds(now - r.firstSeen), etaText, reason);
            out.add(new DispatchViewPayload.BoardLine(r.id, r.classification.priorityClass().key(), r.kind.name().toLowerCase(Locale.ROOT),
                data.pinned.contains(r.id), main, detail));
        }
        return out;
    }

    private static List<Component> stock(final IColony colony, final ColonyFreightData data)
    {
        final List<Component> out = new ArrayList<>();
        final StockAdvice.Report r = data.stockReport;
        out.add(r == null ? Component.translatable("colonyfreight.command.stock.pending") : FreightText.stockSummary(r));
        // Phase 4: one line per district with its Depot (docs/04; the full Network Map window is Phase 6).
        final List<DistrictPlanner.District> districts = data.districtPlan.districts();
        if (!districts.isEmpty())
        {
            out.add(Component.translatable("colonyfreight.stock.network_header"));
            final Map<String, BuildingDepot> active = DepotService.active(colony, data);
            for (final DistrictPlanner.District d : districts)
            {
                final BuildingDepot depot = active.get(d.name());
                final DepotModule m = depot == null ? null : depot.depotModule();
                final Component depotText = m == null
                    ? Component.translatable("colonyfreight.stock.network_none")
                    : Component.translatable("colonyfreight.stock.network_depot", depot.getBuildingLevel(), m.lines().size(),
                        m.lines().stream().filter(l -> l.urgent() || l.action() == Replenishment.Action.WAIT_STOCK).count());
                out.add(Component.translatable("colonyfreight.stock.network_line", d.name(), d.huts().size(), depotText));
            }
        }
        // Phase 5: one line per Freight Dock (staged freight and whether a put-away pickup is open).
        for (final com.aexm.colonyfreight.building.BuildingFreightDock dock : DockService.docks(colony))
        {
            final com.aexm.colonyfreight.building.DockModule dm = dock.dockModule();
            if (dm != null && dock.getBuildingLevel() >= 1)
            {
                out.add(Component.translatable("colonyfreight.stock.dock_line", dock.getID().toShortString(), dm.stagedItems(),
                    Component.translatable(dm.pickupOpen() ? "colonyfreight.dock.put_away.open" : "colonyfreight.dock.put_away.none")));
            }
        }
        for (final ColonyFreightData.ReservationIssue i : data.reservationIssues)
        {
            out.add(FreightText.reservationIssue(i));
        }
        if (r != null)
        {
            for (final StockAdvice.Advice a : r.advice())
            {
                out.add(FreightText.advice(a));
            }
        }
        final List<ColonyFreightData.CountLine> counts = new ArrayList<>(data.countHistory);
        java.util.Collections.reverse(counts);
        for (final ColonyFreightData.CountLine l : counts)
        {
            out.add(FreightText.countLine(l));
        }
        return out.size() > DispatchViewPayload.MAX_STOCK_LINES ? new ArrayList<>(out.subList(0, DispatchViewPayload.MAX_STOCK_LINES)) : out;
    }

    private static List<DispatchViewPayload.CourierLine> couriers(final IWareHouse wh, final ColonyFreightData data, final long now)
    {
        final List<DispatchViewPayload.CourierLine> out = new ArrayList<>();
        final CourierAssignmentModule module = wh.getModule(CourierAssignmentModule.class);
        if (module == null)
        {
            return out;
        }
        for (final ICitizenData c : module.getAssignedCitizen())
        {
            if (out.size() >= DispatchViewPayload.MAX_COURIERS)
            {
                break;
            }
            if (!(c.getJob() instanceof JobDeliveryman job))
            {
                continue;
            }
            final Specialization sp = data.specializations.getOrDefault(c.getId(), Specialization.GENERALIST);
            final String state = c.isAsleep() ? "asleep" : c.isWorking() ? "working" : "resting";
            final double[] today = data.courierToday.get(c.getId());
            final boolean fresh = today != null && today[0] == KpiDays.dayOf(now);
            final String busy = fresh && today[1] > 0 ? Math.round(100.0 * today[2] / today[1]) + "%" : "-";
            final long blocks = fresh ? Math.round(today[3]) : 0;
            out.add(new DispatchViewPayload.CourierLine(c.getId(), c.getName(), sp.key(),
                Component.translatable("colonyfreight.gui.courier.detail_today", job.getTaskQueue().size(), job.getMaxParallelDeliveries(),
                    Component.translatable("colonyfreight.courier_state." + state), busy, blocks)));
        }
        return out;
    }

    private static List<DispatchViewPayload.CandidateLine> candidates(final IColony colony, final ColonyFreightData data)
    {
        final List<DispatchViewPayload.CandidateLine> out = new ArrayList<>();
        final List<ICitizenData> list = new ArrayList<>(FreightActions.candidates(colony, DispatchViewPayload.MAX_CANDIDATES));
        final ICitizenData seated = DispatchService.dispatcher(colony, data);
        if (seated != null && list.stream().noneMatch(c -> c.getId() == seated.getId()))
        {
            list.add(0, seated);
        }
        for (final ICitizenData c : list)
        {
            final int intel = c.getCitizenSkillHandler().getLevel(Skill.Intelligence);
            final int adapt = c.getCitizenSkillHandler().getLevel(Skill.Adaptability);
            final DispatcherProfile p = DispatcherProfile.fromSkills(intel, adapt);
            out.add(new DispatchViewPayload.CandidateLine(c.getId(), c.getName(),
                Component.translatable("colonyfreight.gui.candidate.detail", intel, adapt, FreightText.seconds(p.intervalTicks()),
                    p.managedCouriers()),
                seated != null && seated.getId() == c.getId()));
        }
        return out;
    }
}
