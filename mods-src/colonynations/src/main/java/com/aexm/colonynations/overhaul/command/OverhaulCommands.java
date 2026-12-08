package com.aexm.colonynations.overhaul.command;

import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.overhaul.server.TierCapService;
import com.aexm.colonynations.overhaul.server.OrderService;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.overhaul.tier.SiteTiers;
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
import com.aexm.colonynations.overhaul.border.BorderMap;
import com.aexm.colonynations.overhaul.border.BorderRecord;
import com.aexm.colonynations.overhaul.border.Culture;
import com.aexm.colonynations.overhaul.border.MigrationRecord;
import com.aexm.colonynations.overhaul.server.BorderService;
import com.aexm.colonynations.overhaul.server.RegionService;
import com.aexm.colonynations.overhaul.server.RegionWorker;
import com.aexm.colonynations.settlement.Settlement;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.aexm.colonynations.overhaul.order.GovernorRecord;
import com.aexm.colonynations.overhaul.decree.Decrees;
import com.aexm.colonynations.overhaul.order.Governors;
import net.minecraft.commands.SharedSuggestionProvider;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * {@code /colonynations overhaul ...} (spec 10; docs/overhaul/design.md section 14.5), op level 2. Phase 1:
 * {@code region [x z]} (the region and province at the caller's position or at block x z, queuing its cell when it is
 * not generated yet) and {@code perf} (cells, regions and provinces per dimension, the region thread's time and the
 * per-unit counters of design 13.3). Phase 2 part 2: {@code border} (who holds the caller's chunk under culture borders and
 * that settlement's border, design 2) and {@code migrate [retry]} (the dimension's move from 03, design 15). Phase 2 part 3:
 * {@code buy} (the caller buys the chunk they stand in for their faction, design 2.3; {@code border} quotes its price).
 * Phase 3 part 1: {@code tier} (the site tier, counted huts and hut cap of each settlement in the caller's region, design 3.3).
 * Phase 3 part 4: {@code governor} (the caller's faction's governors), {@code governor appoint <seat> province|settlement
 * <specialisation>} and {@code governor dismiss province|settlement} for the caller's faction's settlement nearest them or
 * its province (design 6.2; its Sovereign or a Lord).
 * Phase 5 part 1: {@code diplomacy ...} (Reliability, grievances, friendships and denouncements; {@link DiplomacyCommands}).
 * Phase 4: {@code decree} (the decrees in force in the province of the caller's faction's settlement nearest them, its slots,
 * and what it may issue), {@code decree issue <id>} and {@code decree revoke <id>} there (design 7.1; its Sovereign or a Lord).
 * Registered under the existing root by its own listener (Brigadier merges the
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
            .then(Commands.literal("perf").executes(OverhaulCommands::perf))
            .then(Commands.literal("border").executes(OverhaulCommands::border))
            .then(Commands.literal("buy").executes(OverhaulCommands::buy))
            .then(Commands.literal("tier").executes(OverhaulCommands::tier))
            .then(Commands.literal("allegiance").executes(OverhaulCommands::allegiance))
            .then(Commands.literal("minors").executes(OverhaulCommands::minors)
                .then(Commands.literal("envoy")
                    .then(Commands.argument("faction", StringArgumentType.word())
                        .then(Commands.argument("minor", StringArgumentType.word())
                            .executes(c -> envoy(c, false)))))
                .then(Commands.literal("levy")
                    .then(Commands.argument("faction", StringArgumentType.word())
                        .then(Commands.argument("minor", StringArgumentType.word())
                            .executes(c -> envoy(c, true))))))
            .then(Commands.literal("crises").executes(OverhaulCommands::crises)
                .then(Commands.literal("start")
                    .then(Commands.argument("trigger", StringArgumentType.word())
                        .then(Commands.argument("target", StringArgumentType.word()).executes(c -> startCrisis(c, false))
                            .then(Commands.argument("victim", StringArgumentType.word()).executes(c -> startCrisis(c, true)))))))
            .then(Commands.literal("sieges").executes(OverhaulCommands::sieges))
            .then(Commands.literal("capture")
                .then(Commands.argument("captor", StringArgumentType.word())
                    .then(Commands.argument("settlement", StringArgumentType.word()).executes(OverhaulCommands::capture))))
            .then(Commands.literal("governor").executes(OverhaulCommands::governors)
                .then(Commands.literal("appoint")
                    .then(Commands.argument("seat", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(com.aexm.colonynations.government.Council.MINISTRIES, b))
                        .then(Commands.argument("target", StringArgumentType.word())
                            .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("province", "settlement"), b))
                            .then(Commands.argument("spec", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                    java.util.Arrays.stream(Governors.Spec.values()).map(Governors.Spec::id).toList(), b))
                                .executes(OverhaulCommands::appoint)))))
                .then(Commands.literal("dismiss")
                    .then(Commands.argument("target", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("province", "settlement"), b))
                        .executes(OverhaulCommands::dismiss))))
            .then(Commands.literal("decree").executes(OverhaulCommands::decrees)
                .then(Commands.literal("issue")
                    .then(Commands.argument("decree", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(NationsService.current()
                            .map(svc -> List.copyOf(svc.content().decrees.keySet())).orElse(List.of()), b))
                        .executes(c -> decree(c, true))))
                .then(Commands.literal("revoke")
                    .then(Commands.argument("decree", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(NationsService.current()
                            .map(svc -> List.copyOf(svc.content().decrees.keySet())).orElse(List.of()), b))
                        .executes(c -> decree(c, false)))))
            .then(DiplomacyCommands.node())
            .then(Commands.literal("migrate").executes(c -> migrate(c, false))
                .then(Commands.literal("retry").executes(c -> migrate(c, true))))));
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
        for (final String dim : BorderService.dimensions())
        {
            final int[] b = BorderService.counts(dim);
            say(ctx, "perf_border", dim, b[0], b[1], b[2], b[3]);
        }
        say(ctx, "perf_tick", perf.ticks(), n3(perf.worstTickNanos() / 1e6), n3(perf.tickNanos() / 1e6 / perf.ticks()));
        for (final OverhaulPerf.Unit u : perf.units())
        {
            say(ctx, "perf_unit", u.id(), u.count(), n3(u.totalNanos() / 1e6), n3(u.worstNanos() / 1e6));
        }
        return 1;
    }

    /** Who holds the caller's chunk under culture borders, and that settlement's border (design 2). */
    private static int border(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final BorderMap map = svc == null ? null : BorderService.map(dim);
        if (map == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.border_off"));
            return 0;
        }
        final int cx = (int) Math.floor(ctx.getSource().getPosition().x) >> 4;
        final int cz = (int) Math.floor(ctx.getSource().getPosition().z) >> 4;
        final String id = map.settlementAt(cx, cz);
        if (id == null)
        {
            say(ctx, "border_none", cx, cz);
            final ServerPlayer player = ctx.getSource().getPlayer();
            final Nation self = player == null ? null : factionOf(svc.state(), player.getStringUUID());
            final String buyer = BorderService.buyerFor(svc.state(), self, dim, cx, cz);
            if (buyer != null)
            {
                final BorderService.Quote q = BorderService.quote(svc, self, buyer, dim, cx, cz);
                final Settlement b = svc.state().settlement(buyer);
                if (q.ok())
                {
                    say(ctx, "border_price", b == null ? buyer : b.name, q.price());
                }
                else
                {
                    ctx.getSource().sendSuccess(() -> Component.literal("  ").append(BorderService.refusal(q, cx, cz)), false);
                }
            }
            return 1;
        }
        final BorderRecord r = map.record(id);
        final Settlement s = svc.state().settlement(id);
        final Nation n = r == null || r.faction == null ? null : svc.state().nation(r.faction);
        final boolean overflow = r != null && r.outside().contains(com.aexm.colonynations.territory.Grid.key(cx, cz));
        say(ctx, "border_chunk", cx, cz, s == null ? id : s.name, n == null ? "?" : n.name,
            overflow ? Component.translatable("colonynations.command.overhaul.border_overflow") : "");
        if (r != null)
        {
            final Culture.Params p = com.aexm.colonynations.data.RegionGenDef.culture(svc.content().regionGen.values());
            say(ctx, "border_settlement", r.inside().size(), r.outside().size(), n2(r.lastCulture), n2(r.points), n2(Culture.threshold(p, r.acquired)),
                r.acquired, n2(r.surplus), r.bought);
        }
        return 1;
    }

    /** Site tiers (design 3.3): each standing settlement in the caller's region, its tier, counted huts and cap. */
    private static int tier(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerLevel level = ctx.getSource().getLevel();
        final RegionStore store = svc == null ? null : RegionService.storeFor(level);
        if (store == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.off"));
            return 0;
        }
        final int chunkX = (int) Math.floor(ctx.getSource().getPosition().x) >> 4;
        final int chunkZ = (int) Math.floor(ctx.getSource().getPosition().z) >> 4;
        final RegionRecord r = store.regionAt(chunkX, chunkZ);
        if (r == null)
        {
            say(ctx, store.generated(chunkX, chunkZ) ? "no_region" : "tier_not_generated");
            return 0;
        }
        final String dim = level.dimension().location().toString();
        final SiteTiers.Settings set = SiteTiers.settings;
        say(ctx, set.enabled() ? "tier_head" : "tier_off", r.name);
        int shown = 0;
        for (final Settlement s : svc.state().settlements.values())
        {
            if (!dim.equals(s.dimension) || s.state == SettlementState.RUIN || store.regionAt(s.x >> 4, s.z >> 4) != r)
            {
                continue;
            }
            final SiteTiers.Tier t = SiteTiers.of(svc.state(), s, store);
            final int cap = SiteTiers.cap(svc.content(), svc.state(), s, t, set);
            final Nation n = s.nation == null ? null : svc.state().nation(s.nation);
            final Component tier = t == null ? Component.translatable("colonynations.overhaul.tier.none")
                : Component.translatable("colonynations.overhaul.tier." + t.id());
            final int huts = TierCapService.huts(s);
            if (cap >= 0)
            {
                say(ctx, "tier_row", s.name, n == null ? "-" : n.name, tier, huts, cap);
            }
            else
            {
                say(ctx, "tier_row_open", s.name, n == null ? "-" : n.name, tier, huts);
            }
            // Phase 3 part 5 (design 3.4): an AI capital's wall.
            final Component wall = com.aexm.colonynations.overhaul.ledger.SettlementPage.wallLine(svc.content(), svc.state(), s);
            if (wall != null)
            {
                say(ctx, "tier_wall", wall);
            }
            shown++;
        }
        if (shown == 0)
        {
            say(ctx, "tier_empty");
        }
        return 1;
    }

    /**
     * Allegiance of the standing faction settlements within 64 chunks of the caller (design 4.3), nearest first: value,
     * target, the last day's terms, and a Free City's join progress or a rebellion.
     */
    private static int allegiance(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || !com.aexm.colonynations.overhaul.order.Allegiance.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.allegiance_off"));
            return 0;
        }
        final WorldState state = svc.state();
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final double px = ctx.getSource().getPosition().x;
        final double pz = ctx.getSource().getPosition().z;
        final long day = com.aexm.colonynations.overhaul.OverhaulClock.day();
        say(ctx, "allegiance_head", day);
        final List<Settlement> near = new ArrayList<>();
        for (final Settlement s : state.settlements.values())
        {
            if (dim.equals(s.dimension) && com.aexm.colonynations.overhaul.order.OrderDay.counts(state, s)
                && Math.hypot(s.x - px, s.z - pz) / 16.0 <= com.aexm.colonynations.overhaul.order.Allegiance.RADIUS)
            {
                near.add(s);
            }
        }
        near.sort(Comparator.comparingDouble(s -> Math.hypot(s.x - px, s.z - pz)));
        for (final Settlement s : near)
        {
            final Nation n = state.nation(s.nation);
            final com.aexm.colonynations.overhaul.order.OrderRecord rec = state.overhaul.orders.get(s.id);
            if (rec == null || rec.target < 0)
            {
                say(ctx, "allegiance_row_new", s.name, n.name, n2(rec == null ? com.aexm.colonynations.overhaul.order.Allegiance.START : rec.allegiance));
            }
            else
            {
                say(ctx, "allegiance_row", s.name, n.name, n2(rec.allegiance), n2(rec.target));
            }
            final com.aexm.colonynations.overhaul.order.Allegiance.Terms t = OrderService.terms(s.id);
            if (t != null)
            {
                say(ctx, "allegiance_terms", n2(t.same()), n2(t.cap()), n2(t.gov()), n2(t.hap()), n2(t.gar()), n2(t.rel()), n2(t.conn()),
                    n2(t.foreign()), n2(t.conq()));
            }
            // Phase 3 part 3 (design 5.3): Public Order of the settlement and of its province.
            if (rec != null && rec.target >= 0 && com.aexm.colonynations.overhaul.order.PublicOrder.settings.enabled())
            {
                say(ctx, "order_row", n2(rec.order), n2(rec.orderTarget), n2(rec.po),
                    n2(com.aexm.colonynations.overhaul.order.PublicOrder.outputFactor(state, s)));
                final com.aexm.colonynations.overhaul.order.PublicOrder.Terms o = OrderService.orderTerms(s.id);
                if (o != null)
                {
                    say(ctx, "order_terms", n2(o.hap()), n2(o.food()), n2(o.tax()), n2(o.gar()), n2(o.dec()), n2(o.conq()), n2(o.capt()),
                        n2(o.rel()));
                }
            }
            final com.aexm.colonynations.overhaul.order.MinorRecord m = state.overhaul.minors.get(n.id);
            if (m != null)
            {
                final Nation c = m.joinCandidate == null ? null : state.nation(m.joinCandidate);
                if (com.aexm.colonynations.overhaul.order.MinorRecord.WORLD.equals(m.origin))
                {
                    say(ctx, "allegiance_world", m.formedDay);
                }
                else if (c != null)
                {
                    say(ctx, "allegiance_free", m.formedDay, c.name, m.joinDays, com.aexm.colonynations.overhaul.order.Allegiance.settings.joinDays());
                }
                else
                {
                    say(ctx, "allegiance_free_open", m.formedDay);
                }
            }
            if (rec != null && rec.rebelUntil > day)
            {
                say(ctx, "allegiance_rebel", rec.rebelUntil);
            }
        }
        if (near.isEmpty())
        {
            say(ctx, "allegiance_empty");
        }
        return 1;
    }

    /**
     * Minor factions (design 9.5): each one's government, origin, town and day formed, then how many of this dimension's
     * generated regions are chosen minor sites and how many of those are settled.
     */
    private static int minors(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        int shown = 0;
        for (final com.aexm.colonynations.overhaul.order.MinorRecord m : state.overhaul.minors.values())
        {
            final Nation n = state.nation(m.nation);
            final Settlement s = state.settlement(m.settlement);
            if (n == null || n.ended() || s == null)
            {
                continue;
            }
            say(ctx, "minor_line", n.name, Component.translatable("colonynations.government." + n.government),
                Component.translatable("colonynations.overhaul.minor.origin." + m.origin), s.name, s.tier.id(), m.formedDay);
            // Phase 6 part 2 (design 9.6): envoys there and the suzerain.
            if (com.aexm.colonynations.overhaul.order.MinorEnvoys.settings.enabled())
            {
                final StringBuilder env = new StringBuilder();
                for (final java.util.Map.Entry<String, Integer> e : m.envoys.entrySet())
                {
                    env.append(env.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
                }
                say(ctx, "minor_envoys", env.length() == 0 ? "-" : env.toString(), m.suzerain == null ? "-" : m.suzerain,
                    m.levyBy == null ? 0 : m.levyGuards);
            }
            shown++;
        }
        if (shown == 0)
        {
            say(ctx, "minor_none");
        }
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final RegionStore store = RegionService.store(dim);
        final com.aexm.colonynations.overhaul.order.MinorFactions.Settings set = com.aexm.colonynations.overhaul.order.MinorFactions.settings;
        if (store != null && set.enabled())
        {
            final long seed = svc.server().overworld().getSeed();
            int chosen = 0;
            int settled = 0;
            for (final RegionRecord r : store.regions())
            {
                final ProvinceRecord p = r.province == null ? null : store.province(r.province);
                if (p == null || r.id.equals(p.genCapital) || !com.aexm.colonynations.overhaul.order.MinorFactions.chosen(seed, r.id, set.perRegions()))
                {
                    continue;
                }
                chosen++;
                if (r.settlement != null)
                {
                    settled++;
                }
            }
            say(ctx, "minor_sites", dim, chosen, store.regions().size(), set.perRegions(), settled);
        }
        return 1;
    }

    /** Coalition Crises (design 10.3): every running and remembered crisis with its sides. */
    private static int crises(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return 0;
        }
        final java.util.List<com.aexm.colonynations.overhaul.diplomacy.Crisis> all = svc.state().overhaul.diplomacy.crises;
        if (all.isEmpty())
        {
            say(ctx, "crises_none");
            return 1;
        }
        for (final com.aexm.colonynations.overhaul.diplomacy.Crisis c : all)
        {
            final Object status = c.running() ? Component.translatable("colonynations.command.overhaul.crisis_running")
                : Component.translatable("colonynations.overhaul.ledger.crises."
                    + (com.aexm.colonynations.overhaul.diplomacy.Crisis.COALITION.equals(c.winner) ? "won_coalition" : "won_target"));
            say(ctx, "crisis_line", c.id, c.type, c.target, c.victim == null ? "-" : c.victim, c.startDay, c.endDay,
                c.coalition.isEmpty() ? "-" : String.join(", ", c.coalition), c.supporters.isEmpty() ? "-" : String.join(", ", c.supporters),
                status);
        }
        return 1;
    }

    /** Siege camps (design 11.3): town, besieger, days of the timer today, works of those needed. */
    private static int sieges(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        if (state.overhaul.sieges.isEmpty())
        {
            say(ctx, com.aexm.colonynations.overhaul.siege.SiegeCamps.settings.enabled() ? "sieges_none" : "sieges_off");
            return 1;
        }
        for (final com.aexm.colonynations.overhaul.siege.SiegeRecord r : state.overhaul.sieges.values())
        {
            final com.aexm.colonynations.settlement.Settlement s = state.settlement(r.settlement);
            final double need = s == null ? 0 : com.aexm.colonynations.overhaul.siege.SiegeCamps.required(
                com.aexm.colonynations.overhaul.siege.SiegeCamps.walled(state, s));
            say(ctx, "siege_line", s == null ? r.settlement : s.name, r.besieger, r.days,
                com.aexm.colonynations.overhaul.siege.SiegeCamps.timerToday(state, svc.content(), r), r.works, need, r.war);
        }
        return 1;
    }

    /** Capture choices (design 12.1): what {@code captor} could do with {@code settlement} were it taken now, and the AI's pick. */
    private static int capture(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation captor = state.nation(StringArgumentType.getString(ctx, "captor"));
        final com.aexm.colonynations.settlement.Settlement s = state.settlement(StringArgumentType.getString(ctx, "settlement"));
        final Nation owner = s == null || s.nation == null ? null : state.nation(s.nation);
        if (captor == null || s == null || owner == null)
        {
            say(ctx, "capture_unknown");
            return 0;
        }
        if (!com.aexm.colonynations.overhaul.capture.Captures.settings.enabled())
        {
            say(ctx, "capture_off");
            return 1;
        }
        final com.aexm.colonynations.data.CaptureOptionDef pick = com.aexm.colonynations.overhaul.capture.Captures.choose(state, svc.content(), captor,
            owner, s);
        say(ctx, "capture_head", captor.name, s.name, owner.name, pick == null ? "-" : Component.translatable(
            "colonynations.overhaul.capture.option." + pick.id));
        for (final com.aexm.colonynations.data.CaptureOptionDef o : com.aexm.colonynations.overhaul.capture.Captures.options(svc.content()))
        {
            final String why = com.aexm.colonynations.overhaul.capture.Captures.refusal(state, svc.content(), captor, owner, s, o);
            final Component name = Component.translatable("colonynations.overhaul.capture.option." + o.id);
            if (why == null)
            {
                say(ctx, "capture_line", name, Component.translatable("colonynations.overhaul.capture.effect." + o.id),
                    com.aexm.colonynations.overhaul.capture.Captures.weight(state, captor, owner, s, o));
            }
            else
            {
                say(ctx, "capture_refused", name, why);
            }
        }
        return 1;
    }

    /**
     * Admin: starts a crisis of trigger capital, raze, holy_city or runaway against a faction; the victim's capital is the
     * settlement a "free" goal is about.
     */
    private static int startCrisis(final CommandContext<CommandSourceStack> ctx, final boolean withVictim)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final String trigger = StringArgumentType.getString(ctx, "trigger");
        final String target = StringArgumentType.getString(ctx, "target");
        final String victim = withVictim ? StringArgumentType.getString(ctx, "victim") : null;
        final Nation v = victim == null ? null : state.nation(victim);
        final com.aexm.colonynations.overhaul.diplomacy.Crisis c = com.aexm.colonynations.overhaul.diplomacy.Crises.start(state, svc.content(),
            trigger, target, victim, v == null ? null : v.capital, state.day);
        if (c == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.crisis_refused"));
            return 0;
        }
        svc.markDirty();
        say(ctx, "crisis_started", c.id);
        return 1;
    }

    /** Admin: one envoy of a faction placed with a minor faction, or the suzerain's levy (design 9.6). */
    private static int envoy(final CommandContext<CommandSourceStack> ctx, final boolean levy)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null)
        {
            return 0;
        }
        final String faction = StringArgumentType.getString(ctx, "faction");
        final String minor = StringArgumentType.getString(ctx, "minor");
        final WorldState state = svc.state();
        final com.aexm.colonynations.overhaul.order.MinorEnvoys.Verdict v = levy
            ? com.aexm.colonynations.overhaul.order.MinorEnvoys.levy(state, faction, minor, state.day)
            : com.aexm.colonynations.overhaul.order.MinorEnvoys.send(state, faction, minor, state.day);
        svc.markDirty();
        if (v != com.aexm.colonynations.overhaul.order.MinorEnvoys.Verdict.OK)
        {
            ctx.getSource().sendFailure(Component.translatable(v.key()));
            return 0;
        }
        final com.aexm.colonynations.overhaul.order.MinorRecord m = state.overhaul.minors.get(minor);
        say(ctx, levy ? "minor_levied" : "minor_envoy_sent", faction, minor, levy ? m.levyGuards : com.aexm.colonynations.overhaul.order.MinorEnvoys.envoys(m, faction),
            m.suzerain == null ? "-" : m.suzerain, com.aexm.colonynations.overhaul.order.MinorEnvoys.tokens(state, faction));
        return 1;
    }

    /** The caller's faction's governors (design 6.2): target, holder, seat, specialisation, since. */
    private static int governors(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || !Governors.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_off"));
            return 0;
        }
        final WorldState state = svc.state();
        final Nation n = player == null ? null : factionOf(state, player.getStringUUID());
        if (n == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_no_town"));
            return 0;
        }
        final java.util.Map<String, GovernorRecord> mine = Governors.of(state, n.id);
        say(ctx, "governor_head", n.name, mine.size());
        for (final GovernorRecord g : mine.values())
        {
            say(ctx, "governor_row", OrderService.targetName(state, g.target), g.name, Component.translatable("colonynations.ministry." + g.seat),
                Component.translatable("colonynations.overhaul.governor.spec." + g.spec), g.since);
        }
        if (mine.isEmpty())
        {
            say(ctx, "governor_empty");
        }
        return 1;
    }

    /** Appoints the holder of a council seat of the caller's faction to its settlement nearest the caller or that one's province. */
    private static int appoint(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null || !Governors.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_off"));
            return 0;
        }
        final WorldState state = svc.state();
        final Nation n = factionOf(state, player.getStringUUID());
        if (!Governors.mayAppoint(n, player.getStringUUID()))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_not_yours"));
            return 0;
        }
        final String seat = StringArgumentType.getString(ctx, "seat");
        final String spec = StringArgumentType.getString(ctx, "spec");
        final String target = governorTarget(ctx, state, n, StringArgumentType.getString(ctx, "target"));
        if (target == null)
        {
            return 0;
        }
        final String holder = com.aexm.colonynations.government.Council.MINISTRIES.contains(seat)
            ? OrderService.seatHolder(state, n, seat, null) : null;
        final Governors.Verdict v = Governors.appoint(state, n, target, seat, holder, spec, Math.max(0, com.aexm.colonynations.overhaul.OverhaulClock.day()));
        if (v != Governors.Verdict.OK)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_no", Component.translatable(v.key())));
            return 0;
        }
        svc.markDirty();
        com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] governors: {} of {} ({} seat) appointed to {} ({}) by {}", holder, n.name, seat,
            OrderService.targetName(state, target).getString(), spec, player.getGameProfile().getName());
        say(ctx, "governor_ok", holder, OrderService.targetName(state, target), OrderService.office(svc.content(), n),
            Component.translatable("colonynations.overhaul.governor.spec." + spec));
        return 1;
    }

    /** Dismisses the caller's faction's governor of its settlement nearest the caller or that one's province. */
    private static int dismiss(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null || !Governors.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_off"));
            return 0;
        }
        final WorldState state = svc.state();
        final Nation n = factionOf(state, player.getStringUUID());
        if (!Governors.mayAppoint(n, player.getStringUUID()))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_not_yours"));
            return 0;
        }
        final String target = governorTarget(ctx, state, n, StringArgumentType.getString(ctx, "target"));
        if (target == null)
        {
            return 0;
        }
        final GovernorRecord g = Governors.dismiss(state, n, target);
        if (g == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_none_here", OrderService.targetName(state, target)));
            return 0;
        }
        svc.markDirty();
        com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] governors: {} of {} dismissed from {} by {}", g.name, n.name,
            OrderService.targetName(state, target).getString(), player.getGameProfile().getName());
        say(ctx, "governor_dismissed", OrderService.targetName(state, target));
        return 1;
    }

    /**
     * {@code settlement:<id>} of the faction's counted settlement nearest the caller within 64 chunks in this dimension, or
     * {@code province:<key>} of its province; null (with a failure said) when there is none.
     */
    private static String governorTarget(final CommandContext<CommandSourceStack> ctx, final WorldState state, final Nation n, final String kind)
    {
        Governors.keys(state, RegionRules.stores);
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final double px = ctx.getSource().getPosition().x;
        final double pz = ctx.getSource().getPosition().z;
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final Settlement s : state.settlements.values())
        {
            final double d = Math.hypot(s.x - px, s.z - pz);
            if (n.id.equals(s.nation) && dim.equals(s.dimension) && com.aexm.colonynations.overhaul.order.OrderDay.counts(state, s)
                && d / 16.0 <= com.aexm.colonynations.overhaul.order.Allegiance.RADIUS && d < bestD)
            {
                best = s;
                bestD = d;
            }
        }
        if (best == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_no_town"));
            return null;
        }
        if (!"province".equals(kind))
        {
            return Governors.SETTLEMENT + best.id;
        }
        final com.aexm.colonynations.overhaul.order.OrderRecord rec = state.overhaul.orders.get(best.id);
        if (rec == null || rec.province == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.governor_no",
                Component.translatable(Governors.Verdict.NO_PROVINCE.key())));
            return null;
        }
        return Governors.PROVINCE + rec.province;
    }

    /** The decrees in force in the province of the caller's faction's settlement nearest them (design 7.1), and what it may issue. */
    private static int decrees(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null || !Decrees.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.decree_off"));
            return 0;
        }
        final WorldState state = svc.state();
        final Nation n = factionOf(state, player.getStringUUID());
        final String province = n == null ? null : provinceHere(ctx, state, n);
        if (province == null)
        {
            return 0;
        }
        final Decrees.Owners owners = OrderService.owners(svc);
        final List<com.aexm.colonynations.overhaul.decree.DecreeRecord> in = Decrees.in(state, province);
        final Component name = OrderService.targetName(state, Governors.PROVINCE + province);
        say(ctx, "decree_head", n.name, name, in.size(), Decrees.slots(n), n2(n.gov == null ? 0 : n.gov.influence));
        if (!Decrees.whole(owners, province, n.id))
        {
            ctx.getSource().sendSuccess(() -> Component.translatable("colonynations.overhaul.ledger.decrees_locked"), false);
        }
        for (final com.aexm.colonynations.overhaul.decree.DecreeRecord d : in)
        {
            final com.aexm.colonynations.data.DecreeDef def = svc.content().decrees.get(d.decree);
            say(ctx, "decree_row", Component.translatable("colonynations.overhaul.decree.name." + d.decree),
                OrderService.decreeTerms(d.terms, def == null ? null : def.target));
        }
        if (in.isEmpty())
        {
            say(ctx, "decree_empty");
        }
        final List<String> can = new java.util.ArrayList<>();
        final long day = Math.max(0, com.aexm.colonynations.overhaul.OverhaulClock.day());
        for (final String id : svc.content().decrees.keySet())
        {
            if (Decrees.check(state, svc.content(), owners, n, province, id, day) == Decrees.Verdict.OK)
            {
                can.add(id);
            }
        }
        if (!can.isEmpty())
        {
            say(ctx, "decree_can", String.join(", ", can));
        }
        return 1;
    }

    /** Issues or revokes a decree in the province of the caller's faction's settlement nearest them (design 7.1). */
    private static int decree(final CommandContext<CommandSourceStack> ctx, final boolean issue)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null || !Decrees.settings.enabled())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.decree_off"));
            return 0;
        }
        final WorldState state = svc.state();
        final Nation n = factionOf(state, player.getStringUUID());
        if (!Governors.mayAppoint(n, player.getStringUUID()))
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.decree_not_yours"));
            return 0;
        }
        final String province = provinceHere(ctx, state, n);
        if (province == null)
        {
            return 0;
        }
        final String id = StringArgumentType.getString(ctx, "decree");
        final long day = Math.max(0, com.aexm.colonynations.overhaul.OverhaulClock.day());
        final Component name = OrderService.targetName(state, Governors.PROVINCE + province);
        final Component decree = Component.translatable("colonynations.overhaul.decree.name." + id);
        if (issue)
        {
            final Decrees.Issued is = Decrees.issue(state, svc.content(), OrderService.owners(svc), n, province, id, day);
            if (is.verdict() != Decrees.Verdict.OK)
            {
                ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.decree_no", Component.translatable(is.verdict().key())));
                return 0;
            }
            svc.markDirty();
            com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] decrees: {} issued {} in {} by {}", n.name, id, name.getString(),
                player.getGameProfile().getName());
            say(ctx, "decree_ok", decree, name, OrderService.decreeUpkeep(svc.content().decrees.get(id)));
            OrderService.decreeNews(svc, new Decrees.News(is.decree(), null, is.dismissed()));
            return 1;
        }
        final com.aexm.colonynations.overhaul.decree.DecreeRecord d = Decrees.revoke(state, n, province, id, day);
        if (d == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.decree_none_here", decree, name));
            return 0;
        }
        svc.markDirty();
        com.aexm.colonynations.ColonyNations.LOGGER.info("[colonynations] decrees: {} revoked {} in {} by {}", n.name, id, name.getString(),
            player.getGameProfile().getName());
        say(ctx, "decree_revoked", decree, name);
        return 1;
    }

    /** The province key of the caller's faction's counted settlement nearest them within 64 chunks, or null (failure said). */
    private static String provinceHere(final CommandContext<CommandSourceStack> ctx, final WorldState state, final Nation n)
    {
        Governors.keys(state, RegionRules.stores);
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final double px = ctx.getSource().getPosition().x;
        final double pz = ctx.getSource().getPosition().z;
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (final Settlement s : state.settlements.values())
        {
            final double d = Math.hypot(s.x - px, s.z - pz);
            if (n.id.equals(s.nation) && dim.equals(s.dimension) && com.aexm.colonynations.overhaul.order.OrderDay.counts(state, s)
                && d / 16.0 <= com.aexm.colonynations.overhaul.order.Allegiance.RADIUS && d < bestD)
            {
                best = s;
                bestD = d;
            }
        }
        final com.aexm.colonynations.overhaul.order.OrderRecord rec = best == null ? null : state.overhaul.orders.get(best.id);
        if (rec == null || rec.province == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.decree_no",
                Component.translatable(Decrees.Verdict.NO_PROVINCE.key())));
            return null;
        }
        return rec.province;
    }

    /** The caller buys the chunk they stand in for their faction's settlement next to it (design 2.3). */
    private static int buy(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final ServerPlayer player = ctx.getSource().getPlayer();
        if (svc == null || player == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.overhaul.border_off"));
            return 0;
        }
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final int cx = player.blockPosition().getX() >> 4;
        final int cz = player.blockPosition().getZ() >> 4;
        final Nation self = factionOf(svc.state(), player.getStringUUID());
        final String buyer = BorderService.buyerFor(svc.state(), self, dim, cx, cz);
        final Component result = BorderService.buy(svc, player, self, buyer, dim, cx, cz);
        ctx.getSource().sendSuccess(() -> result, false);
        return 1;
    }

    /** The player's faction: a member's, or one they own without members (as the Realm Ledger reads it). */
    private static Nation factionOf(final com.aexm.colonynations.persist.WorldState state, final String uuid)
    {
        final Nation n = com.aexm.colonynations.faction.Factions.factionOf(state, uuid);
        if (n != null || uuid == null)
        {
            return n;
        }
        for (final Nation x : state.nations.values())
        {
            if (!x.isAi() && !x.ended() && x.members.isEmpty() && uuid.equals(x.ownerUuid))
            {
                return x;
            }
        }
        return null;
    }

    /** The move of the caller's dimension from 03's influence model to culture borders (design 15). */
    private static int migrate(final CommandContext<CommandSourceStack> ctx, final boolean retry)
    {
        final NationsService svc = NationsService.current().orElse(null);
        final String dim = ctx.getSource().getLevel().dimension().location().toString();
        final MigrationRecord m = svc == null ? null : svc.state().overhaul.migrations.get(dim);
        if (m == null)
        {
            say(ctx, "migrate_none", dim);
            return 0;
        }
        if (retry && m.failed())
        {
            m.day = -1;
            BorderService.tryNow(dim);
        }
        int before = 0;
        int after = 0;
        int overflow = 0;
        for (final int v : m.before.values()) before += v;
        for (final int v : m.after.values()) after += v;
        for (final int v : m.overflow.values()) overflow += v;
        say(ctx, "migrate_status", dim, Component.translatable("colonynations.command.overhaul.migrate." + m.status), m.day, before, after, overflow,
            m.missing);
        for (final java.util.Map.Entry<String, Integer> e : m.before.entrySet())
        {
            final Nation n = svc.state().nation(e.getKey());
            say(ctx, "migrate_faction", n == null ? e.getKey() : n.name, e.getValue(), m.after.getOrDefault(e.getKey(), 0),
                m.overflow.getOrDefault(e.getKey(), 0));
        }
        if (!m.missingChunks.isEmpty())
        {
            say(ctx, "migrate_missing", m.missingChunks.size(), String.join("; ", m.missingChunks.subList(0, Math.min(16, m.missingChunks.size()))));
        }
        return 1;
    }
}
