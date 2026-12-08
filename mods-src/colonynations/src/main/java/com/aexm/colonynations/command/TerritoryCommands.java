package com.aexm.colonynations.command;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.TerritoryService;
import com.aexm.colonynations.data.ExpansionDriveDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.territory.Influence;
import com.aexm.colonynations.territory.TerritoryEngine;
import com.aexm.colonynations.territory.TerritoryInputs;
import com.aexm.colonynations.territory.TerritoryMap;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;

import java.util.Locale;

/**
 * {@code /colonynations territory ...} (Factions module 03 Phase 1, admin): who holds the chunk you stand in and why,
 * statistics, one faction's territory, and a full recompute (spec 03: "full recompute only on admin command").
 */
public final class TerritoryCommands
{
    private TerritoryCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("territory").requires(s -> s.hasPermission(2)).executes(TerritoryCommands::here)
            .then(Commands.literal("here").executes(TerritoryCommands::here))
            .then(Commands.literal("stats").executes(TerritoryCommands::stats))
            .then(Commands.literal("recompute").executes(TerritoryCommands::recompute))
            .then(Commands.literal("now").executes(TerritoryCommands::now))
            .then(Commands.literal("faction").then(Commands.argument("faction", StringArgumentType.word()).executes(TerritoryCommands::faction)))
            .then(Commands.literal("adjacency").then(Commands.argument("faction", StringArgumentType.word()).executes(TerritoryCommands::adjacency)));
    }

    private static TerritoryService.Dim dim(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get() || !NationsConfig.territory())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.territory.off"));
            return null;
        }
        final String id = ctx.getSource().getLevel().dimension().location().toString();
        final TerritoryService.Dim d = NationsService.of(ctx.getSource().getServer()).territory().dim(id);
        if (d == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.territory.unknown", id));
        }
        return d;
    }

    private static String r2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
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

    private static Component name(final NationsService svc, final String faction)
    {
        final Nation n = faction == null ? null : svc.state().nation(faction);
        return Component.literal(n == null ? String.valueOf(faction) : n.name);
    }

    private static int here(final CommandContext<CommandSourceStack> ctx)
    {
        final TerritoryService.Dim d = dim(ctx);
        if (d == null)
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final ChunkPos pos = new ChunkPos(net.minecraft.core.BlockPos.containing(ctx.getSource().getPosition()));
        final TerritoryEngine e = d.engine;
        final TerritoryMap m = e.map;
        final String owner = m.ownerAt(pos.x, pos.z);
        final Component held = owner == null ? Component.translatable("colonynations.command.territory.unheld")
            : Component.translatable("colonynations.command.territory.held", name(svc, owner), r2(m.topInfluence(pos.x, pos.z)));
        say(ctx, "colonynations.command.territory.here", pos.x, pos.z, held);
        final String runner = m.runnerUpAt(pos.x, pos.z);
        if (runner != null)
        {
            say(ctx, "colonynations.command.territory.runner", name(svc, runner), r2(m.secondInfluence(pos.x, pos.z)),
                m.contested(pos.x, pos.z) ? Component.translatable("colonynations.command.territory.contested") : Component.literal(""));
        }
        if (m.pendingCount(pos.x, pos.z) > 0)
        {
            say(ctx, "colonynations.command.territory.pending", name(svc, m.pendingAt(pos.x, pos.z)), m.pendingCount(pos.x, pos.z),
                e.params().hysteresisEvaluations());
        }
        final int rule = e.terrain.rule(pos.x, pos.z);
        if (rule < 0)
        {
            say(ctx, "colonynations.command.territory.unsampled");
        }
        else
        {
            say(ctx, "colonynations.command.territory.terrain", Component.translatable("colonynations.terrain." + e.rules().rule(rule).id),
                r2(e.cost(pos.x, pos.z, owner)), r2(e.terrain.slope(pos.x, pos.z)),
                Component.translatable(e.terrain.real(pos.x, pos.z) ? "colonynations.command.territory.real" : "colonynations.command.territory.estimated"));
        }
        if (e.claims.get(pos.x, pos.z) != 0)
        {
            say(ctx, "colonynations.command.territory.claim", e.claims.get(pos.x, pos.z));
        }
        return 1;
    }

    private static int stats(final CommandContext<CommandSourceStack> ctx)
    {
        final TerritoryService.Dim d = dim(ctx);
        if (d == null)
        {
            return 0;
        }
        final TerritoryEngine e = d.engine;
        int held = 0;
        int factions = 0;
        for (final int c : e.map.counts())
        {
            held += c;
            if (c > 0) factions++;
        }
        say(ctx, "colonynations.command.territory.stats", d.id, factions, held, e.map.contestedCount(), e.terrain.sampledCount(),
            e.terrain.realCount(), e.queued(), r2(e.workNanos() / 1e6), r2(e.sampleNanos() / 1e6), e.sampledTotal(), e.evaluations());
        final com.aexm.colonynations.core.TerrainWorker w = NationsService.of(ctx.getSource().getServer()).territory().terrainWorker();
        if (w == null || w.broken())
        {
            say(ctx, "colonynations.command.territory.thread_off");
        }
        else
        {
            say(ctx, "colonynations.command.territory.thread", w.count(), r2(w.count() == 0 ? 0 : w.nanos() / 1e6 / w.count()),
                e.deferredCount(), e.deferredTotal(), e.waits(), w.errors());
        }
        return 1;
    }

    private static int faction(final CommandContext<CommandSourceStack> ctx)
    {
        final TerritoryService.Dim d = dim(ctx);
        if (d == null)
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String id = StringArgumentType.getString(ctx, "faction");
        final Nation n = svc.state().nation(id);
        final Influence.FactionInput in = d.engine.input(id);
        if (n == null || in == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.territory.unknown", id));
            return 0;
        }
        final ExpansionDriveDef drive = TerritoryInputs.drive(svc.content(), n);
        say(ctx, "colonynations.command.territory.faction", Component.literal(n.name), d.engine.map.chunksOf(id).size(), in.sources.size(),
            r2(in.strongest()), r2(in.lambda), in.naval, Component.translatable("colonynations.expansion." + drive.tier),
            r2(TerritoryInputs.driveModifier(svc.content(), n, NationsConfig.driveParams())),
            r2(com.aexm.colonynations.nation.Founding.foundingReach(svc.content(), n, NationsConfig.foundingSettings())));
        return 1;
    }

    /** Phase 4 (design.md section 10): every neighbour of a faction with the pair's adjacency and proximity. */
    private static int adjacency(final CommandContext<CommandSourceStack> ctx)
    {
        if (dim(ctx) == null)
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String id = StringArgumentType.getString(ctx, "faction");
        if (svc.state().nation(id) == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.territory.unknown", id));
            return 0;
        }
        final java.util.Map<String, com.aexm.colonynations.core.TerritoryAdjacency.View> all = svc.territory().adjacency().neighbours(id);
        if (all.isEmpty())
        {
            say(ctx, "colonynations.command.territory.no_neighbours", name(svc, id));
            return 1;
        }
        for (final java.util.Map.Entry<String, com.aexm.colonynations.core.TerritoryAdjacency.View> e : all.entrySet())
        {
            final com.aexm.colonynations.core.TerritoryAdjacency.View v = e.getValue();
            final double dist = v.capitalDistance();
            say(ctx, "colonynations.command.territory.neighbour", name(svc, e.getKey()), v.counts().border(), v.counts().aContested(),
                v.counts().bContested(), Double.isInfinite(dist) ? "-" : r2(dist), r2(v.crossingsPerDay()), r2(v.proximity()),
                r2(com.aexm.colonynations.territory.BorderDay.current(svc.state().relation(id, e.getKey()))));
            if (v.counts().emerald() > 0)
            {
                // Emerald Economy 4b part 4 (economy design 20.14): the emerald share of this border and the pressure it gives
                say(ctx, "colonynations.command.economy.emerald_border", v.counts().emerald(), 2 * v.counts().border(),
                    r2(com.aexm.colonynations.territory.BorderEffects.emeraldShare(v.counts())),
                    r2(com.aexm.colonynations.territory.BorderEffects.pressure(NationsConfig.adjacencyParams(), v.counts())));
            }
        }
        final long[] st = svc.territory().adjacency().stats();
        say(ctx, "colonynations.command.territory.adjacency_stats", st[0], st[1], st[2] / 1000);
        return 1;
    }

    private static int recompute(final CommandContext<CommandSourceStack> ctx)
    {
        final TerritoryService.Dim d = dim(ctx);
        if (d == null)
        {
            return 0;
        }
        NationsService.of(ctx.getSource().getServer()).territory().recompute(d.id);
        say(ctx, "colonynations.command.territory.recompute", d.id);
        return 1;
    }

    private static int now(final CommandContext<CommandSourceStack> ctx)
    {
        final TerritoryService.Dim d = dim(ctx);
        if (d == null)
        {
            return 0;
        }
        NationsService.of(ctx.getSource().getServer()).territory().runNow(d.id, 2000);
        return stats(ctx);
    }
}
