package com.aexm.colonyminds.command;

import com.aexm.colonyminds.autonomy.ApprovalService;
import com.aexm.colonyminds.autonomy.AutonomyLevel;
import com.aexm.colonyminds.core.ColonyMindsState;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.data.ColonySettings;
import com.aexm.colonyminds.data.PendingRequest;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Locale;

/**
 * {@code /colonyminds} commands, for the colony the player is standing in. Every command checks MineColonies'
 * own permissions (MANAGE_HUTS to change anything, ACCESS_HUTS to look), so they work for non-op players too.
 * <ul>
 *     <li>{@code /colonyminds autonomy advisory|request|autonomous}: per-colony autonomy level (docs B4).</li>
 *     <li>{@code /colonyminds requests}: list pending citizen requests.</li>
 *     <li>{@code /colonyminds approve <id>} / {@code deny <id>}.</li>
 * </ul>
 */
public final class ColonyMindsCommands
{
    private ColonyMindsCommands()
    {
    }

    public static void register(final RegisterCommandsEvent event)
    {
        final var root = Commands.literal("colonyminds");
        final var autonomy = Commands.literal("autonomy");
        for (final AutonomyLevel level : AutonomyLevel.values())
        {
            autonomy.then(Commands.literal(level.name().toLowerCase(Locale.ROOT)).executes(ctx -> setAutonomy(ctx, level)));
        }
        root.then(autonomy);
        root.then(Commands.literal("requests").executes(ColonyMindsCommands::listRequests));
        root.then(Commands.literal("approve").then(Commands.argument("id", IntegerArgumentType.integer(1))
            .executes(ctx -> decide(ctx, true))));
        root.then(Commands.literal("deny").then(Commands.argument("id", IntegerArgumentType.integer(1))
            .executes(ctx -> decide(ctx, false))));
        event.getDispatcher().register(root);
    }

    private static int setAutonomy(final CommandContext<CommandSourceStack> ctx, final AutonomyLevel level) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
        final ColonyData data = colony == null ? null : ColonyMindsState.colonyData(colony);
        if (data == null)
        {
            return 0;
        }
        final ColonySettings s = data.settings;
        data.settings = new ColonySettings(level, s.autoBuildingTypes(), s.maxAutoLevel(), s.maxAutoUpgradesPer7Days(), s.textDisplay());
        ColonyMindsState.markDirty();
        ctx.getSource().sendSuccess(() -> Component.translatable("colonyminds.command.autonomy_set", colony.getName(),
            Component.translatable("colonyminds.autonomy." + level.name().toLowerCase(Locale.ROOT))), false);
        return 1;
    }

    private static int listRequests(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.ACCESS_HUTS);
        final ColonyData data = colony == null ? null : ColonyMindsState.colonyData(colony);
        if (data == null)
        {
            return 0;
        }
        if (data.pending.isEmpty())
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyminds.command.no_requests"), false);
            return 1;
        }
        for (final PendingRequest p : data.pending)
        {
            final ICitizenData citizen = colony.getCitizenManager().getCivilian(p.citizenId());
            final String name = citizen == null ? "?" : citizen.getName();
            ctx.getSource().sendSuccess(() -> Component.translatable("colonyminds.command.request_line", p.id(), name,
                Component.translatable("colonyminds.request." + p.kind(), Component.translatable(p.reasonKey(), p.reasonArgs().toArray()))), false);
        }
        return data.pending.size();
    }

    private static int decide(final CommandContext<CommandSourceStack> ctx, final boolean approve) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player, Action.MANAGE_HUTS);
        if (colony == null)
        {
            return 0;
        }
        final int id = IntegerArgumentType.getInteger(ctx, "id");
        if (ApprovalService.decide(player, colony, id, approve))
        {
            ctx.getSource().sendSuccess(() -> Component.translatable(approve ? "colonyminds.gui.request.approved" : "colonyminds.gui.request.denied"), false);
            return 1;
        }
        ctx.getSource().sendFailure(Component.translatable("colonyminds.gui.request.failed"));
        return 0;
    }

    private static IColony colonyHere(final CommandContext<CommandSourceStack> ctx, final ServerPlayer player, final Action needed)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        if (colony == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyminds.command.no_colony"));
            return null;
        }
        if (!colony.getPermissions().hasPermission(player, needed))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyminds.command.no_permission"));
            return null;
        }
        return colony;
    }
}
