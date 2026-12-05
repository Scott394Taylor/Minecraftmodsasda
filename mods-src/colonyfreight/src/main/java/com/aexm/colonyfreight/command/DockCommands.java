package com.aexm.colonyfreight.command;

import com.aexm.colonyfreight.building.BuildingFreightDock;
import com.aexm.colonyfreight.building.DockModule;
import com.aexm.colonyfreight.core.DockService;
import com.aexm.colonyfreight.core.FreightText;
import com.aexm.colonyfreight.core.StockService;
import com.aexm.colonyfreight.integration.Companions;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.Action;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Phase 5 commands (docs/04): {@code /colonyfreight dock info} lists the colony's Freight Docks with staged freight,
 * put-away state and recent arrivals; {@code /colonyfreight dock receive} hands the stack in your main hand to the
 * Docks as inbound freight (source "player"), the same path a caravan uses, so the put-away can be tried without a
 * caravan mod.
 */
final class DockCommands
{
    private static final int MAX_LINES = 6;

    private DockCommands()
    {
    }

    static void attach(final LiteralArgumentBuilder<CommandSourceStack> root)
    {
        final var dock = Commands.literal("dock");
        dock.then(Commands.literal("info").executes(DockCommands::info));
        dock.then(Commands.literal("receive").executes(DockCommands::receive));
        root.then(dock);
    }

    private static int info(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final ServerPlayer player = c.getSource().getPlayerOrException();
        final IColony colony = FreightCommands.colonyHere(c, player, Action.ACCESS_HUTS);
        if (colony == null)
        {
            return 0;
        }
        final List<BuildingFreightDock> docks = DockService.docks(colony);
        if (docks.isEmpty())
        {
            c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.dock.none"), false);
            return 0;
        }
        for (final BuildingFreightDock d : docks)
        {
            final DockModule m = d.dockModule();
            if (m == null)
            {
                continue;
            }
            m.update(colony);
            c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.dock.line", d.getID().toShortString(), d.getBuildingLevel(),
                m.usedSlots(), m.slots(), m.stagedItems(),
                Component.translatable(m.pickupOpen() ? "colonyfreight.dock.put_away.open" : "colonyfreight.dock.put_away.none")), false);
            int shown = 0;
            for (final DockModule.Staged s : m.staged())
            {
                if (shown++ >= MAX_LINES)
                {
                    break;
                }
                c.getSource().sendSuccess(() -> Component.literal("  ").append(FreightText.itemName(s.item())).append(": " + s.qty()), false);
            }
            final long now = colony.getWorld().getGameTime();
            for (final DockModule.Arrival a : m.arrivals())
            {
                c.getSource().sendSuccess(() -> Component.translatable(a.left() > 0 ? "colonyfreight.command.dock.arrival_left" : "colonyfreight.command.dock.arrival",
                    FreightText.seconds(now - a.tick()), a.items(), a.source(), a.left()), false);
            }
        }
        c.getSource().sendSuccess(() -> Component.translatable("colonyfreight.command.dock.links", Companions.summary()), false);
        return docks.size();
    }

    private static int receive(final CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        final ServerPlayer player = c.getSource().getPlayerOrException();
        final IColony colony = FreightCommands.colonyHere(c, player, Action.MANAGE_HUTS);
        if (colony == null)
        {
            return 0;
        }
        final ItemStack held = player.getMainHandItem();
        if (held.isEmpty())
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.depot.hold_item"));
            return 0;
        }
        if (!DockService.hasDock(colony))
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.dock.none"));
            return 0;
        }
        final int before = held.getCount();
        final String itemId = StockService.itemId(held);
        final List<ItemStack> left = DockService.receive(colony, List.of(held.copy()), "player");
        int notTaken = 0;
        for (final ItemStack s : left)
        {
            notTaken += s.getCount();
        }
        final int taken = before - notTaken;
        if (taken <= 0)
        {
            c.getSource().sendFailure(Component.translatable("colonyfreight.command.dock.full"));
            return 0;
        }
        held.shrink(taken);
        final int left2 = notTaken;
        c.getSource().sendSuccess(() -> Component.translatable(left2 > 0 ? "colonyfreight.command.dock.received_left" : "colonyfreight.command.dock.received",
            taken, FreightText.itemName(itemId), left2), true);
        return taken;
    }
}
