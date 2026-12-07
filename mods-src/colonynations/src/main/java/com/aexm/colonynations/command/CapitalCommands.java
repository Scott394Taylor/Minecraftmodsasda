package com.aexm.colonynations.command;

import com.aexm.colonynations.capital.CapitalHuts;
import com.aexm.colonynations.capital.CapitalRecord;
import com.aexm.colonynations.capital.Capitals;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.CapitalHutKeeper;
import com.aexm.colonynations.core.CapitalService;
import com.aexm.colonynations.core.DiplomacyService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.settlement.Settlement;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code /colonynations capital ...} (Capitals, spec 08, Phase 1; docs/capitals/design.md 10.4): {@code info <faction>} and
 * {@code set <faction> <settlement>} for admins (permission 2); {@code select <settlement>} and {@code confirm} for a player
 * faction's Sovereign while the selection window is open (design 3.2).
 */
public final class CapitalCommands
{
    private CapitalCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("capital")
            .then(Commands.literal("info").requires(s -> s.hasPermission(2))
                .then(Commands.argument("faction", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                    NationsService.current().map(x -> List.copyOf(x.state().nations.keySet())).orElse(List.of()), b)).executes(CapitalCommands::info)))
            .then(Commands.literal("set").requires(s -> s.hasPermission(2))
                .then(Commands.argument("faction", StringArgumentType.word())
                    .then(Commands.argument("settlement", StringArgumentType.word()).executes(CapitalCommands::set))))
            .then(Commands.literal("select").requires(CommandSourceStack::isPlayer)
                .then(Commands.argument("settlement", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(own(c.getSource()), b))
                    .executes(CapitalCommands::select)))
            .then(Commands.literal("confirm").requires(CommandSourceStack::isPlayer).executes(CapitalCommands::confirm))
            .then(Commands.literal("show").requires(CommandSourceStack::isPlayer).executes(c -> show(c, null))
                .then(Commands.argument("faction", StringArgumentType.word()).executes(c -> show(c, StringArgumentType.getString(c, "faction")))))
            // Phase 4 (design 10.4): paste one generated capital hut blueprint for review (op 2).
            .then(Commands.literal("preview").requires(s -> s.hasPermission(2))
                .then(Commands.argument("hut", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(CapitalHuts.HUTS, b))
                    .then(Commands.argument("form", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                            CapitalHuts.FORMS.getOrDefault(StringArgumentType.getString(c, "hut"), List.of()), b))
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, CapitalHuts.MAX_LEVEL))
                            .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> preview(c, "medievaloak"))
                                .then(Commands.argument("theme", StringArgumentType.word())
                                    .suggests((c, b) -> SharedSuggestionProvider.suggest(CapitalHuts.PACKS.keySet(), b))
                                    .executes(c -> preview(c, StringArgumentType.getString(c, "theme")))))))));
    }

    /** {@code preview <hut> <form> <level> <pos> [theme]}: the blueprint of that hut, form and level from the theme's pack. */
    private static int preview(final CommandContext<CommandSourceStack> ctx, final String theme) throws CommandSyntaxException
    {
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String hut = StringArgumentType.getString(ctx, "hut");
        final String form = StringArgumentType.getString(ctx, "form");
        final int level = IntegerArgumentType.getInteger(ctx, "level");
        final BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        final String pack = CapitalHuts.PACKS.get(theme);
        if (!CapitalHuts.HUTS.contains(hut) || pack == null || !CapitalHuts.FORMS.get(hut).contains(form))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.preview_unknown", hut, form, theme,
                String.join(", ", CapitalHuts.HUTS), String.join(", ", CapitalHuts.PACKS.keySet())));
            return 0;
        }
        if (!CapitalHutKeeper.preview(ctx.getSource(), ctx.getSource().getLevel(), pos, pack, CapitalHuts.path(hut, form, level), svc.ticks()))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.preview_busy"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.preview_loading", CapitalHuts.path(hut, form, level), pack), false);
        return 1;
    }

    private static NationsService service(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get() || !Capitals.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.off"));
            return null;
        }
        return NationsService.of(ctx.getSource().getServer());
    }

    /** Ids of the calling player's own settlements in their faction (suggestions for {@code select}). */
    private static List<String> own(final CommandSourceStack src)
    {
        final List<String> out = new ArrayList<>();
        final ServerPlayer p = src.getPlayer();
        NationsService.current().ifPresent(svc -> {
            if (p == null)
            {
                return;
            }
            final String uuid = p.getStringUUID();
            final Nation n = Factions.factionOf(svc.state(), uuid);
            if (n == null)
            {
                return;
            }
            for (final Settlement s : Factions.holdings(svc.state(), n))
            {
                if (uuid.equals(s.ownerUuid))
                {
                    out.add(s.id);
                }
            }
        });
        return out;
    }

    private static int info(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "faction");
        final Nation n = svc.state().nation(id);
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
            return 0;
        }
        final Settlement cap = svc.state().settlement(n.capital);
        if (cap == null)
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.none", DiplomacyService.name(n)), false);
            return 1;
        }
        final CapitalRecord r = Capitals.ensure(svc.state(), n, svc.state().day);
        final long day = svc.state().day;
        final Component selection = r.open()
            ? Component.translatable("colonynations.capital.selection.open", String.valueOf(r.changesLeft),
                String.valueOf(Math.max(0, r.selectionOpenedDay + Capitals.settings.selectionDays() - day)))
            : Component.translatable("colonynations.capital.selection.confirmed");
        final Component band = Component.translatable("colonynations.capital.band." + Capitals.band(svc.content(), n));
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.info", DiplomacyService.name(n), cap.name, cap.id,
            String.valueOf(r.designatedDay), selection, band), false);
        final Settlement next = CapitalService.nextInLine(svc, n);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.next",
            next == null ? Component.translatable("colonynations.command.capital.nobody") : Component.literal(next.name + " (" + next.id + ")")), false);
        for (final CapitalRecord.Entry e : r.history)
        {
            final Settlement s = svc.state().settlement(e.settlement);
            final Nation by = e.by == null || e.by.isEmpty() ? null : svc.state().nation(e.by);
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.history", String.valueOf(e.day),
                s == null ? e.settlement : s.name, Component.translatable("colonynations.capital.cause." + e.cause),
                by == null ? Component.empty() : Component.translatable("colonynations.command.capital.by", DiplomacyService.name(by))), false);
        }
        return 1;
    }

    private static int set(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String faction = StringArgumentType.getString(ctx, "faction");
        final String settlement = StringArgumentType.getString(ctx, "settlement");
        final Nation n = svc.state().nation(faction);
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", faction));
            return 0;
        }
        if (!CapitalService.set(svc, faction, settlement))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.capital.set_failed", settlement, DiplomacyService.name(n)));
            return 0;
        }
        final Settlement s = svc.state().settlement(settlement);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.capital.set", s.name, DiplomacyService.name(n)), true);
        return 1;
    }

    private static int select(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer p = ctx.getSource().getPlayer();
        if (svc == null || p == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "settlement");
        final Capitals.Select r = CapitalService.select(svc, p.getStringUUID(), id);
        if (r != Capitals.Select.OK)
        {
            ctx.getSource().sendFailure(Component.translatable(r.key()));
            return 0;
        }
        final Nation n = Factions.factionOf(svc.state(), p.getStringUUID());
        final Settlement s = svc.state().settlement(id);
        ctx.getSource().sendSuccess(() -> Component.translatable(r.key(), s.name, DiplomacyService.name(n)), false);
        return 1;
    }

    private static int confirm(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer p = ctx.getSource().getPlayer();
        if (svc == null || p == null)
        {
            return 0;
        }
        final Capitals.Select r = CapitalService.confirm(svc, p.getStringUUID());
        if (r != Capitals.Select.OK)
        {
            ctx.getSource().sendFailure(Component.translatable(r.key()));
            return 0;
        }
        final Nation n = Factions.factionOf(svc.state(), p.getStringUUID());
        final Settlement s = svc.state().settlement(n.capital);
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.capital.select.confirmed", s == null ? n.capital : s.name,
            DiplomacyService.name(n)), false);
        return 1;
    }

    /** Design 9.4: opens the Faction panel on a faction's settlements (own faction by default); run by the news line. */
    private static int show(final CommandContext<CommandSourceStack> ctx, final String factionId)
    {
        final NationsService svc = service(ctx);
        final ServerPlayer p = ctx.getSource().getPlayer();
        if (svc == null || p == null)
        {
            return 0;
        }
        final Nation n = factionId == null ? Factions.factionOf(svc.state(), p.getStringUUID()) : svc.state().nation(factionId);
        if (!CapitalService.show(svc, p, n))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.capital.show.none"));
            return 0;
        }
        return 1;
    }
}
