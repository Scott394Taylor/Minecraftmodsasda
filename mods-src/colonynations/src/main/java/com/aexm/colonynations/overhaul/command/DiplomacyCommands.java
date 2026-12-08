package com.aexm.colonynations.overhaul.command;

import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.diplomacy.Denouncement;
import com.aexm.colonynations.overhaul.diplomacy.Denouncements;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.GrievanceScore;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.overhaul.diplomacy.Reliability;
import com.aexm.colonynations.overhaul.diplomacy.Agendas;
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.persist.WorldState;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * {@code /colonynations overhaul diplomacy ...} (spec 10 Phase 5 part 1; docs/overhaul/design.md 8.8 and 14.5), op level 2
 * like the rest of the overhaul's commands: {@code diplomacy} (the caller's faction) or {@code diplomacy faction <id>}
 * (Reliability, the grievances it holds and suffers, its friendships and denouncements), {@code diplomacy day} (runs the
 * next overhaul day's diplomacy now), {@code diplomacy denounce <from> <to>}, {@code diplomacy grievance <holder> <target>
 * <rule>} (adds one transgression's grievance) and {@code diplomacy reliability <faction> <value>} (test tooling); part 2:
 * {@code diplomacy visibility <a> <b>}, {@code diplomacy exchange <from> <to> <delegation|embassy>} and
 * {@code diplomacy agendas <faction>} (both agendas, hidden included, and where each stands toward every faction met).
 */
final class DiplomacyCommands
{
    private static final String K = "colonynations.command.overhaul.diplomacy_";

    private DiplomacyCommands()
    {
    }

    static LiteralArgumentBuilder<CommandSourceStack> node()
    {
        return Commands.literal("diplomacy").executes(c -> show(c, null))
            .then(Commands.literal("faction").then(faction("faction").executes(c -> show(c, StringArgumentType.getString(c, "faction")))))
            .then(Commands.literal("day").executes(DiplomacyCommands::day))
            .then(Commands.literal("denounce").then(faction("from").then(faction("to").executes(DiplomacyCommands::denounce))))
            .then(Commands.literal("grievance").then(faction("holder").then(faction("target")
                .then(Commands.argument("rule", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(Grievances.RULES, b))
                    .executes(DiplomacyCommands::grievance)))))
            .then(Commands.literal("reliability").then(faction("faction")
                .then(Commands.argument("value", IntegerArgumentType.integer(0, 100)).executes(DiplomacyCommands::reliability))))
            .then(Commands.literal("visibility").then(faction("a").then(faction("b").executes(DiplomacyCommands::visibility))))
            .then(Commands.literal("exchange").then(faction("from").then(faction("to")
                .then(Commands.argument("kind", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("delegation", "embassy"), b))
                    .executes(DiplomacyCommands::exchange)))))
            .then(Commands.literal("agendas").then(faction("faction").executes(DiplomacyCommands::agendas)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> faction(final String name)
    {
        return Commands.argument(name, StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
            NationsService.current().map(svc -> svc.state().nations.values().stream().filter(n -> !n.ended()).map(n -> n.id).toList())
                .orElse(List.of()), b));
    }

    private static void say(final CommandContext<CommandSourceStack> ctx, final String key, final Object... args)
    {
        ctx.getSource().sendSuccess(() -> Component.translatable(K + key, args), false);
    }

    private static NationsService on(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = NationsService.current().orElse(null);
        if (svc == null || !DiplomacyRules.settings.any() && !Visibility.settings.any())
        {
            ctx.getSource().sendFailure(Component.translatable(K + "off"));
            return null;
        }
        return svc;
    }

    private static Nation nation(final CommandContext<CommandSourceStack> ctx, final WorldState state, final String id)
    {
        final Nation n = state.nation(id);
        if (n == null || n.ended())
        {
            ctx.getSource().sendFailure(Component.translatable(K + "no_faction", id));
            return null;
        }
        return n;
    }

    private static int show(final CommandContext<CommandSourceStack> ctx, final String id)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        Nation n;
        if (id != null)
        {
            n = nation(ctx, state, id);
        }
        else
        {
            n = ctx.getSource().getPlayer() == null ? null : Factions.factionOf(state, ctx.getSource().getPlayer().getStringUUID());
            if (n == null)
            {
                ctx.getSource().sendFailure(Component.translatable(K + "no_own"));
            }
        }
        if (n == null)
        {
            return 0;
        }
        final double r = Reliability.of(state, n.id);
        say(ctx, "head", n.name, n.id, n2(r), Component.translatable(Reliability.level(r).key()), n2(Reliability.value(r)),
            OverhaulClock.day(), state.overhaul.diplomacy.day, state.day);
        for (final GrievanceScore g : state.overhaul.diplomacy.grievances.values())
        {
            if (g.holder.equals(n.id) || g.target.equals(n.id))
            {
                final Nation h = state.nation(g.holder);
                final Nation t = state.nation(g.target);
                say(ctx, "grievance", h == null ? g.holder : h.name, t == null ? g.target : t.name, n2(g.value),
                    g.lastRule == null ? "-" : g.lastRule, g.lastDay, g.continuing.isEmpty() ? "-" : String.join(", ", g.continuing),
                    Grievances.claimHeld(state, g.holder, g.target, state.day) ? "yes" : "no");
            }
        }
        for (final Treaty t : state.treaties)
        {
            if (DiplomacyRules.FRIENDSHIP.equals(t.type) && com.aexm.colonynations.diplomacy.Treaties.running(t, state.day) && t.involves(n.id))
            {
                final Nation o = state.nation(t.a.equals(n.id) ? t.b : t.a);
                say(ctx, "friend", o == null ? "?" : o.name, t.expiresDay < 0 ? "-" : String.valueOf(t.expiresDay - state.day));
            }
        }
        for (final Denouncement d : state.overhaul.diplomacy.denouncements.values())
        {
            if (d.from.equals(n.id) || d.to.equals(n.id))
            {
                final Nation f = state.nation(d.from);
                final Nation t = state.nation(d.to);
                say(ctx, d.formalWar ? "denounce_cb" : "denounce", f == null ? d.from : f.name, t == null ? d.to : t.name,
                    d.until - state.day, Math.max(0, d.day + Denouncements.FORMAL_WAR_DAYS - state.day));
            }
        }
        return 1;
    }

    private static int day(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final long day = Math.max(state(svc).overhaul.diplomacy.day + 1, OverhaulClock.day());
        final DiplomacyDay.Result r = DiplomacyService.run(svc, day);
        say(ctx, "day", day, r.steps(), r.grievances(), r.thirdParty(), r.claims(), r.denouncements(),
            r.aiDenounced().isEmpty() ? "-" : String.join(", ", r.aiDenounced()));
        say(ctx, "day_visibility", r.visibility().expelled(), r.visibility().closed(), r.visibility().gossip(),
            r.visibility().exchanged().isEmpty() ? "-" : String.join(", ", r.visibility().exchanged()), r.agendas(),
            String.join(", ", state(svc).overhaul.diplomacy.envoyHalls));
        return 1;
    }

    private static int visibility(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation a = nation(ctx, state, StringArgumentType.getString(ctx, "a"));
        final Nation b = a == null ? null : nation(ctx, state, StringArgumentType.getString(ctx, "b"));
        if (b == null)
        {
            return 0;
        }
        final int level = Visibility.level(state, a.id, b.id, state.day);
        say(ctx, "visibility", a.name, b.name, level, Component.translatable(Visibility.levelKey(level)),
            Visibility.intelFor(state, svc.content().threat(), a.id, b.id, state.day,
                com.aexm.colonynations.diplomacy.Treaties.between(state, a.id, b.id, state.day), false).id(),
            Visibility.settings.visibility() ? "on" : "off", Visibility.hall(state, a.id) ? "yes" : "no", Visibility.hall(state, b.id) ? "yes" : "no",
            Agendas.knows(state, a.id, b.id, state.day) ? "yes" : "no");
        return 1;
    }

    private static int exchange(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation from = nation(ctx, state, StringArgumentType.getString(ctx, "from"));
        final Nation to = from == null ? null : nation(ctx, state, StringArgumentType.getString(ctx, "to"));
        if (to == null)
        {
            return 0;
        }
        final String kindId = StringArgumentType.getString(ctx, "kind");
        final Visibility.Kind kind = "embassy".equals(kindId) ? Visibility.Kind.EMBASSY : "delegation".equals(kindId) ? Visibility.Kind.DELEGATION : null;
        if (kind == null)
        {
            ctx.getSource().sendFailure(Component.translatable(K + "exchange_bad"));
            return 0;
        }
        final Visibility.Verdict v = Visibility.exchange(state, svc.content(), kind, from.id, to.id, state.day, DiplomacyService.ledgerCap());
        svc.markDirty();
        if (v != Visibility.Verdict.OK)
        {
            ctx.getSource().sendFailure(Component.translatable(K + "refused", Component.translatable(v.key())));
            return 0;
        }
        say(ctx, "exchanged_" + kind.id(), from.name, to.name);
        return 1;
    }

    private static int agendas(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation n = nation(ctx, state, StringArgumentType.getString(ctx, "faction"));
        if (n == null)
        {
            return 0;
        }
        final List<com.aexm.colonynations.data.AgendaDef> list = Agendas.of(svc.content(), n);
        if (list.isEmpty())
        {
            say(ctx, "agendas_none", n.name);
            return 1;
        }
        for (final com.aexm.colonynations.data.AgendaDef a : list)
        {
            say(ctx, "agenda", n.name, a.hidden() ? "hidden" : "public", a.id, String.join(", ", a.likes), String.join(", ", a.dislikes));
            for (final com.aexm.colonynations.diplomacy.Relation r : state.relations.values())
            {
                if (!r.a.equals(n.id) && !r.b.equals(n.id))
                {
                    continue;
                }
                final Nation o = state.nation(r.other(n.id));
                if (o == null || o.ended())
                {
                    continue;
                }
                final StringBuilder held = new StringBuilder();
                for (final Agendas.Check ch : Agendas.checks(state, svc.content(), a, n, o, state.day))
                {
                    if (ch.holds())
                    {
                        held.append(held.isEmpty() ? "" : ", ").append(ch.like() ? "+" : "-").append(ch.condition());
                    }
                }
                say(ctx, "agenda_toward", o.name, n2(Agendas.value(r, a.id, n.id)), held.isEmpty() ? "-" : held.toString());
            }
        }
        return 1;
    }

    private static WorldState state(final NationsService svc)
    {
        return svc.state();
    }

    private static int denounce(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation from = nation(ctx, state, StringArgumentType.getString(ctx, "from"));
        final Nation to = from == null ? null : nation(ctx, state, StringArgumentType.getString(ctx, "to"));
        if (to == null)
        {
            return 0;
        }
        final Denouncements.Verdict v = Denouncements.denounce(state, svc.content(), from.id, to.id, state.day, DiplomacyService.ledgerCap());
        svc.markDirty();
        if (v != Denouncements.Verdict.OK)
        {
            ctx.getSource().sendFailure(Component.translatable(K + "refused", Component.translatable(v.key())));
            return 0;
        }
        say(ctx, "denounced", from.name, to.name);
        return 1;
    }

    private static int grievance(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation holder = nation(ctx, state, StringArgumentType.getString(ctx, "holder"));
        final Nation target = holder == null ? null : nation(ctx, state, StringArgumentType.getString(ctx, "target"));
        if (target == null)
        {
            return 0;
        }
        final String rule = StringArgumentType.getString(ctx, "rule");
        final double added = Grievances.add(state, svc.content(), holder.id, target.id, rule, false, state.day);
        svc.markDirty();
        if (!(added > 0))
        {
            ctx.getSource().sendFailure(Component.translatable(K + "grievance_bad", String.join(", ", Grievances.RULES)));
            return 0;
        }
        say(ctx, "grievance_added", holder.name, target.name, n2(added), n2(Grievances.value(state, holder.id, target.id)));
        return 1;
    }

    private static int reliability(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation n = nation(ctx, state, StringArgumentType.getString(ctx, "faction"));
        if (n == null)
        {
            return 0;
        }
        final int value = IntegerArgumentType.getInteger(ctx, "value");
        final double r = Reliability.change(state, n.id, value - Reliability.of(state, n.id));
        svc.markDirty();
        say(ctx, "reliability_set", n.name, n2(r), Component.translatable(Reliability.level(r).key()));
        return 1;
    }

    private static String n2(final double v)
    {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
