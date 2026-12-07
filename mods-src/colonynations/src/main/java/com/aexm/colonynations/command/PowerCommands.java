package com.aexm.colonynations.command;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.data.BopWeightsDef;
import com.aexm.colonynations.data.ThreatDef;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.power.Pillar;
import com.aexm.colonynations.power.PowerRecord;
import com.aexm.colonynations.power.perception.Estimate;
import com.aexm.colonynations.power.strategy.Strategies;
import com.aexm.colonynations.power.strategy.Strategy;
import com.aexm.colonynations.power.strategy.StrategyDay;
import com.aexm.colonynations.power.strategy.StrategyRecord;
import com.aexm.colonynations.power.threat.ThreatDay;
import com.aexm.colonynations.power.threat.ThreatRecord;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Operator commands of Factions module 04 (docs/power/design.md section 8), under {@code /colonynations power}:
 * the world ranking (exact, so operators only), one faction's pillars and every raw input, {@code now} to work the
 * index out without waiting for dawn, (Phase 2) {@code threats <faction>} and {@code perceive <observer> <target>}, and
 * (Phase 3) {@code strategies <faction>} and {@code strategy <observer> <target>}.
 */
public final class PowerCommands
{
    private PowerCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("power").requires(s -> s.hasPermission(2)).executes(PowerCommands::ranking)
            .then(Commands.literal("now").executes(PowerCommands::now))
            .then(Commands.literal("faction").then(Commands.argument("faction", StringArgumentType.word()).executes(PowerCommands::faction)))
            .then(Commands.literal("threats").then(Commands.argument("faction", StringArgumentType.word()).executes(PowerCommands::threats)))
            .then(Commands.literal("perceive").then(Commands.argument("observer", StringArgumentType.word())
                .then(Commands.argument("target", StringArgumentType.word()).executes(PowerCommands::perceive))))
            .then(Commands.literal("strategies").then(Commands.argument("faction", StringArgumentType.word()).executes(PowerCommands::strategies)))
            .then(Commands.literal("strategy").then(Commands.argument("observer", StringArgumentType.word())
                .then(Commands.argument("target", StringArgumentType.word()).executes(PowerCommands::strategy))))
            .then(Commands.literal("coalitions").executes(PowerCommands::coalitions));
    }

    /** Phase 3b: the balancing coalitions found at the last dawn (design section 13.9). */
    private static int coalitions(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final List<com.aexm.colonynations.power.strategy.Coalition> list = svc.state().coalitions;
        if (list.isEmpty())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.power.coalitions_none"));
            return 0;
        }
        for (final com.aexm.colonynations.power.strategy.Coalition c : list)
        {
            final StringBuilder members = new StringBuilder();
            for (final String m : c.members)
            {
                members.append(members.length() == 0 ? "" : ", ").append(name(svc, m));
            }
            say(ctx, "colonynations.command.power.coalition_row", c.id, name(svc, c.target) + " (" + c.target + ")", members.toString(), c.formedDay);
        }
        return list.size();
    }

    /** Phase 3: the strategies an AI faction followed at the last dawn (design section 12). */
    private static int strategies(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String id = StringArgumentType.getString(ctx, "faction");
        final List<StrategyRecord> list = StrategyDay.of(svc.state(), id);
        if (list.isEmpty())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.power.strategies_none", name(svc, id)));
            return 0;
        }
        say(ctx, "colonynations.command.power.strategies", name(svc, id), list.get(0).day);
        for (final StrategyRecord r : list)
        {
            say(ctx, "colonynations.command.power.strategy_row", name(svc, r.target) + " (" + r.target + ")", strategyName(r),
                String.format(Locale.ROOT, "%.3f", r.score), r.sinceDay, pct(r.threat),
                Component.translatable(r.threatPair ? "colonynations.command.power.pair_threat"
                    : r.runaway > 0 && r.strategy() == com.aexm.colonynations.power.strategy.Strategy.BALANCE
                    ? "colonynations.command.power.pair_runaway" : "colonynations.command.power.pair_opportunity"));
        }
        // Phase 3b (design section 13): what the strategies do to the faction today
        final com.aexm.colonynations.nation.Nation n = svc.state().nation(id);
        if (n != null && n.gov != null && com.aexm.colonynations.power.strategy.StrategyEffects.enabled)
        {
            final java.util.Map<String, Double> st = n.gov.stance;
            say(ctx, "colonynations.command.power.stance", String.format(Locale.ROOT, "%.2f", st.getOrDefault("armament", 0.0)),
                String.format(Locale.ROOT, "%.1f", st.getOrDefault("legitimacy", 0.0)), String.format(Locale.ROOT, "%.1f", st.getOrDefault("stability", 0.0)),
                String.format(Locale.ROOT, "%.2f", com.aexm.colonynations.territory.TerritoryInputs.balanceOfPower.applyAsDouble(id)));
        }
        // Phase 3c (design section 14): whom it serves and who serves it
        if (n != null)
        {
            final long day = svc.state().day;
            final String lord = com.aexm.colonynations.diplomacy.Subordination.lordOf(svc.state(), id, day);
            int asLord = 0;
            int asPayer = 0;
            for (final com.aexm.colonynations.diplomacy.Treaty t : svc.state().treaties)
            {
                if (com.aexm.colonynations.diplomacy.Subordination.TRIBUTE.equals(t.type) && t.involves(id)
                    && com.aexm.colonynations.diplomacy.Treaties.running(t, day))
                {
                    if (id.equals(t.lord))
                    {
                        asLord++;
                    }
                    else
                    {
                        asPayer++;
                    }
                }
            }
            say(ctx, "colonynations.command.power.submission", lord == null ? "-" : name(svc, lord) + " (" + lord + ")",
                String.join(", ", com.aexm.colonynations.diplomacy.Subordination.vassals(svc.state(), id, day)), asLord, asPayer);
        }
        return list.size();
    }

    /** Phase 3: one AI faction's choice toward another worked out now, every candidate's W x M x fit (Rule 10). */
    private static int strategy(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String observer = StringArgumentType.getString(ctx, "observer");
        final String target = StringArgumentType.getString(ctx, "target");
        final StrategyRecord r = svc.power().strategyNow(observer, target);
        final ThreatRecord t = svc.power().threatNow(observer, target);
        if (r == null || t == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.power.strategy_none", name(svc, observer), name(svc, target)));
            return 0;
        }
        say(ctx, "colonynations.command.power.strategy_explain", name(svc, observer), name(svc, target), pct(t.threat),
            Component.translatable("colonynations.power.threat." + t.level), pct(t.power), pct(t.proximity), pct(t.intent), strategyName(r));
        final Nation a = svc.state().nation(observer);
        final ThreatDef.StrategySettings s = svc.content().threat().strategy;
        for (final Map.Entry<String, Double> e : r.scores.entrySet())
        {
            final Strategy k = Strategy.of(e.getKey());
            say(ctx, "colonynations.command.power.strategy_score", Component.translatable("colonynations.power.strategy." + e.getKey()),
                String.format(Locale.ROOT, "%.2f", Strategies.weight(svc.content(), a, k)),
                String.format(Locale.ROOT, "%.2f", Strategies.multiplier(svc.content(), s, a, k)),
                String.format(Locale.ROOT, "%.3f", r.fits.getOrDefault(e.getKey(), 0.0)), String.format(Locale.ROOT, "%.3f", e.getValue()));
        }
        if (!r.blocked.isEmpty())
        {
            say(ctx, "colonynations.command.power.strategy_blocked", String.join(", ", r.blocked));
        }
        return 1;
    }

    private static Component strategyName(final StrategyRecord r)
    {
        return Component.translatable(r.protector ? "colonynations.power.strategy.protector" : "colonynations.power.strategy." + r.strategy);
    }

    /** Phase 2: the threats a faction perceived at the last dawn, with the four terms (design section 11). */
    private static int threats(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String id = StringArgumentType.getString(ctx, "faction");
        final List<ThreatRecord> list = ThreatDay.of(svc.state(), id);
        if (list.isEmpty())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.power.threats_none", name(svc, id)));
            return 0;
        }
        say(ctx, "colonynations.command.power.threats", name(svc, id), list.get(0).day);
        for (final ThreatRecord r : list)
        {
            say(ctx, "colonynations.command.power.threat_row", name(svc, r.source) + " (" + r.source + ")", pct(r.threat),
                Component.translatable("colonynations.power.threat." + r.level), pct(r.power), pct(r.proximity), pct(r.offense), pct(r.intent),
                Component.translatable("colonynations.power.intel." + r.intel), one(r.perceivedBop));
        }
        return list.size();
    }

    /** Phase 2: one faction's estimate of another next to the true value (operators only; design section 10). */
    private static int perceive(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String observer = StringArgumentType.getString(ctx, "observer");
        final String target = StringArgumentType.getString(ctx, "target");
        final Estimate e = svc.power().estimate(observer, target);
        final PowerRecord r = svc.state().power.get(target);
        if (e == null || r == null)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.power.perceive_none", name(svc, target)));
            return 0;
        }
        say(ctx, "colonynations.command.power.perceive", name(svc, observer), name(svc, target), one(e.bop().mid()), one(e.bop().low()),
            one(e.bop().high()), Component.translatable("colonynations.power.intel." + e.intel().id()), Math.round(e.band() * 100) + "%",
            String.format(Locale.ROOT, "%+.0f%%", e.bias() * 100), one(r.bop));
        return 1;
    }

    private static String pct(final double share)
    {
        return String.valueOf(Math.round(share * 100));
    }

    private static boolean off(final CommandContext<CommandSourceStack> ctx)
    {
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get() || !NationsConfig.POWER.get())
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.power.off"));
            return true;
        }
        return false;
    }

    private static String one(final double v)
    {
        return Double.isFinite(v) ? String.format(Locale.ROOT, "%.1f", v) : "-";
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

    private static String name(final NationsService svc, final String id)
    {
        final Nation n = svc.state().nation(id);
        return n == null || n.name == null ? id : n.name;
    }

    private static int ranking(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final Map<String, PowerRecord> all = svc.state().power;
        if (all.isEmpty())
        {
            say(ctx, "colonynations.command.power.none");
            return 0;
        }
        final BopWeightsDef w = svc.content().bopWeights();
        final List<Map.Entry<String, PowerRecord>> rows = new ArrayList<>(all.entrySet());
        rows.sort(Comparator.comparingInt(e -> e.getValue().rank));
        final long day = rows.get(0).getValue().day;
        say(ctx, "colonynations.command.power.header", day, rows.size(), w.weight("military"), w.weight("diplomacy"), w.weight("economics"));
        for (final Map.Entry<String, PowerRecord> e : rows)
        {
            final PowerRecord r = e.getValue();
            final String trend = r.trendId(w.trend.days, w.trend.threshold);
            say(ctx, "colonynations.command.power.row", r.rank, name(svc, e.getKey()) + " (" + e.getKey() + ")", one(r.bop), one(r.military),
                one(r.diplomacy), one(r.economics), Component.translatable("colonynations.power.trend." + trend),
                String.format(Locale.ROOT, "%+.1f", r.trend(w.trend.days)));
        }
        return rows.size();
    }

    private static int faction(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final String id = StringArgumentType.getString(ctx, "faction");
        final PowerRecord r = svc.state().power.get(id);
        if (r == null || r.day < 0)
        {
            ctx.getSource().sendFailure(Component.translatable("colonynations.command.power.unknown", id));
            return 0;
        }
        final BopWeightsDef.Trend t = svc.content().bopWeights().trend;
        say(ctx, "colonynations.command.power.faction", name(svc, id), one(r.bop), r.rank, r.of, r.day,
            Component.translatable("colonynations.power.trend." + r.trendId(t.days, t.threshold)), r.trendDays(t.days),
            String.format(Locale.ROOT, "%+.1f", r.trend(t.days)));
        for (final Pillar p : Pillar.values())
        {
            say(ctx, "colonynations.command.power.pillar", Component.translatable("colonynations.power." + p.id()), one(r.pillar(p)),
                one(r.latent(p)), one(r.mobilized(p)));
            for (final Map.Entry<String, Double> e : r.raw.entrySet())
            {
                if (e.getKey().startsWith(p.id() + "."))
                {
                    final Double norm = r.normalized.get(e.getKey());
                    say(ctx, "colonynations.command.power.input", e.getKey().substring(p.id().length() + 1), one(e.getValue()),
                        norm == null ? "-" : one(norm));
                }
            }
        }
        return 1;
    }

    private static int now(final CommandContext<CommandSourceStack> ctx)
    {
        if (off(ctx))
        {
            return 0;
        }
        final NationsService svc = NationsService.of(ctx.getSource().getServer());
        final int n = svc.power().computeNow(svc.state().day);
        say(ctx, "colonynations.command.power.now", n, String.format(Locale.ROOT, "%.2f", svc.power().lastNanos() / 1e6));
        return Math.max(0, n);
    }
}
