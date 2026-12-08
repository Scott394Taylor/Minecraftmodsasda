package com.aexm.colonynations.command;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.OutpostService;
import com.aexm.colonynations.core.OutpostWalls;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.outpost.OutpostRecord;
import com.aexm.colonynations.outpost.Outposts;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.data.WallStyleDef;
import com.aexm.colonynations.outpost.wall.WallBuild;
import com.aexm.colonynations.outpost.wall.WallPlan;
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
 * Phase 2a adds {@code wall <id> [replan]}; Phase 2b adds the wall's level, defense rating and next level's cost to it.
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
            .then(Commands.literal("wall").then(Commands.argument("id", StringArgumentType.word()).executes(ctx -> wall(ctx, false))
                .then(Commands.literal("replan").executes(ctx -> wall(ctx, true)))
                .then(Commands.literal("raise").executes(OutpostCommands::wallRaise))
                .then(Commands.literal("repair").executes(OutpostCommands::wallRepair))))
            .then(Commands.literal("sites").then(Commands.argument("faction", StringArgumentType.word()).executes(ctx -> sites(ctx, false))
                .then(Commands.literal("found").executes(ctx -> sites(ctx, true)))))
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
        if (r.supplyDays >= 0)
        {
            say(ctx, "colonynations.command.outpost.supply", r2(r.supplyDays), r2(r.morale), r2(r.readiness),
                r.cutOff ? Component.translatable("colonynations.outpost.supply.state_cut", r.cutOffDays)
                    : Component.translatable("colonynations.outpost.supply.state_connected", s.connectivity < 0 ? "-" : r2(s.connectivity)));
        }
        return 1;
    }

    /** Phase 2a (design 7.1 to 7.4): an outpost's wall plan, or a request for a new one. */
    private static int wall(final CommandContext<CommandSourceStack> ctx, final boolean replan)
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
        if (replan)
        {
            if (!OutpostWalls.request(svc, id))
            {
                ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.wall.built", s.name));
                return 0;
            }
            say(ctx, "colonynations.command.outpost.wall.queued", s.name);
            return 1;
        }
        final WallPlan p = r.wall;
        if (p == null)
        {
            say(ctx, OutpostWalls.busy(id) ? "colonynations.command.outpost.wall.planning" : "colonynations.command.outpost.wall.none", s.name);
            return 0;
        }
        say(ctx, "colonynations.command.outpost.wall.plan", s.name, p.status + (p.reason == null ? "" : " (" + p.reason + ")"),
            Component.translatable(p.real ? "colonynations.command.outpost.wall.real" : "colonynations.command.outpost.wall.estimate"), p.day,
            p.loop.size(), p.pieces(), OutpostWalls.summary(p), r2(p.cost), p.changes);
        final StringBuilder gates = new StringBuilder();
        for (final int g : p.gates)
        {
            final WallPlan.Cell c = p.loop.get(g);
            gates.append(gates.length() == 0 ? "" : "; ").append(p.blockX(c) + p.cell / 2).append(' ').append(c.h).append(' ')
                .append(p.blockZ(c) + p.cell / 2).append(' ').append(FACING[c.facing]);
        }
        say(ctx, "colonynations.command.outpost.wall.gates", gates.toString(), p.gateTarget == null ? "-" : p.gateTarget, p.towers.size(),
            (p.maxX - p.minX + 1) * p.cell, (p.maxZ - p.minZ + 1) * p.cell);
        // Phase 2b (design 7.7, 7.8): level, rating (guards of a simulated outpost from part 2; a real one's counted at dawn, part 3), the
        // level being raised to, and the next level's cost (Rule 9)
        final Nation owner = svc.state().nation(s.nation);
        final WallStyleDef style = com.aexm.colonynations.outpost.WallDay.style(svc.content(), owner, r);
        final OutpostRulesDef rules = svc.content().outpostRules();
        final int level = WallBuild.level(p);
        final int guards = com.aexm.colonynations.outpost.WallDay.guards(s, r);
        final double readiness = r.readiness < 0 ? 1 : r.readiness;
        say(ctx, "colonynations.command.outpost.wall.level", s.name, Component.translatable(levelKey(style, level)), style == null ? "-" : style.id,
            r2(WallBuild.rating(rules, level, WallBuild.towersBuilt(p), guards, s.morale, readiness,
                svc.content().outpostForm(owner == null ? null : owner.government).bonus.garrison)), WallBuild.towersBuilt(p), p.towers.size(), guards);
        if (r.wallDamaged >= 0 || !com.aexm.colonynations.outpost.wall.WallPlace.toPlace(p).isEmpty())
        {
            say(ctx, "colonynations.command.outpost.wall.damaged", Math.max(0, r.wallDamaged), com.aexm.colonynations.outpost.wall.WallPlace.toPlace(p).size());
        }
        if (r.wallTarget > level)
        {
            say(ctx, "colonynations.command.outpost.wall.raising", Component.translatable(levelKey(style, r.wallTarget)),
                r.wallTarget >= WallBuild.MAX_LEVEL ? WallBuild.towersBuilt(p) : WallBuild.builtAt(p, r.wallTarget),
                r.wallTarget >= WallBuild.MAX_LEVEL ? p.towers.size() : p.pieces());
            return 1;
        }
        if (!p.ok() || level >= WallBuild.MAX_LEVEL)
        {
            return 1;
        }
        final WallBuild.Cost c = WallBuild.cost(p, level + 1, rules, style, guards, s.morale, readiness);
        final StringBuilder materials = new StringBuilder();
        c.materials.forEach((k, v) -> materials.append(materials.length() == 0 ? "" : ", ").append(r2(v)).append(' ').append(k));
        say(ctx, "colonynations.command.outpost.wall.next", Component.translatable(levelKey(style, level + 1)), r2(c.fee),
            materials.length() == 0 ? "-" : materials.toString(), c.pieces, level + 1 >= WallBuild.MAX_LEVEL ? p.towers.size() : p.pieces(),
            c.days, r2(c.ratingAfter));
        return 1;
    }

    /**
     * Phase 2b part 3b: {@code outpost wall <id> raise} starts the next level without a fee or rank (a player's outpost: its
     * builder gets the orders; an AI one: the simulation builds it at {@code wallPiecesPerDay} from its own stocks).
     */
    private static int wallRaise(final CommandContext<CommandSourceStack> ctx)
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
        final com.aexm.colonynations.outpost.WallRaise.Verdict v = com.aexm.colonynations.outpost.WallRaise.adminCheck(r);
        if (v != com.aexm.colonynations.outpost.WallRaise.Verdict.OK)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.wall.refused", s.name,
                Component.translatable("colonynations.gov.outposts.wall." + v.id(), "-", "-")));
            return 0;
        }
        final int level = com.aexm.colonynations.outpost.WallRaise.raise(r);
        svc.markDirty();
        say(ctx, "colonynations.command.outpost.wall.raised", s.name,
            Component.translatable(levelKey(com.aexm.colonynations.outpost.WallDay.style(svc.content(), svc.state().nation(s.nation), r), level)));
        return 1;
    }

    /** Phase 2b part 3b (design 7.9): {@code outpost wall <id> repair} checks the wall now and puts back every damaged piece. */
    private static int wallRepair(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = service(ctx);
        if (svc == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "id");
        final Settlement s = svc.state().settlement(id);
        if (!Outposts.isOutpost(s))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.not", id));
            return 0;
        }
        if (!com.aexm.colonynations.core.OutpostWallWorks.requestCheck(svc, id, Integer.MAX_VALUE))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.wall.check_refused", s.name));
            return 0;
        }
        say(ctx, "colonynations.command.outpost.wall.check_started", s.name);
        return 1;
    }

    private static String levelKey(final WallStyleDef style, final int level)
    {
        return WallStyleDef.levelKey(style, level);
    }

    private static final String[] FACING = {"north", "east", "south", "west"};

    /**
     * Phase 4 (design 11): {@code sites <faction> [found]} runs the AI site search for one faction now, without the day's
     * roll, and lists its best five sites with the four terms; {@code found} also founds the best one that passes 3.1.
     */
    private static int sites(final CommandContext<CommandSourceStack> ctx, final boolean act)
    {
        final NationsService svc = service(ctx);
        final Nation n = svc == null ? null : faction(ctx, svc);
        if (n == null)
        {
            return 0;
        }
        final com.aexm.colonynations.core.OutpostSites.Report r = com.aexm.colonynations.core.OutpostSites.searchNow(svc, n.id, act);
        if (r == null)
        {
            final com.aexm.colonynations.core.OutpostSites.Report why = com.aexm.colonynations.core.OutpostSites.last(n.id);
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.sites.none", n.name,
                Component.translatable("colonynations.command.outpost.sites.why." + (why == null ? "unknown" : why.outcome()))));
            return 0;
        }
        say(ctx, "colonynations.command.outpost.sites.head", n.name, r.points(), r.scored(), String.format(Locale.ROOT, "%.2f", r.nanos() / 1e6));
        for (final com.aexm.colonynations.outpost.SiteSearch.Candidate c : r.best())
        {
            say(ctx, "colonynations.command.outpost.sites.row", c.chunkX(), c.chunkZ(), r2(c.result().score()), r2(c.terms().r()),
                c.terms().resource() == null ? "-" : c.terms().resource(), r2(c.terms().l()), r2(c.terms().b()), r2(c.terms().d()), c.result().purpose());
        }
        if (act)
        {
            final Settlement s = r.founded() == null ? null : svc.state().settlement(r.founded());
            if (s != null)
            {
                say(ctx, "colonynations.command.outpost.sites.founded", s.name, s.id);
            }
            else
            {
                ctx.getSource().sendFailure(Component.translatable("colonynations.command.outpost.sites.not_founded",
                    Component.translatable("colonynations.command.outpost.sites.why." + r.outcome().replaceFirst("^refused_.*", "refused"))));
            }
        }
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
