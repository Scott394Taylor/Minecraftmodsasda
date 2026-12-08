package com.aexm.colonyfreight.command;

import com.aexm.colonyfreight.config.FreightConfig;
import com.aexm.colonyfreight.core.DispatchService;
import com.aexm.colonyfreight.core.FreightActions;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.core.FreightText;
import com.aexm.colonyfreight.core.StockService;
import com.aexm.colonyfreight.courier.Specialization;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.dispatch.DispatcherProfile;
import com.aexm.colonyfreight.dispatch.FreightClock;
import com.aexm.colonyfreight.dispatch.KpiWindow;
import com.aexm.colonyfreight.dispatch.PriorityClass;
import com.aexm.colonyfreight.dispatch.TaskBoard;
import com.aexm.colonyfreight.net.FreightViews;
import com.aexm.colonyfreight.storage.Ledger;
import com.aexm.colonyfreight.storage.StockAdvice;
import com.aexm.colonyfreight.storage.Zone;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.IWareHouse;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.core.colony.buildings.modules.CourierAssignmentModule;
import com.minecolonies.core.colony.jobs.JobDeliveryman;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * {@code /colonyfreight} commands for the colony the player stands in. Viewing needs MineColonies' ACCESS_HUTS
 * permission, changing anything needs MANAGE_HUTS, so they work for non-op colony officers too.
 * The Warehouse window's Dispatch tab offers the same actions through {@link FreightActions}.
 */
public final class FreightCommands
{
    private FreightCommands()
    {
    }

    public static void register(final RegisterCommandsEvent event)
    {
        final var root = Commands.literal("colonyfreight");
        root.then(Commands.literal("status").executes(FreightCommands::status));
        root.then(Commands.literal("board").executes(ctx -> board(ctx, 10))
            .then(Commands.argument("count", IntegerArgumentType.integer(1, 50)).executes(ctx -> board(ctx, IntegerArgumentType.getInteger(ctx, "count")))));
        root.then(Commands.literal("mode")
            .then(Commands.literal("dispatch").executes(ctx -> setEnabled(ctx, true)))
            .then(Commands.literal("vanilla").executes(ctx -> setEnabled(ctx, false))));

        root.then(Commands.literal("dispatcher")
            .then(Commands.literal("candidates").executes(FreightCommands::candidates))
            .then(Commands.literal("clear").executes(ctx -> setDispatcher(ctx, -1)))
            .then(Commands.literal("set").then(Commands.argument("citizenId", IntegerArgumentType.integer(1))
                .executes(ctx -> setDispatcher(ctx, IntegerArgumentType.getInteger(ctx, "citizenId"))))));

        root.then(Commands.literal("couriers").executes(FreightCommands::couriers));
        final var role = Commands.argument("citizenId", IntegerArgumentType.integer(1));
        for (final Specialization sp : Specialization.values())
        {
            if (sp.selectable())
            {
                role.then(Commands.literal(sp.key()).executes(ctx -> setRole(ctx, sp)));
            }
        }
        root.then(Commands.literal("courier").then(role));

        final var rule = Commands.literal("rule");
        rule.then(Commands.literal("list").executes(FreightCommands::listRules));
        rule.then(Commands.literal("hut").then(withClasses(Commands.argument("pos", BlockPosArgument.blockPos()), FreightCommands::setHutRule)));
        rule.then(Commands.literal("building").then(withClasses(Commands.argument("id", ResourceLocationArgument.id()), (ctx, c) -> setMapRule(ctx, c, true))));
        rule.then(Commands.literal("item").then(withClasses(Commands.argument("id", ResourceLocationArgument.id()), (ctx, c) -> setMapRule(ctx, c, false))));
        root.then(rule);

        // Phase 3: storage
        final var zone = Commands.literal("zone");
        for (final Zone z : Zone.values())
        {
            zone.then(Commands.literal(z.key()).executes(ctx -> setZone(ctx, z)));
        }
        zone.then(Commands.literal("clear").executes(ctx -> setZone(ctx, null)));
        zone.then(Commands.literal("list").executes(FreightCommands::listZones));
        root.then(zone);
        root.then(Commands.literal("stock").executes(FreightCommands::stock));
        root.then(Commands.literal("count").executes(FreightCommands::countHistory));
        root.then(Commands.literal("kpi").executes(FreightCommands::kpi));
        root.then(Commands.literal("ledger").executes(ctx -> ledger(ctx, 10))
            .then(Commands.argument("count", IntegerArgumentType.integer(1, 50)).executes(ctx -> ledger(ctx, IntegerArgumentType.getInteger(ctx, "count")))));
        NetworkCommands.attach(root);
        DockCommands.attach(root);
        event.getDispatcher().register(root);
    }

    /**
     * Adds "critical|high|normal|low|default" literals under a rule argument. "default" removes the player's rule.
     */
    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T withClasses(
        final T arg,
        final BiFunction<CommandContext<CommandSourceStack>, PriorityClass, Integer> action)
    {
        for (final PriorityClass c : PriorityClass.values())
        {
            arg.then(Commands.literal(c.key()).executes(ctx -> action.apply(ctx, c)));
        }
        arg.then(Commands.literal("default").executes(ctx -> action.apply(ctx, null)));
        return arg;
    }

    private static int status(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        final CommandSourceStack src = ctx.getSource();
        final String mode = !FreightConfig.ENABLED.get() ? "disabled_server" : data.enabled ? "dispatch" : "vanilla";
        src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.header", colony.getName(),
            Component.translatable("colonyfreight.mode." + mode)), false);

        final ICitizenData d = DispatchService.dispatcher(colony, data);
        if (d == null)
        {
            src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.no_dispatcher"), false);
        }
        else
        {
            final DispatcherProfile p = DispatchService.profile(colony, data);
            src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.dispatcher", d.getName(), d.getId(),
                p.intervalTicks(), p.managedCouriers(), p.lookahead()), false);
            if (!DispatchService.dispatchActive(colony, data) && data.enabled)
            {
                src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.no_office",
                    FreightConfig.DISPATCH_MIN_WAREHOUSE_LEVEL.get()), false);
            }
        }

        final Map<PriorityClass, Integer> backlog = data.board.backlogByClass();
        src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.backlog",
            backlog.get(PriorityClass.CRITICAL), backlog.get(PriorityClass.HIGH), backlog.get(PriorityClass.NORMAL), backlog.get(PriorityClass.LOW)), false);

        final long now = colony.getWorld().getGameTime();
        final KpiWindow.Summary day = data.board.kpis().summary(now, FreightClock.current().span(now, 1), null);
        final KpiWindow.Summary week = data.board.kpis().summary(now, FreightClock.current().span(now, 7), null);
        src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.kpi_day", day.completed(), day.failed(),
            FreightText.seconds(day.meanLeadTicks()), FreightText.seconds(day.p90LeadTicks())), false);
        src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.kpi_week", week.completed(), week.failed(),
            FreightText.seconds(week.meanLeadTicks()), FreightText.seconds(week.p90LeadTicks())), false);
        src.sendSuccess(() -> Component.translatable("colonyfreight.command.status.cost", data.lastScanNanos / 1000L, data.lastReorders,
            data.lastAssignments), false);
        return 1;
    }

    private static int board(final CommandContext<CommandSourceStack> ctx, final int count) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        final List<TaskBoard.Record> records = new ArrayList<>(data.board.records());
        records.sort(Comparator.comparingInt((TaskBoard.Record r) -> -r.effective).thenComparingLong(r -> r.firstSeen));
        if (records.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.board.empty"), false);
            return 1;
        }
        final long now = colony.getWorld().getGameTime();
        for (final TaskBoard.Record r : records.subList(0, Math.min(count, records.size())))
        {
            final BlockPos hut = BlockPos.of(r.hutPos);
            final Component who = r.courierId < 0
                ? Component.translatable("colonyfreight.board.queued")
                : FreightText.assignedTo(colony, r.courierId, data.assignNotes.get(r.id));
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.board.line",
                Component.translatable("colonyfreight.class." + r.classification.priorityClass().key()),
                Component.translatable("colonyfreight.kind." + r.kind.name().toLowerCase(Locale.ROOT)),
                r.item.isEmpty() ? "-" : r.count + "x " + r.item,
                hut.getX() + " " + hut.getY() + " " + hut.getZ(),
                who,
                FreightText.seconds(now - r.firstSeen),
                r.effective,
                Component.translatable("colonyfreight.reason." + r.classification.reason())), false);
        }
        return 1;
    }

    private static int couriers(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        int n = 0;
        for (final IWareHouse wh : colony.getServerBuildingManager().getWareHouses())
        {
            final CourierAssignmentModule module = wh.getModule(CourierAssignmentModule.class);
            if (module == null)
            {
                continue;
            }
            for (final ICitizenData c : module.getAssignedCitizen())
            {
                if (!(c.getJob() instanceof JobDeliveryman job))
                {
                    continue;
                }
                n++;
                final Specialization sp = data.specializations.getOrDefault(c.getId(), Specialization.GENERALIST);
                final String state = c.isAsleep() ? "asleep" : c.isWorking() ? "working" : "resting";
                ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.courier_line", c.getId(), c.getName(),
                    Component.translatable("colonyfreight.spec." + sp.key()), job.getTaskQueue().size(), job.getMaxParallelDeliveries(),
                    Component.translatable("colonyfreight.courier_state." + state)), false);
            }
        }
        if (n == 0)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.no_couriers"), false);
        }
        return 1;
    }

    private static int setRole(final CommandContext<CommandSourceStack> ctx, final Specialization sp) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        final int id = IntegerArgumentType.getInteger(ctx, "citizenId");
        if (FreightActions.setRole(colony, data, id, sp) != FreightActions.Result.OK)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyfreight.command.not_courier", id));
            return 0;
        }
        final ICitizenData c = colony.getCitizenManager().getCivilian(id);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.role_set", c.getName(),
            Component.translatable("colonyfreight.spec." + sp.key())), true);
        return 1;
    }

    private static int setEnabled(final CommandContext<CommandSourceStack> ctx, final boolean enabled) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        FreightActions.setEnabled(data, enabled);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.mode_set", colony.getName(),
            Component.translatable("colonyfreight.mode." + (enabled ? "dispatch" : "vanilla"))), true);
        return 1;
    }

    private static int candidates(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        if (colony == null)
        {
            return 0;
        }
        for (final ICitizenData c : FreightActions.candidates(colony, 8))
        {
            final DispatcherProfile p = DispatcherProfile.fromSkills(
                c.getCitizenSkillHandler().getLevel(Skill.Intelligence), c.getCitizenSkillHandler().getLevel(Skill.Adaptability));
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.candidate", c.getId(), c.getName(),
                c.getCitizenSkillHandler().getLevel(Skill.Intelligence), c.getCitizenSkillHandler().getLevel(Skill.Adaptability),
                p.intervalTicks(), p.managedCouriers()), false);
        }
        return 1;
    }

    private static int setDispatcher(final CommandContext<CommandSourceStack> ctx, final int citizenId) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        if (FreightActions.setDispatcher(colony, data, citizenId) != FreightActions.Result.OK)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyfreight.command.no_citizen", citizenId));
            return 0;
        }
        if (citizenId < 0)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.dispatcher_cleared"), true);
            return 1;
        }
        final ICitizenData c = colony.getCitizenManager().getCivilian(citizenId);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.dispatcher_set", c.getName()), true);
        return 1;
    }

    private static int listRules(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        if (data.rules.hutRules.isEmpty() && data.rules.itemRules.isEmpty() && data.rules.buildingRules.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.rules.none"), false);
            return 1;
        }
        data.rules.hutRules.forEach((pos, c) -> {
            final BlockPos p = BlockPos.of(pos);
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.rules.hut", p.getX() + " " + p.getY() + " " + p.getZ(),
                Component.translatable("colonyfreight.class." + c.key())), false);
        });
        data.rules.buildingRules.forEach((id, c) -> ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.rules.building", id,
            Component.translatable("colonyfreight.class." + c.key())), false));
        data.rules.itemRules.forEach((id, c) -> ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.rules.item", id,
            Component.translatable("colonyfreight.class." + c.key())), false));
        return 1;
    }

    private static int setHutRule(final CommandContext<CommandSourceStack> ctx, final PriorityClass c)
    {
        try
        {
            final ServerPlayer player = ctx.getSource().getPlayerOrException();
            final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
            final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
            if (data == null)
            {
                return 0;
            }
            final BlockPos pos = BlockPosArgument.getBlockPos(ctx, "pos");
            final IBuilding b = colony.getServerBuildingManager().getBuilding(pos);
            if (b == null)
            {
                ctx.getSource().sendFailure(Component.translatable("colonyfreight.command.no_hut"));
                return 0;
            }
            if (c == null)
            {
                data.rules.hutRules.remove(pos.asLong());
            }
            else
            {
                data.rules.hutRules.put(pos.asLong(), c);
            }
            FreightState.markDirty();
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.rule_set"), true);
            return 1;
        }
        catch (final CommandSyntaxException e)
        {
            ctx.getSource().sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
    }

    private static int setMapRule(final CommandContext<CommandSourceStack> ctx, final PriorityClass c, final boolean building)
    {
        try
        {
            final ServerPlayer player = ctx.getSource().getPlayerOrException();
            final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
            final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
            if (data == null)
            {
                return 0;
            }
            final String id = ResourceLocationArgument.getId(ctx, "id").toString();
            final Map<String, PriorityClass> map = building ? data.rules.buildingRules : data.rules.itemRules;
            if (c == null)
            {
                map.remove(id);
            }
            else
            {
                map.put(id, c);
            }
            FreightState.markDirty();
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.rule_set"), true);
            return 1;
        }
        catch (final CommandSyntaxException e)
        {
            ctx.getSource().sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
    }

    /** Tags the Warehouse rack the player is looking at (both halves of a double rack) with a zone, or clears it. */
    private static int setZone(final CommandContext<CommandSourceStack> ctx, final Zone z) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        final HitResult hit = player.pick(6.0D, 1.0F, false);
        if (!(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyfreight.command.zone.look"));
            return 0;
        }
        final BlockPos pos = bhr.getBlockPos();
        if (!StockService.warehouseContainers(colony).contains(pos)
            || !(player.level().getBlockEntity(pos) instanceof AbstractTileEntityRack rack))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyfreight.command.zone.not_rack"));
            return 0;
        }
        final List<BlockPos> targets = new ArrayList<>();
        targets.add(pos);
        if (rack.getOtherChest() != null)
        {
            targets.add(rack.getOtherChest().getBlockPos());
        }
        for (final BlockPos p : targets)
        {
            if (z == null)
            {
                data.rackZones.remove(p.asLong());
            }
            else
            {
                data.rackZones.put(p.asLong(), z);
            }
        }
        data.nextStockTick = 0;
        FreightState.markDirty();
        ctx.getSource().sendSuccess(() -> z == null
            ? Component.translatable("colonyfreight.command.zone.cleared")
            : Component.translatable("colonyfreight.command.zone.set", Component.translatable("colonyfreight.zone." + z.key())), true);
        return 1;
    }

    /** Phase 6: the KPI panel in chat (today's value and a 7-day sparkline per KPI). */
    private static int kpi(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        for (final Component line : FreightViews.kpis(data, colony.getWorld().getGameTime()))
        {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int listZones(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        final Map<Zone, Integer> counts = new java.util.EnumMap<>(Zone.class);
        data.rackZones.values().forEach(z -> counts.merge(z, 1, Integer::sum));
        if (counts.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.zone.none"), false);
            return 1;
        }
        counts.forEach((z, n) -> ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.zone.line",
            Component.translatable("colonyfreight.zone." + z.key()), n), false));
        return 1;
    }

    private static int stock(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        final StockAdvice.Report r = data.stockReport;
        if (r == null)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.stock.pending"), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> FreightText.stockSummary(r), false);
        for (final StockAdvice.Advice a : r.advice().subList(0, Math.min(10, r.advice().size())))
        {
            ctx.getSource().sendSuccess(() -> FreightText.advice(a), false);
        }
        for (final ColonyFreightData.ReservationIssue i : data.reservationIssues)
        {
            ctx.getSource().sendSuccess(() -> FreightText.reservationIssue(i), false);
        }
        return 1;
    }

    private static int countHistory(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        if (data.countHistory.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable(data.countBaseline == null
                ? "colonyfreight.command.count.first" : "colonyfreight.command.count.clean"), false);
            return 1;
        }
        for (final ColonyFreightData.CountLine l : data.countHistory)
        {
            ctx.getSource().sendSuccess(() -> FreightText.countLine(l), false);
        }
        return 1;
    }

    private static int ledger(final CommandContext<CommandSourceStack> ctx, final int n) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return 0;
        }
        final List<Ledger.Entry> latest = data.ledger.latest(n);
        if (latest.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.ledger.empty"), false);
            return 1;
        }
        final long now = colony.getWorld().getGameTime();
        for (final Ledger.Entry e : latest)
        {
            ctx.getSource().sendSuccess(() -> FreightText.ledgerLine(colony, e, now), false);
        }
        return 1;
    }

    static IColony colonyHere(final CommandContext<CommandSourceStack> ctx, final ServerPlayer player, final Action needed)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        if (colony == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyfreight.command.no_colony"));
            return null;
        }
        if (!colony.getPermissions().hasPermission(player, needed))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyfreight.command.no_permission"));
            return null;
        }
        return colony;
    }
}
