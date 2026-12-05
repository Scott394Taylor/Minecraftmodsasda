package com.aexm.colonyrelations.command;

import com.aexm.colonyrelations.api.IRelationship;
import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.Reason;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.aexm.colonyrelations.core.MineColoniesHooks;
import com.aexm.colonyrelations.core.RelationsService;
import com.aexm.colonyrelations.core.SocialScheduler;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;
import java.util.Locale;

/**
 * {@code /colonyrelations}, for the colony the player stands in:
 * <ul>
 *     <li>{@code inspect <citizenId>}: traits, your record with them, and their circle (ACCESS_HUTS).</li>
 *     <li>{@code set <citizenId> <stat> <value>}: test helper, op level 2; sets the citizen's view of you. Romance still
 *     goes through RomanceGate.</li>
 *     <li>{@code debug events on|off}: log every MineColonies event (Phase 0 hook check), op level 2.</li>
 *     <li>{@code debug perf}: average scheduler cost per tick.</li>
 * </ul>
 */
public final class RelationsCommands
{
    private RelationsCommands()
    {
    }

    public static void register(final RegisterCommandsEvent event)
    {
        final var root = Commands.literal("colonyrelations");
        root.then(Commands.literal("inspect").then(Commands.argument("citizen", IntegerArgumentType.integer(1))
            .executes(RelationsCommands::inspect)));
        root.then(Commands.literal("set").requires(s -> s.hasPermission(2))
            .then(Commands.argument("citizen", IntegerArgumentType.integer(1))
                .then(Commands.argument("stat", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Stat.values()).map(Stat::id), b))
                    .then(Commands.argument("value", FloatArgumentType.floatArg(-100, 100)).executes(RelationsCommands::set)))));
        root.then(Commands.literal("debug").requires(s -> s.hasPermission(2))
            .then(Commands.literal("events")
                .then(Commands.literal("on").executes(c -> events(c, true)))
                .then(Commands.literal("off").executes(c -> events(c, false))))
            .then(Commands.literal("perf").executes(RelationsCommands::perf)));
        event.getDispatcher().register(root);
    }

    private static int inspect(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        final ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(IntegerArgumentType.getInteger(ctx, "citizen"));
        if (citizen == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_citizen"));
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final PartyRef c = PartyRef.citizen(colony.getID(), citizen.getId());
        final StringBuilder traits = new StringBuilder();
        for (final Trait t : svc.traits(citizen.getId()))
        {
            traits.append(t.id()).append(' ');
        }
        ctx.getSource().sendSuccess(() -> Component.literal(citizen.getName() + " (#" + citizen.getId() + ", child=" + citizen.isChild()
            + ") traits: " + traits.toString().trim()), false);
        ctx.getSource().sendSuccess(() -> Component.literal("  → you: " + line(svc.get(c, PartyRef.player(player.getUUID())))), false);
        for (final IRelationship r : svc.recordsOf(c))
        {
            if (r.to().isCitizen())
            {
                final ICitizenData other = svc.citizen(r.to().citizenId());
                final String name = other == null ? "#" + r.to().citizenId() : other.getName();
                ctx.getSource().sendSuccess(() -> Component.literal("  → " + name + ": " + line(r)), false);
            }
        }
        return 1;
    }

    private static String line(final IRelationship r)
    {
        final StringBuilder sb = new StringBuilder(r.tier().id());
        if (r.state() != null && r.state().romantic())
        {
            sb.append('/').append(r.state().id());
        }
        for (final Stat s : Stat.values())
        {
            final float v = r.get(s);
            if (v != 0f)
            {
                sb.append(' ').append(s.id()).append('=').append(String.format(Locale.ROOT, "%.1f", v));
            }
        }
        return sb.toString();
    }

    private static int set(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException
    {
        final ServerPlayer player = ctx.getSource().getPlayerOrException();
        final IColony colony = colonyHere(ctx, player);
        final ICitizenData citizen = colony == null ? null : colony.getCitizenManager().getCivilian(IntegerArgumentType.getInteger(ctx, "citizen"));
        final Stat stat = Stat.byId(StringArgumentType.getString(ctx, "stat"));
        if (citizen == null || stat == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_citizen"));
            return 0;
        }
        final RelationsService svc = RelationsService.of(colony);
        final PartyRef c = PartyRef.citizen(colony.getID(), citizen.getId());
        final PartyRef p = PartyRef.player(player.getUUID());
        final float target = stat.clamp(FloatArgumentType.getFloat(ctx, "value"));
        // Applied as a raw difference through modify(), so listeners and RomanceGate still run (diminishing returns
        // make the result approximate; repeat the command to converge).
        final float current = svc.get(c, p).get(stat);
        final float applied = svc.modify(c, p, stat, target - current, Reason.of("colonyrelations:command"));
        ctx.getSource().sendSuccess(() -> Component.literal(citizen.getName() + " " + stat.id() + ": " + String.format(Locale.ROOT, "%.1f → %.1f", current, current + applied)), true);
        return 1;
    }

    private static int events(final CommandContext<CommandSourceStack> ctx, final boolean on)
    {
        MineColoniesHooks.setLogging(on);
        ctx.getSource().sendSuccess(() -> Component.literal("Colony event logging " + (on ? "on" : "off") + " ("
            + MineColoniesHooks.subscribedCount() + " MineColonies event types subscribed). See logs/latest.log, prefix [colonyrelations/events]."), true);
        return 1;
    }

    private static int perf(final CommandContext<CommandSourceStack> ctx)
    {
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Social scheduler: %.4f ms per tick on average (target < 0.5).",
            SocialScheduler.averageMsPerTick())), false);
        return 1;
    }

    private static IColony colonyHere(final CommandContext<CommandSourceStack> ctx, final ServerPlayer player)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        if (colony == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_colony"));
            return null;
        }
        if (!colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            ctx.getSource().sendFailure(Component.translatable("colonyrelations.command.no_permission"));
            return null;
        }
        return colony;
    }
}
