package com.aexm.colonynations.command;

import com.aexm.colonynations.api.INationsApi;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.CitizenTradeService;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.economy.EconomyQueries;
import com.aexm.colonynations.economy.EconomyRecord;
import com.aexm.colonynations.economy.treasury.Account;
import com.aexm.colonynations.economy.treasury.Category;
import com.aexm.colonynations.economy.treasury.MoneyEntry;
import com.aexm.colonynations.economy.treasury.MoneyLedger;
import com.aexm.colonynations.nation.Nation;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * {@code /colonynations economy ...} (Emerald Economy, spec 06, Phase 1a; admin, docs/economy/design.md section 16): a
 * faction's treasury, the money supply and its conservation check, the transfer log, and admin give/take (logged as
 * {@code admin}).
 */
public final class EconomyCommands
{
    private EconomyCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("economy").requires(s -> s.hasPermission(2))
            .then(Commands.literal("treasury").then(Commands.argument("faction", StringArgumentType.word()).executes(EconomyCommands::treasury)))
            .then(Commands.literal("supply").executes(EconomyCommands::supply))
            .then(Commands.literal("citizens").executes(EconomyCommands::citizens))
            .then(Commands.literal("log").executes(c -> log(c, 10))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, 200)).executes(c -> log(c, IntegerArgumentType.getInteger(c, "count")))))
            .then(Commands.literal("give").then(Commands.argument("faction", StringArgumentType.word())
                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01, 1_000_000)).executes(c -> move(c, true)))))
            .then(Commands.literal("take").then(Commands.argument("faction", StringArgumentType.word())
                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01, 1_000_000)).executes(c -> move(c, false)))));
    }

    private static NationsService service(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.economy.off"));
            return null;
        }
        return NationsService.of(ctx.getSource().getServer());
    }

    private static void say(final CommandContext<CommandSourceStack> ctx, final String key, final Object... args)
    {
        final Object[] text = new Object[args.length];
        for (int i = 0; i < args.length; i++)
        {
            text[i] = args[i] instanceof Component ? args[i] : String.valueOf(args[i]);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(key, text), false);
    }

    private static String r2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static Object map(final Map<String, Double> m)
    {
        if (m.isEmpty())
        {
            return Component.translatable("colonynations.command.economy.none");
        }
        final StringJoiner j = new StringJoiner(", ");
        m.forEach((k, v) -> j.add(k + " " + r2(v)));
        return j.toString();
    }

    private static Nation faction(final CommandContext<CommandSourceStack> ctx, final NationsService svc)
    {
        final String id = StringArgumentType.getString(ctx, "faction");
        final Nation n = svc.state().nation(id);
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.unknown", id));
        }
        return n;
    }

    private static int treasury(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : faction(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final INationsApi.TreasuryInfo t = EconomyQueries.treasury(svc.state(), n, svc.state().day);
        say(ctx, "colonynations.command.economy.treasury", n.name, t.day(), r2(t.funds()), r2(t.treasury()), r2(t.purse()), r2(t.arrears()),
            Component.translatable(t.bankrupt() ? "colonynations.command.economy.yes" : "colonynations.command.economy.no"), r2(t.incomePerDay()));
        say(ctx, "colonynations.command.economy.in", t.days(), map(t.income()));
        say(ctx, "colonynations.command.economy.out", t.days(), map(t.expense()));
        return 1;
    }

    /** Citizen trade (Phase 3b): citizens with a purse, batches run and their measured cost (design 18.3). */
    private static int citizens(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final long[] c = CitizenTradeService.cost();
        say(ctx, "colonynations.command.economy.citizens", MoneyLedger.record(svc.state()).citizens.size(),
            c[0], c[1], c[2], c[3]);
        return 1;
    }

    private static int supply(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final INationsApi.MoneySupplyInfo m = EconomyQueries.moneySupply(svc.state(), svc.state().day);
        say(ctx, "colonynations.command.economy.supply", m.day(), r2(m.total()), r2(m.baseline()), r2(m.created()), r2(m.destroyed()),
            r2(m.pending()), r2(m.drift()));
        say(ctx, "colonynations.command.economy.by", map(m.createdBy()), map(m.destroyedBy()));
        return 1;
    }

    private static int log(final CommandContext<CommandSourceStack> ctx, final int count)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final EconomyRecord rec = MoneyLedger.record(svc.state());
        final List<MoneyEntry> log = rec.log;
        final int from = Math.max(0, log.size() - count);
        say(ctx, "colonynations.command.economy.log", log.size() - from, log.size());
        for (final MoneyEntry e : log.subList(from, log.size()))
        {
            say(ctx, "colonynations.command.economy.row", e.day, r2(e.amount), e.from, e.to, e.category, e.note == null ? "" : e.note);
        }
        return 1;
    }

    private static int move(final CommandContext<CommandSourceStack> ctx, final boolean give)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : faction(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final double amount = DoubleArgumentType.getDouble(ctx, "amount");
        final long day = svc.state().day;
        final MoneyLedger.Result r = give
            ? MoneyLedger.credit(svc.state(), Account.faction(n.id), amount, Category.ADMIN, day, "command")
            : MoneyLedger.debit(svc.state(), Account.faction(n.id), amount, Category.ADMIN, day, "command");
        if (r == MoneyLedger.Result.OK)
        {
            svc.markDirty();
        }
        say(ctx, give ? "colonynations.command.economy.given" : "colonynations.command.economy.taken", r2(amount), n.name, r.name());
        return r == MoneyLedger.Result.OK ? 1 : 0;
    }
}
