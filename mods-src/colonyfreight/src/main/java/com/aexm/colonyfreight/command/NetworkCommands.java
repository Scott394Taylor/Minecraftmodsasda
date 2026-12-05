package com.aexm.colonyfreight.command;

import com.aexm.colonyfreight.building.BuildingDepot;
import com.aexm.colonyfreight.building.DepotModule;
import com.aexm.colonyfreight.core.DepotService;
import com.aexm.colonyfreight.core.DistrictService;
import com.aexm.colonyfreight.core.FreightState;
import com.aexm.colonyfreight.core.FreightText;
import com.aexm.colonyfreight.core.StockService;
import com.aexm.colonyfreight.data.ColonyFreightData;
import com.aexm.colonyfreight.network.Box;
import com.aexm.colonyfreight.network.DistrictPlanner;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.Action;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Phase 4 commands (docs/04): {@code /colonyfreight district ...} draws player districts as boxes (two corners,
 * like MineColonies' area tools) and lists the plan; {@code /colonyfreight depot ...} edits the forward-stock rules
 * of the Depot the player looks at (or the nearest one within 24 blocks), using the item in the main hand.
 */
final class NetworkCommands
{
    private static final int MAX_BOXES = 16;
    private static final double DEPOT_REACH = 24.0;

    private NetworkCommands()
    {
    }

    static void attach(final LiteralArgumentBuilder<CommandSourceStack> root)
    {
        final var district = Commands.literal("district");
        district.then(Commands.literal("list").executes(NetworkCommands::listDistricts));
        district.then(Commands.literal("here").executes(NetworkCommands::here));
        district.then(Commands.literal("rebuild").executes(NetworkCommands::rebuild));
        district.then(Commands.literal("set").then(Commands.argument("name", StringArgumentType.word())
            .then(Commands.argument("from", BlockPosArgument.blockPos()).then(Commands.argument("to", BlockPosArgument.blockPos())
                .executes(NetworkCommands::addBox)))));
        district.then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.word()).executes(NetworkCommands::removeDistrict)));
        root.then(district);

        final var depot = Commands.literal("depot");
        depot.then(Commands.literal("info").executes(NetworkCommands::depotInfo));
        depot.then(Commands.literal("stock").then(Commands.argument("min", IntegerArgumentType.integer(0, 100000))
            .then(Commands.argument("max", IntegerArgumentType.integer(1, 100000)).executes(NetworkCommands::depotStock))));
        depot.then(Commands.literal("unstock").executes(ctx -> depotHeld(ctx, false)));
        depot.then(Commands.literal("include").executes(ctx -> depotHeld(ctx, true)));
        depot.then(Commands.literal("auto")
            .then(Commands.literal("on").executes(ctx -> depotAuto(ctx, true)))
            .then(Commands.literal("off").executes(ctx -> depotAuto(ctx, false))));
        root.then(depot);
    }

    private record Ctx(ServerPlayer player, IColony colony, ColonyFreightData data)
    {
    }

    private static Ctx ctx(final CommandContext<CommandSourceStack> c, final Action needed) throws CommandSyntaxException
    {
        final ServerPlayer player = c.getSource().getPlayerOrException();
        final IColony colony = FreightCommands.colonyHere(c, player, needed);
        final ColonyFreightData data = colony == null ? null : FreightState.data(colony);
        if (data == null)
        {
            return null;
        }
        DistrictService.plan(colony, data, colony.getWorld().getGameTime());
        return new Ctx(player, colony, data);
    }

    // ---------------------------------------------------------------- districts

    private static int listDistricts(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.ACCESS_HUTS);
        if (x == null)
        {
            return 0;
        }
        final List<DistrictPlanner.District> list = x.data().districtPlan.districts();
        if (list.isEmpty())
        {
            c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.district.none"), false);
            return 1;
        }
        final Map<String, BuildingDepot> active = DepotService.active(x.colony(), x.data());
        for (final DistrictPlanner.District d : list)
        {
            final BuildingDepot depot = active.get(d.name());
            final Component depotText = depot == null
                ? Component.translatable("colonyfreight.command.district.no_depot")
                : Component.translatable("colonyfreight.command.district.depot", depot.getID().toShortString(), depot.getBuildingLevel());
            c.getSource().sendSuccess(() -> Component.translatable(d.manual() ? "colonyfreight.command.district.line_manual" : "colonyfreight.command.district.line_auto",
                d.name(), d.huts().size(), Math.round(d.cx()), Math.round(d.cz()), depotText), false);
        }
        return 1;
    }

    private static int here(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.ACCESS_HUTS);
        if (x == null)
        {
            return 0;
        }
        final String name = DistrictService.districtOf(x.data(), x.player().blockPosition());
        c.getSource().sendSuccess(() -> name == null
            ? Component.translatable("colonyfreight.command.district.none")
            : Component.translatable("colonyfreight.command.district.here", name), false);
        return 1;
    }

    private static int rebuild(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.MANAGE_HUTS);
        if (x == null)
        {
            return 0;
        }
        DistrictService.rebuild(x.colony(), x.data(), x.colony().getWorld().getGameTime());
        c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.district.rebuilt", x.data().districtPlan.districts().size()), true);
        return 1;
    }

    private static int addBox(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.MANAGE_HUTS);
        if (x == null)
        {
            return 0;
        }
        final String name = StringArgumentType.getString(c, "name");
        if (DistrictPlanner.looksAutomatic(name))
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.district.bad_name", name));
            return 0;
        }
        final BlockPos a = BlockPosArgument.getBlockPos(c, "from");
        final BlockPos b = BlockPosArgument.getBlockPos(c, "to");
        final List<Box> boxes = new ArrayList<>(x.data().manualDistricts.getOrDefault(name, List.of()));
        if (boxes.size() >= MAX_BOXES)
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.district.too_many", MAX_BOXES));
            return 0;
        }
        final Box box = Box.of(a.getX(), a.getZ(), b.getX(), b.getZ());
        boxes.add(box);
        x.data().manualDistricts.put(name, boxes);
        x.data().districtsDirty = true;
        FreightState.markDirty();
        c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.district.set", name, DistrictService.boxes(List.of(box))), true);
        return 1;
    }

    private static int removeDistrict(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.MANAGE_HUTS);
        if (x == null)
        {
            return 0;
        }
        final String name = StringArgumentType.getString(c, "name");
        if (x.data().manualDistricts.remove(name) == null)
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.district.unknown", name));
            return 0;
        }
        x.data().districtsDirty = true;
        FreightState.markDirty();
        c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.district.removed", name), true);
        return 1;
    }

    // ---------------------------------------------------------------- depots

    /** The Depot whose hut or rack the player looks at, else the nearest Depot within reach. */
    private static BuildingDepot target(final CommandContext<CommandSourceStack> c, final Ctx x)
    {
        final List<BuildingDepot> depots = DepotService.depots(x.colony());
        final HitResult hit = x.player().pick(6.0D, 1.0F, false);
        if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK)
        {
            for (final BuildingDepot d : depots)
            {
                if (d.getID().equals(bhr.getBlockPos()) || d.getContainers().contains(bhr.getBlockPos()))
                {
                    return d;
                }
            }
        }
        BuildingDepot best = null;
        double bestD = DEPOT_REACH * DEPOT_REACH;
        for (final BuildingDepot d : depots)
        {
            final double dist = d.getID().distSqr(x.player().blockPosition());
            if (dist <= bestD)
            {
                bestD = dist;
                best = d;
            }
        }
        if (best == null)
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.depot.none"));
        }
        return best;
    }

    private static int depotInfo(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.ACCESS_HUTS);
        final BuildingDepot depot = x == null ? null : target(c, x);
        final DepotModule m = depot == null ? null : depot.depotModule();
        if (m == null)
        {
            return 0;
        }
        final String district = DistrictService.districtOf(x.data(), depot.getID());
        final boolean active = depot.getBuildingLevel() >= 1 && DepotService.isActive(x.colony(), x.data(), depot);
        c.getSource().sendSuccess(() -> Component.translatable(active ? "colonyfreight.depot.status.active" : "colonyfreight.depot.status.idle",
            district == null ? Component.translatable("colonyfreight.depot.no_district") : Component.literal(district)), false);
        c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.depot.settings",
            Component.translatable(m.auto() ? "colonyfreight.depot.auto.on" : "colonyfreight.depot.auto.off"),
            String.format(java.util.Locale.ROOT, "%.2f", m.leadDays()), m.excluded().size()), false);
        final List<DepotModule.Line> lines = m.lines();
        if (lines.isEmpty())
        {
            c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.depot.empty"), false);
        }
        for (final DepotModule.Line l : lines)
        {
            c.getSource().sendSuccess(() -> Component.empty().append(FreightText.depotMain(l)).append(" - ").append(FreightText.depotDetail(l)), false);
        }
        return 1;
    }

    private static String heldItem(final CommandContext<CommandSourceStack> c, final ServerPlayer player)
    {
        final ItemStack held = player.getMainHandItem();
        if (held.isEmpty())
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.depot.hold_item"));
            return null;
        }
        return StockService.itemId(held);
    }

    private static int depotStock(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.MANAGE_HUTS);
        final BuildingDepot depot = x == null ? null : target(c, x);
        final DepotModule m = depot == null ? null : depot.depotModule();
        final String item = m == null ? null : heldItem(c, x.player());
        if (item == null)
        {
            return 0;
        }
        final int min = IntegerArgumentType.getInteger(c, "min");
        final int max = IntegerArgumentType.getInteger(c, "max");
        if (max < min)
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.depot.bad_range"));
            return 0;
        }
        m.setRule(item, min, max);
        c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.depot.stocked", FreightText.itemName(item), min, max), true);
        return 1;
    }

    private static int depotHeld(final CommandContext<CommandSourceStack> c, final boolean include) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.MANAGE_HUTS);
        final BuildingDepot depot = x == null ? null : target(c, x);
        final DepotModule m = depot == null ? null : depot.depotModule();
        final String item = m == null ? null : heldItem(c, x.player());
        if (item == null)
        {
            return 0;
        }
        if (include)
        {
            m.include(item);
        }
        else
        {
            m.exclude(item);
        }
        c.getSource().sendSuccess(() -> Component.translatable(include ? "colonyfreight.command.depot.included" : "colonyfreight.command.depot.excluded",
            FreightText.itemName(item)), true);
        return 1;
    }

    private static int depotAuto(final CommandContext<CommandSourceStack> c, final boolean on) throws CommandSyntaxException
    {
        final Ctx x = ctx(c, Action.MANAGE_HUTS);
        final BuildingDepot depot = x == null ? null : target(c, x);
        final DepotModule m = depot == null ? null : depot.depotModule();
        if (m == null)
        {
            return 0;
        }
        m.setAuto(on);
        c.getSource().sendSuccess(() -> Component.translatable(on ? "colonyfreight.depot.auto.on" : "colonyfreight.depot.auto.off"), true);
        return 1;
    }
}
