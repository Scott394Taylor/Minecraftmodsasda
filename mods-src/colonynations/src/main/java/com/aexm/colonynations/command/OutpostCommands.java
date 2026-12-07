package com.aexm.colonynations.command;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostService;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.settlement.Settlement;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * {@code /colonynations outpost ...} (Outposts, spec 05, Phase 1a; admin, docs/outposts/design.md section 17): a faction's
 * outposts and their limit, one outpost's state, and founding a simulated outpost for an AI faction at a position (every
 * requirement of design 3.1 is checked and each failed one is named). Later phases add wall, supply, capture, abandon,
 * charter and sites.
 */
public final class OutpostCommands
{
    private OutpostCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("outpost").requires(s -> s.hasPermission(2))
            .then(Commands.literal("list").then(Commands.argument("faction", StringArgumentType.word()).executes(OutpostCommands::list)))
            .then(Commands.literal("info").then(Commands.argument("id", StringArgumentType.word()).executes(OutpostCommands::info)))
            .then(Commands.literal("found").then(Commands.argument("faction", StringArgumentType.word())
                .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                    .executes(OutpostCommands::found)))));
    }

    private static NationsService service(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.off"));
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

    private static int list(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : faction(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        Outposts.settings = NationsConfig.outpostSettings();
        final List<Settlement> outposts = Outposts.outposts(svc.state(), n);
        say(ctx, "colonynations.command.outpost.list", n.name, outposts.size(), Outposts.maxOutposts(Outposts.settings, Outposts.full(svc.state(), n).size()));
        for (final Settlement s : outposts)
        {
            final OutpostRecord r = Outposts.record(svc.state(), s);
            final Settlement parent = r == null ? null : svc.state().settlement(r.parent);
            say(ctx, "colonynations.command.outpost.row", s.id, s.name, s.x, s.z, parent == null ? "-" : parent.name,
                Outposts.huts(svc.state(), s), Outposts.settings.buildingCap(), s.population);
        }
        return outposts.size();
    }

    private static int info(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "id");
        final Settlement s = svc.state().settlement(id);
        final OutpostRecord r = Outposts.record(svc.state(), s);
        if (!Outposts.isOutpost(s) || r == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.not", id));
            return 0;
        }
        Outposts.settings = NationsConfig.outpostSettings();
        final Nation n = svc.state().nation(s.nation);
        final Settlement parent = svc.state().settlement(r.parent);
        say(ctx, "colonynations.command.outpost.info", s.name, n == null ? "-" : n.name, parent == null ? "-" : parent.name, r.foundedDay,
            Component.translatable("colonynations.outpost.purpose." + r.purpose), r2(r.distance), r2(r.paid));
        final StringBuilder huts = new StringBuilder();
        s.buildings.forEach(b -> huts.append(huts.length() == 0 ? "" : ", ").append(b.type).append(' ').append(b.level));
        say(ctx, "colonynations.command.outpost.huts", Outposts.huts(svc.state(), s), Outposts.settings.buildingCap(), huts.toString(), s.population,
            Outposts.populationCap(s), s.state.name().toLowerCase(Locale.ROOT));
        return 1;
    }

    private static int found(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : faction(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final int x = IntegerArgumentType.getInteger(ctx, "x");
        final int z = IntegerArgumentType.getInteger(ctx, "z");
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final int y = com.aexm.colonynations.worldgen.TerrainProbe.baseHeight(ctx.getSource().getLevel(), x, z); // no chunk is loaded
        final OutpostService.Founded f = OutpostService.found(svc, n, new Outposts.Site(dim, x, y, z), null);
        final Outposts.Check c = f.check();
        if (f.outpost() == null)
        {
            for (final Outposts.Failure fail : c.failures())
            {
                ctx.getSource().sendFailure(Component.translatable(fail.key(), r2(c.distance()), r2(c.cost()), c.held(), c.max()));
            }
            return 0;
        }
        say(ctx, "colonynations.command.outpost.founded", f.outpost().name, f.outpost().id, n.name, c.parent().name, r2(c.distance()),
            Component.translatable(c.straight() ? "colonynations.command.outpost.straight" : "colonynations.command.outpost.path"), r2(c.cost()),
            c.held() + 1, c.max());
        return 1;
    }
}
