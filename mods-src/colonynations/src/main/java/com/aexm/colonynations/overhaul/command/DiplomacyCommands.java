package com.aexm.colonynations.overhaul.command;

import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Treaty;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.overhaul.OverhaulClock;
import com.aexm.colonynations.overhaul.diplomacy.Confederation;
import com.aexm.colonynations.overhaul.diplomacy.Deals;
import com.aexm.colonynations.overhaul.diplomacy.Pacts;
import com.aexm.colonynations.overhaul.diplomacy.Denouncement;
import com.aexm.colonynations.overhaul.diplomacy.Denouncements;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyDay;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRecord;
import com.aexm.colonynations.overhaul.diplomacy.DiplomacyRules;
import com.aexm.colonynations.overhaul.diplomacy.GrievanceScore;
import com.aexm.colonynations.overhaul.diplomacy.Grievances;
import com.aexm.colonynations.overhaul.diplomacy.Promise;
import com.aexm.colonynations.overhaul.diplomacy.Promises;
import com.aexm.colonynations.overhaul.diplomacy.Reliability;
import com.aexm.colonynations.overhaul.diplomacy.Agendas;
import com.aexm.colonynations.overhaul.diplomacy.Visibility;
import com.aexm.colonynations.overhaul.server.DiplomacyService;
import com.aexm.colonynations.persist.WorldState;
import com.mojang.brigadier.arguments.BoolArgumentType;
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
 * {@code diplomacy agendas <faction>} (both agendas, hidden included, and where each stands toward every faction met);
 * part 2b: {@code diplomacy promise <asker> <promiser> <border|missionaries|outpost> [outpost id]},
 * {@code diplomacy answer <promiser> <asker> <true|false>} (a player's faction's answer) and
 * {@code diplomacy promises <faction>}; part 3a: {@code diplomacy deal <proposer> <ai> <treaty> [payment]} (how the AI
 * judges the deal: willingness, verdict and every term, nothing changed) and {@code diplomacy counters <faction>}.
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
            .then(Commands.literal("agendas").then(faction("faction").executes(DiplomacyCommands::agendas)))
            .then(Commands.literal("promise").then(faction("asker").then(faction("promiser")
                .then(Commands.argument("kind", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("border", "missionaries", "outpost"), b))
                    .executes(c -> promise(c, null))
                    .then(Commands.argument("outpost", StringArgumentType.word())
                        .executes(c -> promise(c, StringArgumentType.getString(c, "outpost"))))))))
            .then(Commands.literal("answer").then(faction("promiser").then(faction("asker")
                .then(Commands.argument("yes", BoolArgumentType.bool()).executes(DiplomacyCommands::answer)))))
            .then(Commands.literal("promises").then(faction("faction").executes(DiplomacyCommands::promises)))
            .then(Commands.literal("deal").then(faction("proposer").then(faction("ai")
                .then(Commands.argument("treaty", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(NationsService.current()
                        .map(svc -> List.copyOf(svc.content().treaties.keySet())).orElse(List.of()), b))
                    .executes(c -> deal(c, 0, 1))
                    .then(Commands.argument("payment", IntegerArgumentType.integer(0, 100000))
                        .executes(c -> deal(c, IntegerArgumentType.getInteger(c, "payment"), 1))
                        .then(Commands.literal("recurring")
                            .executes(c -> deal(c, IntegerArgumentType.getInteger(c, "payment"), Pacts.INSTALLMENTS))))))))
            .then(Commands.literal("plans").then(faction("faction").executes(DiplomacyCommands::plans)))
            .then(Commands.literal("confederate").then(faction("a").then(faction("b").executes(c -> confederate(c, false))
                .then(Commands.literal("now").executes(c -> confederate(c, true))))))
            .then(Commands.literal("request").then(faction("from").then(Commands.argument("war", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(NationsService.current()
                    .map(svc -> svc.state().wars.stream().filter(com.aexm.colonynations.war.War::running).map(w -> w.id).toList())
                    .orElse(List.of()), b))
                .executes(c -> request(c, null))
                .then(Commands.argument("target", StringArgumentType.word())
                    .executes(c -> request(c, StringArgumentType.getString(c, "target")))))))
            .then(Commands.literal("counters").then(faction("faction").executes(DiplomacyCommands::counters)))
            .then(Commands.literal("alliance").then(faction("a").then(faction("b").executes(c -> alliance(c, null))
                .then(Commands.argument("type", StringArgumentType.word())
                    .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("economic", "research", "religious", "military"), b))
                    .executes(c -> alliance(c, StringArgumentType.getString(c, "type")))))));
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
        if (svc == null || !DiplomacyRules.settings.any() && !Visibility.settings.any() && !Promises.settings.any() && !Deals.settings.any()
            && !Pacts.settings.any() && !Confederation.settings.enabled())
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
        say(ctx, "day_promises", r.promises().asked(), r.promises().promised(), r.promises().refused(), r.promises().kept(),
            r.promises().broken(), r.promises().lapsed());
        say(ctx, "day_counters", r.countersLapsed(), state(svc).overhaul.diplomacy.counters.size());
        return 1;
    }

    /** {@code promise <asker> <promiser> <kind> [outpost]}: asks as the asker would (an AI promiser answers at once). */
    private static int promise(final CommandContext<CommandSourceStack> ctx, final String outpost)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation asker = nation(ctx, state, StringArgumentType.getString(ctx, "asker"));
        final Nation promiser = asker == null ? null : nation(ctx, state, StringArgumentType.getString(ctx, "promiser"));
        if (promiser == null)
        {
            return 0;
        }
        final Promises.Kind kind = Promises.Kind.byId(StringArgumentType.getString(ctx, "kind"));
        if (kind == null || kind == Promises.Kind.OUTPOST && outpost == null)
        {
            ctx.getSource().sendFailure(Component.translatable(K + "promise_bad"));
            return 0;
        }
        final Promises.Verdict v = Promises.ask(state, svc.content(), kind, asker.id, promiser.id, kind == Promises.Kind.OUTPOST ? outpost : null,
            state.day, DiplomacyService.ledgerCap());
        svc.markDirty();
        say(ctx, "promise_result", asker.name, promiser.name, Component.translatable("colonynations.overhaul.promise.kind." + kind.id()),
            Component.translatable(v.key()));
        return v == Promises.Verdict.OK || v == Promises.Verdict.PENDING || v == Promises.Verdict.REFUSED ? 1 : 0;
    }

    /** {@code answer <promiser> <asker> <yes>}: a player's faction answers a request as its leader page would. */
    private static int answer(final CommandContext<CommandSourceStack> ctx)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation promiser = nation(ctx, state, StringArgumentType.getString(ctx, "promiser"));
        final Nation asker = promiser == null ? null : nation(ctx, state, StringArgumentType.getString(ctx, "asker"));
        if (asker == null)
        {
            return 0;
        }
        final Promises.Verdict v = Promises.answer(state, svc.content(), promiser.id, asker.id, BoolArgumentType.getBool(ctx, "yes"), state.day,
            DiplomacyService.ledgerCap());
        svc.markDirty();
        say(ctx, "answer_result", promiser.name, asker.name, Component.translatable(v.key()));
        return v == Promises.Verdict.OK || v == Promises.Verdict.REFUSED ? 1 : 0;
    }

    /** {@code deal <proposer> <ai> <treaty> [payment]}: how the AI judges the deal today (nothing changes). */
    private static int deal(final CommandContext<CommandSourceStack> ctx, final int payment, final int installments)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation proposer = nation(ctx, state, StringArgumentType.getString(ctx, "proposer"));
        final Nation ai = proposer == null ? null : nation(ctx, state, StringArgumentType.getString(ctx, "ai"));
        final com.aexm.colonynations.data.TreatyDef def = ai == null ? null : svc.content().treaties.get(StringArgumentType.getString(ctx, "treaty"));
        if (def == null || !Deals.settings.any())
        {
            ctx.getSource().sendFailure(Component.translatable(K + "deal_bad"));
            return 0;
        }
        final com.aexm.colonynations.diplomacy.ProposalEvaluator.Result res = com.aexm.colonynations.diplomacy.Diplomacy.evaluate(state,
            svc.content(), proposer, ai, def, state.day, com.aexm.colonynations.config.NationsConfig.AGGRESSIVENESS.get(),
            com.aexm.colonynations.core.DiplomacyService::modLoaded, null);
        final Deals.Deal d = Deals.judge(state, svc.content(), ai, proposer, res, payment, installments, state.day);
        say(ctx, "deal_line", ai.name, proposer.name, def.id, payment, d.verdict().name().toLowerCase(Locale.ROOT), d.willingness(),
            String.format(Locale.ROOT, "%.2f", d.utility()), d.ask(), Component.translatable(d.reason().key));
        final StringBuilder parts = new StringBuilder();
        for (final Deals.Part p : d.parts())
        {
            parts.append(parts.length() == 0 ? "" : ", ").append(p.term().id()).append(' ').append(String.format(Locale.ROOT, "%+.2f", p.value()));
        }
        say(ctx, "deal_parts", parts.length() == 0 ? "-" : parts.toString());
        return 1;
    }

    /** {@code counters <faction>}: counter-offers made to or by the faction that still hold. */
    private static int counters(final CommandContext<CommandSourceStack> ctx)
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
        int shown = 0;
        for (final Deals.Counter c : state.overhaul.diplomacy.counters)
        {
            if ((n.id.equals(c.proposer) || n.id.equals(c.ai)) && c.daysLeft(state.day) >= 0)
            {
                say(ctx, "counter_line", c.ai, c.proposer, c.treaty, c.ask, c.day, c.daysLeft(state.day) + 1);
                shown++;
            }
        }
        if (shown == 0)
        {
            say(ctx, "counters_none", n.name);
        }
        return 1;
    }

    /** {@code alliance <a> <b> [type]}: the Military Alliance's type and level, or set its type (Phase 5 part 3b). */
    private static int alliance(final CommandContext<CommandSourceStack> ctx, final String type)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation a = nation(ctx, state, StringArgumentType.getString(ctx, "a"));
        final Nation b = nation(ctx, state, StringArgumentType.getString(ctx, "b"));
        if (a == null || b == null)
        {
            return 0;
        }
        final long day = state.day;
        if (type != null)
        {
            final com.aexm.colonynations.overhaul.diplomacy.Alliances.Type t = com.aexm.colonynations.overhaul.diplomacy.Alliances.Type.of(type);
            final String refused = t == null ? "colonynations.overhaul.alliance.none"
                : com.aexm.colonynations.overhaul.diplomacy.Alliances.choose(state, a.id, b.id, t, day);
            if (refused != null)
            {
                ctx.getSource().sendFailure(Component.translatable(refused));
                return 0;
            }
            svc.markDirty();
        }
        final com.aexm.colonynations.overhaul.diplomacy.Alliances.Bond bond =
            com.aexm.colonynations.overhaul.diplomacy.Alliances.bond(state, a.id, b.id, day);
        if (bond == null)
        {
            say(ctx, "alliance_none", a.name, b.name,
                com.aexm.colonynations.overhaul.diplomacy.Alliances.grantsAccess(state, a.id, b.id, day));
            return 1;
        }
        final long days = Math.max(0, day - bond.since);
        say(ctx, "alliance_line", a.name, b.name, bond.type, com.aexm.colonynations.overhaul.diplomacy.Alliances.level(days), bond.since,
            com.aexm.colonynations.overhaul.diplomacy.Alliances.daysToNext(days));
        return 1;
    }

    /**
     * {@code confederate <a> <b> [now]}: whether the two may confederate (the larger rules; a player's faction absorbs an
     * AI one, part 3d), or merge them now (part 3c).
     */
    private static int confederate(final CommandContext<CommandSourceStack> ctx, final boolean now)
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
        // Part 3d: a player's faction is always the absorbing side.
        final Nation big = !a.isAi() && b.isAi() ? a : a.isAi() && !b.isAi() ? b : Confederation.larger(state, a, b);
        final Nation small = big == a ? b : a;
        final String refused = Confederation.check(state, svc.content(), big, small, state.day);
        say(ctx, "confederate_line", big.name, Confederation.people(state, big), small.name, Confederation.people(state, small),
            refused == null ? Component.translatable(K + "confederate_may") : Component.translatable(refused));
        if (now && refused == null)
        {
            final int moved = Confederation.merge(state, big, small, state.day, com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
            com.aexm.colonynations.overhaul.server.DiplomacyService.postMerged(svc);
            say(ctx, "confederate_done", small.name, big.name, moved);
        }
        return refused == null ? 1 : 0;
    }

    /** {@code plans <faction>}: recurring payments and war help requests of the faction (Phase 5 part 3b2). */
    private static int plans(final CommandContext<CommandSourceStack> ctx)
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
        int shown = 0;
        for (final Pacts.Plan p : Pacts.plans(state, n.id))
        {
            say(ctx, "plan_line", p.payer, p.payee, p.amount, p.left, p.next, p.treaty);
            shown++;
        }
        for (final Pacts.Request r : state.overhaul.diplomacy.help)
        {
            if (n.id.equals(r.from) || r.accepted.contains(n.id) || r.refused.contains(n.id))
            {
                say(ctx, "request_line", r.from, r.war, r.target, String.join(" ", r.accepted), String.join(" ", r.refused), r.day);
                shown++;
            }
        }
        if (shown == 0)
        {
            say(ctx, "plans_none", n.name);
        }
        return 1;
    }

    /** {@code request <from> <war> [target]}: asks the faction's allies in the war for help (the weakest enemy town by default). */
    private static int request(final CommandContext<CommandSourceStack> ctx, final String target)
    {
        final NationsService svc = on(ctx);
        if (svc == null)
        {
            return 0;
        }
        final WorldState state = svc.state();
        final Nation from = nation(ctx, state, StringArgumentType.getString(ctx, "from"));
        if (from == null)
        {
            return 0;
        }
        final String warId = StringArgumentType.getString(ctx, "war");
        final com.aexm.colonynations.war.War w = state.wars.stream().filter(x -> x.id.equals(warId)).findFirst().orElse(null);
        String town = target;
        if (town == null && w != null && w.involves(from.id))
        {
            final Nation enemy = state.nation(from.id.equals(w.attacker) ? w.defender : w.attacker);
            final com.aexm.colonynations.settlement.Settlement s = enemy == null ? null : Pacts.weakest(state, w, enemy);
            town = s == null ? null : s.id;
        }
        final String refused = Pacts.ask(state, w, from.id, town, state.day, com.aexm.colonynations.overhaul.server.DiplomacyService.ledgerCap());
        if (refused != null)
        {
            ctx.getSource().sendFailure(Component.translatable(refused));
            return 0;
        }
        svc.markDirty();
        final Pacts.Request r = Pacts.request(state, w, from.id);
        say(ctx, "request_line", r.from, r.war, r.target, String.join(" ", r.accepted), String.join(" ", r.refused), r.day);
        return 1;
    }

    /** {@code promises <faction>}: every promise and request the faction is part of. */
    private static int promises(final CommandContext<CommandSourceStack> ctx)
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
        final DiplomacyRecord rec = state.overhaul.diplomacy;
        int shown = 0;
        for (final Promise p : rec.promises)
        {
            if (n.id.equals(p.asker) || n.id.equals(p.promiser))
            {
                say(ctx, "promise_line", p.promiser, p.asker, Component.translatable("colonynations.overhaul.promise.kind." + p.kind),
                    p.target == null ? "-" : p.target, p.state, p.day, p.until);
                shown++;
            }
        }
        for (final Promise p : rec.requests)
        {
            if (n.id.equals(p.asker) || n.id.equals(p.promiser))
            {
                say(ctx, "request_line", p.asker, p.promiser, Component.translatable("colonynations.overhaul.promise.kind." + p.kind),
                    p.target == null ? "-" : p.target, p.until);
                shown++;
            }
        }
        if (shown == 0)
        {
            say(ctx, "promises_none", n.name);
        }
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
