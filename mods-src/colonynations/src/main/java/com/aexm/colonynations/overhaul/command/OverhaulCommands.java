package com.aexm.colonynations.overhaul.command;

import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulPerf;
import com.aexm.colonynations.overhaul.config.OverhaulConfig;
import com.aexm.colonynations.overhaul.region.CellResult;
import com.aexm.colonynations.overhaul.region.ProvinceRecord;
import com.aexm.colonynations.overhaul.region.RegionRecord;
import com.aexm.colonynations.overhaul.region.RegionRules;
import com.aexm.colonynations.overhaul.region.RegionStore;
import com.aexm.colonynations.overhaul.server.RegionService;
import com.aexm.colonynations.overhaul.server.RegionWorker;
import com.aexm.colonynations.settlement.Settlement;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Locale;

/**
 * {@code /colonynations overhaul ...} (spec 10; docs/overhaul/design.md section 14.5), op level 2. Phase 1:
 * {@code region [x z]} (the region and province at the caller's position or at block x z, queuing its cell when it is
 * not generated yet) and {@code perf} (cells, regions and provinces per dimension, the region thread's time and the
 * per-unit counters of design 13.3). Registered under the existing root by its own listener (Brigadier merges the
 * {@code colonynations} literal), so the shared command class is not edited.
 */
public final class OverhaulCommands
{
    private OverhaulCommands()
    {
    }

    public static void register(final RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("colonynations").then(Commands.literal("overhaul").requires(s -> s.hasPermission(2))
            .then(Commands.literal("region").executes(c -> region(c, false))
                .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                    .executes(c -> region(c, true)))))
            .then(Commands.literal("perf").executes(OverhaulCommands::perf))));
    }

    private static void say(final CommandContext<CommandSourceStack> ctx, final String key, final Object... args)
    {
        ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.command.overhaul." + key, args), false);
    }

    private static String n2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static String n3(final double v)
    {
        return String.format(Locale.ROOT, "%.3f", v);
    }

    private static int region(final CommandContext<CommandSourceStack> ctx, final boolean at)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerLevel level = ctx.getSource().getLevel();
        final RegionStore store = svc == null ? null : RegionService.storeFor(level);
        if (store == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.off"));
            return 0;
        }
        final int x = at ? IntegerArgumentType.getInteger(ctx, "x") : (int) Math.floor(ctx.getSource().getPosition().x);
        final int z = at ? IntegerArgumentType.getInteger(ctx, "z") : (int) Math.floor(ctx.getSource().getPosition().z);
        final int chunkX = x >> 4;
        final int chunkZ = z >> 4;
        if (!store.generated(chunkX, chunkZ))
        {
            final int cx = store.cellOf(chunkX);
            final int cz = store.cellOf(chunkZ);
            RegionService.request(level, cx, cz);
            say(ctx, "not_generated", cx, cz);
            return 0;
        }
        final RegionRecord r = store.regionAt(chunkX, chunkZ);
        if (r == null)
        {
            say(ctx, "no_region");
            return 1;
        }
        final ProvinceRecord p = store.province(r.province);
        say(ctx, "region", r.name, r.id, p == null ? "?" : p.name, r.province == null ? "?" : r.province,
            r.island ? Component.translatable("colonynations.command.overhaul.region_island") : "");
        say(ctx, "region_site", r.siteX, r.siteZ, (r.siteX << 4) + 8, (r.siteZ << 4) + 8, n3(r.suit), r.climate == null ? "?" : r.climate);
        if (r.settlement != null)
        {
            final Settlement s = svc.state().settlement(r.settlement);
            final Nation n = s == null || s.nation == null ? null : svc.state().nation(s.nation);
            say(ctx, "region_owner", n == null ? "-" : n.name, s == null ? r.settlement : s.name);
        }
        else
        {
            say(ctx, "region_neutral");
        }
        final Object[] res = new Object[CellResult.RESOURCES.length + 1];
        res[0] = r.parcels;
        for (int i = 0; i < CellResult.RESOURCES.length; i++)
        {
            res[i + 1] = n2(r.resource(i));
        }
        say(ctx, "region_resources", res);
        if (p != null)
        {
            final RegionRecord cap = store.region(p.capital);
            final String owner = RegionService.provinceOwner(store, p);
            final Nation n = owner == null ? null : svc.state().nation(owner);
            say(ctx, "province", p.regions.size(), cap == null ? "?" : cap.name,
                n != null ? n.name : Component.translatable("colonynations.command.overhaul.province_none"));
        }
        // Where the asking player (or their faction) may found (design 1.6, D-V17): the same check the Town Hall guard uses.
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (player != null)
        {
            final Nation f = Factions.factionOf(svc.state(), player.getUUID().toString());
            final RegionRules.Verdict v = RegionRules.check(store, svc.state(), f == null ? null : f.id, level.dimension().location().toString(),
                chunkX, chunkZ, null);
            say(ctx, v.allowed() ? "found_ok" : "found_no", f == null ? player.getName().getString() : f.name,
                Component.translatable("colonynations.overhaul.found.reason." + v.reason().name().toLowerCase(Locale.ROOT),
                    v.holder() == null ? "" : v.holder().name));
        }
        return 1;
    }

    private static int perf(final CommandContext<CommandSourceStack> ctx)
    {
        if (!OverhaulConfig.regions())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.off"));
            return 0;
        }
        for (final String dim : RegionService.dimensions())
        {
            final RegionStore s = RegionService.store(dim);
            if (s != null)
            {
                say(ctx, "perf_head", dim, s.cellCount(), s.regions().size(), s.provinces().size(), RegionService.pending(dim));
            }
        }
        final RegionWorker w = RegionService.regionWorker();
        if (w != null)
        {
            say(ctx, "perf_worker", w.cells(), n2(w.nanos() / 1e9), w.samples(), n3(w.samples() == 0 ? 0 : w.sampleNanos() / 1e6 / w.samples()),
                w.errors(), w.broken() ? Component.translatable("colonynations.command.overhaul.perf_broken") : "");
        }
        final long[] sync = RegionService.sync().stats();
        if (sync[2] > 0)
        {
            say(ctx, "perf_sync", sync[1], n2(sync[0] / 1024.0), sync[2]);
        }
        final OverhaulPerf perf = RegionService.perf();
        if (perf.ticks() == 0)
        {
            say(ctx, "perf_none");
            return 1;
        }
        say(ctx, "perf_tick", perf.ticks(), n3(perf.worstTickNanos() / 1e6), n3(perf.tickNanos() / 1e6 / perf.ticks()));
        for (final OverhaulPerf.Unit u : perf.units())
        {
            say(ctx, "perf_unit", u.id(), u.count(), n3(u.totalNanos() / 1e6), n3(u.worstNanos() / 1e6));
        }
        return 1;
    }
}
